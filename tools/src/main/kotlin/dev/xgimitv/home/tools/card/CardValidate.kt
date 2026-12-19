package dev.xgimitv.home.tools.card

import dev.xgimitv.home.core.launch.LaunchAction
import dev.xgimitv.home.core.tip.CardAction
import dev.xgimitv.home.core.tip.IntentCard
import dev.xgimitv.home.core.tip.IntentCardParser
import java.time.Instant

/** The outcome of `card validate`: the lines to print and the process exit code. */
data class ValidationReport(val exitCode: Int, val lines: List<String>) {
    companion object {
        const val OK = 0
        const val PROBLEMS = 1
    }
}

/**
 * Checks a `cards.json` with the same parser the launcher uses, so what passes here is what Home will load. It reads
 * text and writes nothing; it never touches the device. A card the launcher would drop is a problem: exit code 1.
 */
object CardValidate {
    fun validate(json: String): ValidationReport {
        val result = IntentCardParser.parse(json)
        val lines = buildList {
            add("${result.cards.size} card(s) would load")
            result.cards.forEach { add("  ok: ${describe(it)}") }
            result.warnings.forEach { add("  problem: $it") }
        }
        return ValidationReport(if (result.warnings.isEmpty()) ValidationReport.OK else ValidationReport.PROBLEMS, lines)
    }

    private fun describe(card: IntentCard): String =
        "${card.id} -> ${wire(card.action)}, " +
            "valid ${Instant.ofEpochMilli(card.validFromMs)} .. ${Instant.ofEpochMilli(card.validUntilMs)} (UTC), " +
            "priority ${card.priority}${if (card.now) ", now" else ""}; reason: ${card.reason}"

    private fun wire(action: CardAction): String = when (action) {
        is CardAction.HaTile -> "ha:${action.tileId}"
        is CardAction.Launch -> when (val a = action.action) {
            is LaunchAction.App -> "app:${a.packageName}"
            is LaunchAction.Input -> "input:${a.name}"
            is LaunchAction.Uri -> "intent:${a.uri}"
        }
    }
}
