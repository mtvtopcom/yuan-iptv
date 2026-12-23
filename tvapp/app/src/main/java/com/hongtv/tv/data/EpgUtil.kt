package com.hongtv.tv.data

fun Map<String, List<EpgProgram>>.programsFor(channel: Channel): List<EpgProgram> {
    if (channel.epgKey.isNotBlank()) {
        val direct = this[channel.epgKey]
        if (!direct.isNullOrEmpty()) return direct
    }
    return this[channel.name] ?: emptyList()
}

fun List<EpgProgram>.currentAt(now: Long): EpgProgram? =
    firstOrNull { now >= it.startMs && now < it.endMs }

fun List<EpgProgram>.nextAt(now: Long): EpgProgram? =
    firstOrNull { it.startMs > now }
