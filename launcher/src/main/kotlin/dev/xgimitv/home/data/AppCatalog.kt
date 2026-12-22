package dev.xgimitv.home.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

/** One launchable app, listed under [category]; [label] is the app's own, before the owner's renames. */
class InstalledApp(val packageName: String, val component: ComponentName, val category: String, val label: String)

class Catalog(
    val apps: Map<String, InstalledApp>,
    val leanback: Set<String>,
    val launcher: Set<String>,
)

/**
 * The installed apps. Labels and icons are loaded once per package and dropped when the package changes; the lists
 * themselves are queried at every settle and never while Home is on screen.
 */
class AppCatalog(private val context: Context) {
    private val labels = HashMap<String, String>()
    private val icons = HashMap<String, Drawable>()

    init {
        val invalidate = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val pkg = intent.data?.schemeSpecificPart
                if (pkg == null) {
                    labels.clear()
                    icons.clear()
                } else {
                    labels.keys.removeAll { it.startsWith("$pkg/") }
                    icons.remove(pkg)
                }
            }
        }
        context.registerReceiver(
            invalidate,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            },
        )
        context.registerReceiver(invalidate, IntentFilter(Intent.ACTION_LOCALE_CHANGED))
    }

    fun load(): Catalog {
        val apps = LinkedHashMap<String, InstalledApp>()
        val leanback = query(Intent.CATEGORY_LEANBACK_LAUNCHER, apps)
        val launcher = query(Intent.CATEGORY_LAUNCHER, apps)
        return Catalog(apps, leanback, launcher)
    }

    /** Adds the category's apps that [into] does not have yet, so a TV entry wins over a phone entry. */
    private fun query(category: String, into: MutableMap<String, InstalledApp>): Set<String> {
        val pm = context.packageManager
        val found = HashSet<String>()
        for (resolved in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
            val info = resolved.activityInfo
            if (info.packageName == context.packageName) continue
            found += info.packageName
            if (info.packageName in into) continue
            val label = labels.getOrPut("${info.packageName}/${info.name}") { resolved.loadLabel(pm).toString() }
            into[info.packageName] =
                InstalledApp(info.packageName, ComponentName(info.packageName, info.name), category, label)
        }
        return found
    }

    /** An app removed or replaced since the last settle keeps its place until the next one, with the system's icon. */
    fun icon(app: InstalledApp): Drawable = icons[app.packageName] ?: try {
        val pm = context.packageManager
        pm.getActivityInfo(app.component, 0).loadIcon(pm).also { icons[app.packageName] = it }
    } catch (e: PackageManager.NameNotFoundException) {
        context.packageManager.defaultActivityIcon
    }
}
