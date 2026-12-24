package dev.xgimitv.home.core.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where focus goes when a level is rebuilt: the same item by id (AC-12), else its neighbour (AC-14). */
class SpotTest {
    private val rows = listOf(
        Row("live", listOf("la1", "la2", "24h")),
        Row("series", listOf("a", "b", "c", "d")),
        Row("films", listOf("x", "y")),
    )

    @Test
    fun theSameItemIsFoundAfterTheListReorders() {
        val spot = Spot(id = "c", row = "series", rowIndex = 1, index = 2)
        val reordered = listOf(rows[2], rows[0], Row("series", listOf("c", "a", "b", "d")))
        assertEquals(Place(row = 2, index = 0), spot.find(reordered))
    }

    @Test
    fun anItemListedInTwoRowsReturnsToItsOwnRow() {
        val twice = listOf(Row("news", listOf("24h", "la1")), Row("sport", listOf("tdp", "24h")))
        assertEquals(Place(1, 1), Spot(id = "24h", row = "sport", rowIndex = 1, index = 1).find(twice))
        assertEquals(Place(0, 0), Spot(id = "24h", row = "news", rowIndex = 0, index = 0).find(twice))
        assertEquals(Place(0, 1), Spot(id = "la1", row = "gone", rowIndex = 1, index = 0).find(twice), "moved to another row")
    }

    @Test
    fun aMissingItemGivesTheOneNowInItsPlaceOrTheLast() {
        assertEquals(Place(1, 1), Spot(id = "gone", row = "series", rowIndex = 1, index = 1).find(rows))
        assertEquals(Place(1, 3), Spot(id = "gone", row = "series", rowIndex = 1, index = 9).find(rows))
        // The row is looked up by key, not by where it used to be.
        assertEquals(Place(2, 1), Spot(id = "gone", row = "films", rowIndex = 0, index = 1).find(rows))
    }

    @Test
    fun aMissingRowGivesTheRowNowInItsPlace() {
        assertEquals(Place(1, 2), Spot(id = "q", row = "kids", rowIndex = 1, index = 2).find(rows))
        assertEquals(Place(2, 1), Spot(id = "q", row = "kids", rowIndex = 7, index = 3).find(rows), "both clamped to the last")
        val emptied = listOf(rows[0], Row("series", emptyList()), rows[2])
        assertEquals(Place(2, 0), Spot(id = "q", row = "series", rowIndex = 2, index = 0).find(emptied))
    }

    @Test
    fun nothingLeftGivesNoPlace() {
        val spot = Spot(id = "a", row = "series", rowIndex = 1, index = 2)
        assertNull(spot.find(emptyList()))
        assertNull(spot.find(listOf(Row("series", emptyList()))))
    }

    @Test
    fun outOfRangeNumbersAreClamped() {
        assertEquals(Place(0, 0), Spot(row = "gone", rowIndex = -4, index = -7).find(rows))
        assertEquals(Place(2, 1), Spot(row = "gone", rowIndex = Int.MAX_VALUE, index = Int.MAX_VALUE).find(rows))
        assertEquals(Place(1, 0), Spot(row = "series", rowIndex = 1, index = Int.MIN_VALUE).find(rows))
    }
}
