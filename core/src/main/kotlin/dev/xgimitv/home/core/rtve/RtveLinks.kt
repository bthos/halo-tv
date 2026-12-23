package dev.xgimitv.home.core.rtve

import dev.xgimitv.home.core.setup.UrlText
import dev.xgimitv.home.core.shelf.ShelfLink
import dev.xgimitv.home.core.shelf.ShelfTitle
import dev.xgimitv.home.core.shelf.TitleKind
import dev.xgimitv.home.core.shelf.TitleSource
import dev.xgimitv.home.core.shelf.isNumericId

object RtveRoutes {
    const val LIVES = "https://api.rtve.es/api/lives/agr-directos/1/directos.json"
    const val HOME = "https://www.rtve.es/play/index_apps.json"

    /** Five programmes and five videos per page; null for an empty query. */
    fun search(query: String, page: Int = 1): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        return "https://api.rtve.es/api/search/results?search=${UrlText.encode(q)}&context=tve&tipology=video&type=completo&size=5&page=$page"
    }

    /** A route for a debug line: no scheme, no query. */
    fun debugName(url: String): String = url.substringAfter("://").substringBefore('?')
}

/**
 * Links into RTVE Play, addressed to the current app. The forms were verified on the XK03H on 2026-12-20; an
 * `htmlUrl` from the API is accepted by no app and is never passed on (AC-18).
 */
object RtveLinks {
    const val PACKAGE = "rtve.tablet.android"
    const val ACTIVITY = "rtve.tablet.android.MainActivity"
    val STORE = ShelfLink("market://details?id=$PACKAGE", packageName = null)

    fun channel(idAsset: String): ShelfLink? = link("d", idAsset)

    fun programme(id: String): ShelfLink? = link("pr", id)

    fun episode(id: String): ShelfLink? = link("v", id)

    fun of(title: ShelfTitle): ShelfLink? = when {
        title.source != TitleSource.RTVE -> null
        title.kind == TitleKind.EPISODE -> episode(title.id)
        else -> programme(title.id)
    }

    /** Without the app, a link to it becomes its Play Store page. */
    fun resolve(link: ShelfLink, installed: Set<String>): ShelfLink =
        if (link.packageName == PACKAGE && PACKAGE !in installed) STORE else link

    private fun link(path: String, id: String): ShelfLink? =
        if (isNumericId(id)) ShelfLink("https://play.rtve.es/$path/$id", PACKAGE, ACTIVITY) else null
}
