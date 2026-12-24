package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfLinks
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

/** The list of live views: what a file of it may hold, its order, and what is asked of the network for it. */
object WindowViews {
    /** Where the list is published: a push to `main` changes it for every installed unit. */
    const val LIST_URL = "https://raw.githubusercontent.com/bthos/halo-tv/main/presets/window/views.json"

    /** Applied where the bytes are read. */
    const val MAX_BYTES = 64 * 1024
    const val MAX_VIEWS = 48

    private const val ASK_EVERY_MS = 60 * 60 * 1000L
    private const val MORNING = 6 * 60
    private const val DAY = 24 * 60
    private val KEY = Regex("[a-z0-9-]{1,40}")
    /** A published file may carry fields that only a newer APK reads. */
    private val JSON = Json { ignoreUnknownKeys = true }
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

    /** The views in file order. Throws [IllegalArgumentException] for a file that may not be used (AC-17). */
    fun parse(text: String): List<WindowView> {
        val entries = JSON.decodeFromString<List<Entry>>(text)
        require(entries.size in 1..MAX_VIEWS) { "${entries.size} views" }
        val zones = ZoneId.getAvailableZoneIds()
        val keys = HashSet<String>()
        val ids = HashSet<String>()
        return entries.map {
            require(KEY.matches(it.key) && keys.add(it.key)) { "bad or duplicate key ${it.key}" }
            require(fits(it.place, 40) && fits(it.what, 80) && fits(it.source, 60)) { "bad text in ${it.key}" }
            require(VIDEO_ID.matches(it.videoId)) { "bad video id in ${it.key}" }
            require(ids.add(it.videoId)) { "duplicate video id in ${it.key}" }
            require(it.zone in zones) { "unknown zone in ${it.key}" }
            WindowView(it.key, it.place, it.what, it.source, ZoneId.of(it.zone), it.videoId)
        }
    }

    private fun fits(text: String, max: Int) = text.length <= max && text.isNotBlank() && text.none(Char::isISOControl)

    /** [parse], or null for no text or a refused one. */
    fun usable(text: String?): List<WindowView>? = try {
        text?.let(::parse)
    } catch (e: IllegalArgumentException) {
        null
    }

    /** What is kept on the unit: the install that downloaded the list, then the list as received. */
    fun savedText(body: String, installedAtMs: Long): String = "$installedAtMs\n$body"

    /**
     * The list of [saved], or null when there is none or it was saved before the APK now installed (the package's last
     * update time is [installedAtMs]): that APK's bundled list may be the newer one.
     */
    fun usableSaved(saved: String?, installedAtMs: Long): List<WindowView>? {
        val end = saved?.indexOf('\n') ?: return null
        if (end < 0 || saved.substring(0, end) != installedAtMs.toString()) return null
        return usable(saved.substring(end + 1))
    }

    /**
     * [views] by the clock at each place at [nowMs], from 06:00 round to 05:59. Equal times keep their order, and
     * views with no place on the ground come last.
     */
    fun ordered(views: List<WindowView>, nowMs: Long): List<WindowView> {
        val now = Instant.ofEpochMilli(nowMs)
        return views.sortedBy {
            if (it.zone.id == "UTC") {
                DAY
            } else {
                val there = now.atZone(it.zone)
                (there.hour * 60 + there.minute - MORNING).mod(DAY)
            }
        }
    }

    /** Whether to ask for the list again: never asked, an hour since the last answer, or the clock was set back. */
    fun refreshDue(checkedAtMs: Long?, nowMs: Long): Boolean =
        checkedAtMs == null || nowMs < checkedAtMs || nowMs - checkedAtMs >= ASK_EVERY_MS

    /** The stream in the YouTube TV app, the same way as a trailer. */
    fun link(view: WindowView): ShelfLink = requireNotNull(ShelfLinks.trailer(view.videoId))

    fun thumbnail(view: WindowView): String = "https://i.ytimg.com/vi/${view.videoId}/mqdefault_live.jpg"

    /** The clock at the place: «там 09:40», or «UTC 16:40» for a view that has no place on the ground. */
    fun localTime(view: WindowView, nowMs: Long, h24: Boolean): String {
        val time = (if (h24) H24 else H12).format(Instant.ofEpochMilli(nowMs).atZone(view.zone))
        return if (view.zone.id == "UTC") "UTC $time" else "там $time"
    }
}
