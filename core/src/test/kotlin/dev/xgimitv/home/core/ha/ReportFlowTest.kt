package dev.xgimitv.home.core.ha

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** home-assistant AC-3, AC-4, AC-13: what goes to the webhook. */
class ReportFlowTest {
    private val sensors = Snapshot(HaScreen.ON, "Halo TV", 512, "1.0")
    private val events = listOf(
        HaEvent("xgimi_screen", "state", "on"),
        HaEvent("xgimi_app_closed", "package", "a.one"),
    )

    /** A webhook that knows the sensors in [known] and takes registrations. */
    private class Hook(
        private val known: MutableSet<String>,
        private val override: (type: String) -> HaResponse? = { null },
    ) : HaHttp {
        val bodies = mutableListOf<JsonObject>()
        val types get() = bodies.map { it.getValue("type").jsonPrimitive.content }

        fun data(type: String): List<JsonElement> =
            bodies.filter { it.getValue("type").jsonPrimitive.content == type }.map { it.getValue("data") }

        override fun call(request: HaRequest): HaResponse {
            assertEquals("POST", request.method)
            assertEquals("$BASE/api/webhook/$OLD_HOOK", request.url)
            assertNull(request.bearer)
            val body = Json.parseToJsonElement(request.body).jsonObject
            bodies += body
            val type = body.getValue("type").jsonPrimitive.content
            override(type)?.let { return it }
            return when (type) {
                "register_sensor" -> {
                    known += body.getValue("data").jsonObject.getValue("unique_id").jsonPrimitive.content
                    ok("""{"success":true}""", 201)
                }
                "update_sensor_states" -> ok(
                    (body.getValue("data") as JsonArray).joinToString(",", "{", "}") {
                        val id = it.jsonObject.getValue("unique_id").jsonPrimitive.content
                        val result = if (id in known) {
                            """{"success":true}"""
                        } else {
                            """{"success":false,"error":{"code":"not_registered","message":"-"}}"""
                        }
                        "\"$id\":$result"
                    },
                )
                else -> ok("{}")
            }
        }
    }

    private fun report(hook: Hook, report: Report = Report(sensors, events)) = HaFlows.report(hook, storedLink(), report)

    private fun JsonElement.field(name: String) = jsonObject.getValue(name).jsonPrimitive

    @Test
    fun theFourSensorsGoFirstAndEveryEventFollows() {
        val hook = Hook(HaIdentity.SENSORS.toMutableSet())
        assertEquals(Delivery(true, 2, HaRoute.OWN_ADDRESS, false), report(hook))
        assertEquals(listOf("update_sensor_states", "fire_event", "fire_event"), hook.types)

        val states = hook.data("update_sensor_states").single().jsonArray.associate {
            it.field("unique_id").content to it.field("state")
        }
        assertEquals(HaIdentity.SENSORS, states.keys.toList())
        assertEquals("on", states.getValue("screen").content)
        assertEquals("Halo TV", states.getValue("foreground_app").content)
        assertEquals(false, states.getValue("free_ram").isString)
        assertEquals("512", states.getValue("free_ram").content)
        assertEquals("1.0", states.getValue("launcher_version").content)

        val fired = hook.data("fire_event")
        assertEquals(listOf("xgimi_screen", "xgimi_app_closed"), fired.map { it.field("event_type").content })
        assertEquals("on", fired[0].jsonObject.getValue("event_data").field("state").content)
        assertEquals("a.one", fired[1].jsonObject.getValue("event_data").field("package").content)
    }

    @Test
    fun screenStatesAreFrozen() {
        // The owner's template helper reads these (tech-plan D-15).
        assertEquals(listOf("on", "screensaver", "off"), HaScreen.entries.map { it.wire })
    }

    @Test
    fun notRegisteredSensorsAreRegisteredAgain() {
        val hook = Hook(mutableSetOf("screen"))
        assertEquals(true, report(hook, Report(sensors, emptyList())).sensors)
        assertEquals(
            listOf("update_sensor_states") + List(3) { "register_sensor" } + "update_sensor_states",
            hook.types,
        )
        val registered = hook.data("register_sensor")
        assertEquals(HaIdentity.SENSORS.drop(1), registered.map { it.field("unique_id").content })
        // Entity ids come from these names, so they never change either.
        assertEquals(listOf("Foreground app", "Free RAM", "Launcher version"), registered.map { it.field("name").content })
        assertTrue(registered.all { it.field("type").content == "sensor" && "state" in it.jsonObject })
        assertEquals("MB", registered[1].field("unit_of_measurement").content)
    }

    @Test
    fun anAnswerThatIsNotOneDeliversNothingAndEndsTheReport() {
        val answers = listOf(ok(""), ok("", 410), ok("oops", 500), HaResponse.failed(HaReason.NO_ANSWER))
        for (answer in answers) {
            val hook = Hook(HaIdentity.SENSORS.toMutableSet()) { answer }
            assertEquals(Delivery(false, 0, null, false), report(hook))
            // Not one 3 s deadline per item (AC-2).
            assertEquals(1, hook.bodies.size)
        }
    }

    @Test
    fun aSensorHaStillRefusesIsNotSent() {
        val hook = Hook(mutableSetOf()) { type -> ok("""{"success":true}""", 201).takeIf { type == "register_sensor" } }
        assertEquals(false, report(hook, Report(sensors, emptyList())).sensors)
        assertEquals(2, hook.types.count { it == "update_sensor_states" })
    }

    @Test
    fun eventsAreCountedUpToTheFirstFailure() {
        var fired = 0
        val hook = Hook(mutableSetOf()) { if (++fired == 2) HaResponse.failed(HaReason.NO_ANSWER) else null }
        assertEquals(1, report(hook, Report(null, events + HaEvent("xgimi_screen", "state", "screensaver"))).events)
        // The third is not tried after the second failed (AC-2).
        assertEquals(2, hook.bodies.size)
    }
}
