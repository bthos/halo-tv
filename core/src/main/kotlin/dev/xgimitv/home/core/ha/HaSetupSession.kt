package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.PageRequest
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PageSession
import dev.xgimitv.home.core.setup.PhonePage
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupAction
import dev.xgimitv.home.core.setup.UrlText

enum class HaSetupPhase { WAITING, CHECKING, SIGNING_IN, LINKING, LINKED, CLOSED }

/**
 * One phone visit: the address, HA's sign-in, the result (AC-1). [handle] returns [SetupAction.Check] twice: with the
 * address, answered by [reached], and with the authorization code, answered by [linked]. [origin] is this TV's page,
 * which is also the OAuth client id. The server's threads and the UI share this.
 */
class HaSetupSession(
    val origin: String,
    found: String?,
    private val newCode: () -> String,
    private val newState: () -> String,
) : PageSession {
    /** A Home Assistant seen on the network, offered on the form; it may be found while the screen is already up. */
    @Volatile
    var found: String? = found

    var code: String = newCode()
        @Synchronized get
        private set

    var phase: HaSetupPhase = HaSetupPhase.WAITING
        @Synchronized get
        private set

    /** The accepted address. */
    var base: String? = null
        @Synchronized get
        private set

    /** True once any request has arrived: the phone reaches the TV. */
    var contacted: Boolean = false
        @Synchronized get
        private set

    /** The last visit ended without a link; the TV says so until the phone opens the page again. */
    var failed: Boolean = false
        @Synchronized get
        private set

    private var state = ""

    /** The path HA's answer comes back to; fixed when the phone is sent there. */
    private var callback = ""

    @Synchronized
    override fun handle(request: PageRequest): SetupAction {
        contacted = true
        if (phase == HaSetupPhase.WAITING && request.path == "/$code") return address(request)
        // «Вписать другой адрес», or the phone's «back» from HA's page: the sign-in that was on is given up.
        if (phase == HaSetupPhase.SIGNING_IN && request.method == "GET" && request.path == "/$code") {
            phase = HaSetupPhase.WAITING
            return SetupAction.Reply(form())
        }
        if (phase == HaSetupPhase.SIGNING_IN && request.method == "GET" && request.path.substringBefore('?') == callback) {
            return signedIn(request.path)
        }
        return SetupAction.Reply(PhonePage.expired())
    }

    private fun address(request: PageRequest): SetupAction {
        failed = false
        val typed = if (request.method != "POST") {
            ""
        } else {
            request.body.split('&').firstOrNull { it.startsWith("v=") }
                ?.let { UrlText.decodeForm(it.substring(2)).trim() }
                .orEmpty()
        }
        if (typed.isEmpty()) return SetupAction.Reply(form())
        return when (val parsed = HaAddress.parse(typed)) {
            is AddressResult.Refused -> SetupAction.Reply(
                form(typed, if (parsed.reason == AddressRefusal.HTTPS_REQUIRED) HaPages.HTTPS_REQUIRED else HaPages.UNREACHABLE),
            )
            is AddressResult.Accepted -> {
                base = parsed.base
                phase = HaSetupPhase.CHECKING
                SetupAction.Check(Secret(parsed.base))
            }
        }
    }

    private fun signedIn(path: String): SetupAction = when (val answer = HaAuth.callback(path, state)) {
        is AuthCallback.Code -> {
            phase = HaSetupPhase.LINKING
            SetupAction.Check(answer.code)
        }
        AuthCallback.Cancelled -> SetupAction.Reply(
            fail("Вход не выполнен", "Вы вышли из страницы входа. Проектор не подключён.", "войдите ещё раз."),
        )
        // The real answer can still arrive.
        AuthCallback.Refused -> SetupAction.Reply(PhonePage.expired())
    }

    /** Whether the address answered. */
    @Synchronized
    fun reached(ok: Boolean): PageResponse {
        if (phase != HaSetupPhase.CHECKING) return PhonePage.expired()
        val address = base!!
        if (!ok) {
            phase = HaSetupPhase.WAITING
            code = newCode()
            return form(address, HaPages.UNREACHABLE)
        }
        phase = HaSetupPhase.SIGNING_IN
        state = newState()
        callback = "/$code/cb"
        val url = HaAuth.authorizeUrl(address, origin, origin + callback, state)
        // Over http the warning is read first, then the owner goes on.
        return if (address.startsWith("http://")) HaPages.cleartext(code, url) else PageResponse(302, "", location = url)
    }

    /** The result of the exchange and registration; null is success. */
    @Synchronized
    fun linked(failure: HaReason?): PageResponse {
        if (phase != HaSetupPhase.LINKING) return PhonePage.expired()
        if (failure == null) {
            phase = HaSetupPhase.LINKED
            return HaPages.linked()
        }
        return when (failure) {
            HaReason.MOBILE_APP_OFF -> fail(
                "В Home Assistant выключены приложения",
                "Он пока не принимает телефоны и телевизоры.",
                "попросите того, кто его настраивает, включить «mobile_app» и перезапустить Home Assistant.",
            )
            HaReason.REMOTE_SIGN_IN_REFUSED -> fail(
                "Этому логину можно входить только из дома",
                "А вы вписали внешний адрес.",
                "возьмите домашний адрес под «Не знаете адрес?» или снимите в Home Assistant «Только локальная сеть» " +
                    "у этого пользователя.",
            )
            HaReason.SIGN_IN_REJECTED ->
                fail("Вход не выполнен", "Home Assistant не принял вход. Проектор не подключён.", "войдите ещё раз.")
            else -> fail(
                "Не получилось подключиться",
                "Проектор не смог связаться с Home Assistant.",
                "проверьте, что Home Assistant включён, и попробуйте снова.",
            )
        }
    }

    /** The screen is gone: the visit dies with it. */
    @Synchronized
    fun close() {
        phase = HaSetupPhase.CLOSED
    }

    private fun fail(title: String, why: String, todo: String): PageResponse {
        phase = HaSetupPhase.WAITING
        failed = true
        code = newCode()
        return HaPages.failed(code, title, why, todo)
    }

    private fun form(value: String = "", problem: String? = null): PageResponse {
        val offered = found?.let { HaAddress.parse(it) as? AddressResult.Accepted }
        return HaPages.form(code, value, offered, problem)
    }
}
