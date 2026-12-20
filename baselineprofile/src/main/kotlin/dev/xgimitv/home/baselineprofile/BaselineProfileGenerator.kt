package dev.xgimitv.home.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Collects the startup and D-pad focus paths of spike arm b. Generated rules land in launcher/src/b/generated. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startupAndFocusSweep() = rule.collect(
        packageName = "dev.xgimitv.home.spike.b",
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        repeat(20) { device.pressDPadRight() }
        repeat(20) { device.pressDPadLeft() }
        device.pressDPadDown()
        repeat(5) { device.pressDPadRight() }
        repeat(5) { device.pressDPadLeft() }
        device.pressDPadUp()
    }
}
