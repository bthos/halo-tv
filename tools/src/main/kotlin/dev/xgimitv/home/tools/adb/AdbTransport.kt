package dev.xgimitv.home.tools.adb

/** What came back from one adb call: the process exit code and its output. */
data class ShellResult(val exitCode: Int, val output: String)

/**
 * The only way `:tools` touches the projector. [run] takes the arguments exactly as typed after `adb`
 * (`install -r launcher.apk`, `shell settings put secure x 1`), so every rule is testable with an in-memory fake.
 */
interface AdbTransport {
    fun run(args: String): ShellResult
}
