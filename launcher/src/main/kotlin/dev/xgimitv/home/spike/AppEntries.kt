package dev.xgimitv.home.spike

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable

/** One tile of the spike Home: the same data feeds every arm, so the arms differ only in the UI toolkit. */
class AppEntry(val label: String, val component: ComponentName, val icon: Drawable)

object AppEntries {
    /** The dock shows the first [DOCK_SIZE] entries again; the row shows all of them. */
    const val DOCK_SIZE = 6

    /** The XK03H has 33 LEANBACK_LAUNCHER entries; a host with fewer (an emulator) is padded to the same count. */
    private const val TARGET_COUNT = 33

    private const val SPIKE_PACKAGE_PREFIX = "dev.xgimitv.home.spike"

    /** Synchronous, on the main thread, before the first frame: identical cost in every arm. */
    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val real = pm.queryIntentActivities(query, 0)
            .filterNot { it.activityInfo.packageName.startsWith(SPIKE_PACKAGE_PREFIX) }
            .map {
                AppEntry(
                    label = it.loadLabel(pm).toString(),
                    component = ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                    icon = it.loadIcon(pm),
                )
            }
            .sortedBy { it.label.lowercase() }
        val padding = (real.size until TARGET_COUNT).map { n ->
            // Only reached off the unit (emulator profile generation); the launch target is this app itself.
            AppEntry("Filler $n", ComponentName(context.packageName, "$SPIKE_PACKAGE_PREFIX.MainActivity"), ColorDrawable(0xFF3D6BB3.toInt()))
        }
        return real + padding
    }

    /** OK on a tile starts the target app. */
    fun launch(context: Context, entry: AppEntry) {
        context.startActivity(Intent(Intent.ACTION_MAIN).setComponent(entry.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
