package dev.xgimitv.home.core.message

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard
import kotlin.test.Test
import kotlin.test.assertEquals

/** home-assistant AC-12, D-A12: which `now` cards are announced. An announcement is a message and acts on nothing. */
class CardIntakeTest {
    private val input = CardAction.Launch(LaunchAction.Input("hdmi2"))

    private fun card(id: String, action: CardAction = input, now: Boolean = true, until: Long = 9_000) =
        IntentCard(id, id, action, "r", validFromMs = 1_000, validUntilMs = until, now = now, priority = 0)

    private val tiles = setOf("scene.kino")

    private fun intake(cards: List<IntentCard>, seen: Set<String> = emptySet(), homeVisible: Boolean = true) =
        MessageIntake.cards(cards, seen, tiles, homeVisible, nowMs = 5_000)

    @Test
    fun aNowCardForAChosenTileIsAnnounced() {
        val card = card("movie", CardAction.HaTile("scene.kino"))
        val shown = intake(listOf(card))
        assertEquals(listOf(card), shown.shown)
        assertEquals(emptyList<IntentCard>(), shown.logged)
        assertEquals(setOf("movie"), shown.seen)

        val away = intake(listOf(card), homeVisible = false)
        assertEquals(emptyList<IntentCard>(), away.shown)
        assertEquals(listOf(card), away.logged)
    }

    @Test
    fun aCardForATileThatWasNotChosenSaysNothingAndIsNotMarkedSeen() {
        val result = intake(listOf(card("door", CardAction.HaTile("lock.front"))))
        assertEquals(emptyList<IntentCard>(), result.shown + result.logged)
        assertEquals(emptySet<String>(), result.seen)
    }

    @Test
    fun onlyNewNowCardsInsideTheirWindowAreAnnounced() {
        val result = intake(
            listOf(card("seen"), card("later", now = false), card("ended", until = 5_000), card("new")),
            seen = setOf("seen", "gone"),
        )
        assertEquals(listOf("new"), result.shown.map { it.id })
        // What is no longer in the cards is forgotten.
        assertEquals(setOf("seen", "new"), result.seen)
    }
}
