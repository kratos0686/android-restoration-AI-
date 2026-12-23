package com.restorationai.android.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * A crew (truck plus lead tech) on the company's roster, ported from the web app's crew dispatch.
 * A crew works one job at a time: projectId is set while it is dispatched or on site.
 */
@Entity(tableName = "crews")
data class CrewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val leadTech: String,
    val vehicle: String = "",
    val status: String = CrewDispatch.AVAILABLE,
    val projectId: Long? = null,
    /** A CrewDispatch.Priority name, or "" when not dispatched. */
    val priority: String = "",
    /** What the crew is sent to do, in the dispatcher's words. */
    val directive: String = "",
    val dispatchedAt: Long? = null,
    val arrivedAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface CrewDao {
    @Query("SELECT * FROM crews ORDER BY name COLLATE NOCASE ASC, id ASC")
    fun getAll(): Flow<List<CrewEntity>>

    @Query("SELECT * FROM crews WHERE id = :id")
    suspend fun get(id: Long): CrewEntity?

    @Insert
    suspend fun insert(crew: CrewEntity): Long

    @Update
    suspend fun update(crew: CrewEntity)

    @Delete
    suspend fun delete(crew: CrewEntity)

    /** When a job is deleted, its crews go back to available. */
    @Query("UPDATE crews SET status = 'Available', projectId = NULL, priority = '', directive = '', dispatchedAt = NULL, arrivedAt = NULL, updatedAt = :now WHERE projectId = :projectId")
    suspend fun releaseFromProject(projectId: Long, now: Long)
}

/** Status changes and response-time rules for crews. Pure functions, so they are easy to test. */
object CrewDispatch {
    const val AVAILABLE = "Available"
    const val DISPATCHED = "Dispatched"
    const val ON_SITE = "On site"
    const val STAND_DOWN = "Stand down"

    /** How fast the crew should be on site once dispatched. */
    enum class Priority(val label: String, val minutes: Int) {
        EMERGENCY("Emergency, 60 min", 60),
        URGENT("Urgent, 2 hr", 120),
        STANDARD("Standard, 4 hr", 240);

        companion object {
            fun of(name: String): Priority? = values().firstOrNull { it.name == name }
        }
    }

    fun isBusy(crew: CrewEntity): Boolean = crew.status == DISPATCHED || crew.status == ON_SITE

    fun canDispatch(crew: CrewEntity): Boolean = crew.status == AVAILABLE

    /** Sends an available crew to a job. A crew that is busy or off duty is returned unchanged. */
    fun dispatch(crew: CrewEntity, projectId: Long, priority: Priority, directive: String, now: Long): CrewEntity =
        if (!canDispatch(crew)) crew else crew.copy(
            status = DISPATCHED,
            projectId = projectId,
            priority = priority.name,
            directive = directive.trim(),
            dispatchedAt = now,
            arrivedAt = null,
            updatedAt = now
        )

    fun arrive(crew: CrewEntity, now: Long): CrewEntity =
        if (crew.status != DISPATCHED) crew else crew.copy(status = ON_SITE, arrivedAt = now, updatedAt = now)

    /** Job done or crew pulled off: back on the board, no job. */
    fun release(crew: CrewEntity, now: Long): CrewEntity =
        crew.copy(status = AVAILABLE, projectId = null, priority = "", directive = "", dispatchedAt = null, arrivedAt = null, updatedAt = now)

    /** Off duty. Leaves any job it was on. */
    fun standDown(crew: CrewEntity, now: Long): CrewEntity = release(crew, now).copy(status = STAND_DOWN)

    /** When a dispatched crew should be on site, or null if it isn't on its way. */
    fun respondBy(crew: CrewEntity): Long? {
        if (crew.status != DISPATCHED) return null
        val start = crew.dispatchedAt ?: return null
        val p = Priority.of(crew.priority) ?: return null
        return start + p.minutes * 60_000L
    }

    /** Minutes until the crew is due on site; negative once it is late. Null if it isn't on its way. */
    fun minutesLeft(crew: CrewEntity, now: Long): Long? =
        respondBy(crew)?.let { Math.floorDiv(it - now, 60_000L) }

    fun isLate(crew: CrewEntity, now: Long): Boolean = respondBy(crew)?.let { now > it } ?: false

    /** Active jobs that no dispatched or on-site crew is working. */
    fun jobsWithoutCrew(projects: List<ProjectEntity>, crews: List<CrewEntity>): List<ProjectEntity> {
        val covered = crews.filter(::isBusy).mapNotNull { it.projectId }.toSet()
        return projects.filter { it.status == "Active" && it.id !in covered }
    }

    /** Crews in the order a dispatcher reads them: late first, then on their way, on site, available, off duty. */
    fun boardOrder(crews: List<CrewEntity>, now: Long): List<CrewEntity> =
        crews.sortedWith(
            compareBy<CrewEntity>(
                { if (isLate(it, now)) 0 else 1 },
                {
                    when (it.status) {
                        DISPATCHED -> 0
                        ON_SITE -> 1
                        AVAILABLE -> 2
                        else -> 3
                    }
                },
                { respondBy(it) ?: Long.MAX_VALUE },
                { it.name.lowercase() }
            )
        )
}
