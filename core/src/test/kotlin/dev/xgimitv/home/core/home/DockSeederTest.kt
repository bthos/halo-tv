package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

/** The dock is spine: seeded once from the probe at first run, then frozen, so a position never changes under the thumb (UX-R2). */
class DockSeederTest {
    private val seeds = setOf("com.xgimi.filemanager", "com.xgimi.gallery", "org.xbmc.kodi")
    private val installed = seeds + "com.plexapp.android"

    @Test
    fun anEmptyUnseededDockIsSeededOnceInPackageNameOrder() {
        val r = DockSeeder.seed(emptyList(), seeded = false, seedPackages = seeds, installed = installed, hidden = emptySet())
        assertEquals(listOf("com.xgimi.filemanager", "com.xgimi.gallery", "org.xbmc.kodi"), r.dock)
        assertEquals(true, r.seeded)
    }

    @Test
    fun seedsAreCappedAtSixSkipUninstalledAndHiddenApps() {
        val many = (1..9).map { "app.p$it" }.toSet() + "gone.app" + "hidden.app"
        val r = DockSeeder.seed(emptyList(), false, many, installed = many - "gone.app", hidden = setOf("hidden.app"))
        assertEquals((1..6).map { "app.p$it" }, r.dock)
    }

    @Test
    fun aDockTheUserAlreadyHasIsNeverTouchedButIsMarkedSeeded() {
        val r = DockSeeder.seed(listOf("com.plexapp.android"), seeded = false, seedPackages = seeds, installed = installed, hidden = emptySet())
        assertEquals(listOf("com.plexapp.android"), r.dock)
        assertEquals(true, r.seeded)
    }

    @Test
    fun onceSeededAnEmptiedDockStaysEmpty() {
        val r = DockSeeder.seed(emptyList(), seeded = true, seedPackages = seeds, installed = installed, hidden = emptySet())
        assertEquals(emptyList(), r.dock)
        assertEquals(true, r.seeded)
    }
}
