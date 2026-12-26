package dev.xgimitv.home.core.confirm

import dev.xgimitv.home.core.home.AppItem
import dev.xgimitv.home.core.home.EndcapItem
import dev.xgimitv.home.core.home.Endcap
import dev.xgimitv.home.core.home.HaTileItem
import dev.xgimitv.home.core.home.InputItem
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.home.fakeTip
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.tip.CardAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Anything that changes the room needs a second OK within 5 s; launching an app or an input never does (UX-R5). */
class ArmedConfirmTest {
    private val t0 = 50_000L

    @Test
    fun aSecondOkForAnotherActionOnlyArmsAgain() {
        val armed = ArmedConfirm().press(t0, "lock").state
        val step = armed.press(t0 + 1_000, "unlock")
        assertFalse(step.fire)
        assertTrue(step.state.press(t0 + 2_000, "unlock").fire)
        assertTrue(armed.press(t0 + 1_000, "lock").fire)
    }

    @Test
    fun anOkWithoutAnActionDoesNotConfirmOneWithAnActionNorTheReverse() {
        val asked = ArmedConfirm().press(t0, "unlock").state
        assertFalse(asked.press(t0 + 1_000).fire)
        val plain = ArmedConfirm().press(t0).state
        assertFalse(plain.press(t0 + 1_000, "unlock").fire)
    }

    @Test
    fun anOkForAnotherActionStartsTheWindowAgain() {
        val again = ArmedConfirm().press(t0, "lock").state.press(t0 + 4_000, "unlock").state
        assertTrue(again.press(t0 + 8_000, "unlock").fire)
    }

    @Test
    fun aBouncingOkNeitherFiresNorRestartsTheWindow() {
        val armed = ArmedConfirm().press(t0, "unlock").state
        val bounce = armed.press(t0 + 399, "unlock")
        assertFalse(bounce.fire)
        assertEquals(armed, bounce.state)
        assertTrue(bounce.state.press(t0 + 400, "unlock").fire)
    }

    @Test
    fun aClockSetBackDoesNotKeepItArmed() {
        val armed = ArmedConfirm().press(t0).state
        assertFalse(armed.isArmed(t0 - 60_000))
        assertFalse(armed.press(t0 - 60_000).fire)
    }

    @Test
    fun theFirstOkArmsAndFiresNothing() {
        val step = ArmedConfirm().press(t0)
        assertFalse(step.fire)
        assertTrue(step.state.isArmed(t0 + 1))
    }

    @Test
    fun theSecondOkWithinFiveSecondsFiresOnceAndDisarms() {
        val armed = ArmedConfirm().press(t0).state
        val step = armed.press(t0 + 4_900)
        assertTrue(step.fire)
        assertFalse(step.state.isArmed(t0 + 4_901))
        // A third OK starts over: it arms again, it does not fire a second time.
        assertFalse(step.state.press(t0 + 5_000).fire)
    }

    @Test
    fun aSecondOkAfterTheWindowOnlyArmsAgain() {
        val armed = ArmedConfirm().press(t0).state
        assertFalse(armed.isArmed(t0 + 5_100))
        val step = armed.press(t0 + 5_100)
        assertFalse(step.fire)
        assertTrue(step.state.isArmed(t0 + 5_200))
    }

    @Test
    fun theCountdownReportsTheTimeLeftAndNeverGoesNegative() {
        val armed = ArmedConfirm().press(t0).state
        assertEquals(3_000L, armed.remainingMs(t0 + 2_000))
        assertEquals(0L, armed.remainingMs(t0 + 9_000))
        assertEquals(0L, ArmedConfirm().remainingMs(t0))
    }

    @Test
    fun movingFocusAwayDisarmsSoAStrayOkLaterCannotFire() {
        val armed = ArmedConfirm().press(t0).state.onFocusLost()
        assertFalse(armed.isArmed(t0 + 1))
        assertFalse(armed.press(t0 + 2).fire)
    }

    @Test
    fun theArmedLabelIsTheSameTextEverywhere() {
        assertEquals("Нажмите OK ещё раз", ArmedConfirm.LABEL)
    }

    // ---- which things need a confirm ----

    private val off = TileStatus(TileState.OFF, "выключено")

    @Test
    fun appsInputsAndEndcapsLaunchWithoutAConfirm() {
        assertFalse(ConfirmPolicy.required(AppItem("app:a", "A", "a")))
        assertFalse(ConfirmPolicy.required(InputItem("input:hdmi1", "HDMI 1", "hdmi1")))
        assertFalse(ConfirmPolicy.required(EndcapItem("dock:apps", "Приложения", Endcap.APPS)))
    }

    @Test
    fun anHaTileNeedsAConfirmOnlyWhenConfigMarksItRisky() {
        assertFalse(ConfirmPolicy.required(HaTileItem("ha:light", "Свет", "light", confirm = false, status = off)))
        assertTrue(ConfirmPolicy.required(HaTileItem("ha:all", "Выключить всё", "all", confirm = true, status = off)))
    }

    @Test
    fun aTipThatActsOnTheRoomNeedsAConfirmAndOneThatLaunchesDoesNot() {
        assertFalse(ConfirmPolicy.required(fakeTip()))
        assertTrue(ConfirmPolicy.required(fakeTip().copy(action = CardAction.HaTile("movie"), needsConfirm = true)))
        assertFalse(ConfirmPolicy.required(fakeTip().copy(action = CardAction.Launch(LaunchAction.Input("hdmi2")))))
    }
}
