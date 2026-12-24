package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.home.keepOrder
import java.io.File
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** virtual-window: the preset of live views, what OK and a card ask of YouTube, and the time at each place. */
class WindowViewsTest {
    private fun bundled(): List<WindowView> {
        val dir = System.getProperty("presetsDir") ?: error("system property presetsDir is not set")
        return WindowViews.parse(File(dir, "window/views.json").readText())
    }

    private fun view(zone: String = "America/New_York", key: String = "new-york", videoId: String = "x-DkRc804U4") =
        WindowView(key, "Нью-Йорк", "небоскрёбы", "Slow New York", ZoneId.of(zone), videoId)

    private fun entry(
        key: String = "a",
        place: String = "Венеция",
        what: String = "мост Риальто",
        source: String = "I Love You Venice",
        zone: String = "Europe/Rome",
        videoId: String = "nviU2HYj-Jc",
    ) = """{"key":"$key","place":"$place","what":"$what","source":"$source","zone":"$zone","videoId":"$videoId"}"""

    private fun preset(vararg entries: String) = entries.joinToString(",", "[", "]")

    @Test
    fun theBundledPresetPassesTheRulesForAPublishedList() {
        // The file is also the published list: no keys, places or zones are pinned, so publishing needs no test edit.
        val bytes = File(System.getProperty("presetsDir"), "window/views.json").length()
        assertTrue(bytes <= WindowViews.MAX_BYTES, "$bytes bytes")
        assertTrue(bundled().isNotEmpty())
    }

    @Test
    fun aPresetWithADuplicateBadIdUnknownZoneOrBlankTextIsRefused() {
        assertEquals(2, WindowViews.parse(preset(entry(), entry(key = "b", videoId = "HggWKlZv9yk"))).size)
        val refused = mapOf(
            "empty list" to "[]",
            "not a list" to "{}",
            "duplicate key" to preset(entry(), entry(videoId = "HggWKlZv9yk")),
            "duplicate id" to preset(entry(), entry(key = "b")),
            "short id" to preset(entry(videoId = "nviU2HYj")),
            "id with a query" to preset(entry(videoId = "nviU2HYj&t=")),
            "unknown zone" to preset(entry(zone = "Europe/Atlantis")),
            "blank key" to preset(entry(key = " ")),
            "blank place" to preset(entry(place = "")),
            "blank view" to preset(entry(what = " ")),
            "blank source" to preset(entry(source = "")),
        )
        for ((case, text) in refused) {
            assertFailsWith<IllegalArgumentException>(case) { WindowViews.parse(text) }
        }
    }

    @Test
    fun aViewOpensItsVideoInTheYouTubeTvApp() {
        val link = WindowViews.link(view())
        assertEquals("https://www.youtube.com/watch?v=x-DkRc804U4", link.uri)
        assertEquals("com.google.android.youtube.tv", link.packageName)
    }

    @Test
    fun aViewsPictureIsAskedByItsIdWithoutAnyKey() {
        assertEquals("https://i.ytimg.com/vi/x-DkRc804U4/mqdefault_live.jpg", WindowViews.thumbnail(view()))
    }

    @Test
    fun aReplacedStreamKeepsItsEntryOnTheList() {
        // The focus record names the entry, not the video (AC-5, AC-9).
        assertEquals("window:new-york", view().id)
        assertEquals(view().id, view(videoId = "nviU2HYj-Jc").id)
    }

    @Test
    fun localTimeFollowsDaylightSavingOfTheViewsZone() {
        // New York springs forward on 2026-03-08 at 07:00 UTC.
        assertEquals("там 01:59", WindowViews.localTime(view(), TestTime.utc(2026, 3, 8, 6, 59), h24 = true))
        assertEquals("там 03:00", WindowViews.localTime(view(), TestTime.utc(2026, 3, 8, 7, 0), h24 = true))
    }

    @Test
    fun aPlaceOnAnotherDateShowsItsOwnClockTime() {
        // Saturday evening in UTC is already Sunday morning in Sydney; no date is written.
        assertEquals("там 08:40", WindowViews.localTime(view("Australia/Sydney"), TestTime.EVENING, h24 = true))
    }

    @Test
    fun twelveHourFormatAndUtcAreWrittenAsSpecified() {
        assertEquals("там 4:40 PM", WindowViews.localTime(view(), TestTime.EVENING, h24 = false))
        assertEquals("там 12:05 AM", WindowViews.localTime(view(), TestTime.utc(2026, 12, 19, 5, 5), h24 = false))
        assertEquals("там 12:00 PM", WindowViews.localTime(view(), TestTime.utc(2026, 12, 19, 17, 0), h24 = false))
        assertEquals("UTC 21:40", WindowViews.localTime(view("UTC"), TestTime.EVENING, h24 = true))
        assertEquals("UTC 9:40 PM", WindowViews.localTime(view("UTC"), TestTime.EVENING, h24 = false))
    }

    /** [count] entries with their own keys and video ids. */
    private fun many(count: Int) =
        preset(*Array(count) { entry(key = "view-$it", videoId = "v" + it.toString().padStart(10, '0')) })

    @Test
    fun aListOverTheLimitsOrWithABadKeyOrControlCharacterIsRefusedWhole() {
        assertEquals(48, WindowViews.MAX_VIEWS)
        assertEquals(64 * 1024, WindowViews.MAX_BYTES)
        assertEquals(48, WindowViews.parse(many(48)).size)
        val atTheLimits = entry(key = "a-1".padEnd(40, 'z'), place = "п".repeat(40), what = "в".repeat(80), source = "s".repeat(60))
        assertEquals(1, WindowViews.parse(preset(atTheLimits)).size)

        // A good entry beside a bad one does not save the file.
        val good = entry(key = "good", videoId = "HggWKlZv9yk")
        val refused = mapOf(
            "49 entries" to many(49),
            "key of 41" to preset(good, entry(key = "a".repeat(41))),
            "upper case key" to preset(good, entry(key = "Venice")),
            "underscore in key" to preset(good, entry(key = "new_york")),
            "place of 41" to preset(good, entry(place = "п".repeat(41))),
            "view of 81" to preset(good, entry(what = "в".repeat(81))),
            "source of 61" to preset(good, entry(source = "s".repeat(61))),
            // Written as JSON escapes, so the file is well formed and the decoded text holds the character.
            "line break in place" to preset(good, entry(place = "Вене\\nция")),
            "bell in view" to preset(good, entry(what = "мост\\u0007")),
            "delete in source" to preset(good, entry(source = "Venice\\u007f")),
        )
        for ((case, text) in refused) {
            assertFailsWith<IllegalArgumentException>(case) { WindowViews.parse(text) }
        }
    }

    @Test
    fun fieldsTheAppDoesNotKnowAreIgnoredAndNeverChangeTheLink() {
        val extended = entry().dropLast(1) + ""","url":"https://example.org/x","package":"org.example","tags":["a"]}"""
        val views = WindowViews.parse(preset(extended))
        assertEquals(WindowViews.parse(preset(entry())), views)
        assertEquals("https://www.youtube.com/watch?v=nviU2HYj-Jc", WindowViews.link(views.single()).uri)
        assertEquals("com.google.android.youtube.tv", WindowViews.link(views.single()).packageName)
    }

    @Test
    fun aMissingOrRefusedTextGivesNoListSoTheBundledOneStays() {
        assertEquals(WindowViews.parse(preset(entry())), WindowViews.usable(preset(entry())))
        val refused = mapOf(
            "no text" to null,
            "empty" to "",
            "error page" to "<!DOCTYPE html><html><body>404: Not Found</body></html>",
            "truncated" to preset(entry()).dropLast(10),
            "a missing field" to """[{"key":"a"}]""",
            "one bad entry" to preset(entry(), entry(key = "b", videoId = "short")),
        )
        for ((case, text) in refused) {
            assertNull(WindowViews.usable(text), case)
        }
    }

    @Test
    fun aSavedListIsUsedOnlyByTheInstallThatSavedIt() {
        val body = preset(entry())
        val saved = WindowViews.savedText(body, installedAtMs = 3)
        assertEquals(WindowViews.parse(body), WindowViews.usableSaved(saved, installedAtMs = 3))
        assertNull(WindowViews.usableSaved(saved, installedAtMs = 4), "after an update")
        assertNull(WindowViews.usableSaved(saved, installedAtMs = 2), "after a downgrade")
        assertNull(WindowViews.usableSaved(null, installedAtMs = 3), "nothing saved")
        assertNull(WindowViews.usableSaved(body, installedAtMs = 3), "no version")
        assertNull(WindowViews.usableSaved(WindowViews.savedText("[]", installedAtMs = 3), installedAtMs = 3), "refused list")
    }

    @Test
    fun theListIsAskedAgainOnlyAfterAnHourOrAClockSetBack() {
        val asked = TestTime.EVENING
        assertTrue(WindowViews.refreshDue(null, asked), "never asked")
        assertFalse(WindowViews.refreshDue(asked, asked))
        assertFalse(WindowViews.refreshDue(asked, asked + TestTime.HOUR - 1))
        assertTrue(WindowViews.refreshDue(asked, asked + TestTime.HOUR))
        assertTrue(WindowViews.refreshDue(asked, asked - 1), "clock set back")
    }

    /** Keys of the list of [zones] (key to zone, in file order) as ordered at [nowMs]. */
    private fun orderAt(nowMs: Long, vararg zones: Pair<String, String>): List<String> =
        WindowViews.ordered(zones.map { (key, zone) -> view(zone, key) }, nowMs).map { it.key }

    @Test
    fun viewsAreListedByTheirLocalTimeFromSixInTheMorning() {
        // 21:40 UTC: Sydney 08:40, Honolulu 11:40, New York 16:40, Rome 22:40, Tokyo 06:40.
        assertEquals(
            listOf("tokyo", "sydney", "honolulu", "new-york", "rome"),
            orderAt(
                TestTime.EVENING,
                "rome" to "Europe/Rome",
                "new-york" to "America/New_York",
                "sydney" to "Australia/Sydney",
                "honolulu" to "Pacific/Honolulu",
                "tokyo" to "Asia/Tokyo",
            ),
        )
    }

    @Test
    fun sixOClockIsFirstAndAMinuteBeforeItIsLast() {
        val zones = arrayOf(
            "minus-one" to "Atlantic/Cape_Verde",
            "plus-one" to "Africa/Lagos",
            "zero" to "Africa/Abidjan",
        )
        // Abidjan reads 06:00, then 05:59.
        assertEquals(listOf("zero", "plus-one", "minus-one"), orderAt(TestTime.utc(2026, 12, 19, 6, 0), *zones))
        assertEquals(listOf("plus-one", "minus-one", "zero"), orderAt(TestTime.utc(2026, 12, 19, 5, 59, 59), *zones))
    }

    @Test
    fun viewsWithoutAPlaceComeLastAndEqualTimesKeepTheFileOrder() {
        // At 06:00 UTC a view with no place would otherwise be the first; Los Angeles still reads 22:00.
        assertEquals(
            listOf("lagos", "monterey", "reef", "iss", "station"),
            orderAt(
                TestTime.utc(2026, 12, 19, 6, 0),
                "iss" to "UTC",
                "monterey" to "America/Los_Angeles",
                "station" to "UTC",
                "reef" to "America/Los_Angeles",
                "lagos" to "Africa/Lagos",
            ),
        )
    }

    @Test
    fun theOrderFollowsDaylightSavingAndHalfHourZones() {
        // 00:30 UTC: Karachi 05:30, Dhaka 06:30, Kolkata 06:00.
        assertEquals(
            listOf("kolkata", "dhaka", "karachi"),
            orderAt(
                TestTime.utc(2026, 12, 19, 0, 30),
                "karachi" to "Asia/Karachi",
                "dhaka" to "Asia/Dhaka",
                "kolkata" to "Asia/Kolkata",
            ),
        )
        // Lagos has no daylight saving: it is an hour ahead of London in winter and level with it in summer.
        val pair = arrayOf("london" to "Europe/London", "lagos" to "Africa/Lagos")
        assertEquals(listOf("lagos", "london"), orderAt(TestTime.utc(2026, 1, 15, 5, 30), *pair))
        assertEquals(listOf("london", "lagos"), orderAt(TestTime.utc(2026, 7, 15, 5, 30), *pair))
    }

    @Test
    fun aReturnKeepsTheOrderTheUserLeftAndPutsNewViewsLast() {
        val rome = view("Europe/Rome", "rome")
        val newYork = view("America/New_York", "new-york")
        val sydney = view("Australia/Sydney", "sydney")
        val honolulu = view("Pacific/Honolulu", "honolulu")
        val left = WindowViews.ordered(listOf(rome, newYork, sydney, honolulu), TestTime.EVENING).map { it.id }

        // Eight hours later a fresh open would start with Rome; New York is gone from the list and Tokyo is new.
        val later = TestTime.EVENING + 8 * TestTime.HOUR
        val changed = listOf(rome, view("Asia/Tokyo", "tokyo"), sydney, honolulu)
        val shown = keepOrder(WindowViews.ordered(changed, later), left) { it.id }
        assertEquals(listOf("sydney", "honolulu", "rome", "tokyo"), shown.map { it.key })
    }
}
