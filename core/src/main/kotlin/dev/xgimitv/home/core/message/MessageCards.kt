package dev.xgimitv.home.core.message

import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard

object MessageCards {
    const val LIFETIME_MS = 7_000L

    /** The slot is 176 px: kicker, one line, receipt. 60 is a first guess, to be tuned on the projector (Q-10). */
    const val MAX_CHARS = 60

    private val whitespace = Regex("\\s+")

    /** Whitespace collapsed; text over [MAX_CHARS] is cut at a word boundary and ends in `…`, within the limit. */
    fun truncate(text: String): String {
        val line = whitespace.replace(text.trim(), " ")
        if (line.length <= MAX_CHARS) return line
        val room = MAX_CHARS - 1 // the ellipsis takes one char
        val space = line.lastIndexOf(' ', room)
        if (space > 0) return line.substring(0, space) + "…"
        val end = if (line[room - 1].isHighSurrogate()) room - 1 else room
        return line.substring(0, end) + "…"
    }
}

/** [shown] are drawn as message cards, [logged] go to the log; [seen] are the ids already announced, to be kept. */
data class CardsIntake(val shown: List<IntentCard>, val logged: List<IntentCard>, val seen: Set<String>)

/** What to do with something that arrived (Q-3, D-A12). */
enum class Intake { ShowCard, LogOnly, WaitForWake, Ignore }

object MessageIntake {
    fun forMessage(homeVisible: Boolean): Intake = if (homeVisible) Intake.ShowCard else Intake.LogOnly

    /**
     * A card outside its window is ignored. A card without `now` never replaces the Tip: it waits for the next wake.
     * A `now` card is drawn only while Home is visible, otherwise it goes to the log.
     */
    fun forCard(card: IntentCard, homeVisible: Boolean, nowMs: Long): Intake = when {
        nowMs < card.validFromMs || nowMs >= card.validUntilMs -> Intake.Ignore
        !card.now -> Intake.WaitForWake
        homeVisible -> Intake.ShowCard
        else -> Intake.LogOnly
    }

    /**
     * The `now` cards of [cards] that are new (D-A12). [cards] is every card there is: an id that left it is forgotten.
     * A card naming a tile that is not in [tileIds] says nothing and stays unseen.
     */
    fun cards(cards: List<IntentCard>, seen: Set<String>, tileIds: Set<String>, homeVisible: Boolean, nowMs: Long): CardsIntake {
        val shown = mutableListOf<IntentCard>()
        val logged = mutableListOf<IntentCard>()
        for (card in cards) {
            if (!card.now || card.id in seen) continue
            if (card.action is CardAction.HaTile && card.action.tileId !in tileIds) continue
            when (forCard(card, homeVisible, nowMs)) {
                Intake.ShowCard -> shown += card
                Intake.LogOnly -> logged += card
                Intake.WaitForWake, Intake.Ignore -> Unit
            }
        }
        val ids = cards.mapTo(HashSet()) { it.id }
        val kept = seen.filterTo(HashSet()) { it in ids }
        shown.forEach { kept += it.id }
        logged.forEach { kept += it.id }
        return CardsIntake(shown, logged, kept)
    }
}
