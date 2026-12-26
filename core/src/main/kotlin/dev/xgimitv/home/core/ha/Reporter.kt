package dev.xgimitv.home.core.ha

/** What the `screen` sensor says; the owner's template helper reads these words (tech-plan D-15). */
enum class HaScreen(val wire: String) { ON("on"), SCREENSAVER("screensaver"), OFF("off") }

/** Fired on HA's event bus with `event_data` = {[key]: [value]}. */
data class HaEvent(val type: String, val key: String, val value: String)

data class Snapshot(val screen: HaScreen, val foreground: String, val freeRamMb: Long, val version: String)

/** One go at HA. [lastGasp]: sent into the sleep, never tried again (D-12). */
data class Report(val sensors: Snapshot?, val events: List<HaEvent>, val lastGasp: Boolean = false)

/** [sensors]: HA took all four; [events]: how many of the report's, from the first. */
data class Delivery(val sensors: Boolean, val events: Int, val route: HaRoute?, val cleartext: Boolean)

/**
 * What to report and when (AC-3, AC-4): the screen, what is in front and the events waiting to go. Times are
 * `elapsedRealtime`. It sends nothing itself: ask [next], send, hand the result to [delivered]. One thread only.
 */
class Reporter(private val version: String, private var screen: HaScreen) {
    private class Queued(val event: HaEvent, val atMs: Long)

    private val queue = ArrayDeque<Queued>()
    private var foreground = UNKNOWN

    /** The app Halo TV opened and has not come back from. */
    private var opened: String? = null

    /** The last sensors HA took; null: send them all. */
    private var sent: Snapshot? = null
    private var sentAtMs = 0L
    private var attemptedAtMs: Long? = null

    /** A report did not arrive: nothing goes until [online], nor before [retryAtMs] (D-17). */
    private var held = false
    private var retryAtMs = 0L

    /** The screen went off and that has not been sent yet. */
    private var lastGaspDue = false

    fun screen(state: HaScreen, nowMs: Long) {
        if (state == screen) return
        val wasOff = screen == HaScreen.OFF
        screen = state
        lastGaspDue = state == HaScreen.OFF
        // What has not gone out is not sent into the sleep, nor after it.
        if (wasOff || lastGaspDue) queue.clear()
        if (wasOff) {
            sent = null
            held = false
            retryAtMs = 0
        }
        add("xgimi_screen", "state", state.wire, nowMs)
    }

    fun openedApp(packageName: String, nowMs: Long) {
        foreground = packageName
        opened = packageName
        add("xgimi_app_opened", "package", packageName, nowMs)
    }

    fun selectedInput(input: String, nowMs: Long) {
        foreground = input
        opened = null
        add("xgimi_input_selected", "input", input, nowMs)
    }

    /** Restored after a process death: the app is still open, and was reported then. */
    fun wasOpened(packageName: String) {
        opened = packageName
    }

    /** Halo TV is in front. */
    fun front(nowMs: Long) {
        foreground = HaIdentity.DEVICE_NAME
        opened?.let { add("xgimi_app_closed", "package", it, nowMs) }
        opened = null
    }

    /** Halo TV left the front. Past it, what is there is not known; our screensaver does not count. */
    fun covered() {
        if (screen == HaScreen.ON && foreground == HaIdentity.DEVICE_NAME) foreground = UNKNOWN
    }

    /** What is due now, or null. [freeRamMb] is read only when the sensors go. */
    fun next(nowMs: Long, freeRamMb: () -> Long): Report? {
        if (screen == HaScreen.OFF) {
            if (!lastGaspDue) return null
            return Report(snapshot(freeRamMb()), queue.map { it.event }, lastGasp = true)
        }
        while (queue.isNotEmpty() && nowMs - queue.first().atMs > EVENT_LIFE_MS) queue.removeFirst()
        if (held || nowMs < retryAtMs) return null
        val sensors = if (nowMs >= sensorsAtMs()) snapshot(freeRamMb()) else null
        if (sensors == null && queue.isEmpty()) return null
        return Report(sensors, queue.map { it.event })
    }

    fun delivered(report: Report, result: Delivery, nowMs: Long) {
        if (report.lastGasp) {
            lastGaspDue = false
            queue.clear()
            return
        }
        repeat(result.events) { queue.removeFirst() }
        if (report.sensors != null) {
            attemptedAtMs = nowMs
            if (result.sensors) {
                sent = report.sensors
                sentAtMs = nowMs
            }
        }
        if (report.sensors != null && !result.sensors || result.events < report.events.size) {
            held = true
            retryAtMs = nowMs + SPACING_MS
        }
    }

    /** A check got through: what was held may go. */
    fun online() {
        held = false
    }

    /** When to ask [next] again; not after now: at once. Null: nothing happens by time alone. */
    fun wakeAtMs(): Long? = when {
        screen == HaScreen.OFF -> 0L.takeIf { lastGaspDue }
        held -> null
        queue.isNotEmpty() -> retryAtMs
        else -> maxOf(retryAtMs, sensorsAtMs())
    }

    /** At least [SPACING_MS] after the last attempt; unchanged ones as a heartbeat (D-15). Free RAM is no change (D-11). */
    private fun sensorsAtMs(): Long {
        val spaced = attemptedAtMs?.plus(SPACING_MS) ?: 0
        val last = sent
        val changed = last == null || last.screen != screen || last.foreground != foreground
        return if (changed) spaced else maxOf(spaced, sentAtMs + HEARTBEAT_MS)
    }

    private fun snapshot(freeRamMb: Long) = Snapshot(screen, foreground, freeRamMb, version)

    private fun add(type: String, key: String, value: String, nowMs: Long) {
        queue.addLast(Queued(HaEvent(type, key, value), nowMs))
    }

    private companion object {
        const val UNKNOWN = "unknown"
        const val SPACING_MS = 5_000L
        const val HEARTBEAT_MS = 60_000L
        const val EVENT_LIFE_MS = 60_000L
    }
}
