package dev.xgimitv.home.core.ha

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** home-assistant AC-9: «ключ больше не действует» is said only after the old webhook id was seen dead. */
class UnlinkFlowTest {
    private var erased = 0

    private fun unlink(ha: FakeHa) = HaFlows.unlink(ha, storedLink(), device) { erased++ }

    private fun after(answer: HaResponse) = FakeHa(hook = { registered -> if (registered) answer else config })

    private fun FakeHa.assertRevoked() {
        val revoke = requests.single { it.url == "$BASE/auth/revoke" }
        assertTrue(REFRESH in revoke.body)
    }

    @Test
    fun anEmpty200AfterRotationClosesTheKey() {
        val ha = after(ok(""))
        assertEquals(UnlinkResult.KEY_CLOSED, unlink(ha))
        assertEquals(1, erased)
        ha.assertRevoked()
        // Probe the old id, register again without a push channel, probe the old id again, then revoke.
        val steps = ha.paths.filter { it != "/auth/token" && it != "/api/config" }
        assertEquals(
            listOf("/api/webhook/$OLD_HOOK", "/api/mobile_app/registrations", "/api/webhook/$OLD_HOOK", "/auth/revoke"),
            steps,
        )
        val registration = ha.requests.single { it.url.endsWith("/registrations") }
        assertFalse("push_websocket_channel\":true" in registration.body.replace(" ", ""), "no push channel")
    }

    @Test
    fun a410ClosesTheKey() {
        assertEquals(UnlinkResult.KEY_CLOSED, unlink(after(ok("", 410))))
        assertEquals(1, erased)
    }

    @Test
    fun aDeviceDeletedInHaIsNotRegisteredAgain() {
        // HA answers a deleted id with an empty 200 (not 410), as it did before the rotation.
        val ha = FakeHa(hook = { ok("") })
        assertEquals(UnlinkResult.KEY_CLOSED, HaFlows.unlink(ha, storedLink(), device, deviceDeleted = true) { erased++ })
        assertEquals(listOf("/auth/revoke"), ha.paths)
        ha.assertRevoked()
        assertEquals(1, erased)
    }

    @Test
    fun anOldIdStillAnsweringSaysTheKeyWorks() {
        // `{}` is a success, not an empty answer.
        assertEquals(UnlinkResult.KEY_STILL_WORKS, unlink(after(ok("{}"))))
        assertEquals(1, erased)
    }

    @Test
    fun anEmptyAnswerAlreadyBeforeRotationProvesNothing() {
        assertEquals(UnlinkResult.KEY_STILL_WORKS, unlink(FakeHa(hook = { ok("") })))
        assertEquals(1, erased)
    }

    @Test
    fun unreachableOrRevokedSaysTheKeyWorksAndStillErases() {
        val down = HaResponse.failed(HaReason.NO_ANSWER)
        assertEquals(UnlinkResult.KEY_STILL_WORKS, unlink(FakeHa(token = down, revoke = down, hook = { down })))
        val revoked = ok("""{"error":"invalid_grant"}""", 400)
        assertEquals(UnlinkResult.KEY_STILL_WORKS, unlink(FakeHa(token = revoked)))
        assertEquals(UnlinkResult.KEY_STILL_WORKS, unlink(FakeHa(register = down)))
        assertEquals(3, erased)
    }

    @Test
    fun aFailedRevokeStillErasesAndDoesNotCallTheTokenRevoked() {
        val ha = after(ok("")).apply { revoke = HaResponse.failed(HaReason.NO_ANSWER) }
        assertEquals(UnlinkResult.KEY_CLOSED_TOKEN_KEPT, unlink(ha))
        assertEquals(1, erased)
    }

    @Test
    fun theNewWebhookIdIsNeverUsed() {
        val ha = after(ok(""))
        unlink(ha)
        assertTrue(ha.requests.none { NEW_HOOK in it.url || NEW_HOOK in it.body })
    }
}
