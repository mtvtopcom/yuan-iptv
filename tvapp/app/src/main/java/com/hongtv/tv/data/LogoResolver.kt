package com.hongtv.tv.data

import android.content.Context
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 台标地址解析：
 * - 用内置别名表（assets/channel_alias.json）把各源里五花八门的频道名归一成
 *   myTVlogo 台标库的图片文件名（CCTV1 / CCTV4欧洲 / 湖南都市 / 凤凰中文 ...），
 *   匹配不到再由调用方回退到订阅源自带的 tvg-logo 或首字色块。
 * - 台标库默认从本人 GitHub 仓库（mtvtopcom/myTVlogo）加载，Gitee 与上游 GitHub 自动兜底。
 * - 只放行网络可加载地址，避免异常值让图片库崩溃。
 */
object LogoResolver {

    private const val OWN_PREFIX =
        "https://raw.githubusercontent.com/mtvtopcom/myTVlogo/main/img/"
    private const val GITEE_PREFIX =
        "https://gitee.com/mytv-android/myTVlogo/raw/main/img/"
    private const val UPSTREAM_PREFIX =
        "https://raw.githubusercontent.com/mytv-android/myTVlogo/main/img/"

    /** 备用 host 顺序：自己的 GitHub → Gitee → 上游 GitHub */
    private val KNOWN_PREFIXES = listOf(OWN_PREFIX, GITEE_PREFIX, UPSTREAM_PREFIX)
    private val LEGACY_TEMPLATES = setOf(
        GITEE_PREFIX + "{name|uppercase}.png",
        UPSTREAM_PREFIX + "{name|uppercase}.png",
        OWN_PREFIX + "{name|uppercase}.png"
    )

    /**
     * 默认模板用 {name} 而不是 {name|uppercase}：
     * 台标库里有大量大小写混合的文件名（TVB Plus、NewTV魅力云南、iHOT爱玩具…），
     * 统一转大写会 404；别名表已经能给出与图片文件名完全一致的标准名。
     */
    const val DEFAULT_PROVIDER = OWN_PREFIX + "{name}.png"

    const val ASSET_NAME = "channel_alias.json"

    private val DEFAULT_SUFFIXES = listOf(
        "-高码", "-高码率", "-50-FPS", "-50FPS", "-60-FPS", "-60FPS", "-HEVC", "-UHD", "-SDR",
        "-HD", "-FHD", "-SD", "-4K", "-8K", "-高清", "-超清", "-标清", "-蓝光", "-IPV4", "-IPV6",
        "「IPV4」", "「IPV6」", "（IPV4）", "（IPV6）", "(IPV4)", "(IPV6)",
        " 高清", " 超清", " 标清", " 蓝光", " HD", " FHD", " SD", " 4K", " 8K",
        "高清频道", "超清频道", "蓝光频道", "高清", "超清", "标清", "蓝光",
        "FHD", "UHD", "_10m", "_36m", "_120m", "_60fps", "_50fps",
        "Ⓢ", "Ⓣ", "Ⓨ", "Ⓖ", "²"
    ).sortedByDescending { it.length }

    private val CCTV_REGEX = Regex("^CCTV[\\s\\-_]?(\\d{1,2})(\\+)?.*$", RegexOption.IGNORE_CASE)

    @Volatile
    private var aliasMap: Map<String, String> = emptyMap()

    @Volatile
    private var suffixes: List<String> = DEFAULT_SUFFIXES

    @Volatile
    private var loaded = false

    private val nameCache = ConcurrentHashMap<String, String>()

    /** 在 Application.onCreate 里调用一次；读不到资源时退化为规则归一，不影响启动 */
    fun init(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            try {
                val text = context.applicationContext.assets.open(ASSET_NAME)
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(text)
                val parsedSuffixes = ArrayList<String>()
                root.optJSONArray("__suffix")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i)
                        if (s.isNotBlank()) parsedSuffixes.add(s)
                    }
                }
                if (parsedSuffixes.isNotEmpty()) {
                    suffixes = (parsedSuffixes + DEFAULT_SUFFIXES)
                        .distinct()
                        .sortedByDescending { it.length }
                }
                val map = HashMap<String, String>(8192)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "__suffix") continue
                    val normKey = normalizeKey(key)
                    if (normKey.isNotEmpty()) map[normKey] = key
                    val aliases = root.optJSONArray(key) ?: continue
                    for (i in 0 until aliases.length()) {
                        val alias = normalizeKey(aliases.optString(i))
                        if (alias.isNotEmpty() && !map.containsKey(alias)) map[alias] = key
                    }
                }
                aliasMap = map
            } catch (_: Throwable) {
                // 资源缺失/损坏时保持规则归一
            } finally {
                loaded = true
            }
        }
    }

    /** 把用户存过的旧默认模板（Gitee / 上游 / uppercase 写法）迁移到新默认值 */
    fun normalizeConfiguredProvider(raw: String?): String {
        val v = raw?.trim().orEmpty()
        return if (v.isEmpty() || v in LEGACY_TEMPLATES) DEFAULT_PROVIDER else v
    }

    /** 频道名 → 台标库图片文件名（标准名） */
    fun standardName(raw: String): String {
        val key = raw.trim()
        if (key.isEmpty()) return ""
        nameCache[key]?.let { return it }
        val cleaned = normalizeWhitespace(key)
        val stripped = stripSuffixes(cleaned)
        val result = lookupAlias(stripped)
            ?: lookupAlias(cleaned)
            ?: run {
                val cctv = CCTV_REGEX.find(stripped)
                if (cctv != null) {
                    val num = cctv.groupValues[1]
                    val plus = if (cctv.groupValues[2].isNotEmpty()) "+" else ""
                    "CCTV$num$plus"
                } else {
                    stripped
                }
            }
        if (nameCache.size > 1024) nameCache.clear()
        nameCache[key] = result
        return result
    }

    private fun stripSuffixes(input: String): String {
        var name = input
        var changed = true
        var guard = 0
        while (changed && guard < 8) {
            changed = false
            guard++
            name = name.trim()
            for (suffix in suffixes) {
                if (name.length > suffix.length && name.endsWith(suffix, ignoreCase = true)) {
                    name = name.substring(0, name.length - suffix.length).trim()
                    changed = true
                }
            }
        }
        return name
    }

    private fun lookupAlias(name: String): String? {
        val k = normalizeKey(name)
        if (k.isEmpty()) return null
        aliasMap[k]?.let { return it }
        // 少数源会把名字里的空白写法弄乱，再试一次去掉全部空格的紧凑形式
        val compact = k.replace(" ", "")
        if (compact != k) aliasMap[compact]?.let { return it }
        return null
    }

    private fun normalizeWhitespace(raw: String): String {
        val sb = StringBuilder(raw.length)
        var lastSpace = false
        for (ch in raw) {
            val c = when (ch) {
                '\u3000', '\u00A0', '\t', '\n', '\r' -> ' '
                '\u200B', '\uFEFF' -> continue
                else -> ch
            }
            if (c == ' ') {
                if (!lastSpace) sb.append(' ')
                lastSpace = true
            } else {
                sb.append(c)
                lastSpace = false
            }
        }
        return sb.toString().trim()
    }

    private fun normalizeKey(raw: String): String =
        normalizeWhitespace(raw).lowercase(Locale.ROOT)

    /** 模板替换 + 10 天周期参数（让本地缓存能跟上台标库更新） */
    fun providerUrl(template: String, rawName: String): String? {
        val std = standardName(rawName)
        if (std.isBlank()) return null
        val url = template.trim()
            .replace("{name|uppercase}", encodeName(std.uppercase(Locale.ROOT)))
            .replace("{name|lowercase}", encodeName(std.lowercase(Locale.ROOT)))
            .replace("{name}", encodeName(std))
        val checked = loadable(url) ?: return null
        val sep = if ('?' in checked) '&' else '?'
        val epoch10d = System.currentTimeMillis() / (10L * 24 * 60 * 60 * 1000L)
        return "$checked${sep}_t=$epoch10d"
    }

    /** 路径段编码：空格 → %20，+ → %2B，中文 → UTF-8 百分号编码 */
    private fun encodeName(name: String): String = try {
        URLEncoder.encode(name, "UTF-8")
            .replace("+", "%20")
    } catch (_: Throwable) {
        name
    }

    /** 已知台标库模板的其他 host（自己的 GitHub ↔ Gitee ↔ 上游 GitHub 互备） */
    fun mirrorProviders(url: String?): List<String> {
        val v = url?.trim() ?: return emptyList()
        val current = KNOWN_PREFIXES.firstOrNull { v.startsWith(it) } ?: return emptyList()
        return KNOWN_PREFIXES.filter { it != current }.map { it + "{name}.png" }
    }

    /** 只允许网络地址；订阅源/用户输入里的非法值直接视为无台标 */
    fun loadable(url: String?): String? {
        val v = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return v.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
    }
}
