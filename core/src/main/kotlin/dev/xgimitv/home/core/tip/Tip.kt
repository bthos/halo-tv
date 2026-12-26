package dev.xgimitv.home.core.tip

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.rank.LaunchEvent
import dev.xgimitv.home.core.rtve.Programme
import dev.xgimitv.home.core.shelf.ChannelLaunch
import dev.xgimitv.home.core.shelf.SavedTitle
import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import java.time.ZoneId

/** What OK does on a Tip. A pushed card can ask only for a [CardAction]; the rest the router decides itself. */
sealed interface TipAction {
    /** Resume what [packageName] has paused and open that app. */
    data class Resume(val packageName: String) : TipAction

    /** Open «Приложения». */
    data object ChooseApp : TipAction

    /** Open a shelf link: a live channel or a title the user acted on. Only the router makes these. */
    data class Open(val link: ShelfLink) : TipAction
}

/** What OK does on a card: open something, or press one of the owner's configured Home Assistant tiles. */
sealed interface CardAction : TipAction {
    data class Launch(val action: LaunchAction) : CardAction

    /** [tileId] must name a tile the owner chose: a card can point at a room action, never invent one (D-A3). */
    data class HaTile(val tileId: String) : CardAction

    companion object {
        /** `ha:<tileId>`, or any [LaunchAction] text; null for anything else. */
        fun parse(text: String): CardAction? {
            val t = text.trim()
            if (t.startsWith("ha:")) return t.removePrefix("ha:").trim().takeIf { it.isNotEmpty() }?.let(::HaTile)
            return LaunchAction.parse(t)?.let(::Launch)
        }
    }
}

enum class TipKind { CARD, INPUT_WOKE, PAUSED_MEDIA, CHANNEL_NOW, RESUME_APP, LEAVING, LAST_APP, FIRST_STEP }

/**
 * The one card in the Tip slot. Everything the system chose prints its evidence in [receipt] or is not shown (UX-R4);
 * the first step claims nothing, so its [receipt] may be empty.
 * [key] identifies the proposal for "не сейчас": `card:<id>`, `app:<pkg>`, `input:<source>`, `media:<pkg>`, `first-step`.
 */
data class Tip(
    val kind: TipKind,
    val kicker: String,
    val title: String,
    val receipt: String,
    val actionLabel: String,
    val action: TipAction,
    val needsConfirm: Boolean,
    val key: String,
    /** A card pushed by Home Assistant. */
    val fromHa: Boolean = false,
)

/** A pushed suggestion from `cards.json`, written by something that runs a model and read by a router that has none. */
data class IntentCard(
    val id: String,
    val title: String,
    val action: CardAction,
    val reason: String,
    val validFromMs: Long,
    val validUntilMs: Long,
    val now: Boolean,
    val priority: Int,
    /** Pushed by Home Assistant (`command_suggest`), not by the file. */
    val fromHa: Boolean = false,
)

/** [source] is `hdmi1..3` or `av`: the input that woke the projector at [atMs]. */
data class InputWake(val source: String, val atMs: Long)

/** BACK on the Tip at [atMs]: the proposal with this [key] is skipped for a day. */
data class Dismissal(val key: String, val atMs: Long)

/** A media session of [packageName] in the paused state; [title] is the track or video, when the app says. */
data class PausedMedia(val packageName: String, val title: String?)

/** A title of Мой список that RTVE says it is about to remove. */
data class LeavingTitle(val id: String, val name: String, val addedAtMs: Long)

object Leaving {
    /** A second BACK on the same leaving title ends its proposals for good. */
    const val MAX_BACKS = 2
    private const val KEY_PREFIX = "title:"

    fun key(id: String): String = "${KEY_PREFIX}rtve:pr:$id"

    /** The RTVE titles of [watchlist] that are among [expiring], the longest listed first. */
    fun of(watchlist: List<SavedTitle>, expiring: List<dev.xgimitv.home.core.shelf.ShelfTitle>): List<LeavingTitle> {
        val keys = expiring.mapTo(HashSet()) { it.key }
        return watchlist
            .filter { it.title.source == TitleSource.RTVE && it.title.kind != TitleKind.EPISODE && it.title.key in keys }
            .sortedBy { it.atMs }
            .map { LeavingTitle(it.title.id, it.title.name, it.atMs) }
    }

    /** The BACK counts after BACK on the Tip with [key]; only a leaving title is counted. */
    fun afterBack(counts: Map<String, Int>, key: String): Map<String, Int> =
        if (key.startsWith(KEY_PREFIX)) counts + (key to (counts[key] ?: 0) + 1) else counts
}

/**
 * What the shelf knows from the user's own actions, never from trending or popular lists (AC-30).
 * [nowPlaying] is the cached programme by `idAsset`; [justClosedKey] is the channel or title the user just left.
 */
data class ShelfFacts(
    val channelLaunches: List<ChannelLaunch> = emptyList(),
    val nowPlaying: Map<String, Programme> = emptyMap(),
    val leaving: List<LeavingTitle> = emptyList(),
    val lastTitle: SavedTitle? = null,
    val justClosedKey: String? = null,
    val backCounts: Map<String, Int> = emptyMap(),
)

/** Facts for one router run; all of it is local. [events] are launch events, [justClosed] the app the user just left. */
data class TipContext(
    val nowMs: Long,
    val zone: ZoneId,
    val suggestionsEnabled: Boolean = true,
    val events: List<LaunchEvent> = emptyList(),
    val inputWake: InputWake? = null,
    val dismissals: List<Dismissal> = emptyList(),
    val justClosed: String? = null,
    val cards: List<IntentCard> = emptyList(),
    /** In the system's priority order. */
    val paused: List<PausedMedia> = emptyList(),
    val shelf: ShelfFacts = ShelfFacts(),
)

/**
 * [installed] maps package to label; [excluded] are hidden apps and the launcher itself; [knownTileIds] are the HA tiles
 * the owner chose on the phone; [dockHasRoom] is true when an app opened now would take a place in the dock.
 */
data class TipEnv(
    val installed: Map<String, String>,
    val excluded: Set<String> = emptySet(),
    val knownTileIds: Set<String> = emptySet(),
    /** Their names, by tile id: a card that acts on a tile says which. */
    val tileNames: Map<String, String> = emptyMap(),
    val dockHasRoom: Boolean = false,
)
