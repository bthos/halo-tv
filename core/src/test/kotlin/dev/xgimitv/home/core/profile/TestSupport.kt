package dev.xgimitv.home.core.profile

import java.io.File

/** Builds profile JSON in the v1 schema. Tests go through [ProfileRegistry.parse], so only the JSON contract is pinned. */
fun profileJson(
    id: String,
    product: List<String> = emptyList(),
    device: List<String> = emptyList(),
    model: List<String> = emptyList(),
    sdkMin: Int = 28,
    sdkMax: Int = 99,
    strategy: String = "keep-stock",
    stock: List<String> = emptyList(),
    protectedPkgs: List<String> = emptyList(),
    directBootAware: Boolean = false,
    inputAction: String? = null,
    schema: Int = 1,
): String {
    fun arr(xs: List<String>) = xs.joinToString(",", "[", "]") { "\"$it\"" }
    val input = if (inputAction == null) "{}" else """{"action":"$inputAction"}"""
    return """{"schema":$schema,"id":"$id",""" +
        """"match":{"product_name":${arr(product)},"device":${arr(device)},"model":${arr(model)},"sdk_min":$sdkMin,"sdk_max":$sdkMax},""" +
        """"home":{"strategy":"$strategy","stock_pkgs":${arr(stock)},"direct_boot_aware":$directBootAware},""" +
        """"input":$input,"protected":${arr(protectedPkgs)}}"""
}

fun profilesDir(): File = File(System.getProperty("profilesDir") ?: error("system property profilesDir is not set"))

fun loadShippedProfiles(): List<DeviceProfile> =
    profilesDir().listFiles { f -> f.extension == "json" }!!
        .sortedBy { it.name }
        .map { ProfileRegistry.parse(it.readText()) }
