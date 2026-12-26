package dev.xgimitv.home.ui

import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.ha.HaSetupPhase
import dev.xgimitv.home.core.ha.HaSetupSession
import dev.xgimitv.home.core.ha.UnlinkResult
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PhonePage
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupCode
import dev.xgimitv.home.core.status.HaLinkState
import dev.xgimitv.home.data.HaDiscovery
import dev.xgimitv.home.data.SetupServer
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

private fun clock(atMs: Long): String = CLOCK.format(Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()))

/** The word for the link, on the settings row and in the S4a header. */
fun haSummary(state: HaLinkState): String = when (state) {
    HaLinkState.NOT_CONFIGURED -> "не привязано"
    HaLinkState.LINKED -> "привязано"
    HaLinkState.UNREACHABLE -> "нет связи"
    HaLinkState.RELINK_NEEDED -> "нужна привязка"
}

/** S4a Home Assistant: what the link does now, and linking, checking and unlinking it. */
class HaPage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val store = activity.app.haStore
    private val hub = activity.app.ha

    override val view: FrameLayout = ui.titled("Home Assistant")
    private val header = ui.headerRight(view)
    private val body = ui.column()
    private val buttons = ui.row()

    /** The buttons by id, rebuilt only when the screen turns into another one, so focus stays. */
    private val targets = LinkedHashMap<String, Button>()
    private var armed = ArmedConfirm()
    private val disarmLater = Runnable { disarm() }
    /** Said once, on the screen that did the unlinking. */
    private var closedNow = false

    init {
        view.addView(body, ui.at(96, 150, 1500, Ui.WRAP))
        view.addView(buttons, ui.at(96, 700, 1728, Ui.WRAP))
        bind()
    }

    override fun read(): Spot = targets.mapValues { it.value.view as View }.focusedSpot()

    override fun focus(spot: Spot?) {
        (spot?.id?.let(targets::get) ?: targets.values.first()).view.requestFocus()
    }

    override fun dispose() {
        view.removeCallbacks(disarmLater)
    }

    /** The hub says something changed. */
    fun bind() {
        val state = store.state
        header.text = when {
            hub.unlinking -> "отвязываю…"
            hub.checking -> "Проверяю связь…"
            state == HaLinkState.LINKED -> "${haSummary(state)} · ${clock(store.linkedAtMs)}"
            else -> haSummary(state)
        }
        body.removeAllViews()
        when (state) {
            HaLinkState.NOT_CONFIGURED -> unlinkedBody()
            else -> linkedBody(state)
        }
        val wanted = when (state) {
            HaLinkState.NOT_CONFIGURED -> listOf(LINK)
            HaLinkState.RELINK_NEEDED -> listOf(LINK, UNLINK)
            HaLinkState.LINKED, HaLinkState.UNREACHABLE -> listOf(CHECK, UNLINK)
        }
        if (targets.keys.toList() != wanted) buildButtons(wanted, state)
    }

    private fun unlinkedBody() {
        line("Проектор появится в Home Assistant как устройство «Halo TV». Здесь будет видно, работает ли связь.")
        line("Понадобятся телефон в той же сети и вход в Home Assistant.")
        if (store.keyLeftOpen) {
            warning(
                "Отвязано только на проекторе. Ключ связи ещё действует: удалите устройство «Halo TV» " +
                    "в Home Assistant (нужен администратор).",
            )
        } else if (closedNow) {
            line("Отвязано. Ключ связи больше не действует. Устройство «Halo TV» можно удалить в Home Assistant.")
        }
    }

    private fun linkedBody(state: HaLinkState) {
        val diagnosis = store.diagnosis
        if (state == HaLinkState.RELINK_NEEDED) warning("Нужна повторная привязка")
        value("Адрес", store.address)
        value(
            "Отправка",
            diagnosis.sentAtMs?.let { at -> listOfNotNull(clock(at), diagnosis.route?.text).joinToString(" · ") } ?: NONE,
        )
        val error = diagnosis.error
        value("Ошибка", if (error == null) NONE else "${clock(diagnosis.errorAtMs!!)} · ${error.text}")
        diagnosis.warning?.let(::warning)
    }

    private fun line(text: String) {
        body.addView(ui.text(text, 28, lines = 3), ui.size(Ui.MATCH, Ui.WRAP, top = 16))
    }

    private fun warning(text: String) {
        body.addView(ui.text(text, 28, ui.colors.warn, lines = 3), ui.size(Ui.MATCH, Ui.WRAP, top = 24))
    }

    private fun value(label: String, text: String) {
        val row = ui.row().apply {
            addView(ui.text(label, 28, ui.colors.fg2), ui.size(280, Ui.WRAP))
            addView(ui.text(text, 28, lines = 3), ui.size(0, Ui.WRAP, weight = 1f))
        }
        body.addView(row, ui.size(Ui.MATCH, Ui.WRAP, top = 16))
    }

    private fun buildButtons(wanted: List<String>, state: HaLinkState) {
        val focused = buttons.hasFocus()
        disarm()
        buttons.removeAllViews()
        targets.clear()
        for (id in wanted) {
            val button = when (id) {
                LINK -> ui.action(
                    if (state == HaLinkState.RELINK_NEEDED) "Привязать заново" else "Привязать с телефона",
                    primary = true,
                ) { if (!hub.unlinking) activity.openHaSetup() }
                CHECK -> ui.action("Проверить сейчас", primary = true) {
                    if (!hub.unlinking && !hub.checking) hub.checkAfresh()
                }
                else -> ui.action(UNLINK_LABEL) { pressUnlink() }
            }
            targets[id] = button
            buttons.addView(button.view, ui.size(Ui.WRAP, 72, left = if (buttons.childCount == 0) 0 else 24))
        }
        targets[UNLINK]?.view?.let { unlink ->
            val ringed = unlink.onFocusChangeListener
            unlink.setOnFocusChangeListener { v, has ->
                ringed?.onFocusChange(v, has)
                if (!has) disarm()
            }
        }
        if (focused) targets.values.first().view.requestFocus()
    }

    private fun pressUnlink() {
        if (hub.unlinking) return
        val step = armed.press(System.currentTimeMillis())
        armed = step.state
        view.removeCallbacks(disarmLater)
        if (!step.fire) {
            targets[UNLINK]?.set(ArmedConfirm.LABEL, null, armed = true)
            view.postDelayed(disarmLater, ArmedConfirm.WINDOW_MS)
            return
        }
        disarm()
        hub.unlink { result ->
            closedNow = result != UnlinkResult.KEY_STILL_WORKS
            bind()
        }
        bind()
    }

    private fun disarm() {
        view.removeCallbacks(disarmLater)
        armed = armed.onFocusLost()
        targets[UNLINK]?.set(UNLINK_LABEL, null)
    }

    private companion object {
        const val LINK = "link"
        const val CHECK = "check"
        const val UNLINK = "unlink"
        const val UNLINK_LABEL = "Отвязать"
        const val NONE = "не было"
    }
}

/**
 * S4a-QR: the phone does the rest, from the address to HA's sign-in. The server and the search for HA on the network
 * live from here until BACK, HOME, the screensaver or a finished link.
 */
class HaSetupPage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val hub = activity.app.ha
    private val random = SecureRandom()
    private var session: HaSetupSession? = null
    private var server: SetupServer? = null
    private var found: String? = null
    private val discovery = HaDiscovery(activity) {
        found = it
        session?.found = it
    }
    private var shown = ""

    override val view: FrameLayout = ui.titled("Home Assistant")
    private val header = ui.headerRight(view)
    private val pairing = ui.row()
    private val qr = ImageView(ui.context)
    private val address = ui.text("", 28, ui.colors.fg1)
    private val cards = ui.column()
    private var openedAtMs = 0L
    private var hinted = false

    /** The phone's answers change the code and the step without telling the screen. */
    private val follow = object : Runnable {
        override fun run() {
            val session = session ?: return
            draw(session)
            if (!hinted && !session.contacted && System.currentTimeMillis() - openedAtMs >= HINT_AFTER_MS) hint()
            if (server != null) view.postDelayed(this, FOLLOW_MS)
        }
    }

    init {
        buildPairing()
        view.addView(pairing, ui.at(96, 150, 1728, 416))
        view.addView(cards, ui.at(96, 606, 1200, Ui.WRAP))
        start()
    }

    override fun focus(spot: Spot?) {
        cards.requestFocus()
    }

    override fun dispose() {
        view.removeCallbacks(follow)
        session?.close()
        server?.stop()
        server = null
        discovery.stop()
    }

    private fun buildPairing() {
        qr.setBackgroundColor(Color.WHITE)
        qr.contentDescription = "QR-код с адресом страницы для телефона"
        pairing.addView(qr, ui.size(416, 416))
        pairing.addView(
            ui.column().apply {
                addView(ui.text("1. Наведите камеру телефона на код", 32, weight = Weight.STRONG))
                addView(
                    ui.row().apply {
                        addView(ui.text("или откройте в браузере", 24, ui.colors.fg2))
                        addView(address, ui.size(Ui.WRAP, Ui.WRAP, left = 16))
                    },
                    ui.size(Ui.WRAP, Ui.WRAP, top = 12),
                )
                addView(
                    ui.text("2. Введите на телефоне адрес Home Assistant и войдите", 32, weight = Weight.STRONG),
                    ui.size(Ui.WRAP, Ui.WRAP, top = 32),
                )
                addView(ui.text("Телефон и проектор — в одной сети Wi‑Fi", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 12))
            },
            ui.size(Ui.WRAP, Ui.WRAP, left = 48),
        )
    }

    private fun start() {
        cards.removeAllViews()
        val lan = activity.app.network.lanAddress()
        if (lan != null) {
            val next = SetupServer(::fromPhone)
            val bound = next.start(lan) { port ->
                HaSetupSession(
                    "http://${lan.hostAddress}:$port",
                    found,
                    newCode = { SetupCode.generate(random) },
                    newState = { List(4) { SetupCode.generate(random) }.joinToString("") },
                ).also { session = it }
            }
            if (bound != null) server = next
        }
        if (server == null) {
            header.text = ""
            pairing.visibility = View.GONE
            val retry = ui.action("Обновить") { start() }
            cards.addView(
                ui.notice(
                    "Нет сети",
                    "Подключите проектор к Wi‑Fi: телефону нужна та же сеть.",
                    R.drawable.ic_cloud_off,
                    retry,
                ),
                ui.size(Ui.MATCH, Ui.WRAP),
            )
            retry.view.requestFocus()
            return
        }
        pairing.visibility = View.VISIBLE
        openedAtMs = System.currentTimeMillis()
        hinted = false
        discovery.start()
        view.removeCallbacks(follow)
        follow.run()
    }

    private fun draw(session: HaSetupSession) {
        header.text = when (session.phase) {
            HaSetupPhase.WAITING, HaSetupPhase.CHECKING -> "жду телефон"
            HaSetupPhase.SIGNING_IN -> "жду входа в Home Assistant"
            HaSetupPhase.LINKING -> "привязываю…"
            HaSetupPhase.LINKED -> "привязано"
            HaSetupPhase.CLOSED -> ""
        }
        val next = "${session.origin}/${session.code}"
        if (next == shown) return
        shown = next
        address.text = next.removePrefix("http://")
        qr.showQr(next)
    }

    private fun hint() {
        hinted = true
        cards.removeAllViews()
        cards.addView(
            ui.notice("Телефон не открывает страницу?", "Та же сеть Wi‑Fi (не гостевая), VPN выключен."),
            ui.size(Ui.MATCH, Ui.WRAP),
        )
    }

    private fun fromPhone(value: Secret, reply: (PageResponse) -> Unit) {
        val session = session!!
        cards.removeAllViews()
        when (session.phase) {
            HaSetupPhase.CHECKING -> hub.reach(value.value) { ok ->
                reply(session.reached(ok))
                if (session.phase != HaSetupPhase.CLOSED) draw(session)
            }
            HaSetupPhase.LINKING -> {
                draw(session)
                hub.link(session.base!!, session.origin, value, { session.phase != HaSetupPhase.CLOSED }) { failure ->
                    reply(session.linked(failure))
                    if (session.phase == HaSetupPhase.CLOSED) return@link
                    draw(session)
                    if (failure == null) linked() else failed(failure.text)
                }
            }
            else -> reply(PhonePage.expired())
        }
    }

    private fun failed(reason: String) {
        cards.removeAllViews()
        cards.addView(
            ui.notice("Не удалось привязать", "$reason. Начните ещё раз на телефоне: код на экране новый.", R.drawable.ic_alert),
            ui.size(Ui.MATCH, Ui.WRAP),
        )
    }

    private fun linked() {
        // Nothing more to ask of the phone; its answer is still finished.
        view.removeCallbacks(follow)
        server?.stop()
        server = null
        discovery.stop()
        pairing.visibility = View.GONE
        val done = ui.action("Готово", R.drawable.ic_check, primary = true) { activity.leaveSetup() }
        cards.removeAllViews()
        cards.addView(
            ui.notice("Привязано", "Проектор появился в Home Assistant как «Halo TV».", R.drawable.ic_check, done),
            ui.size(Ui.MATCH, Ui.WRAP),
        )
        done.view.requestFocus()
    }

    private companion object {
        const val FOLLOW_MS = 1_000L
        const val HINT_AFTER_MS = 60_000L
    }
}
