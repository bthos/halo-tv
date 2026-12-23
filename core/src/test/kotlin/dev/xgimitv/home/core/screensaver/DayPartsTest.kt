package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import dev.xgimitv.home.core.TestTime.UTC
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** AC-7: four day parts, a night window that is a setting, midnight wrap and daylight saving. */
class DayPartsTest {
    private val madrid = ZoneId.of("Europe/Madrid")
    private val schedule = DaySchedule()

    private fun at(hour: Int, minute: Int, s: DaySchedule = schedule) = DayParts.at(TestTime.utc(2026, 12, 19, hour, minute), UTC, s)

    private fun local(month: Int, day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, madrid).toInstant().toEpochMilli()

    @Test
    fun theDefaultBoundariesAreInclusiveAtTheStart() {
        assertEquals(DayPart.NIGHT, at(5, 59))
        assertEquals(DayPart.MORNING, at(6, 0))
        assertEquals(DayPart.MORNING, at(10, 59))
        assertEquals(DayPart.DAY, at(11, 0))
        assertEquals(DayPart.DAY, at(17, 59))
        assertEquals(DayPart.EVENING, at(18, 0))
        assertEquals(DayPart.EVENING, at(22, 59))
        assertEquals(DayPart.NIGHT, at(23, 0))
        assertEquals(DayPart.NIGHT, at(0, 0))
    }

    @Test
    fun aNightThatStartsAfterMidnightLeavesTheHoursBeforeItToTheEvening() {
        val late = DaySchedule(nightStartMin = 2 * 60, nightEndMin = 4 * 60)
        assertEquals(DayPart.EVENING, at(23, 30, late))
        assertEquals(DayPart.EVENING, at(1, 59, late))
        assertEquals(DayPart.NIGHT, at(2, 0, late))
        assertEquals(DayPart.MORNING, at(4, 0, late))
    }

    @Test
    fun anEarlyNightAndALateMorningMoveTheNeighbours() {
        val s = DaySchedule(nightStartMin = 20 * 60, nightEndMin = 10 * 60)
        assertEquals(DayPart.EVENING, at(19, 59, s))
        assertEquals(DayPart.NIGHT, at(20, 0, s))
        assertEquals(DayPart.NIGHT, at(9, 59, s))
        assertEquals(DayPart.MORNING, at(10, 0, s))
        assertEquals(DayPart.DAY, at(11, 0, s))
    }

    @Test
    fun theSceneFollowsABoundaryOnlyOnceThePaletteHasCrossed() {
        val night = TestTime.utc(2026, 12, 19, 23, 0)
        val since = night - HOUR
        fun scene(at: Long, from: Long = since) = DayParts.sceneAt(at, from, UTC, schedule)
        assertEquals(DayPart.EVENING, scene(night))
        assertEquals(DayPart.EVENING, scene(night + Fades.DAYPART_MS + Fades.SCENE_MS))
        assertEquals(DayPart.NIGHT, scene(night + MIN))
        // A run that begins after the boundary has no palette to wait for.
        assertEquals(DayPart.NIGHT, scene(night + 1_000, from = night + 1_000))
    }

    @Test
    fun theNextChangeCrossesMidnight() {
        val now = TestTime.utc(2026, 12, 19, 23, 10)
        assertEquals(TestTime.utc(2026, 12, 20, 6, 0), DayParts.nextChange(now, UTC, schedule))
        assertEquals(TestTime.utc(2026, 12, 19, 23, 0), DayParts.nextChange(now - 20 * MIN, UTC, schedule))
    }

    @Test
    fun theSpringNightIsAnHourShorter() {
        val before = local(3, 28, 23, 30)
        val next = DayParts.nextChange(before, madrid, schedule)
        assertEquals(local(3, 29, 6, 0), next)
        assertEquals(5 * HOUR + 30 * MIN, next - before)
    }

    @Test
    fun aBoundaryInTheSkippedHourHappensWhenTheClockJumps() {
        // 02:00 does not exist on 2026-03-29 in Madrid: the clock goes from 01:59 to 03:00.
        val s = DaySchedule(nightStartMin = 2 * 60, nightEndMin = 6 * 60)
        val before = local(3, 29, 1, 59)
        assertEquals(DayPart.EVENING, DayParts.at(before, madrid, s))
        assertEquals(before + MIN, DayParts.nextChange(before, madrid, s))
        assertEquals(DayPart.NIGHT, DayParts.at(before + MIN, madrid, s))
    }

    @Test
    fun theRepeatedAutumnHourStaysNight() {
        val s = DaySchedule(nightStartMin = 2 * 60, nightEndMin = 6 * 60)
        val first = local(10, 25, 2, 30)
        assertEquals(DayPart.NIGHT, DayParts.at(first, madrid, s))
        assertEquals(DayPart.NIGHT, DayParts.at(first + HOUR, madrid, s))
    }
}
