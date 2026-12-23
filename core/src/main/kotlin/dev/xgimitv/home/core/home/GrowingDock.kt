package dev.xgimitv.home.core.home

/**
 * The dock that grows as the owner uses Halo TV: [SIZE] places, a package or null in each. A tile never moves once
 * placed (UX-R2). A place is free when it is null or its app cannot be shown now (uninstalled, hidden).
 */
object GrowingDock {
    const val SIZE = 6

    /** [pkg] takes the first free place. Nothing changes if it is not [available], already there, or no place is free. */
    fun add(places: List<String?>, pkg: String, available: Set<String>): List<String?> {
        if (pkg !in available || pkg in places) return places
        val free = (0 until SIZE).firstOrNull { places.getOrNull(it).let { held -> held == null || held !in available } }
            ?: return places
        return List(maxOf(places.size, free + 1)) { if (it == free) pkg else places.getOrNull(it) }
    }

    /** Frees the place of [pkg]; the others stay where they are. */
    fun remove(places: List<String?>, pkg: String): List<String?> = places.map { if (it == pkg) null else it }
}
