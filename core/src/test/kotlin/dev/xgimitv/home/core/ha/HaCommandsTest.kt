package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.message.Message
import kotlin.test.Test
import kotlin.test.assertEquals

/** home-assistant AC-5, AC-11: what a push from HA is. Slice 3 shows messages; commands are recognised, not run. */
class HaCommandsTest {
    private fun parse(payload: String) = HaCommands.parse(payload)

    private fun text(line: String) = Incoming.Text(Message("Home Assistant", line))

    @Test
    fun plainTextIsAMessage() {
        assertEquals(text("Стирка закончилась"), parse("""{"message":"Стирка закончилась","hass_confirm_id":"c1"}"""))
        assertEquals(text("Дверь · Кто-то звонит"), parse("""{"title":"Дверь","message":"Кто-то звонит","data":{"x":1}}"""))
        // A word about commands is still text.
        assertEquals(text("send command_go_home"), parse("""{"message":"send command_go_home"}"""))
    }

    @Test
    fun aKnownCommandIsNeverShownAsText() {
        for (name in HaIdentity.COMMANDS) {
            assertEquals(Incoming.Command(name), parse("""{"message":"$name","data":{}}"""), name)
        }
    }

    @Test
    fun anUnknownCommandOrBadDataIsIgnored() {
        for (payload in listOf(
            """{"message":"command_reboot"}""",
            """{"message":""}""",
            """{"message":"  "}""",
            """{"message":{"a":1}}""",
            """{"message":5}""",
            """{"title":"x"}""",
            "[1]",
            "not json",
        )) assertEquals(Incoming.Ignored, parse(payload), payload)
    }
}
