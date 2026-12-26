package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.message.Message
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** home-assistant AC-5, AC-11: what a push from HA is, and whether a command may run (tech-plan D-13). */
class HaCommandsTest {
    private fun parse(payload: String) = HaCommands.parse(payload)

    private fun text(line: String) = Incoming.Text(Message("Home Assistant", line))

    private fun command(name: String, data: String) = parse("""{"message":"$name","data":$data}""")

    private val launch = HaCommand.LaunchApp("com.example.player")
    private val input = HaCommand.OpenInput(LaunchAction.Input("hdmi2"))
    private val all = listOf(launch, input, HaCommand.GoHome)

    private fun refusal(
        command: HaCommand,
        installed: Boolean = true,
        serviceOn: Boolean = false,
        inFront: Boolean = false,
        isHome: Boolean = false,
    ) = HaCommands.refusal(command, { installed }, WindowAccess(serviceOn, inFront, isHome))

    @Test
    fun plainTextIsAMessage() {
        assertEquals(text("Стирка закончилась"), parse("""{"message":"Стирка закончилась","hass_confirm_id":"c1"}"""))
        assertEquals(text("Дверь · Кто-то звонит"), parse("""{"title":"Дверь","message":"Кто-то звонит","data":{"x":1}}"""))
        // A word about commands is still text.
        assertEquals(text("send command_go_home"), parse("""{"message":"send command_go_home"}"""))
    }

    @Test
    fun aCommandCarriesWhatItAsksFor() {
        assertEquals(
            Incoming.Command("command_launch_app", launch),
            command("command_launch_app", """{"package_name":"com.example.player"}"""),
        )
        assertEquals(Incoming.Command("command_open_input", input), command("command_open_input", """{"input":"hdmi2"}"""))
        assertEquals(Incoming.Command("command_go_home", HaCommand.GoHome), parse("""{"message":"command_go_home"}"""))
        // Cards are recognised and not shown; nothing runs, whatever they carry.
        assertEquals(Incoming.Command("command_suggest"), command("command_suggest", "{}"))
        assertEquals(
            Incoming.Command("command_suggest"),
            command("command_suggest", """{"package_name":"com.example.player","input":"hdmi2"}"""),
        )
    }

    @Test
    fun aCommandWithBadDataIsIgnored() {
        for ((name, data) in listOf(
            "command_launch_app" to "{}",
            "command_launch_app" to """{"package_name":""}""",
            "command_launch_app" to """{"package_name":5}""",
            "command_launch_app" to """"com.example.player"""",
            "command_open_input" to "{}",
            "command_open_input" to """{"input":"hdmi9"}""",
            "command_open_input" to """{"input":"intent:#Intent;end"}""",
            "command_open_input" to """{"input":2}""",
        )) assertEquals(Incoming.Ignored, command(name, data), "$name $data")
        for (name in listOf("command_launch_app", "command_open_input")) {
            assertEquals(Incoming.Ignored, parse("""{"message":"$name"}"""), "$name, no data")
        }
    }

    @Test
    fun anUnknownCommandOrBadMessageIsIgnored() {
        for (payload in listOf(
            """{"message":"command_reboot"}""",
            """{"message":"command_install_app","data":{"package_name":"com.example.player"}}""",
            """{"message":""}""",
            """{"message":"  "}""",
            """{"message":{"a":1}}""",
            """{"message":5}""",
            """{"title":"x"}""",
            "[1]",
            "not json",
        )) assertEquals(Incoming.Ignored, parse(payload), payload)
    }

    @Test
    fun anyOfThreeThingsLetsACommandOpenAWindow() {
        for (command in all) {
            assertNull(refusal(command, serviceOn = true), "$command, service")
            assertNull(refusal(command, inFront = true), "$command, in front")
            assertNull(refusal(command, isHome = true), "$command, home")
        }
    }

    @Test
    fun aBlockedCommandIsOnlyJournalled() {
        val line = Message("Home Assistant", "Команда не выполнена: нужен доступ «Открывать по кнопке HOME»")
        for (command in all) assertEquals(Refusal(line, asCard = false), refusal(command), "$command")
    }

    @Test
    fun onlyInstalledAppsLaunch() {
        val card = Refusal(Message("Home Assistant", "приложение не установлено"), asCard = true)
        assertEquals(card, refusal(launch, installed = false, serviceOn = true))
        // Said as such even when the window would be blocked too: the access would not help.
        assertEquals(card.message, refusal(launch, installed = false)?.message)
        // Only a launch asks for an app.
        assertNull(refusal(input, installed = false, serviceOn = true))
        assertNull(refusal(HaCommand.GoHome, installed = false, serviceOn = true))
        // It is the asked package that is looked up.
        val installed = setOf("com.example.player")
        val access = WindowAccess(serviceOn = true, haloInFront = false, haloIsHome = false)
        assertNull(HaCommands.refusal(launch, installed::contains, access))
        assertEquals(card, HaCommands.refusal(HaCommand.LaunchApp("com.example.other"), installed::contains, access))
    }

    @Test
    fun theScreenSaysTheLimitOnlyWhileItHolds() {
        assertEquals("открывают приложения и входы, когда на экране Halo TV", HaCommands.limit(serviceOn = false, haloIsHome = false))
        assertNull(HaCommands.limit(serviceOn = true, haloIsHome = false))
        assertNull(HaCommands.limit(serviceOn = false, haloIsHome = true))
    }
}
