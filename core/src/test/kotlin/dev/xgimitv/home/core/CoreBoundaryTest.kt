package dev.xgimitv.home.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Architecture guard. `:core` holds every rule the Home path runs (router, focus, builder), so keeping it free of
 * Android and of any network client is what makes "no network on the Home path" (UX-R6, media-shelf AC-1) a property
 * of the build, not of discipline. Adapters that touch Android or the network live in `:launcher`.
 */
class CoreBoundaryTest {
    private val forbidden = listOf("android.", "androidx.", "java.net.", "javax.net.", "java.nio.channels.", "okhttp3.", "io.ktor.", "retrofit2.", "kotlinx.coroutines.android")

    private val sources: List<File> by lazy {
        val root = File(System.getProperty("coreSrcDir") ?: error("system property coreSrcDir is not set"))
        assertTrue(root.isDirectory, "core main sources are missing: $root")
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun coreMainSourcesExist() {
        assertTrue(sources.isNotEmpty(), "no Kotlin sources under :core main")
    }

    @Test
    fun coreImportsNeitherAndroidNorANetworkClient() {
        val offenders = sources.flatMap { f ->
            f.readLines().withIndex()
                .filter { (_, line) -> line.trimStart().startsWith("import ") }
                .filter { (_, line) -> forbidden.any { line.trimStart().removePrefix("import ").startsWith(it) } }
                .map { (i, line) -> "${f.name}:${i + 1}: ${line.trim()}" }
        }
        assertTrue(offenders.isEmpty(), "forbidden imports in :core:\n" + offenders.joinToString("\n"))
    }
}
