package dev.xgimitv.home.core.setup

import dev.xgimitv.home.core.window.WindowOwn

/**
 * The page the projector serves to the phone: Halo TV look (variant B, Ember), one card, self-contained. The key is
 * never written back into it; a playlist address is, escaped, so a typo can be fixed.
 */
object PhonePage {
    private const val TMDB_KEY_PAGE = "https://www.themoviedb.org/settings/api"

    /** The label of the form's button; the TV names it in its instructions. */
    fun button(mode: SetupMode): String = when (mode) {
        SetupMode.SEARCH -> "Найти на проекторе"
        SetupMode.WINDOW_VIEW -> "Добавить на проектор"
        else -> "Отправить на проектор"
    }

    /**
     * [result] is the failed check the form follows, or null for a fresh form. [value] is what was sent, or what a
     * fresh form holds. [name] and [problem] belong to the «Окно» forms, whose reason is given in words.
     */
    fun form(
        mode: SetupMode,
        code: String,
        result: CheckResult? = null,
        value: String = "",
        name: String = "",
        problem: String? = null,
    ): PageResponse {
        val title = title(mode)
        val lead = when (mode) {
            SetupMode.KEY -> "Чтобы на полке появились тренды"
            SetupMode.PLAYLIST -> "Каналы из вашего списка M3U"
            SetupMode.SEARCH -> "Результаты появятся на большом экране"
            SetupMode.PLACE -> "Проектор отправит координаты в Open-Meteo и покажет погоду на заставке"
            SetupMode.WINDOW_VIEW -> "Видео с YouTube в вашем «Окне»"
            SetupMode.WINDOW_SEARCH -> "Что искать по кнопке в «Окне»"
        }
        val label = when (mode) {
            SetupMode.KEY -> "Ваш ключ"
            SetupMode.PLAYLIST -> "Адрес списка"
            SetupMode.SEARCH -> "Название"
            SetupMode.PLACE -> "Координаты"
            SetupMode.WINDOW_VIEW -> "Ссылка на видео"
            SetupMode.WINDOW_SEARCH -> "Запрос"
        }
        val placeholder = when (mode) {
            SetupMode.KEY -> "Вставьте ключ сюда"
            SetupMode.PLAYLIST -> "https://…/playlist.m3u"
            SetupMode.SEARCH -> "Например, Isabel"
            SetupMode.PLACE -> "55.75, 37.62"
            SetupMode.WINDOW_VIEW -> "https://youtu.be/…"
            SetupMode.WINDOW_SEARCH -> ""
        }
        val button = button(mode)
        val notice = if (problem != null) message("bad", "<b>${escape(problem)}</b>") else when (result) {
            CheckResult.REJECTED -> message(
                "bad",
                when (mode) {
                    SetupMode.KEY -> "<b>TMDB не принял этот ключ.</b> Скопируйте его целиком и отправьте ещё раз."
                    SetupMode.PLAYLIST -> "<b>По этому адресу нет списка каналов.</b> Нужна ссылка на файл M3U."
                    SetupMode.SEARCH -> "<b>Не получилось.</b> Отправьте ещё раз."
                    SetupMode.PLACE -> "<b>Это не координаты.</b> Нужны два числа, например 55.75, 37.62."
                    // Refused in words, above.
                    SetupMode.WINDOW_VIEW, SetupMode.WINDOW_SEARCH -> "<b>Не получилось.</b> Отправьте ещё раз."
                },
            )
            CheckResult.UNCHECKED -> message(
                "warn",
                when (mode) {
                    SetupMode.KEY -> "<b>TMDB не отвечает.</b> Ключ не проверен и не сохранён."
                    SetupMode.PLAYLIST -> "<b>Адрес не отвечает.</b> Список не проверен и не сохранён."
                    SetupMode.SEARCH -> "<b>Поиск не ответил.</b> Отправьте ещё раз."
                    // Coordinates are checked on the projector: there is nothing that could be silent.
                    SetupMode.PLACE, SetupMode.WINDOW_VIEW, SetupMode.WINDOW_SEARCH -> "<b>Не получилось.</b> Отправьте ещё раз."
                },
            )
            else -> ""
        }
        val prefill = if (mode == SetupMode.KEY) "" else escape(value)
        val help = when (mode) {
            SetupMode.KEY ->
                """<div class="how"><b>Где взять ключ</b><ol><li>Войдите или зарегистрируйтесь на TMDB</li>""" +
                    """<li>Откройте «Настройки» → «API»</li><li>Скопируйте «API Key» или «Read Access Token»</li></ol>""" +
                    """<a class="link" href="$TMDB_KEY_PAGE" target="_blank" rel="noreferrer">themoviedb.org/settings/api ↗</a></div>"""
            SetupMode.PLACE ->
                """<div class="how"><b>Где взять координаты</b><ol><li>Откройте карты на телефоне</li>""" +
                    """<li>Удерживайте палец на своём доме или районе</li><li>Скопируйте два числа: широту и долготу</li></ol>""" +
                    """Проектор округлит их примерно до километра.</div>"""
            SetupMode.PLAYLIST, SetupMode.SEARCH, SetupMode.WINDOW_VIEW, SetupMode.WINDOW_SEARCH -> ""
        }
        val foot = if (mode == SetupMode.PLACE) {
            "С телефона уходит только на ваш проектор по домашней сети. Проектор отправляет координаты в Open-Meteo."
        } else {
            "Уходит только на ваш проектор по домашней сети."
        }
        // An empty link of an own view must reach the projector, which says what is wrong with it.
        val required = if (mode == SetupMode.WINDOW_VIEW) "" else " required"
        val limit = if (mode == SetupMode.WINDOW_SEARCH) " maxlength=\"${WindowOwn.MAX_QUERY}\"" else ""
        val hint = when (mode) {
            SetupMode.WINDOW_VIEW -> "В YouTube: «Поделиться» → «Копировать», потом удерживайте поле → «Вставить»"
            SetupMode.WINDOW_SEARCH -> "Результаты открываются в YouTube на большом экране"
            else -> "Нажмите на поле и удерживайте → «Вставить»"
        }
        val second = if (mode == SetupMode.WINDOW_VIEW) {
            """<label for="n">Название</label><input id="n" name="n" maxlength="${WindowOwn.MAX_NAME}" autocomplete="off" """ +
                """placeholder="Например, Моя гавань" value="${escape(name)}"><p class="hint">До ${WindowOwn.MAX_NAME} знаков</p>"""
        } else {
            ""
        }
        val body = """<div class="card"><h1>$title</h1><p class="lead">$lead</p>$notice""" +
            """<form method="post" action="/$code" onsubmit="var b=this.querySelector('button');b.disabled=true;b.textContent='Проверяю…'">""" +
            """<label for="v">$label</label>""" +
            """<textarea id="v" name="v" rows="3"$required$limit autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="$placeholder">$prefill</textarea>""" +
            """<p class="hint">$hint</p>$second<button type="submit">$button</button></form>$help</div>""" +
            """<p class="foot">$foot</p>"""
        return PageResponse(200, page(title, body))
    }

    /** [channels] is the counted phrase for an accepted playlist. */
    fun accepted(mode: SetupMode, channels: String): PageResponse {
        val (title, line) = when (mode) {
            SetupMode.KEY -> "Ключ принят" to "Тренды уже загружаются на проекторе. Эту страницу можно закрыть."
            SetupMode.PLAYLIST -> "Найдено $channels" to "Список включён. Каналы — в «Телеканалах» на проекторе."
            SetupMode.SEARCH -> "Отправлено" to "Смотрите на экран проектора."
            SetupMode.PLACE -> "Место сохранено" to "Погода появится на заставке. Эту страницу можно закрыть."
            SetupMode.WINDOW_VIEW -> "Вид добавлен" to "Он уже в «Окне» на проекторе. Эту страницу можно закрыть."
            SetupMode.WINDOW_SEARCH -> "Запрос изменён" to "Смотрите на экран проектора."
        }
        return PageResponse(200, page(title, state(CHECK_ICON, title, line)))
    }

    fun expired(): PageResponse {
        val title = "Ссылка больше не действует"
        return PageResponse(410, page(title, state(LINK_ICON, title, "Она одноразовая. Наведите камеру на код на экране ещё раз.")))
    }

    private fun title(mode: SetupMode): String = when (mode) {
        SetupMode.KEY -> "Ключ TMDB"
        SetupMode.PLAYLIST -> "Свой плейлист"
        SetupMode.SEARCH -> "Поиск в RTVE"
        SetupMode.PLACE -> "Место для погоды"
        SetupMode.WINDOW_VIEW -> "Свой вид"
        SetupMode.WINDOW_SEARCH -> "Поиск на YouTube"
    }

    internal fun state(icon: String, title: String, line: String) = """<div class="card state">$icon<h1>$title</h1><p>$line</p></div>"""

    internal fun message(kind: String, html: String) = """<div class="msg $kind" role="alert">$ALERT_ICON<span>$html</span></div>"""

    internal fun escape(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }

    internal fun page(title: String, body: String): String =
        """<!doctype html><html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">""" +
            """<meta name="color-scheme" content="dark"><title>$title · Halo TV</title><style>$CSS</style></head><body><main>$BRAND$body</main></body></html>"""

    private const val BRAND =
        """<div class="brand"><svg width="28" height="28" viewBox="0 0 28 28" aria-hidden="true"><circle cx="14" cy="14" r="10" fill="none" stroke="#ffa94d" stroke-width="4"/></svg>Halo TV</div>"""

    private const val ALERT_ICON =
        """<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><path d="M12 7v6M12 17h.01"/></svg>"""

    internal const val CHECK_ICON =
        """<svg width="56" height="56" viewBox="0 0 24 24" fill="none" stroke="#7fd694" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><path d="m8 12 3 3 5-6"/></svg>"""

    internal const val CROSS_ICON =
        """<svg width="56" height="56" viewBox="0 0 24 24" fill="none" stroke="#ff8a75" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><path d="m9 9 6 6M15 9l-6 6"/></svg>"""

    private const val LINK_ICON =
        """<svg width="56" height="56" viewBox="0 0 24 24" fill="none" stroke="#e6bc55" stroke-width="2" stroke-linecap="round" aria-hidden="true"><path d="M9 17H7A5 5 0 0 1 7 7M15 7h2a5 5 0 0 1 4 8M8 12h4M3 3l18 18"/></svg>"""

    private const val CSS =
        "*{box-sizing:border-box}html{background:#120d09}" +
            "body{margin:0;min-height:100vh;color:#f5f1ec;font:16px/1.45 system-ui,sans-serif;background:radial-gradient(120% 55% at 50% 0,#3a2413 0,#120d09 70%) no-repeat #120d09}" +
            "main{max-width:420px;margin:0 auto;padding:20px 16px}" +
            ".brand{display:flex;align-items:center;justify-content:center;gap:10px;margin-bottom:18px;font-size:20px;font-weight:800;letter-spacing:.04em}" +
            ".card{background:#1f1812;border-radius:24px;padding:22px 18px;box-shadow:0 0 0 1px #3a2c20,0 0 40px #ffa94d26}" +
            "h1{margin:0 0 4px;font-size:25px;line-height:1.2}.lead{margin:0 0 18px;color:#bdb5ad}" +
            "label{display:block;margin-bottom:8px;font-size:14px;font-weight:700;color:#ffa94d}" +
            "textarea,input{display:block;width:100%;border:2px solid #ffa94d;border-radius:16px;padding:16px;background:#120d09;color:#f5f1ec;font:17px/1.4 ui-monospace,Consolas,monospace;box-shadow:0 0 22px #ffa94d33}" +
            "textarea{min-height:104px;resize:vertical}textarea:focus,input:focus{outline:3px solid #ffd9ad;outline-offset:2px}" +
            ".hint{margin:6px 0 14px;font-size:13px;color:#8f877f}" +
            "button,.button{display:flex;align-items:center;justify-content:center;width:100%;min-height:56px;border:0;border-radius:999px;background:#ffa94d;color:#1c0f02;font:800 18px system-ui,sans-serif;text-decoration:none}" +
            ".button{margin-top:18px}.button+.link{margin-top:10px}" +
            ".step{margin:0 0 6px;font-size:13px;font-weight:700;color:#ffa94d}.bar{display:flex;gap:6px;margin:0 0 14px}" +
            ".bar i{flex:1;height:6px;border-radius:3px;background:#3a2c20}.bar i.on{background:#ffa94d}" +
            "details{margin:14px 0 0;font-size:14px;color:#bdb5ad;text-align:left}summary{min-height:48px;display:flex;align-items:center;color:#ffa94d;font-weight:700}" +
            "details .link{margin-top:10px}" +
            "button:disabled{background:#4a3726;color:#d9c7b5}" +
            ".how{margin:18px 0 0;padding:16px 0 0;border-top:1px solid #3a2c20;font-size:14px;color:#bdb5ad}.how b{color:#f5f1ec}.how ol{margin:8px 0 10px;padding-left:20px}.how li{margin-bottom:4px}" +
            ".link{display:flex;align-items:center;justify-content:center;min-height:48px;padding:10px 18px;text-align:center;overflow-wrap:anywhere;border:1px solid #6b4a2c;border-radius:24px;color:#ffa94d;font-weight:700;text-decoration:none}" +
            ".state{text-align:center;padding:34px 18px}.state svg{margin-bottom:16px}.state p{margin:8px 0 0;color:#bdb5ad}" +
            ".msg{display:flex;gap:10px;margin:0 0 16px;padding:14px;border-radius:14px}.msg svg{flex:none}" +
            ".bad{background:#3d1c17;color:#ffd9d2;border:1px solid #ff8a75}.warn{background:#35290f;color:#ffe9b8;border:1px solid #e6bc55}" +
            ".foot{margin:16px 8px 0;text-align:center;font-size:13px;color:#8f877f}" +
            "h2{margin:18px 0 4px;font-size:16px}input[type=search]{margin-bottom:4px}input[type=checkbox]{width:24px;height:24px;flex:none;margin:0;padding:0;box-shadow:none;accent-color:#ffa94d}" +
            ".opt{display:flex;align-items:center;gap:12px;min-height:56px;margin:0;border-bottom:1px solid #3a2c20;font-size:16px;font-weight:400;color:#f5f1ec}.opt small{display:block;color:#8f877f}" +
            ".stick{position:sticky;bottom:0;padding:10px 0;background:#1f1812}.stick p{margin:0 0 8px;text-align:center}" +
            ".tile{margin:0 0 16px;padding-bottom:8px;border-bottom:1px solid #3a2c20}.move{display:flex;gap:10px}.move button{min-height:48px;font-size:15px}"
}
