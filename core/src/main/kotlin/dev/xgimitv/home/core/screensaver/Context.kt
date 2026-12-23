package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.SavedTitles
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleSource

/** What was open before. [title] is set only when its backdrop is on the device; otherwise the app alone is known. */
data class ContextPick(
    val packageName: String,
    val appName: String,
    val title: ShelfTitle?,
    val atMs: Long,
)

object ContextPicker {
    const val FRESH_MS = 6L * 60 * 60 * 1000

    /**
     * The latest of the launch history and «Продолжить» within [FRESH_MS]; a title wins over its own app being opened
     * again. [installed] maps package to label, [excluded] are hidden apps and the launcher, [backdrops] the keys of
     * titles whose picture is cached; [enabled] is the «Предложения» switch.
     */
    fun pick(
        nowMs: Long,
        events: List<LaunchEvent>,
        continued: List<SavedTitle>,
        installed: Map<String, String>,
        excluded: Set<String>,
        backdrops: Set<String>,
        enabled: Boolean,
    ): ContextPick? {
        if (!enabled) return null
        fun usable(pkg: String, atMs: Long) = pkg in installed && pkg !in excluded && nowMs - atMs <= FRESH_MS
        val opened = continued
            .filter { saved ->
                val pkg = saved.openedWith
                pkg != null && usable(pkg, saved.atMs) &&
                    // TMDB names and pictures are not shown past six months.
                    (saved.title.source != TitleSource.TMDB || nowMs - saved.fetchedAtMs <= SavedTitles.TMDB_KEEP_MS)
            }
            .maxByOrNull { it.atMs }
        val event = events.filter { usable(it.packageName, it.atMs) }.maxByOrNull { it.atMs }
        if (opened != null && (event == null || event.packageName == opened.openedWith || event.atMs <= opened.atMs)) {
            val pkg = opened.openedWith!!
            val title = opened.title.takeIf { it.key in backdrops && it.name.isNotEmpty() }
            // Without a picture only the app is named, and then by its latest launch, as Home names it.
            val atMs = if (title == null && event?.packageName == pkg) maxOf(opened.atMs, event.atMs) else opened.atMs
            return ContextPick(pkg, installed.getValue(pkg), title, atMs)
        }
        return event?.let { ContextPick(it.packageName, installed.getValue(it.packageName), null, it.atMs) }
    }
}
