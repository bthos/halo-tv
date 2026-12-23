package dev.xgimitv.home.tools.screensaver

import dev.xgimitv.home.core.screensaver.DreamSelection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The development-only `screensaver enable|disable|status` commands: what they read, write and put back. */
class ScreensaverCommandsTest {
    private val ours = "dev.xgimitv.home/dev.xgimitv.home.saver.HaloDreamService"
    private val backdrop = "com.google.android.backdrop/.Backdrop"

    private val untouched = SaverDeviceState(enabled = "0", components = backdrop, defaultComponent = backdrop)

    @Test
    fun theSettingsAreReadAsAdbPrintsThem() {
        val state = ScreensaverCommands.parse("0\r\n", "$backdrop\n", "null\n")
        assertEquals(SaverDeviceState("0", backdrop, null), state)
        assertNull(ScreensaverCommands.parse("", "null", "null").enabled)
    }

    @Test
    fun statusComesFromTheSameRuleAsOnTheTv() {
        assertEquals(DreamSelection.OFF, ScreensaverCommands.selection(untouched))
        assertEquals(DreamSelection.OURS, ScreensaverCommands.selection(untouched.copy(enabled = "1", components = ours)))
    }

    @Test
    fun enableSelectsOurDreamAndRemembersWhatWasThere() {
        val plan = ScreensaverCommands.enable(untouched)
        assertEquals(
            listOf("shell settings put secure screensaver_components $ours", "shell settings put secure screensaver_enabled 1"),
            plan.steps.map { it.command },
        )
        assertEquals(
            listOf("shell settings put secure screensaver_enabled 0", "shell settings put secure screensaver_components $backdrop"),
            plan.rollback.map { it.command },
        )
    }

    @Test
    fun aSettingThatWasNotSetIsDeletedOnRollback() {
        val plan = ScreensaverCommands.enable(SaverDeviceState(null, null, null))
        assertEquals(
            listOf("shell settings delete secure screensaver_enabled", "shell settings delete secure screensaver_components"),
            plan.rollback.map { it.command },
        )
    }

    @Test
    fun disableGivesTheDreamBackToTheSystemDefault() {
        val plan = ScreensaverCommands.disable(untouched.copy(enabled = "1", components = ours))
        assertEquals(
            listOf("shell settings put secure screensaver_enabled 0", "shell settings put secure screensaver_components $backdrop"),
            plan.steps.map { it.command },
        )
    }

    @Test
    fun disableLeavesSomeoneElsesDreamAlone() {
        val other = untouched.copy(enabled = "1")
        assertEquals(emptyList(), ScreensaverCommands.disable(other).steps)
    }
}
