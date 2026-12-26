package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.Secret

internal const val BASE = "https://ha.example.com"
internal const val CLIENT_ID = "http://192.168.1.40:8765"
internal const val ACCESS = "access-token-SECRET"
internal const val REFRESH = "refresh-token-SECRET"
internal const val AUTH_CODE = "auth-code-SECRET"
internal const val OLD_HOOK = "oldhook-SECRET"
internal const val NEW_HOOK = "newhook-SECRET"

internal val device = DeviceFacts(
    androidId = "0123456789abcdef",
    appVersion = "1.0",
    manufacturer = "XGIMI",
    model = "XK03H",
    osVersion = "11",
)

internal fun storedLink() = HaLink(BASE, CLIENT_ID, Secret(REFRESH), Secret(OLD_HOOK))

internal fun ok(body: String, status: Int = 200) = HaResponse(status, body)

internal val tokens = ok("""{"access_token":"$ACCESS","refresh_token":"$REFRESH","expires_in":1800,"token_type":"Bearer"}""")
internal val config = ok("""{"state":"RUNNING","components":["mobile_app"]}""")

internal fun registration(hook: String) = ok("""{"webhook_id":"$hook","secret":null}""", 201)

/** Answers by path and keeps what was asked. [hook] answers the webhook; it sees whether a registration happened. */
internal class FakeHa(
    var token: HaResponse = tokens,
    var register: HaResponse = registration(NEW_HOOK),
    var revoke: HaResponse = ok(""),
    var hook: (registered: Boolean) -> HaResponse = { registered -> if (registered) ok("") else config },
) : HaHttp {
    val requests = mutableListOf<HaRequest>()
    private var registered = false

    val paths: List<String> get() = requests.map { it.url.removePrefix(BASE) }

    override fun call(request: HaRequest): HaResponse {
        requests += request
        val path = request.url.removePrefix(BASE)
        return when {
            path == "/auth/token" -> token
            path == "/auth/revoke" -> revoke
            path == "/api/config" -> config
            path == "/api/mobile_app/registrations" -> register.also { if (it.status == 201) registered = true }
            path.startsWith("/api/webhook/") -> hook(registered)
            else -> error("unexpected request to $path")
        }
    }
}
