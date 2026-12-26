package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/** home-assistant slice 3: the websocket sign-in, one for the push channel and voice. */
class SocketAuthTest {
    private fun step(text: String) = SocketAuth.step(text, Secret(ACCESS))

    @Test
    fun authRequiredIsAnsweredWithTheToken() {
        val send = assertIs<AuthStep.Send>(step("""{"type":"auth_required","ha_version":"2026.10.4"}"""))
        val body = Json.parseToJsonElement(send.text.value).jsonObject
        assertEquals("auth", body.getValue("type").jsonPrimitive.content)
        assertEquals(ACCESS, body.getValue("access_token").jsonPrimitive.content)
        assertFalse(ACCESS in send.toString())
        assertIs<AuthStep.Ok>(step("""{"type":"auth_ok"}"""))
    }

    @Test
    fun authInvalidCarriesItsReason() {
        val revoked = assertIs<AuthStep.Invalid>(step("""{"type":"auth_invalid","message":"Invalid access token or password"}"""))
        assertEquals(HaReason.SIGN_IN_REJECTED, revoked.reason)
        val local = assertIs<AuthStep.Invalid>(step("""{"type":"auth_invalid","message":"User cannot authenticate remotely"}"""))
        assertEquals(HaReason.REMOTE_SIGN_IN_REFUSED, local.reason)
    }

    @Test
    fun anythingElseIsNotPartOfTheSignIn() {
        for (text in listOf("""{"id":1,"type":"result","success":true}""", "not json", "[]")) {
            assertIs<AuthStep.Other>(step(text), text)
        }
    }
}
