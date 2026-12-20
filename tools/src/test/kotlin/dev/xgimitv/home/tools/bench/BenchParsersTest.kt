package dev.xgimitv.home.tools.bench

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The `am start -W` fixtures are captures from the XK03H (2026-12-20, `adb shell`, line ends normalised to LF; the CRLF test
 * puts them back): a COLD start of a spike app, and Projectivy brought to the front (HOT, TotalTime 0, with the "not started"
 * warning line). `UNKNOWN (0)` is the shape the stock launcher returns on the unit while Projectivy takes the task back.
 */
class BenchParsersTest {
    private val cold = """
        Starting: Intent { cmp=dev.xgimitv.home.spike.c/dev.xgimitv.home.spike.MainActivity }
        Status: ok
        LaunchState: COLD
        Activity: dev.xgimitv.home.spike.c/dev.xgimitv.home.spike.MainActivity
        TotalTime: 733
        WaitTime: 735
        Complete
    """.trimIndent()

    private val hotBroughtToFront = """
        Starting: Intent { cmp=com.spocky.projengmenu/.ui.home.MainActivity }
        Warning: Activity not started, its current task has been brought to the front
        Status: ok
        LaunchState: HOT
        Activity: com.spocky.projengmenu/.ui.home.MainActivity
        TotalTime: 0
        WaitTime: 21
        Complete
    """.trimIndent()

    @Test
    fun parsesAColdStart() {
        val s = assertNotNull(AmStartParser.parse(cold))
        assertEquals("COLD", s.launchState)
        assertEquals(733, s.totalTimeMs)
        assertEquals(735, s.waitTimeMs)
        assertTrue(s.usableColdStart)
    }

    @Test
    fun adbOnWindowsEmitsCrLf() {
        assertTrue(assertNotNull(AmStartParser.parse(cold.replace("\n", "\r\n"))).usableColdStart)
    }

    @Test
    fun hotStartsAreParsedButNeverCountAsCold() {
        val s = assertNotNull(AmStartParser.parse(cold.replace("COLD", "HOT")))
        assertFalse(s.usableColdStart)
    }

    @Test
    fun aTaskBroughtToTheFrontIsParsedAndIsNotACold() {
        val s = assertNotNull(AmStartParser.parse(hotBroughtToFront.replace("\n", "\r\n")))
        assertEquals("HOT", s.launchState)
        assertEquals(21, s.waitTimeMs)
        assertFalse(s.usableColdStart)
    }

    @Test
    fun unknownStateWithZeroTotalTimeIsNotUsable() {
        // What Projectivy returned on 2026-12-18: LaunchState: UNKNOWN (0), TotalTime: 0. The stock launcher returns it too.
        val text = cold.replace("LaunchState: COLD", "LaunchState: UNKNOWN (0)").replace("TotalTime: 733", "TotalTime: 0")
        val s = assertNotNull(AmStartParser.parse(text))
        assertFalse(s.usableColdStart)
    }

    @Test
    fun failedOrEmptyOutputIsNull() {
        assertNull(AmStartParser.parse(""))
        assertNull(AmStartParser.parse("Error type 3\nError: Activity class {x/.Y} does not exist."))
        assertNull(AmStartParser.parse(cold.replace("Status: ok", "Status: timeout")))
    }

    @Test
    fun percentileUsesNearestRank() {
        val v = listOf(50, 10, 40, 20, 30, 60, 70, 80, 90, 100)
        assertEquals(50, Stats.percentile(v, 50))
        assertEquals(90, Stats.percentile(v, 90))
        assertEquals(100, Stats.percentile(v, 100))
        assertEquals(7, Stats.percentile(listOf(7), 50))
    }

    @Test
    fun percentileOfNothingIsAnError() {
        assertFailsWith<IllegalArgumentException> { Stats.percentile(emptyList(), 50) }
    }

    // Excerpt of the real `dumpsys meminfo` from the XK03H, 2026-12-19, including the repeated OOM section.
    private val meminfo = """
        Applications Memory Usage (in Kilobytes):
        Total PSS by process:
            256,941K: ru.twicker.lampa (pid 1389 / activities)
            121,161K: com.google.android.webview:sandboxed_process0:org.chromium.content.app.SandboxedProcessService0:0 (pid 1549)
             87,288K: com.spocky.projengmenu (pid 1943 / activities)
             35,717K: com.google.android.katniss:interactor (pid 1801)

        Total PSS by OOM adjustment:
            300,000K: Foreground
                999,999K: ru.twicker.lampa (pid 1389 / activities)

        Total RAM: 1,737,740K (status normal)
         Free RAM:   251,715K (   22,459K cached pss +   187,396K cached kernel +    41,860K free)
         Used RAM: 1,623,763K (1,338,335K used pss +   285,428K kernel)
    """.trimIndent()

    @Test
    fun readsPssOfAProcessFromTheFirstSectionOnly() {
        assertEquals(87_288, MeminfoParser.processPssKb(meminfo, "com.spocky.projengmenu"))
        assertEquals(256_941, MeminfoParser.processPssKb(meminfo, "ru.twicker.lampa"))
    }

    @Test
    fun matchesTheWholeProcessNameIncludingSuffix() {
        assertEquals(35_717, MeminfoParser.processPssKb(meminfo, "com.google.android.katniss:interactor"))
        assertNull(MeminfoParser.processPssKb(meminfo, "com.google.android.katniss"))
    }

    @Test
    fun readsFreeRam() {
        assertEquals(251_715, MeminfoParser.freeRamKb(meminfo))
    }
}
