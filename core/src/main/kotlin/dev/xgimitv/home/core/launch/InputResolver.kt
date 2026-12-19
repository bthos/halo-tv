package dev.xgimitv.home.core.launch

import dev.xgimitv.home.core.probe.Capabilities
import dev.xgimitv.home.core.probe.QuickAction
import dev.xgimitv.home.core.profile.DeviceProfile

/** How an input shortcut reaches the screen. */
sealed interface InputRoute {
    /** Start the device's own input player with the profile's action (and component, when the profile names one). */
    data class ProfileIntent(val action: String, val component: String?) : InputRoute

    /** Switch through the TV input framework. */
    data class TvInput(val name: String) : InputRoute
}

object InputResolver {
    /** HDMI uses the profile's intent only when the profile has one and the probe saw it resolve; everything else, `av` included, is a TV input. */
    fun resolve(input: LaunchAction.Input, profile: DeviceProfile, caps: Capabilities): InputRoute {
        val action = profile.input.action
        if (action != null && input.name.startsWith("hdmi") && QuickAction.HDMI in caps.quickActions) {
            return InputRoute.ProfileIntent(action, profile.input.component)
        }
        return InputRoute.TvInput(input.name)
    }
}
