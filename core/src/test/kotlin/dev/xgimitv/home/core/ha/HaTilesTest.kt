package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.home.TileState
import dev.xgimitv.home.core.home.TileStatus
import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant slice 5 (AC-6, AC-2): read-only tiles — config, picker list, live and stale states. */
class HaTilesTest {
    private val temp = "sensor.bedroom_temperature"
    private val motion = "binary_sensor.hall_motion"
    private val gone = "sensor.removed"
    private val session = PushSession(Secret(OLD_HOOK))
    private val board = TileBoard.decode(null)

    private fun receive(text: String) = session.received(text, Secret(ACCESS), 0)

    private fun List<PushEffect>.sent() =
        filterIsInstance<PushEffect.Send>().map { Json.parseToJsonElement(it.text.value).jsonObject }

    /** Signs in and returns the id of the tile subscription. */
    private fun subscribe(vararg ids: String): String {
        session.connecting(0, ids.toList())
        receive("""{"type":"auth_required"}""")
        val sent = receive("""{"type":"auth_ok"}""").sent()
        val states = sent.single { it.getValue("type").jsonPrimitive.content == "subscribe_entities" }
        assertEquals(ids.toList().toString().filter { it != ' ' }, states.getValue("entity_ids").toString().filter { it != '"' })
        return states.getValue("id").jsonPrimitive.content
    }

    /** Hands one `subscribe_entities` event to the board through the socket reducer. */
    private fun push(id: String, event: String, atMs: Long = 0) {
        val effects = receive("""{"id":$id,"type":"event","event":$event}""")
        val tiles = effects.single() as PushEffect.Tiles
        board.apply(tiles.update, atMs)
    }

    private fun status(id: String, atMs: Long = 0) = board.status(id, atMs)

    private fun entity(state: String, attributes: String = "{}") = """{"s":"$state","a":$attributes,"c":"x","lc":1.0}"""

    @Test
    fun configKeepsOrderAndAtMostEight() {
        val tiles = (1..9).map { HaTile("sensor.s$it", "Датчик \"$it\"") }
        assertEquals(tiles.take(8), HaTiles.decode(HaTiles.encode(tiles)))
        assertEquals(emptyList(), HaTiles.decode(null))
        assertEquals(emptyList(), HaTiles.decode("{broken"))
    }

    @Test
    fun theOkTwiceMarkIsKeptAndTilesStoredBeforeItAreUnmarked() {
        val tiles = listOf(HaTile("light.a", "Свет", confirm = true), HaTile("switch.b", "Розетка"))
        assertEquals(tiles, HaTiles.decode(HaTiles.encode(tiles)))
        assertEquals(listOf(HaTile(temp, "Спальня")), HaTiles.decode("""[["$temp","Спальня"]]"""))
        assertEquals(listOf(true, false), HaTiles.specs(tiles, board, 0).map { it.confirm })
    }

    @Test
    fun theSnapshotShowsValuesAndSaysWhatIsMissing() {
        val id = subscribe(temp, motion, gone)
        push(
            id,
            """{"a":{"$temp":${entity("21.4", """{"unit_of_measurement":"°C"}""")},""" +
                """"$motion":${entity("off", """{"device_class":"motion"}""")}}}""",
        )
        assertEquals(TileStatus(TileState.OFF, "21,4 °C"), status(temp))
        assertEquals(TileStatus(TileState.OFF, "движения нет"), status(motion))
        assertEquals(TileStatus(TileState.STALE, "не найдено"), status(gone))
    }

    @Test
    fun diffsUpdateStateAndRemoval() {
        val id = subscribe(temp, motion)
        push(
            id,
            """{"a":{"$temp":${entity("21.4", """{"unit_of_measurement":"°C"}""")},""" +
                """"$motion":${entity("off", """{"device_class":"motion"}""")}}}""",
        )
        push(id, """{"c":{"$motion":{"+":{"s":"on","lc":2.0}}}}""")
        assertEquals(TileStatus(TileState.ON, "движение"), status(motion))
        assertEquals("21,4 °C", status(temp).text, "a diff leaves the others")
        push(id, """{"c":{"$temp":{"+":{"s":"22"}}}}""")
        assertEquals("22 °C", status(temp).text, "a diff keeps the attributes it does not name")
        push(id, """{"c":{"$temp":{"-":{"a":["unit_of_measurement"]}}}}""")
        assertEquals("22", status(temp).text)
        push(id, """{"r":["$temp"]}""")
        assertEquals(TileStatus(TileState.STALE, "не найдено"), status(temp))
        push(id, """{"a":{"$temp":${entity("19")}}}""")
        assertEquals("19", status(temp).text, "an entity that comes back is shown again")
        assertEquals("движение", status(motion).text, "a later addition is not a new snapshot")
    }

    @Test
    fun everyStateHasText() {
        val cases = listOf(
            Triple("binary_sensor.door", "on" to """{"device_class":"door"}""", "открыто"),
            Triple("binary_sensor.window", "off" to """{"device_class":"window"}""", "закрыто"),
            Triple("binary_sensor.plain", "on" to "{}", "да"),
            Triple("binary_sensor.other", "off" to "{}", "нет"),
            Triple("sensor.version", "2026.10.4" to "{}", "2026.10.4"),
            Triple("sensor.humidity", "45" to """{"unit_of_measurement":"%"}""", "45 %"),
            Triple("sensor.dead", "unavailable" to """{"unit_of_measurement":"%"}""", "недоступно"),
            Triple("binary_sensor.new", "unknown" to """{"device_class":"door"}""", "недоступно"),
        )
        val id = subscribe(*cases.map { it.first }.toTypedArray())
        push(id, """{"a":{${cases.joinToString(",") { "\"${it.first}\":${entity(it.second.first, it.second.second)}" }}}}""")
        for ((entityId, _, text) in cases) assertEquals(text, status(entityId).text, entityId)
    }

    @Test
    fun aLostChannelMarksTilesStaleWithTheirAge() {
        assertEquals(TileStatus(TileState.STALE, "нет связи"), status(temp), "nothing was ever received")
        val id = subscribe(temp)
        push(id, """{"a":{"$temp":${entity("21.4")}}}""")
        // Quiet for an hour with the channel open: the value is still current.
        assertEquals(TileState.OFF, status(temp, HOUR).state)
        board.lost(HOUR)
        board.lost(2 * HOUR)
        assertEquals(TileStatus(TileState.STALE, "нет связи · 3 ч назад"), status(temp, 4 * HOUR))
        // After a process restart the cache is shown as stale, never as current.
        val restored = TileBoard.decode(board.encode())
        assertEquals(TileStatus(TileState.STALE, "нет связи · 3 ч назад"), restored.status(temp, 4 * HOUR))
    }

    @Test
    fun aProcessKilledWhileConnectedKeepsTheAge() {
        val id = subscribe(temp)
        push(id, """{"a":{"$temp":${entity("21.4")}}}""")
        board.alive(HOUR)
        // No `lost`: the process just died.
        val restored = TileBoard.decode(board.encode())
        assertEquals(TileStatus(TileState.STALE, "нет связи · 3 ч назад"), restored.status(temp, 4 * HOUR))
    }

    @Test
    fun tileSpecsKeepTheOwnersOrderAndNames() {
        val id = subscribe(temp, motion)
        push(id, """{"a":{"$temp":${entity("21.4")}}}""")
        val specs = HaTiles.specs(listOf(HaTile(motion, "Коридор"), HaTile(temp, "Спальня")), board, 0)
        assertEquals(listOf(motion, temp), specs.map { it.tileId }, "tileId is the entity id (D-5)")
        assertEquals(listOf("Коридор", "Спальня"), specs.map { it.label })
        assertEquals(listOf("не найдено", "21.4".replace('.', ',')), specs.map { it.status.text })
        assertTrue(specs.none { it.confirm })
    }

    private val rows = """[["$temp","Температура","Спальня","21.4","°C","temperature"],""" +
        """["$motion","Движение",null,"off",null,"motion"],""" +
        """["light.floor_lamp","Торшер","Гостиная","on",null,null],""" +
        """["cover.blinds","Шторы",null,"closed",null,null],""" +
        """["lock.front_door","Дверь",null,"locked",null,null],""" +
        """["alarm_control_panel.home","Охрана",null,"disarmed",null,null],""" +
        """["valve.water","Вода",null,"closed",null,null],""" +
        """["siren.hall","Сирена",null,"off",null,null],""" +
        """["climate.room","Климат",null,"off",null,null],""" +
        """["vacuum.robot","Пылесос",null,"docked",null,null],""" +
        """["group.all","Всё",null,"on",null,null],""" +
        """["lock_x.door","Дверь",null,"locked",null,null]]"""

    private val listed = listOf(
        HaEntity(temp, "Температура", area = "Спальня", state = "21.4", unit = "°C", deviceClass = "temperature"),
        HaEntity(motion, "Движение", area = null, state = "off", unit = null, deviceClass = "motion"),
        HaEntity("light.floor_lamp", "Торшер", area = "Гостиная", state = "on", unit = null, deviceClass = null),
        HaEntity("cover.blinds", "Шторы", area = null, state = "closed", unit = null, deviceClass = null),
        HaEntity("lock.front_door", "Дверь", area = null, state = "locked", unit = null, deviceClass = null),
    )

    @Test
    fun theListIsOneTemplateCallAndOffersOnlyWhatATileCanDo() {
        val requests = mutableListOf<HaRequest>()
        val entities = HaFlows.entities({ requests += it; ok("""{"tiles":$rows}""") }, storedLink())
        assertEquals(listed, entities, "kinds this version cannot act on are not offered")
        val request = requests.single()
        assertEquals("$BASE/api/webhook/$OLD_HOOK", request.url)
        assertNull(request.bearer)
        val body = Json.parseToJsonElement(request.body).jsonObject
        assertEquals("render_template", body.getValue("type").jsonPrimitive.content)
        val template = body.getValue("data").jsonObject.getValue("tiles").jsonObject.getValue("template").toString()
        for (domain in listOf("sensor", "binary_sensor", "light", "switch", "input_boolean", "fan", "scene", "script", "button", "cover", "lock")) {
            assertTrue(Regex("states\\.$domain\\b") in template, domain)
        }
        // Never the whole `states`, nor a kind nobody listed.
        val read = Regex("\\bstates\\b(\\.\\w+)?").findAll(template).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf("sensor", "binary_sensor", "light", "switch", "input_boolean", "fan", "scene", "script", "button", "cover", "lock")
                .mapTo(HashSet()) { ".$it" },
            read - ".state",
        )
    }

    @Test
    fun aRenderedStringIsReadToo() {
        val body = """{"tiles":${kotlinx.serialization.json.JsonPrimitive(rows)}}"""
        assertEquals(listed, HaFlows.entities({ ok(body) }, storedLink()))
    }

    @Test
    fun aListThatDidNotArriveIsNotAnEmptyOne() {
        assertEquals(emptyList(), HaFlows.entities({ ok("""{"tiles":[]}""") }, storedLink()))
        for (response in listOf(
            HaResponse.failed(HaReason.NO_ANSWER),
            ok(""),
            ok("", 410),
            ok("""{"tiles":{"error":"TemplateError"}}"""),
            ok("""{"tiles":"Template output exceeded maximum size"}"""),
        )) {
            assertNull(HaFlows.entities({ response }, storedLink()), response.body)
        }
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
