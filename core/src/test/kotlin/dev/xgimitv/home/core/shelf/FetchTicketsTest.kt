package dev.xgimitv.home.core.shelf

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FetchTicketsTest {
    @Test
    fun aRefreshStartedBeforeANewerListCannotWriteOverIt() {
        val tickets = FetchTickets<String>()
        val refresh = tickets.current("own")
        assertTrue(tickets.isCurrent("own", refresh))
        tickets.supersede("own")
        assertFalse(tickets.isCurrent("own", refresh))
        assertTrue(tickets.isCurrent("own", tickets.current("own")))
    }
}
