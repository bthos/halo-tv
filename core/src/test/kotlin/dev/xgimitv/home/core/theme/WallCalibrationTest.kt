package dev.xgimitv.home.core.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S5 Калибровка: the washed wall is the instrument (C6). The user picks the first square they can tell from the wall;
 * the number becomes the contrast floor, and a theme is a function of (hue, floor).
 */
class WallCalibrationTest {
    @Test
    fun squaresMapToFloorsByCeilingOfHalf() {
        // Q-7: the mapping is unmeasured on the projector; this pins today's rule so a change is deliberate.
        val floors = (1..9).map { WallCalibration.floorForSquare(it) }
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 4, 4, 5), floors)
    }

    @Test
    fun noSquareVisibleIsTheMaximumFloor() {
        assertEquals(5, WallSetting(square = WallCalibration.NONE_VISIBLE).floor)
    }

    @Test
    fun aSquareOutsideTheWedgeIsRejected() {
        assertFailsWith<IllegalArgumentException> { WallCalibration.floorForSquare(0) }
        assertFailsWith<IllegalArgumentException> { WallCalibration.floorForSquare(10) }
    }

    @Test
    fun anUncalibratedWallUsesFloorThreeAndIsFlaggedSo() {
        assertEquals(3, WallSetting.UNSET.floor)
        assertFalse(WallSetting.UNSET.calibrated)
        assertTrue(WallSetting(square = 4).calibrated)
    }

    @Test
    fun theSettingsRowSaysTheLevelAndOffersToRedo() {
        assertEquals("уровень 3 из 5 · пройти заново", WallCalibration.summary(WallSetting(square = 5)))
    }

    // ---- first run ----

    private fun first() = Calibration.start(CalibrationMode.FIRST_RUN, WallSetting.UNSET)

    @Test
    fun firstRunStartsWithNothingPickedAndDoneHidden() {
        val s = first()
        assertNull(s.picked)
        assertFalse(Calibration.canFinish(s))
    }

    @Test
    fun theCursorMovesAcrossNineSquaresAndTheNoneButtonWithoutWrapping() {
        var s = first()
        s = Calibration.moveCursor(s, -1)
        assertEquals(1, s.cursor)
        repeat(20) { s = Calibration.moveCursor(s, +1) }
        assertEquals(10, s.cursor, "nine squares plus «Не вижу ни одного»")
    }

    @Test
    fun pickingASquareRendersTheScreenAtThatFloorAndShowsDone() {
        var s = first()
        repeat(4) { s = Calibration.moveCursor(s, +1) } // cursor on square 5
        s = Calibration.pick(s)
        assertEquals(5, s.picked)
        assertEquals(3, Calibration.previewFloor(s))
        assertTrue(Calibration.canFinish(s))
    }

    @Test
    fun repickingChangesTheChoiceAtAnyTime() {
        var s = Calibration.pick(first())
        s = Calibration.pick(Calibration.moveCursor(s, +3))
        assertEquals(4, s.picked)
    }

    @Test
    fun noneVisiblePicksTheTopFloorAndTellsTheUserWhatToDo() {
        var s = first()
        repeat(9) { s = Calibration.moveCursor(s, +1) }
        s = Calibration.pick(s)
        assertEquals(5, Calibration.previewFloor(s))
        assertEquals("Уменьшите свет в комнате или яркость, затем пройдите заново", Calibration.hint(s))
        assertTrue(Calibration.canFinish(s))
    }

    @Test
    fun theHintIsTheInstructionUntilAnythingIsPickedAndAbsentAfterARealPick() {
        assertEquals("Выберите первый квадрат, который отличается от стены", Calibration.hint(first()))
        assertNull(Calibration.hint(Calibration.pick(first())))
    }

    @Test
    fun finishingKeepsThePickedSquare() {
        var s = first()
        repeat(5) { s = Calibration.moveCursor(s, +1) }
        s = Calibration.pick(s)
        assertEquals(WallSetting(square = 6), Calibration.finish(s))
    }

    @Test
    fun backOnFirstRunSkipsWithFloorThreeEvenAfterAPick() {
        val picked = Calibration.pick(first())
        val result = Calibration.back(picked)
        assertEquals(WallSetting.UNSET, result)
        assertEquals(3, result.floor)
        assertFalse(result.calibrated)
    }

    // ---- recalibrate from Настройки ----

    @Test
    fun recalibrateStartsOnTheCurrentSquare() {
        val s = Calibration.start(CalibrationMode.RECALIBRATE, WallSetting(square = 7))
        assertEquals(7, s.cursor)
        assertEquals(7, s.picked)
        assertTrue(Calibration.canFinish(s))
    }

    @Test
    fun backInRecalibrateKeepsTheOldValueWhateverWasPicked() {
        var s = Calibration.start(CalibrationMode.RECALIBRATE, WallSetting(square = 7))
        s = Calibration.pick(Calibration.moveCursor(s, -5))
        assertEquals(WallSetting(square = 7), Calibration.back(s))
    }
}
