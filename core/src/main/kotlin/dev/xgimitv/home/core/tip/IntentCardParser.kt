package dev.xgimitv.home.core.tip

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** [warnings] name every card or file that was dropped and why; a clean file has none. */
data class IntentCards(val cards: List<IntentCard>, val warnings: List<String>)

/**
 * Reads `cards.json` (schema 1, see the feature's tech plan section 4). It is written by something outside the
 * launcher, so it never throws: a bad file gives no cards and a warning, a bad card is dropped and the rest load.
 * A card that cannot say why ([IntentCard.reason]) is never shown (UX-R4).
 */
object IntentCardParser {
    const val SCHEMA = 1
    const val MAX_CARDS = 20

    fun parse(json: String): IntentCards {
        val root = try {
            Json.parseToJsonElement(json.removePrefix("\uFEFF")) // Windows editors save a byte-order mark
        } catch (e: SerializationException) {
            return IntentCards(emptyList(), listOf("cards.json is not valid JSON: ${e.message}"))
        }
        val obj = root as? JsonObject ?: return IntentCards(emptyList(), listOf("cards.json must be a JSON object"))
        val schema = (obj["schema"] as? JsonPrimitive)?.intOrNull
        if (schema != SCHEMA) return IntentCards(emptyList(), listOf("unsupported cards.json schema: $schema (expected $SCHEMA)"))

        val warnings = mutableListOf<String>()
        val byId = LinkedHashMap<String, IntentCard>() // a later card with the same id replaces the earlier one
        val entries = obj["cards"] as? JsonArray ?: JsonArray(emptyList())
        entries.forEachIndexed { index, element ->
            when (val result = card(element)) {
                is Parsed.Ok -> byId[result.card.id] = result.card
                is Parsed.Dropped -> warnings += "card #${index + 1} dropped: ${result.why}"
            }
        }
        val cards = byId.values.toList()
        if (cards.size > MAX_CARDS) {
            warnings += "${cards.size} cards; only the first $MAX_CARDS are kept"
            return IntentCards(cards.take(MAX_CARDS), warnings)
        }
        return IntentCards(cards, warnings)
    }

    /** One card object of the file; null when it would be dropped. */
    internal fun one(element: JsonElement): IntentCard? = (card(element) as? Parsed.Ok)?.card

    private sealed interface Parsed {
        data class Ok(val card: IntentCard) : Parsed
        data class Dropped(val why: String) : Parsed
    }

    private fun card(element: JsonElement): Parsed {
        val o = element as? JsonObject ?: return Parsed.Dropped("not an object")
        val id = text(o["id"]) ?: return Parsed.Dropped("no id")
        val title = text(o["title"]) ?: return Parsed.Dropped("'$id' has no title")
        val reason = text(o["reason"]) ?: return Parsed.Dropped("'$id' has no reason, so it could not say why it is shown")
        val actionText = text(o["action"]) ?: return Parsed.Dropped("'$id' has no action")
        val action = CardAction.parse(actionText) ?: return Parsed.Dropped("'$id' has an unknown action '$actionText'")
        val from = (o["valid_from"] as? JsonPrimitive)?.longOrNull ?: 0L
        val until = (o["valid_until"] as? JsonPrimitive)?.longOrNull ?: return Parsed.Dropped("'$id' has no valid_until")
        if (until <= from) return Parsed.Dropped("'$id' ends before it starts (valid_until <= valid_from)")
        val now = (o["now"] as? JsonPrimitive)?.booleanOrNull ?: false
        val priority = (o["priority"] as? JsonPrimitive)?.intOrNull ?: 0
        return Parsed.Ok(IntentCard(id, title, action, reason, from, until, now, priority))
    }

    private fun text(element: JsonElement?): String? =
        (element as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
}
