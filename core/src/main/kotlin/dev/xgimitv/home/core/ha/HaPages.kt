package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.home.HomeBuilder
import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PhonePage

/**
 * The pages of a linking visit (ux-design §11): step 2 the address, then HA's own sign-in, then the result. No page
 * holds a token or the code.
 */
internal object HaPages {
    const val HTTPS_REQUIRED = "Для адреса вне дома нужен https://"
    const val UNREACHABLE = "Проектор не открыл этот адрес."

    const val TOO_MANY = "Отмечено больше восьми. Оставьте не больше 8."
    const val NOTHING_TICKED = "Отметьте хотя бы одно"
    const val NOT_SAVED = "Не сохранилось. Всё, что вы отметили, на месте. Нажмите «Сохранить на проектор» ещё раз."

    /** Of a tile's name; eight of them in Cyrillic stay well inside the request limit. */
    const val MAX_NAME = 40

    private const val TILES_TITLE = "Плитки Home Assistant"
    private const val TITLE = "Привязать Home Assistant"
    private const val PROGRESS =
        """<p class="step">Шаг 2 из 3 · адрес</p><div class="bar"><i class="on"></i><i class="on"></i><i></i></div>"""

    /** [problem] is why the last address was not taken; the block about finding it is then open. */
    fun form(code: String, value: String, found: AddressResult.Accepted?, problem: String?): PageResponse {
        val notice = problem?.let {
            val advice = when {
                it != UNREACHABLE -> ""
                found == null -> " Проверьте, нет ли опечатки."
                else -> " Проверьте, нет ли опечатки. Всё верно — возьмите адрес, найденный в вашей Wi‑Fi (ниже)."
            }
            PhonePage.message("bad", "<b>${PhonePage.escape(it)}</b>$advice")
        }.orEmpty()
        val offer = found?.let {
            val address = PhonePage.escape(it.base)
            // The address passed the parser, so it holds no quote that could leave the script.
            """<a class="link" href="#" onclick="document.getElementById('v').value='$address';return false">""" +
                """Взять адрес, найденный в вашей Wi‑Fi: $address</a>"""
        }.orEmpty()
        val open = if (problem == null) "" else " open"
        val body = """<div class="card">$PROGRESS<h1>Где ваш Home Assistant?</h1>""" +
            """<p class="lead">Впишите адрес, по которому открываете его в браузере.</p>$notice""" +
            """<form method="post" action="/$code" onsubmit="var b=this.querySelector('button');b.disabled=true;b.textContent='Проверяю адрес…'">""" +
            """<label for="v">Адрес</label>""" +
            """<input id="v" name="v" required autocomplete="off" autocapitalize="off" spellcheck="false" inputmode="url" """ +
            """placeholder="https://ha.example.com" value="${PhonePage.escape(value)}">""" +
            """<p class="hint">Дальше откроется вход в Home Assistant.</p><button type="submit">Дальше</button></form>""" +
            """<details$open><summary>Не знаете адрес?</summary>Это строка вверху браузера, когда открыт Home Assistant. """ +
            """Или спросите того, кто его настраивал.$offer</details></div>"""
        return PageResponse(200, PhonePage.page(TITLE, body))
    }

    /** The stop before HA's sign-in over `http://`: the phone's one warning of a linking flow. */
    fun cleartext(code: String, url: String): PageResponse {
        val body = """<div class="card">$PROGRESS<h1>Это адрес без защиты</h1>""" +
            PhonePage.message("warn", HaAddress.CLEARTEXT_WARNING) +
            """<p class="lead">Если у вас есть адрес, который начинается с https://, впишите его.</p>""" +
            """<a class="button" href="/$code">Вписать другой адрес</a>""" +
            """<a class="link" href="${PhonePage.escape(url)}">Продолжить с этим адресом</a></div>"""
        return PageResponse(200, PhonePage.page(TITLE, body))
    }

    fun linked(code: String): PageResponse {
        val title = "Проектор подключён"
        val body = """<div class="card state">${PhonePage.CHECK_ICON}<h1>$title</h1>""" +
            """<p>Осталось выбрать, чем управлять с проектора.</p><a class="button" href="/$code">Выбрать плитки</a>""" +
            """<details><summary>Проектор раньше сбрасывали до заводских настроек?</summary>""" +
            """Тогда в Home Assistant могло остаться старое устройство «Halo TV». Удалите его там, """ +
            """нажмите на проекторе «Отвязать» и привяжите заново.</details></div>"""
        return PageResponse(200, PhonePage.page(title, body))
    }

    /** Shown at once, then moves itself to the request the list is read in. */
    fun loading(code: String): PageResponse = waiting(
        """<script>location.replace('/$code/list')</script>""" +
            """<noscript><meta http-equiv="refresh" content="0;url=/$code/list"></noscript>""",
        1,
        "Читаю список устройств…",
    )

    /** A reload while the list is being read: it comes back to see how it went. */
    fun reading(code: String): PageResponse = waiting(again(code), 1, "Читаю список устройств…")

    fun saving(code: String): PageResponse = waiting(again(code), 2, "Сохраняю на проектор…")

    private fun again(code: String) = """<meta http-equiv="refresh" content="2;url=/$code">"""

    private fun waiting(move: String, step: Int, title: String): PageResponse {
        val body = """$move<div class="card state">${tileStep(step)}<h1>$title</h1><p>Подождите несколько секунд.</p></div>"""
        return PageResponse(200, PhonePage.page(TILES_TITLE, body))
    }

    fun listFailed(code: String): PageResponse = retry(
        code,
        "Список устройств не получен",
        "Home Assistant не ответил.",
        "проверьте, что он включён, и нажмите кнопку.",
    )

    fun nothingToShow(code: String): PageResponse = retry(
        code,
        "Показывать нечего",
        "Этому логину не видно ни света, ни розеток, ни датчиков.",
        "дайте ему доступ в Home Assistant или привяжите под другим логином.",
    )

    private fun retry(code: String, title: String, why: String, todo: String): PageResponse {
        val body = """<div class="card state" role="alert">${PhonePage.CROSS_ICON}<h1>$title</h1><p>$why</p>""" +
            """<p><b>Что сделать:</b> $todo</p><a class="button" href="/$code/list">Прочитать ещё раз</a></div>"""
        return PageResponse(200, PhonePage.page(title, body))
    }

    /** Step 1. The limit is also held by the server; the script only helps with the search, counter and disabling. */
    fun picker(
        code: String,
        entities: List<HaEntity>,
        ticked: Set<String>,
        hadTiles: Boolean,
        problem: String?,
    ): PageResponse {
        val full = ticked.size >= HomeBuilder.MAX_HA_TILES
        val body = buildString {
            append("""<div class="card">""").append(tileStep(1))
            append("""<h1>Чем управлять с проектора?</h1>""")
            append("""<p class="lead">Отмеченное станет кнопками на главном экране. Не больше 8.</p>""")
            problem?.let { append(PhonePage.message("bad", "<b>$it</b>")) }
            append("""<label for="q">Поиск</label><input id="q" type="search" autocomplete="off">""")
            append("""<form method="post" action="/$code/tiles">""")
            var group: HaGroup? = null
            for (entity in entities) {
                val next = HaKind.of(entity.entityId)?.group
                if (next != null && next != group) {
                    group = next
                    append("<h2>").append(next.title).append("</h2>")
                }
                val checked = entity.entityId in ticked
                append("""<label class="opt"><input type="checkbox" name="e" value="""")
                append(PhonePage.escape(entity.entityId)).append('"')
                if (checked) append(" checked")
                if (full && !checked) append(" disabled")
                append("""><span>""").append(PhonePage.escape(entity.name))
                entity.area?.let { append("<small>").append(PhonePage.escape(it)).append("</small>") }
                append("</span></label>")
            }
            append("""<div class="stick"><p id="count">Выбрано ${ticked.size} из 8""")
            if (full) append(" — мест больше нет")
            append("""</p><button type="submit" id="go">Дальше</button></div></form></div>""")
            append("<script>var had=").append(hadTiles).append(';').append(PICKER_SCRIPT).append("</script>")
        }
        return PageResponse(200, PhonePage.page(TILES_TITLE, body))
    }

    /** Step 2: names and order. The buttons move a tile without script: the page is served again. */
    fun order(code: String, tiles: List<HaTile>, entities: List<HaEntity>, problem: String?): PageResponse {
        val listed = entities.associateBy { it.entityId }
        val body = buildString {
            append("""<div class="card">""").append(tileStep(2))
            append("""<h1>Проверьте и сохраните</h1>""")
            append("""<p class="lead">Сверху вниз — как будет на экране. Названия можно изменить.</p>""")
            problem?.let { append(PhonePage.message("bad", "<b>$it</b>")) }
            append("""<form method="post" action="/$code/save">""")
            // What Enter in a name field presses: not the first «Выше».
            append("""<button type="submit" style="display:none" tabindex="-1" aria-hidden="true"></button>""")
            tiles.forEachIndexed { i, tile ->
                val id = PhonePage.escape(tile.entityId)
                val entity = listed[tile.entityId]
                val origin = listOfNotNull(entity?.name, entity?.area).joinToString(", ")
                append("""<div class="tile"><input type="hidden" name="e" value="$id">""")
                append("""<label for="n$i">${i + 1}. Название на экране</label>""")
                append("""<input id="n$i" name="n" maxlength="$MAX_NAME" autocomplete="off" value="""")
                append(PhonePage.escape(tile.name)).append("""">""")
                append("""<p class="hint">в Home Assistant: """).append(PhonePage.escape(origin)).append("</p>")
                val first = if (i == 0) " disabled" else ""
                val last = if (i == tiles.lastIndex) " disabled" else ""
                append("""<div class="move"><button type="submit" name="up" value="$id"$first>▲ Выше</button>""")
                append("""<button type="submit" name="down" value="$id"$last>▼ Ниже</button></div>""")
                val kind = HaKind.of(tile.entityId)
                if (kind == null || !kind.acts) {
                    append("""<p class="hint">Только показывает значение</p></div>""")
                } else {
                    val forced = kind.alwaysTwice(entity?.deviceClass)
                    val checked = if (forced) " checked disabled" else if (tile.confirm) " checked" else ""
                    append("""<label class="opt"><input type="checkbox" name="c" value="$id"$checked>""")
                    append("<span>Нажимать OK дважды (от случайности)</span></label></div>")
                }
            }
            append("""<button type="submit">Сохранить на проектор</button></form>""")
            append("""<a class="link" href="/$code/tiles">Назад к выбору</a></div>""")
        }
        return PageResponse(200, PhonePage.page(TILES_TITLE, body))
    }

    fun saved(): PageResponse {
        val title = "Плитки на проекторе"
        val line = "Возьмите пульт и нажмите «Показать». Плитки — на главном экране слева."
        return PageResponse(200, PhonePage.page(title, PhonePage.state(PhonePage.CHECK_ICON, title, line)))
    }

    private fun tileStep(step: Int): String {
        val second = if (step == 2) """ class="on"""" else ""
        return """<p class="step">Плитки · шаг $step из 2</p><div class="bar"><i class="on"></i><i$second></i></div>"""
    }

    private const val PICKER_SCRIPT =
        "var f=document.forms[0],b=[].slice.call(f.querySelectorAll('[name=e]'))," +
            "n=document.getElementById('count'),go=document.getElementById('go'),q=document.getElementById('q');" +
            "function u(){var c=b.filter(function(x){return x.checked}).length;" +
            "b.forEach(function(x){x.disabled=!x.checked&&c>=8});" +
            "n.textContent=c?'Выбрано '+c+' из 8'+(c>=8?' — мест больше нет':''):had?'Ничего не отмечено':'Отметьте хотя бы одно';" +
            "go.textContent=!c&&had?'Убрать все плитки':'Дальше';go.disabled=!c&&!had}" +
            "f.addEventListener('change',u);u();" +
            "q.addEventListener('input',function(){var s=q.value.toLowerCase();b.forEach(function(x){var l=x.parentNode;" +
            "l.style.display=l.textContent.toLowerCase().indexOf(s)<0?'none':''})})"

    /** What happened, what to do, and the one button back to the form of [code]. */
    fun failed(code: String, title: String, why: String, todo: String): PageResponse {
        val body = """<div class="card state" role="alert">${PhonePage.CROSS_ICON}<h1>$title</h1><p>$why</p>""" +
            """<p><b>Что сделать:</b> $todo</p><a class="button" href="/$code">Попробовать снова</a></div>"""
        return PageResponse(200, PhonePage.page(title, body))
    }
}
