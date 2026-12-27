package dev.xgimitv.home.ui

import android.graphics.Color
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.xgimitv.home.MainActivity
import dev.xgimitv.home.R
import dev.xgimitv.home.core.home.Screen
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.screensaver.Brightness
import dev.xgimitv.home.core.screensaver.ClipState
import dev.xgimitv.home.core.screensaver.ClockMode
import dev.xgimitv.home.core.screensaver.DayPart
import dev.xgimitv.home.core.screensaver.NetworkSwitches
import dev.xgimitv.home.core.screensaver.OffPath
import dev.xgimitv.home.core.screensaver.SaverFacts
import dev.xgimitv.home.core.screensaver.SaverHost
import dev.xgimitv.home.core.screensaver.SaverStatus
import dev.xgimitv.home.core.screensaver.SceneContext
import dev.xgimitv.home.core.screensaver.SceneId
import dev.xgimitv.home.core.screensaver.SceneRouter
import dev.xgimitv.home.core.screensaver.ScreenOffMode
import dev.xgimitv.home.core.screensaver.ScreensaverSettings
import dev.xgimitv.home.core.screensaver.SettingsCodec
import dev.xgimitv.home.core.system.AccessId
import dev.xgimitv.home.core.system.SystemScreen
import java.time.ZoneId
import java.util.Date
import kotlin.math.roundToInt

/**
 * «Заставка» and the pages under it (ZS1, ZS3-ZS8): rows with a value, and at the right a panel that says what the
 * focused row does. Every change applies at once; the rows never move.
 */
class SaverPage(private val activity: MainActivity, private val ui: Ui, private val screen: Screen) : Page() {
    /** [step] is LEFT and RIGHT; [on] draws the check of a switch; [preview] is the «Показать» button beside the row. */
    private class Item(
        val id: String,
        val label: String,
        val value: () -> String,
        val help: () -> String,
        val ok: (() -> Unit)? = null,
        val step: ((Int) -> Unit)? = null,
        val on: (() -> Boolean)? = null,
        val enabled: () -> Boolean = { true },
        val position: () -> String? = { null },
        val preview: (() -> Unit)? = null,
        val sample: (() -> Int)? = null,
        val chevron: Boolean = false,
    )

    private class RowView(val view: LinearLayout, val label: TextView, val check: ImageView, val value: TextView)

    private val saver = activity.app.saver
    private var settings: ScreensaverSettings = saver.settings()
    private var facts: SaverFacts = saver.facts()
    private var focused: Item? = null

    override val view: FrameLayout = ui.titled(title())

    private val stateLine = ui.text("", 24, ui.colors.fg2, lines = 2)
    private val help = ui.text("", 28, ui.colors.fg2, weight = Weight.BODY, lines = 18)
    private val sample = ui.text("21:40", 96, weight = Weight.DISPLAY, lineHeight = 1.2f).apply {
        gravity = Gravity.CENTER
        setBackgroundColor(Color.BLACK)
        visibility = View.GONE
    }
    private val items: List<Item> = items()
    private val rows = LinkedHashMap<String, RowView>()

    /** The rows and, after each, its «Показать» button. */
    private val targets = LinkedHashMap<String, View>()
    private val list = ui.column()
    private val scroller = ui.scroller(list)

    init {
        for (item in items) list.addView(line(item), ui.size(ROW_WIDTH, 80, top = if (list.childCount == 0) 0 else 8))
        if (screen == Screen.SAVER_SCENE) {
            list.addView(ui.text("Музыка показывается сама, когда играет", 24, ui.colors.fg2), ui.size(Ui.WRAP, Ui.WRAP, top = 24))
        }
        view.addView(stateLine, ui.at(96, 132, 1600, Ui.WRAP))
        view.addView(scroller, ui.at(64, 166, 1136, 914))
        view.addView(
            ui.column().apply {
                addView(help, ui.size(Ui.MATCH, Ui.WRAP))
                addView(sample, ui.size(Ui.MATCH, 200, top = 32))
            },
            ui.at(1216, 198, 608, Ui.WRAP),
        )
        bind()
    }

    override fun read(): Spot = targets.focusedSpot(scroller)

    override fun focus(spot: Spot?) = restore(scroller, spot?.let(targets::viewAt) ?: targets.values.first(), spot)

    override fun tick() = bind()

    /** Reads the state again, also after a system screen changed it. */
    fun bind() {
        settings = saver.settings()
        facts = saver.facts()
        stateLine.text = if (screen == Screen.SAVER) SaverHost.stateLine(facts) else ""
        for (item in items) {
            val row = rows.getValue(item.id)
            val enabled = item.enabled()
            val value = item.value()
            val shown = if (item.step != null && item.on == null) "◀  $value  ▶" else value
            row.value.text = shown
            row.label.setTextColor(if (enabled) ui.colors.fg1 else ui.colors.fg2)
            row.check.visibility = if (item.on?.invoke() == true) View.VISIBLE else View.GONE
            row.view.contentDescription =
                listOfNotNull(item.label, value, item.position(), "недоступно".takeUnless { enabled }).joinToString(", ")
        }
        explain()
    }

    private fun explain() {
        val item = focused ?: return
        help.text = item.help()
        val cap = item.sample?.invoke()
        sample.visibility = if (cap == null) View.GONE else View.VISIBLE
        if (cap != null) sample.setTextColor(Brightness.dim(ui.colors.fg1, cap / 100f))
    }

    private fun line(item: Item): View {
        val label = ui.text(item.label, 32, weight = Weight.STRONG)
        val check = ui.icon(R.drawable.ic_check, 28, ui.colors.ok)
        val value = ui.text("", 28, ui.colors.fg2)
        val row = ui.row().apply {
            setPadding(ui.px(32), 0, ui.px(32), 0)
            background = ui.rounded(ui.colors.surface1, 20)
            addView(label, ui.size(0, Ui.WRAP, weight = 1f))
            addView(check)
            addView(value, ui.size(Ui.WRAP, Ui.WRAP, left = 12))
            if (item.chevron) addView(ui.icon(R.drawable.ic_chevron, 28, ui.colors.fg2), ui.size(28, 28, left = 16))
        }
        rows[item.id] = RowView(row, label, check, value)
        targets[item.id] = row
        FocusStyle.apply(ui, row, 20, scale = false) { hasFocus ->
            if (hasFocus) {
                focused = item
                explain()
            }
        }
        row.setOnClickListener { press(item) }
        val step = item.step
        if (step != null) {
            row.setOnKeyListener { _, code, event ->
                val delta = when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> -1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                    else -> return@setOnKeyListener false
                }
                if (event.action == KeyEvent.ACTION_DOWN && item.enabled()) {
                    step(delta)
                    bind()
                }
                true
            }
        }
        val preview = item.preview ?: return row
        return ui.row().apply {
            addView(row, ui.size(ROW_WIDTH - 248, 80))
            val show = ui.action("Показать") { preview() }.view
            targets["show:${item.id}"] = show
            addView(show, ui.size(232, 72, left = 16))
        }
    }

    private fun press(item: Item) {
        if (!item.enabled()) return
        item.ok?.invoke()
        bind()
    }

    // ---- row kinds ----

    private fun set(change: ScreensaverSettings.() -> ScreensaverSettings) {
        saver.change(change)
        settings = saver.settings()
    }

    private fun switch(id: String, label: String, get: () -> Boolean, put: (Boolean) -> Unit, help: () -> String) = Item(
        id = id,
        label = label,
        value = { if (get()) "Вкл" else "Выкл" },
        help = help,
        ok = { put(!get()) },
        step = { put(!get()) },
        on = get,
    )

    /** A switch whose value also says where the data comes from. */
    private fun Item.named(value: () -> String) = Item(id, label, value, help, ok = ok, step = step, on = on)

    /** LEFT and RIGHT go through [steps] without wrapping round. */
    private fun <T> stepper(
        id: String,
        label: String,
        steps: List<T>,
        get: () -> T,
        name: (T) -> String,
        put: (T) -> Unit,
        help: () -> String,
        enabled: () -> Boolean = { true },
        sample: (() -> Int)? = null,
    ) = Item(
        id = id,
        label = label,
        value = { name(get()) },
        help = help,
        step = { delta ->
            val next = (steps.indexOf(get()) + delta).coerceIn(steps.indices)
            if (steps[next] != get()) put(steps[next])
        },
        enabled = enabled,
        position = { "значение ${steps.indexOf(get()) + 1} из ${steps.size}" },
        sample = sample,
    )

    private fun link(id: String, label: String, to: Screen, value: () -> String, help: () -> String) =
        Item(id, label, value, help, ok = { activity.show(to) }, chevron = true)

    // ---- the pages ----

    private fun title(): String = when (screen) {
        Screen.SAVER_SCENE -> "Сцена"
        Screen.SAVER_LIGHT -> "Яркость и ночь"
        Screen.SAVER_TIME -> "Длительность"
        Screen.SAVER_MUSIC -> "Музыка"
        Screen.SAVER_OVERLAY -> "На экране"
        Screen.SAVER_NET -> "Интернет для заставки"
        else -> "Заставка"
    }

    private fun items(): List<Item> = when (screen) {
        Screen.SAVER_SCENE -> scenes()
        Screen.SAVER_LIGHT -> light()
        Screen.SAVER_TIME -> time()
        Screen.SAVER_MUSIC -> music()
        Screen.SAVER_OVERLAY -> overlay()
        Screen.SAVER_NET -> network()
        else -> main()
    }

    private fun main(): List<Item> {
        val everywhere = { SaverHost.status(facts) == SaverStatus.EVERYWHERE }
        val on = { everywhere() || facts.homeOnly }
        val rows = mutableListOf(
            Item(
                id = "enabled",
                label = "Заставка",
                value = { if (on()) "Вкл" else "Выкл" },
                help = {
                    if (everywhere()) {
                        "Выбрана в системе. OK открывает системный экран: выключается она там."
                    } else {
                        "Включает заставку на главном экране. Поверх приложений она в этом режиме не появляется."
                    }
                },
                ok = {
                    if (everywhere()) {
                        activity.openSaverAccess(AccessId.SCREENSAVER)
                    } else {
                        set { copy(homeOnly = !homeOnly) }
                    }
                },
                on = on,
            ),
            Item("now", "Показать сейчас", { "OK" }, { "Запускает заставку с этими настройками. Любая кнопка — выйти." }, ok = {
                activity.previewScreensaver()
            }),
            link("scene", "Сцена", Screen.SAVER_SCENE, { sceneName(settings.pinned) }) {
                "Авто выбирает по времени суток и тому, что вы смотрели."
            },
            link("light", "Яркость и ночь", Screen.SAVER_LIGHT, { "ночью ${settings.nightMax}%" }) {
                "Ночь: ${SettingsCodec.timeText(settings.schedule.nightStartMin)}-" +
                    "${SettingsCodec.timeText(settings.schedule.nightEndMin)}, потолок яркости днём и ночью."
            },
            link("time", "Длительность", Screen.SAVER_TIME, {
                if (settings.dayMinutes == null && settings.nightMinutes == null) {
                    "без ограничения"
                } else {
                    "${minutes(settings.dayMinutes)} / ${minutes(settings.nightMinutes)}"
                }
            }) { "Сколько идёт заставка днём и ночью. Пока она идёт, проектор не засыпает." },
            link("music", "Музыка", Screen.SAVER_MUSIC, { screenOffName(offMode()) }) {
                "Обложка и название того, что играет, и выключение экрана при музыке."
            },
            link("overlay", "На экране", Screen.SAVER_OVERLAY, { clockName(settings.clock) }) {
                "Часы, строка основания, карточки и сообщения."
            },
            link("net", "Интернет", Screen.SAVER_NET, { if (settings.network.master) "Вкл" else "Выкл" }) {
                "Что заставке можно брать из сети."
            },
        )
        // Only where the system has a screen to choose it; nothing here is a command to type (AC-3).
        if (activity.app.access.intent(SystemScreen.SCREENSAVER) != null && !everywhere()) {
            rows += Item(
                "everywhere",
                "Включить везде",
                { "OK" },
                { "Открывает системный экран: выберите там Halo TV, и заставка будет работать поверх любого приложения." },
                ok = { activity.openSaverAccess(AccessId.SCREENSAVER) },
            )
        }
        return rows
    }

    private fun scenes(): List<Item> {
        val nowMs = System.currentTimeMillis()
        val config = activity.app.files.config()
        val apps = activity.app.catalog.load()
        val labels = apps.mapValues { (pkg, app) -> config.renames[pkg] ?: app.label }
        val pick = saver.context(config, labels, nowMs)
        val ready = saver.clips.plan().ready
        return listOf(null, SceneId.SOFT_LIGHT, SceneId.STARS, SceneId.FIRE, SceneId.CONTEXT, SceneId.RAIN).map { scene ->
            val key = scene?.name?.lowercase() ?: "auto"
            val missing = {
                when {
                    scene != SceneId.CONTEXT -> null
                    !activity.app.store.suggestions -> "Предложения выключены"
                    pick?.title == null -> "нет картинки: ничего не смотрели за 6 ч"
                    else -> null
                }
            }
            val absent = (scene == SceneId.FIRE || scene == SceneId.SOFT_LIGHT) && scene !in ready
            // Without an address there is nothing to wait for.
            val unpublished = absent && saver.clips.clips.none { it.scene == scene && it.url != null }
            Item(
                id = key,
                label = sceneName(scene),
                value = {
                    listOfNotNull(
                        "●".takeIf { settings.pinned == scene },
                        "пока недоступно".takeIf { unpublished },
                        "ждёт загрузки".takeIf { absent && !unpublished },
                        "нет картинки".takeIf { missing() != null },
                    ).joinToString("  ")
                },
                help = {
                    missing() ?: if (scene == null) {
                        val plan = SceneRouter.route(
                            SceneContext(nowMs, ZoneId.systemDefault(), settings.copy(pinned = null), pick, ready = ready),
                        )
                        "Авто сейчас выберет: ${sceneName(plan.scene)} · ${plan.reason?.removePrefix("Авто · ").orEmpty()}\n\n" +
                            "Порядок: музыка, ночь, то, что вы смотрели, сцена времени суток."
                    } else if (unpublished) {
                        "Видео этой сцены пока нет: показывается цветной градиент. Когда играет музыка, показывается она."
                    } else {
                        "Всегда эта сцена. Когда играет музыка, показывается она." + when (scene) {
                            SceneId.SOFT_LIGHT -> "\n\n$SOFT_LIGHT_CREDIT"
                            SceneId.RAIN -> "\n\nКапли на стекле перед тем, что вы смотрели, а без такой картинки — перед ночным снимком."
                            else -> ""
                        }
                    }
                },
                ok = { set { copy(pinned = scene) } },
                enabled = { missing() == null },
                preview = { activity.previewScreensaver(scene = key) },
            )
        }
    }

    private fun light(): List<Item> {
        val day = { settings.dayMax }
        val night = { settings.nightMax }
        val evening = { "Вечером — 60% от дневного: сейчас ${(settings.dayMax * 0.6f).roundToInt()}%" }
        return listOf(
            stepper(
                "night_start", "Ночь начинается", ScreensaverSettings.NIGHT_START_STEPS,
                { settings.schedule.nightStartMin }, SettingsCodec::timeText,
                { set { copy(schedule = schedule.copy(nightStartMin = it)) } },
                { "Ночью: звёзды, часы и ночной потолок яркости." },
                sample = night,
            ),
            stepper(
                "night_end", "Ночь заканчивается", ScreensaverSettings.NIGHT_END_STEPS,
                { settings.schedule.nightEndMin }, SettingsCodec::timeText,
                { set { copy(schedule = schedule.copy(nightEndMin = it)) } },
                { "С этого времени начинается утро." },
                sample = night,
            ),
            stepper(
                "day_max", "Макс. яркость днём", ScreensaverSettings.DAY_MAX_STEPS,
                { settings.dayMax }, { "$it%" }, { set { copy(dayMax = it) } }, evening,
                sample = day,
            ),
            stepper(
                "night_max", "Макс. яркость ночью", ScreensaverSettings.NIGHT_MAX_STEPS,
                { settings.nightMax }, { "$it%" }, { set { copy(nightMax = it) } }, evening,
                sample = night,
            ),
            Item("see_day", "Посмотреть днём", { "OK" }, { "Заставка с дневным потолком." }, ok = {
                activity.previewScreensaver(part = DayPart.DAY)
            }, sample = day),
            Item("see_night", "Посмотреть ночью", { "OK" }, { "Заставка как ночью." }, ok = {
                activity.previewScreensaver(part = DayPart.NIGHT)
            }, sample = night),
        )
    }

    private fun time(): List<Item> {
        fun duration(id: String, label: String, get: () -> Int?, put: (Int?) -> Unit) = stepper(
            id, label, ScreensaverSettings.DURATION_STEPS, get,
            { minutes -> minutes?.let { "$it мин" } ?: "Без ограничения" },
            put,
            {
                val limit = get()
                val end = if (limit == null) {
                    "Заставка идёт, пока вы не нажмёте кнопку: проектор не засыпает и светит, расходуя ресурс лампы."
                } else {
                    "Через $limit мин заставка гаснет сама; дальше действуют настройки сна системы."
                }
                "$end\n\nПока играет музыка, ограничения нет. Таймер возвращается через 2 мин после паузы."
            },
        )
        return listOf(
            duration("day_minutes", "Длительность днём", { settings.dayMinutes }) { set { copy(dayMinutes = it) } },
            duration("night_minutes", "Длительность ночью", { settings.nightMinutes }) { set { copy(nightMinutes = it) } },
        )
    }

    /** «Выключать сам» exists only with a one-step way to turn the display off; without it the setting asks. */
    private fun offMode(): ScreenOffMode =
        if (settings.screenOff == ScreenOffMode.AUTO && saver.displayOff.path() != OffPath.DIRECT) {
            ScreenOffMode.ASK
        } else {
            settings.screenOff
        }

    private fun music(): List<Item> {
        val path = saver.displayOff.path()
        val modes = listOfNotNull(ScreenOffMode.ASK, ScreenOffMode.AUTO.takeIf { path == OffPath.DIRECT }, ScreenOffMode.NEVER)
        val granted = { activity.app.access.rows().first { it.id == AccessId.MEDIA }.on }
        return listOf(
            stepper(
                "screen_off", "Экран при музыке", modes, ::offMode, ::screenOffName,
                { set { copy(screenOff = it) } },
                {
                    if (path == OffPath.NONE) {
                        "На этом устройстве выключить только экран нельзя."
                    } else {
                        "Пока играет музыка, заставка предлагает «Display Off» из меню питания XGIMI. " +
                            "Музыка продолжит играть, включить — кнопка Power."
                    }
                },
            ),
            stepper(
                "prompt", "Спросить через", ScreensaverSettings.PROMPT_STEPS,
                { settings.promptDelaySec }, { "$it с" }, { set { copy(promptDelaySec = it) } },
                { "Сколько играет музыка до вопроса «Выключить экран?»." },
                enabled = { settings.screenOff != ScreenOffMode.NEVER },
            ),
            Item(
                "access",
                "Доступ к музыке",
                { if (granted()) "выдан" else "не выдан" },
                {
                    if (granted()) {
                        "Заставка читает только состояние плеера и не читает уведомления."
                    } else {
                        "Музыка в заставке недоступна. Откройте доступ: OK. Уведомления не читаются."
                    }
                },
                ok = { activity.openSaverAccess(AccessId.MEDIA) },
                chevron = true,
            ),
            coverLinks(),
        )
    }

    private fun coverLinks() = switch(
        "cover_links", "Обложки по ссылке",
        { settings.network.coverLinks }, { on -> setNetwork { copy(coverLinks = on) } },
        { "Скачивается обложка по адресу, который передал плеер." },
    )

    private fun setNetwork(change: NetworkSwitches.() -> NetworkSwitches) = set { copy(network = network.change()) }

    private fun overlay(): List<Item> = listOf(
        stepper(
            "clock", "Часы", ClockMode.entries, { settings.clock }, { mode -> clockName(mode) },
            { set { copy(clock = it) } },
            { "Формат 12 или 24 ч берётся из настроек системы." },
        ),
        stepper(
            "reason", "Основание Авто", ScreensaverSettings.REASON_STEPS, { settings.reasonSec }, { "$it с" },
            { set { copy(reasonSec = it) } },
            { "Сколько видна строка о том, почему Авто выбрало сцену." },
        ),
        switch("cards_night", "Карточки ночью", { settings.cardsAtNight }, { on -> set { copy(cardsAtNight = on) } }) {
            "Показывать «Продолжить» и подсказки ночью."
        },
        switch("cards_music", "Карточки при музыке", { settings.cardsWithMusic }, { on -> set { copy(cardsWithMusic = on) } }) {
            "Показывать «Продолжить» и подсказки, когда играет музыка."
        },
        switch("messages", "Сообщения в заставке", { settings.messages }, { on -> set { copy(messages = on) } }) {
            "Сообщения Home Assistant на стене." + if (activity.app.haStore.linked) "" else " Home Assistant не привязан."
        },
    )

    private fun network(): List<Item> {
        fun waiting(value: Boolean) = when {
            !value -> "Выкл"
            settings.network.master -> "Вкл"
            else -> "Вкл · ждёт главный переключатель"
        }
        val published = saver.clips.clips.filter { it.url != null }
        val scenes = published.joinToString(" и ") { "«${sceneName(it.scene)}»" }
        val size = (published.sumOf { it.bytes } / 1_000_000f).roundToInt()
        return listOf(
            switch("internet", "Разрешить интернет заставке", { settings.network.master }, { on -> setNetwork { copy(master = on) } }) {
                "Пока выключено, заставка не делает ни одного сетевого запроса."
            },
            Item(
                "scene_video",
                "Видео сцен",
                { "${waiting(settings.network.sceneVideo)} · ${clipWord()}" },
                {
                    if (published.isEmpty()) {
                        "Видео сцен пока нет: скачивать нечего."
                    } else {
                        "Скачиваются ролики сцен $scenes, около $size МБ, один раз. Скачанные играют без сети."
                    }
                },
                ok = { setNetwork { copy(sceneVideo = !sceneVideo) } },
                step = { setNetwork { copy(sceneVideo = !sceneVideo) } },
                on = { settings.network.sceneVideo },
            ),
            switch("weather", "Погода", { settings.network.weather }, { on -> setNetwork { copy(weather = on) } }) {
                "Уходят: координаты места. Источник: Open-Meteo.${weatherState()}"
            }.named { "${waiting(settings.network.weather)} · Open-Meteo" },
            switch("lyrics", "Тексты песен", { settings.network.lyrics }, { on -> setNetwork { copy(lyrics = on) } }) {
                "Уходят: исполнитель, название, длительность. Источник: LRCLIB."
            }.named { "${waiting(settings.network.lyrics)} · LRCLIB" },
            coverLinks(),
            Item(
                "place",
                "Место для погоды",
                { settings.weatherPlace?.text ?: "не задано" },
                { "Координаты вводятся с телефона, хранятся с точностью около километра и уходят только в Open-Meteo." },
                ok = { activity.openWeatherPlace() },
                chevron = true,
            ),
        )
    }

    /** What is known of the weather without asking for it. */
    private fun weatherState(): String {
        val store = saver.weather
        val cache = store.cache?.takeIf { it.place == settings.weatherPlace }
        return when {
            settings.weatherPlace == null -> "\n\nМесто не задано."
            store.failed -> "\n\nНет связи."
            cache != null -> "\n\nОбновлено в ${DateFormat.getTimeFormat(ui.context).format(Date(cache.fetchedAtMs))}."
            else -> ""
        }
    }

    private fun clipWord(): String {
        val states = saver.clips.plan().states.values.filter { it != ClipState.NO_SOURCE }
        return when {
            states.isEmpty() -> "пока нет"
            states.all { it == ClipState.READY } -> "загружены"
            ClipState.NO_SPACE in states -> "нет места"
            ClipState.BROKEN in states -> "недоступны"
            ClipState.WAITING_NETWORK in states -> "ждут сети"
            ClipState.DOWNLOAD_OFF in states -> "выключено"
            else -> "скачаются при заставке"
        }
    }

    companion object {
        private const val ROW_WIDTH = 1072

        /** CC BY-SA 4.0 asks for the title, author, source, licence and what was changed. */
        private const val SOFT_LIGHT_CREDIT =
            "Видео: «Afternoon Shadows», Chris Hunkeler, https://www.flickr.com/photos/14913305@N00/55036903230/ , " +
                "CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/ . Изменено: стабилизировано, обрезано, " +
                "повёрнуто, перекрашено, замедлено, зациклено."

        fun sceneName(scene: SceneId?): String = when (scene) {
            null -> "Авто"
            SceneId.SOFT_LIGHT -> "Мягкий свет"
            SceneId.STARS -> "Звёзды"
            SceneId.FIRE -> "Камин"
            SceneId.CONTEXT -> "Что смотрели"
            SceneId.RAIN -> "Дождь"
            SceneId.MUSIC -> "Музыка"
            SceneId.PLAIN_CLOCK -> "Часы"
        }

        private fun minutes(value: Int?): String = value?.let { "$it мин" } ?: "без ограничения"

        private fun screenOffName(mode: ScreenOffMode): String = when (mode) {
            ScreenOffMode.ASK -> "Спросить"
            ScreenOffMode.AUTO -> "Выключать сам"
            ScreenOffMode.NEVER -> "Не предлагать"
        }

        private fun clockName(mode: ClockMode): String = when (mode) {
            ClockMode.NIGHT -> "часы ночью"
            ClockMode.ALWAYS -> "часы всегда"
            ClockMode.NEVER -> "без часов"
        }
    }
}
