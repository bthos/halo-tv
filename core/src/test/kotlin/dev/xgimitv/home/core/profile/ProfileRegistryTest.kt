package dev.xgimitv.home.core.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProfileRegistryTest {
    private val generic = ProfileRegistry.parse(profileJson("generic"))

    private fun registry(vararg json: String) =
        ProfileRegistry(listOf(generic) + json.map { ProfileRegistry.parse(it) })

    private fun props(product: String? = null, device: String? = null, model: String? = null, sdk: Int = 30) =
        DeviceProps(product, device, model, sdk)

    @Test
    fun productNameBeatsDeviceAndModel() {
        val r = registry(
            profileJson("by-model", model = listOf("M1")),
            profileJson("by-device", device = listOf("d1")),
            profileJson("by-product", product = listOf("p1")),
        )
        assertEquals("by-product", r.select(props("p1", "d1", "M1")).id)
    }

    @Test
    fun deviceBeatsModel() {
        val r = registry(
            profileJson("by-model", model = listOf("M1")),
            profileJson("by-device", device = listOf("d1")),
        )
        assertEquals("by-device", r.select(props(device = "d1", model = "M1")).id)
    }

    @Test
    fun modelAloneMatches() {
        val r = registry(profileJson("by-model", model = listOf("M1")))
        assertEquals("by-model", r.select(props(model = "M1")).id)
    }

    @Test
    fun unknownDeviceFallsBackToGeneric() {
        val r = registry(profileJson("p", product = listOf("p1")))
        assertEquals("generic", r.select(props("other", "other", "other")).id)
        assertEquals("generic", r.select(props()).id, "all-null props must not crash")
    }

    @Test
    fun matchingIgnoresCase() {
        val r = registry(profileJson("p", product = listOf("Product_Dapeng")))
        assertEquals("p", r.select(props(product = "product_dapeng")).id)
    }

    @Test
    fun sdkOutsideRangeMakesProfileIneligible() {
        val r = registry(profileJson("p", product = listOf("p1"), sdkMin = 34, sdkMax = 34))
        assertEquals("generic", r.select(props(product = "p1", sdk = 30)).id)
        assertEquals("p", r.select(props(product = "p1", sdk = 34)).id)
    }

    @Test
    fun narrowestSdkRangeWinsAtTheSameLevel() {
        val r = registry(
            profileJson("wide", product = listOf("p1"), sdkMin = 28, sdkMax = 99),
            profileJson("narrow", product = listOf("p1"), sdkMin = 30, sdkMax = 31),
        )
        assertEquals("narrow", r.select(props(product = "p1", sdk = 30)).id)
        assertEquals("wide", r.select(props(product = "p1", sdk = 33)).id)
    }

    @Test
    fun registryWithoutGenericIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            ProfileRegistry(listOf(ProfileRegistry.parse(profileJson("p", product = listOf("p1")))))
        }
    }

    @Test
    fun parseRejectsUnknownStrategy() {
        assertFailsWith<ProfileException> { ProfileRegistry.parse(profileJson("p", strategy = "yolo")) }
    }

    @Test
    fun parseRejectsUnsupportedSchema() {
        assertFailsWith<ProfileException> { ProfileRegistry.parse(profileJson("p", schema = 2)) }
    }

    @Test
    fun parseRejectsGarbage() {
        assertFailsWith<ProfileException> { ProfileRegistry.parse("not json") }
    }

    @Test
    fun parsedProfileExposesHomeStrategyAndStockPackages() {
        val p = ProfileRegistry.parse(
            profileJson("p", strategy = "redirect-only", stock = listOf("a.b"), directBootAware = true, inputAction = "x.Y"),
        )
        assertEquals(HomeStrategy.REDIRECT_ONLY, p.home.strategy)
        assertEquals(listOf("a.b"), p.home.stockPkgs)
        assertTrue(p.home.directBootAware)
        assertEquals("x.Y", p.input.action)
    }

    @Test
    fun shippedProfilesParseAndSelectTheObservedXk03h() {
        val registry = ProfileRegistry(loadShippedProfiles())
        // Values read from the unit over ADB on 2026-12-18 (docs/devices/xgimi-xk03h-aiolia.md).
        val picked = registry.select(DeviceProps("aiolia", "xgimigalileo", "XK03H", 30))
        assertEquals("aiolia", picked.id)
        assertEquals(HomeStrategy.REDIRECT_ONLY, picked.home.strategy)
        assertEquals("com.xgimi.action.hdmiPlayer", picked.input.action)
    }

    @Test
    fun shippedZ9xProfileKeepsTheStockHome() {
        val registry = ProfileRegistry(loadShippedProfiles())
        val picked = registry.select(DeviceProps("Product_dapeng", "horse_popular", "XGIMI TV", 34))
        assertEquals("dapeng", picked.id)
        assertEquals(HomeStrategy.KEEP_STOCK, picked.home.strategy)
        assertTrue(picked.home.directBootAware, "disabling com.xgimi.home there leaves a black screen with no ADB")
    }
}
