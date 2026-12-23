package dev.xgimitv.home.core.system

/** [validated]: Android has confirmed the network reaches the internet, which at boot comes after [internet]. */
data class NetworkState(val internet: Boolean, val validated: Boolean)

object Reconnect {
    /** True when the network has just appeared, or has just been confirmed: what is stale or offline is fetched again. */
    fun refresh(before: NetworkState, after: NetworkState): Boolean =
        after.internet && (!before.internet || after.validated && !before.validated)
}
