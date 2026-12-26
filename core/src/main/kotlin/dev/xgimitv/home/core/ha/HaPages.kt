package dev.xgimitv.home.core.ha

import dev.xgimitv.home.core.setup.PageResponse
import dev.xgimitv.home.core.setup.PhonePage

/** HA-P1 and HA-P2, in the look of the other phone pages. No page holds a token or the code. */
internal object HaPages {
    const val HTTPS_REQUIRED = "Для адреса вне дома нужен https://"
    const val UNREACHABLE =
        "Проектор не смог открыть этот адрес. Дома роутер может не пускать по домену — попробуйте адрес в домашней сети."

    private const val TITLE = "Привязать Home Assistant"

    fun form(code: String, value: String, found: AddressResult.Accepted?, problem: String?): PageResponse {
        val notice = problem?.let { PhonePage.message("bad", "<b>${PhonePage.escape(it)}</b>") }.orEmpty()
        val offer = found?.let {
            val address = PhonePage.escape(it.base)
            // The address passed the parser, so it holds no quote that could leave the script.
            """<p><a class="link" href="#" onclick="document.getElementById('v').value='$address';return false">""" +
                """Найден в вашей сети: $address — подставить</a></p>""" +
                if (it.cleartext) PhonePage.message("warn", HaAddress.CLEARTEXT_WARNING) else ""
        }.orEmpty()
        val body = """<div class="card"><h1>$TITLE</h1>$notice""" +
            """<form method="post" action="/$code" onsubmit="var b=this.querySelector('button');b.disabled=true;b.textContent='Проверяю…'">""" +
            """<label for="v">Адрес Home Assistant</label>""" +
            """<input id="v" name="v" required autocomplete="off" autocapitalize="off" spellcheck="false" inputmode="url" """ +
            """placeholder="https://ha.example.com" value="${PhonePage.escape(value)}">""" +
            """<p class="hint">Свой домен (https://…). Адрес в домашней сети — только если домен из дома не открывается.</p>""" +
            """$offer<button type="submit">Войти в Home Assistant</button></form></div>""" +
            """<p class="foot">Пароль вы вводите на странице самого Home Assistant. Проектор его не видит. """ +
            """Лучше отдельный пользователь без прав администратора.</p>"""
        return PageResponse(200, PhonePage.page(TITLE, body))
    }

    /** The stop before HA's sign-in over `http://`. */
    fun cleartext(url: String): PageResponse {
        val body = """<div class="card"><h1>$TITLE</h1>""" +
            PhonePage.message("warn", HaAddress.CLEARTEXT_WARNING) +
            """<a class="link" href="${PhonePage.escape(url)}">Войти в Home Assistant</a></div>"""
        return PageResponse(200, PhonePage.page(TITLE, body))
    }

    fun linked(): PageResponse {
        val title = "Привязано"
        val line = "Сбрасывали проектор до заводских настроек? Сначала удалите в Home Assistant старое устройство " +
            "«Halo TV» и привяжите заново."
        return PageResponse(200, PhonePage.page(title, PhonePage.state(PhonePage.CHECK_ICON, title, line)))
    }

    fun failed(code: String, problem: String): PageResponse {
        val body = """<div class="card"><h1>$TITLE</h1>""" +
            PhonePage.message("bad", "<b>${PhonePage.escape(problem)}</b>") +
            """<a class="link" href="/$code">Попробовать снова</a></div>"""
        return PageResponse(200, PhonePage.page(TITLE, body))
    }
}
