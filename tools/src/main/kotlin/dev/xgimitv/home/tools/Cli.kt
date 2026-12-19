package dev.xgimitv.home.tools

import dev.xgimitv.home.tools.card.CardValidate
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Paths
import kotlin.system.exitProcess

/** Host-side CLI. Exit codes: 0 ok, 1 the checked file has problems, 2 bad usage or an unreadable file. */
object Cli {
    const val USAGE = "usage: xgimi-home card validate <cards.json>"

    fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
        if (args.size == 3 && args[0] == "card" && args[1] == "validate") return cardValidate(args[2], out, err)
        err.println(USAGE)
        return 2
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
