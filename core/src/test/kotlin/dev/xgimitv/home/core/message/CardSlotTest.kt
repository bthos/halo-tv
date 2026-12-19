package dev.xgimitv.home.core.message

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.UTC
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A message lives 7 s, never takes focus, and always leaves a log entry; a new card replaces the old one (UX-R8, C7). */
class CardSlotTest {
    private val t0 = TestTime.utc(2026, 12, 19, 21, 42)
    private val msg = Message("Home Assistant", "Фильм начался, свет приглушён")

    @Test
    fun showingAMessageFillsTheSlotAndWritesTheLogAtThatMoment() {
        val slot = CardSlot().show(msg, t0, UTC)
        val card = assertNotNull(slot.card)
        assertEquals("Home Assistant", card.source)
        assertEquals("Фильм начался, свет приглушён", card.line)
        assertEquals("Осталось в журнале · 21:42", card.receipt)
        assertEquals(1, slot.log.count)
        assertEquals(LogEntry(t0, "Home Assistant", "Фильм начался, свет приглушён"), slot.log.entries.single())
    }

    @Test
    fun theCardLivesSevenSecondsThenGoesAndTheLogKeepsIt() {
        val slot = CardSlot().show(msg, t0, UTC)
        assertNotNull(slot.tick(t0 + 6_999).card)
        val gone = slot.tick(t0 + 7_000)
        assertNull(gone.card)
        assertEquals(1, gone.log.count)
    }

    @Test
    fun aNewCardReplacesTheOldOneAtOnceAndBothAreInTheLog() {
        val first = CardSlot().show(msg, t0, UTC)
        val second = first.show(Message("Голос", "Свет в гостиной выключен"), t0 + 3_000, UTC)
        assertEquals("Голос", second.card!!.source)
        assertEquals(listOf("Свет в гостиной выключен", "Фильм начался, свет приглушён"), second.log.entries.map { it.text })
    }

    @Test
    fun theSevenSecondsRestartWithTheNewCard() {
        val second = CardSlot().show(msg, t0, UTC).show(msg.copy(text = "ещё"), t0 + 5_000, UTC)
        assertNotNull(second.tick(t0 + 11_999).card)
        assertNull(second.tick(t0 + 12_000).card)
    }

    @Test
    fun aLongMessageIsCutOnTheCardAndKeptWholeInTheLog() {
        val long = "Home Assistant сообщает, что стиральная машина закончила цикл стирки и бельё можно достать прямо сейчас"
        val slot = CardSlot().show(Message("Home Assistant", long), t0, UTC)
        assertTrue(slot.card!!.line.length <= MessageCards.MAX_CHARS)
        assertTrue(slot.card!!.line.endsWith("…"))
        assertEquals(long, slot.log.entries.single().text)
    }

    @Test
    fun aMessageThatArrivesWhileHomeIsNotVisibleGoesToTheLogOnly() {
        val slot = CardSlot().logOnly(msg, t0)
        assertNull(slot.card)
        assertEquals(1, slot.log.count)
    }

    @Test
    fun aMessageThatArrivesWhileHomeIsNotVisibleDoesNotRemoveAVisibleCard() {
        val shown = CardSlot().show(msg, t0, UTC)
        val after = shown.logOnly(msg.copy(text = "потом"), t0 + 1_000)
        assertEquals(shown.card, after.card)
        assertEquals(2, after.log.count)
    }

    // ---- truncation (Q-10: the slot fits one line) ----

    @Test
    fun shortTextIsUntouchedAndWhitespaceIsCollapsed() {
        assertEquals("Фильм начался", MessageCards.truncate("Фильм начался"))
        assertEquals("Фильм начался", MessageCards.truncate("  Фильм \n начался  "))
    }

    @Test
    fun textOfExactlyTheLimitIsNotCut() {
        val exact = "а".repeat(MessageCards.MAX_CHARS)
        assertEquals(exact, MessageCards.truncate(exact))
    }

    @Test
    fun longTextIsCutAtAWordBoundaryWithAnEllipsisWithinTheLimit() {
        val text = "Стиральная машина закончила цикл стирки и бельё можно достать прямо сейчас, не забудьте"
        val cut = MessageCards.truncate(text)
        assertTrue(cut.length <= MessageCards.MAX_CHARS)
        assertTrue(cut.endsWith("…"))
        val body = cut.dropLast(1).trimEnd()
        assertTrue(text.startsWith(body))
        assertEquals(' ', text[body.length], "the cut falls between words")
    }

    @Test
    fun aSingleVeryLongWordIsStillCut() {
        val cut = MessageCards.truncate("x".repeat(500))
        assertEquals(MessageCards.MAX_CHARS, cut.length)
        assertTrue(cut.endsWith("…"))
    }

    // ---- intake: a launcher cannot draw over other apps (Q-3) ----

    private fun card(now: Boolean, from: Long = 0, until: Long = 1_000_000) =
        dev.xgimitv.home.core.tip.IntentCard("c", "t", dev.xgimitv.home.core.tip.CardAction.Launch(dev.xgimitv.home.core.launch.LaunchAction.App("a")), "r", from, until, now, 0)

    @Test
    fun aPlainMessageShowsOnlyWhenHomeIsVisible() {
        assertEquals(Intake.ShowCard, MessageIntake.forMessage(homeVisible = true))
        assertEquals(Intake.LogOnly, MessageIntake.forMessage(homeVisible = false))
    }

    @Test
    fun aNowCardShowsWhenVisibleAndOtherwiseGoesToTheLog() {
        assertEquals(Intake.ShowCard, MessageIntake.forCard(card(now = true), homeVisible = true, nowMs = 500))
        assertEquals(Intake.LogOnly, MessageIntake.forCard(card(now = true), homeVisible = false, nowMs = 500))
    }

    @Test
    fun aCardWithoutNowWaitsForTheNextWakeAndNeverReplacesTheTip() {
        assertEquals(Intake.WaitForWake, MessageIntake.forCard(card(now = false), homeVisible = true, nowMs = 500))
        assertEquals(Intake.WaitForWake, MessageIntake.forCard(card(now = false), homeVisible = false, nowMs = 500))
    }

    @Test
    fun aCardOutsideItsWindowIsIgnored() {
        assertEquals(Intake.Ignore, MessageIntake.forCard(card(now = true, from = 600, until = 900), homeVisible = true, nowMs = 500))
        assertEquals(Intake.Ignore, MessageIntake.forCard(card(now = true, from = 0, until = 400), homeVisible = true, nowMs = 500))
    }
}
