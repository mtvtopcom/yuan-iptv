package com.hongtv.tv.data

import java.util.Locale

/**
 * 通用播放列表解析器：
 * - M3U / M3U8（#EXTINF / #EXTGRP / #EXTVLCOPT，含 url|User-Agent=xxx&Referer=yyy）
 * - TXT 直播源清单（每行纯 URL、频道名+URL 逗号/空格/制表符/竖线分隔、
 *   「分组,频道名,URL」三列、「序号,频道名,URL」、「分组,#genre#」分组标记行、或带 #EXTINF 的 .txt）
 * - PLS（[playlist] / FileN= / TitleN=）
 * - XSPF（<playlist><track><location><title>）
 * - ASX（<asx><entry><ref href=><title>）
 * - 单条直播流地址（http/https/rtmp/rtsp/udp/rtp/srt 等）
 *
 * 解析按文件内容自动识别，不依赖文件扩展名，因此 .txt / .m3u / .m3u8 / 无后缀均可导入。
 */
object M3uParser {

    private val attrRegex = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")
    private val urlStartRegex = Regex("(?i)(?:https?|rtmps?|rtsps?|udp|rtp|srt|mmsh?|mms)://")
    private val numericRegex = Regex("\\d+")

    private data class Pending(
        val name: String,
        val group: String,
        val epgKey: String,
        val logo: String,
        val headers: MutableMap<String, String>
    )

    /** 合并同分组同台名的多条线路，保持首次出现顺序 */
    private class Builder(private val subId: String) {
        private val merged = LinkedHashMap<String, MutableChannel>()
        private val groupCounter = HashMap<String, Int>()

        fun add(
            name: String,
            group: String,
            epgKey: String,
            logo: String,
            url: String,
            headers: Map<String, String>
        ) {
            val cleanName = name.trim().ifBlank { nameFromUrl(url) }
            val cleanGroup = group.trim().ifBlank { "未分组" }
            val key = "$cleanGroup\u0001$cleanName"
            val existing = merged[key]
            if (existing != null) {
                if (existing.lines.none { it.url == url }) {
                    existing.lines.add(StreamLine(url, headers.toMap()))
                }
                return
            }
            val number = (groupCounter[cleanGroup] ?: 0) + 1
            groupCounter[cleanGroup] = number
            merged[key] = MutableChannel(
                id = "$subId|$cleanGroup|$cleanName",
                group = cleanGroup,
                name = cleanName,
                epgKey = epgKey,
                logoUrl = logo,
                number = number,
                lines = mutableListOf(StreamLine(url, headers.toMap()))
            )
        }

        fun build(): List<Channel> {
            val channels = merged.values.map { mc ->
                Channel(
                    id = mc.id,
                    group = mc.group,
                    name = mc.name,
                    epgKey = mc.epgKey,
                    logoUrl = mc.logoUrl,
                    number = mc.number,
                    lines = mc.lines
                )
            }
            // 按分组权重稳定排序：央视→卫视→地方→港澳台→国际→其余，同分组内保持原文件顺序
            val groupOrder = LinkedHashMap<String, Int>()
            channels.forEach { ch ->
                groupOrder.putIfAbsent(ch.group, groupOrder.size)
            }
            val sortedGroups = groupOrder.keys.sortedWith(compareBy { groupSortWeight(it) })
            val groupRank = sortedGroups.withIndex().associate { (i, g) -> g to i }
            return channels.sortedWith(compareBy { groupRank[it.group] ?: Int.MAX_VALUE })
        }

        /** 分组排序权重：央视 0、卫视 1、地方 2、港澳台 3、国际 4、其余 5 */
        private fun groupSortWeight(group: String): Int {
            val g = group.lowercase()
            return when {
                g.contains("央视") || g.contains("cctv") || g.contains("中央") -> 0
                g.contains("卫视") || g.contains("satellite") -> 1
                g.contains("频道") && !g.contains("超清") && !g.contains("儿童") && !g.contains("卡通") -> 2
                g.contains("港") || g.contains("澳") || g.contains("台湾") || g.contains("taiwan") -> 3
                g.contains("国际") || g.contains("japan") || g.contains("korea") || g.contains("usa") || g.contains("uk") -> 4
                else -> 5
            }
        }
    }

    private class MutableChannel(
        val id: String,
        val group: String,
        val name: String,
        val epgKey: String,
        val logoUrl: String,
        val number: Int,
        val lines: MutableList<StreamLine>
    )

    fun parse(subId: String, text: String): List<Channel> {
        val clean = text.removePrefix("\uFEFF")
        val head = clean.take(512).trimStart()
        val builder = Builder(subId)
        when {
            head.startsWith("[playlist]", ignoreCase = true) -> parsePls(clean, builder)
            head.startsWith("<?xml", ignoreCase = true) ||
                head.startsWith("<playlist", ignoreCase = true) ||
                head.startsWith("<asx", ignoreCase = true) -> parseXml(clean, builder)
            else -> parseLines(clean, builder)
        }
        return builder.build()
    }

    /** M3U / M3U8 / TXT 行式清单 */
    private fun parseLines(text: String, builder: Builder) {
        var pendingName: String? = null
        var pendingGroup = ""
        var pendingEpg = ""
        var pendingLogo = ""
        var pendingHeaders = LinkedHashMap<String, String>()
        var extGroup: String? = null
        // 「分组,#genre#」标记行设置的当前分组，后续频道沿用直到下一个分组标记
        var genreGroup = ""

        fun resetPending() {
            pendingName = null
            pendingGroup = ""
            pendingEpg = ""
            pendingLogo = ""
            pendingHeaders = LinkedHashMap()
            extGroup = null
        }

        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue

            // 「分组,#genre#」分组标记（DIYP / TVBox 等 TXT 源常见格式），必须在 # 注释过滤之前识别
            val genreIdx = line.indexOf("#genre#", ignoreCase = true)
            if (genreIdx >= 0) {
                genreGroup = line.substring(0, genreIdx).trim().trimEnd(',', '，', '|').trim()
                resetPending()
                continue
            }
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                resetPending()
                val attrs = HashMap<String, String>()
                attrRegex.findAll(line).forEach { m ->
                    attrs[m.groupValues[1].lowercase(Locale.ROOT)] = m.groupValues[2]
                }
                pendingName = nameAfterComma(line) ?: attrs["tvg-name"]?.takeIf { it.isNotBlank() }
                pendingGroup = attrs["group-title"] ?: attrs["tvg-group"] ?: ""
                pendingEpg = attrs["tvg-id"] ?: ""
                pendingLogo = attrs["tvg-logo"] ?: ""
                continue
            }
            if (line.startsWith("#EXTGRP:", ignoreCase = true)) {
                extGroup = line.substringAfter(":").trim()
                continue
            }
            if (line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                val opt = line.substringAfter(":").trim()
                val idx = opt.indexOf('=')
                if (idx > 0) {
                    val key = opt.substring(0, idx).trim().lowercase(Locale.ROOT)
                    val value = opt.substring(idx + 1).trim()
                    when (key) {
                        "http-user-agent" -> pendingHeaders["User-Agent"] = value
                        "http-referrer", "http-referer" -> pendingHeaders["Referer"] = value
                        "http-origin" -> pendingHeaders["Origin"] = value
                    }
                }
                continue
            }
            if (line.startsWith("#")) continue

            val match = urlStartRegex.find(line)
            if (match == null) {
                resetPending()
                continue
            }
            val prefix = line.substring(0, match.range.first).trim()
            val rawUrls = splitMultiUrls(line.substring(match.range.first))
            if (rawUrls.isEmpty()) {
                resetPending()
                continue
            }

            // 行内「频道名,地址」/「分组,频道名,地址」/「序号,频道名,地址」
            val inline = parseInlinePrefix(prefix)
            val name = pendingName?.takeIf { it.isNotBlank() }
                ?: inline.name?.takeIf { it.isNotBlank() }
                ?: nameFromUrl(rawUrls.first())
            val group = pendingGroup.ifBlank { extGroup ?: "" }.ifBlank { inline.group }.ifBlank { genreGroup }
            // 同一行用 # / ; / $ / | 拼接的多条地址都归到同一频道的多条线路
            rawUrls.forEach { raw ->
                val (url, urlHeaders) = splitUrlHeaders(raw)
                if (url.isBlank()) return@forEach
                val headers = LinkedHashMap<String, String>().apply {
                    putAll(pendingHeaders)
                    putAll(urlHeaders)
                }
                builder.add(name, group, pendingEpg, pendingLogo, url, headers)
            }
            resetPending()
        }
    }

    /** PLS 播放列表 */
    private fun parsePls(text: String, builder: Builder) {
        val files = HashMap<Int, String>()
        val titles = HashMap<Int, String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim()
            when {
                key.startsWith("File", ignoreCase = true) -> {
                    val n = key.substring(4).toIntOrNull()
                    if (n != null && urlStartRegex.containsMatchIn(value)) files[n] = value
                }
                key.startsWith("Title", ignoreCase = true) -> {
                    val n = key.substring(5).toIntOrNull()
                    if (n != null) titles[n] = value
                }
            }
        }
        for (n in files.keys.sorted()) {
            val url = files[n] ?: continue
            val (cleanUrl, headers) = splitUrlHeaders(url)
            val name = titles[n]?.takeIf { it.isNotBlank() } ?: nameFromUrl(cleanUrl)
            builder.add(name, "", "", "", cleanUrl, headers)
        }
    }

    /** XSPF / ASX 播放列表 */
    private fun parseXml(text: String, builder: Builder) {
        val blockRegex = Regex("<(track|entry)\\b[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE)
        val locationRegex = Regex("<location\\b[^>]*>([\\s\\S]*?)</location>", RegexOption.IGNORE_CASE)
        val titleRegex = Regex("<title\\b[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
        val refRegex = Regex("<ref\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        val groupRegex = Regex("<(?:group|annotation)\\b[^>]*>([\\s\\S]*?)</(?:group|annotation)>", RegexOption.IGNORE_CASE)

        blockRegex.findAll(text).forEach { block ->
            val body = block.groupValues[2]
            val url = locationRegex.find(body)?.groupValues?.getOrNull(1)?.let { xmlUnescape(it.trim()) }
                ?: refRegex.find(body)?.groupValues?.getOrNull(1)?.let { xmlUnescape(it.trim()) }
                ?: return@forEach
            if (!urlStartRegex.containsMatchIn(url)) return@forEach
            val name = titleRegex.find(body)?.groupValues?.getOrNull(1)?.let { xmlUnescape(it.trim()) }
                ?.takeIf { it.isNotBlank() } ?: nameFromUrl(url)
            val group = groupRegex.find(body)?.groupValues?.getOrNull(1)?.let { xmlUnescape(it.trim()) }.orEmpty()
            val (cleanUrl, headers) = splitUrlHeaders(url)
            builder.add(name, group, "", "", cleanUrl, headers)
        }
    }

    private data class InlineName(val name: String?, val group: String)

    /** 解析 URL 之前的名称部分，支持「台名,」「分组,台名,」「序号,台名,」「台名|」「台名 」等 */
    private fun parseInlinePrefix(raw: String): InlineName {
        if (raw.isBlank()) return InlineName(null, "")
        val parts = raw.split(',', '\t').map { it.trim().trimEnd('|', ':', ';', '-') }
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return InlineName(null, "")
        return when {
            parts.size >= 3 && parts[0].matches(numericRegex) ->
                InlineName(parts[1], "")
            parts.size >= 2 && !parts[0].matches(numericRegex) ->
                InlineName(parts[1], parts[0])
            parts.size == 2 && parts[0].matches(numericRegex) ->
                InlineName(parts[1], "")
            else -> InlineName(parts[0], "")
        }
    }

    /** 取 EXTINF 行最后一个引号外的逗号之后的内容作为频道名 */
    private fun nameAfterComma(line: String): String? {
        var inQuote = false
        var lastComma = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') inQuote = !inQuote
            else if (c == ',' && !inQuote) lastComma = i
        }
        if (lastComma < 0 || lastComma == line.length - 1) return null
        return line.substring(lastComma + 1).trim().ifBlank { null }
    }

    /** 拆分同一行用 # / ; / $ / | 拼接的多条地址；仅当分隔符后紧跟协议头才切分，避免误伤 URL 参数或 Referer 头 */
    private fun splitMultiUrls(raw: String): List<String> {
        val schemeStarts = urlStartRegex.findAll(raw).map { it.range.first }.toList()
        if (schemeStarts.size <= 1) return listOf(raw.trimEnd('#')).filter { it.isNotBlank() }
        val cuts = schemeStarts.drop(1).mapNotNull { start ->
            val pos = start - 1
            if (pos >= 0 && raw[pos] in "#;$|") pos else null
        }
        if (cuts.isEmpty()) return listOf(raw.trimEnd('#')).filter { it.isNotBlank() }
        val parts = mutableListOf<String>()
        var from = 0
        for (cut in cuts) {
            parts.add(raw.substring(from, cut).trim())
            from = cut + 1
        }
        parts.add(raw.substring(from).trim())
        return parts.map { it.trimEnd('#') }.filter { it.isNotBlank() }
    }

    /** 支持 url|User-Agent=xxx&Referer=yyy 形式 */
    private fun splitUrlHeaders(raw: String): Pair<String, Map<String, String>> {
        val pipe = raw.indexOf('|')
        if (pipe <= 0) return raw to emptyMap()
        val url = raw.substring(0, pipe)
        val headers = LinkedHashMap<String, String>()
        raw.substring(pipe + 1).split('&').forEach { part ->
            val i = part.indexOf('=')
            if (i > 0) {
                headers[part.substring(0, i).trim()] = part.substring(i + 1).trim()
            }
        }
        return url to headers
    }

    /** 纯 URL 行兜底命名：优先取路径末段，其次取主机名 */
    private fun nameFromUrl(url: String): String {
        val afterScheme = url.substringAfter("://", url)
        val host = afterScheme.substringBefore('/').substringAfterLast('@').substringBefore(':')
        val path = afterScheme.substringAfter('/', "").substringBefore('?').substringBefore('#')
        val last = path.trimEnd('/').substringAfterLast('/')
        val candidate = listOf(last, host).firstOrNull { part ->
            part.isNotBlank() && part.length <= 48 && !part.matches(Regex("(?:\\d+\\.){3}\\d+"))
        } ?: host
        val decoded = runCatching { java.net.URLDecoder.decode(candidate, "UTF-8") }.getOrDefault(candidate)
        val withoutExt = decoded.replace(
            Regex("(?i)\\.(m3u8?|ts|flv|mp4|mov|mkv|aac|mp3|sdp|asx|pls|txt|json)$"),
            ""
        ).trim()
        return (withoutExt.ifBlank { decoded }.ifBlank { "未命名频道" }).take(48)
    }

    private fun xmlUnescape(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("<![CDATA[") && s.endsWith("]]>")) {
            s = s.removePrefix("<![CDATA[").removeSuffix("]]>")
        }
        return s.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace(Regex("&#(\\d+);")) { m ->
                runCatching { m.groupValues[1].toInt().toChar().toString() }.getOrDefault(m.value)
            }
    }
}
