package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.theme.Palette
import dev.xgimitv.home.core.theme.Theme
import dev.xgimitv.home.core.theme.ThemeEngine
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** AC-9 caps and fades, AC-7 cross-fade between day parts, AC-11 contrast that survives the cap. */
class BrightnessTest {
    private val settings = ScreensaverSettings()

    private fun channels(argb: Int) = listOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)

    /** OKLab lightness of an opaque sRGB colour. */
    private fun lightness(argb: Int): Double {
        val (r, g, b) = channels(argb).map { val c = it / 255.0; if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) }
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
    }

    @Test
    fun morningAndDayUseTheDayValueEveningSixtyPercentOfItAndNightItsOwn() {
        val s = ScreensaverSettings(dayMax = 80, nightMax = 40)
        assertEquals(0.80f, Brightness.cap(DayPart.MORNING, s), 0.001f)
        assertEquals(0.80f, Brightness.cap(DayPart.DAY, s), 0.001f)
        assertEquals(0.48f, Brightness.cap(DayPart.EVENING, s), 0.001f)
        assertEquals(0.40f, Brightness.cap(DayPart.NIGHT, s), 0.001f)
    }

    @Test
    fun atTheDefaultNightCapNoPixelIsAboveSixtyFour() {
        val cap = Brightness.cap(DayPart.NIGHT, settings)
        assertEquals(64, Brightness.maxChannel(cap))
        assertEquals(0xFF404040.toInt(), Brightness.dim(0xFFFFFFFF.toInt(), cap))
        assertEquals(0xFF000000.toInt(), Brightness.dim(0xFF000000.toInt(), cap))
    }

    @Test
    fun theCapMultipliesSoGradientsSurvive() {
        val dimmed = channels(Brightness.dim(0xFFC86432.toInt(), 0.5f))
        assertEquals(listOf(100, 50, 25), dimmed)
    }

    @Test
    fun eachDayPartHasItsOwnPalette() {
        val looks = DayPart.entries.map { Looks.of(it, settings) }
        assertEquals(4, looks.map { it.top to it.bottom }.toSet().size)
        looks.forEachIndexed { i, look -> assertEquals(Brightness.cap(DayPart.entries[i], settings), look.cap, 0.001f) }
    }

    @Test
    fun aBoundaryCrossesOverThirtySecondsWithoutACut() {
        val evening = Looks.of(DayPart.EVENING, settings)
        val night = Looks.of(DayPart.NIGHT, settings)
        assertEquals(evening, Looks.transition(evening, night, 0))
        assertEquals(night, Looks.transition(evening, night, Fades.DAYPART_MS))
        assertEquals(night, Looks.transition(evening, night, Fades.DAYPART_MS * 2))
        assertTrue(Fades.DAYPART_MS >= 30_000)

        var previous = evening
        for (second in 1..30) {
            val look = Looks.transition(evening, night, second * 1000L)
            assertTrue(look.cap < previous.cap, "second $second")
            assertTrue(previous.cap - look.cap < (evening.cap - night.cap) / 10, "a jump at second $second")
            previous = look
        }
        assertTrue(channels(Looks.transition(evening, night, 15_000).top) != channels(evening.top))
    }

    @Test
    fun theFirstFrameIsBlackAndTheFadeInTakesAtLeastASecond() {
        assertTrue(Fades.START_MS >= 1_000)
        assertTrue(Fades.SCENE_MS >= 1_500)
        assertEquals(0f, Fades.progress(0, Fades.START_MS))
        assertEquals(1f, Fades.progress(Fades.START_MS, Fades.START_MS))
        assertEquals(1f, Fades.progress(Fades.START_MS * 3, Fades.START_MS))
        assertEquals(0.5f, Fades.progress(750, 1_500), 0.001f)
    }

    @Test
    fun textStaysOneFloorStepFromItsBackgroundUnderEveryCap() {
        val dark = Theme.entries.filter { it.dir > 0 }
        for (theme in dark) for (floor in ThemeEngine.FLOORS) for (cap in listOf(0.10f, 0.25f, 0.6f, 1.0f)) {
            val colors = Palette.of(theme, floor)
            val text = lightness(Brightness.dim(colors.fg1, cap))
            val step = ThemeEngine.STEP_PER_FLOOR * floor
            for (background in listOf(0xFF000000.toInt(), Brightness.dim(colors.surface1, cap))) {
                assertTrue(text - lightness(background) >= step, "$theme floor $floor cap $cap")
            }
        }
    }
}
