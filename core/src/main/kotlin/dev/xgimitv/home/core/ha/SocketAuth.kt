package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What one websocket message means for the sign-in. */
sealed interface AuthStep {
    data class Send(val text: Secret) : AuthStep

    data object Ok : AuthStep

    data class Invalid(val reason: HaReason) : AuthStep

    /** Not part of the sign-in. */
    data object Other : AuthStep
}

/** The websocket sign-in, one for the push channel and voice. */
object SocketAuth {
    fun step(text: String, access: Secret): AuthStep {
        val json = HaProtocol.objectOf(text) ?: return AuthStep.Other
        return when (HaProtocol.string(json, "type")) {
            "auth_required" -> AuthStep.Send(
                Secret(
                    buildJsonObject {
                        put("type", "auth")
                        put("access_token", access.value)
                    }.toString(),
                ),
            )
            "auth_ok" -> AuthStep.Ok
            "auth_invalid" -> AuthStep.Invalid(
                if (HaProtocol.string(json, "message")?.contains("remotely") == true) {
                    HaReason.REMOTE_SIGN_IN_REFUSED
                } else {
                    HaReason.SIGN_IN_REJECTED
                },
            )
            else -> AuthStep.Other
        }
    }
}
