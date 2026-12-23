package dev.xgimitv.home.core.rtve

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.HOUR
import dev.xgimitv.home.core.TestTime.MIN
import dev.xgimitv.home.core.text.RuText
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** media-shelf AC-14, AC-20. RTVE sends Madrid wall-clock time with no offset. */
class RtveTimeTest {
    @Test
    fun madridWinterAndSummer() {
        assertEquals(TestTime.utc(2026, 12, 23, 8, 55), RtveTime.parse("23-12-2026 09:55:00"))
        assertEquals(TestTime.utc(2026, 7, 15, 19, 0), RtveTime.parse("15-07-2026 21:00:00"))
        assertNull(RtveTime.parse("soon"))
        assertNull(RtveTime.parse(""))
        assertNull(RtveTime.parse("31-02-2026 10:00:00"))
    }

    @Test
    fun theClockChanges() {
        // 29 March 2026: 02:00 jumps to 03:00.
        assertEquals(TestTime.utc(2026, 3, 29, 0, 30), RtveTime.parse("29-03-2026 01:30:00"))
        assertEquals(TestTime.utc(2026, 3, 29, 1, 30), RtveTime.parse("29-03-2026 03:30:00"))
        assertEquals(TestTime.utc(2026, 3, 29, 1, 30), RtveTime.parse("29-03-2026 02:30:00"), "a time in the gap moves forward")
        // 25 October 2026: 03:00 falls back to 02:00; the first 02:30 is taken.
        assertEquals(TestTime.utc(2026, 10, 25, 0, 30), RtveTime.parse("25-10-2026 02:30:00"))
        assertEquals(TestTime.utc(2026, 10, 25, 2, 30), RtveTime.parse("25-10-2026 03:30:00"))
    }

    private fun programme(title: String, from: String, to: String) =
        Programme(title, RtveTime.parse(from)!!, RtveTime.parse(to)!!)

    private fun channel(now: Programme?, next: Programme?) = LiveChannel("tv1", "La 1", null, "1688877", now, next)

    @Test
    fun aProgrammeOverMidnight() {
        val late = programme("Кино", "23-12-2026 23:30:00", "24-12-2026 01:00:00")
        assertEquals(90 * MIN, late.endMs - late.startMs)
        val view = LiveView.of(channel(late, null), RtveTime.parse("24-12-2026 00:15:00")!!)
        assertEquals(LiveView.OnAir("Кино", late.endMs, progress = 0.5f, next = null), view)
    }

    @Test
    fun shownInTheDeviceZone() {
        assertEquals("21:00", RuText.clock(RtveTime.parse("23-12-2026 22:00:00")!!, ZoneId.of("Europe/London")))
    }

    @Test
    fun pastItsEndTheProgrammeMayHaveChanged() {
        val first = programme("Telediario 2", "23-12-2026 21:00:00", "23-12-2026 22:00:00")
        val second = programme("Кино", "23-12-2026 22:00:00", "23-12-2026 23:00:00")
        val la1 = channel(first, second)

        assertEquals(LiveView.OnAir("Telediario 2", first.endMs, 0.5f, second), LiveView.of(la1, first.startMs + 30 * MIN))
        assertEquals(LiveView.OnAir("Кино", second.endMs, 0.25f, null), LiveView.of(la1, first.endMs + 15 * MIN))
        assertEquals(LiveView.MayHaveChanged("Telediario 2"), LiveView.of(la1, second.endMs + HOUR))
        assertEquals(LiveView.Unknown, LiveView.of(channel(null, null), first.startMs))
    }
}
