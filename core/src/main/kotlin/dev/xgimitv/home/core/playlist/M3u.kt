package dev.xgimitv.home.core.playlist

import dev.xgimitv.home.core.shelf.ShelfLink

data class Channel(val name: String, val group: String, val logoUrl: String?, val url: String)

/**
 * M3U as public playlists write it: a BOM, CRLF, junk lines, commas inside quoted attributes. Only stream addresses
 * pass: no torrent, file or script scheme can reach a player (AC-11).
 */
object M3uParser {
    private const val NO_GROUP = "Без группы"
    private val STREAM = Regex("(?i)(https?|rtsp|rtmp|udp|rtp)://\\S+")
    private val ADDRESS = Regex("[A-Za-z][A-Za-z0-9+.-]*:.*")
    private val ATTRIBUTE = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")

    private class Info(val name: String, val group: String, val logoUrl: String?)

    /** Stops reading at [limit] channels. */
    fun parse(lines: Sequence<String>, limit: Int = 5000): List<Channel> {
        val channels = ArrayList<Channel>()
        if (limit <= 0) return channels
        var info: Info? = null
        var extGroup: String? = null
        for (raw in lines) {
            val line = raw.trim().removePrefix("\uFEFF")
            when {
                line.startsWith("#EXTINF:") -> {
                    info = info(line)
                    extGroup = null
                }
                line.startsWith("#EXTGRP:") -> extGroup = line.substringAfter(':').trim().ifEmpty { null }
                line.startsWith("#") || !ADDRESS.matches(line) -> Unit
                else -> {
                    val current = info
                    info = null
                    if (current != null && STREAM.matches(line)) {
                        val group = current.group.ifEmpty { extGroup ?: NO_GROUP }
                        channels += Channel(current.name, group, current.logoUrl, line)
                        if (channels.size >= limit) break
                    }
                }
            }
        }
        return channels
    }

    private fun info(line: String): Info {
        // The name follows the first comma that is outside quotes.
        var quoted = false
        var comma = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') quoted = !quoted
            if (c == ',' && !quoted) {
                comma = i
                break
            }
        }
        val head = if (comma < 0) line else line.substring(0, comma)
        var tvgName = ""
        var group = ""
        var logo: String? = null
        for (match in ATTRIBUTE.findAll(head)) {
            val value = match.groupValues[2].trim()
            when (match.groupValues[1]) {
                "tvg-name" -> tvgName = value
                "group-title" -> group = value
                "tvg-logo" -> logo = value.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            }
        }
        val name = tvgName.ifEmpty { if (comma < 0) "" else line.substring(comma + 1).trim() }
        return Info(name.ifEmpty { "Без названия" }, group, logo)
    }
}

object ChannelGroups {
    /** The channels of all sources by group title, in the order first seen; duplicates stay. */
    fun group(sources: List<List<Channel>>): List<Pair<String, List<Channel>>> {
        val groups = LinkedHashMap<String, MutableList<Channel>>()
        for (source in sources) for (channel in source) groups.getOrPut(channel.group) { ArrayList() } += channel
        return groups.map { it.key to it.value }
    }
}

object StreamLink {
    /** For whatever external player takes video; the shelf plays nothing itself. */
    fun of(channel: Channel): ShelfLink = ShelfLink(channel.url, packageName = null, mimeType = "video/*")
}
