package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.PageRequest
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.SetupAction
import java.net.URLEncoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant slice 5 (AC-6): HA-P3, the tile picker on the phone (frames R.15, R.20-R.27). */
class HaTileSessionTest {
    private val code = "aaaaaaaa"

    private fun entity(n: Int) =
        HaEntity("sensor.s$n", "Датчик $n", area = "Спальня", state = "2$n", unit = "°C", deviceClass = null)

    private val all = (1..10).map(::entity)

    private fun session(chosen: List<HaTile> = emptyList(), linked: Boolean = true) = HaSetupSession(
        CLIENT_ID,
        null,
        newCode = { code },
        newState = { "st-1" },
        chosen = chosen,
        linked = linked,
    )

    private fun HaSetupSession.get(path: String) = assertIs<SetupAction.Reply>(handle(PageRequest("GET", path))).response

    private fun form(vararg fields: Pair<String, String>) =
        fields.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }

    private fun HaSetupSession.post(path: String, vararg fields: Pair<String, String>) =
        handle(PageRequest("POST", path, form(*fields)))

    private fun HaSetupSession.page(path: String, vararg fields: Pair<String, String>): PageResponse =
        assertIs<SetupAction.Reply>(post(path, *fields)).response

    /** The phone asks for the list and the TV answers. */
    private fun HaSetupSession.open(entities: List<HaEntity>? = all): PageResponse {
        assertIs<SetupAction.Check>(handle(PageRequest("GET", "/$code/list")))
        assertEquals(HaSetupPhase.READING, phase)
        return listed(entities)
    }

    private fun checkbox(page: PageResponse, id: String): String =
        Regex("<input[^>]*value=\"${Regex.escape(id)}\"[^>]*>").find(page.body)!!.value

    /** The «OK twice» box of [id] on step 2. */
    private fun okTwice(page: PageResponse, id: String): String? = Regex("<input[^>]*>").findAll(page.body)
        .map { it.value }.singleOrNull { "name=\"c\"" in it && "value=\"$id\"" in it }

    private fun visible(page: PageResponse) = page.body.replace(Regex("<script[\\s\\S]*?</script>|<[^>]*>"), " ")

    @Test
    fun theLinkedPageLeadsToTheTiles() {
        val s = session(linked = false)
        s.post("/$code", "v" to "ha.example.com")
        val location = s.reached(true).location!!
        val state = location.substringAfter("state=").substringBefore('&')
        s.handle(PageRequest("GET", "/$code/cb?code=$AUTH_CODE&state=$state"))
        val page = s.linked(null)
        assertTrue("Выбрать плитки" in page.body && "href=\"/$code\"" in page.body)
        assertTrue("Читаю список устройств" in s.get("/$code").body, "the server still answers after linking")
    }

    @Test
    fun aTilesVisitReadsTheListThenShowsIt() {
        val s = session()
        assertEquals(HaSetupPhase.LINKED, s.phase)
        val loading = s.get("/$code")
        assertTrue("Читаю список устройств" in loading.body && "/$code/list" in loading.body)
        val page = s.open()
        assertEquals(HaSetupPhase.PICKING, s.phase)
        for (text in listOf("Чем управлять с проектора?", "Плитки · шаг 1 из 2", "Датчики (только показывают)", "Датчик 1", "Спальня", "<label")) {
            assertTrue(text in page.body, "missing: $text")
        }
        assertFalse("sensor.s1" in visible(page), "no entity ids on the page")
    }

    @Test
    fun aListThatFailsOrIsEmptyCanBeReadAgain() {
        for ((entities, title) in listOf(null to "Список устройств не получен", emptyList<HaEntity>() to "Показывать нечего")) {
            val s = session()
            val page = s.open(entities)
            assertTrue(title in page.body, title)
            assertTrue("role=\"alert\"" in page.body)
            assertTrue("Прочитать ещё раз" in page.body && "/$code/list" in page.body)
            assertTrue("Чем управлять" in s.open().body)
        }
    }

    @Test
    fun chosenTilesAreNamedOrderedAndSaved() {
        val s = session()
        s.open()
        val order = s.page("/$code/tiles", "e" to "sensor.s1", "e" to "sensor.s2")
        for (text in listOf("Проверьте и сохраните", "▲ Выше", "▼ Ниже", "Только показывает значение", "Сохранить на проектор", "Назад к выбору", "<label")) {
            assertTrue(text in order.body, "missing: $text")
        }
        val moved = s.page("/$code/save", "e" to "sensor.s1", "n" to "Кухня", "e" to "sensor.s2", "n" to "", "up" to "sensor.s2")
        assertTrue(moved.body.indexOf("value=\"sensor.s2\"") < moved.body.indexOf("value=\"sensor.s1\""))
        assertTrue("value=\"Кухня\"" in moved.body, "a typed name survives the move")
        assertIs<SetupAction.Check>(s.post("/$code/save", "e" to "sensor.s2", "n" to " ", "e" to "sensor.s1", "n" to "Кухня"))
        assertEquals(HaSetupPhase.SAVING, s.phase)
        assertEquals(listOf(HaTile("sensor.s2", "Датчик 2"), HaTile("sensor.s1", "Кухня")), s.chosen)
        val done = s.saved(true)
        assertEquals(HaSetupPhase.SAVED, s.phase)
        assertTrue("Плитки на проекторе" in done.body && "Показать" in done.body)
    }

    @Test
    fun aFailedSaveKeepsWhatWasChosen() {
        val s = session()
        s.open()
        s.post("/$code/save", "e" to "sensor.s3", "n" to "Окно")
        val page = s.saved(false)
        assertEquals(HaSetupPhase.PICKING, s.phase)
        assertTrue("Не сохранилось" in page.body && "role=\"alert\"" in page.body)
        assertTrue("value=\"Окно\"" in page.body)
        assertIs<SetupAction.Check>(s.post("/$code/save", "e" to "sensor.s3", "n" to "Окно"))
    }

    @Test
    fun theEighthTileDisablesTheRest() {
        val chosen = (1..8).map { HaTile("sensor.s$it", "Датчик $it") }
        val s = session(chosen)
        val page = s.open()
        assertTrue("checked" in checkbox(page, "sensor.s8"))
        assertFalse("disabled" in checkbox(page, "sensor.s8"))
        assertTrue("disabled" in checkbox(page, "sensor.s9"))
        assertTrue("Выбрано 8 из 8" in page.body)
        val nine = s.page("/$code/tiles", *(1..9).map { "e" to "sensor.s$it" }.toTypedArray())
        assertTrue("Чем управлять" in nine.body && "role=\"alert\"" in nine.body, "the server holds the limit too")
    }

    @Test
    fun onlyListedEntitiesCanBeChosen() {
        val s = session()
        s.open()
        assertIs<SetupAction.Check>(
            s.post("/$code/save", "e" to "lock.front_door", "n" to "Дверь", "e" to "sensor.s1", "n" to "Кухня"),
        )
        assertEquals(listOf(HaTile("sensor.s1", "Кухня")), s.chosen)
    }

    @Test
    fun goingBackKeepsTheTicks() {
        val s = session()
        s.open()
        s.page("/$code/tiles", "e" to "sensor.s4")
        val back = s.get("/$code/tiles")
        assertTrue("checked" in checkbox(back, "sensor.s4"))
        assertFalse("checked" in checkbox(back, "sensor.s1"))
    }

    @Test
    fun nothingTickedRemovesTilesOnlyWhenThereWereSome() {
        val empty = session()
        empty.open()
        val refused = empty.page("/$code/tiles")
        assertTrue("Отметьте хотя бы одно" in refused.body)
        assertEquals(HaSetupPhase.PICKING, empty.phase)

        val had = session(listOf(HaTile("sensor.s1", "Кухня")))
        had.open()
        assertIs<SetupAction.Check>(had.post("/$code/tiles"))
        assertEquals(emptyList(), had.chosen)
    }

    @Test
    fun entityNamesAreEscaped() {
        val hostile = HaEntity("sensor.x", "<img src=x onerror=a()>\"", area = "<b>", state = "1", unit = null, deviceClass = null)
        val s = session()
        val pick = s.open(listOf(hostile))
        val order = s.page("/$code/tiles", "e" to "sensor.x")
        for (page in listOf(pick, order)) {
            assertFalse("<img" in page.body)
            assertTrue("&lt;img" in page.body && "&lt;b&gt;" in page.body)
        }
    }

    @Test
    fun theServerKeepsTheLimitAndOneTilePerEntity() {
        val s = session()
        s.open()
        val nine = (1..9).flatMap { listOf("e" to "sensor.s$it", "n" to "") }.toTypedArray()
        assertTrue("role=\"alert\"" in s.page("/$code/save", *nine).body)
        assertEquals(HaSetupPhase.PICKING, s.phase)
        assertIs<SetupAction.Check>(s.post("/$code/save", "e" to "sensor.s1", "n" to "а".repeat(50), "e" to "sensor.s1", "n" to "б"))
        assertEquals(listOf(HaTile("sensor.s1", "а".repeat(40))), s.chosen)
    }

    @Test
    fun nothingIsChosenBeforeTheListAndOneReadRunsAtATime() {
        val s = session()
        assertEquals(410, s.page("/$code/save", "e" to "sensor.s1", "n" to "a").status)
        assertEquals(410, s.page("/$code/tiles", "e" to "sensor.s1").status)
        assertIs<SetupAction.Check>(s.handle(PageRequest("GET", "/$code/list")))
        for (path in listOf("/$code/list", "/$code")) assertEquals(200, s.get(path).status, path)
        assertEquals(410, s.page("/$code/tiles", "e" to "sensor.s1").status)
        s.listed(all)
        assertIs<SetupAction.Check>(s.post("/$code/save", "e" to "sensor.s1", "n" to "a"))
        assertEquals(200, s.get("/$code").status, "a reload while saving waits")
    }

    @Test
    fun linkingTakesANewCode() {
        val codes = mutableListOf("first111", "second22")
        val s = HaSetupSession(CLIENT_ID, null, newCode = { codes.removeAt(0) }, newState = { "st-1" })
        s.handle(PageRequest("POST", "/first111", form("v" to "ha.example.com")))
        val state = s.reached(true).location!!.substringAfter("state=").substringBefore('&')
        val callback = "/first111/cb?code=$AUTH_CODE&state=$state"
        s.handle(PageRequest("GET", callback))
        assertTrue("href=\"/second22\"" in s.linked(null).body)
        assertEquals(410, s.get(callback).status)
        assertEquals(410, s.get("/first111").status)
    }

    private val lamp = HaEntity("light.lamp", "Торшер", area = null, state = "on", unit = null, deviceClass = null)

    @Test
    fun thePickerGroupsByKindAndLeavesEmptyGroupsOut() {
        fun named(id: String) = HaEntity(id, "Имя $id", area = null, state = "off", unit = null, deviceClass = null)
        val s = session()
        // The list comes by domain, sensors first; the page has its own order.
        val ids = listOf("sensor.t", "scene.movie", "button.bell", "fan.f", "input_boolean.i", "switch.s", "light.l", "script.night")
        val page = visible(s.open(ids.map(::named)))
        val headings = listOf("Свет", "Розетки", "Сцены (одно нажатие — всё сразу)", "Датчики (только показывают)")
        val at = headings.map { page.indexOf(it) }
        assertTrue(at.all { it >= 0 } && at == at.sorted(), "$at")
        val groups = listOf(listOf("light.l"), listOf("fan.f", "input_boolean.i", "switch.s"), listOf("scene.movie", "button.bell", "script.night"), listOf("sensor.t"))
        groups.forEachIndexed { i, group ->
            for (id in group) {
                val name = page.indexOf("Имя $id")
                assertTrue(name > at[i] && (i == at.lastIndex || name < at[i + 1]), "$id under ${headings[i]}")
            }
        }
        val lights = session().open(listOf(named("light.l")))
        assertFalse("Розетки" in lights.body || "Датчики" in lights.body)
    }

    @Test
    fun anActionTileCanAskForOkTwice() {
        val s = session()
        s.open(listOf(lamp, entity(1)))
        val order = s.page("/$code/tiles", "e" to "light.lamp", "e" to "sensor.s1")
        assertTrue("Нажимать OK дважды (от случайности)" in order.body)
        assertFalse("checked" in okTwice(order, "light.lamp")!!, "off by default")
        assertNull(okTwice(order, "sensor.s1"), "a sensor only shows")
        val pairs = arrayOf("e" to "light.lamp", "n" to "", "c" to "light.lamp", "e" to "sensor.s1", "n" to "", "c" to "sensor.s1")
        val moved = s.page("/$code/save", *pairs, "down" to "light.lamp")
        assertTrue("checked" in okTwice(moved, "light.lamp")!!, "the mark survives a move")
        assertIs<SetupAction.Check>(s.post("/$code/save", *pairs))
        assertEquals(listOf(HaTile("light.lamp", "Торшер", confirm = true), HaTile("sensor.s1", "Датчик 1")), s.chosen)

        val again = session(s.chosen)
        again.open(listOf(lamp, entity(1)))
        val reopened = again.page("/$code/tiles", "e" to "light.lamp", "e" to "sensor.s1")
        assertTrue("checked" in okTwice(reopened, "light.lamp")!!)
    }

    private fun closed(id: String, deviceClass: String?) =
        HaEntity(id, "Имя $id", area = null, state = "closed", unit = null, deviceClass = deviceClass)

    @Test
    fun coversAndLocksHaveTheirOwnGroupBeforeTheSensors() {
        val s = session()
        val list = listOf(entity(1), closed("cover.c", "curtain"), closed("lock.d", null), closed("scene.m", null))
        val page = visible(s.open(list))
        val at = listOf("Сцены (одно нажатие", "Имя scene.m", "Шторы и замки", "Датчики (только показывают)").map { page.indexOf(it) }
        assertTrue(at.all { it >= 0 } && at == at.sorted(), "$at")
        for (id in listOf("cover.c", "lock.d")) assertTrue(page.indexOf("Имя $id") in at[2]..at[3], id)
    }

    @Test
    fun theOkTwiceBoxIsOnForCoversAndLocksAndCannotBeTakenOffWhatOpensTheHouse() {
        val guarded = listOf(closed("lock.d", null), closed("cover.garage", "garage"), closed("cover.gate", "gate"), closed("cover.plain", null))
        val curtain = closed("cover.curtain", "curtain")
        val s = session()
        s.open(guarded + curtain)
        val ids = (guarded + curtain).map { it.entityId }
        val order = s.page("/$code/tiles", *ids.map { "e" to it }.toTypedArray())
        for (id in ids) assertTrue("checked" in okTwice(order, id)!!, "$id on by default")
        for (id in ids - curtain.entityId) assertTrue("disabled" in okTwice(order, id)!!, id)
        assertFalse("disabled" in okTwice(order, curtain.entityId)!!)
        // No `c` at all: what a disabled box sends, and what a forged or repeated form may send.
        assertIs<SetupAction.Check>(s.post("/$code/save", *ids.flatMap { listOf("e" to it, "n" to "") }.toTypedArray()))
        assertEquals(listOf(true, true, true, true, false), s.chosen.map { it.confirm })
    }

    @Test
    fun aMarkTakenOffACurtainStaysOffAfterGoingBackToTheChoice() {
        val curtain = closed("cover.curtain", "curtain")
        val s = session()
        s.open(listOf(curtain, entity(1)))
        val both = arrayOf("e" to curtain.entityId, "e" to "sensor.s1")
        s.page("/$code/tiles", *both)
        // A move keeps the form as it stands: no `c`, the box was unticked.
        s.page("/$code/save", "e" to curtain.entityId, "n" to "", "e" to "sensor.s1", "n" to "", "up" to "sensor.s1")
        s.get("/$code/tiles")
        val again = s.page("/$code/tiles", *both)
        assertFalse("checked" in okTwice(again, curtain.entityId)!!)
    }

    @Test
    fun aSecondTapOnSaveIsAnsweredLikeTheFirst() {
        val s = session()
        s.open()
        val tap = arrayOf("e" to "sensor.s1", "n" to "Кухня")
        assertIs<SetupAction.Check>(s.post("/$code/save", *tap))
        val waiting = s.page("/$code/save", *tap)
        assertEquals(200, waiting.status)
        assertTrue("Сохраняю на проектор" in waiting.body)
        s.saved(true)
        val done = s.page("/$code/save", "e" to "sensor.s2", "n" to "x")
        assertEquals(200, done.status)
        assertTrue("Плитки на проекторе" in done.body)
        assertEquals(listOf(HaTile("sensor.s1", "Кухня")), s.chosen)
    }

    @Test
    fun aSecondTapOnRemovingAllTilesIsAnsweredToo() {
        val s = session(listOf(HaTile("sensor.s1", "Кухня")))
        s.open()
        assertIs<SetupAction.Check>(s.post("/$code/tiles"))
        assertTrue("Сохраняю на проектор" in s.page("/$code/tiles").body)
        s.saved(true)
        assertTrue("Плитки на проекторе" in s.page("/$code/tiles").body)
    }

    @Test
    fun aClosedScreenKillsTheTilesVisit() {
        val s = session()
        s.open()
        s.close()
        assertEquals(410, s.page("/$code/save", "e" to "sensor.s1", "n" to "a").status)
        assertEquals(410, s.get("/$code/list").status)
    }
}
