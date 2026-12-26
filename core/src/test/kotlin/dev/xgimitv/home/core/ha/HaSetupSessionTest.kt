package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.PageRequest
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupAction
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant AC-1, AC-7: the phone visit — address, HA's sign-in, result. */
class HaSetupSessionTest {
    private val code = "aaaaaaaa"
    private val found = "http://192.168.1.10:8123"

    private fun session(found: String? = null) = HaSetupSession(CLIENT_ID, found, newCode = { code }, newState = { "st-1" })

    private fun HaSetupSession.reply(request: PageRequest): PageResponse = assertIs<SetupAction.Reply>(handle(request)).response

    private fun HaSetupSession.send(address: String) =
        handle(PageRequest("POST", "/$code", "v=" + URLEncoder.encode(address, "UTF-8")))

    /** Address accepted and reached; returns the answer that leads the phone to HA. */
    private fun HaSetupSession.signIn(address: String = "ha.example.com"): PageResponse {
        assertIs<SetupAction.Check>(send(address))
        return reached(true)
    }

    private fun query(url: String) = url.substringAfter('?').split('&').associate {
        it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    private fun callbackPath(location: String, result: String = "code=$AUTH_CODE", state: String? = null): String {
        val sent = query(location)
        assertEquals(CLIENT_ID, sent["client_id"])
        val redirect = URI(sent.getValue("redirect_uri"))
        assertEquals(CLIENT_ID, "${redirect.scheme}://${redirect.authority}", "HA accepts only the client's own origin")
        return "${redirect.path}?$result&state=${state ?: sent.getValue("state")}"
    }

    private fun assertAlert(page: PageResponse, text: String) {
        assertTrue("role=\"alert\"" in page.body, "errors are announced")
        assertTrue(text in page.body, "missing: $text")
    }

    @Test
    fun aCodeTakesOneAddress() {
        val s = session()
        val check = assertIs<SetupAction.Check>(s.send("ha.example.com"))
        assertEquals(Secret(BASE), check.value)
        assertEquals(410, s.reply(PageRequest("POST", "/$code", "v=other.example.com")).status)
        val redirect = s.reached(true)
        assertEquals(302, redirect.status)
        assertTrue(assertNotNull(redirect.location).startsWith("$BASE/auth/authorize?"))
        assertTrue("Location: ${redirect.location}\r\n" in String(redirect.bytes()))
    }

    @Test
    fun theSignInComesBackOnce() {
        val s = session()
        val location = assertNotNull(s.signIn().location)
        val path = callbackPath(location)
        val exchange = assertIs<SetupAction.Check>(s.handle(PageRequest("GET", path)))
        assertEquals(Secret(AUTH_CODE), exchange.value)
        assertEquals(410, s.reply(PageRequest("GET", path)).status)
        val page = s.linked(null)
        assertTrue("Проектор подключён" in page.body)
        assertFalse(AUTH_CODE in page.body)
    }

    @Test
    fun aCallbackWithAWrongStateIsRefused() {
        val s = session()
        val location = assertNotNull(s.signIn().location)
        val page = s.reply(PageRequest("GET", callbackPath(location, state = "forged")))
        assertEquals(410, page.status)
        // The real answer can still arrive.
        assertIs<SetupAction.Check>(s.handle(PageRequest("GET", callbackPath(location))))
    }

    @Test
    fun aCancelledSignInAndAFailedLinkAreSaid() {
        val cancelled = session()
        val location = assertNotNull(cancelled.signIn().location)
        assertAlert(cancelled.reply(PageRequest("GET", callbackPath(location, "error=access_denied"))), "Вход не выполнен")

        val refused = session()
        val back = assertNotNull(refused.signIn().location)
        refused.handle(PageRequest("GET", callbackPath(back)))
        assertAlert(refused.linked(HaReason.REMOTE_SIGN_IN_REFUSED), "Этому логину можно входить только из дома")
    }

    @Test
    fun aClosedScreenKillsTheVisit() {
        val s = session()
        val location = assertNotNull(s.signIn().location)
        s.close()
        assertEquals(410, s.reply(PageRequest("GET", callbackPath(location))).status)
        assertEquals(410, s.reply(PageRequest("GET", "/$code")).status)
    }

    @Test
    fun anHttpAddressShowsTheWarning() {
        val warning = "Адрес без защиты (http): в вашей сети Wi‑Fi можно подсмотреть доступ к дому."
        // Not redirected straight away: the warning is read first, then the owner goes on to HA.
        val page = session().signIn(found)
        assertEquals(200, page.status)
        assertNull(page.location)
        assertTrue(warning in page.body)
        assertTrue("href=\"$found/auth/authorize?" in page.body)
        assertEquals(1, page.body.split(warning).size - 1)
        // The phone reads it once: the form that offers an http address does not repeat it.
        val offered = session(found).reply(PageRequest("GET", "/$code"))
        assertTrue(found in offered.body, "the address found on the network is offered")
        assertFalse(warning in offered.body)
        assertEquals(302, session(found).signIn().status, "https goes straight to HA, with no warning")
    }

    @Test
    fun anotherAddressCanBeTypedAfterTheHttpStop() {
        val s = session()
        val stop = s.signIn(found)
        assertTrue("href=\"/$code\"" in stop.body)
        val form = s.reply(PageRequest("GET", "/$code"))
        assertEquals(200, form.status)
        assertEquals(302, s.signIn().status, "the https address typed instead is taken")
    }

    @Test
    fun phonePagesLabelFieldsAndAnnounceErrors() {
        val s = session()
        val form = s.reply(PageRequest("GET", "/$code"))
        for (text in listOf("Где ваш Home Assistant?", "<label", "Шаг 2 из 3", "name=\"v\"", "Дальше")) {
            assertTrue(text in form.body, "missing: $text")
        }
        val public = s.reply(PageRequest("POST", "/$code", "v=" + URLEncoder.encode("http://ha.example.com", "UTF-8")))
        assertAlert(public, "Для адреса вне дома нужен https://")
        assertIs<SetupAction.Check>(s.send("ha.example.com"), "a refused address does not use up the code")
        assertAlert(s.reached(false), "Проектор не открыл этот адрес.")
        assertIs<SetupAction.Check>(s.send("ha.example.com"))
    }
}
