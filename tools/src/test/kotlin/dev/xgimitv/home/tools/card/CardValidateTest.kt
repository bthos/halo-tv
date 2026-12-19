package dev.xgimitv.home.tools.card

import dev.xgimitv.home.tools.Cli
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `card validate` is the writer's feedback loop: whatever it passes, the launcher loads; whatever the launcher would drop, it flags. */
class CardValidateTest {
    private fun card(id: String = "movie", reason: String = "Вы включили проектор в 21:38") =
        """{"id":"$id","title":"Запустить «Кино»","action":"ha:movie","reason":"$reason","valid_from":1000,"valid_until":9000}"""

    private fun file(vararg cards: String) = """{"schema":1,"cards":[${cards.joinToString(",")}]}"""

    @Test
    fun aCleanFileExitsZeroAndListsEveryCardWithItsReason() {
        val r = CardValidate.validate(file(card()))
        assertEquals(ValidationReport.OK, r.exitCode)
        assertTrue(r.lines.first().startsWith("1 card(s)"))
        assertTrue(r.lines.any { "movie -> ha:movie" in it && "Вы включили проектор в 21:38" in it })
    }

    @Test
    fun aCardTheLauncherWouldDropMakesTheRunFail() {
        val r = CardValidate.validate(file(card(id = "mute", reason = " "), card(id = "kept")))
        assertEquals(ValidationReport.PROBLEMS, r.exitCode)
        assertTrue(r.lines.any { it.startsWith("  problem:") && "mute" in it })
        assertTrue(r.lines.any { "kept" in it && it.startsWith("  ok:") })
    }

    @Test
    fun brokenJsonFailsInsteadOfThrowing() {
        assertEquals(ValidationReport.PROBLEMS, CardValidate.validate("{ nope").exitCode)
    }

    @Test
    fun aByteOrderMarkFromAWindowsEditorDoesNotMakeAGoodFileFail() {
        assertEquals(ValidationReport.OK, CardValidate.validate("\uFEFF" + file(card())).exitCode)
    }

    private class Run(val code: Int, val out: String, val err: String)

    private fun cli(vararg args: String): Run {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val code = Cli.run(args.toList(), PrintStream(out, true, "UTF-8"), PrintStream(err, true, "UTF-8"))
        return Run(code, out.toString("UTF-8"), err.toString("UTF-8"))
    }

    @Test
    fun theCommandReadsTheFileAndAMissingFileIsAUsageLevelError() {
        val path = createTempDirectory("card-validate").resolve("cards.json")
        Files.writeString(path, file(card()), StandardCharsets.UTF_8)
        val ok = cli("card", "validate", path.toString())
        assertEquals(0, ok.code)
        assertTrue("movie" in ok.out)

        val missing = cli("card", "validate", path.resolveSibling("absent.json").toString())
        assertEquals(2, missing.code)
        assertTrue("cannot read" in missing.err)

        assertEquals(2, cli("card").code)
    }
}
