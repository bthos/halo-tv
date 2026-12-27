package dev.xgimitv.home.core.system

/** A special access the user grants on the TV; one row of «Доступы» each. */
enum class AccessId { HOME, MEDIA, SCREENSAVER }

/** A system screen that grants or withdraws an access. [SETTINGS] is the one every device has. */
enum class SystemScreen { HOME_ROLE, HOME_CHOOSER, ACCESSIBILITY, NOTIFICATION_ACCESS, SCREENSAVER, SETTINGS }

/**
 * [screens] is what OK opens, the best first; the first one the device has wins. [stuck]: off although the switch in
 * Settings shows On, see [ServiceState.STUCK].
 */
data class AccessRow(val id: AccessId, val on: Boolean, val screens: List<SystemScreen>, val stuck: Boolean = false)

/** What the Android adapter saw. [homeIsOurs]: the system resolves HOME to this launcher. */
data class AccessFacts(
    val homeIsOurs: Boolean,
    val homeKeyService: ServiceState,
    val systemHomeOutranks: Boolean,
    val homeRoleAvailable: Boolean,
    val homeRoleHeld: Boolean,
    val mediaGranted: Boolean,
    /** Halo TV is the system screensaver; null when the device has no screen to choose one, so there is no row. */
    val screensaver: Boolean? = null,
)

object AccessRows {
    fun of(facts: AccessFacts): List<AccessRow> = listOfNotNull(home(facts), media(facts), screensaver(facts))

    private fun home(facts: AccessFacts): AccessRow {
        val serviceOn = facts.homeKeyService == ServiceState.ON
        val on = facts.homeIsOurs || serviceOn
        val stuck = !on && facts.homeKeyService == ServiceState.STUCK
        val screen = when {
            serviceOn || stuck -> SystemScreen.ACCESSIBILITY
            facts.homeIsOurs -> SystemScreen.HOME_CHOOSER
            // The role does not help against a higher priority, and asking again for a held role does nothing.
            facts.systemHomeOutranks || facts.homeRoleHeld -> SystemScreen.ACCESSIBILITY
            facts.homeRoleAvailable -> SystemScreen.HOME_ROLE
            else -> SystemScreen.HOME_CHOOSER
        }
        val next = if (screen == SystemScreen.HOME_ROLE) listOf(screen, SystemScreen.HOME_CHOOSER) else listOf(screen)
        return AccessRow(AccessId.HOME, on, next + SystemScreen.SETTINGS, stuck)
    }

    private fun media(facts: AccessFacts) =
        AccessRow(AccessId.MEDIA, facts.mediaGranted, listOf(SystemScreen.NOTIFICATION_ACCESS, SystemScreen.SETTINGS))

    private fun screensaver(facts: AccessFacts): AccessRow? = facts.screensaver?.let {
        AccessRow(AccessId.SCREENSAVER, it, listOf(SystemScreen.SCREENSAVER, SystemScreen.SETTINGS))
    }

    /**
     * Where focus goes after the screen [opened] led to: it stays while that access is still off, otherwise it moves to
     * the next row that is off. Null when everything is on.
     */
    fun focusAfter(rows: List<AccessRow>, opened: AccessId): AccessId? {
        val from = rows.indexOfFirst { it.id == opened }.coerceAtLeast(0)
        return rows.indices.map { rows[(from + it) % rows.size] }.firstOrNull { !it.on }?.id
    }

    /** Android TV answers settings it does not have with a stub that only says so: the same as no screen. */
    fun isStub(packageName: String): Boolean = packageName.endsWith(".frameworkpackagestubs")
}
