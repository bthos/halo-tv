package dev.xgimitv.home.core.launch

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenOnStartTest {
    @Test
    fun dueOnceAfterABoot() {
        assertTrue(OpenOnStart.due(boot = 7, handledBoot = 6, uptimeMs = 40_000))
        // HOME, or a restarted process, later in the same boot.
        assertFalse(OpenOnStart.due(boot = 7, handledBoot = 7, uptimeMs = 40_000))
    }

    @Test
    fun aFirstPressOfHomeLongAfterTheBootLaunchesNothing() {
        assertFalse(OpenOnStart.due(boot = 7, handledBoot = 6, uptimeMs = OpenOnStart.WINDOW_MS))
    }

    /** BOOT_COUNT missing reads as -1, which is also what nothing handled reads as. */
    @Test
    fun withoutABootCountNothingIsLaunched() {
        assertFalse(OpenOnStart.due(boot = -1, handledBoot = -1, uptimeMs = 40_000))
    }
}
