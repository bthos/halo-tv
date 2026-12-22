package dev.xgimitv.home.core.home

/** What a screen reader says for a Home item: label, status, position in its zone, zone (AC-24). */
object Announcement {
    fun of(label: String, status: String?, position: Int, count: Int, zone: Zone): String =
        listOfNotNull(label, status?.takeIf { it.isNotEmpty() }, "$position из $count", name(zone)).joinToString(", ")

    private fun name(zone: Zone): String = when (zone) {
        Zone.STRIP -> "статус"
        Zone.ROOM -> "комната"
        Zone.CONTENT -> "полка"
        Zone.DOCK -> "приложения"
    }
}
