package dev.xgimitv.home.core.home

enum class Key { UP, DOWN, LEFT, RIGHT }

/** What BACK does. [DismissTip] is "не сейчас": the Tip hides until the next wake and the key is recorded as evidence. */
sealed interface BackResult {
    data class MoveTo(val focus: Focus) : BackResult

    data object DismissTip : BackResult

    data object Nothing : BackResult
}

/**
 * The Home cross is a star (D-2). The centre is always the hub: the Tip, or the clock card in its slot when there is no
 * Tip (D-A6). From it each direction enters a zone at its first item: UP the strip, LEFT the room, RIGHT the content,
 * DOWN the dock. The key opposite the entry direction, or BACK, returns to the centre from any item. Nothing wraps and
 * no key crosses into a neighbouring zone. Free dock places are not items ([HomeModel.freeDockPlaces]), so focus never
 * lands on one.
 */
object HomeFocus {
    /** Where focus is at wake and where BACK leads: the centre, whatever it shows. */
    val hub: Focus = Focus.Tip

    fun move(model: HomeModel, from: Focus, key: Key): Focus = when (from) {
        Focus.Tip -> zoneEnteredBy(key).let { if (model.ids(it).isEmpty()) from else Focus.In(it, 0) }
        is Focus.In -> inZone(model, from, key)
    }

    /** BACK on the centre dismisses a Tip that is shown; on the clock card or a hidden Tip it does nothing. */
    fun back(model: HomeModel, from: Focus): BackResult = when {
        from != hub -> BackResult.MoveTo(hub)
        model.tip != null && !model.tipHidden -> BackResult.DismissTip
        else -> BackResult.Nothing
    }

    /** Focus on a return: the recorded item wherever it is now, else its neighbour in the same zone, else the centre. */
    fun restore(model: HomeModel, spot: Spot): Focus {
        val id = spot.id ?: return hub
        model.focusOf(id)?.let { return it }
        val zone = Zone.entries.firstOrNull { it.name == spot.row } ?: return hub
        val place = spot.find(listOf(Row(zone.name, model.ids(zone)))) ?: return hub
        return Focus.In(zone, place.index)
    }

    private fun inZone(model: HomeModel, from: Focus.In, key: Key): Focus {
        if (key == keyBackToHub(from.zone)) return hub
        val step = when (key) {
            Key.UP, Key.LEFT -> -1
            Key.DOWN, Key.RIGHT -> 1
        }
        val alongZone = if (from.zone == Zone.STRIP || from.zone == Zone.DOCK) key == Key.LEFT || key == Key.RIGHT else key == Key.UP || key == Key.DOWN
        if (!alongZone) return from
        val last = model.ids(from.zone).size - 1
        return Focus.In(from.zone, (from.index + step).coerceIn(0, last))
    }

    private fun zoneEnteredBy(key: Key): Zone = when (key) {
        Key.UP -> Zone.STRIP
        Key.LEFT -> Zone.ROOM
        Key.RIGHT -> Zone.CONTENT
        Key.DOWN -> Zone.DOCK
    }

    private fun keyBackToHub(zone: Zone): Key = when (zone) {
        Zone.STRIP -> Key.DOWN
        Zone.ROOM -> Key.RIGHT
        Zone.CONTENT -> Key.LEFT
        Zone.DOCK -> Key.UP
    }
}
