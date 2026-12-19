package dev.xgimitv.home.tools.install

import dev.xgimitv.home.tools.adb.AdbTransport
import dev.xgimitv.home.tools.adb.ShellResult
import dev.xgimitv.home.tools.handover.AdbStep
import dev.xgimitv.home.tools.handover.HandoverPlan
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstallerTest {
    private class FakeAdb(private val failOn: (String) -> Boolean = { false }, private val onFirstCall: () -> Unit = {}) :
        AdbTransport {
        val calls = mutableListOf<String>()
        override fun run(args: String): ShellResult {
            if (calls.isEmpty()) onFirstCall()
            calls += args
            return ShellResult(if (failOn(args)) 1 else 0, "")
        }
    }

    private fun step(cmd: String) = AdbStep(label = cmd, command = cmd, mutating = true)

    private val plan = HandoverPlan(
        steps = listOf(step("install -r a.apk"), step("shell settings put secure x 1"), step("shell pm disable-user --user 0 p")),
        rollback = listOf(step("shell pm enable p"), step("shell settings delete secure x")),
        warnings = emptyList(),
    )

    private fun dir(): Path = createTempDirectory("installer-test")

    @Test
    fun dryRunSendsNothingToTheDevice() {
        val adb = FakeAdb()
        val report = Installer(adb, dir()).execute(plan, apply = false)
        assertEquals(emptyList(), adb.calls)
        assertEquals(false, report.applied)
        assertNull(report.rollbackFile)
    }

    @Test
    fun applyRunsEveryStepInOrder() {
        val adb = FakeAdb()
        val report = Installer(adb, dir()).execute(plan, apply = true)
        assertEquals(plan.steps.map { it.command }, adb.calls)
        assertEquals(plan.steps, report.executed)
        assertNull(report.failedStep)
    }

    @Test
    fun rollbackFileExistsBeforeTheFirstMutatingCommand() {
        val stateDir = dir()
        var existedAtFirstCall = false
        val adb = FakeAdb(onFirstCall = { existedAtFirstCall = Files.list(stateDir).use { s -> s.anyMatch { it.fileName.toString().startsWith("rollback") } } })
        Installer(adb, stateDir).execute(plan, apply = true)
        assertTrue(existedAtFirstCall, "rollback must be written before anything on the device changes")
    }

    @Test
    fun aFailingStepStopsTheRunAndKeepsTheRollback() {
        val adb = FakeAdb(failOn = { "settings put" in it })
        val report = Installer(adb, dir()).execute(plan, apply = true)
        assertEquals(listOf("install -r a.apk", "shell settings put secure x 1"), adb.calls)
        assertEquals(plan.steps[1], report.failedStep)
        val file = assertNotNull(report.rollbackFile)
        assertTrue(file.exists())
        assertEquals(listOf("shell pm enable p", "shell settings delete secure x"), file.readLines().filter { it.isNotBlank() })
    }
}
