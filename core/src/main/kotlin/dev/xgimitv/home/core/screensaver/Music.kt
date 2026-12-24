package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.system.Playback

/** One media session as the adapter saw it. [hasArt]: the metadata carries a cover bitmap. */
data class SessionTrack(
    val packageName: String,
    val playback: Playback,
    val title: String?,
    val artist: String? = null,
    val album: String? = null,
    val hasArt: Boolean = false,
    val artUri: String? = null,
    val durationMs: Long? = null,
    val playhead: Playhead? = null,
)

/**
 * Music mode. It begins with the first playing session that has a title and ends [HOLD_MS] after it stops playing.
 * [sinceMs] is when this mode began; a pause or a new track within it does not move it.
 */
data class MusicState(
    val track: SessionTrack? = null,
    val sinceMs: Long = 0,
    private val pausedAtMs: Long? = null,
) {
    val paused: Boolean get() = pausedAtMs != null

    fun active(nowMs: Long): Boolean = track != null && (pausedAtMs == null || nowMs - pausedAtMs < HOLD_MS)

    /** [sessions] in the system's priority order. */
    fun reduce(sessions: List<SessionTrack>, nowMs: Long): MusicState {
        val playing = sessions.firstOrNull { it.playback == Playback.PLAYING && !it.title.isNullOrBlank() }
        return when {
            playing != null -> MusicState(playing, if (active(nowMs)) sinceMs else nowMs)
            track == null || !active(nowMs) -> MusicState()
            pausedAtMs == null -> copy(pausedAtMs = nowMs)
            else -> this
        }
    }

    companion object {
        const val HOLD_MS = 2 * 60_000L
    }
}

/** Where the cover of a track comes from. A link is fetched only when «Обложки по ссылке» allows it. */
sealed interface CoverArt {
    data object Metadata : CoverArt

    data class Link(val url: String) : CoverArt

    data object None : CoverArt

    companion object {
        fun of(track: SessionTrack, linksAllowed: Boolean): CoverArt {
            val uri = track.artUri
            return when {
                track.hasArt -> Metadata
                linksAllowed && uri != null && (uri.startsWith("https://") || uri.startsWith("http://")) -> Link(uri)
                else -> None
            }
        }
    }
}
