package com.hongtv.tv.data

import org.json.JSONArray
import org.json.JSONObject

data class StreamLine(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

data class Channel(
    val id: String,
    val group: String,
    val name: String,
    val epgKey: String = "",
    val logoUrl: String = "",
    val number: Int,
    val lines: List<StreamLine>
)

data class Subscription(
    val id: String,
    val name: String,
    val url: String,
    val intervalHours: Int = 1,
    val lastUpdated: Long = 0L,
    val groupCount: Int = 0,
    val channelCount: Int = 0
)

data class EpgProgram(
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val desc: String = ""
)

fun Channel.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("group", group)
    put("name", name)
    put("epgKey", epgKey)
    put("logoUrl", logoUrl)
    put("number", number)
    put("lines", JSONArray().apply {
        lines.forEach { line ->
            put(JSONObject().apply {
                put("url", line.url)
                put("headers", JSONObject(line.headers))
            })
        }
    })
}

fun JSONObject.toChannel(): Channel {
    val lineArr = optJSONArray("lines") ?: JSONArray()
    val lines = ArrayList<StreamLine>(lineArr.length())
    for (i in 0 until lineArr.length()) {
        val o = lineArr.optJSONObject(i) ?: continue
        val url = o.optString("url")
        if (url.isBlank()) continue
        val h = o.optJSONObject("headers")
        val headers = HashMap<String, String>()
        if (h != null) {
            for (k in h.keys()) headers[k] = h.optString(k)
        }
        lines.add(StreamLine(url, headers))
    }
    return Channel(
        id = optString("id"),
        group = optString("group", "未分组"),
        name = optString("name"),
        epgKey = optString("epgKey"),
        logoUrl = optString("logoUrl"),
        number = optInt("number", 1),
        lines = lines
    )
}

fun Subscription.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("url", url)
    put("intervalHours", intervalHours)
    put("lastUpdated", lastUpdated)
    put("groupCount", groupCount)
    put("channelCount", channelCount)
}

fun JSONObject.toSubscription(): Subscription = Subscription(
    id = optString("id"),
    name = optString("name"),
    url = optString("url"),
    intervalHours = optInt("intervalHours", 1),
    lastUpdated = optLong("lastUpdated", 0L),
    groupCount = optInt("groupCount", 0),
    channelCount = optInt("channelCount", 0)
)
