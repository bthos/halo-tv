package dev.xgimitv.home.core.config

import dev.xgimitv.home.core.launch.LaunchAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConfigParserTest {
    private fun valid(json: String): ConfigResult.Valid = assertIs<ConfigResult.Valid>(ConfigParser.parse(json))

    @Test
    fun minimalConfigGetsDefaults() {
        val c = valid("""{"schema":1}""").config
        assertEquals(emptyList(), c.dock)
        assertEquals(emptySet(), c.hidden)
        assertEquals(emptyMap(), c.renames)
        assertEquals(6, c.columns)
        assertNull(c.openOnStart)
    }

    @Test
    fun fullConfigIsReadAsWritten() {
        val c = valid(
            """{"schema":1,"dock":["a","b"],"hidden":["h"],"renames":{"a":"Alpha"},"columns":5,"open_on_start":"app:org.xbmc.kodi"}""",
        ).config
        assertEquals(listOf("a", "b"), c.dock)
        assertEquals(setOf("h"), c.hidden)
        assertEquals(mapOf("a" to "Alpha"), c.renames)
        assertEquals(5, c.columns)
        assertEquals(LaunchAction.App("org.xbmc.kodi"), c.openOnStart)
    }

    @Test
    fun dockLongerThanSixIsTruncatedWithAWarning() {
        val r = valid("""{"schema":1,"dock":["a","b","c","d","e","f","g"]}""")
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), r.config.dock)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun unknownKeysAreIgnored() {
        valid("""{"schema":1,"future_feature":{"x":1}}""")
    }

    @Test
    fun brokenJsonIsInvalidNotAnException() {
        assertIs<ConfigResult.Invalid>(ConfigParser.parse("{ nope"))
    }

    @Test
    fun unsupportedSchemaIsInvalid() {
        assertIs<ConfigResult.Invalid>(ConfigParser.parse("""{"schema":99}"""))
    }

    @Test
    fun badOpenOnStartNeverBlocksHome() {
        val r = valid("""{"schema":1,"open_on_start":"bogus:thing"}""")
        assertNull(r.config.openOnStart)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun outOfRangeColumnsFallBackToDefaultWithAWarning() {
        val r = valid("""{"schema":1,"columns":99}""")
        assertEquals(6, r.config.columns)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test
    fun blankRenamesAreDropped() {
        val c = valid("""{"schema":1,"renames":{"a":"  ","b":"Bee"}}""").config
        assertEquals(mapOf("b" to "Bee"), c.renames)
    }
}
