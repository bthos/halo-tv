package dev.xgimitv.home.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import dev.xgimitv.home.core.window.WindowView
import dev.xgimitv.home.core.window.WindowViews
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.concurrent.thread

/**
 * The «Окно» list: the last accepted download since this APK was installed, else the one bundled in it. Main thread
 * only; the request runs on its own thread, apart from the picture pool, which is cancelled on every page change.
 */
class WindowList(private val context: Context, private val store: Store) {
    private val file = File(context.filesDir, "window-views.json")
    private val main = Handler(Looper.getMainLooper())
    private var accepted: List<WindowView>? = null
    private var opened: List<WindowView>? = null
    private var asking = false

    /** What the tile counts and the next open shows. */
    val latest: List<WindowView>
        get() = accepted ?: (saved() ?: bundled()).also { accepted = it }

    /** What the list screen shows: it stays as it was at the last [open], whatever arrives meanwhile (AC-18). */
    val shown: List<WindowView>
        get() = opened ?: latest.also { opened = it }

    /** A fresh open from the Home tile. */
    fun open() {
        opened = latest
    }

    /** Asks for the published list unless it was answered within the hour. [onChange] when [latest] is replaced. */
    fun refresh(onChange: () -> Unit) {
        if (asking || !WindowViews.refreshDue(store.windowCheckedAtMs, System.currentTimeMillis())) return
        asking = true
        val installed = installedAtMs()
        thread(name = "window-list") {
            val fetched = Web.get(WindowViews.LIST_URL, WindowViews.MAX_BYTES, httpsOnly = true)
            val body = if (fetched.status == 200) fetched.text() else null
            val views = WindowViews.usable(body)
            if (views != null) save(WindowViews.savedText(body!!, installed))
            main.post {
                asking = false
                // No answer at all (offline, timeout) does not start the hour.
                if (fetched.status != null) store.windowCheckedAtMs = System.currentTimeMillis()
                if (views != null && views != latest) {
                    accepted = views
                    onChange()
                }
            }
        }
    }

    private fun installedAtMs(): Long = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    private fun saved(): List<WindowView>? {
        val text = try {
            if (file.exists()) file.readText() else return null
        } catch (e: IOException) {
            return null
        }
        return WindowViews.usableSaved(text, installedAtMs())
    }

    private fun bundled(): List<WindowView> =
        WindowViews.parse(context.assets.open("window/views.json").bufferedReader().use { it.readText() })

    /** Whole or not at all. A failed write leaves the saved list; the new one then lasts as long as the process. */
    private fun save(text: String) {
        val staged = File(file.path + ".tmp")
        try {
            FileOutputStream(staged).use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            staged.renameTo(file)
        } catch (e: IOException) {
            staged.delete()
        }
    }
}
