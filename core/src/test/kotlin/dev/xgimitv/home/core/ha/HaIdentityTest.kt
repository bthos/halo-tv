package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** home-assistant AC-13: owners' automations bind to these, so a change here breaks their homes. */
class HaIdentityTest {
    @Test
    fun theSameAndroidIdGivesTheSameDeviceId() {
        // Pinned: another constant or hash would make a second device in HA after an update.
        assertEquals(
            "6d16c889ddc19d31a66263a2f9d4cd4f3f9aa019fcc729464e88e6cad4d9e328",
            HaIdentity.deviceId("0123456789abcdef"),
        )
        assertNotEquals(HaIdentity.deviceId("0123456789abcdef"), HaIdentity.deviceId("fedcba9876543210"))
    }

    @Test
    fun frozenNamesDoNotChange() {
        assertEquals("dev.xgimitv.home", HaIdentity.APP_ID)
        assertEquals("Halo TV", HaIdentity.DEVICE_NAME)
        assertEquals(listOf("screen", "foreground_app", "free_ram", "launcher_version"), HaIdentity.SENSORS)
        assertEquals(listOf("xgimi_app_opened", "xgimi_app_closed", "xgimi_input_selected", "xgimi_screen"), HaIdentity.EVENTS)
        assertEquals(listOf("command_launch_app", "command_open_input", "command_go_home", "command_suggest"), HaIdentity.COMMANDS)
    }
}
