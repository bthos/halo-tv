package dev.xgimitv.home.core.system

enum class Playback { PLAYING, PAUSED, OTHER }

data class SessionState(val packageName: String, val playback: Playback)

enum class ResumeStep { PLAY, WAIT, STOP }

/**
 * «Продолжить» on an app that drops its media session in the background: wait, for a bounded time, until that app has a
 * session again. The caller sends play once on [ResumeStep.PLAY] and then stops watching.
 */
class ResumeWait(private val packageName: String, private val startedAtMs: Long) {
    fun step(sessions: List<SessionState>, nowMs: Long): ResumeStep {
        if (nowMs - startedAtMs >= TIMEOUT_MS) return ResumeStep.STOP
        val own = sessions.filter { it.packageName == packageName }
        return when {
            own.any { it.playback == Playback.PLAYING } -> ResumeStep.STOP
            own.any { it.playback == Playback.PAUSED } -> ResumeStep.PLAY
            else -> ResumeStep.WAIT
        }
    }

    companion object {
        /** A cold start of a video app on a weak device. */
        const val TIMEOUT_MS = 15_000L
    }
}
