package dev.xgimitv.home.core.home

/** [seeded] is persisted by the adapter: once true the dock is never seeded again, even if the user empties it. */
data class DockSeed(val dock: List<String>, val seeded: Boolean)

/** The dock is spine: seeded once from the probe at first run, then frozen, so a position never changes under the thumb (UX-R2). */
object DockSeeder {
    const val MAX = 6

    fun seed(dock: List<String>, seeded: Boolean, seedPackages: Set<String>, installed: Set<String>, hidden: Set<String>): DockSeed {
        if (seeded || dock.isNotEmpty()) return DockSeed(dock, seeded = true)
        val seeds = seedPackages.filter { it in installed && it !in hidden }.sorted().take(MAX)
        return DockSeed(seeds, seeded = true)
    }
}
