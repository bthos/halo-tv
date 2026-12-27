package dev.xgimitv.home.core.legal

/**
 * S4b «О данных». The TMDB sentence is a licence condition and is shown in English exactly as the terms give it
 * (https://www.themoviedb.org/api-terms-of-use, section 3); the Russian line after it is a gloss, not a replacement.
 * The TMDB logo is drawn by the UI next to these lines.
 */
object AboutData {
    const val TMDB_NOTICE =
        "This application uses TMDB and the TMDB APIs but is not endorsed, certified, or otherwise approved by TMDB."

    private const val TMDB_GLOSS =
        "Каталог, постеры и рейтинги — TMDB. Эта программа использует API TMDB, но не одобрена и не сертифицирована TMDB."

    const val RTVE_NOTICE =
        "Названия, изображения и расписание RTVE принадлежат RTVE. Полка неофициальная и использует открытые веб-адреса RTVE для личного пользования."

    /** virtual-window AC-20: what «Окно» asks of the network, and who sees the TV's address. */
    private const val WINDOW =
        "«Окно»: список видов загружается из репозитория проекта на GitHub, а картинки — с сервера изображений YouTube, только пока список открыт. Эти службы видят IP-адрес телевизора."

    private const val JUSTWATCH = "Где смотреть — данные JustWatch."

    /** Courtesy credits for the screensaver's footage and photographs, public domain and CC0. */
    private const val SCENE_CREDITS =
        "Заставка: камин — National Park Service / Gregory Purifoy, звёздное небо — Joshua Tree National Park, NPS, " +
            "фото за дождём — Romain Guy и Edewaa Foster (CC0)."

    /** CC BY-SA 4.0 asks for the title, author, source, licence and what was changed. Also shown on «Сцена». */
    const val SOFT_LIGHT_CREDIT =
        "Видео: «Afternoon Shadows», Chris Hunkeler, https://www.flickr.com/photos/14913305@N00/55036903230/ , " +
            "CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/ . Изменено: стабилизировано, обрезано, " +
            "повёрнуто, перекрашено, замедлено, зациклено, сдвинуто к центру."

    /** Open-Meteo asks for the attribution (CC BY 4.0). */
    private const val WEATHER = "Погода: Open-Meteo.com, лицензия CC BY 4.0."

    private const val LYRICS = "Тексты песен в заставке — из базы LRCLIB (lrclib.net)."

    /** The JustWatch line appears only when watch-provider data is shown on screen. */
    fun lines(providerDataShown: Boolean): List<String> =
        buildList {
            add(TMDB_NOTICE)
            add(TMDB_GLOSS)
            add(RTVE_NOTICE)
            add(SCENE_CREDITS)
            add("«Мягкий свет». $SOFT_LIGHT_CREDIT")
            add(WEATHER)
            add(LYRICS)
            add(WINDOW)
            if (providerDataShown) add(JUSTWATCH)
        }
}
