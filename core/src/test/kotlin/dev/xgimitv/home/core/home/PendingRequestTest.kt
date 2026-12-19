package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** An HA tile never flips optimistically: it shows «отправляю…», then HA's answer, or the old state and a failure card (UX §4.6, UX-R7). */
class PendingRequestTest {
    private val off = TileStatus(TileState.OFF, "выключено")
    private val on = TileStatus(TileState.ON, "включено")
    private val sentAt = 1_000_000L

    @Test
    fun whileWaitingTheTileSaysSendingAndKeepsTheOldStateInReserve() {
        val p = PendingRequest(off, sentAt)
        assertEquals(TileStatus(TileState.PENDING, "отправляю…"), p.shown)
        assertEquals(TileOutcome.StillPending, p.resolve(report = null, nowMs = sentAt + 2_900))
    }

    @Test
    fun anAnswerFromHaIsTheOnlyThingThatChangesTheState() {
        assertEquals(TileOutcome.Updated(on), PendingRequest(off, sentAt).resolve(on, sentAt + 400))
    }

    @Test
    fun noAnswerWithinThreeSecondsRestoresTheOldStateAndNamesTheFailure() {
        val out = PendingRequest(off, sentAt).resolve(null, sentAt + 3_100)
        assertEquals(TileOutcome.Failed(off, "Запрос не отправлен. Home Assistant не отвечает."), out)
    }

    @Test
    fun aStaleTileThatFailsStaysStale() {
        val stale = TileStatus(TileState.STALE, "нет связи · 3 ч назад")
        val out = PendingRequest(stale, sentAt).resolve(null, sentAt + 3_100) as TileOutcome.Failed
        assertEquals(stale, out.restored)
    }

    @Test
    fun anAnswerThatArrivesAfterTheTimeoutIsStillTakenNotLost() {
        assertEquals(TileOutcome.Updated(on), PendingRequest(off, sentAt).resolve(on, sentAt + 5_000))
    }
}
