package com.restorationai.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MitigationChecklistTest {

    @Test
    fun cat1Class1_skipsContainmentDemoAndPpe() {
        val titles = MitigationChecklist.stepsFor(1, 1).map { it.title }
        assertEquals(6, titles.size)
        assertFalse(titles.any { it.contains("containment") })
        assertFalse(titles.any { it.contains("PPE") })
    }

    @Test
    fun cat3Class4_getsEveryStep() {
        assertEquals(MitigationChecklist.STEPS.size, MitigationChecklist.stepsFor(3, 4).size)
    }

    @Test
    fun stepsComeInPhaseOrder() {
        val phases = MitigationChecklist.stepsFor(3, 3).map { it.phase }
        assertEquals(phases.sorted(), phases)
    }

    @Test
    fun missingTitles_skipsStepsAlreadyOnTheList_ignoringCase() {
        val first = MitigationChecklist.stepsFor(2, 2).first().title
        val missing = MitigationChecklist.missingTitles(2, 2, listOf(first.uppercase(), "Pull baseboards"))
        assertFalse(first in missing)
        assertEquals(MitigationChecklist.stepsFor(2, 2).size - 1, missing.size)
    }

    @Test
    fun jobCategoryAndClass_usesWorstRoom() {
        val rooms = listOf(
            RoomEntity(projectId = 1, name = "Kitchen", widthFt = 10, heightFt = 10, waterCategory = 1, waterClass = 3),
            RoomEntity(projectId = 1, name = "Bath", widthFt = 6, heightFt = 8, waterCategory = 2, waterClass = 1)
        )
        assertEquals(2 to 3, MitigationChecklist.jobCategoryAndClass(rooms))
        assertEquals(1 to 1, MitigationChecklist.jobCategoryAndClass(emptyList()))
    }

    @Test
    fun safetySteps_areRecognisedByTitle() {
        assertTrue(MitigationChecklist.isSafetyStep(" put on ppe: respirator, gloves, suit and eye protection "))
        assertFalse(MitigationChecklist.isSafetyStep("Extract standing and pooled water"))
    }

    @Test
    fun outOfRangeValues_areClamped() {
        assertEquals(MitigationChecklist.stepsFor(3, 1), MitigationChecklist.stepsFor(9, 0))
        assertEquals(MitigationChecklist.stepsFor(1, 4), MitigationChecklist.stepsFor(0, 9))
        assertEquals(MitigationChecklist.stepsFor(1, 1), MitigationChecklist.stepsFor(0, 0))
    }
}
