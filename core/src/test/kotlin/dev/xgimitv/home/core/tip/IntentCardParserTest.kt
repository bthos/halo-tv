package dev.xgimitv.home.core.tip

import dev.xgimitv.home.core.launch.LaunchAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `cards.json` is written by something that runs a model (host CLI, phone, HA) and read by a router with no model (C4).
 * It is an external contract: it must never throw, never show a card that cannot say why, and never let a card
 * invent an HA service call (a card points at a tile that `config.json` already defines).
 */
class IntentCardParserTest {
    private fun card(extra: String = "", id: String = "movie", action: String = "ha:movie", reason: String = "Вы включили проектор в 21:38") =
        """{"id":"$id","title":"Запустить «Кино»","action":"$action","reason":"$reason","valid_from":1000,"valid_until":9000$extra}"""

    private fun file(vararg cards: String, schema: Int = 1) = """{"schema":$schema,"cards":[${cards.joinToString(",")}]}"""

    @Test
    fun aMinimalCardIsReadWithDefaults() {
        val r = IntentCardParser.parse(file(card()))
        assertEquals(emptyList(), r.warnings)
        val c = r.cards.single()
        assertEquals("movie", c.id)
        assertEquals("Запустить «Кино»", c.title)
        assertEquals(CardAction.HaTile("movie"), c.action)
        assertEquals("Вы включили проектор в 21:38", c.reason)
        assertEquals(1000L, c.validFromMs)
        assertEquals(9000L, c.validUntilMs)
        assertEquals(false, c.now)
        assertEquals(0, c.priority)
    }

    @Test
    fun nowAndPriorityAreRead() {
        val c = IntentCardParser.parse(file(card(""","now":true,"priority":7"""))).cards.single()
        assertEquals(true, c.now)
        assertEquals(7, c.priority)
    }

    @Test
    fun launchActionsReuseTheLaunchActionGrammar() {
        val cards = IntentCardParser.parse(
            file(
                card(id = "a", action = "app:com.plexapp.android"),
                card(id = "b", action = "input:hdmi2"),
                card(id = "c", action = "intent:https://example.com/x"),
            ),
        ).cards
        assertEquals(CardAction.Launch(LaunchAction.App("com.plexapp.android")), cards[0].action)
        assertEquals(CardAction.Launch(LaunchAction.Input("hdmi2")), cards[1].action)
        assertEquals(CardAction.Launch(LaunchAction.Uri("https://example.com/x")), cards[2].action)
    }

    @Test
    fun brokenJsonGivesNoCardsAndAWarningNotAnException() {
        val r = IntentCardParser.parse("{ nope")
        assertEquals(emptyList(), r.cards)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun unsupportedSchemaGivesNoCards() {
        val r = IntentCardParser.parse(file(card(), schema = 2))
        assertEquals(emptyList(), r.cards)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun aCardWithoutAReasonIsDroppedBecauseUxR4ForbidsAWeakClaim() {
        val r = IntentCardParser.parse(file(card(id = "blank", reason = "   "), card(id = "kept")))
        assertEquals(listOf("kept"), r.cards.map { it.id })
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun malformedCardsAreSkippedAndTheRestStillLoad() {
        val bad = listOf(
            """{"id":"x","title":"","action":"app:a","reason":"r","valid_from":1,"valid_until":9}""",
            """{"id":"x","title":"t","action":"bogus:a","reason":"r","valid_from":1,"valid_until":9}""",
            """{"id":"x","title":"t","action":"ha:","reason":"r","valid_from":1,"valid_until":9}""",
            """{"title":"t","action":"app:a","reason":"r","valid_from":1,"valid_until":9}""",
            """{"id":"x","title":"t","action":"app:a","reason":"r","valid_from":9,"valid_until":9}""",
            """{"id":"x","title":"t","action":"app:a","reason":"r","valid_from":1}""",
        )
        val r = IntentCardParser.parse(file(*bad.toTypedArray(), card(id = "kept")))
        assertEquals(listOf("kept"), r.cards.map { it.id })
        assertEquals(bad.size, r.warnings.size)
    }

    @Test
    fun theSameIdTwiceKeepsTheLaterCardAsARefresh() {
        val r = IntentCardParser.parse(file(card(id = "a", reason = "old"), card(id = "a", reason = "new")))
        assertEquals(listOf("new"), r.cards.map { it.reason })
    }

    @Test
    fun moreThanTwentyCardsKeepsTheFirstTwentyWithAWarning() {
        val many = (1..25).map { card(id = "c$it") }
        val r = IntentCardParser.parse(file(*many.toTypedArray()))
        assertEquals(20, r.cards.size)
        assertEquals("c1", r.cards.first().id)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun unknownKeysAreIgnored() {
        val r = IntentCardParser.parse(file(card(""","future":{"x":1}""")))
        assertEquals(1, r.cards.size)
    }
}
