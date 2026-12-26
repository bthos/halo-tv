package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.UrlText

/** How HA's sign-in page came back to the TV. */
sealed interface AuthCallback {
    data class Code(val code: Secret) : AuthCallback

    data object Cancelled : AuthCallback

    /** Not the answer to the sign-in we started. */
    data object Refused : AuthCallback
}

sealed interface TokenAnswer {
    /** [refresh] is null on a refresh: HA issues it once. */
    data class Tokens(val access: Secret, val refresh: Secret?, val expiresInSec: Int) : TokenAnswer

    data class Failed(val reason: HaReason) : TokenAnswer
}

/** HA's OAuth: the sign-in happens on HA's own page, so the password never reaches the TV. */
object HaAuth {
    fun authorizeUrl(base: String, clientId: String, redirectUri: String, state: String): String =
        "$base/auth/authorize?" + form("client_id" to clientId, "redirect_uri" to redirectUri, "state" to state)

    fun callback(path: String, state: String): AuthCallback {
        val query = path.substringAfter('?', "").split('&').associate {
            it.substringBefore('=') to UrlText.decodeForm(it.substringAfter('=', ""))
        }
        if (query["state"] != state) return AuthCallback.Refused
        if ("error" in query) return AuthCallback.Cancelled
        val code = query["code"].orEmpty()
        return if (code.isEmpty()) AuthCallback.Refused else AuthCallback.Code(Secret(code))
    }

    fun exchangeBody(code: Secret, clientId: String): String =
        form("grant_type" to "authorization_code", "code" to code.value, "client_id" to clientId)

    fun refreshBody(refresh: Secret, clientId: String): String =
        form("grant_type" to "refresh_token", "refresh_token" to refresh.value, "client_id" to clientId)

    fun revokeBody(refresh: Secret): String = form("token" to refresh.value)

    fun tokenAnswer(response: HaResponse): TokenAnswer {
        response.failure?.let { return TokenAnswer.Failed(it) }
        val json = HaProtocol.objectOf(response.body)
        if (response.status == 200) {
            val access = HaProtocol.string(json, "access_token")
            if (access != null) {
                val expires = HaProtocol.string(json, "expires_in")?.toIntOrNull() ?: 0
                return TokenAnswer.Tokens(Secret(access), HaProtocol.string(json, "refresh_token")?.let(::Secret), expires)
            }
        }
        val remote = HaProtocol.string(json, "error_description")?.contains("remotely") == true
        return TokenAnswer.Failed(
            when {
                remote -> HaReason.REMOTE_SIGN_IN_REFUSED
                response.status in 400..499 && HaProtocol.string(json, "error") != null -> HaReason.SIGN_IN_REJECTED
                else -> HaReason.NO_ANSWER
            },
        )
    }

    private fun form(vararg fields: Pair<String, String>): String =
        fields.joinToString("&") { (name, value) -> "$name=${UrlText.encode(value)}" }
}
