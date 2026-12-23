package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-10: no limit by default; a duration the owner chose applies per day part and not while music is on. */
class RunLimitTest {
    private val settings = ScreensaverSettings(dayMinutes = 60, nightMinutes = 20)
    private val start = 1_000_000L

    @Test
    fun eachDayPartHasItsOwnDuration() {
        val limit = RunLimit(start)
        assertEquals(50 * MIN, limit.remainingMs(start + 10 * MIN, DayPart.EVENING, settings))
        assertEquals(50 * MIN, limit.remainingMs(start + 10 * MIN, DayPart.MORNING, settings))
        assertEquals(10 * MIN, limit.remainingMs(start + 10 * MIN, DayPart.NIGHT, settings))
        assertTrue(limit.remainingMs(start + 60 * MIN, DayPart.DAY, settings)!! <= 0)
    }

    @Test
    fun aNightThatBeginsDuringARunAppliesTheNightLimitAtOnce() {
        assertTrue(RunLimit(start).remainingMs(start + 30 * MIN, DayPart.NIGHT, settings)!! <= 0)
    }

    @Test
    fun byDefaultARunNeverEnds() {
        for (part in DayPart.entries) {
            assertNull(RunLimit(start).remainingMs(start + 24 * HOUR, part, ScreensaverSettings()), "$part")
        }
    }

    @Test
    fun theTimerStartsAgainWhenMusicModeEnds() {
        var limit = RunLimit(start)
        limit = limit.tick(start + 50 * MIN, musicActive = true)
        limit = limit.tick(start + 3 * HOUR, musicActive = true)
        assertEquals(60 * MIN, limit.remainingMs(start + 3 * HOUR, DayPart.DAY, settings))
        limit = limit.tick(start + 3 * HOUR + 10 * MIN, musicActive = false)
        assertEquals(50 * MIN, limit.remainingMs(start + 3 * HOUR + 10 * MIN, DayPart.DAY, settings))
    }
}
