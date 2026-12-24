package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.status.StatusChip
import dev.xgimitv.home.core.tip.Tip

/** The four zones around the Tip. The Tip itself is [Focus.Tip]. */
enum class Zone { STRIP, ROOM, CONTENT, DOCK }

/** Where focus is: on the centre ([Focus.Tip], which shows the clock when there is no Tip), or on item [index] of a [zone]. */
sealed interface Focus {
    data object Tip : Focus

    data class In(val zone: Zone, val index: Int) : Focus
}

enum class TileState { OFF, ON, STALE, PENDING, ARMED }

/** What a room tile says under its label; [text] is the sentence, [state] drives the mark (never colour alone). */
data class TileStatus(val state: TileState, val text: String)

enum class Endcap { APPS, SETTINGS }

enum class ContentKind { CONTINUE, WATCHLIST, TRENDING, RTVE, CHANNELS, WINDOW }

/** Anything that takes a place on Home. [id] is stable across rebuilds so focus can be restored by id. */
sealed interface HomeItem {
    val id: String
    val label: String
}

data class AppItem(override val id: String, override val label: String, val packageName: String) : HomeItem

data class InputItem(override val id: String, override val label: String, val input: String) : HomeItem

data class EndcapItem(override val id: String, override val label: String, val kind: Endcap) : HomeItem

/** A shelf tile; with [setup] true it is the single setup tile that stands in the feature's place (UX-R13). */
data class ContentItem(
    override val id: String,
    override val label: String,
    val kind: ContentKind,
    val status: String,
    val setup: Boolean,
    /** The status speaks of old data: it is marked, never by colour alone. */
    val stale: Boolean = false,
) : HomeItem

/** A tile that only informs («Комната не настроена»): focusable, OK does nothing (D-A7). */
data class InfoItem(override val id: String, override val label: String, val status: String? = null) : HomeItem

data class HaTileItem(
    override val id: String,
    override val label: String,
    val tileId: String,
    val confirm: Boolean,
    val status: TileStatus,
) : HomeItem

/**
 * Home as drawn, computed once between wake and first frame. While Home is visible only a tile's status
 * ([withTileStatus]) and the strip may change; zones never move (UX-R2, D-A9).
 */
data class HomeModel(
    val tip: Tip?,
    val tipHidden: Boolean,
    val strip: List<StatusChip>,
    val room: List<HomeItem>,
    val content: List<HomeItem>,
    val dock: List<HomeItem>,
    /**
     * Positions in the drawn dock row that are free: drawn as placeholders, never focused. [dock] fills the others in
     * order, so focus steps over them.
     */
    val freeDockPlaces: Set<Int> = emptySet(),
) {
    /** Item ids of [zone] in display order; strip ids are `chip:<ChipId>`. */
    fun ids(zone: Zone): List<String> = when (zone) {
        Zone.STRIP -> strip.map { "chip:${it.id.name}" }
        Zone.ROOM -> room.map { it.id }
        Zone.CONTENT -> content.map { it.id }
        Zone.DOCK -> dock.map { it.id }
    }

    fun idOf(focus: Focus): String = when (focus) {
        Focus.Tip -> TIP_ID
        is Focus.In -> ids(focus.zone)[focus.index]
    }

    /** The focus position holding [id], or null when it is no longer on Home (after a re-rank or an uninstall). */
    fun focusOf(id: String): Focus? {
        if (id == TIP_ID) return Focus.Tip
        for (zone in Zone.entries) {
            val index = ids(zone).indexOf(id)
            if (index >= 0) return Focus.In(zone, index)
        }
        return null
    }

    /** Changes the status of HA tile [id] in place; an id that is not a tile changes nothing. */
    fun withTileStatus(id: String, status: TileStatus): HomeModel =
        copy(room = room.map { if (it is HaTileItem && it.id == id) it.copy(status = status) else it })

    /** Tip, room, content and dock by id and order; the strip and a hidden Tip do not count. Equal signatures mean nothing moved. */
    val layoutSignature: String
        get() = (listOf("tip=${tip?.key.orEmpty()}") + listOf(Zone.ROOM, Zone.CONTENT, Zone.DOCK).map { "$it=${ids(it).joinToString(",")}" } +
            "free=${freeDockPlaces.joinToString(",")}")
            .joinToString("|")

    companion object {
        const val TIP_ID = "tip"
    }
}
