package com.restorationai.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EquipmentSizingTest {

    @Test
    fun class2Room_matchesWebAppFormula() {
        // 12 x 15 x 8 = 1440 CF; Class 2 factor 50 -> 29 PPD -> 1 dehu at 110 PPD
        val r = EquipmentSizing.calculate(12.0, 15.0, 8.0, waterClass = 2, waterCategory = 1)
        assertEquals(1440.0, r.cubicFeet, 0.01)
        assertEquals(50, r.classFactor)
        assertEquals(29, r.requiredPpd)
        assertEquals(1, r.dehumidifiers)
        // 180 SF: 1 per 70 -> 3, 1 per 50 -> 4, 1 per 60 -> 3
        assertEquals(3, r.airMoversMin)
        assertEquals(4, r.airMoversMax)
        assertEquals(3, r.airMoversTarget)
        assertFalse(r.containmentSuggested)
    }

    @Test
    fun largeClass3Cat3Room_needsSeveralDehusAndScrubber() {
        // 40 x 30 x 9 = 10800 CF; Class 3 factor 40 -> 270 PPD -> 3 dehus at 110
        val r = EquipmentSizing.calculate(40.0, 30.0, 9.0, waterClass = 3, waterCategory = 3)
        assertEquals(270, r.requiredPpd)
        assertEquals(3, r.dehumidifiers)
        // 6 ACH: 10800 * 6 / 60 = 1080 CFM -> 3 scrubbers at 500
        assertEquals(1080, r.scrubberCfm)
        assertEquals(3, r.scrubbers)
        assertTrue(r.containmentSuggested)
        assertTrue(r.summary().contains("3 dehus (270 PPD)"))
    }

    @Test
    fun classFactors() {
        assertEquals(100, EquipmentSizing.classFactor(1))
        assertEquals(50, EquipmentSizing.classFactor(2))
        assertEquals(40, EquipmentSizing.classFactor(3))
        assertEquals(40, EquipmentSizing.classFactor(4))
    }

    @Test
    fun lowCeiling_usesTheEnteredHeight() {
        // 20 x 30 crawlspace, 3 ft: 1800 CF; Class 3 factor 40 -> 45 PPD
        val r = EquipmentSizing.calculate(20.0, 30.0, 3.0, waterClass = 3, waterCategory = 1)
        assertEquals(1800.0, r.cubicFeet, 0.01)
        assertEquals(45, r.requiredPpd)
    }

    @Test
    fun class4_isMarkedSpecialtyDrying() {
        assertTrue(EquipmentSizing.calculate(10.0, 10.0, 8.0, waterClass = 4, waterCategory = 1).specialtyDrying)
        assertFalse(EquipmentSizing.calculate(10.0, 10.0, 8.0, waterClass = 3, waterCategory = 1).specialtyDrying)
    }

    @Test
    fun forRoom_usesWidthLengthCeilingAndWaterRating() {
        val room = RoomEntity(projectId = 1, name = "Den", widthFt = 12, heightFt = 15, ceilingHeightFt = 8.0, waterCategory = 3, waterClass = 2)
        assertEquals(EquipmentSizing.calculate(12.0, 15.0, 8.0, waterClass = 2, waterCategory = 3), EquipmentSizing.forRoom(room))
    }

    @Test
    fun summary_usesSingularWordsForOneUnit() {
        val r = EquipmentSizing.calculate(3.0, 3.0, 8.0, waterClass = 1, waterCategory = 2)
        assertEquals("1 dehu (1 PPD), 1 air mover, 1 scrubber (8 CFM at 6 ACH)", r.summary())
    }

    @Test
    fun tinyRoom_stillGetsOneOfEach() {
        val r = EquipmentSizing.calculate(3.0, 3.0, 8.0, waterClass = 1, waterCategory = 1)
        assertEquals(1, r.dehumidifiers)
        assertEquals(1, r.airMoversMin)
        assertEquals(1, r.airMoversMax)
    }
}
