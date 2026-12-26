package dev.xgimitv.home.core.ha

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class HaRoute(val text: String) {
    OWN_ADDRESS("через ваш адрес"),
    NABU_CASA("через Nabu Casa"),
}

/** What S4a remembers across a process restart (AC-14). Codes and times only: no address, token or message. */
data class Diagnosis(
    val sentAtMs: Long? = null,
    val errorAtMs: Long? = null,
    val error: HaReason? = null,
    val route: HaRoute? = null,
    val cleartext: Boolean = false,
) {
    /** Stays while the link uses an `http://` address (AC-7). */
    val warning: String? get() = HaAddress.CLEARTEXT_WARNING.takeIf { cleartext }

    fun after(outcome: CheckOutcome, nowMs: Long): Diagnosis {
        val sent = if (outcome.sent == null) this else copy(sentAtMs = nowMs, route = outcome.sent, cleartext = outcome.cleartext)
        return if (outcome.error == null) sent else sent.copy(errorAtMs = nowMs, error = outcome.error)
    }

    fun encode(): String = buildJsonObject {
        sentAtMs?.let { put(SENT, it) }
        errorAtMs?.let { put(ERROR_AT, it) }
        error?.let { put(ERROR, it.name) }
        route?.let { put(ROUTE, it.name) }
        put(CLEARTEXT, cleartext)
    }.toString()

    companion object {
        private const val SENT = "sent"
        private const val ERROR_AT = "errorAt"
        private const val ERROR = "error"
        private const val ROUTE = "route"
        private const val CLEARTEXT = "cleartext"

        /** An unreadable record is an empty one. */
        fun decode(text: String?): Diagnosis {
            val json: JsonObject = HaProtocol.objectOf(text.orEmpty()) ?: return Diagnosis()
            fun string(name: String) = HaProtocol.string(json, name)
            return Diagnosis(
                sentAtMs = string(SENT)?.toLongOrNull(),
                errorAtMs = string(ERROR_AT)?.toLongOrNull(),
                error = string(ERROR)?.let { code -> HaReason.entries.firstOrNull { it.name == code } },
                route = string(ROUTE)?.let { code -> HaRoute.entries.firstOrNull { it.name == code } },
                cleartext = string(CLEARTEXT) == "true",
            )
        }
    }
}
