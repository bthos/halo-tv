package dev.xgimitv.home.core.profile

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Device profiles by identity. [select] never fails: an unknown device gets the `generic` profile. */
class ProfileRegistry(val profiles: List<DeviceProfile>) {
    init {
        require(profiles.any { it.id == GENERIC_ID }) { "the registry needs a profile with id '$GENERIC_ID'" }
    }

    /**
     * Level order: product name, then device, then model, then `generic`. Matching ignores case; the SDK must lie in the
     * profile's range; within a level the narrowest SDK range wins.
     */
    fun select(props: DeviceProps): DeviceProfile {
        val levels: List<Pair<String?, (ProfileMatch) -> List<String>>> = listOf(
            props.productName to ProfileMatch::productNames,
            props.device to ProfileMatch::devices,
            props.model to ProfileMatch::models,
        )
        for ((value, names) in levels) {
            if (value == null) continue
            val hit = profiles
                .filter { p -> names(p.match).any { it.equals(value, ignoreCase = true) } && props.sdk in p.match.sdkMin..p.match.sdkMax }
                .minByOrNull { it.match.sdkMax.toLong() - it.match.sdkMin }
            if (hit != null) return hit
        }
        return profiles.first { it.id == GENERIC_ID }
    }

    companion object {
        const val GENERIC_ID = "generic"
        const val SCHEMA = 1

        private val json = Json { ignoreUnknownKeys = true }

        /** One profile file (schema 1). Throws [ProfileException] for broken JSON, a missing id, an unknown strategy or another schema. */
        fun parse(text: String): DeviceProfile {
            val dto = try {
                json.decodeFromString<ProfileDto>(text)
            } catch (e: SerializationException) {
                throw ProfileException("profile is not valid: ${e.message}", e)
            }
            if (dto.schema != SCHEMA) throw ProfileException("unsupported profile schema ${dto.schema} (expected $SCHEMA)")
            val strategy = HomeStrategy.fromJson(dto.home.strategy)
                ?: throw ProfileException("unknown home strategy '${dto.home.strategy}' in profile '${dto.id}'")
            return DeviceProfile(
                id = dto.id,
                verified = dto.verified,
                match = ProfileMatch(dto.match.productName, dto.match.device, dto.match.model, dto.match.sdkMin, dto.match.sdkMax),
                home = HomeSpec(strategy, dto.home.stockPkgs, dto.home.directBootAware),
                input = InputSpec(dto.input.action?.takeIf { it.isNotBlank() }, dto.input.component?.takeIf { it.isNotBlank() }),
                protectedPackages = dto.protectedPackages,
            )
        }
    }
}

@Serializable
private class ProfileDto(
    val schema: Int,
    val id: String,
    val verified: Boolean = false,
    val match: MatchDto = MatchDto(),
    val home: HomeDto = HomeDto(),
    val input: InputDto = InputDto(),
    @SerialName("protected") val protectedPackages: List<String> = emptyList(),
)

@Serializable
private class MatchDto(
    @SerialName("product_name") val productName: List<String> = emptyList(),
    val device: List<String> = emptyList(),
    val model: List<String> = emptyList(),
    @SerialName("sdk_min") val sdkMin: Int = 0,
    @SerialName("sdk_max") val sdkMax: Int = Int.MAX_VALUE,
)

@Serializable
private class HomeDto(
    val strategy: String = "keep-stock",
    @SerialName("stock_pkgs") val stockPkgs: List<String> = emptyList(),
    @SerialName("direct_boot_aware") val directBootAware: Boolean = false,
)

@Serializable
private class InputDto(val action: String? = null, val component: String? = null)
