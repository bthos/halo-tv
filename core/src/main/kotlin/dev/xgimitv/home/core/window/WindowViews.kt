package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfLinks
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One live view of the «Окно» list. [key] names the entry for good; [videoId] changes when its stream is replaced. */
data class WindowView(
    val key: String,
    val place: String,
    val what: String,
    val source: String,
    val zone: ZoneId,
    val videoId: String,
) {
    val id: String get() = "window:$key"
}

/** The preset of live views, and what the list asks of YouTube for each. */
object WindowViews {
    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val H24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val H12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    @Serializable
    private class Entry(
        val key: String,
        val place: String,
        val what: String,
        val source: String,
        val zone: String,
        val videoId: String,
    )

    /** The views in file order. Throws [IllegalArgumentException] for a file that may not ship (AC-9). */
    fun parse(text: String): List<WindowView> {
        val entries = Json.decodeFromString<List<Entry>>(text)
        require(entries.isNotEmpty()) { "no views" }
        val keys = HashSet<String>()
        val ids = HashSet<String>()
        return entries.map {
            require(listOf(it.key, it.place, it.what, it.source).none(String::isBlank)) { "blank text in ${it.key}" }
            require(keys.add(it.key)) { "duplicate key ${it.key}" }
            require(VIDEO_ID.matches(it.videoId)) { "bad video id in ${it.key}" }
            require(ids.add(it.videoId)) { "duplicate video id in ${it.key}" }
            val zone = try {
                ZoneId.of(it.zone)
            } catch (e: DateTimeException) {
                throw IllegalArgumentException("unknown zone in ${it.key}", e)
            }
            WindowView(it.key, it.place, it.what, it.source, zone, it.videoId)
        }
    }

    /** The stream in the YouTube TV app, the same way as a trailer. */
    fun link(view: WindowView): ShelfLink = requireNotNull(ShelfLinks.trailer(view.videoId))

    fun thumbnail(view: WindowView): String = "https://i.ytimg.com/vi/${view.videoId}/mqdefault_live.jpg"

    /** The clock at the place: «там 09:40», or «UTC 16:40» for a view that has no place on the ground. */
    fun localTime(view: WindowView, nowMs: Long, h24: Boolean): String {
        val time = (if (h24) H24 else H12).format(Instant.ofEpochMilli(nowMs).atZone(view.zone))
        return if (view.zone.id == "UTC") "UTC $time" else "там $time"
    }
}
