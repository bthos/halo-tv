package dev.xgimitv.home.core.status

import dev.xgimitv.home.core.text.RuText

/** Declaration order is the priority order. */
enum class ChipId { MIC, HA_RELINK, HA_OFFLINE, WALL, LOG, WARM }

enum class ChipTone { WARN, NEUTRAL, OK }

/** What OK on the chip opens. */
enum class ChipTarget { NONE, HA_STATUS, CALIBRATION, LOG }

data class StatusChip(val id: ChipId, val text: String, val tone: ChipTone, val target: ChipTarget)

/** [NO_COMMANDS]: sending works, the command channel does not; said on S4a and in Settings, not on Home. */
enum class HaLinkState { NOT_CONFIGURED, LINKED, RELINK_NEEDED, UNREACHABLE, NO_COMMANDS }

/** Plain facts from the adapter; the strip is a function of them. */
data class StatusInputs(
    val micLive: Boolean = false,
    val haLink: HaLinkState = HaLinkState.NOT_CONFIGURED,
    val haOfflineSinceMs: Long? = null,
    val wallCalibrated: Boolean = true,
    val logCount: Int = 0,
    val screenOnAtMs: Long? = null,
    val powerSourceSeen: Boolean = false,
)

/** [chips] are the ones shown (at most [StatusChips.MAX]); [overflow] counts the ones that did not fit. */
data class ChipRow(val chips: List<StatusChip>, val overflow: Int)

object StatusChips {
    const val MAX = 3
    const val WARM_WINDOW_MS = 5 * 60_000L

    /** Chips in priority order, capped at [MAX]. The microphone has top priority, so a live microphone is never dropped (UX-R9). */
    fun build(inputs: StatusInputs, nowMs: Long): ChipRow {
        val all = ChipId.entries.mapNotNull { chip(it, inputs, nowMs) }
        return ChipRow(all.take(MAX), (all.size - MAX).coerceAtLeast(0))
    }

    private fun chip(id: ChipId, i: StatusInputs, nowMs: Long): StatusChip? = when (id) {
        ChipId.MIC ->
            if (i.micLive) StatusChip(id, "Микрофон включён", ChipTone.WARN, ChipTarget.NONE) else null

        ChipId.HA_RELINK ->
            if (i.haLink == HaLinkState.RELINK_NEEDED) {
                StatusChip(id, "Home Assistant: нужна повторная привязка", ChipTone.WARN, ChipTarget.HA_STATUS)
            } else {
                null
            }

        ChipId.HA_OFFLINE ->
            if (i.haLink == HaLinkState.UNREACHABLE) {
                val since = i.haOfflineSinceMs?.let { " · ${RuText.age((nowMs - it).coerceAtLeast(0))}" }.orEmpty()
                StatusChip(id, "Home Assistant: нет связи$since", ChipTone.WARN, ChipTarget.HA_STATUS)
            } else {
                null
            }

        ChipId.WALL ->
            if (!i.wallCalibrated) StatusChip(id, "Стена не настроена", ChipTone.WARN, ChipTarget.CALIBRATION) else null

        ChipId.LOG ->
            if (i.logCount > 0) StatusChip(id, "${i.logCount} в журнале", ChipTone.NEUTRAL, ChipTarget.LOG) else null

        ChipId.WARM ->
            if (i.powerSourceSeen && i.screenOnAtMs != null && nowMs - i.screenOnAtMs <= WARM_WINDOW_MS) {
                StatusChip(id, "Проектор прогрет", ChipTone.OK, ChipTarget.NONE)
            } else {
                null
            }
    }
}
