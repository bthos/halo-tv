package dev.xgimitv.home.data

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import dev.xgimitv.home.core.probe.Capabilities
import dev.xgimitv.home.core.probe.CapabilityProbe
import dev.xgimitv.home.core.probe.ProbeFacts
import dev.xgimitv.home.core.profile.DeviceProfile
import dev.xgimitv.home.core.profile.DeviceProps
import dev.xgimitv.home.core.profile.ProfileRegistry

/** The bundled `profiles/` JSON for this unit, and what the probe sees on it. */
class Device(private val context: Context) {
    val profile: DeviceProfile by lazy {
        val assets = context.assets
        val profiles = assets.list("").orEmpty().filter { it.endsWith(".json") }
            .map { name -> ProfileRegistry.parse(assets.open(name).bufferedReader().use { it.readText() }) }
        ProfileRegistry(profiles).select(DeviceProps(Build.PRODUCT, Build.DEVICE, Build.MODEL, Build.VERSION.SDK_INT))
    }

    fun probe(catalog: Catalog): Capabilities {
        val pm = context.packageManager
        val handlers = profile.input.action?.let { pm.queryIntentActivities(Intent(it), 0).size } ?: 0
        val homes = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
        val facts = ProbeFacts(
            hdmiHandlers = handlers,
            settingsResolvable = Intent(Settings.ACTION_SETTINGS).resolveActivity(pm) != null,
            leanbackApps = catalog.leanback,
            launcherOnlyApps = catalog.launcher - catalog.leanback,
            homeCandidates = homes.map { it.activityInfo.packageName },
        )
        return CapabilityProbe.decide(facts, profile)
    }
}
