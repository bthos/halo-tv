package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.message.Message
import dev.xgimitv.home.core.tip.IntentCard
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a command of HA asks for: an app, an input or Home, and nothing else (AC-5). */
sealed interface HaCommand {
    data class LaunchApp(val packageName: String) : HaCommand

    data class OpenInput(val input: LaunchAction.Input) : HaCommand

    data object GoHome : HaCommand
}

/** What a push from HA is. */
sealed interface Incoming {
    data class Text(val message: Message) : Incoming

    /** A command of the frozen list that does something; it is never shown as text. */
    data class Command(val name: String, val action: HaCommand) : Incoming

    /** `command_suggest`: one card to keep ([HaSuggestions]); [data] is it as HA sent it. */
    data class Suggest(val card: IntentCard, val data: JsonObject) : Incoming

    data object Ignored : Incoming
}

/** What lets a command open a window: Android starts nothing from behind another app without one (D-13). */
data class WindowAccess(val serviceOn: Boolean, val haloInFront: Boolean, val haloIsHome: Boolean)

/** A command that does not run: [message] goes to Журнал, and on a card too when [asCard]. */
data class Refusal(val message: Message, val asCard: Boolean)

object HaCommands {
    const val SOURCE = "Home Assistant"

    fun parse(payload: String): Incoming = parse(HaProtocol.objectOf(payload))

    internal fun parse(json: JsonObject?): Incoming {
        val message = text(json, "message") ?: return Incoming.Ignored
        return when {
            message in HaIdentity.COMMANDS -> command(message, json?.get("data") as? JsonObject)
            message.startsWith("command_") -> Incoming.Ignored
            else -> {
                val title = text(json, "title")
                Incoming.Text(Message(SOURCE, if (title == null) message else "$title · $message"))
            }
        }
    }

    /** Null when the command may run. */
    fun refusal(command: HaCommand, installed: (String) -> Boolean, access: WindowAccess): Refusal? = when {
        // Before the access: granting it would not help.
        command is HaCommand.LaunchApp && !installed(command.packageName) ->
            Refusal(Message(SOURCE, "приложение не установлено"), asCard = true)
        access.serviceOn || access.haloInFront || access.haloIsHome -> null
        else -> Refusal(
            Message(SOURCE, "Команда не выполнена: нужен доступ «Открывать по кнопке HOME»"),
            asCard = false,
        )
    }

    /** What «Команды» says while commands work only with Halo TV on the screen; null when they always do. */
    fun limit(serviceOn: Boolean, haloIsHome: Boolean): String? =
        if (serviceOn || haloIsHome) null else "открывают приложения и входы, когда на экране Halo TV"

    private fun command(name: String, data: JsonObject?): Incoming {
        val action = when (name) {
            // The key HA's own Android app uses.
            "command_launch_app" -> text(data, "package_name")?.let(HaCommand::LaunchApp)
            "command_open_input" -> text(data, "input")
                ?.takeIf { it in LaunchAction.INPUTS }
                ?.let { HaCommand.OpenInput(LaunchAction.Input(it)) }
            "command_go_home" -> HaCommand.GoHome
            "command_suggest" -> return data?.let(HaSuggestions::read) ?: Incoming.Ignored
            else -> null
        }
        return if (action == null) Incoming.Ignored else Incoming.Command(name, action)
    }

    /** A string that is not blank; a number or an object is not one. */
    private fun text(json: JsonObject?, name: String): String? =
        (json?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
}
