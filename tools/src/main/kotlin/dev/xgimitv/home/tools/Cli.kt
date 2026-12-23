package dev.xgimitv.home.tools

import dev.xgimitv.home.tools.adb.AdbTransport
import dev.xgimitv.home.tools.adb.ProcessAdb
import dev.xgimitv.home.tools.card.CardValidate
import dev.xgimitv.home.tools.install.Installer
import dev.xgimitv.home.tools.screensaver.ScreensaverCommands
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Paths
import kotlin.system.exitProcess

/**
 * Host-side CLI. Exit codes: 0 ok, 1 the checked file has problems or a device command failed, 2 bad usage, an
 * unreadable file or a device that does not answer.
 */
object Cli {
    const val USAGE = "usage: xgimi-home card validate <cards.json>\n" +
        "       xgimi-home screensaver status | enable [--apply] | disable [--apply]   (development only)"

    fun run(args: List<String>, out: PrintStream, err: PrintStream, adb: AdbTransport = ProcessAdb()): Int {
        if (args.size == 3 && args[0] == "card" && args[1] == "validate") return cardValidate(args[2], out, err)
        if (args.size >= 2 && args[0] == "screensaver") {
            val apply = args.drop(2) == listOf("--apply")
            if (args.size == 2 || apply) return screensaver(args[1], apply, adb, out, err)
        }
        err.println(USAGE)
        return 2
    }

    private fun screensaver(command: String, apply: Boolean, adb: AdbTransport, out: PrintStream, err: PrintStream): Int {
        if (command !in setOf("status", "enable", "disable") || (command == "status" && apply)) {
            err.println(USAGE)
            return 2
        }
        val read = listOf(ScreensaverCommands.ENABLED_KEY, ScreensaverCommands.COMPONENTS_KEY, ScreensaverCommands.DEFAULT_KEY)
            .map { adb.run("shell settings get secure $it") }
        read.firstOrNull { it.exitCode != 0 }?.let {
            err.println(it.output.trim())
            return 2
        }
        val state = ScreensaverCommands.parse(read[0].output, read[1].output, read[2].output)
        if (command == "status") {
            out.println("screensaver: ${ScreensaverCommands.selection(state).name.lowercase()}")
            out.println("enabled=${state.enabled} components=${state.components} default=${state.defaultComponent}")
            return 0
        }
        val plan = if (command == "enable") ScreensaverCommands.enable(state) else ScreensaverCommands.disable(state)
        plan.warnings.forEach(out::println)
        plan.steps.forEach { out.println("adb ${it.command}") }
        if (plan.steps.isEmpty()) return 0
        if (!apply) {
            out.println("dry run; add --apply to run it")
            return 0
        }
        val report = Installer(adb, Paths.get(System.getProperty("user.home"), ".xgimi-home")).execute(plan, apply = true)
        out.println("rollback commands: ${report.rollbackFile}")
        report.failedStep?.let {
            err.println("failed: adb ${it.command}")
            return 1
        }
        return 0
    }

    private fun cardValidate(file: String, out: PrintStream, err: PrintStream): Int {
        val text = try {
            Files.readString(Paths.get(file), StandardCharsets.UTF_8)
        } catch (e: NoSuchFileException) {
            err.println("cannot read $file: no such file")
            return 2
        } catch (e: java.io.IOException) {
            err.println("cannot read $file: ${e.message}")
            return 2
        }
        val report = CardValidate.validate(text)
        report.lines.forEach(out::println)
        return report.exitCode
    }
}

fun main(args: Array<String>) {
    exitProcess(Cli.run(args.toList(), System.out, System.err))
}
