package dev.xgimitv.home.tools.bench

/** One `am start -W` result. */
data class AmStartResult(val launchState: String, val totalTimeMs: Int, val waitTimeMs: Int) {
    /** Only a COLD start with a real TotalTime is a cold-start sample; HOT starts and `UNKNOWN (0)` with 0 ms are not. */
    val usableColdStart: Boolean get() = launchState == "COLD" && totalTimeMs > 0
}

object AmStartParser {
    /** Null when the output is empty, an error, or not `Status: ok`. Tolerates the CRLF line ends adb emits on Windows. */
    fun parse(text: String): AmStartResult? {
        val fields = text.lineSequence()
            .map { it.trim() }
            .mapNotNull { line ->
                val colon = line.indexOf(':')
                if (colon <= 0) null else line.substring(0, colon).trim() to line.substring(colon + 1).trim()
            }
            .toMap()
        if (fields["Status"] != "ok") return null
        val state = fields["LaunchState"] ?: return null
        val total = fields["TotalTime"]?.toIntOrNull() ?: return null
        return AmStartResult(state, total, fields["WaitTime"]?.toIntOrNull() ?: 0)
    }
}

object Stats {
    /** Nearest-rank percentile: the smallest value with at least [p] percent of the samples at or below it. */
    fun percentile(values: List<Int>, p: Int): Int {
        require(values.isNotEmpty()) { "no samples" }
        require(p in 0..100) { "percentile must be 0..100, was $p" }
        val rank = ((p * values.size + 99) / 100).coerceAtLeast(1)
        return values.sorted()[rank - 1]
    }
}

/** Reads `dumpsys meminfo`. */
object MeminfoParser {
    private val pssLine = Regex("""^\s*([\d,]+)K:\s+(\S+)\s+\(pid""")
    private val freeRam = Regex("""Free RAM:\s*([\d,]+)K""")

    /**
     * PSS in KB of the process whose whole name is [processName] (suffix included), from the first
     * "Total PSS by process" section only: the later OOM section repeats processes with other numbers.
     */
    fun processPssKb(text: String, processName: String): Int? {
        var inSection = false
        for (line in text.lineSequence()) {
            val trimmed = line.trim()
            if (!inSection) {
                inSection = trimmed.startsWith("Total PSS by process")
                continue
            }
            if (trimmed.isEmpty() || trimmed.startsWith("Total PSS by")) return null
            val m = pssLine.find(line) ?: continue
            if (m.groupValues[2] == processName) return kb(m.groupValues[1])
        }
        return null
    }

    fun freeRamKb(text: String): Int? = freeRam.find(text)?.let { kb(it.groupValues[1]) }

    private fun kb(digits: String): Int = digits.replace(",", "").toInt()
}
