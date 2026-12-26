package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.status.HaLinkState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class HaRoute(val text: String) {
    OWN_ADDRESS("через ваш адрес"),
    NABU_CASA("через Nabu Casa"),
}

/** A problem as S4a says it (ux-design §11): the verdict, the cause, what to do and whether only a new link helps. */
data class HaProblem(val headline: String, val cause: String, val todo: String, val relink: Boolean = false) {
    companion object {
        /** [since] is the time the silence began, as HH:MM. */
        fun of(reason: HaReason, since: String? = null): HaProblem {
            fun offline(cause: String, todo: String) = HaProblem("Нет связи с Home Assistant", cause, todo)
            return when (reason) {
                HaReason.NO_ANSWER -> offline(
                    "${if (since == null) "Он" else "С $since он"} не отвечает. Главный экран работает как обычно.",
                    "проверьте, что Home Assistant включён, и нажмите «Проверить сейчас».",
                )
                HaReason.NAME_NOT_FOUND -> offline(
                    "Адрес не находится в сети.",
                    "проверьте интернет; если адрес изменился, отвяжите в «Подробностях» и привяжите заново.",
                )
                HaReason.CERTIFICATE -> offline(
                    "Защита адреса (сертификат) не проходит проверку.",
                    "попросите того, кто настраивает Home Assistant, обновить сертификат.",
                )
                HaReason.MOBILE_APP_OFF -> HaProblem(
                    "Home Assistant не принимает проектор",
                    "В нём выключены приложения.",
                    "включить «mobile_app» и перезапустить Home Assistant.",
                )
                HaReason.CHANNEL_NOT_OPENED -> HaProblem(
                    "Команды не доходят",
                    "Home Assistant видит проектор, но не может ему ничего послать.",
                    "нажмите «Проверить сейчас»; не помогло — перезапустите Home Assistant.",
                )
                HaReason.SIGN_IN_REJECTED, HaReason.DEVICE_DELETED -> HaProblem(
                    "Нужно привязать заново",
                    "Home Assistant больше не принимает этот проектор: его удалили там или закрыли ему доступ.",
                    "пройдите привязку ещё раз, это те же три шага.",
                    relink = true,
                )
                HaReason.REMOTE_SIGN_IN_REFUSED -> offline(
                    "Этому логину можно входить только из дома.",
                    "снимите «Только локальная сеть» у пользователя или привяжите по домашнему адресу.",
                )
            }
        }
    }
}

/**
 * What S4a remembers across a process restart (AC-14). Codes, times, frozen command names and the HA user's name: no
 * address, token or message.
 */
data class Diagnosis(
    val sentAtMs: Long? = null,
    val errorAtMs: Long? = null,
    /** The last failure of either direction. */
    val error: HaReason? = null,
    /** Why the last check could not send; the channel never writes it. */
    val sendError: HaReason? = null,
    val route: HaRoute? = null,
    val cleartext: Boolean = false,
    /** Since when the command channel has been open; null while it is not. */
    val channelSinceMs: Long? = null,
    val channelDownSinceMs: Long? = null,
    val channelError: HaReason? = null,
    val commandAtMs: Long? = null,
    /** The last command's frozen name; null for a message. */
    val command: String? = null,
    /** The HA user the link signs in as. */
    val user: String? = null,
    val admin: Boolean = false,
) {
    /** Stays while the link uses an `http://` address (AC-7). */
    val warning: String? get() = HaAddress.CLEARTEXT_WARNING.takeIf { cleartext }

    val signedInAs: String? get() = user?.let { "$it (${if (admin) "администратор" else "не администратор"})" }

    val adminWarning: String?
        get() = "Это администратор. Надёжнее отдельный пользователь без прав администратора."
            .takeIf { user != null && admin }

    fun channelUp(nowMs: Long): Diagnosis =
        copy(channelSinceMs = channelSinceMs ?: nowMs, channelDownSinceMs = null, channelError = null)

    fun channelDown(reason: HaReason, nowMs: Long): Diagnosis = copy(
        channelSinceMs = null,
        channelDownSinceMs = channelDownSinceMs ?: nowMs,
        channelError = reason,
        error = reason,
        errorAtMs = nowMs,
    )

    fun signedIn(name: String, admin: Boolean): Diagnosis = copy(user = name, admin = admin)

    /** [command] is null for a message; anything but a frozen name is not kept. */
    fun received(command: String?, nowMs: Long): Diagnosis =
        copy(commandAtMs = nowMs, command = command?.takeIf { it in HaIdentity.COMMANDS })

    /** «привязано» only while both directions work: something was sent and the command channel is open (AC-14). */
    fun linkState(relinkNeeded: Boolean, offline: Boolean): HaLinkState = when {
        relinkNeeded -> HaLinkState.RELINK_NEEDED
        offline -> HaLinkState.UNREACHABLE
        sentAtMs == null || channelSinceMs == null -> HaLinkState.NO_COMMANDS
        else -> HaLinkState.LINKED
    }

    fun after(outcome: CheckOutcome, nowMs: Long): Diagnosis {
        val sent = if (outcome.sent == null) this else copy(sentAtMs = nowMs, route = outcome.sent, cleartext = outcome.cleartext)
        val checked = sent.copy(sendError = outcome.error)
        return if (outcome.error == null) checked else checked.copy(errorAtMs = nowMs, error = outcome.error)
    }

    fun encode(): String = buildJsonObject {
        sentAtMs?.let { put(SENT, it) }
        errorAtMs?.let { put(ERROR_AT, it) }
        error?.let { put(ERROR, it.name) }
        sendError?.let { put(SEND_ERROR, it.name) }
        route?.let { put(ROUTE, it.name) }
        put(CLEARTEXT, cleartext)
        channelSinceMs?.let { put(CHANNEL_SINCE, it) }
        channelDownSinceMs?.let { put(CHANNEL_DOWN, it) }
        channelError?.let { put(CHANNEL_ERROR, it.name) }
        commandAtMs?.let { put(COMMAND_AT, it) }
        command?.let { put(COMMAND, it) }
        user?.let { put(USER, it) }
        put(ADMIN, admin)
    }.toString()

    companion object {
        private const val SENT = "sent"
        private const val ERROR_AT = "errorAt"
        private const val ERROR = "error"
        private const val SEND_ERROR = "sendError"
        private const val ROUTE = "route"
        private const val CLEARTEXT = "cleartext"
        private const val CHANNEL_SINCE = "channelSince"
        private const val CHANNEL_DOWN = "channelDown"
        private const val CHANNEL_ERROR = "channelError"
        private const val COMMAND_AT = "commandAt"
        private const val COMMAND = "command"
        private const val USER = "user"
        private const val ADMIN = "admin"

        /** An unreadable record is an empty one. */
        fun decode(text: String?): Diagnosis {
            val json: JsonObject = HaProtocol.objectOf(text.orEmpty()) ?: return Diagnosis()
            fun string(name: String) = HaProtocol.string(json, name)
            fun reason(name: String) = string(name)?.let { code -> HaReason.entries.firstOrNull { it.name == code } }
            return Diagnosis(
                sentAtMs = string(SENT)?.toLongOrNull(),
                errorAtMs = string(ERROR_AT)?.toLongOrNull(),
                error = reason(ERROR),
                sendError = reason(SEND_ERROR),
                route = string(ROUTE)?.let { code -> HaRoute.entries.firstOrNull { it.name == code } },
                cleartext = string(CLEARTEXT) == "true",
                channelSinceMs = string(CHANNEL_SINCE)?.toLongOrNull(),
                channelDownSinceMs = string(CHANNEL_DOWN)?.toLongOrNull(),
                channelError = reason(CHANNEL_ERROR),
                commandAtMs = string(COMMAND_AT)?.toLongOrNull(),
                command = string(COMMAND),
                user = string(USER),
                admin = string(ADMIN) == "true",
            )
        }
    }
}
