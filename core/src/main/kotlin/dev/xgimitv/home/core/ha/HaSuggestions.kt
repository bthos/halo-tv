package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.IntentCardParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The cards of `command_suggest` (AC-12), kept as the text of a `cards.json` file in the order received, the oldest
 * first. What is pushed and what is read back from the store pass the same checks.
 */
object HaSuggestions {
    /** The card [data] describes; null when it breaks the card rules or carries a URI, which HA may not open. */
    internal fun read(data: JsonObject): Incoming.Suggest? {
        val card = IntentCardParser.one(data) ?: return null
        val action = card.action
        if (action is CardAction.Launch && action.action is LaunchAction.Uri) return null
        return Incoming.Suggest(card.copy(fromHa = true), data)
    }

    /**
     * [stored] with [suggestion] as the newest card: it replaces the one with its id, ended cards go, and over
     * [IntentCardParser.MAX_CARDS] the oldest received goes.
     */
    fun add(stored: String?, suggestion: Incoming.Suggest, nowMs: Long): String {
        val kept = (entries(stored).filter { it.card.id != suggestion.card.id } + suggestion)
            .filter { nowMs < it.card.validUntilMs }
            .takeLast(IntentCardParser.MAX_CARDS)
        return buildJsonObject {
            put("schema", IntentCardParser.SCHEMA)
            put("cards", JsonArray(kept.map { it.data }))
        }.toString()
    }

    /** Unreadable: none. */
    fun cards(stored: String?): List<IntentCard> = entries(stored).map { it.card }

    /** The pushed file and HA's cards as one list. The owner's file wins an id both use: HA's card is not offered. */
    fun merged(file: List<IntentCard>, stored: String?): List<IntentCard> {
        val ids = file.mapTo(HashSet()) { it.id }
        return file + cards(stored).filter { it.id !in ids }
    }

    private fun entries(stored: String?): List<Incoming.Suggest> {
        val cards = HaProtocol.objectOf(stored ?: return emptyList())?.get("cards") as? JsonArray ?: return emptyList()
        return cards.mapNotNull { (it as? JsonObject)?.let(::read) }
    }
}
