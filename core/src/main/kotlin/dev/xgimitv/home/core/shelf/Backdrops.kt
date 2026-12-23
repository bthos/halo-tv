package dev.xgimitv.home.core.shelf

/** [fetch] are the titles whose picture is missing; [delete] are file names nothing should keep. */
data class BackdropPlan(val fetch: List<SavedTitle>, val delete: Set<String>)

/**
 * The pictures of what is in «Продолжить», for the screensaver. A file goes when its title leaves the list or its
 * metadata is older than TMDB allows.
 */
object Backdrops {
    private val UNSAFE = Regex("[^A-Za-z0-9_.-]")

    fun fileName(titleKey: String): String = titleKey.replace(UNSAFE, "-") + ".jpg"

    fun plan(continued: List<SavedTitle>, files: Set<String>, nowMs: Long): BackdropPlan {
        val current = current(continued, nowMs)
        val wanted = current.mapTo(HashSet()) { fileName(it.title.key) }
        return BackdropPlan(
            fetch = current.filter { it.title.backdropUrl != null && fileName(it.title.key) !in files },
            delete = files - wanted,
        )
    }

    /** The keys of the titles whose picture can be shown. */
    fun available(continued: List<SavedTitle>, files: Set<String>, nowMs: Long): Set<String> =
        current(continued, nowMs).filter { fileName(it.title.key) in files }.mapTo(HashSet()) { it.title.key }

    private fun current(continued: List<SavedTitle>, nowMs: Long) = continued.filter {
        it.title.source != TitleSource.TMDB || nowMs - it.fetchedAtMs <= SavedTitles.TMDB_KEEP_MS
    }
}
