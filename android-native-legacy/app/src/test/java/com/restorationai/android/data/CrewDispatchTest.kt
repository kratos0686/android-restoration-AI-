package com.restorationai.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CrewDispatchTest {

    private val min = 60_000L
    private fun crew(name: String = "Truck 1") = CrewEntity(id = 1, name = name, leadTech = "Sam", updatedAt = 0)
    private fun job(id: Long, status: String = "Active") =
        ProjectEntity(id = id, name = "Job $id", address = "", latitude = 0.0, longitude = 0.0, notes = "", status = status)

    @Test
    fun dispatchSetsJobAndDueTime() {
        val sent = CrewDispatch.dispatch(crew(), 7, CrewDispatch.Priority.EMERGENCY, "  Extract basement ", now = 1_000)
        assertEquals(CrewDispatch.DISPATCHED, sent.status)
        assertEquals(7L, sent.projectId)
        assertEquals("Extract basement", sent.directive)
        assertEquals(1_000 + 60 * min, CrewDispatch.respondBy(sent))
        assertEquals(10L, CrewDispatch.minutesLeft(sent, 1_000 + 50 * min))
        assertFalse(CrewDispatch.isLate(sent, 1_000 + 60 * min))
        assertTrue(CrewDispatch.isLate(sent, 1_000 + 61 * min))
        assertEquals(-1L, CrewDispatch.minutesLeft(sent, 1_000 + 61 * min - 1))
    }

    @Test
    fun arriveOnlyFromDispatchedAndStopsTheClock() {
        val idle = crew()
        assertSame(idle, CrewDispatch.arrive(idle, 5))
        val onSite = CrewDispatch.arrive(CrewDispatch.dispatch(idle, 2, CrewDispatch.Priority.URGENT, "", 0), 30 * min)
        assertEquals(CrewDispatch.ON_SITE, onSite.status)
        assertEquals(30 * min, onSite.arrivedAt)
        assertNull(CrewDispatch.respondBy(onSite))
        assertFalse(CrewDispatch.isLate(onSite, 999 * min))
    }

    @Test
    fun releaseAndStandDownClearTheJob() {
        val busy = CrewDispatch.dispatch(crew(), 2, CrewDispatch.Priority.STANDARD, "x", 0)
        val free = CrewDispatch.release(busy, 10)
        assertEquals(CrewDispatch.AVAILABLE, free.status)
        assertNull(free.projectId)
        assertEquals("", free.priority)
        val off = CrewDispatch.standDown(busy, 10)
        assertEquals(CrewDispatch.STAND_DOWN, off.status)
        assertNull(off.projectId)
        assertFalse(CrewDispatch.canDispatch(off))
    }

    @Test
    fun jobsWithoutCrewSkipsCoveredAndCompletedJobs() {
        val crews = listOf(
            CrewDispatch.dispatch(crew("A"), 1, CrewDispatch.Priority.STANDARD, "", 0),
            CrewDispatch.standDown(crew("B"), 0).copy(id = 2)
        )
        val open = CrewDispatch.jobsWithoutCrew(listOf(job(1), job(2), job(3, "Completed")), crews)
        assertEquals(listOf(2L), open.map { it.id })
    }

    @Test
    fun boardPutsLateCrewsFirst() {
        val now = 200 * min
        val late = CrewDispatch.dispatch(crew("Late"), 1, CrewDispatch.Priority.EMERGENCY, "", 0).copy(id = 1)
        val onTheWay = CrewDispatch.dispatch(crew("Way"), 2, CrewDispatch.Priority.STANDARD, "", now).copy(id = 2)
        val idle = crew("Idle").copy(id = 3)
        val off = CrewDispatch.standDown(crew("Off"), 0).copy(id = 4)
        val order = CrewDispatch.boardOrder(listOf(off, idle, onTheWay, late), now).map { it.name }
        assertEquals(listOf("Late", "Way", "Idle", "Off"), order)
    }
}
