package dev.xgimitv.home.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.screensaver.Place
import dev.xgimitv.home.R
import dev.xgimitv.home.core.setup.CheckResult
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PhonePage
import dev.xgimitv.home.core.setup.Secret
import dev.xgimitv.home.core.setup.SetupCode
import dev.xgimitv.home.core.setup.SetupMode
import dev.xgimitv.home.core.setup.SetupPhase
import dev.xgimitv.home.core.setup.SetupSession
import dev.xgimitv.home.core.shelf.FeedKind
import dev.xgimitv.home.core.text.RuText
import dev.xgimitv.home.core.window.WindowOwn
import dev.xgimitv.home.data.SetupServer
import java.security.SecureRandom

/**
 * S12: text from a phone, through a page this screen serves, or from the ordinary field under it. The server lives
 * from here to BACK, HOME, the screensaver or an accepted value, whichever comes first.
 */
class SetupPage(private val activity: MainActivity, private val ui: Ui, private val mode: SetupMode) : Page() {
    private val shelf = activity.app.shelf
    private val random = SecureRandom()
    private val session = SetupSession(
        mode,
        System.currentTimeMillis(),
        prefill = if (mode == SetupMode.WINDOW_SEARCH) activity.app.store.windowQuery else "",
    ) { SetupCode.generate(random) }
    private var server: SetupServer? = null
    private var host: String? = null
    private var port = 0
    private var shownCode = ""
    private var channelCount = 0
    private var place: Place? = null

    override val view: FrameLayout = ui.titled(
        when (mode) {
            SetupMode.KEY -> "Ключ TMDB"
            SetupMode.PLAYLIST -> "Свой плейлист"
            SetupMode.SEARCH -> "Поиск в RTVE"
            SetupMode.PLACE -> "Место для погоды"
            SetupMode.WINDOW_VIEW -> "Свой вид"
            SetupMode.WINDOW_SEARCH -> "Поиск на YouTube"
        },
    )
    private val header = ui.headerRight(view)
    private val pairing = ui.row()
    private val qr = ImageView(ui.context)
    private val address = ui.text("", 28, ui.colors.fg1)
    private val entry = ui.row()
    private val field = EditText(ui.context)

    /** The second line of an own view: its name, beside the button. */
    private val nameRow = if (mode == SetupMode.WINDOW_VIEW) ui.row() else null
    private val nameField = nameRow?.let { EditText(ui.context) }
    private val check = ui.action(
        when (mode) {
            SetupMode.WINDOW_VIEW -> "Добавить"
            SetupMode.WINDOW_SEARCH -> "Сохранить"
            else -> "Проверить"
        },
    ) { submit() }
    private val cards = ui.column()
    private val hintLater = Runnable { if (session.showHint(System.currentTimeMillis())) hint() }

    init {
        buildPairing()
        buildEntry()
        view.addView(pairing, ui.at(96, 150, 1728, 416))
        view.addView(entry, ui.at(96, 606, 1728, 80))
        nameRow?.let { view.addView(it, ui.at(96, 702, 1728, 80)) }
        view.addView(cards, ui.at(96, if (nameRow == null) 726 else 822, 1200, Ui.WRAP))
        start()
    }

    override fun focus(spot: Spot?) {
        field.requestFocus()
    }

    override fun onKey(code: Int): Boolean {
        // RIGHT at the end of the text goes to the button; inside the text it moves the cursor.
        val last = nameField ?: field
        if (code == KeyEvent.KEYCODE_DPAD_RIGHT && last.isFocused && last.selectionEnd == last.length()) {
            check.view.requestFocus()
            return true
        }
        return false
    }

    override fun dispose() {
        view.removeCallbacks(hintLater)
        session.close()
        server?.stop()
        server = null
    }

    // ---- layout ----

    private fun buildPairing() {
        pairing.removeAllViews()
        // Dark on a light plate in every theme: a camera has to read it off the wall.
        qr.setBackgroundColor(Color.WHITE)
        qr.contentDescription = "QR-код с адресом страницы для телефона"
        pairing.addView(qr, ui.size(416, 416))
        val write = when (mode) {
            SetupMode.KEY -> "Вставьте ключ"
            SetupMode.PLAYLIST -> "Вставьте адрес"
            SetupMode.SEARCH -> "Введите название"
            SetupMode.PLACE -> "Вставьте координаты"
            SetupMode.WINDOW_VIEW -> "Вставьте ссылку и название"
            SetupMode.WINDOW_SEARCH -> "Напишите запрос"
        }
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
                    ui.text("2. $write на телефоне и нажмите «${PhonePage.button(mode)}»", 32, weight = Weight.STRONG),
                    ui.size(Ui.WRAP, Ui.WRAP, top = 32),
                )
                addView(ui.text("Телефон и проектор — в одной сети Wi‑Fi", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 12))
                if (mode == SetupMode.PLACE) {
                    addView(
                        ui.text("Координаты уходят только в Open-Meteo, чтобы узнать погоду", 24, ui.colors.fg2),
                        ui.size(Ui.WRAP, Ui.WRAP, top = 12),
                    )
                }
            },
            ui.size(Ui.WRAP, Ui.WRAP, left = 48),
        )
    }

    private fun buildEntry() {
        val hint = when (mode) {
            SetupMode.KEY -> "Или вставьте ключ здесь"
            SetupMode.PLAYLIST -> "Или введите адрес списка здесь"
            SetupMode.SEARCH -> "Или введите название здесь"
            SetupMode.PLACE -> "Или введите координаты здесь"
            SetupMode.WINDOW_VIEW -> "Или вставьте ссылку здесь"
            SetupMode.WINDOW_SEARCH -> "Или напишите запрос здесь"
        }
        val uri = mode == SetupMode.PLAYLIST || mode == SetupMode.WINDOW_VIEW
        input(field, hint, uri, last = nameField == null)
        entry.addView(field, ui.size(1200, 80))
        val name = nameField
        if (name != null) {
            input(name, "Название", uri = false, last = true)
            nameRow!!.addView(name, ui.size(1200, 80))
        }
        (nameRow ?: entry).addView(check.view, ui.size(Ui.WRAP, 72, left = 16))
        if (mode == SetupMode.WINDOW_SEARCH) {
            field.setText(activity.app.store.windowQuery)
            field.setSelection(field.length())
        }
    }

    /** One text field of the screen; Done in the [last] one submits, in one before it goes on. */
    private fun input(box: EditText, hint: String, uri: Boolean, last: Boolean) {
        box.apply {
            this.hint = hint
            setTextColor(ui.colors.fg1)
            setHintTextColor(ui.colors.fg2)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(32).toFloat())
            background = ui.rounded(ui.colors.surface1, 20)
            setPadding(ui.px(32), 0, ui.px(32), 0)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                if (uri) InputType.TYPE_TEXT_VARIATION_URI else 0
            val done = if (last) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
            imeOptions = done or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            // Nothing the launcher's autofill or the system should keep.
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) {
                    hideKeyboard(box)
                    submit()
                }
                action == EditorInfo.IME_ACTION_DONE
            }
        }
        FocusStyle.apply(ui, box, 20, scale = false)
    }

    private fun hideKeyboard(box: EditText) {
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(box.windowToken, 0)
    }

    // ---- server ----

    /** Starts the server on the home network, or says there is none; the field works either way. */
    private fun start() {
        cards.removeAllViews()
        val lan = activity.app.network.lanAddress()
        if (lan != null) {
            val next = SetupServer(session, ::fromPhone)
            val bound = next.start(lan)
            if (bound != null) {
                server = next
                host = lan.hostAddress
                port = bound
            }
        }
        if (server == null) {
            header.text = ""
            pairing.visibility = View.GONE
            val retry = ui.action("Обновить") {
                start()
                field.requestFocus()
            }
            val needs = if (mode == SetupMode.KEY) "а ключу — проверка в TMDB" else "а проектору — интернет"
            cards.addView(
                ui.notice("Нет сети", "Подключите проектор к Wi‑Fi: телефону нужна та же сеть, $needs.", R.drawable.ic_cloud_off, retry),
                ui.size(Ui.MATCH, Ui.WRAP),
            )
            return
        }
        pairing.visibility = View.VISIBLE
        header.text = WAITING
        drawCode()
        view.removeCallbacks(hintLater)
        view.postDelayed(hintLater, HINT_AFTER_MS)
    }

    private fun drawCode() {
        val shown = session.address(host, port) ?: return
        if (shownCode == session.code && address.text == shown) return
        shownCode = session.code
        address.text = shown
        val matrix = QRCodeWriter().encode(
            "http://$shown",
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
        )
        val width = matrix.width
        val pixels = IntArray(width * matrix.height) { if (matrix.get(it % width, it / width)) Color.BLACK else Color.WHITE }
        val bitmap = Bitmap.createBitmap(pixels, width, matrix.height, Bitmap.Config.RGB_565)
        // One pixel per module, scaled up without smoothing.
        qr.setImageDrawable(BitmapDrawable(ui.context.resources, bitmap).apply { isFilterBitmap = false })
        qr.scaleType = ImageView.ScaleType.FIT_XY
    }

    private fun hint() {
        val what = when (mode) {
            SetupMode.KEY -> "вставьте ключ"
            SetupMode.PLAYLIST -> "введите адрес"
            SetupMode.SEARCH -> "введите название"
            SetupMode.PLACE -> "введите координаты"
            SetupMode.WINDOW_VIEW -> "вставьте ссылку"
            SetupMode.WINDOW_SEARCH -> "напишите запрос"
        }
        cards.removeAllViews()
        cards.addView(
            ui.notice("Телефон не открывает страницу?", "Та же сеть Wi‑Fi (не гостевая), VPN выключен. Или $what прямо здесь."),
            ui.size(Ui.MATCH, Ui.WRAP),
        )
    }

    // ---- submissions ----

    private fun submit() {
        val value = session.submitFromTv(field.text.toString(), nameField?.text?.toString().orEmpty()) ?: return
        // What «Окно» refuses stays in the fields; a key or an address is not left on the wall.
        if (mode != SetupMode.WINDOW_VIEW && mode != SetupMode.WINDOW_SEARCH) field.setText("")
        run(value) { }
    }

    private fun fromPhone(value: Secret, reply: (PageResponse) -> Unit) {
        if (session.phase == SetupPhase.CHECKING) run(value, reply) else reply(PhonePage.expired())
    }

    private fun checking() {
        cards.removeAllViews()
        header.text = "проверяю"
        qr.alpha = 0.3f
        check.view.isEnabled = false
        check.view.alpha = 0.5f
    }

    private fun run(value: Secret, reply: (PageResponse) -> Unit) {
        view.removeCallbacks(hintLater)
        checking()
        when (mode) {
            SetupMode.KEY -> shelf.checkKey(value) { result ->
                reply(session.finish(result))
                if (session.phase == SetupPhase.ACCEPTED) {
                    shelf.saveKey(value)
                    activity.refreshShelf(FeedKind.TMDB, force = true)
                }
                answered(result)
            }
            SetupMode.PLAYLIST -> shelf.checkPlaylist(value) { checked ->
                channelCount = checked.channels
                reply(session.finish(checked.result, checked.channels))
                // Left during the check: what was written beside the source's file goes.
                if (session.phase == SetupPhase.ACCEPTED) shelf.saveOwnPlaylist(value, checked) else checked.staged?.delete()
                answered(checked.result)
            }
            SetupMode.SEARCH -> {
                reply(session.finish(CheckResult.ACCEPTED))
                // After the answer is on its way: the screen closes and the server with it.
                view.post { activity.searchEntered(value.value) }
            }
            SetupMode.PLACE -> {
                // Checked here: nothing is asked of the network.
                val entered = Place.parse(value.value)
                if (entered != null) {
                    place = entered
                    activity.app.saver.change { it.copy(weatherPlace = entered) }
                }
                val result = if (entered == null) CheckResult.REJECTED else CheckResult.ACCEPTED
                reply(session.finish(result))
                answered(result)
            }
            SetupMode.WINDOW_VIEW -> {
                val store = activity.app.store
                val own = store.windowOwn
                val name = session.name
                when (val checked = WindowOwn.check(value.value, name, activity.app.windowList.shown, store.windowHidden, own)) {
                    is WindowOwn.Checked.Added -> {
                        store.windowOwn = own + checked.view
                        accepted(reply, WindowOwn.view(checked.view).id)
                    }
                    is WindowOwn.Checked.Refused -> {
                        // What the phone sent is shown on the TV too, the cursor at its end: RIGHT reaches the button.
                        field.setText(value.value)
                        field.setSelection(field.length())
                        nameField?.setText(name)
                        nameField?.run { setSelection(length()) }
                        refused(reply, checked.text)
                    }
                }
            }
            SetupMode.WINDOW_SEARCH -> {
                val entered = WindowOwn.query(value.value)
                if (entered != null) {
                    activity.app.store.windowQuery = entered
                    accepted(reply, WindowPage.SEARCH)
                } else {
                    field.setText(value.value)
                    field.setSelection(field.length())
                    val twoLines = value.value.trim().any(Char::isISOControl)
                    refused(reply, if (twoLines) "Запрос — в одну строку" else "Запрос — до ${WindowOwn.MAX_QUERY} знаков")
                }
            }
        }
    }

    /** The screen closes, and its server with it, once the answer is on its way; «Окно» focuses [id]. */
    private fun accepted(reply: (PageResponse) -> Unit, id: String) {
        reply(session.finish(CheckResult.ACCEPTED))
        view.post { activity.windowEntered(id) }
    }

    private fun refused(reply: (PageResponse) -> Unit, problem: String) {
        reply(session.refuse(problem))
        answered(CheckResult.REJECTED, problem)
    }

    /** [problem] is the reason in words, when the check gives one. */
    private fun answered(result: CheckResult, problem: String? = null) {
        // The screen may have been left while the check ran.
        if (session.phase == SetupPhase.CLOSED) return
        qr.alpha = 1f
        check.view.isEnabled = true
        check.view.alpha = 1f
        cards.removeAllViews()
        when (result) {
            CheckResult.ACCEPTED -> {
                // Nothing listens after an accepted value; a phone's answer is still finished.
                server?.stop()
                server = null
                header.text = "принят"
                pairing.visibility = View.GONE
                entry.visibility = View.GONE
                val done = ui.action("Готово", R.drawable.ic_check, primary = true) { activity.leaveSetup() }
                val (title, line) = when (mode) {
                    SetupMode.KEY -> "Ключ принят" to "Тренды загружаются."
                    SetupMode.PLACE -> "Место сохранено" to "${place?.text}. Погода появится на заставке."
                    else -> "Найдено ${RuText.count(channelCount, "канал", "канала", "каналов")}" to "Список включён."
                }
                cards.addView(ui.notice(title, line, R.drawable.ic_check, done), ui.size(Ui.MATCH, Ui.WRAP))
                done.view.requestFocus()
                return
            }
            CheckResult.REJECTED -> {
                val title = problem ?: when (mode) {
                    SetupMode.KEY -> "TMDB не принял этот ключ"
                    SetupMode.PLACE -> "Это не координаты"
                    else -> "По этому адресу нет списка каналов"
                }
                val example = if (mode == SetupMode.PLACE) "Нужны два числа, например 55.75, 37.62. " else ""
                cards.addView(
                    ui.notice(title, if (server != null) "${example}Отправьте ещё раз: код на экране новый." else null, R.drawable.ic_alert),
                    ui.size(Ui.MATCH, Ui.WRAP),
                )
            }
            CheckResult.UNCHECKED -> {
                val title = if (mode == SetupMode.KEY) "Не удалось проверить: TMDB не отвечает" else "Не удалось проверить: адрес не отвечает"
                val line = if (mode == SetupMode.KEY) "Ключ не сохранён." else "Список не сохранён."
                val retry = ui.action("Повторить") {
                    session.retry()?.let { value -> run(value) { } }
                }
                cards.addView(ui.notice(title, line, R.drawable.ic_cloud_off, retry), ui.size(Ui.MATCH, Ui.WRAP))
            }
        }
        header.text = if (server != null) WAITING else ""
        drawCode()
        if (view.findFocus() == null) field.requestFocus()
    }

    private companion object {
        const val WAITING = "жду телефон"
        const val HINT_AFTER_MS = 60_000L
    }
}
