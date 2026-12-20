package dev.xgimitv.home.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Cold start of one spike arm under three compilation states. `-e spike.pkg <package>` picks the arm. */
@RunWith(AndroidJUnit4::class)
class ColdStartBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    private val pkg: String =
        InstrumentationRegistry.getArguments().getString("spike.pkg") ?: error("pass -e spike.pkg <package>")

    @Test
    fun coldNoCompilation() = measure(CompilationMode.None())

    @Test
    fun coldBaselineProfile() = measure(CompilationMode.Partial(baselineProfileMode = BaselineProfileMode.Require))

    @Test
    fun coldFullCompilation() = measure(CompilationMode.Full())

    private fun measure(mode: CompilationMode) = rule.measureRepeated(
        packageName = pkg,
        metrics = listOf(StartupTimingMetric()),
        iterations = 10,
        compilationMode = mode,
        startupMode = StartupMode.COLD,
    ) {
        pressHome()
        startActivityAndWait()
    }
}
