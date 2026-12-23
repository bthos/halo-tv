package dev.xgimitv.home.core.screensaver

import dev.xgimitv.home.core.setup.Secret
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-8 and AC-17: the clip list the APK carries, integrity, what to download and what to delete. */
class ClipsTest {
    private val fireSha = "9fac6833089918b78b89be6f99cb79952114172e7e0b35faddbdb30275da3b1d"
    private val lightSha = "b2".repeat(32)
    private val fire = Clip(SceneId.FIRE, Secret("https://example.org/fire.mp4"), 5_599_924, fireSha)
    private val light = Clip(SceneId.SOFT_LIGHT, Secret("https://example.org/light.mp4"), 3_000_000, lightSha)
    private val clips = listOf(fire, light)
    private val mb = 1024L * 1024

    private fun plan(
        files: Map<String, Long> = emptyMap(),
        free: Long = 3000 * mb,
        allowed: Boolean = true,
        online: Boolean = true,
        failures: DecodeFailures = DecodeFailures(),
        version: Int = 7,
        list: List<Clip> = clips,
    ) = ClipPlanner.plan(list, files, free, allowed, online, failures, version)

    @Test
    fun theManifestKeepsGoodEntriesAndNamesTheBadOnes() {
        val parsed = ClipManifestParser.parse(
            """{"schema":1,"clips":[
              {"scene":"fire","url":"https://example.org/fire.mp4?key=s3cret","bytes":5599924,"sha256":"$fireSha"},
              {"scene":"soft_light","bytes":3000000,"sha256":"$lightSha"},
              {"scene":"stars","url":"https://e/x","bytes":1,"sha256":"$lightSha"},
              {"scene":"soft_light","url":"file:///sdcard/x","bytes":1,"sha256":"$lightSha"},
              {"scene":"fire","url":"https://e/x","bytes":0,"sha256":"$fireSha"},
              {"scene":"fire","url":"https://e/x","bytes":10,"sha256":"../../etc"}
            ]}""",
        )
        assertEquals(listOf(SceneId.FIRE, SceneId.SOFT_LIGHT), parsed.clips.map { it.scene })
        assertEquals("https://example.org/fire.mp4?key=s3cret", parsed.clips[0].url?.value)
        assertNull(parsed.clips[1].url)
        assertEquals("$fireSha.mp4", parsed.clips[0].fileName)
        assertEquals(4, parsed.warnings.size, parsed.warnings.toString())
        assertFalse("s3cret" in parsed.toString(), "an address must not reach a log")
    }

    @Test
    fun aBrokenManifestGivesNoClips() {
        assertEquals(emptyList(), ClipManifestParser.parse("nope").clips)
        assertEquals(emptyList(), ClipManifestParser.parse("""{"schema":2,"clips":[]}""").clips)
    }

    @Test
    fun aFileIsAcceptedOnlyWithTheRightSizeAndHash() {
        assertTrue(ClipCheck.matches(fire, fire.bytes, fireSha.uppercase()))
        assertFalse(ClipCheck.matches(fire, fire.bytes - 1, fireSha))
        assertFalse(ClipCheck.matches(fire, fire.bytes, lightSha))
    }

    @Test
    fun missingClipsAreDownloaded() {
        val p = plan()
        assertEquals(clips, p.download)
        assertEquals(mapOf(SceneId.FIRE to ClipState.DOWNLOADING, SceneId.SOFT_LIGHT to ClipState.DOWNLOADING), p.states)
        assertEquals(emptySet(), p.ready)
    }

    @Test
    fun aReadyClipNeedsNoNetworkWhateverTheSwitchesSay() {
        val p = plan(files = mapOf(fire.fileName to fire.bytes), allowed = false, online = false)
        assertEquals(setOf(SceneId.FIRE), p.ready)
        assertEquals(ClipState.DOWNLOAD_OFF, p.states[SceneId.SOFT_LIGHT])
        assertEquals(emptyList(), p.download)
    }

    @Test
    fun offlineAndNoSourceAreToldApart() {
        assertEquals(ClipState.WAITING_NETWORK, plan(online = false).states[SceneId.FIRE])
        val unhosted = plan(list = listOf(fire.copy(url = null)))
        assertEquals(ClipState.NO_SOURCE, unhosted.states[SceneId.FIRE])
        assertEquals(emptyList(), unhosted.download)
    }

    @Test
    fun aDownloadLeavesTwoHundredMegabytesFree() {
        val room = 200 * mb + fire.bytes + light.bytes
        assertEquals(clips, plan(free = room).download)
        val tight = plan(free = room - 1)
        assertEquals(listOf(fire), tight.download)
        assertEquals(ClipState.NO_SPACE, tight.states[SceneId.SOFT_LIGHT])
    }

    @Test
    fun unlistedPartialAndWrongSizedFilesAreDeleted() {
        val p = plan(
            files = mapOf(
                fire.fileName to fire.bytes,
                "$lightSha.part" to 100,
                light.fileName to 100,
                "old.mp4" to 5,
            ),
        )
        assertEquals(setOf("$lightSha.part", light.fileName, "old.mp4"), p.delete)
        assertEquals(listOf(light), p.download)
    }

    @Test
    fun aClipThatDoesNotDecodeIsFetchedAgainOncePerAppVersion() {
        val once = DecodeFailures().record(fireSha, 7)
        assertTrue(fire in plan(failures = once).download)
        val twice = once.record(fireSha, 7)
        val p = plan(failures = twice)
        assertEquals(ClipState.BROKEN, p.states[SceneId.FIRE])
        assertEquals(listOf(light), p.download)
        assertTrue(fire in plan(failures = twice, version = 8).download)
    }
}
