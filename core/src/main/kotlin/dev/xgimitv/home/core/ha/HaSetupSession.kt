package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.setup.PageRequest
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PageSession
import dev.xgimitv.home.core.setup.PhonePage
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupAction
import dev.xgimitv.home.core.setup.UrlText

enum class HaSetupPhase { WAITING, CHECKING, SIGNING_IN, LINKING, LINKED, READING, PICKING, SAVING, SAVED, CLOSED }

/**
 * One phone visit: the address, HA's sign-in, the result (AC-1). [handle] returns [SetupAction.Check] twice: with the
 * address, answered by [reached], and with the authorization code, answered by [linked]. [origin] is this TV's page,
 * which is also the OAuth client id. The server's threads and the UI share this.
 *
 * A linked visit goes on to the tiles (AC-6): [SetupAction.Check] while READING is answered by [listed], while SAVING
 * by [saved] once [chosen] is stored. [linked] true starts there.
 */
class HaSetupSession(
    val origin: String,
    found: String?,
    private val newCode: () -> String,
    private val newState: () -> String,
    chosen: List<HaTile> = emptyList(),
    linked: Boolean = false,
) : PageSession {
    /** A Home Assistant seen on the network, offered on the form; it may be found while the screen is already up. */
    @Volatile
    var found: String? = found

    var code: String = newCode()
        @Synchronized get
        private set

    var phase: HaSetupPhase = if (linked) HaSetupPhase.LINKED else HaSetupPhase.WAITING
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

    /** The tiles on the projector. */
    private var stored = chosen

    /** The tiles as the phone has them now, in order. */
    private var draft = chosen
    private var entities: List<HaEntity> = emptyList()

    /** What to store while SAVING. */
    val chosen: List<HaTile>
        @Synchronized get() = draft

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
        return if (phase in TILE_PHASES) tiles(request) else SetupAction.Reply(PhonePage.expired())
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
            // The linking code went to HA inside `redirect_uri` and stays in the phone's history; the server lives on.
            code = newCode()
            return HaPages.linked(code)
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

    private fun tiles(request: PageRequest): SetupAction {
        val get = request.method == "GET"
        val post = request.method == "POST"
        return when (request.path) {
            "/$code" -> if (get) SetupAction.Reply(current()) else SetupAction.Reply(PhonePage.expired())
            "/$code/list" -> when {
                !get -> SetupAction.Reply(PhonePage.expired())
                phase == HaSetupPhase.LINKED || phase == HaSetupPhase.PICKING -> {
                    phase = HaSetupPhase.READING
                    SetupAction.Check(Secret(""))
                }
                // One read at a time.
                else -> SetupAction.Reply(current())
            }
            "/$code/tiles" -> when {
                post && sending() -> SetupAction.Reply(current())
                phase != HaSetupPhase.PICKING -> SetupAction.Reply(PhonePage.expired())
                get -> SetupAction.Reply(picker())
                post -> ticked(fields(request.body))
                else -> SetupAction.Reply(PhonePage.expired())
            }
            "/$code/save" -> when {
                post && phase == HaSetupPhase.PICKING -> save(fields(request.body))
                post && sending() -> SetupAction.Reply(current())
                else -> SetupAction.Reply(PhonePage.expired())
            }
            else -> SetupAction.Reply(PhonePage.expired())
        }
    }

    /** The picks are on their way or stored: a second tap changes nothing and is answered like the first. */
    private fun sending() = phase == HaSetupPhase.SAVING || phase == HaSetupPhase.SAVED

    /** What a visit that is past linking shows at its own address, also after a reload. */
    private fun current(): PageResponse = when (phase) {
        HaSetupPhase.LINKED -> HaPages.loading(code)
        HaSetupPhase.READING -> HaPages.reading(code)
        HaSetupPhase.PICKING -> picker()
        HaSetupPhase.SAVING -> HaPages.saving(code)
        HaSetupPhase.SAVED -> HaPages.saved()
        else -> PhonePage.expired()
    }

    private fun picker(problem: String? = null): PageResponse =
        HaPages.picker(code, entities, draft.mapTo(HashSet()) { it.entityId }, stored.isNotEmpty(), problem)

    private fun order(problem: String? = null): PageResponse = HaPages.order(code, draft, entities, problem)

    /** Step 1 sent: the ticked keep the order they had, new ones follow in the list's. */
    private fun ticked(fields: List<Pair<String, String>>): SetupAction {
        val ids = fields.filter { it.first == "e" }.mapTo(HashSet()) { it.second }
        val kept = draft.filter { it.entityId in ids }
        val had = kept.mapTo(HashSet()) { it.entityId }
        val picked = kept + entities.filter { it.entityId in ids && it.entityId !in had }
            // A cover or a lock starts out asking twice; the owner may take that off a harmless cover.
            .map { HaTile(it.entityId, cut(it.name), HaKind.of(it.entityId)?.byState?.isNotEmpty() == true) }
        return when {
            picked.size > HomeBuilder.MAX_HA_TILES -> SetupAction.Reply(picker(HaPages.TOO_MANY))
            picked.isNotEmpty() -> {
                draft = picked
                SetupAction.Reply(order())
            }
            stored.isNotEmpty() -> saving(picked)
            else -> {
                draft = picked
                SetupAction.Reply(picker(HaPages.NOTHING_TICKED))
            }
        }
    }

    /** Step 2 sent: `e`,`n` pairs in their order, and `up` or `down` when it only moves one. */
    private fun save(fields: List<Pair<String, String>>): SetupAction {
        val listed = entities.associateBy { it.entityId }
        val picked = LinkedHashMap<String, HaTile>()
        var entity: HaEntity? = null
        val marked = fields.filter { it.first == "c" }.mapTo(HashSet()) { it.second }
        for ((key, value) in fields) {
            when (key) {
                "e" -> entity = listed[value]?.takeIf { value !in picked }
                "n" -> entity?.let {
                    val kind = HaKind.of(it.entityId)
                    // Forced here: a disabled box sends nothing, and a form can be forged.
                    val confirm = kind != null && kind.acts &&
                        (it.entityId in marked || kind.alwaysTwice(it.deviceClass))
                    picked[it.entityId] = HaTile(it.entityId, cut(value.trim().ifEmpty { it.name }), confirm)
                    entity = null
                }
            }
        }
        if (picked.size > HomeBuilder.MAX_HA_TILES) return SetupAction.Reply(picker(HaPages.TOO_MANY))
        val tiles = picked.values.toMutableList()
        val move = fields.firstOrNull { it.first == "up" || it.first == "down" }
        if (move == null) {
            if (tiles.isEmpty() && stored.isEmpty()) return SetupAction.Reply(picker(HaPages.NOTHING_TICKED))
            return saving(tiles)
        }
        val from = tiles.indexOfFirst { it.entityId == move.second }
        val to = if (move.first == "up") from - 1 else from + 1
        if (from >= 0 && to in tiles.indices) tiles.add(to, tiles.removeAt(from))
        draft = tiles
        return SetupAction.Reply(order())
    }

    private fun saving(tiles: List<HaTile>): SetupAction {
        draft = tiles
        phase = HaSetupPhase.SAVING
        return SetupAction.Check(Secret(""))
    }

    /** The list as HA gave it; null when it did not arrive. */
    @Synchronized
    fun listed(entities: List<HaEntity>?): PageResponse {
        if (phase != HaSetupPhase.READING) return PhonePage.expired()
        // In the picker's order: by group, inside one as HA gave them.
        val offered = entities?.mapNotNull { entity -> HaKind.of(entity.entityId)?.let { it.group to entity } }
            ?.sortedBy { it.first }
            ?.map { it.second }
        if (offered.isNullOrEmpty()) {
            phase = HaSetupPhase.LINKED
            return if (offered == null) HaPages.listFailed(code) else HaPages.nothingToShow(code)
        }
        phase = HaSetupPhase.PICKING
        this.entities = offered
        val known = offered.mapTo(HashSet()) { it.entityId }
        draft = draft.filter { it.entityId in known }
        return picker()
    }

    /** Whether [chosen] is stored. */
    @Synchronized
    fun saved(ok: Boolean): PageResponse {
        if (phase != HaSetupPhase.SAVING) return PhonePage.expired()
        if (!ok) {
            phase = HaSetupPhase.PICKING
            return if (draft.isEmpty()) picker(HaPages.NOT_SAVED) else order(HaPages.NOT_SAVED)
        }
        phase = HaSetupPhase.SAVED
        stored = draft
        return HaPages.saved()
    }

    private fun fields(body: String): List<Pair<String, String>> = body.split('&').filter { it.isNotEmpty() }.map {
        UrlText.decodeForm(it.substringBefore('=')) to UrlText.decodeForm(it.substringAfter('=', ""))
    }

    /** The same limit as the page's field; never half of a surrogate pair. */
    private fun cut(name: String): String {
        if (name.length <= HaPages.MAX_NAME) return name
        val end = if (name[HaPages.MAX_NAME - 1].isHighSurrogate()) HaPages.MAX_NAME - 1 else HaPages.MAX_NAME
        return name.substring(0, end)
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

    private companion object {
        val TILE_PHASES = setOf(
            HaSetupPhase.LINKED,
            HaSetupPhase.READING,
            HaSetupPhase.PICKING,
            HaSetupPhase.SAVING,
            HaSetupPhase.SAVED,
        )
    }
}
