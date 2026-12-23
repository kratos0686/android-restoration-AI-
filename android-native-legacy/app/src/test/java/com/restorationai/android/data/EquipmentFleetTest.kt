package com.restorationai.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class EquipmentFleetTest {

    private val hour = 3_600_000L

    private fun unit(amps: Double, circuit: String, rate: Double = 0.0, start: Long = 0L, end: Long? = null, fleetId: Long? = null) =
        EquipmentEntity(projectId = 1, roomId = 1, type = "Dehumidifier", label = "D", startTime = start, endTime = end,
            fleetUnitId = fleetId, circuit = circuit, ampDraw = amps, dailyRate = rate)

    @Test
    fun billedDaysCountsEveryStartedDayAndAtLeastOne() {
        assertEquals(1, EquipmentFleet.billedDays(0, 0))
        assertEquals(1, EquipmentFleet.billedDays(0, 5 * hour))
        assertEquals(1, EquipmentFleet.billedDays(0, 24 * hour))
        assertEquals(2, EquipmentFleet.billedDays(0, 25 * hour))
        assertEquals(1, EquipmentFleet.billedDays(10 * hour, 0))
    }

    @Test
    fun rentalUsesNowForRunningUnitsAndEndTimeForPulledOnes() {
        val running = unit(7.0, "A", rate = 50.0)
        val pulled = unit(7.0, "A", rate = 30.0, end = 49 * hour)
        assertEquals(150.0, EquipmentFleet.rental(running, 72 * hour), 0.001)
        assertEquals(90.0, EquipmentFleet.rental(pulled, 100 * hour), 0.001)
        assertEquals(240.0, EquipmentFleet.jobRental(listOf(running, pulled), 72 * hour), 0.001)
        assertEquals(50.0, EquipmentFleet.dailyRate(listOf(running, pulled)), 0.001)
    }

    @Test
    fun circuitLoadUses12AmpContinuousAnd15AmpBreaker() {
        val circuits = EquipmentFleet.circuits(
            listOf(
                unit(6.0, "Kitchen"), unit(6.0, "Kitchen"),        // 12 A: OK
                unit(7.0, "Hall"), unit(6.0, "Hall"),              // 13 A: near
                unit(8.0, "Garage"), unit(8.0, "Garage"),          // 16 A: over
                unit(0.0, ""),                                      // no circuit
                unit(20.0, "Off", end = 5 * hour)                   // pulled: ignored
            )
        )
        assertEquals(listOf("Garage", "Hall", "Kitchen", EquipmentFleet.NO_CIRCUIT), circuits.map { it.name })
        assertEquals(
            listOf(EquipmentFleet.Load.OVER, EquipmentFleet.Load.NEAR, EquipmentFleet.Load.OK, EquipmentFleet.Load.UNKNOWN),
            circuits.map { it.load }
        )
        assertEquals(16.0, circuits.first().amps, 0.001)
        assertEquals(1, circuits.last().unitsWithoutAmps)
    }

    @Test
    fun circuitNamesMatchWhateverTheCaseOrSpacing() {
        val circuits = EquipmentFleet.circuits(listOf(unit(7.0, "Kitchen breaker 4"), unit(7.0, " kitchen  BREAKER 4 ")))
        assertEquals(1, circuits.size)
        assertEquals("Kitchen breaker 4", circuits.single().name)
        assertEquals(EquipmentFleet.Load.NEAR, circuits.single().load)
    }

    @Test
    fun circuitWithAnUnknownDrawIsNotCalledOk() {
        val circuits = EquipmentFleet.circuits(
            listOf(unit(6.0, "Hall"), unit(0.0, "Hall"), unit(10.0, "Den"), unit(9.0, "Den"), unit(0.0, "Den"))
        )
        assertEquals(EquipmentFleet.Load.UNKNOWN, circuits.single { it.name == "Hall" }.load)
        assertEquals(EquipmentFleet.Load.OVER, circuits.single { it.name == "Den" }.load) // 19 A known is already over
    }

    @Test
    fun inShopLeavesOutUnitsRunningOnAJob() {
        val fleet = listOf(FleetUnitEntity(id = 1, tag = "D-01", type = "Dehumidifier"), FleetUnitEntity(id = 2, tag = "D-02", type = "Dehumidifier"),
            FleetUnitEntity(id = 3, tag = "A-01", type = "Air Mover"))
        val placed = listOf(unit(7.0, "A", fleetId = 1), unit(1.0, "A", fleetId = 3, end = hour))
        assertEquals(listOf(2L, 3L), EquipmentFleet.inShop(fleet, placed).map { it.id })
    }
}
