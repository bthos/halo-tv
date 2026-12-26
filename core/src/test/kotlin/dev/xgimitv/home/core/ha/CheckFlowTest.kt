package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant AC-9, AC-14: what «Проверить сейчас» and the background checks conclude. */
class CheckFlowTest {
    private fun check(ha: FakeHa, state: LinkState = LinkState(), atMs: Long = 0) =
        HaFlows.check(ha, storedLink(), state, atMs)

    private fun answering(hook: HaResponse) = FakeHa(hook = { hook })

    @Test
    fun aRevokedTokenNeedsANewLinkEvenWhileTheWebhookStillAnswers() {
        val outcome = check(answering(ok("{}")).apply { token = ok("""{"error":"invalid_grant"}""", 400) })
        assertTrue(outcome.state.relinkNeeded)
        assertEquals(HaReason.SIGN_IN_REJECTED, outcome.error)
    }

    @Test
    fun aDeletedDeviceIsToldFromAStartingHaByTime() {
        val first = check(answering(ok("")))
        assertNull(first.sent)
        val second = check(answering(ok("")), first.state, 60_000)
        assertEquals(HaReason.DEVICE_DELETED, second.error)
        assertTrue(second.state.relinkNeeded)
    }

    @Test
    fun aGoodAnswerNamesTheRouteAndNoError() {
        val outcome = check(answering(ok("{}")))
        assertEquals(HaRoute.OWN_ADDRESS, outcome.sent)
        assertNull(outcome.error)
    }
}
