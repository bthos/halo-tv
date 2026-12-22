package dev.xgimitv.home.core.theme

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaletteTest {
    @Test
    fun oklchConvertsToTheKnownSrgbColours() {
        assertEquals(0xFFFFFFFF.toInt(), Palette.argb(1.0, 0.0, 0.0))
        assertEquals(0xFF000000.toInt(), Palette.argb(0.0, 0.0, 0.0))
        assertEquals(0xFFFF0000.toInt(), Palette.argb(0.627955, 0.257683, 29.2339))
    }

    @Test
    fun textAndRingStayReadableAsDrawnOnEveryThemeAndFloor() {
        for (theme in Theme.entries) {
            for (floor in ThemeEngine.FLOORS) {
                val c = Palette.of(theme, floor)
                val where = "$theme floor $floor"
                assertTrue(contrast(c.fg1, c.surface3) >= 4.5, "text on the highest surface, $where")
                assertTrue(contrast(c.onAccent, c.accent) >= 4.5, "text on the primary button, $where")
                assertTrue(contrast(c.onDangerSurface, c.dangerSurface) >= 4.5, "armed text, $where")
                assertTrue(contrast(c.ring, c.wall) >= 3.0, "focus ring on the wall, $where")
            }
        }
    }

    private fun contrast(a: Int, b: Int): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun luminance(argb: Int): Double {
        fun linear(shift: Int): Double {
            val v = ((argb shr shift) and 0xFF) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }
}
