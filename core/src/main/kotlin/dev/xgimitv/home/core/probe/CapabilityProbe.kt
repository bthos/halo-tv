package dev.xgimitv.home.core.probe

import dev.xgimitv.home.core.profile.DeviceProfile

enum class QuickAction { HDMI, SETTINGS }

/** What the Android adapter saw on the device; the rules below turn it into offers. */
data class ProbeFacts(
    val hdmiHandlers: Int,
    val settingsResolvable: Boolean,
    val leanbackApps: Set<String>,
    val launcherOnlyApps: Set<String>,
    val homeCandidates: List<String>,
)

data class Capabilities(
    val quickActions: Set<QuickAction>,
    val seedPackages: Set<String>,
    val homeCandidates: List<String>,
)

object CapabilityProbe {
    /** Factory and aging-test apps have a launcher entry but are not for the user; they are never seeded into the dock. */
    val NEVER_SEEDED: Set<String> = setOf("com.xgimi.minitvfactory", "com.xgimi.burnin")

    /** HDMI is offered only with a profile action and at least one handler; settings only when the intent resolves. */
    fun decide(facts: ProbeFacts, profile: DeviceProfile): Capabilities {
        val actions = buildSet {
            if (profile.input.action != null && facts.hdmiHandlers >= 1) add(QuickAction.HDMI)
            if (facts.settingsResolvable) add(QuickAction.SETTINGS)
        }
        val seeds = facts.launcherOnlyApps - facts.leanbackApps - NEVER_SEEDED
        return Capabilities(actions, seeds, facts.homeCandidates)
    }
}
