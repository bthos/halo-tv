package dev.xgimitv.home.data

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.net.Uri
import android.util.Log
import dev.xgimitv.home.core.launch.InputResolver
import dev.xgimitv.home.core.launch.InputRoute
import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.probe.Capabilities
import dev.xgimitv.home.core.shelf.ShelfLink
import java.net.URISyntaxException

/** Starts what a [LaunchAction] names. False means nothing was started. */
class Opener(private val context: Context, private val device: Device, private val inputs: TvInputs) {
    fun app(app: InstalledApp): Boolean = start(
        Intent(Intent.ACTION_MAIN)
            .addCategory(app.category)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    )

    fun input(input: LaunchAction.Input, caps: Capabilities): Boolean =
        when (val route = InputResolver.resolve(input, device.profile, caps)) {
            is InputRoute.ProfileIntent ->
                start(Intent(route.action).setComponent(route.component?.let(ComponentName::unflattenFromString)))
            is InputRoute.TvInput -> {
                val port = inputs.ports().firstOrNull { it.name == route.name }
                port != null && start(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(port.inputId)))
            }
        }

    /**
     * An `intent:` action comes from a pushed card, which a model may have written. It can only start an activity that
     * the system would pick for it: an explicit component, a selector and URI permission grants are all dropped.
     */
    fun uri(uri: String): Boolean {
        val text = if (uri.startsWith("#") || uri.startsWith("//")) "intent:$uri" else uri
        val intent = try {
            Intent.parseUri(text, Intent.URI_INTENT_SCHEME)
        } catch (e: URISyntaxException) {
            Log.w(TAG, "intent action is not a valid URI")
            return false
        } catch (e: NumberFormatException) {
            Log.w(TAG, "intent action has a malformed number")
            return false
        }
        // Android throws FileUriExposedException when a file: URI leaves the app.
        if (intent.scheme == "file") return false
        intent.component = null
        intent.selector = null
        intent.flags = 0
        intent.clipData = null
        return start(intent)
    }

    /**
     * A shelf link: addressed to its app when it names one. A stream names none, so the system picks a player; false
     * when nothing on the unit takes it.
     */
    fun link(link: ShelfLink): Boolean {
        val intent = Intent(Intent.ACTION_VIEW)
        val data = Uri.parse(link.uri)
        if (link.mimeType != null) intent.setDataAndType(data, link.mimeType) else intent.data = data
        val pkg = link.packageName
        if (pkg != null) {
            intent.setPackage(pkg)
            link.activity?.let { intent.component = ComponentName(pkg, it) }
        }
        if (link.mimeType != null && intent.resolveActivity(context.packageManager) == null) return false
        return start(intent)
    }

    fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private companion object {
        const val TAG = "HaloTV"
    }
}
