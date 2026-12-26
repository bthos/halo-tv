package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** home-assistant AC-1: the sign-in round trip on HA's own page. */
class HaAuthTest {
    private fun form(text: String) = text.substringAfter('?').split('&').associate {
        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    @Test
    fun theAuthorizeUrlCarriesTheClientAndTheState() {
        val url = HaAuth.authorizeUrl(BASE, CLIENT_ID, "$CLIENT_ID/cb", "st-1")
        assertTrue(url.startsWith("$BASE/auth/authorize?"), url)
        val query = form(url)
        assertEquals(CLIENT_ID, query["client_id"])
        assertEquals("$CLIENT_ID/cb", query["redirect_uri"])
        assertEquals("st-1", query["state"])
    }

    @Test
    fun theCallbackNeedsTheStateWeSent() {
        val accepted = assertIs<AuthCallback.Code>(HaAuth.callback("/x/cb?code=abc&state=st-1", "st-1"))
        assertEquals(Secret("abc"), accepted.code)
        for (path in listOf("/x/cb?code=abc&state=other", "/x/cb?code=abc", "/x/cb?state=st-1", "/x/cb")) {
            assertIs<AuthCallback.Refused>(HaAuth.callback(path, "st-1"), path)
        }
    }

    @Test
    fun aDeniedSignInIsReportedAsCancelled() {
        assertIs<AuthCallback.Cancelled>(HaAuth.callback("/x/cb?error=access_denied&state=st-1", "st-1"))
    }

    @Test
    fun formBodiesEncodeTheClientId() {
        val exchange = HaAuth.exchangeBody(Secret("a b&c"), CLIENT_ID)
        assertTrue("client_id=http%3A%2F%2F192.168.1.40%3A8765" in exchange, exchange)
        assertEquals(mapOf("grant_type" to "authorization_code", "code" to "a b&c", "client_id" to CLIENT_ID), form(exchange))
        assertEquals(
            mapOf("grant_type" to "refresh_token", "refresh_token" to "r+1", "client_id" to CLIENT_ID),
            form(HaAuth.refreshBody(Secret("r+1"), CLIENT_ID)),
        )
        assertEquals(mapOf("token" to "r+1"), form(HaAuth.revokeBody(Secret("r+1"))))
    }

    @Test
    fun tokenAnswersAreToldApart() {
        val issued = assertIs<TokenAnswer.Tokens>(HaAuth.tokenAnswer(tokens))
        assertEquals(Secret(ACCESS), issued.access)
        assertEquals(Secret(REFRESH), issued.refresh)
        assertEquals(1800, issued.expiresInSec)
        // A refresh returns no new refresh token.
        assertEquals(null, assertIs<TokenAnswer.Tokens>(HaAuth.tokenAnswer(ok("""{"access_token":"a","expires_in":1800}"""))).refresh)

        fun reason(response: HaResponse) = assertIs<TokenAnswer.Failed>(HaAuth.tokenAnswer(response)).reason
        assertEquals(HaReason.SIGN_IN_REJECTED, reason(ok("""{"error":"invalid_grant"}""", 400)))
        assertEquals(
            HaReason.REMOTE_SIGN_IN_REFUSED,
            reason(ok("""{"error":"access_denied","error_description":"User cannot authenticate remotely"}""", 403)),
        )
        assertEquals(HaReason.CERTIFICATE, reason(HaResponse.failed(HaReason.CERTIFICATE)))
        assertEquals(HaReason.NO_ANSWER, reason(ok("<html>bad gateway</html>", 502)))
    }
}
