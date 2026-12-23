package dev.xgimitv.home.core.screensaver

/**
 * How long a run lasts when the owner chose a duration: the limit of the current day part, counted from [sinceMs];
 * none while music is on.
 */
data class RunLimit(val sinceMs: Long) {
    /** Call on every tick: while music mode is on the count starts over. */
    fun tick(nowMs: Long, musicActive: Boolean): RunLimit = if (musicActive) RunLimit(nowMs) else this

    /** Null: no limit. Zero or less: the run is over. */
    fun remainingMs(nowMs: Long, part: DayPart, settings: ScreensaverSettings): Long? {
        val minutes = if (part == DayPart.NIGHT) settings.nightMinutes else settings.dayMinutes
        return minutes?.let { sinceMs + it * 60_000L - nowMs }
    }
}
