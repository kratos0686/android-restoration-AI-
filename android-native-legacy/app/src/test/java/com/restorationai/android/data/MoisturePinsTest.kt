package com.restorationai.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoisturePinsTest {

    private fun point(material: String, location: String, value: Double, at: Long, x: Double? = null, y: Double? = null, goal: Double = 12.0) =
        MoisturePointEntity(projectId = 1, roomId = 1, material = material, location = location, value = value, dryGoal = goal, dateRecorded = at, pinX = x, pinY = y)

    @Test
    fun statusBands() {
        assertEquals(MoisturePins.Status.DRY, MoisturePins.status(12.0, 12.0))
        assertEquals(MoisturePins.Status.DRYING, MoisturePins.status(22.0, 12.0))
        assertEquals(MoisturePins.Status.WET, MoisturePins.status(22.1, 12.0))
    }

    @Test
    fun storedPinNumbersStayAndOldReadingsAreNumberedAfterThem() {
        val spots = MoisturePins.spots(
            listOf(
                point("Drywall", "N", 30.0, at = 100).copy(spotNumber = 1),
                point("Tile", "E", 20.0, at = 300).copy(spotNumber = 3),
                point("Drywall", "N", 25.0, at = 400).copy(spotNumber = 1),
                point("Carpet", "W", 40.0, at = 50)
            )
        )
        assertEquals(listOf(1, 3, 4), spots.map { it.number })
        assertEquals(listOf("Drywall", "Tile", "Carpet"), spots.map { it.material })
        assertEquals(listOf(25.0, 30.0), spots.first().history.map { it.value })
    }

    @Test
    fun anUnnumberedReadingJoinsTheNumberedPinAtTheSameSpot() {
        val spots = MoisturePins.spots(
            listOf(
                point("Drywall", "N", 30.0, at = 100),
                point("Drywall", "N", 25.0, at = 200).copy(spotNumber = 2)
            )
        )
        assertEquals(listOf(2), spots.map { it.number })
        assertEquals(listOf(25.0, 30.0), spots.single().history.map { it.value })
    }

    @Test
    fun spotsAreNumberedByFirstReadingAndKeepHistoryNewestFirst() {
        val spots = MoisturePins.spots(
            listOf(
                point("Drywall", "N", 30.0, at = 100, x = 0.2, y = 0.3),
                point("Concrete", "Slab", 8.0, at = 50, x = 0.5, y = 0.5),
                point("Drywall", "N", 18.0, at = 300)
            )
        )
        assertEquals(2, spots.size)
        assertEquals("Concrete", spots[0].material)
        assertEquals(1, spots[0].number)
        val drywall = spots[1]
        assertEquals(2, drywall.number)
        assertEquals(listOf(18.0, 30.0), drywall.history.map { it.value })
        // A re-read without a position keeps the pin where the first reading put it.
        assertEquals(0.2, drywall.x!!, 0.0)
        assertEquals(0.3, drywall.y!!, 0.0)
        assertEquals(MoisturePins.Status.DRYING, drywall.status)
    }

    @Test
    fun unplacedSpotIsNotPinnedAndEdgesAreClamped() {
        val spots = MoisturePins.spots(
            listOf(
                point("Subfloor", "Center", 40.0, at = 1),
                point("Drywall", "Corner", 40.0, at = 2, x = 0.0, y = 1.0)
            )
        )
        assertFalse(spots[0].isPinned)
        assertNull(spots[0].x)
        assertTrue(spots[1].isPinned)
        assertEquals(MoisturePins.EDGE, spots[1].x!!, 1e-9)
        assertEquals(1.0 - MoisturePins.EDGE, spots[1].y!!, 1e-9)
    }

    @Test
    fun hitFindsNearestPinInsideRadiusOnly() {
        val spots = MoisturePins.spots(
            listOf(
                point("A", "1", 30.0, at = 1, x = 0.2, y = 0.2),
                point("B", "2", 30.0, at = 2, x = 0.25, y = 0.2),
                point("C", "3", 30.0, at = 3)
            )
        )
        assertEquals("B", MoisturePins.hit(spots, 0.24, 0.2, 0.05, 0.05)?.material)
        assertNull(MoisturePins.hit(spots, 0.8, 0.8, 0.05, 0.05))
    }

    @Test
    fun countsByStatus() {
        val spots = MoisturePins.spots(
            listOf(
                point("A", "1", 40.0, at = 1),
                point("B", "2", 15.0, at = 2),
                point("C", "3", 10.0, at = 3),
                point("D", "4", 9.0, at = 4)
            )
        )
        val c = MoisturePins.counts(spots)
        assertEquals(1, c[MoisturePins.Status.WET])
        assertEquals(1, c[MoisturePins.Status.DRYING])
        assertEquals(2, c[MoisturePins.Status.DRY])
    }
}
