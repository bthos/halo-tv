package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PhonePage

/**
 * The pages of a linking visit (ux-design §11): step 2 the address, then HA's own sign-in, then the result. No page
 * holds a token or the code.
 */
internal object HaPages {
    const val HTTPS_REQUIRED = "Для адреса вне дома нужен https://"
    const val UNREACHABLE = "Проектор не открыл этот адрес."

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

    fun linked(): PageResponse {
        val title = "Проектор подключён"
        val body = """<div class="card state">${PhonePage.CHECK_ICON}<h1>$title</h1>""" +
            """<p>Эту страницу можно закрыть. Возьмите пульт и нажмите «Готово».</p>""" +
            """<details><summary>Проектор раньше сбрасывали до заводских настроек?</summary>""" +
            """Тогда в Home Assistant могло остаться старое устройство «Halo TV». Удалите его там, """ +
            """нажмите на проекторе «Отвязать» и привяжите заново.</details></div>"""
        return PageResponse(200, PhonePage.page(title, body))
    }

    /** What happened, what to do, and the one button back to the form of [code]. */
    fun failed(code: String, title: String, why: String, todo: String): PageResponse {
        val body = """<div class="card state" role="alert">${PhonePage.CROSS_ICON}<h1>$title</h1><p>$why</p>""" +
            """<p><b>Что сделать:</b> $todo</p><a class="button" href="/$code">Попробовать снова</a></div>"""
        return PageResponse(200, PhonePage.page(title, body))
    }
}
