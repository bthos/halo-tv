package dev.xgimitv.home.tools.adb

import java.io.IOException

/** Runs the `adb` of the PATH; `ANDROID_SERIAL` picks the device. Arguments hold no spaces, so they split on them. */
class ProcessAdb(private val executable: String = "adb") : AdbTransport {
    override fun run(args: String): ShellResult = try {
        val process = ProcessBuilder(listOf(executable) + args.split(' ')).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        ShellResult(process.waitFor(), output)
    } catch (e: IOException) {
        ShellResult(127, "cannot run $executable: ${e.message}")
    }
}
