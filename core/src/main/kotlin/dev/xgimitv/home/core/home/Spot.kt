package dev.xgimitv.home.core.home

import kotlinx.serialization.Serializable

/** Where one level of the stack stands. */
@Serializable
data class Spot(
    /** The item under focus, stable across rebuilds. */
    val id: String? = null,
    /** The list, row or Home zone it is in. */
    val row: String? = null,
    val rowIndex: Int = 0,
    /** Its place in that row. */
    val index: Int = 0,
    /** The first visible row of a windowed list. */
    val first: Int = 0,
    /** The first visible tile of Home's right column; [first] is the room column's. */
    val contentFirst: Int = 0,
    /** The item's y inside its vertical scroller's viewport, px. */
    val offset: Int = 0,
    /** The item's x inside its horizontal row, px. */
    val offsetX: Int = 0,
    /** The other horizontally scrolled rows. */
    val scrollX: Map<String, Int> = emptyMap(),
    /** The order of a list that a launch would re-rank. */
    val order: List<String>? = null,
    val orderedAtMs: Long? = null,
    /** Калибровка's picked square. */
    val picked: Int? = null,
)

data class Row(val key: String, val ids: List<String>)

data class Place(val row: Int, val index: Int)

/**
 * The same item, preferring its own row (AC-12); else what is now in its place (AC-14): the same index of its row, or
 * of the row now where that one was. Null when nothing is left.
 */
fun Spot.find(rows: List<Row>): Place? {
    val own = rows.indexOfFirst { it.key == row }
    if (id != null) {
        if (own >= 0) {
            val at = rows[own].ids.indexOf(id)
            if (at >= 0) return Place(own, at)
        }
        rows.forEachIndexed { number, candidate ->
            val at = candidate.ids.indexOf(id)
            if (at >= 0) return Place(number, at)
        }
    }
    if (rows.isEmpty()) return null
    var target = own
    if (target < 0 || rows[target].ids.isEmpty()) {
        val from = rowIndex.coerceIn(rows.indices)
        target = (from..rows.lastIndex).firstOrNull { rows[it].ids.isNotEmpty() }
            ?: (from - 1 downTo 0).firstOrNull { rows[it].ids.isNotEmpty() }
            ?: return null
    }
    return Place(target, index.coerceIn(rows[target].ids.indices))
}
