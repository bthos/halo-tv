package dev.xgimitv.home.core.window

import dev.xgimitv.home.core.TestTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** virtual-window Tier B: own views from a link, hidden presets, the search row, and what is kept of them. */
class WindowOwnTest {
    private val id = "nviU2HYj-Jc"
    private val second = "HggWKlZv9yk"
    private val third = "x-DkRc804U4"

    private fun view(key: String, zone: String = "Europe/Rome", videoId: String = id) =
        WindowView(key, "Венеция", "мост Риальто", "I Love You Venice", ZoneId.of(zone), videoId)

    /** [count] own views with their own video ids. */
    private fun owns(count: Int) = List(count) { OwnView("own-${it.toString().padStart(7, '0')}", "Вид $it") }

    private fun check(
        link: String = "https://youtu.be/$id",
        name: String = "Моя гавань",
        published: List<WindowView> = emptyList(),
        hidden: Set<String> = emptySet(),
        own: List<OwnView> = emptyList(),
    ) = WindowOwn.check(link, name, published, hidden, own)

    private fun refused(text: String) = WindowOwn.Checked.Refused(text)

    @Test
    fun everyAcceptedLinkFormGivesItsIdAndDropsOtherParameters() {
        val accepted = listOf(
            "https://www.youtube.com/watch?v=$id",
            "http://youtube.com/watch?v=$id&t=90s&list=PL123",
            "https://m.youtube.com/watch?app=desktop&v=$id",
            "https://WWW.YouTube.COM/watch?v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=AbCdEf",
            "https://www.youtube.com/live/$id?si=AbCdEf",
            "Смотри, какая гавань: https://youtu.be/$id — красота",
            "https://example.org/a https://youtu.be/$id https://youtu.be/$second",
        )
        for (text in accepted) assertEquals(id, WindowOwn.videoId(text), text)
        assertEquals(WindowOwn.Checked.Added(OwnView(id, "Моя гавань")), check("https://youtu.be/$id?si=x", "  Моя гавань "))
    }

    @Test
    fun textWithoutAYouTubeVideoAddressIsRefused() {
        val refused = listOf(
            "",
            "гавань",
            id,
            "youtu.be/$id",
            "www.youtube.com/watch?v=$id",
            "https://youtube.com.example.org/watch?v=$id",
            "https://notyoutube.com/watch?v=$id",
            "https://youtu.be.example.org/$id",
            "https://www.youtube.com:443/watch?v=$id",
            "https://user@www.youtube.com/watch?v=$id",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/results?search_query=$id",
            "https://www.youtube.com/watch?list=$id",
            "https://www.youtube.com/watch?v=${id.dropLast(1)}",
            "https://www.youtube.com/watch?v=${id}A",
            "https://youtu.be/${id.dropLast(1)}",
            "https://youtu.be/${id}A",
            "https://www.youtube.com/live/${id}A",
        )
        for (text in refused) assertNull(WindowOwn.videoId(text), text)
        assertEquals(refused("Это не ссылка на видео YouTube"), check(link = "гавань", name = ""))
    }

    @Test
    fun aBlankLongOrControlCharacterNameIsRefused() {
        val longest = "г".repeat(40)
        assertEquals(WindowOwn.Checked.Added(OwnView(id, longest)), check(name = " $longest "))
        for (name in listOf("", "   ", longest + "г", "две\nстроки", "a\u0007b")) {
            assertEquals(refused("Напишите название, до 40 знаков"), check(name = name), name)
        }
    }

    @Test
    fun aKnownHiddenOrTwentyFifthViewIsRefusedWithItsReason() {
        val published = listOf(view("venice"))
        val full = owns(WindowOwn.MAX_OWN)
        assertEquals(24, WindowOwn.MAX_OWN)

        assertEquals(refused("Такой вид уже есть"), check(published = published))
        assertEquals(refused("Такой вид уже есть"), check(own = listOf(OwnView(id, "Другое имя"))))
        assertEquals(
            refused("Этот вид скрыт. Верните все виды внизу списка"),
            check(published = published, hidden = setOf("venice")),
        )
        assertEquals(refused("Своих видов уже 24. Уберите лишний"), check(own = full))
        // A known view is named as such even when there is no room left.
        assertEquals(refused("Такой вид уже есть"), check(published = published, own = full))
        assertEquals(WindowOwn.Checked.Added(OwnView(id, "Моя гавань")), check(own = owns(23)))
    }

    @Test
    fun aQueryIsTrimmedAndLimitedToAHundredCharacters() {
        assertEquals("4K window view", WindowOwn.DEFAULT_QUERY)
        assertEquals("море и горы", WindowOwn.query("  море и горы \n"))
        assertEquals("q".repeat(100), WindowOwn.query(" " + "q".repeat(100) + " "))
        for (text in listOf("", "   ", "q".repeat(101), "море\nгоры", "a\u0000b")) {
            assertNull(WindowOwn.query(text), text)
        }
    }

    @Test
    fun theResultsAddressEncodesCyrillicAndAmpersand() {
        val link = WindowOwn.results("вид & 4K")
        assertEquals("https://www.youtube.com/results?search_query=%D0%B2%D0%B8%D0%B4%20%26%204K", link.uri)
        assertEquals("com.google.android.youtube.tv", link.packageName)
    }

    @Test
    fun damagedStoredDataDropsOnlyTheBadEntry() {
        val kept = listOf(OwnView(id, "Гавань \"у дома\""), OwnView(second, "Пирс"))
        assertEquals(kept, WindowOwn.decodeOwn(WindowOwn.encodeOwn(kept)))

        val damaged = """[{"v":"$id","n":"Гавань"},{"v":"short","n":"Короткий"},{"v":"$third","n":" "},""" +
            """{"v":"$id","n":"Повтор"},"мусор",{"n":"без id"},{"v":"$second","n":"Пирс"}]"""
        assertEquals(listOf(OwnView(id, "Гавань"), OwnView(second, "Пирс")), WindowOwn.decodeOwn(damaged))

        val tooMany = owns(26)
        assertEquals(tooMany.take(24), WindowOwn.decodeOwn(WindowOwn.encodeOwn(tooMany)))
        for (text in listOf("", "{", "{}", "мусор")) assertEquals(emptyList(), WindowOwn.decodeOwn(text), text)

        val hidden = setOf("venice", "iss")
        assertEquals(hidden, WindowOwn.decodeHidden(WindowOwn.encodeHidden(hidden)))
        assertEquals(hidden, WindowOwn.decodeHidden("venice\nBad Key\n\niss\nvenice\n" + "k".repeat(41)))
        assertEquals(emptySet(), WindowOwn.decodeHidden(""))
    }

    private val HOME = ZoneId.of("Europe/Warsaw")

    @Test
    fun ownViewsFollowEveryPublishedOneInTheOrderAdded() {
        val published = listOf(view("iss", "UTC", "aaaaaaaaaaa"), view("venice"))
        // The second own view has the id of a published one that arrived later: both are shown.
        val own = listOf(OwnView(second, "Пирс"), OwnView(id, "Моя Венеция"))

        val listed = WindowViews.listed(published, own, order = null, nowMs = TestTime.EVENING, home = HOME)

        assertEquals(listOf("window:venice", "window:iss", "window:own:$second", "window:own:$id"), listed.map { it.id })
        assertEquals(listOf(false, false, true, true), listed.map { it.own })
        val mine = listed[2]
        assertEquals(WindowView("own:$second", "Пирс", "Свой вид", "", null, second), mine)
        assertEquals(mine, WindowOwn.view(own[0]))
        assertEquals("https://i.ytimg.com/vi/$second/mqdefault.jpg", WindowViews.thumbnail(mine))
        assertEquals("", WindowViews.localTime(mine, TestTime.EVENING, h24 = true))
        assertEquals("https://www.youtube.com/watch?v=$second", WindowViews.link(mine).uri)
    }

    @Test
    fun hiddenViewsLeaveTheListAndTheCountAndReturnToTheirPlaces() {
        val published = listOf(view("a", videoId = "aaaaaaaaaaa"), view("b", videoId = "bbbbbbbbbbb"), view("c"))
        val own = listOf(OwnView(second, "Пирс"))
        val listed = WindowViews.listed(published, own, order = null, nowMs = TestTime.EVENING, home = HOME)
        // "gone" is not in the list in use, so it takes nothing off the count.
        val hidden = setOf("b", "gone")

        val shown = WindowViews.visible(listed, hidden)
        assertEquals(listOf("a", "c", "own:$second"), shown.map { it.key })

        // A published list that replaces the stream of a hidden view keeps it hidden: it is hidden by key.
        val replaced = listOf(published[0], view("b", videoId = third), published[2])
        val again = WindowViews.listed(replaced, own, listed.map { it.id }, TestTime.EVENING, HOME)
        assertEquals(shown.map { it.id }, WindowViews.visible(again, hidden).map { it.id })

        // Restored, with the order the user left (all listed ids, hidden included): back in its place.
        assertEquals(listed.map { it.id }, WindowViews.visible(again, emptySet()).map { it.id })
    }
}
