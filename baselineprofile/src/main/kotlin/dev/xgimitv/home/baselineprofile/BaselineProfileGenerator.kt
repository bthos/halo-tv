package dev.xgimitv.home.baselineprofile

import android.content.Intent
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Collects the startup path and a D-pad walk of Home: each zone from the centre and back. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startupAndZoneWalk() = rule.collect(
        packageName = PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait(Intent().setClassName(PACKAGE, "$PACKAGE.MainActivity"))
        // On a fresh install the first run is in front: BACK skips it.
        device.pressBack()
        device.waitForIdle()
        repeat(4) { device.pressDPadLeft() }
        device.pressDPadRight()
        repeat(4) { device.pressDPadRight() }
        device.pressDPadLeft()
        device.pressDPadUp()
        device.pressDPadDown()
        repeat(8) { device.pressDPadRight() }
        repeat(8) { device.pressDPadLeft() }
        device.pressDPadUp()
    }

    private companion object {
        const val PACKAGE = "dev.xgimitv.home"
    }
}
