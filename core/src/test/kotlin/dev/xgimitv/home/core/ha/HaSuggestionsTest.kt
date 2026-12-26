package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.config.Config
import dev.xgimitv.home.core.confirm.ConfirmPolicy
import dev.xgimitv.home.core.home.HaTileSpec
import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.home.HomeInputs
import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.IntentCardParser
import dev.xgimitv.home.core.tip.Tip
import dev.xgimitv.home.core.tip.TipContext
import dev.xgimitv.home.core.tip.TipKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** home-assistant AC-12: a `command_suggest` push is one intent card, kept and offered in the Tip. */
class HaSuggestionsTest {
    private val now = TestTime.utc(2026, 12, 26, 21, 0)
    private val later = now + 60 * 60 * 1000

    private fun data(
        id: String = "movie",
        action: String = "ha:scene.kino",
        title: String = "Свет для кино",
        until: String = "$later",
        extra: String = "",
    ) = """{"id":"$id","title":"$title","reason":"Стемнело, проектор включён","action":"$action","valid_until":$until$extra}"""

    private fun push(data: String) = HaCommands.parse("""{"message":"command_suggest","data":$data}""")

    private fun suggestion(data: String) = assertIs<Incoming.Suggest>(push(data))

    private fun stored(vararg data: String): String =
        data.fold(null as String?) { kept, card -> HaSuggestions.add(kept, suggestion(card), now) }!!

    private fun tile(id: String, name: String) = HaTileSpec(id, name, confirm = false, status = TileStatus(TileState.OFF, ""))

    private fun tip(stored: String, vararg tiles: HaTileSpec): Tip = HomeBuilder.build(
        HomeInputs(
            config = Config(),
            installed = emptyMap(),
            haTiles = tiles.toList(),
            ctx = TipContext(now, TestTime.UTC, cards = HaSuggestions.cards(stored)),
        ),
    ).tip!!

    @Test
    fun aSuggestionCarriesOneCard() {
        val card = suggestion(data(extra = ""","valid_from":1000,"now":true,"priority":3""")).card
        assertEquals("movie", card.id)
        assertEquals("Свет для кино", card.title)
        assertEquals("Стемнело, проектор включён", card.reason)
        assertEquals(CardAction.HaTile("scene.kino"), card.action)
        assertEquals(1000L, card.validFromMs)
        assertEquals(later, card.validUntilMs)
        assertEquals(true, card.now)
        assertEquals(3, card.priority)
    }

    @Test
    fun aTemplatedTimeArrivesAsTextAndIsRead() {
        assertEquals(later, suggestion(data(until = "\"$later\"")).card.validUntilMs)
    }

    @Test
    fun aCardThatBreaksTheCardRulesIsIgnored() {
        for (bad in listOf(
            "{}",
            "[${data()}]",
            "\"movie\"",
            data(id = ""),
            data(title = " "),
            data(action = "reboot:now"),
            data(action = "ha:"),
            data(until = "0"),
            """{"id":"a","title":"t","action":"ha:scene.kino","valid_until":$later}""",
        )) assertEquals(Incoming.Ignored, push(bad), bad)
        assertEquals(Incoming.Ignored, HaCommands.parse("""{"message":"command_suggest"}"""))
    }

    @Test
    fun aCardFromHomeAssistantCarriesNoUri() {
        for (action in listOf("intent:https://example.com/x", "intent:#Intent;action=android.settings.SETTINGS;end")) {
            assertEquals(Incoming.Ignored, push(data(action = action)), action)
        }
        // The control: an app and an input are carried.
        assertEquals(CardAction.Launch(LaunchAction.App("com.example.player")), suggestion(data(action = "app:com.example.player")).card.action)
        assertEquals(CardAction.Launch(LaunchAction.Input("hdmi2")), suggestion(data(action = "input:hdmi2")).card.action)
    }

    @Test
    fun keptCardsSurviveAsTextAndALaterOneWithTheSameIdReplaces() {
        val kept = stored(data(), data(id = "tv", action = "input:hdmi2"), data(title = "Кино снова"))
        val cards = HaSuggestions.cards(kept).associateBy { it.id }
        assertEquals(setOf("movie", "tv"), cards.keys)
        assertEquals("Кино снова", cards.getValue("movie").title)
        assertEquals(CardAction.Launch(LaunchAction.Input("hdmi2")), cards.getValue("tv").action)
        assertEquals(later, cards.getValue("tv").validUntilMs)
    }

    @Test
    fun nothingStoredOrUnreadableIsNoCards() {
        for (text in listOf(null, "", "not json")) assertEquals(emptyList<IntentCard>(), HaSuggestions.cards(text), "$text")
    }

    @Test
    fun theOldestCardMakesRoomAfterTwenty() {
        val kept = stored(*Array(IntentCardParser.MAX_CARDS + 1) { data(id = "c$it") })
        assertEquals((1..IntentCardParser.MAX_CARDS).map { "c$it" }.toSet(), HaSuggestions.cards(kept).map { it.id }.toSet())
    }

    @Test
    fun anEndedCardIsDroppedWhenTheNextArrives() {
        val first = HaSuggestions.add(null, suggestion(data(id = "old", until = "${now + 1}")), now)
        val second = HaSuggestions.add(first, suggestion(data(id = "new")), now + 1)
        assertEquals(listOf("new"), HaSuggestions.cards(second).map { it.id })
    }

    @Test
    fun aRepeatedIdLeavesOneCardWhichCountsAsTheNewest() {
        val full = stored(*Array(IntentCardParser.MAX_CARDS) { data(id = "c$it") })
        val replaced = HaSuggestions.add(full, suggestion(data(id = "c0", title = "Снова")), now)
        assertEquals(listOf("Снова"), HaSuggestions.cards(replaced).filter { it.id == "c0" }.map { it.title })
        // The next one pushes out c1, now the oldest, and not the c0 received again.
        val next = HaSuggestions.add(replaced, suggestion(data(id = "extra")), now)
        assertEquals((2..<IntentCardParser.MAX_CARDS).map { "c$it" } + listOf("c0", "extra"), HaSuggestions.cards(next).map { it.id })
    }

    @Test
    fun aStoredCardWithAUriIsNotReadBack() {
        val kept = """{"schema":1,"cards":[${data(action = "intent:https://example.com/x")},${data(id = "tv", action = "input:hdmi2")}]}"""
        assertEquals(listOf("tv"), HaSuggestions.cards(kept).map { it.id })
    }

    @Test
    fun thePushedFileWinsAnIdBothUse() {
        val own = IntentCard("movie", "Своя", CardAction.Launch(LaunchAction.Input("hdmi1")), "r", 0, later, now = false, priority = 0)
        val merged = HaSuggestions.merged(listOf(own), stored(data(), data(id = "tv", action = "input:hdmi2")))
        assertEquals(listOf("movie" to false, "tv" to true), merged.map { it.id to it.fromHa })
    }

    @Test
    fun aSceneCardSaysItComesFromHomeAssistantAndNamesTheTile() {
        val tip = tip(stored(data()), tile("scene.kino", "Кино"))
        assertEquals(TipKind.CARD, tip.kind)
        assertEquals("Предложение от Home Assistant", tip.kicker)
        assertEquals("Свет для кино", tip.title)
        assertEquals("Стемнело, проектор включён", tip.receipt)
        assertEquals("OK, запустить «Кино»", tip.actionLabel)
        assertTrue(ConfirmPolicy.required(tip))
    }

    @Test
    fun aLockCardTakesTwoOksAndNamesNoDirectionBeforeThem() {
        val tip = tip(stored(data(action = "ha:lock.front")), tile("lock.front", "Дверь"))
        assertEquals("OK, запустить", tip.actionLabel)
        assertTrue(ConfirmPolicy.required(tip))
        // HA's title says nothing of a door, so the owner's name of the tile does.
        assertEquals("Дверь · Свет для кино", tip.title)
    }

    @Test
    fun aCardNamingATileThatWasNotChosenIsNotOffered() {
        val tip = tip(stored(data(action = "ha:lock.front")), tile("scene.kino", "Кино"))
        assertEquals(TipKind.FIRST_STEP, tip.kind)
        // The control: the same card is offered once its tile is chosen.
        assertEquals("card:movie", tip(stored(data(action = "ha:lock.front")), tile("lock.front", "Дверь")).key)
    }
}
