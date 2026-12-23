package dev.xgimitv.home.core.rtve

/**
 * Which catalogue rows the shelf shows. Collection ids rotate, so rows are picked by whole words of their titles; a
 * row RTVE drops is simply absent (AC-15).
 */
object RtveRows {
    private const val LAST_CHANCE = "última oportunidad"
    val DEFAULT_PATTERNS = listOf(LAST_CHANCE, "cine", "series")

    /** A collection is about 240 KB, so a row takes at most two of them. */
    private const val MAX_PER_PATTERN = 2

    fun pick(rows: List<CatalogueRow>, patterns: List<String>): List<RowPick> =
        patterns.mapNotNull { pattern ->
            val word = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(pattern) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
            val matching = rows.filter { word.containsMatchIn(it.title) }.take(MAX_PER_PATTERN)
            if (matching.isEmpty()) return@mapNotNull null
            val expiring = pattern.equals(LAST_CHANCE, ignoreCase = true)
            val label = when {
                expiring -> "Последняя возможность"
                pattern.equals("cine", ignoreCase = true) -> "Кино"
                pattern.equals("series", ignoreCase = true) -> "Сериалы"
                else -> matching.first().title
            }
            RowPick(label, matching.map { it.url }, expiring)
        }.sortedByDescending { it.expiring }
}
