package com.hongtv.tv

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hongtv.tv.data.AppSettings
import com.hongtv.tv.data.Channel
import com.hongtv.tv.data.EpgParser
import com.hongtv.tv.data.EpgProgram
import com.hongtv.tv.data.M3uParser
import com.hongtv.tv.data.SettingsStore
import com.hongtv.tv.data.Subscription
import com.hongtv.tv.data.TextCodec
import com.hongtv.tv.data.toChannel
import com.hongtv.tv.data.toJson
import com.hongtv.tv.data.toSubscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("tvapp", Context.MODE_PRIVATE)
    private var loadRequestId = 0
    // channelId -> {"i": 线路序号, "u": 线路 URL}：每个台上次播放成功的线路
    private val workingLines: JSONObject = runCatching {
        JSONObject(prefs.getString("workingLines", "{}") ?: "{}")
    }.getOrElse { JSONObject() }
    // channelId -> {"t": 记录时间, "h": 线路列表指纹}：所有线路都失败过的死台，下次直接跳过
    private val deadChannels: JSONObject = runCatching {
        JSONObject(prefs.getString("deadChannels", "{}") ?: "{}")
    }.getOrElse { JSONObject() }
    // subId -> [channelId, ...]：每个订阅源独立的最近观看（仅单次连续正常播放满 5 分钟的台，最新在前）
    private val recentBySub: JSONObject = runCatching {
        JSONObject(prefs.getString("recentBySub", "{}") ?: "{}")
    }.getOrElse { JSONObject() }

    var settings by mutableStateOf(SettingsStore.load(prefs))
        private set
    var subscriptions by mutableStateOf<List<Subscription>>(emptyList())
        private set
    var activeSubId by mutableStateOf<String?>(null)
        private set
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    var favorites by mutableStateOf<Set<String>>(emptySet())
        private set
    var history by mutableStateOf<List<String>>(emptyList())
        private set
    var epg by mutableStateOf<Map<String, List<EpgProgram>>>(emptyMap())
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var epgLoading by mutableStateOf(false)
        private set
    var disclaimerAccepted by mutableStateOf(prefs.getBoolean("disclaimer", false))
        private set
    var currentGroup by mutableStateOf<String?>(null)
    var lastChannelId by mutableStateOf<String?>(prefs.getString("lastChannel", null))
        private set
    var message by mutableStateOf<String?>(null)

    val groups: List<String>
        get() = channels.map { it.group }.distinct()

    val activeSubscription: Subscription?
        get() = subscriptions.firstOrNull { it.id == activeSubId }

    val activeChannel: Channel?
        get() = channels.firstOrNull { it.id == lastChannelId }

    init {
        loadInitial()
    }

    private fun loadInitial() {
        // 最近观看新规则：旧全局 history 混合了各源与快速切台记录，升级时清空一次（各源从零开始，之后各自独立保存）
        if (prefs.getInt("recentSchema", 0) < RECENT_SCHEMA) {
            runCatching {
                recentBySub.keys().asSequence().toList().forEach { recentBySub.remove(it) }
            }
            prefs.edit()
                .putInt("recentSchema", RECENT_SCHEMA)
                .putString("history", "[]")
                .putString("recentBySub", "{}")
                .apply()
        }
        val loaded = readSubscriptions()
        if (loaded.isEmpty()) {
            val def = Subscription(
                id = "builtin",
                name = "精选直播源",
                url = DEFAULT_PLAYLIST,
                intervalHours = 1
            )
            subscriptions = listOf(def)
            saveSubscriptions()
            activeSubId = def.id
            prefs.edit().putString("activeSub", def.id).apply()
        } else {
            subscriptions = loaded
            activeSubId = prefs.getString("activeSub", null)?.takeIf { id -> loaded.any { it.id == id } }
                ?: loaded.first().id
        }
        // 旧版本超时逻辑可能把正常频道误记为死台，升级后清空一次死台记录重新检测
        if (prefs.getInt("deadSchema", 0) < 1) {
            deadChannels.keys().asSequence().toList().forEach { deadChannels.remove(it) }
            prefs.edit().putInt("deadSchema", 1).putString("deadChannels", deadChannels.toString()).apply()
        }
        favorites = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
        // 最近观看按当前订阅源读取（每源独立）
        history = recentListFor(activeSubId)
        val id = activeSubId
        if (id != null) loadChannels(id, force = false)
        if (settings.epgUrl.isNotBlank()) refreshEpg()
    }

    fun acceptDisclaimer() {
        disclaimerAccepted = true
        prefs.edit().putBoolean("disclaimer", true).apply()
    }

    fun updateSettings(newSettings: AppSettings) {
        val old = settings
        settings = newSettings
        SettingsStore.save(prefs, newSettings)
        if (old.epgUrl != newSettings.epgUrl || (newSettings.epgUrl.isNotBlank() && epg.isEmpty())) {
            refreshEpg()
        }
    }

    fun say(text: String) {
        message = text
    }

    fun clearMessage() {
        message = null
    }

    // ---------------- 订阅源 ----------------

    private fun readSubscriptions(): List<Subscription> {
        val raw = prefs.getString("subscriptions", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toSubscription() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveSubscriptions() {
        val arr = JSONArray()
        subscriptions.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("subscriptions", arr.toString()).apply()
    }

    fun addSubscription(name: String, url: String) {
        val cleanName = name.trim().ifBlank { "未命名源" }
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            say("订阅源地址不能为空")
            return
        }
        val sub = Subscription(
            id = "sub_" + System.currentTimeMillis(),
            name = cleanName,
            url = cleanUrl
        )
        subscriptions = subscriptions + sub
        saveSubscriptions()
        activeSubId = sub.id
        prefs.edit().putString("activeSub", sub.id).apply()
        syncHistoryWithActiveSub()
        // 切换源就立即清掉上一个源的频道，避免新源加载失败时界面仍显示旧源内容
        channels = emptyList()
        lastChannelId = null
        currentGroup = null
        loadError = null
        loadChannels(sub.id, force = true)
    }

    /**
     * 首页「推送」收到手机提交后调用：
     * - url 非空：作为远程订阅地址新增；
     * - content 非空：保存为本地播放列表文件（file://，内容可为 M3U/M3U8/TXT/PLS/XSPF/ASX），作为本地订阅新增。
     * 自动设为当前源并立即加载频道。
     */
    fun addPushedSubscription(name: String, url: String?, content: String?): Subscription? {
        val cleanName = name.trim().ifBlank { "推送源" }
        val id = "push_" + System.currentTimeMillis()
        val target = when {
            !url.isNullOrBlank() -> url.trim()
            !content.isNullOrBlank() -> {
                val dir = File(getApplication<Application>().filesDir, "pushed").apply { mkdirs() }
                val file = File(dir, "$id.m3u")
                file.writeText(content.removePrefix("\uFEFF"), Charsets.UTF_8)
                "file://" + file.absolutePath
            }
            else -> return null
        }
        val sub = Subscription(id = id, name = cleanName, url = target)
        subscriptions = subscriptions + sub
        saveSubscriptions()
        activeSubId = id
        prefs.edit().putString("activeSub", id).apply()
        syncHistoryWithActiveSub()
        channels = emptyList()
        lastChannelId = null
        currentGroup = null
        loadError = null
        loadChannels(id, force = true)
        return sub
    }

    fun removeSubscription(id: String) {
        val removed = subscriptions.firstOrNull { it.id == id }
        if (removed != null && removed.url.startsWith("file://")) {
            val p = Uri.parse(removed.url).path
            if (p != null) runCatching { File(p).delete() }
        }
        subscriptions = subscriptions.filterNot { it.id == id }
        deleteCache(id)
        // 删除源时一并清掉该源独立的最近观看记录
        if (recentBySub.has(id)) {
            runCatching {
                recentBySub.remove(id)
                prefs.edit().putString("recentBySub", recentBySub.toString()).apply()
            }
        }
        saveSubscriptions()
        if (activeSubId == id) {
            val next = subscriptions.firstOrNull()
            activeSubId = next?.id
            prefs.edit().putString("activeSub", next?.id).apply()
            syncHistoryWithActiveSub()
            channels = emptyList()
            lastChannelId = null
            currentGroup = null
            if (next != null) loadChannels(next.id, force = false)
        }
    }

    fun setActiveSubscription(id: String) {
        if (id == activeSubId) return
        activeSubId = id
        prefs.edit().putString("activeSub", id).apply()
        syncHistoryWithActiveSub()
        channels = emptyList()
        lastChannelId = null
        currentGroup = null
        loadError = null
        loadChannels(id, force = false)
    }

    fun refreshActive(force: Boolean = true) {
        val id = activeSubId ?: return
        loadChannels(id, force = force)
        if (settings.epgUrl.isNotBlank()) refreshEpg()
    }

    private fun loadChannels(subId: String, force: Boolean) {
        val sub = subscriptions.firstOrNull { it.id == subId } ?: return
        // 每次加载一个请求号：切换源/连续刷新时，旧请求返回后不再改状态、不覆盖新源频道
        val reqId = ++loadRequestId
        loading = true
        loadError = null
        viewModelScope.launch {
            try {
                val cached = withContext(Dispatchers.IO) { readChannelCache(subId) }
                if (reqId != loadRequestId) return@launch
                val ageMs = System.currentTimeMillis() - sub.lastUpdated
                val intervalMs = settings.refreshHours.coerceAtLeast(1) * 3600_000L
                if (!force && cached != null && cached.isNotEmpty()) {
                    applyChannels(cached)
                    if (ageMs in 0 until intervalMs) {
                        loading = false
                        return@launch
                    }
                } else if (cached != null && cached.isNotEmpty()) {
                    applyChannels(cached)
                }

                val text = withContext(Dispatchers.IO) { readSourceText(sub.url) }
                val parsed = withContext(Dispatchers.Default) { M3uParser.parse(subId, text) }
                if (parsed.isEmpty()) throw IllegalStateException("订阅源未解析到频道，请检查地址或格式")
                withContext(Dispatchers.IO) { writeChannelCache(subId, parsed) }
                clearDeadForSubscription(subId)
                val updated = sub.copy(
                    lastUpdated = System.currentTimeMillis(),
                    groupCount = parsed.map { it.group }.distinct().size,
                    channelCount = parsed.size
                )
                subscriptions = subscriptions.map { if (it.id == subId) updated else it }
                saveSubscriptions()
                if (reqId == loadRequestId && activeSubId == subId) applyChannels(parsed)
                if (subId == activeSubId && settings.epgUrl.isNotBlank()) refreshEpg()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (reqId == loadRequestId) {
                    if (activeSubId == subId && (channels.isEmpty() || sub.lastUpdated == 0L)) {
                        loadError = e.message ?: "加载失败"
                    } else {
                        loadError = e.message ?: "刷新失败"
                    }
                }
            } finally {
                if (reqId == loadRequestId) loading = false
            }
        }
    }

    private fun applyChannels(list: List<Channel>) {
        channels = list
        if (list.isEmpty()) {
            currentGroup = null
            lastChannelId = null
            return
        }
        val groupNames = list.map { it.group }.distinct()
        if (currentGroup == null || currentGroup !in groupNames) {
            currentGroup = groupNames.firstOrNull { it.equals("China", ignoreCase = true) } ?: groupNames.first()
        }
        val existing = lastChannelId?.let { id -> list.firstOrNull { it.id == id } }
        if (existing == null) {
            val g = currentGroup
            val candidate = list.firstOrNull { it.group == g } ?: list.first()
            lastChannelId = candidate.id
        }
    }

    /** 播放设置「清空缓存」：删除频道列表缓存与图片缓存，不动订阅源/收藏/历史/线路记录，然后强制重新加载当前源 */
    fun clearCaches() {
        try {
            val app = getApplication<Application>()
            app.filesDir.listFiles()
                ?.filter { it.name.startsWith("channels_") && it.name.endsWith(".json") }
                ?.forEach { it.delete() }
            app.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        } catch (_: Exception) {
        }
        val id = activeSubId ?: return
        loadChannels(id, force = true)
    }

    // ---------------- 收藏 / 历史 ----------------

    fun toggleFavorite(channelId: String) {
        val next = if (channelId in favorites) favorites - channelId else favorites + channelId
        favorites = next
        prefs.edit().putStringSet("favorites", next).apply()
    }

    /**
     * 选中频道：只更新“上次选中的频道”（用于恢复播放界面）与当前分组。
     * 最近观看不在这里写：只有单次连续正常播放满 5 分钟才由 [recordRecentWatch] 记入。
     * addHistory 仅保留签名兼容旧调用，不再写历史。
     */
    fun selectChannel(channel: Channel, addHistory: Boolean = true) {
        lastChannelId = channel.id
        prefs.edit().putString("lastChannel", channel.id).apply()
        if (currentGroup == null) currentGroup = channel.group
    }

    /** 兼容旧调用：等同于选中频道（不写最近观看） */
    fun markWatched(channel: Channel) = selectChannel(channel)

    /**
     * 记入最近观看（每个订阅源独立）：
     * 由直播页在“单次连续正常播放满 5 分钟”后调用；置顶去重，每源最多 RECENT_MAX 条。
     * 只更新该频道所属源，切源互不影响；若该频道属于当前源则同步刷新 UI 的 history。
     */
    fun recordRecentWatch(channel: Channel) {
        val subId = channel.id.substringBefore('|').ifBlank { activeSubId ?: return }
        val next = ArrayList<String>(RECENT_MAX)
        next.add(channel.id)
        for (id in recentListFor(subId)) {
            if (id != channel.id && next.size < RECENT_MAX) next.add(id)
        }
        try {
            recentBySub.put(subId, JSONArray(next))
            prefs.edit().putString("recentBySub", recentBySub.toString()).apply()
        } catch (_: Exception) {
        }
        if (subId == activeSubId) history = next
    }

    private fun recentListFor(subId: String?): List<String> {
        val key = subId ?: return emptyList()
        val arr = recentBySub.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    /** 保存某订阅源的最近观看顺序（最新在前），当前源同步刷新 UI 的 history */
    private fun saveRecentFor(subId: String, ids: List<String>) {
        try {
            recentBySub.put(subId, JSONArray(ids))
            prefs.edit().putString("recentBySub", recentBySub.toString()).apply()
        } catch (_: Exception) {
        }
        if (subId == activeSubId) history = ids
    }

    /** 最近观看管理：从当前源最近观看中删除一个频道 */
    fun removeRecentChannel(channelId: String) {
        val subId = activeSubId ?: return
        val cur = recentListFor(subId)
        if (channelId !in cur) return
        saveRecentFor(subId, cur.filter { it != channelId })
    }

    /**
     * 最近观看管理：上移（delta = -1）/ 下移（delta = +1）调整顺序；
     * 越界或找不到频道返回 false，否则保存并返回 true。
     */
    fun moveRecentChannel(channelId: String, delta: Int): Boolean {
        val subId = activeSubId ?: return false
        val cur = recentListFor(subId)
        val idx = cur.indexOf(channelId)
        if (idx < 0) return false
        val to = idx + delta
        if (to !in cur.indices) return false
        val next = cur.toMutableList()
        next.removeAt(idx)
        next.add(to, channelId)
        saveRecentFor(subId, next)
        return true
    }

    private fun syncHistoryWithActiveSub() {
        history = recentListFor(activeSubId)
    }

    /** 取该频道上次播放成功的线路序号；线路列表变化时按 URL 重新定位，找不到则回退到第 0 条 */
    fun savedLineIndex(channel: Channel): Int {
        if (channel.lines.isEmpty()) return 0
        val obj = workingLines.optJSONObject(channel.id) ?: return 0
        val url = obj.optString("u", "")
        val idx = obj.optInt("i", -1)
        if (idx in channel.lines.indices && channel.lines[idx].url == url) return idx
        val byUrl = channel.lines.indexOfFirst { it.url == url }
        return if (byUrl >= 0) byUrl else 0
    }

    /** 该线路是点播/宣传片（播放结束）时撤销已保存的成功源记录 */
    fun clearWorkingLine(channel: Channel, index: Int) {
        val obj = workingLines.optJSONObject(channel.id) ?: return
        val savedIdx = obj.optInt("i", -1)
        val savedUrl = obj.optString("u", "")
        val url = channel.lines.getOrNull(index)?.url
        if (savedIdx == index || (url != null && savedUrl == url)) {
            try {
                workingLines.remove(channel.id)
                prefs.edit().putString("workingLines", workingLines.toString()).apply()
            } catch (_: Exception) {
            }
        }
    }

    /** 频道真正出画面后记录当前成功线路（并清除该台的死台记录），下次进入该台优先直接调用 */
    fun saveWorkingLine(channel: Channel, index: Int) {
        val line = channel.lines.getOrNull(index) ?: return
        val prev = workingLines.optJSONObject(channel.id)
        val sameWork = prev != null && prev.optInt("i", -1) == index && prev.optString("u", "") == line.url
        val hadDead = deadChannels.has(channel.id)
        if (hadDead) deadChannels.remove(channel.id)
        if (sameWork && !hadDead) return
        try {
            if (!sameWork) workingLines.put(channel.id, JSONObject().put("i", index).put("u", line.url))
            val ed = prefs.edit()
            if (!sameWork) ed.putString("workingLines", workingLines.toString())
            if (hadDead) ed.putString("deadChannels", deadChannels.toString())
            ed.apply()
        } catch (_: Exception) {
        }
    }

    // ---------------- 死台记忆 ----------------

    private fun linesHash(channel: Channel): String =
        channel.lines.joinToString("\u0001") { it.url }.hashCode().toString()

    /** 是否已记住为死台：线路列表未变且记录未过期（24 小时）才算数 */
    fun isChannelDead(channel: Channel): Boolean {
        val o = deadChannels.optJSONObject(channel.id) ?: return false
        if (o.optString("h") != linesHash(channel)) return false
        return System.currentTimeMillis() - o.optLong("t") < DEAD_TTL_MS
    }

    /** 所有线路都失败后记住该台，下次直接跳过不重新测试 */
    fun markChannelDead(channel: Channel) {
        val h = linesHash(channel)
        val prev = deadChannels.optJSONObject(channel.id)
        val now = System.currentTimeMillis()
        if (prev != null && prev.optString("h") == h && now - prev.optLong("t") < DEAD_TTL_MS) return
        try {
            deadChannels.put(channel.id, JSONObject().put("t", now).put("h", h))
            prefs.edit().putString("deadChannels", deadChannels.toString()).apply()
        } catch (_: Exception) {
        }
    }

    /** 清除单个台的死台记录（手动重试 / 切换内核 / 成功播放时） */
    fun clearChannelDead(channel: Channel) {
        if (!deadChannels.has(channel.id)) return
        try {
            deadChannels.remove(channel.id)
            prefs.edit().putString("deadChannels", deadChannels.toString()).apply()
        } catch (_: Exception) {
        }
    }

    /** 订阅源成功刷新后，清掉该源下所有死台记录，让新线路重新参与测试 */
    private fun clearDeadForSubscription(subId: String) {
        val toRemove = deadChannels.keys().asSequence().filter { it.startsWith("$subId|") }.toList()
        if (toRemove.isEmpty()) return
        try {
            toRemove.forEach { deadChannels.remove(it) }
            prefs.edit().putString("deadChannels", deadChannels.toString()).apply()
        } catch (_: Exception) {
        }
    }

    fun historyChannels(): List<Channel> {
        val map = channels.associateBy { it.id }
        return history.mapNotNull { map[it] }
    }

    fun favoriteChannels(): List<Channel> = channels.filter { it.id in favorites }

    // ---------------- 节目单 ----------------

    fun refreshEpg() {
        val url = settings.epgUrl.trim()
        if (url.isBlank()) {
            epg = emptyMap()
            return
        }
        viewModelScope.launch {
            epgLoading = true
            try {
                val bytes = withContext(Dispatchers.IO) { httpGetBytes(url) }
                val map = withContext(Dispatchers.Default) {
                    val input = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
                        GZIPInputStream(ByteArrayInputStream(bytes))
                    } else ByteArrayInputStream(bytes)
                    EpgParser.parse(input)
                }
                epg = map
            } catch (e: Exception) {
                say("节目单加载失败：${e.message ?: "未知错误"}")
            } finally {
                epgLoading = false
            }
        }
    }

    // ---------------- 网络与缓存 ----------------

    private fun cacheFile(subId: String): File = File(getApplication<Application>().filesDir, "channels_$subId.json")

    private fun readChannelCache(subId: String): List<Channel>? {
        val f = cacheFile(subId)
        if (!f.exists()) return null
        return try {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toChannel() }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeChannelCache(subId: String, list: List<Channel>) {
        try {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            cacheFile(subId).writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    private fun deleteCache(subId: String) {
        try {
            cacheFile(subId).delete()
        } catch (_: Exception) {
        }
    }

    private fun readSourceText(url: String): String {
        if (url.startsWith("file://")) {
            val path = Uri.parse(url).path ?: url.removePrefix("file://")
            return TextCodec.decode(File(path).readBytes())
        }
        return httpGetText(url)
    }

    private fun httpGetText(url: String): String {
        return TextCodec.decode(httpGetBytes(url))
    }

    private fun httpGetBytes(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 25000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android TV) YuanZhiBoTV/1.0")
            setRequestProperty("Accept", "*/*")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val raw = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                out.toByteArray()
            }
            val gz = (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) ||
                conn.contentEncoding?.contains("gzip", ignoreCase = true) == true
            return if (gz) GZIPInputStream(ByteArrayInputStream(raw)).use { it.readBytes() } else raw
        } finally {
            conn.disconnect()
        }
    }

    override fun onCleared() {
        super.onCleared()
    }

    companion object {
        private const val DEAD_TTL_MS = 24 * 60 * 60 * 1000L
        private const val RECENT_MAX = 30
        private const val RECENT_SCHEMA = 2
        const val DEFAULT_PLAYLIST = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
    }
}
