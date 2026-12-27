package dev.xgimitv.home.core.system

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccessibilitySettingsTest {
    private val pkg = "dev.xgimitv.home"
    private val cls = "dev.xgimitv.home.service.HomeKeyService"
    private val projectivy =
        "com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService" // read from the XK03H

    @Test
    fun emptyValuesMeanDisabled() {
        for (raw in listOf(null, "", "null", "  ")) {
            assertFalse(AccessibilitySettings.isEnabled(raw, pkg, cls), "raw=$raw")
        }
    }

    @Test
    fun recognisesFullAndShortComponentNames() {
        assertTrue(AccessibilitySettings.isEnabled("$pkg/$cls", pkg, cls))
        assertTrue(AccessibilitySettings.isEnabled("$pkg/.service.HomeKeyService", pkg, cls))
        assertTrue(AccessibilitySettings.isEnabled("$projectivy:$pkg/$cls", pkg, cls))
        assertFalse(AccessibilitySettings.isEnabled(projectivy, pkg, cls))
    }

    @Test
    fun aListedServiceIsStuckWhileAccessibilityIsOff() {
        val listed = "$projectivy:$pkg/$cls"
        assertEquals(ServiceState.OFF, AccessibilitySettings.state(false, projectivy, pkg, cls))
        assertEquals(ServiceState.OFF, AccessibilitySettings.state(true, projectivy, pkg, cls))
        assertEquals(ServiceState.STUCK, AccessibilitySettings.state(false, listed, pkg, cls))
        assertEquals(ServiceState.ON, AccessibilitySettings.state(true, listed, pkg, cls))
    }

    @Test
    fun addingToNothingYieldsJustOurService() {
        assertEquals("$pkg/$cls", AccessibilitySettings.add("null", pkg, cls))
        assertEquals("$pkg/$cls", AccessibilitySettings.add(null, pkg, cls))
    }

    @Test
    fun addingKeepsEveryExistingServiceInOrder() {
        assertEquals("$projectivy:$pkg/$cls", AccessibilitySettings.add(projectivy, pkg, cls))
    }

    @Test
    fun addingTwiceDoesNotDuplicate() {
        val once = AccessibilitySettings.add(projectivy, pkg, cls)
        assertEquals(once, AccessibilitySettings.add(once, pkg, cls))
        val shortForm = "$projectivy:$pkg/.service.HomeKeyService"
        assertEquals(shortForm, AccessibilitySettings.add(shortForm, pkg, cls))
    }

    @Test
    fun removingLeavesTheOthers() {
        assertEquals(projectivy, AccessibilitySettings.remove("$projectivy:$pkg/$cls", pkg, cls))
    }

    @Test
    fun removingTheLastServiceReturnsNullSoTheSettingCanBeDeleted() {
        assertNull(AccessibilitySettings.remove("$pkg/$cls", pkg, cls))
        assertNull(AccessibilitySettings.remove(null, pkg, cls))
    }
}
