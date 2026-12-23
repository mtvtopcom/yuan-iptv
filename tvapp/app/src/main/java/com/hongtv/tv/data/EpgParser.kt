package com.hongtv.tv.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object EpgParser {

    private val formats = listOf(
        "yyyyMMddHHmmss Z",
        "yyyyMMddHHmm Z",
        "yyyyMMddHHmmss",
        "yyyyMMddHHmm"
    )

    private fun parseTime(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        val v = s.trim()
        for (f in formats) {
            try {
                val df = SimpleDateFormat(f, Locale.US)
                if (!f.contains("Z")) df.timeZone = TimeZone.getTimeZone("UTC")
                return df.parse(v)?.time ?: 0L
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    fun parse(input: InputStream): Map<String, List<EpgProgram>> {
        val result = HashMap<String, MutableList<EpgProgram>>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(InputStreamReader(input, Charsets.UTF_8))

            val now = System.currentTimeMillis()
            val windowStart = now - 24 * 3600_000L
            val windowEnd = now + 72 * 3600_000L

            var channelKey = ""
            var startMs = 0L
            var endMs = 0L
            var title: String? = null
            var desc: String? = null
            var inProgramme = false
            var reading: String? = null
            val text = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase()) {
                            "programme" -> {
                                inProgramme = true
                                channelKey = parser.getAttributeValue(null, "channel") ?: ""
                                startMs = parseTime(parser.getAttributeValue(null, "start"))
                                endMs = parseTime(parser.getAttributeValue(null, "stop"))
                                title = null
                                desc = null
                            }
                            "title" -> if (inProgramme) {
                                reading = "title"
                                text.setLength(0)
                            }
                            "desc" -> if (inProgramme) {
                                reading = "desc"
                                text.setLength(0)
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (reading != null) text.append(parser.text ?: "")
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase()) {
                            "title" -> if (reading == "title") {
                                title = text.toString().trim().ifBlank { null }
                                reading = null
                            }
                            "desc" -> if (reading == "desc") {
                                desc = text.toString().trim().take(120).ifBlank { null }
                                reading = null
                            }
                            "programme" -> {
                                if (inProgramme) {
                                    inProgramme = false
                                    if (channelKey.isNotBlank() && startMs > 0 && endMs > startMs) {
                                        if (endMs >= windowStart && startMs <= windowEnd) {
                                            title?.let { t ->
                                                val list = result.getOrPut(channelKey) { ArrayList() }
                                                if (list.size < 200) {
                                                    list.add(EpgProgram(t, startMs, endMs, desc ?: ""))
                                                }
                                            }
                                        }
                                    }
                                }
                                reading = null
                            }
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        result.values.forEach { it.sortBy { p -> p.startMs } }
        return result
    }
}
