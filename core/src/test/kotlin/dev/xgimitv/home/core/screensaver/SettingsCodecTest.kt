package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.config.ConfigParser
import dev.xgimitv.home.core.config.ConfigResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-18: the settings and their defaults, what survives a reboot, and the development block of `config.json`. */
class SettingsCodecTest {
    private fun decode(json: String) = SettingsCodec.decode(json)

    @Test
    fun theDefaultsAreTheOnesTheSpecNames() {
        val s = ScreensaverSettings()
        assertEquals(false, s.homeOnly)
        assertNull(s.pinned)
        assertEquals(23 * 60, s.schedule.nightStartMin)
        assertEquals(6 * 60, s.schedule.nightEndMin)
        assertEquals(100, s.dayMax)
        assertEquals(25, s.nightMax)
        // AC-10: no limit unless the owner sets one.
        assertNull(s.dayMinutes)
        assertNull(s.nightMinutes)
        assertEquals(ClockMode.NIGHT, s.clock)
        assertEquals(8, s.reasonSec)
        assertEquals(false, s.cardsAtNight)
        assertEquals(false, s.cardsWithMusic)
        assertEquals(true, s.messages)
        assertEquals(ScreenOffMode.ASK, s.screenOff)
        assertEquals(60, s.promptDelaySec)
        assertEquals(NetworkSwitches(master = true, sceneVideo = true, coverLinks = true), s.network)
    }

    @Test
    fun everyValueSurvivesASaveAndALoad() {
        val changed = ScreensaverSettings(
            homeOnly = true,
            pinned = SceneId.FIRE,
            schedule = DaySchedule(nightStartMin = 30, nightEndMin = 7 * 60 + 30),
            dayMax = 60,
            nightMax = 10,
            dayMinutes = 30,
            nightMinutes = 15,
            clock = ClockMode.NEVER,
            reasonSec = 30,
            cardsAtNight = true,
            cardsWithMusic = true,
            messages = false,
            screenOff = ScreenOffMode.AUTO,
            promptDelaySec = 300,
            network = NetworkSwitches(master = false, sceneVideo = false, coverLinks = false),
        )
        val loaded = decode(SettingsCodec.encode(changed))
        assertEquals(changed, loaded.settings)
        assertEquals(emptyList(), loaded.warnings)
    }

    @Test
    fun aValueOutsideTheOfferedStepsKeepsTheDefaultAndSaysSo() {
        val d = decode(
            """{"night_max":90,"day_max":55,"day_minutes":7,"night_start":"12:00","night_end":"06:10",
               "reason_seconds":5,"prompt_seconds":1,"scene":"music","clock":"sometimes"}""",
        )
        assertEquals(ScreensaverSettings(), d.settings)
        for (key in listOf("night_max", "day_max", "day_minutes", "night_start", "night_end", "reason_seconds", "prompt_seconds", "scene", "clock")) {
            assertTrue(d.warnings.any { key in it }, "no warning for $key in ${d.warnings}")
        }
    }

    @Test
    fun theNightWindowMayStartAfterMidnight() {
        val s = decode("""{"night_start":"02:00","night_end":"10:00"}""").settings
        assertEquals(DaySchedule(nightStartMin = 120, nightEndMin = 600), s.schedule)
    }

    @Test
    fun neverIsATimeLimitValue() {
        val base = ScreensaverSettings(dayMinutes = 60, nightMinutes = 20)
        val s = SettingsCodec.decode("""{"day_minutes":"never","night_minutes":120}""", base).settings
        assertNull(s.dayMinutes)
        assertEquals(120, s.nightMinutes)
    }

    @Test
    fun unknownKeysAreIgnoredAndABrokenTextKeepsTheBase() {
        val base = ScreensaverSettings(nightMax = 40)
        assertEquals(base, SettingsCodec.decode("""{"from_a_later_version":true}""", base).settings)
        assertEquals(base, SettingsCodec.decode("not json", base).settings)
    }

    @Test
    fun whatWasSetOnTheTvWinsOverTheConfigBlockKeyByKey() {
        val config = (ConfigParser.parse("""{"schema":1,"screensaver":{"night_max":10,"clock":"always"}}""") as ConfigResult.Valid).config
        val effective = SettingsCodec.decode("""{"clock":"never"}""", config.screensaver).settings
        assertEquals(10, effective.nightMax)
        assertEquals(ClockMode.NEVER, effective.clock)
    }

    @Test
    fun aBadConfigBlockNeverBlocksHome() {
        val result = ConfigParser.parse("""{"schema":1,"columns":5,"screensaver":[1]}""") as ConfigResult.Valid
        assertEquals(5, result.config.columns)
        assertEquals(ScreensaverSettings(), result.config.screensaver)
        assertTrue(result.warnings.any { "screensaver" in it })

        val value = ConfigParser.parse("""{"schema":1,"screensaver":{"night_max":99}}""") as ConfigResult.Valid
        assertTrue(value.warnings.any { "screensaver" in it && "night_max" in it }, value.warnings.toString())
    }
}
