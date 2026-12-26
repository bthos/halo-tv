package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant AC-2, AC-9, AC-14: when a new link is needed, when to try again, and why it failed. */
class LinkStateTest {
    private fun LinkState.empty(atMs: Long, running: Boolean = true) = onWebhook(HaAnswer.EMPTY, atMs, running)

    @Test
    fun answersAreClassified() {
        assertEquals(HaAnswer.OK, HaProtocol.answer(ok("{}")))
        assertEquals(HaAnswer.EMPTY, HaProtocol.answer(ok("")))
        assertEquals(HaAnswer.GONE, HaProtocol.answer(ok("", 410)))
        assertEquals(HaAnswer.BAD, HaProtocol.answer(ok("oops", 500)))
        assertEquals(HaAnswer.UNREACHABLE, HaProtocol.answer(HaResponse.failed(HaReason.NO_ANSWER)))
    }

    @Test
    fun oneEmptyAnswerDuringAStartIsNotARelink() {
        assertFalse(LinkState().empty(0).relinkNeeded)
        assertFalse(LinkState().empty(0, running = false).empty(120_000, running = false).relinkNeeded)
        // Too close together, or a good answer in between.
        assertFalse(LinkState().empty(0).empty(59_999).relinkNeeded)
        assertFalse(LinkState().empty(0).onWebhook(HaAnswer.OK, 30_000, true).empty(61_000).relinkNeeded)
    }

    @Test
    fun twoEmptyAnswersWhileRunningAreARelink() {
        val state = LinkState().empty(0).empty(60_000)
        assertTrue(state.relinkNeeded)
        assertEquals(HaReason.DEVICE_DELETED, state.reason)
        assertTrue(LinkState().onWebhook(HaAnswer.GONE, 0, true).relinkNeeded)
    }

    @Test
    fun eachFailureHasItsOwnReason() {
        val texts = HaReason.entries.associateWith { it.text }
        assertEquals("имя не найдено", texts[HaReason.NAME_NOT_FOUND])
        assertEquals("ошибка сертификата", texts[HaReason.CERTIFICATE])
        assertEquals("сервер не отвечает", texts[HaReason.NO_ANSWER])
        assertEquals("вход отклонён", texts[HaReason.SIGN_IN_REJECTED])
        assertEquals("в Home Assistant выключен mobile_app", texts[HaReason.MOBILE_APP_OFF])
        assertEquals("устройство удалено в Home Assistant", texts[HaReason.DEVICE_DELETED])
        assertEquals("канал команд не открылся", texts[HaReason.CHANNEL_NOT_OPENED])
        // Approved by the owner, 2026-12-26 (spec Q9).
        assertEquals(
            "Этому пользователю запрещён вход извне: снимите “только локальная сеть” или привяжите по локальному адресу",
            texts[HaReason.REMOTE_SIGN_IN_REFUSED],
        )
    }

    @Test
    fun aRemoteSignInRefusalIsNotARelink() {
        val refused = LinkState().onFailure(HaReason.REMOTE_SIGN_IN_REFUSED)
        assertFalse(refused.relinkNeeded)
        assertEquals(HaReason.REMOTE_SIGN_IN_REFUSED, refused.reason)
        assertTrue(LinkState().onFailure(HaReason.SIGN_IN_REJECTED).relinkNeeded)
    }

    @Test
    fun backoffStopsGrowingAtFiveMinutes() {
        var state = LinkState()
        val delays = List(12) {
            state = state.onFailure(HaReason.NO_ANSWER)
            state.retryDelayMs
        }
        assertEquals(listOf<Long?>(1_000, 2_000, 4_000, 8_000), delays.take(4))
        assertEquals(listOf<Long?>(300_000, 300_000), delays.takeLast(2))
        // Network back or screen on.
        assertEquals(1_000L, state.resetBackoff().onFailure(HaReason.NO_ANSWER).retryDelayMs)
    }

    @Test
    fun noRetryAfterRelinkNeeded() {
        assertNull(LinkState().onWebhook(HaAnswer.GONE, 0, true).retryDelayMs)
    }
}
