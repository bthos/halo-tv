package dev.xgimitv.home.core.config

import dev.xgimitv.home.core.rtve.RtveRows
import dev.xgimitv.home.core.setup.Secret
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The `shelf` block of the pushed `config.json` and of the app's private file (media-shelf AC-13, AC-26). */
class ShelfConfigTest {
    private fun valid(json: String) = ConfigParser.parse(json) as ConfigResult.Valid

    private fun shelf(block: String) = valid("""{"schema":1,"shelf":$block}""").config.shelf

    @Test
    fun defaultsForAnEmptyShelfBlock() {
        val c = valid("""{"schema":1}""").config.shelf
        assertNull(c.token)
        assertNull(c.playlist)
        assertEquals("ru-RU", c.language)
        assertEquals("ES", c.region)
        assertTrue(c.rtveEnabled)
        assertEquals(listOf("tv1", "la2", "24h", "dep", "clan"), c.rtveChannels)
        assertEquals(RtveRows.DEFAULT_PATTERNS, c.rtveRows)
        assertEquals(c, shelf("{}"))
    }

    @Test
    fun readsTheShelfBlock() {
        val c = shelf(
            """{"token":" abc123 ","language":"es-ES","region":"GB","providers":{"Netflix":"com.netflix.ninja"},
               "playlist":"http://user:pw@host/list.m3u",
               "rtve":{"enabled":false,"channels":["tv1"],"rowPatterns":["documentales"]}}""",
        )
        assertEquals("abc123", c.token?.value)
        assertEquals("es-ES", c.language)
        assertEquals("GB", c.region)
        assertEquals(mapOf("Netflix" to "com.netflix.ninja"), c.providers)
        assertEquals("http://user:pw@host/list.m3u", c.playlist?.value)
        assertFalse(c.rtveEnabled)
        assertEquals(listOf("tv1"), c.rtveChannels)
        assertEquals(listOf("documentales"), c.rtveRows)
        assertFalse("abc123" in c.toString(), "the token must not print")
        assertFalse("user:pw" in c.toString(), "a playlist address may hold a login")
    }

    @Test
    fun badValuesWarnAndDefault() {
        assertEquals(ShelfConfig(), valid("""{"schema":1,"shelf":"x"}""").config.shelf)
        assertTrue(valid("""{"schema":1,"shelf":"x"}""").warnings.any { "shelf" in it })
        val bad = valid("""{"schema":1,"shelf":{"token":5,"rtve":{"channels":"tv1"}}}""")
        assertNull(bad.config.shelf.token)
        assertEquals(ShelfConfig().rtveChannels, bad.config.shelf.rtveChannels)
        assertTrue(bad.warnings.size >= 2, bad.warnings.toString())
    }

    @Test
    fun onlyThePrivateFileChangesTheKey() {
        val pushed = shelf("""{"token":"old","region":"GB","playlist":"http://pushed/l.m3u"}""")
        val private = valid(ShelfConfig.encodePrivate(token = Secret("new\"quoted"), playlist = null)).config.shelf

        val merged = ShelfConfig.merge(pushed, private)
        assertEquals("new\"quoted", merged.token?.value)
        assertEquals("GB", merged.region)
        assertEquals("http://pushed/l.m3u", merged.playlist?.value)
        assertEquals("old", ShelfConfig.merge(pushed, ShelfConfig()).token?.value)

        val own = valid(ShelfConfig.encodePrivate(token = null, playlist = Secret("http://own/l.m3u"))).config.shelf
        assertEquals("http://own/l.m3u", ShelfConfig.merge(pushed, own).playlist?.value)
    }
}
