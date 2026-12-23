package com.restorationai.android.data

/**
 * Moisture pins on a room's floor plan, ported from the web app's 2D floor plan.
 *
 * A "spot" is one marked place in a room (same material and location). Each new meter reading at
 * that spot is its own MoisturePointEntity, so a spot carries its own history. A spot is pinned on
 * the plan when any of its readings has pinX/pinY, measured 0..1 across the room's width and length.
 */
object MoisturePins {

    enum class Status(val label: String) { WET("Wet"), DRYING("Drying"), DRY("Dry") }

    /** Points above goal that still count as "drying" rather than "wet" (the web app used 10). */
    const val DRYING_BAND = 10.0

    /** Keeps a pin off the very edge of the plan so it stays tappable. */
    const val EDGE = 0.03

    data class Spot(
        val number: Int,
        val roomId: Long,
        val material: String,
        val location: String,
        val x: Double?,
        val y: Double?,
        /** Newest first. */
        val history: List<MoisturePointEntity>
    ) {
        val latest: MoisturePointEntity get() = history.first()
        val status: Status get() = status(latest.value, latest.dryGoal)
        val isPinned: Boolean get() = x != null && y != null
    }

    fun status(value: Double, dryGoal: Double): Status = when {
        value <= dryGoal -> Status.DRY
        value <= dryGoal + DRYING_BAND -> Status.DRYING
        else -> Status.WET
    }

    fun clamp(v: Double): Double = v.coerceIn(EDGE, 1.0 - EDGE)

    /**
     * Groups one room's readings into spots. Each spot keeps the pin number stored on its readings, so
     * deleting one pin never renumbers the others. Readings saved before numbers were stored (number 0)
     * are grouped by material and location and numbered after the stored ones, in first-read order.
     * A spot's position comes from its newest reading that has one, so a re-read without a position
     * keeps the pin where it was.
     */
    fun spots(points: List<MoisturePointEntity>): List<Spot> {
        // An unnumbered reading joins the numbered spot at the same room, material and location, if there is one.
        val numberAt = points.filter { it.spotNumber > 0 }
            .associate { Triple(it.roomId, it.material, it.location) to it.spotNumber }
        val groups = points.groupBy { p ->
            val number = p.spotNumber.takeIf { it > 0 } ?: numberAt[Triple(p.roomId, p.material, p.location)]
            if (number != null) Pair(p.roomId, number) else Triple(p.roomId, p.material, p.location)
        }.values
            // Newest first; the saved id breaks ties between readings taken in the same millisecond.
            .map { group -> group.sortedWith(compareByDescending<MoisturePointEntity> { it.dateRecorded }.thenByDescending { it.id }) }
            .sortedWith(compareBy({ history -> history.last().dateRecorded }, { history -> history.last().id }))
        val nextByRoom = groups.groupBy { it.first().roomId }
            .mapValues { (_, roomGroups) -> roomGroups.maxOf { history -> history.maxOf { it.spotNumber } } }
            .toMutableMap()
        return groups.map { history ->
            val roomId = history.first().roomId
            val number = history.firstOrNull { it.spotNumber > 0 }?.spotNumber
                ?: (nextByRoom.getValue(roomId) + 1).also { nextByRoom[roomId] = it }
            val placed = history.firstOrNull { it.pinX != null && it.pinY != null }
            Spot(
                number = number,
                roomId = roomId,
                material = history.first().material,
                location = history.first().location,
                x = placed?.pinX?.let(::clamp),
                y = placed?.pinY?.let(::clamp),
                history = history
            )
        }.sortedWith(compareBy({ it.roomId }, { it.number }))
    }

    /** The pinned spot whose centre is nearest to (x, y), if it is within [radius] (all in 0..1 plan units). */
    fun hit(spots: List<Spot>, x: Double, y: Double, radiusX: Double, radiusY: Double): Spot? =
        spots.filter { it.isPinned }
            .map { s -> s to (sq((s.x!! - x) / radiusX) + sq((s.y!! - y) / radiusY)) }
            .filter { it.second <= 1.0 }
            .minByOrNull { it.second }
            ?.first

    fun counts(spots: List<Spot>): Map<Status, Int> =
        Status.values().associateWith { st -> spots.count { it.status == st } }

    private fun sq(v: Double) = v * v
}
