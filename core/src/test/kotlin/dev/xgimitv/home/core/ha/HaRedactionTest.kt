package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** home-assistant AC-8: nothing that may be logged prints a token, the code or the webhook id. */
class HaRedactionTest {
    private fun assertClean(value: Any) {
        val text = value.toString()
        for (secret in listOf(ACCESS, REFRESH, AUTH_CODE, OLD_HOOK, NEW_HOOK)) {
            assertFalse(secret in text, "${value::class.simpleName} prints a secret")
        }
    }

    @Test
    fun noSecretAppearsInToStringOfRequestsResponsesLinkOrPages() {
        val ha = FakeHa()
        val linked = assertIs<LinkResult.Linked>(HaFlows.link(ha, BASE, CLIENT_ID, Secret(AUTH_CODE), device))
        HaFlows.unlink(ha, storedLink(), device) {}
        assertTrue(ha.requests.size >= 4)
        ha.requests.forEach(::assertClean)
        for (value in listOf(
            linked,
            linked.link,
            storedLink(),
            tokens,
            registration(NEW_HOOK),
            HaAuth.tokenAnswer(tokens),
            HaAuth.callback("/x/cb?code=$AUTH_CODE&state=s", "s"),
        )) {
            assertClean(value)
        }
    }
}
