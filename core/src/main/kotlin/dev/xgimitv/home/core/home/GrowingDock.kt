package dev.xgimitv.home.core.home

/**
 * The dock that grows as the owner uses Halo TV: up to [SIZE] apps, in the order they were first opened. It has no
 * holes: when an app leaves (removed, uninstalled, hidden) the following ones shift into its place.
 */
object GrowingDock {
    const val SIZE = 6

    /**
     * [pkg] takes the place after the last app. Nothing changes if it is not [available], already there, or no place is
     * free; otherwise the apps that cannot be shown now are forgotten.
     */
    fun add(dock: List<String>, pkg: String, available: Set<String>): List<String> {
        if (pkg !in available || pkg in dock) return dock
        val shown = dock.filter { it in available }
        return if (shown.size < SIZE) shown + pkg else dock
    }
}
