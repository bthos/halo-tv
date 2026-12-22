package dev.xgimitv.home.benchmark

import android.content.Intent
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Cold start of the launcher under three compilation states. */
@RunWith(AndroidJUnit4::class)
class ColdStartBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun coldNoCompilation() = measure(CompilationMode.None())

    @Test
    fun coldBaselineProfile() = measure(CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require))

    @Test
    fun coldFullCompilation() = measure(CompilationMode.Full())

    private fun measure(mode: CompilationMode) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        iterations = 10,
        compilationMode = mode,
        startupMode = StartupMode.COLD,
    ) {
        pressHome()
        // A TV app has no LAUNCHER entry, so the default launch intent would not resolve.
        startActivityAndWait(Intent().setClassName(PACKAGE, "$PACKAGE.MainActivity"))
    }

    private companion object {
        const val PACKAGE = "dev.xgimitv.home"
    }
}
