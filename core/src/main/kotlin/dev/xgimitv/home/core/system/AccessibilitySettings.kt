package dev.xgimitv.home.core.system

/** [STUCK]: listed as enabled, so its switch in Settings shows On, but accessibility is off and it does not run. */
enum class ServiceState { OFF, STUCK, ON }

/**
 * `Settings.Secure.enabled_accessibility_services` is a colon-separated list of components. Our entry must be
 * appended to what is there, never written over it, so a service the user already runs keeps working.
 */
object AccessibilitySettings {
    fun isEnabled(raw: String?, pkg: String, cls: String): Boolean = entries(raw).any { sameComponent(it, pkg, cls) }

    /** [accessibilityEnabled] is `Settings.Secure.accessibility_enabled`: at 0 no listed service is bound. */
    fun state(accessibilityEnabled: Boolean, raw: String?, pkg: String, cls: String): ServiceState = when {
        !isEnabled(raw, pkg, cls) -> ServiceState.OFF
        accessibilityEnabled -> ServiceState.ON
        else -> ServiceState.STUCK
    }

    /** [raw] unchanged (re-joined) when our service is already listed, in any spelling; otherwise [raw] plus ours. */
    fun add(raw: String?, pkg: String, cls: String): String {
        val current = entries(raw)
        val next = if (current.any { sameComponent(it, pkg, cls) }) current else current + "$pkg/$cls"
        return next.joinToString(":")
    }

    /** Null when nothing is left, so the setting can be deleted instead of written empty. */
    fun remove(raw: String?, pkg: String, cls: String): String? =
        entries(raw).filterNot { sameComponent(it, pkg, cls) }.takeIf { it.isNotEmpty() }?.joinToString(":")

    private fun entries(raw: String?): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text == "null") return emptyList()
        return text.split(':').map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** `pkg/.Short` means `pkg/pkg.Short`, the same rule as Android's `ComponentName.unflattenFromString`. */
    private fun sameComponent(entry: String, pkg: String, cls: String): Boolean {
        val slash = entry.indexOf('/')
        if (slash < 0) return false
        val entryPkg = entry.substring(0, slash)
        val entryCls = entry.substring(slash + 1).let { if (it.startsWith(".")) entryPkg + it else it }
        return entryPkg == pkg && entryCls == cls
    }
}
