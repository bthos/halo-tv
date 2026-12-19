package dev.xgimitv.home.core.profile

/** What `getprop` reported on the device. Any identity field can be missing. */
data class DeviceProps(val productName: String?, val device: String?, val model: String?, val sdk: Int)

/** How the stock home is dealt with. JSON spelling is [json]. */
enum class HomeStrategy(val json: String) {
    /** Install ours next to the stock home and touch nothing else (the profile for an unverified device). */
    KEEP_STOCK("keep-stock"),

    /** Disable the stock home for user 0 (reversible with `pm enable`). */
    DISABLE_USER("disable-user"),

    /** Uninstall the stock home for user 0, keeping its data (reversible with `install-existing`). */
    UNINSTALL_USER("uninstall-user"),

    /** Leave the stock home alone and take the HOME key through our accessibility service. */
    REDIRECT_ONLY("redirect-only"),
    ;

    companion object {
        fun fromJson(text: String): HomeStrategy? = entries.firstOrNull { it.json == text }
    }
}

data class ProfileMatch(
    val productNames: List<String>,
    val devices: List<String>,
    val models: List<String>,
    val sdkMin: Int,
    val sdkMax: Int,
)

data class HomeSpec(val strategy: HomeStrategy, val stockPkgs: List<String>, val directBootAware: Boolean)

/** The device's own input route: [action] resolves to the vendor's input player, [component] names it when known. */
data class InputSpec(val action: String?, val component: String?)

data class DeviceProfile(
    val id: String,
    val verified: Boolean,
    val match: ProfileMatch,
    val home: HomeSpec,
    val input: InputSpec,
    val protectedPackages: List<String>,
)

class ProfileException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
