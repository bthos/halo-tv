package dev.xgimitv.home.core.launch

/** What OK does on something that opens: an app, a TV input, or an intent URI. Written as `app:<pkg>`, `input:hdmi1..3|av`, `intent:<uri>`. */
sealed interface LaunchAction {
    data class App(val packageName: String) : LaunchAction

    /** [name] is one of [INPUTS], lower case. */
    data class Input(val name: String) : LaunchAction {
        /** What the user reads: `HDMI 2`, `AV`. */
        val label: String
            get() = if (name.startsWith("hdmi")) "HDMI ${name.removePrefix("hdmi")}" else name.uppercase()
    }

    data class Uri(val uri: String) : LaunchAction

    companion object {
        val INPUTS: Set<String> = setOf("hdmi1", "hdmi2", "hdmi3", "av")

        /** Null for anything that is not one of the three kinds; never throws. */
        fun parse(text: String): LaunchAction? {
            val t = text.trim()
            return when {
                t.startsWith("app:") -> t.removePrefix("app:").trim().takeIf { it.isNotEmpty() }?.let(::App)
                t.startsWith("input:") -> t.removePrefix("input:").trim().lowercase().takeIf { it in INPUTS }?.let(::Input)
                t.startsWith("intent:") -> t.removePrefix("intent:").trim().takeIf { it.isNotEmpty() }?.let(::Uri)
                else -> null
            }
        }
    }
}
