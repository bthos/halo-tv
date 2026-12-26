package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.message.Message
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What a push from HA is. */
sealed interface Incoming {
    data class Text(val message: Message) : Incoming

    /** A command of the frozen list; it is never shown as text. */
    data class Command(val name: String) : Incoming

    data object Ignored : Incoming
}

object HaCommands {
    const val SOURCE = "Home Assistant"

    fun parse(payload: String): Incoming = parse(HaProtocol.objectOf(payload))

    internal fun parse(json: JsonObject?): Incoming {
        val message = text(json, "message") ?: return Incoming.Ignored
        return when {
            message in HaIdentity.COMMANDS -> Incoming.Command(message)
            message.startsWith("command_") -> Incoming.Ignored
            else -> {
                val title = text(json, "title")
                Incoming.Text(Message(SOURCE, if (title == null) message else "$title · $message"))
            }
        }
    }

    /** A string that is not blank; a number or an object is not one. */
    private fun text(json: JsonObject?, name: String): String? =
        (json?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
}
