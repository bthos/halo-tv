package dev.xgimitv.home.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.confirm.ArmedConfirm
import dev.xgimitv.home.core.ha.Diagnosis
import dev.xgimitv.home.core.ha.HaCommands
import dev.xgimitv.home.core.ha.HaProblem
import dev.xgimitv.home.core.ha.HaReason
import dev.xgimitv.home.core.ha.HaSetupPhase
import dev.xgimitv.home.core.ha.HaSetupSession
import dev.xgimitv.home.core.home.Screen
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
    HaLinkState.NO_COMMANDS -> "команды не доходят"
    HaLinkState.UNREACHABLE -> "нет связи"
    HaLinkState.RELINK_NEEDED -> "нужна привязка"
}

/**
 * S4a Home Assistant: one verdict and one action — linking, «всё работает» or a problem with what to do. [details] is
 * «Подробности», for whoever sets Home Assistant up: the values, checking and unlinking.
 */
class HaPage(private val activity: MainActivity, private val ui: Ui, private val details: Boolean) : Page() {
    private val store = activity.app.haStore
    private val hub = activity.app.ha

    override val view: FrameLayout = ui.titled("Home Assistant")
    private val header = ui.headerRight(view)
    private val body = ui.column()

    /** «Команды»: apart from [body], so that a rebind does not take the focus off its button. */
    private val commands = ui.column()
    private var access: Button? = null
    private val buttons = ui.row()

    /** The buttons by id, rebuilt only when the screen turns into another one, so focus stays. */
    private val targets = LinkedHashMap<String, Button>()
    private var armed = ArmedConfirm()
    private val disarmLater = Runnable { disarm() }
    private var saidClosed = false

    init {
        val content = ui.column().apply {
            addView(body, ui.size(Ui.MATCH, Ui.WRAP))
            addView(commands, ui.size(Ui.MATCH, Ui.WRAP))
            addView(buttons, ui.size(Ui.MATCH, Ui.WRAP, top = 40))
        }
        view.addView(content, ui.at(96, 154, 1600, Ui.WRAP))
        bind()
    }

    override fun read(): Spot = all().mapValues { it.value.view as View }.focusedSpot()

    override fun focus(spot: Spot?) {
        (spot?.id?.let(all()::get) ?: targets.values.first()).view.requestFocus()
    }

    private fun all(): Map<String, Button> = access?.let { targets + (ACCESS to it) } ?: targets

    override fun dispose() {
        view.removeCallbacks(disarmLater)
        // «Отвязано» is said once.
        if (saidClosed) hub.closedNow = false
    }

    /** The hub says something changed. */
    fun bind() {
        val state = store.state
        header.text = when {
            hub.unlinking -> "отвязываю…"
            hub.checking -> "Проверяю связь…"
            // As the headline: before the channel's first answer nothing is wrong yet.
            state == HaLinkState.NO_COMMANDS && store.diagnosis.channelError == null -> "Проверяю связь…"
            details && state == HaLinkState.LINKED -> "${haSummary(state)} · ${clock(store.linkedAtMs)}"
            else -> haSummary(state)
        }
        body.removeAllViews()
        val wanted = when {
            state == HaLinkState.NOT_CONFIGURED -> {
                unlinkedBody()
                listOf(START)
            }
            details -> {
                detailsBody()
                if (state == HaLinkState.RELINK_NEEDED) listOf(UNLINK) else listOf(CHECK, UNLINK)
            }
            else -> {
                verdictBody(state)
                val main = when (state) {
                    HaLinkState.RELINK_NEEDED -> RELINK
                    HaLinkState.LINKED -> if (store.tiles.isEmpty()) PICK_TILES else EDIT_TILES
                    else -> CHECK
                }
                listOf(main, DETAILS)
            }
        }
        if (targets.keys.toList() != wanted) buildButtons(wanted)
        bindCommands(
            if (details || state == HaLinkState.NOT_CONFIGURED) {
                null
            } else {
                HaCommands.limit(activity.app.access.homeKeyServiceOn(), activity.app.access.homeIsOurs())
            },
        )
    }

    private fun bindCommands(limit: String?) {
        if (limit == null) {
            val focused = commands.hasFocus()
            commands.removeAllViews()
            access = null
            if (focused) targets.values.first().view.requestFocus()
        } else if (access == null) {
            commands.addView(value("Команды", limit), ui.size(Ui.MATCH, Ui.WRAP, top = 16))
            val button = ui.action("Открыть «Доступы»") { activity.show(Screen.ACCESS) }
            commands.addView(button.view, ui.size(Ui.WRAP, 72, left = LABEL_WIDTH, top = 12))
            access = button
        }
    }

    private fun unlinkedBody() {
        headline("Подключите умный дом")
        line("Три шага, все на телефоне:", top = 24)
        step(1, "Навести камеру на код с экрана")
        step(2, "Вписать адрес вашего Home Assistant")
        step(3, "Войти: логин и пароль Home Assistant")
        line("Телефон должен быть в той же сети Wi‑Fi, что и проектор.", ui.colors.fg2, top = 24)
        if (store.keyLeftOpen) {
            warning(
                "Отвязано только на проекторе. Ключ связи ещё действует: удалите устройство «Halo TV» " +
                    "в Home Assistant (нужен администратор).",
            )
        } else if (hub.closedNow) {
            saidClosed = true
            line("Отвязано. Ключ связи больше не действует. Устройство «Halo TV» можно удалить в Home Assistant.")
        }
    }

    private fun verdictBody(state: HaLinkState) {
        val diagnosis = store.diagnosis
        val problem = problem(state, diagnosis)
        when {
            problem != null -> {
                headline(problem.headline, R.drawable.ic_alert)
                line(problem.cause, top = 24)
                line("Что сделать: ${problem.todo}", weight = Weight.STRONG, top = 24)
            }
            // The channel has not answered yet: nothing is wrong so far.
            state == HaLinkState.NO_COMMANDS -> headline("Проверяю связь…")
            else -> {
                headline("Всё работает", R.drawable.ic_check)
                line("Проектор виден в Home Assistant под именем «Halo TV».", top = 24)
                val tiles = store.tiles.size
                line(
                    if (tiles == 0) {
                        "Дальше: выберите, чем управлять с главного экрана."
                    } else {
                        "На главном экране плиток: $tiles."
                    },
                    weight = Weight.STRONG,
                    top = 24,
                )
            }
        }
        diagnosis.warning?.let(::warning)
        diagnosis.adminWarning?.let(::warning)
    }

    private fun problem(state: HaLinkState, diagnosis: Diagnosis): HaProblem? = when (state) {
        HaLinkState.RELINK_NEEDED -> HaProblem.of(HaReason.DEVICE_DELETED)
        HaLinkState.UNREACHABLE -> HaProblem.of(
            diagnosis.sendError ?: HaReason.NO_ANSWER,
            store.offlineSinceMs?.let(::clock),
        )
        HaLinkState.NO_COMMANDS -> diagnosis.channelError?.let {
            HaProblem.of(if (it == HaReason.REMOTE_SIGN_IN_REFUSED) it else HaReason.CHANNEL_NOT_OPENED)
        }
        HaLinkState.LINKED, HaLinkState.NOT_CONFIGURED -> null
    }

    private fun detailsBody() {
        val diagnosis = store.diagnosis
        headline("Подробности")
        row("Адрес", store.address)
        row("Вход как", diagnosis.signedInAs ?: NONE)
        row(
            "Отправка",
            diagnosis.sentAtMs?.let { at -> listOfNotNull(clock(at), diagnosis.route?.text).joinToString(" · ") } ?: NONE,
        )
        val since = diagnosis.channelSinceMs
        val down = diagnosis.channelDownSinceMs
        row(
            "Канал команд",
            when {
                since != null -> "подключён с ${clock(since)}"
                down != null -> listOfNotNull("нет с ${clock(down)}", diagnosis.channelError?.text).joinToString(" · ")
                else -> NONE
            },
        )
        row("Команда", diagnosis.commandAtMs?.let { listOfNotNull(clock(it), diagnosis.command).joinToString(" · ") } ?: NONE)
        val error = diagnosis.error
        row("Ошибка", if (error == null) NONE else "${clock(diagnosis.errorAtMs!!)} · ${error.text}")
        line("Нужно тому, кто настраивает Home Assistant. BACK — назад.", ui.colors.fg2, top = 24)
    }

    private fun headline(text: String, icon: Int? = null) {
        val row = ui.row().apply {
            if (icon != null) addView(ui.icon(icon, 56))
            addView(
                ui.text(text, 40, weight = Weight.DISPLAY, lines = 2),
                ui.size(0, Ui.WRAP, left = if (icon == null) 0 else 20, weight = 1f),
            )
        }
        body.addView(row, ui.size(Ui.MATCH, Ui.WRAP))
    }

    private fun step(number: Int, text: String) {
        val circle = ui.text(number.toString(), 28, weight = Weight.STRONG).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(ui.px(4), ui.colors.accent)
            }
        }
        val row = ui.row().apply {
            addView(circle, ui.size(56, 56))
            addView(ui.text(text, 28, weight = Weight.STRONG), ui.size(Ui.WRAP, Ui.WRAP, left = 24))
        }
        body.addView(row, ui.size(Ui.MATCH, Ui.WRAP, top = 16))
    }

    private fun line(text: String, color: Int = ui.colors.fg1, weight: Weight = Weight.MEDIUM, top: Int = 16) {
        body.addView(ui.text(text, 28, color, weight, lines = 3), ui.size(Ui.MATCH, Ui.WRAP, top = top))
    }

    private fun warning(text: String) {
        val row = ui.row().apply {
            addView(ui.icon(R.drawable.ic_alert, 32, ui.colors.warn))
            addView(ui.text(text, 28, ui.colors.warn, lines = 3), ui.size(0, Ui.WRAP, left = 16, weight = 1f))
        }
        body.addView(row, ui.size(Ui.MATCH, Ui.WRAP, top = 24))
    }

    private fun row(label: String, text: String) {
        body.addView(value(label, text), ui.size(Ui.MATCH, Ui.WRAP, top = 16))
    }

    private fun value(label: String, text: String): View = ui.row().apply {
        addView(ui.text(label, 28, ui.colors.fg2), ui.size(LABEL_WIDTH, Ui.WRAP))
        addView(ui.text(text, 28, lines = 3), ui.size(0, Ui.WRAP, weight = 1f))
    }

    private fun buildButtons(wanted: List<String>) {
        val focused = buttons.hasFocus()
        disarm()
        buttons.removeAllViews()
        targets.clear()
        for (id in wanted) {
            val button = when (id) {
                START -> ui.action("Начать", primary = true) { openSetup() }
                RELINK -> ui.action("Привязать заново", primary = true) { openSetup() }
                PICK_TILES -> ui.action("Выбрать плитки", primary = true) { openSetup() }
                EDIT_TILES -> ui.action("Изменить плитки", primary = true) { openSetup() }
                CHECK -> ui.action("Проверить сейчас", primary = true) {
                    if (!hub.unlinking && !hub.checking) hub.checkAfresh()
                }
                DETAILS -> ui.action("Подробности") { activity.show(Screen.SETTINGS_HA_DETAILS) }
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

    private fun openSetup() {
        if (!hub.unlinking) activity.openHaSetup()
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
        hub.unlink(activity::closeHaDetails)
        bind()
    }

    private fun disarm() {
        view.removeCallbacks(disarmLater)
        armed = armed.onFocusLost()
        targets[UNLINK]?.set(UNLINK_LABEL, null)
    }

    private companion object {
        const val START = "start"
        const val RELINK = "relink"
        const val PICK_TILES = "pick_tiles"
        const val EDIT_TILES = "edit_tiles"
        const val CHECK = "check"
        const val DETAILS = "details"
        const val ACCESS = "access"
        const val LABEL_WIDTH = 280
        const val UNLINK = "unlink"
        const val UNLINK_LABEL = "Отвязать"
        const val NONE = "не было"
    }
}

/**
 * S4a-QR: the phone does the rest, from the address to HA's sign-in and on to the tiles. A linked projector comes here
 * for the tiles alone. The server lives from here until BACK, HOME or the screensaver; the search for HA on the network
 * ends with the link.
 */
class HaSetupPage(private val activity: MainActivity, private val ui: Ui) : Page() {
    private val store = activity.app.haStore
    private val hub = activity.app.ha
    private val random = SecureRandom()

    /** A link that needs renewing goes through linking. */
    private val tilesVisit = store.linked && store.state != HaLinkState.RELINK_NEEDED
    private var session: HaSetupSession? = null
    private var server: SetupServer? = null
    private var found: String? = null
    private val discovery = HaDiscovery(activity) {
        found = it
        session?.found = it
    }
    private var shown: Shown? = null

    override val view: FrameLayout = ui.titled(if (tilesVisit) TILES_TITLE else "Home Assistant")
    private val title = view.getChildAt(0) as TextView
    private val steps = ui.row()
    private val pairing = ui.row()
    private val qr = ImageView(ui.context)
    private val text = ui.column()
    private val cards = ui.column()
    private val awake = KeepAwake(view)
    private var openedAtMs = 0L
    private var hinted = false

    /** What the screen follows the phone by. */
    private data class Shown(val phase: HaSetupPhase, val contacted: Boolean, val failed: Boolean, val code: String)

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
        qr.setBackgroundColor(Color.WHITE)
        qr.contentDescription = "QR-код с адресом страницы для телефона"
        pairing.gravity = Gravity.TOP
        pairing.addView(qr, ui.size(416, 416))
        // The heading changes by itself: TalkBack reads it when it does.
        text.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        pairing.addView(text, ui.size(1200, Ui.WRAP, left = 64))
        view.addView(steps, ui.at(96, 154, 1728, Ui.WRAP))
        view.addView(pairing, ui.at(96, 250, 1728, 416))
        view.addView(cards, ui.at(96, 720, 1200, Ui.WRAP))
        start()
    }

    override fun focus(spot: Spot?) {
        if (!text.requestFocus()) cards.requestFocus()
    }

    override fun dispose() {
        view.removeCallbacks(follow)
        awake.release()
        session?.close()
        server?.stop()
        server = null
        discovery.stop()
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
                    chosen = store.tiles,
                    linked = tilesVisit,
                ).also { session = it }
            }
            if (bound != null) server = next
        }
        if (server == null) {
            steps.visibility = View.GONE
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
        steps.visibility = View.VISIBLE
        pairing.visibility = View.VISIBLE
        openedAtMs = System.currentTimeMillis()
        hinted = false
        if (!tilesVisit) discovery.start()
        view.removeCallbacks(follow)
        follow.run()
    }

    /** One step on the screen at a time: which one, what to do, on which device (ux-design §11). */
    private fun draw(session: HaSetupSession) {
        val next = Shown(session.phase, session.contacted, session.failed, session.code)
        if (next == shown || next.phase == HaSetupPhase.CLOSED) return
        val codeChanged = next.code != shown?.code
        shown = next
        // The phone is here: the hint about reaching the page is past.
        if (next.contacted) cards.removeAllViews()
        if (codeChanged) {
            qr.showQr("${session.origin}/${next.code}")
            awake.hold()
        }
        val tiles = tilesVisit || next.phase >= HaSetupPhase.READING
        if (tiles) title.text = TILES_TITLE
        val step = when (next.phase) {
            HaSetupPhase.WAITING, HaSetupPhase.CHECKING -> if (next.contacted && !next.failed) 1 else 0
            HaSetupPhase.SIGNING_IN, HaSetupPhase.LINKING -> 2
            HaSetupPhase.LINKED -> when {
                !tiles -> LINK_STEPS.size
                next.contacted -> 1
                else -> 0
            }
            HaSetupPhase.READING, HaSetupPhase.PICKING -> 1
            HaSetupPhase.SAVING -> 2
            HaSetupPhase.SAVED, HaSetupPhase.CLOSED -> TILE_STEPS.size
        }
        drawSteps(if (tiles) TILE_STEPS else LINK_STEPS, step)
        val hideCode = when (next.phase) {
            HaSetupPhase.LINKING, HaSetupPhase.SAVING, HaSetupPhase.SAVED -> true
            HaSetupPhase.LINKED -> !tiles
            else -> false
        }
        qr.visibility = if (hideCode) View.GONE else View.VISIBLE
        (text.layoutParams as LinearLayout.LayoutParams).leftMargin = if (qr.visibility == View.GONE) 0 else ui.px(64)
        text.removeAllViews()
        val again = "Закрыли страницу? Наведите камеру на код ещё раз."
        val typed = "Не открывается? Наберите в браузере телефона: " +
            "${session.origin.removePrefix("http://")}/${next.code} · BACK — отмена"
        when (next.phase) {
            HaSetupPhase.WAITING, HaSetupPhase.CHECKING -> when {
                next.failed -> say(
                    "Не получилось подключиться",
                    "Что случилось — написано на телефоне.",
                    "Что сделать: на телефоне нажмите «Попробовать снова». Страницы нет — наведите камеру на этот новый код.",
                )
                next.contacted -> say("Впишите адрес на телефоне", "Потом телефон откроет вход в Home Assistant.", again)
                else -> say(
                    "Наведите камеру телефона на код",
                    "Откроется страница. Дальше всё на телефоне — пульт пока не нужен.",
                    typed,
                )
            }
            HaSetupPhase.SIGNING_IN -> say(
                "Войдите на телефоне",
                "Логин и пароль — те же, что для Home Assistant. Проектор подключится сам.",
                again,
            )
            HaSetupPhase.LINKING -> say("Подождите: проектор подключается", "Ничего нажимать не нужно.")
            HaSetupPhase.LINKED -> when {
                !tiles -> {
                    say("Готово: проектор подключён", "Нажмите OK на пульте — или сначала выберите плитки на телефоне.")
                    button("Готово", R.drawable.ic_check) { activity.leaveSetup() }
                }
                next.contacted -> say("Продолжайте на телефоне", "Там список устройств для плиток.", again)
                else -> say(
                    "Наведите камеру телефона на код",
                    "Потом на телефоне: отметить устройства и нажать «Сохранить».",
                    typed,
                )
            }
            HaSetupPhase.READING, HaSetupPhase.PICKING ->
                say("Отметьте устройства на телефоне", "Потом нажмите там «Сохранить на проектор».", again)
            HaSetupPhase.SAVING -> say("Подождите: проектор сохраняет плитки", "Ничего нажимать не нужно.")
            HaSetupPhase.SAVED -> {
                awake.release()
                val count = session.chosen.size
                say(
                    "Сохранено плиток: $count",
                    if (count == 0) "Плиток на главном экране больше нет." else "Они на главном экране, в левой колонке.",
                )
                button("Показать", R.drawable.ic_check) { activity.showTiles() }
            }
            HaSetupPhase.CLOSED -> Unit
        }
    }

    private fun button(label: String, icon: Int, action: () -> Unit) {
        val button = ui.action(label, icon, primary = true) { action() }
        text.addView(button.view, ui.size(Ui.WRAP, 72, top = 32))
        button.view.requestFocus()
    }

    private fun drawSteps(names: List<String>, current: Int) {
        steps.removeAllViews()
        names.forEachIndexed { index, name ->
            val here = index == current
            val label = ui.text(
                if (index < current) "✓ $name" else "${index + 1}. $name",
                24,
                if (here) ui.colors.fg1 else ui.colors.fg2,
                if (here) Weight.STRONG else Weight.MEDIUM,
            )
            val item = ui.column().apply {
                addView(label)
                // The current step is underlined as well as bright: not by colour alone.
                addView(
                    View(ui.context).apply { setBackgroundColor(if (here) ui.colors.accent else Color.TRANSPARENT) },
                    ui.size(Ui.MATCH, 4, top = 8),
                )
            }
            steps.addView(item, ui.size(Ui.WRAP, Ui.WRAP, left = if (index == 0) 0 else 48))
        }
    }

    private fun say(heading: String, line: String, small: String? = null) {
        text.addView(ui.text(heading, 40, weight = Weight.DISPLAY, lines = 2), ui.size(Ui.MATCH, Ui.WRAP))
        text.addView(ui.text(line, 28, lines = 3), ui.size(Ui.MATCH, Ui.WRAP, top = 24))
        if (small != null) text.addView(ui.text(small, 24, ui.colors.fg2, lines = 3), ui.size(Ui.MATCH, Ui.WRAP, top = 24))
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
        draw(session)
        when (session.phase) {
            HaSetupPhase.CHECKING -> hub.reach(value.value) { ok ->
                reply(session.reached(ok))
                draw(session)
            }
            HaSetupPhase.LINKING -> hub.link(session.base!!, session.origin, value, { session.phase != HaSetupPhase.CLOSED }) {
                reply(session.linked(it))
                if (session.phase == HaSetupPhase.CLOSED) return@link
                draw(session)
                // The server stays: the phone goes on to the tiles.
                if (it == null) discovery.stop()
            }
            HaSetupPhase.READING -> hub.entities {
                reply(session.listed(it))
                draw(session)
            }
            // A screen closed in between is CLOSED by now and saves nothing.
            HaSetupPhase.SAVING -> {
                reply(session.saved(hub.saveTiles(session.chosen)))
                draw(session)
            }
            else -> reply(PhonePage.expired())
        }
    }

    private companion object {
        val LINK_STEPS = listOf("Камера", "Адрес", "Вход")
        val TILE_STEPS = listOf("Камера", "Выбор", "Сохранение")
        const val TILES_TITLE = "Плитки Home Assistant"
        const val FOLLOW_MS = 1_000L
        const val HINT_AFTER_MS = 60_000L
    }
}
