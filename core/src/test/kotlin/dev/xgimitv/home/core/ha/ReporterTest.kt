package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant AC-2, AC-3, AC-4: what is reported and when (tech-plan D-11, D-12, D-15). */
class ReporterTest {
    private val reporter = Reporter("1.0", HaScreen.ON)

    private fun next(atMs: Long) = reporter.next(atMs) { 512 }

    /** What is due at [atMs], delivered in full. */
    private fun send(atMs: Long): Report {
        val report = checkNotNull(next(atMs)) { "nothing due at $atMs" }
        reporter.delivered(report, Delivery(report.sensors != null, report.events.size, HaRoute.OWN_ADDRESS, false), atMs)
        return report
    }

    private fun fail(atMs: Long): Report {
        val report = checkNotNull(next(atMs)) { "nothing due at $atMs" }
        reporter.delivered(report, Delivery(false, 0, null, false), atMs)
        return report
    }

    private fun Report.foreground() = checkNotNull(sensors).foreground

    private fun screenEvent(state: String) = HaEvent("xgimi_screen", "state", state)

    private fun closed(pkg: String) = HaEvent("xgimi_app_closed", "package", pkg)

    @Test
    fun theFirstReportIsTheWholeSnapshotWithoutEvents() {
        val report = send(0)
        assertEquals(Snapshot(HaScreen.ON, "unknown", 512, "1.0"), report.sensors)
        assertTrue(report.events.isEmpty())
    }

    @Test
    fun changesAreAtLeastFiveSecondsApartAndTheLastOneWins() {
        send(0)
        reporter.openedApp("a.one", 1_000)
        // An event does not wait for the sensors.
        val opened = send(1_000)
        assertNull(opened.sensors)
        assertEquals(listOf(HaEvent("xgimi_app_opened", "package", "a.one")), opened.events)
        reporter.openedApp("a.two", 2_000)
        send(2_000)
        assertNull(next(4_999))
        assertEquals(5_000L, reporter.wakeAtMs())
        assertEquals("a.two", send(5_000).foreground())
        assertNull(next(11_000))
    }

    @Test
    fun heartbeatOnlyWhileTheScreenIsOn() {
        send(0)
        assertNull(next(59_999))
        assertEquals(60_000L, reporter.wakeAtMs())
        send(60_000)
        reporter.screen(HaScreen.SCREENSAVER, 70_000)
        assertEquals(listOf(screenEvent("screensaver")), send(70_000).events)
        // Awake under the screensaver too.
        assertEquals(HaScreen.SCREENSAVER, send(130_000).sensors?.screen)
        reporter.screen(HaScreen.OFF, 140_000)
        send(140_000)
        assertNull(next(200_000))
        assertNull(reporter.wakeAtMs())
    }

    @Test
    fun screenOffSendsOnceAtOnceThenNothing() {
        send(0)
        reporter.openedApp("a.one", 500)
        reporter.screen(HaScreen.OFF, 1_000)
        val off = send(1_000)
        assertTrue(off.lastGasp)
        assertEquals(HaScreen.OFF, off.sensors?.screen)
        // What had not gone out yet is not sent into the sleep.
        assertEquals(listOf(screenEvent("off")), off.events)
        reporter.online()
        assertNull(next(100_000))
    }

    @Test
    fun aFailedScreenOffSendIsNotReplayed() {
        send(0)
        reporter.screen(HaScreen.OFF, 10_000)
        // The hub records no error for a last gasp.
        assertTrue(fail(10_000).lastGasp)
        reporter.online()
        assertNull(next(20_000))
        assertNull(reporter.wakeAtMs())
        reporter.screen(HaScreen.ON, 500_000)
        val woken = send(500_000)
        assertEquals(listOf(screenEvent("on")), woken.events)
        assertEquals(false, woken.lastGasp)
    }

    @Test
    fun afterWakeTheSnapshotIsSentUntilItArrives() {
        send(0)
        reporter.screen(HaScreen.OFF, 10_000)
        fail(10_000)
        reporter.screen(HaScreen.ON, 100_000)
        fail(100_000)
        reporter.online()
        assertNull(next(104_999))
        val report = send(105_000)
        // Unchanged since before the sleep, and sent all the same.
        assertEquals(Snapshot(HaScreen.ON, "unknown", 512, "1.0"), report.sensors)
        assertEquals(listOf(screenEvent("on")), report.events)
    }

    @Test
    fun aFailureHoldsEverythingUntilHaIsReached() {
        send(0)
        reporter.openedApp("a.one", 10_000)
        fail(10_000)
        reporter.front(12_000)
        assertNull(next(50_000))
        assertNull(reporter.wakeAtMs())
        reporter.online()
        val report = send(50_000)
        assertEquals("Halo TV", report.foreground())
        assertEquals(listOf(HaEvent("xgimi_app_opened", "package", "a.one"), closed("a.one")), report.events)
    }

    @Test
    fun whatAPartlyDeliveredReportLeftStaysQueued() {
        send(0)
        reporter.openedApp("a.one", 10_000)
        reporter.front(10_000)
        val report = checkNotNull(next(10_000))
        reporter.delivered(report, Delivery(true, 1, HaRoute.OWN_ADDRESS, false), 10_000)
        reporter.online()
        assertEquals(listOf(closed("a.one")), send(15_000).events)
    }

    @Test
    fun anUndeliveredEventIsDroppedAfterAMinute() {
        send(0)
        reporter.openedApp("a.one", 10_000)
        fail(10_000)
        reporter.online()
        val report = send(70_001)
        assertTrue(report.events.isEmpty())
        assertEquals("a.one", report.foreground())
    }

    @Test
    fun leavingPastHaloTvIsUnknown() {
        send(0)
        reporter.front(10_000)
        assertEquals("Halo TV", send(10_000).foreground())
        reporter.covered()
        assertEquals("unknown", send(20_000).foreground())
    }

    @Test
    fun whatHaloTvOpenedStaysInFrontWhenItIsCovered() {
        reporter.front(0)
        send(0)
        reporter.openedApp("a.one", 10_000)
        reporter.covered()
        assertEquals("a.one", send(10_000).foreground())
    }

    @Test
    fun ourScreensaverDoesNotCountAsLeaving() {
        reporter.front(0)
        send(0)
        reporter.screen(HaScreen.SCREENSAVER, 10_000)
        reporter.covered()
        assertEquals("Halo TV", send(10_000).foreground())
    }

    @Test
    fun returningEmitsAppClosedOnce() {
        reporter.front(0)
        send(0)
        reporter.openedApp("a.one", 10_000)
        send(10_000)
        reporter.covered()
        reporter.front(60_000)
        assertEquals(listOf(closed("a.one")), send(60_000).events)
        reporter.front(70_000)
        assertNull(next(70_000))
    }

    @Test
    fun anAppOpenedBeforeTheProcessDiedIsStillClosed() {
        reporter.wasOpened("a.one")
        reporter.front(0)
        assertEquals(listOf(closed("a.one")), send(0).events)
    }

    @Test
    fun appsNotOpenedByHaloTvEmitNothing() {
        reporter.front(0)
        send(0)
        reporter.covered()
        reporter.front(30_000)
        assertNull(next(30_000))
    }

    @Test
    fun anInputIsSelectedAndNeverClosed() {
        reporter.front(0)
        send(0)
        reporter.selectedInput("hdmi1", 10_000)
        val report = send(10_000)
        assertEquals(listOf(HaEvent("xgimi_input_selected", "input", "hdmi1")), report.events)
        assertEquals("hdmi1", report.foreground())
        reporter.covered()
        reporter.front(20_000)
        assertTrue(send(20_000).events.isEmpty())
    }
}
