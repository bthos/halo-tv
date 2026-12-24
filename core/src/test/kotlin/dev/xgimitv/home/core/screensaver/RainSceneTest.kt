package dev.xgimitv.home.core.screensaver

import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** AC-27, UX D7: rain is chosen only by the owner. These pin the choice; the look was accepted on the mockup. */
class RainSceneTest {
    private val rain = ScreensaverSettings(pinned = SceneId.RAIN)

    private fun route(hour: Int, settings: ScreensaverSettings = rain, broken: Set<SceneId> = emptySet()) =
        SceneRouter.route(
            SceneContext(Instant.parse("2026-01-01T00:00:00Z").toEpochMilli() + hour * 3_600_000L, ZoneOffset.UTC, settings, broken = broken),
        )

    @Test
    fun aPinnedRainIsShownAtAnyHourUnderTheCapOfThatHour() {
        val day = route(12)
        assertEquals(SceneId.RAIN, day.scene)
        assertFalse(day.fallback)
        assertNull(day.reason)
        assertEquals(ClockSpot.TOP_RIGHT, route(1).clock)
        assertEquals(0.25f, route(1).cap)
    }

    @Test
    fun autoNeverChoosesRain() {
        for (hour in 0..23) assertFalse(route(hour, ScreensaverSettings()).scene == SceneId.RAIN, "at $hour")
    }

    @Test
    fun aRainThatCannotBeDrawnLeavesThePlainClock() {
        assertEquals(SceneId.PLAIN_CLOCK, route(12, broken = setOf(SceneId.RAIN)).scene)
    }

    @Test
    fun theChoiceSurvivesASaveAndALoad() {
        assertEquals(rain, SettingsCodec.decode(SettingsCodec.encode(rain)).settings)
    }
}
