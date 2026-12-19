package dev.xgimitv.home.tools.install

import dev.xgimitv.home.tools.adb.AdbTransport
import dev.xgimitv.home.tools.handover.AdbStep
import dev.xgimitv.home.tools.handover.HandoverPlan
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/** [executed] are the steps that succeeded; [failedStep] is the one that stopped the run; [rollbackFile] is null on a dry run. */
data class RunReport(
    val applied: Boolean,
    val executed: List<AdbStep>,
    val failedStep: AdbStep?,
    val rollbackFile: Path?,
)

/**
 * Runs a [HandoverPlan]. A dry run (the default of the CLI) sends nothing. An applied run writes the rollback file
 * into [stateDir] before the first command, runs the steps in order and stops at the first failure, keeping the file.
 */
class Installer(private val adb: AdbTransport, private val stateDir: Path) {
    fun execute(plan: HandoverPlan, apply: Boolean): RunReport {
        if (!apply) return RunReport(applied = false, executed = emptyList(), failedStep = null, rollbackFile = null)

        Files.createDirectories(stateDir)
        val rollbackFile = stateDir.resolve("rollback-${System.currentTimeMillis()}.txt")
        Files.write(rollbackFile, plan.rollback.map { it.command }, StandardCharsets.UTF_8)

        val executed = mutableListOf<AdbStep>()
        for (step in plan.steps) {
            if (adb.run(step.command).exitCode != 0) return RunReport(applied = true, executed = executed, failedStep = step, rollbackFile = rollbackFile)
            executed += step
        }
        return RunReport(applied = true, executed = executed, failedStep = null, rollbackFile = rollbackFile)
    }
}
