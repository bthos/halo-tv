package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfLinks
import dev.xgimitv.home.core.home.keepOrder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One view of the «Окно» list. [key] names the entry for good; [videoId] changes when its stream is replaced. An own
 * view of the user has no place, so no [zone] and no [source].
 */
data class WindowView(
    val key: String,
    val place: String,
    val what: String,
    val source: String,
    val zone: ZoneId?,
    val videoId: String,
) {
    val id: String get() = "window:$key"
    val own: Boolean get() = zone == null
}

/** The list of views: what a file of it may hold, its order, and what is asked of the network for it. */
object WindowViews {
    /** Where the list is published: a push to `main` changes it for every installed unit. */
    const val LIST_URL = "https://raw.githubusercontent.com/bthos/halo-tv/main/presets/window/views.json"

    /** Applied where the bytes are read. */
    const val MAX_BYTES = 64 * 1024
    const val MAX_VIEWS = 48

    private const val ASK_EVERY_MS = 60 * 60 * 1000L
    private const val DAY = 24 * 60
    internal val KEY = Regex("[a-z0-9-]{1,40}")
    /** A published file may carry fields that only a newer APK reads. */
    private val JSON = Json { ignoreUnknownKeys = true }
    internal val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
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
     * Published [views] by the clock at each place at [nowMs], ascending round the 24 hours, starting with the one that
     * reads closest to the clock in [home], the projector's zone; of two equally close, with the one behind. Equal times
     * keep their order, and views with no place on the ground come last.
     */
    fun ordered(views: List<WindowView>, nowMs: Long, home: ZoneId): List<WindowView> {
        val now = Instant.ofEpochMilli(nowMs)
        val homeSeconds = home.rules.getOffset(now).totalSeconds
        // Minutes each place reads ahead of home, round the clock; null off the ground.
        val ahead = views.map { view ->
            view.zone?.takeIf { it.id != "UTC" }
                ?.let { ((it.rules.getOffset(now).totalSeconds - homeSeconds) / 60).mod(DAY) }
        }
        var first = 0
        var nearest = Int.MAX_VALUE
        for (minutes in ahead) {
            if (minutes == null) continue
            // Twice the distance, plus one for a place ahead: the place behind wins a tie.
            val rank = if (minutes <= DAY / 2) minutes * 2 + 1 else (DAY - minutes) * 2
            if (rank < nearest) {
                nearest = rank
                first = minutes
            }
        }
        return views.indices
            .sortedBy { i -> ahead[i]?.let { (it - first).mod(DAY) } ?: DAY }
            .map(views::get)
    }

    /**
     * Every view of the screen, hidden ones included: the published ones by local time, then the [own] ones as added.
     * [order] is the order of ids the user left, null on a fresh open.
     */
    fun listed(
        published: List<WindowView>,
        own: List<OwnView>,
        order: List<String>?,
        nowMs: Long,
        home: ZoneId,
    ): List<WindowView> =
        keepOrder(ordered(published, nowMs, home) + own.map(WindowOwn::view), order) { it.id }

    /** [listed] without the hidden presets. They are hidden after ordering, so a restored one is back in its place. */
    fun visible(listed: List<WindowView>, hidden: Set<String>): List<WindowView> =
        listed.filterNot { !it.own && it.key in hidden }

    /** Whether to ask for the list again: never asked, an hour since the last answer, or the clock was set back. */
    fun refreshDue(checkedAtMs: Long?, nowMs: Long): Boolean =
        checkedAtMs == null || nowMs < checkedAtMs || nowMs - checkedAtMs >= ASK_EVERY_MS

    /** The stream in the YouTube TV app, the same way as a trailer. */
    fun link(view: WindowView): ShelfLink = requireNotNull(ShelfLinks.trailer(view.videoId))

    fun thumbnail(view: WindowView): String =
        "https://i.ytimg.com/vi/${view.videoId}/${if (view.own) "mqdefault" else "mqdefault_live"}.jpg"

    /** The clock at the place: «там 09:40», «UTC 16:40» for a view off the ground, nothing for an own view. */
    fun localTime(view: WindowView, nowMs: Long, h24: Boolean): String {
        val zone = view.zone ?: return ""
        val time = (if (h24) H24 else H12).format(Instant.ofEpochMilli(nowMs).atZone(zone))
        return if (zone.id == "UTC") "UTC $time" else "там $time"
    }
}
