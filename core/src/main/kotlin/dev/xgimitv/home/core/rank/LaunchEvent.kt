package dev.xgimitv.home.core.rank

/** One app launch from the launcher, at [atMs] (epoch milliseconds). Kept on the device only, pruned by `UsageHistory`. */
data class LaunchEvent(val packageName: String, val atMs: Long)
