package dev.xgimitv.home.core.home

import dev.xgimitv.home.core.TestTime
import dev.xgimitv.home.core.TestTime.DAY
import dev.xgimitv.home.core.rank.LaunchEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/** S3 Приложения: ranked once per wake, A-Я on request, hidden apps and the launcher itself never listed. */
class AppGridTest {
    private val now = TestTime.EVENING
    private val installed = mapOf("a.zeta" to "Зета", "b.alpha" to "Альфа", "c.kodi" to "Kodi", "d.plex" to "Plex", "e.self" to "Halo TV", "f.secret" to "Секрет")

    private fun ids(order: AppOrder, events: List<LaunchEvent> = emptyList()) =
        AppGrid.order(installed, hidden = setOf("f.secret"), exclude = setOf("e.self"), events = events, nowMs = now, order = order).map { it.packageName }

    @Test
    fun alphabeticalPutsLatinBeforeCyrillic() {
        assertEquals(listOf("c.kodi", "d.plex", "b.alpha", "a.zeta"), ids(AppOrder.ALPHA))
    }

    @Test
    fun usageOrderPutsUsedAppsFirstThenTheRestAlphabetically() {
        val events = listOf(LaunchEvent("a.zeta", now - 1 * DAY), LaunchEvent("d.plex", now - 1 * DAY), LaunchEvent("d.plex", now - 2 * DAY))
        assertEquals(listOf("d.plex", "a.zeta", "c.kodi", "b.alpha"), ids(AppOrder.USAGE, events))
    }

    @Test
    fun withNoHistoryUsageOrderIsAlphabetical() {
        assertEquals(ids(AppOrder.ALPHA), ids(AppOrder.USAGE))
    }

    @Test
    fun hiddenAndExcludedAppsNeverAppearEvenWhenUsedOften() {
        val events = List(20) { LaunchEvent("f.secret", now - it * 1000L) } + List(20) { LaunchEvent("e.self", now - it * 1000L) }
        val all = ids(AppOrder.USAGE, events)
        assertEquals(false, "f.secret" in all || "e.self" in all)
    }

    @Test
    fun theGridCarriesTheRenamedLabel() {
        val item = AppGrid.order(mapOf("x.y" to "Моё имя"), emptySet(), emptySet(), emptyList(), now, AppOrder.ALPHA).single()
        assertEquals("Моё имя", item.label)
        assertEquals("app:x.y", item.id)
    }
}
