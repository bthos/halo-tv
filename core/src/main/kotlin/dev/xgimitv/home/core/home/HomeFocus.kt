package dev.xgimitv.home.core.home

enum class Key { UP, DOWN, LEFT, RIGHT }

/** What BACK does. [DismissTip] is "не сейчас": the Tip hides until the next wake and the key is recorded as evidence. */
sealed interface BackResult {
    data class MoveTo(val focus: Focus) : BackResult

    data object DismissTip : BackResult

    data object Nothing : BackResult
}

/**
 * The Home cross is a star (D-2). From the hub each direction enters a zone at its first item: UP the strip, LEFT the
 * room, RIGHT the content, DOWN the dock. The key opposite the entry direction, or BACK, returns to the hub from any
 * item. Nothing wraps and no key crosses into a neighbouring zone.
 *
 * The hub is the Tip. With no Tip the first dock item is the hub (D-A6): from it UP, LEFT and RIGHT enter the
 * other zones as usual and DOWN steps to dock item 2. The dock builder always adds the two end-caps, so the dock is never empty.
 */
object HomeFocus {
    fun hub(model: HomeModel): Focus = if (model.tip != null) Focus.Tip else Focus.In(Zone.DOCK, 0)

    /** Focus at wake: the hub, whether or not the Tip is hidden. */
    fun initial(model: HomeModel): Focus = hub(model)

    fun move(model: HomeModel, from: Focus, key: Key): Focus {
        val hub = hub(model)
        if (from == hub) return fromHub(model, hub, key)
        return when (from) {
            Focus.Tip -> hub
            is Focus.In -> inZone(model, from, key, hub)
        }
    }

    fun back(model: HomeModel, from: Focus): BackResult {
        val hub = hub(model)
        return when {
            from != hub -> BackResult.MoveTo(hub)
            from == Focus.Tip && !model.tipHidden -> BackResult.DismissTip
            else -> BackResult.Nothing
        }
    }

    private fun fromHub(model: HomeModel, hub: Focus, key: Key): Focus {
        val zone = zoneEnteredBy(key)
        val index = if (hub is Focus.In && zone == hub.zone) hub.index + 1 else 0
        return if (index < model.ids(zone).size) Focus.In(zone, index) else hub
    }

    private fun inZone(model: HomeModel, from: Focus.In, key: Key, hub: Focus): Focus {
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
