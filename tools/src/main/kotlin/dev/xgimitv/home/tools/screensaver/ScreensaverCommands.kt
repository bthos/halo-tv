package dev.xgimitv.home.tools.screensaver

import dev.xgimitv.home.core.screensaver.DreamSelection
import dev.xgimitv.home.core.screensaver.DreamSettings
import dev.xgimitv.home.core.system.LauncherIds
import dev.xgimitv.home.tools.handover.AdbStep
import dev.xgimitv.home.tools.handover.HandoverPlan
import dev.xgimitv.home.tools.handover.HandoverPlanner

/** Raw `Settings.Secure` values read from the device; null when the setting is not set. */
data class SaverDeviceState(val enabled: String?, val components: String?, val defaultComponent: String?)

/**
 * For development only: what the owner does in a system screen, done over adb to test the screensaver. `adb shell`
 * holds the permission the app does not have.
 */
object ScreensaverCommands {
    const val ENABLED_KEY = "screensaver_enabled"
    const val COMPONENTS_KEY = "screensaver_components"
    const val DEFAULT_KEY = "screensaver_default_component"

    private const val OURS = "${LauncherIds.PACKAGE}/${LauncherIds.DREAM_SERVICE}"

    /** The output of `settings get secure` for [ENABLED_KEY], [COMPONENTS_KEY] and [DEFAULT_KEY]. */
    fun parse(enabled: String, components: String, defaultComponent: String): SaverDeviceState {
        fun value(output: String) = output.trim().takeIf { it.isNotEmpty() && it != "null" }
        return SaverDeviceState(value(enabled), value(components), value(defaultComponent))
    }

    fun selection(state: SaverDeviceState): DreamSelection =
        DreamSettings.selection(state.enabled, state.components, LauncherIds.PACKAGE, LauncherIds.DREAM_SERVICE)

    fun enable(state: SaverDeviceState): HandoverPlan = HandoverPlan(
        steps = listOf(put(COMPONENTS_KEY, OURS), put(ENABLED_KEY, "1")),
        rollback = listOf(
            HandoverPlanner.restore(ENABLED_KEY, state.enabled),
            HandoverPlanner.restore(COMPONENTS_KEY, state.components),
        ),
        warnings = emptyList(),
    )

    /** Turns the system screensaver off and gives it back to the default; someone else's choice is left alone. */
    fun disable(state: SaverDeviceState): HandoverPlan {
        if (selection(state) != DreamSelection.OURS) return HandoverPlan(emptyList(), emptyList(), listOf("Halo TV is not selected."))
        return HandoverPlan(
            steps = listOf(put(ENABLED_KEY, "0"), HandoverPlanner.restore(COMPONENTS_KEY, state.defaultComponent)),
            rollback = listOf(
                HandoverPlanner.restore(COMPONENTS_KEY, state.components),
                HandoverPlanner.restore(ENABLED_KEY, state.enabled),
            ),
            warnings = emptyList(),
        )
    }

    private fun put(key: String, value: String) = AdbStep("Set $key", "shell settings put secure $key $value", mutating = true)
}
