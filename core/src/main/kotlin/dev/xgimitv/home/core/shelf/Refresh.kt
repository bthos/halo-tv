package dev.xgimitv.home.core.shelf

/** A cached value and how its last refresh went: a failure keeps what was there. */
data class Feed<T>(val value: T? = null, val refreshedAtMs: Long? = null, val failing: Boolean = false) {
    fun after(result: T?, nowMs: Long): Feed<T> = if (result != null) Feed(result, nowMs) else copy(failing = true)
}

enum class FeedKind { NOW_NEXT, CATALOGUE, TMDB, PLAYLIST }

/** [quiet] covers a running game, music mode and the screensaver. */
data class Situation(val firstFrameDrawn: Boolean, val launcherVisible: Boolean, val shelfFocused: Boolean, val quiet: Boolean)

/** When the shelf may use the network (AC-1, AC-21). Nothing before the first frame or in a quiet mode. */
object RefreshPolicy {
    private const val NOW_NEXT_MS = 15L * 60 * 1000
    private const val SLOW_MS = 6L * 60 * 60 * 1000

    /** [lastAttemptMs] is the last try, so a failing source is not hammered. [opened]: the user opened the row. */
    fun due(kind: FeedKind, lastAttemptMs: Long?, nowMs: Long, s: Situation, opened: Boolean = false): Boolean {
        if (!s.firstFrameDrawn || s.quiet) return false
        if (opened) {
            if (kind == FeedKind.NOW_NEXT) return true
        } else if (!s.launcherVisible || s.shelfFocused) {
            return false
        }
        val interval = if (kind == FeedKind.NOW_NEXT) NOW_NEXT_MS else SLOW_MS
        return lastAttemptMs == null || nowMs - lastAttemptMs >= interval
    }
}
