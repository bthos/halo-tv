package dev.xgimitv.home

import android.app.Application
import dev.xgimitv.home.core.window.WindowViews
import dev.xgimitv.home.data.AppCatalog
import dev.xgimitv.home.data.Media
import dev.xgimitv.home.data.Network
import dev.xgimitv.home.data.Posters
import dev.xgimitv.home.data.Shelf
import dev.xgimitv.home.data.ShelfStore
import dev.xgimitv.home.data.Device
import dev.xgimitv.home.data.Opener
import dev.xgimitv.home.data.PushedFiles
import dev.xgimitv.home.data.Store
import dev.xgimitv.home.data.TvInputs
import dev.xgimitv.home.data.SystemAccess
import dev.xgimitv.home.saver.Saver
import dev.xgimitv.home.ui.Fonts

/** The adapters, wired by hand (D-5). They live as long as the process. */
class HaloApp : Application() {
    val store by lazy { Store(this) }
    val files by lazy { PushedFiles(this) }
    val catalog by lazy { AppCatalog(this) }
    val media by lazy { Media(this) }
    val device by lazy { Device(this) }
    val inputs by lazy { TvInputs(this) }
    val opener by lazy { Opener(this, device, inputs) }
    val fonts by lazy { Fonts(assets) }
    val network by lazy { Network(this) }
    val shelf by lazy { Shelf(ShelfStore(this), network) }
    val posters by lazy { Posters(this) }
    val access by lazy { SystemAccess(this) }
    val saver by lazy { Saver(this) }
    val windowViews by lazy { WindowViews.parse(assets.open("window/views.json").bufferedReader().use { it.readText() }) }
}
