package dev.xgimitv.home.core.launch

/** `open_on_start` (AC-15): the target is launched when Halo TV first comes up after the projector booted. */
object OpenOnStart {
    /** A Halo TV first shown later than this was opened by hand, not by the start of the projector. */
    const val WINDOW_MS = 3 * 60_000L

    /** [handledBoot] is the boot Halo TV last came up in; [uptimeMs] is the time since this one. */
    fun due(boot: Int, handledBoot: Int, uptimeMs: Long): Boolean = boot != handledBoot && uptimeMs < WINDOW_MS
}
