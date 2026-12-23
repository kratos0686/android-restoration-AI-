package com.restorationai.android.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.util.Locale
import kotlin.math.ceil

/**
 * One machine the company owns, ported from the web app's equipment fleet.
 * Placing it on a job copies its tag, type, amp draw and day rate onto that job's EquipmentEntity,
 * so later edits here don't change what a finished job already billed.
 */
@Entity(tableName = "fleet_units")
data class FleetUnitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Asset tag painted on the unit, e.g. "D-04". */
    val tag: String,
    val type: String, // same choices as EquipmentEntity.type
    val model: String = "",
    val serial: String = "",
    /** Running amps from the nameplate. 0 means not entered. */
    val ampDraw: Double = 0.0,
    /** What the company bills per day on site. 0 means not entered. */
    val dailyRate: Double = 0.0,
    val notes: String = ""
)

/** A running machine with the names of the job and room it's in. */
data class Placement(
    @Embedded val equipment: EquipmentEntity,
    val projectName: String,
    val roomName: String?
)

@Dao
interface FleetDao {
    @Query("SELECT * FROM fleet_units ORDER BY type COLLATE NOCASE ASC, tag COLLATE NOCASE ASC")
    fun getAll(): Flow<List<FleetUnitEntity>>

    @Query("SELECT * FROM fleet_units WHERE id = :id")
    suspend fun get(id: Long): FleetUnitEntity?

    @Insert
    suspend fun insert(unit: FleetUnitEntity): Long

    @Update
    suspend fun update(unit: FleetUnitEntity)

    @Delete
    suspend fun delete(unit: FleetUnitEntity)

    @Query(
        "SELECT e.*, p.name AS projectName, r.name AS roomName FROM equipment e " +
            "JOIN projects p ON p.id = e.projectId LEFT JOIN rooms r ON r.id = e.roomId " +
            "WHERE e.endTime IS NULL ORDER BY e.startTime ASC"
    )
    fun getRunningPlacements(): Flow<List<Placement>>

    @Query("SELECT COUNT(*) FROM equipment WHERE fleetUnitId = :unitId AND endTime IS NULL")
    suspend fun countRunning(unitId: Long): Int
}

/** Circuit load and rental math. Pure functions, so they are easy to test. */
object EquipmentFleet {
    /** A standard household circuit. */
    const val BREAKER_AMPS = 15.0

    /** NEC keeps continuous loads to 80% of the breaker, so 12 A on a 15 A circuit. */
    const val CONTINUOUS_LIMIT_AMPS = 12.0

    const val NO_CIRCUIT = "No circuit set"

    enum class Load(val label: String) { OK("OK"), NEAR("Over 12 A, the 80% limit"), OVER("Over 15 A, will trip"), UNKNOWN("Not checked") }

    data class Circuit(val name: String, val amps: Double, val units: Int, val unitsWithoutAmps: Int, val load: Load)

    private const val HOUR = 3_600_000L

    /** Rental days: every started 24 hours counts as a day, at least one. */
    fun billedDays(start: Long, end: Long): Int {
        val hours = (end - start).coerceAtLeast(0L).toDouble() / HOUR
        return maxOf(1, ceil(hours / 24.0).toInt())
    }

    fun rental(e: EquipmentEntity, now: Long): Double = billedDays(e.startTime, e.endTime ?: now) * e.dailyRate

    fun jobRental(equipment: List<EquipmentEntity>, now: Long): Double = equipment.sumOf { rental(it, now) }

    /** What the running machines add per day. */
    fun dailyRate(equipment: List<EquipmentEntity>): Double = equipment.filter { it.endTime == null }.sumOf { it.dailyRate }

    /**
     * Running machines grouped by circuit, worst load first. Names match whatever the case or spacing
     * ("Kitchen  4" and "kitchen 4" are one breaker), shown as first typed. Units on no named circuit are
     * grouped and not judged. A circuit with a unit of unknown draw is UNKNOWN unless the known draw
     * alone is already over the breaker.
     */
    fun circuits(equipment: List<EquipmentEntity>): List<Circuit> =
        equipment.filter { it.endTime == null }
            .groupBy { circuitKey(it.circuit) }
            .map { (key, units) ->
                val name = if (key.isEmpty()) NO_CIRCUIT else units.first().circuit.trim().replace(Regex("\\s+"), " ")
                val amps = units.sumOf { it.ampDraw }
                val unknown = units.count { it.ampDraw <= 0.0 }
                val load = when {
                    key.isEmpty() -> Load.UNKNOWN
                    amps > BREAKER_AMPS -> Load.OVER
                    unknown > 0 -> Load.UNKNOWN
                    amps > CONTINUOUS_LIMIT_AMPS -> Load.NEAR
                    else -> Load.OK
                }
                Circuit(name, amps, units.size, unknown, load)
            }
            .sortedWith(compareBy<Circuit>({ severity(it.load) }, { -it.amps }))

    private fun circuitKey(circuit: String): String = circuit.trim().replace(Regex("\\s+"), " ").lowercase(Locale.US)

    private fun severity(load: Load): Int = when (load) {
        Load.OVER -> 0
        Load.NEAR -> 1
        Load.OK -> 2
        Load.UNKNOWN -> 3
    }

    /** Fleet units not running on any job right now. */
    fun inShop(fleet: List<FleetUnitEntity>, running: List<EquipmentEntity>): List<FleetUnitEntity> {
        val out = running.filter { it.endTime == null }.mapNotNull { it.fleetUnitId }.toSet()
        return fleet.filter { it.id !in out }
    }
}
