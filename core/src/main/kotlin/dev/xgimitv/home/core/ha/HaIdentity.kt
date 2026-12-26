package dev.xgimitv.home.core.ha

import java.security.MessageDigest

/** The names owners' automations bind to (AC-13). Frozen from the first release: none of them ever changes. */
object HaIdentity {
    const val APP_ID = "dev.xgimitv.home"
    const val DEVICE_NAME = "Halo TV"
    val SENSORS = listOf("screen", "foreground_app", "free_ram", "launcher_version")
    val EVENTS = listOf("xgimi_app_opened", "xgimi_app_closed", "xgimi_input_selected", "xgimi_screen")
    val COMMANDS = listOf("command_launch_app", "command_open_input", "command_go_home", "command_suggest")

    /** Derived, not stored: reinstalling or linking again returns to the same HA device. */
    fun deviceId(androidId: String): String = MessageDigest.getInstance("SHA-256")
        .digest("halo-tv:$androidId".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
