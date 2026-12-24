package dev.xgimitv.home.core.screensaver

/** The networked features of the screensaver, each with its own switch. */
enum class NetFeature { SCENE_VIDEO, COVER_LINKS, WEATHER, LYRICS }

/** Every request of the screensaver goes through [run]; with a switch off the request is not made at all. */
class NetworkGate(private val switches: () -> NetworkSwitches) {
    fun allows(feature: NetFeature): Boolean {
        val now = switches()
        return now.master && when (feature) {
            NetFeature.SCENE_VIDEO -> now.sceneVideo
            NetFeature.COVER_LINKS -> now.coverLinks
            NetFeature.WEATHER -> now.weather
            NetFeature.LYRICS -> now.lyrics
        }
    }

    /** Null when the switches forbid [feature]. */
    fun <T : Any> run(feature: NetFeature, request: () -> T): T? = if (allows(feature)) request() else null
}

/** Short connect and stall timeouts; a whole download has no limit. */
object NetworkLimits {
    const val CONNECT_TIMEOUT_MS = 5_000
    const val STALL_TIMEOUT_MS = 5_000
}

/** The wait after failed attempts: 30 s, doubling up to 15 min. */
data class Retry(private val failures: Int = 0, private val notBeforeMs: Long = 0) {
    fun failed(nowMs: Long): Retry {
        val count = minOf(failures + 1, MAX_COUNT)
        return Retry(count, nowMs + minOf(FIRST_MS shl (count - 1), LONGEST_MS))
    }

    fun succeeded(): Retry = Retry()

    fun allowed(nowMs: Long): Boolean = nowMs >= notBeforeMs

    private companion object {
        const val FIRST_MS = 30_000L
        const val LONGEST_MS = 15 * 60_000L
        const val MAX_COUNT = 6
    }
}
