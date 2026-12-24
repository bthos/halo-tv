package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.TestTime
import java.io.File
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
    fun theBundledPresetHasTwelveValidViewsInOrder() {
        val views = bundled()
        assertEquals(
            listOf(
                "grand-targhee", "kilauea", "venice", "new-york", "sydney", "rio",
                "maui", "namib", "panama", "monterey-jellies", "pacific-reef", "iss",
            ),
            views.map { it.key },
        )
        assertEquals(
            listOf(
                "Гранд-Тарги, Вайоминг", "Килауэа, Гавайи", "Венеция", "Нью-Йорк", "Сидней", "Рио-де-Жанейро",
                "Мауи, Гавайи", "Пустыня Намиб", "Панама", "Аквариум Монтерея", "Тихоокеанский аквариум", "МКС",
            ),
            views.map { it.place },
        )
        assertEquals(
            listOf(
                "America/Denver", "Pacific/Honolulu", "Europe/Rome", "America/New_York", "Australia/Sydney", "America/Sao_Paulo",
                "Pacific/Honolulu", "Africa/Windhoek", "America/Panama", "America/Los_Angeles", "America/Los_Angeles", "UTC",
            ),
            views.map { it.zone.id },
        )
        assertEquals(12, views.map { it.videoId }.toSet().size, "video ids are unique")
        for (v in views) {
            assertTrue(Regex("[A-Za-z0-9_-]{11}").matches(v.videoId), v.videoId)
            assertTrue(v.what.isNotBlank() && v.source.isNotBlank(), v.key)
        }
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
}
