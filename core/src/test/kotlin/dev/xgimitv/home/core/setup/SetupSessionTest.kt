package dev.xgimitv.home.core.setup

import java.net.URLEncoder
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** media-shelf AC-24..AC-27: the one-time code, what the phone page accepts, and what never leaks. */
class SetupSessionTest {
    private val key = "0123456789abcdef0123456789abcdef"
    private val first = "aaaaaaaa"
    private val second = "bbbbbbbb"
    private val openedAt = 1_000L

    private fun session(mode: SetupMode = SetupMode.KEY): SetupSession {
        val codes = ArrayDeque(listOf(first, second, "cccccccc", "dddddddd"))
        return SetupSession(mode, openedAt) { codes.removeFirst() }
    }

    private fun get(code: String) = PageRequest("GET", "/$code")

    private fun post(code: String, value: String) = PageRequest("POST", "/$code", "v=" + URLEncoder.encode(value, "UTF-8"))

    private fun SetupSession.reply(request: PageRequest): PageResponse = assertIs<SetupAction.Reply>(handle(request)).response

    private fun SetupSession.check(request: PageRequest): SetupAction.Check = assertIs<SetupAction.Check>(handle(request))

    private fun assertExpired(response: PageResponse) {
        assertEquals(410, response.status)
        assertTrue("Ссылка больше не действует" in response.body)
        assertFalse("<form" in response.body, "a dead code must not offer the action")
    }

    @Test
    fun codesAreShortUnambiguousAndRandom() {
        val random = Random(1)
        val codes = List(200) { SetupCode.generate(random) }
        assertTrue(codes.all { c -> c.length == 8 && c.all { it in "abcdefghijkmnpqrstuvwxyz23456789" } }, codes.first())
        assertEquals(200, codes.toSet().size)
    }

    @Test
    fun addressAndNoNetwork() {
        assertEquals("192.168.1.40:8765/$first", session().address("192.168.1.40", 8765))
        assertNull(session().address(null, 8765))
    }

    @Test
    fun theKeyPageLinksToTmdbAndIsSelfContained() {
        val s = session()
        val page = s.reply(get(first))
        assertEquals(200, page.status)
        for (text in listOf("Ключ TMDB", "Отправить на проектор", "https://www.themoviedb.org/settings/api", "action=\"/$first\"", "name=\"v\"")) {
            assertTrue(text in page.body, "missing: $text")
        }
        for (external in listOf("<link", "src=", "@import", "url(http")) {
            assertFalse(external in page.body, "the page must not load anything: $external")
        }
        assertEquals(first, s.code, "looking does not use the code up")
        assertEquals(SetupPhase.WAITING, s.phase)
    }

    @Test
    fun aCodeTakesOneSubmission() {
        val s = session()
        assertEquals(key, s.check(post(first, "  $key \n")).value.value)
        assertEquals(SetupPhase.CHECKING, s.phase)
        assertExpired(s.reply(post(first, "another")))
        assertExpired(s.reply(get(first)))
        assertExpired(session().reply(get("zzzzzzzz")))
        assertExpired(session().reply(post("zzzzzzzz", key)))
        assertExpired(session().reply(PageRequest("GET", "/favicon.ico")))
    }

    @Test
    fun anEmptySubmissionDoesNotBurnTheCode() {
        val s = session()
        assertEquals(200, s.reply(post(first, "   ")).status)
        assertEquals(first, s.code)
        assertEquals(SetupPhase.WAITING, s.phase)
    }

    @Test
    fun afterRejectionANewCode() {
        val s = session()
        s.check(post(first, key))
        val page = s.finish(CheckResult.REJECTED)
        assertEquals(200, page.status)
        assertTrue("TMDB не принял этот ключ" in page.body)
        assertTrue("action=\"/$second\"" in page.body)
        assertEquals(second, s.code)
        assertEquals(SetupPhase.REJECTED, s.phase)
        assertExpired(s.reply(get(first)))
        assertEquals("next", s.check(post(second, "next")).value.value)
    }

    @Test
    fun couldNotCheckHoldsTheValueForRetry() {
        val s = session()
        s.check(post(first, key))
        val page = s.finish(CheckResult.UNCHECKED)
        assertTrue("TMDB не отвечает" in page.body && "не сохранён" in page.body)
        assertTrue("action=\"/$second\"" in page.body)
        assertEquals(SetupPhase.UNCHECKED, s.phase)

        assertEquals(key, s.retry()?.value)
        assertEquals(SetupPhase.CHECKING, s.phase)
        s.finish(CheckResult.UNCHECKED)
        s.close()
        assertNull(s.retry(), "the held value is gone on leaving")
    }

    @Test
    fun acceptedEndsTheSession() {
        val s = session()
        s.check(post(first, key))
        assertTrue("Ключ принят" in s.finish(CheckResult.ACCEPTED).body)
        assertEquals(SetupPhase.ACCEPTED, s.phase)
        assertExpired(s.reply(get(first)))
        assertNull(s.submitFromTv("more"))
        assertNull(s.retry())
    }

    @Test
    fun theKeyIsNeverEchoedOrPrinted() {
        // A request carries the key in its body, so printing one must not show it.
        assertFalse(key in post(first, key).toString(), "PageRequest.toString must redact the body")
        for (result in listOf(CheckResult.ACCEPTED, CheckResult.REJECTED, CheckResult.UNCHECKED)) {
            val s = session()
            val action = s.check(post(first, key))
            assertFalse(key in action.toString())
            assertFalse(key in action.value.toString())
            assertFalse(key in s.finish(result).body, "$result")
            assertFalse(key in s.reply(get(s.code)).body, "$result")
        }
    }

    @Test
    fun playlistAddressIsCheckedAndEscaped() {
        val s = session(SetupMode.PLAYLIST)
        val form = s.reply(get(first)).body
        assertTrue("Свой плейлист" in form && "Адрес списка" in form)
        val address = "http://example.org/a\"><script>alert(1)</script>"
        assertEquals(address, s.check(post(first, "  $address  ")).value.value)

        val rejected = s.finish(CheckResult.REJECTED).body
        assertTrue("нет списка каналов" in rejected)
        assertFalse("<script>alert" in rejected, "the prefilled address must be escaped")
        assertTrue("&lt;script&gt;alert" in rejected)

        s.check(post(second, "http://example.org/list.m3u"))
        assertTrue("Найдено 84 канала" in s.finish(CheckResult.ACCEPTED, channelCount = 84).body)

        assertEquals("https://x/p.m3u", PlaylistCheck.address(" https://x/p.m3u "))
        assertNull(PlaylistCheck.address("ftp://x/p.m3u"))
        assertNull(PlaylistCheck.address("привет"))
        assertEquals(CheckResult.UNCHECKED, PlaylistCheck.result(null))
        assertEquals(CheckResult.REJECTED, PlaylistCheck.result(0))
        assertEquals(CheckResult.ACCEPTED, PlaylistCheck.result(84))
    }

    @Test
    fun searchTextArrivesInCyrillic() {
        val s = session(SetupMode.SEARCH)
        val form = s.reply(get(first)).body
        assertTrue("Поиск в RTVE" in form && "Найти на проекторе" in form)
        assertEquals("Исабель & Co + 1", s.check(post(first, "Исабель & Co + 1")).value.value)
        assertTrue("Отправлено" in s.finish(CheckResult.ACCEPTED).body)
    }

    @Test
    fun tvFieldUsesTheSameRules() {
        val s = session()
        assertNull(s.submitFromTv("   "))
        assertEquals(key, assertNotNull(s.submitFromTv(" $key ")).value)
        assertEquals(SetupPhase.CHECKING, s.phase)
        assertExpired(s.reply(post(first, "from the phone")))
        s.finish(CheckResult.REJECTED)
        assertEquals(second, s.code)
    }

    @Test
    fun closingEndsTheCode() {
        val s = session()
        s.close()
        assertEquals(SetupPhase.CLOSED, s.phase)
        assertExpired(s.reply(get(first)))
        assertExpired(s.reply(post(first, key)))
        assertNull(s.submitFromTv(key))
        s.finish(CheckResult.ACCEPTED)
        assertEquals(SetupPhase.CLOSED, s.phase, "a late answer does not reopen the screen")
    }

    @Test
    fun hintAfterSixtyQuietSeconds() {
        val s = session()
        assertFalse(s.showHint(openedAt + 59_999))
        assertTrue(s.showHint(openedAt + 60_000))
        s.handle(get(first))
        assertFalse(s.showHint(openedAt + 120_000), "the phone got through")
    }

    // ---- virtual-window Tier B ----

    private fun postView(code: String, link: String, name: String) =
        PageRequest("POST", "/$code", "v=" + URLEncoder.encode(link, "UTF-8") + "&n=" + URLEncoder.encode(name, "UTF-8"))

    @Test
    fun aViewFormSubmitsItsLinkAndNameAndAnEmptyLinkIsStillAnswered() {
        val s = session(SetupMode.WINDOW_VIEW)
        val form = s.reply(get(first)).body
        for (text in listOf("name=\"v\"", "name=\"n\"", "maxlength=\"40\"", "Название", "Добавить на проектор")) {
            assertTrue(text in form, "missing: $text")
        }
        val link = "https://youtu.be/nviU2HYj-Jc?si=x&t=5"
        assertEquals(link, s.check(postView(first, link, "Моя гавань & пирс")).value.value)
        assertEquals("Моя гавань & пирс", s.name)
        assertTrue("Вид добавлен" in s.finish(CheckResult.ACCEPTED).body)

        val empty = session(SetupMode.WINDOW_VIEW)
        assertEquals("", empty.check(postView(first, "  ", "Пирс")).value.value)
        assertEquals("Пирс", empty.name)

        val tv = session(SetupMode.WINDOW_VIEW)
        assertEquals("", assertNotNull(tv.submitFromTv(" ", "Пирс")).value)
        assertEquals("Пирс", tv.name)
        assertEquals(SetupPhase.CHECKING, tv.phase)
    }

    @Test
    fun aRefusedViewKeepsBothValuesEscapedUnderANewCode() {
        val s = session(SetupMode.WINDOW_VIEW)
        s.check(postView(first, "</textarea><script>link", "\"><script>name"))

        val page = s.refuse("Это не ссылка на видео YouTube")

        assertEquals(200, page.status)
        assertTrue("Это не ссылка на видео YouTube" in page.body)
        assertTrue("&lt;/textarea&gt;&lt;script&gt;link" in page.body, "the link is kept")
        assertTrue("&quot;&gt;&lt;script&gt;name" in page.body, "the name is kept")
        assertFalse("<script>" in page.body)
        assertTrue("action=\"/$second\"" in page.body)
        assertEquals(second, s.code)
        assertEquals(SetupPhase.REJECTED, s.phase)
        assertExpired(s.reply(get(first)))
        assertEquals("https://youtu.be/x", s.check(postView(second, "https://youtu.be/x", "Пирс")).value.value)
    }

    @Test
    fun theSearchFormIsPrefilledAndAnEmptyQueryChangesNothing() {
        val codes = ArrayDeque(listOf(first, second))
        val s = SetupSession(SetupMode.WINDOW_SEARCH, openedAt, prefill = "горы & <море>") { codes.removeFirst() }
        val form = s.reply(get(first)).body
        assertTrue(">горы &amp; &lt;море&gt;</textarea>" in form, "prefilled with the current query")
        assertTrue("maxlength=\"100\"" in form)
        assertTrue("Отправить на проектор" in form)

        assertEquals(200, s.reply(post(first, "   ")).status)
        assertNull(s.submitFromTv("  "))
        assertEquals(first, s.code)
        assertEquals(SetupPhase.WAITING, s.phase)

        assertEquals("водопады", s.check(post(first, " водопады ")).value.value)
        assertTrue("Запрос изменён" in s.finish(CheckResult.ACCEPTED).body)
    }

    // ---- wire ----

    private fun read(text: String) = HttpRequests.read(text.toByteArray().inputStream())

    @Test
    fun readsARequestByByteLength() {
        val body = "v=Привет"
        val request = read("POST /abc HTTP/1.1\r\nHost: tv\r\ncontent-length: ${body.toByteArray().size}\r\n\r\n$body")
        assertEquals(PageRequest("POST", "/abc", body), request)
        assertEquals(PageRequest("GET", "/abc"), read("GET /abc HTTP/1.1\r\nHost: tv\r\n\r\n"))
    }

    @Test
    fun refusesOversizedOrMalformed() {
        assertNull(read("POST /a HTTP/1.1\r\nContent-Length: 9000\r\n\r\n" + "x".repeat(9000)))
        assertNull(read("GET /a HTTP/1.1\r\nX: " + "x".repeat(9000) + "\r\n\r\n"))
        assertNull(read("POST /a HTTP/1.1\r\nContent-Length: 50\r\n\r\nv=short"))
        assertNull(read("POST /a HTTP/1.1\r\nContent-Length: -1\r\n\r\n"))
        assertNull(read("garbage"))
        assertNull(read(""))
    }

    @Test
    fun aResponseIsAWholeHttpAnswer() {
        val text = String(PageResponse(200, "Привет").bytes(), Charsets.UTF_8)
        assertTrue(text.startsWith("HTTP/1.1 200"), text)
        for (header in listOf("Content-Length: 12\r\n", "Cache-Control: no-store\r\n", "Connection: close\r\n", "charset=utf-8")) {
            assertTrue(header in text, "missing: $header")
        }
        assertTrue(text.endsWith("\r\n\r\nПривет"))
    }
}
