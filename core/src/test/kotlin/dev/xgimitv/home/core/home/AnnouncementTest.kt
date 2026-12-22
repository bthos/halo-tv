package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals

class AnnouncementTest {
    @Test
    fun anItemSaysLabelStatusPositionAndZone() {
        assertEquals("HDMI 1, нет сигнала, 1 из 3, комната", Announcement.of("HDMI 1", "нет сигнала", 1, 3, Zone.ROOM))
    }

    @Test
    fun anItemWithoutStatusHasNoEmptyPart() {
        assertEquals("Plex, 2 из 8, приложения", Announcement.of("Plex", null, 2, 8, Zone.DOCK))
    }
}
