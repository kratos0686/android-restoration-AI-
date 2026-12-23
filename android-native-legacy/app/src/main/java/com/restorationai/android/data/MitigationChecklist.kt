package com.restorationai.android.data

/**
 * Standard water-mitigation steps, picked by the job's water category (1-3) and class (1-4).
 * Ported from the web app's adaptiveMitigationEngine.ts. The web version's section numbers
 * were left out because they could not be checked against the standard; the steps are
 * written as plain field tasks.
 */
object MitigationChecklist {

    data class Step(
        val phase: Int,
        val title: String,
        val categories: Set<Int>,
        val classes: Set<Int>,
        val safetyCritical: Boolean = false
    )

    private val ALL_CATS = setOf(1, 2, 3)
    private val ALL_CLASSES = setOf(1, 2, 3, 4)

    val STEPS: List<Step> = listOf(
        Step(1, "Check electrical and structural hazards; shut off or lock out as needed", ALL_CATS, ALL_CLASSES, safetyCritical = true),
        Step(1, "Put on PPE: respirator, gloves, suit and eye protection", setOf(2, 3), ALL_CLASSES, safetyCritical = true),
        Step(2, "Confirm the water source is stopped and take dry-standard readings in an unaffected area", ALL_CATS, ALL_CLASSES),
        Step(2, "Map moisture: mark reading points per room and log readings", ALL_CATS, ALL_CLASSES),
        Step(3, "Set up 6-mil poly containment and cover HVAC registers", setOf(2, 3), ALL_CLASSES, safetyCritical = true),
        Step(3, "Run a HEPA air scrubber at 6 air changes an hour and confirm negative pressure", setOf(2, 3), ALL_CLASSES),
        Step(4, "Extract standing and pooled water", ALL_CATS, ALL_CLASSES),
        Step(5, "Remove and bag wet porous materials that can't be saved (pad, insulation, flood cut)", setOf(2, 3), setOf(2, 3, 4), safetyCritical = true),
        Step(5, "Open wall cavities or remove vapor barriers so trapped water can dry", ALL_CATS, setOf(3, 4)),
        Step(6, "HEPA vacuum exposed framing and subfloor, damp-wipe, and apply antimicrobial", setOf(2, 3), ALL_CLASSES),
        Step(6, "Place dehumidifiers and air movers per the room sizing; check circuit load", ALL_CATS, ALL_CLASSES),
        Step(7, "Confirm all tracked materials meet dry goal and get customer sign-off", ALL_CATS, ALL_CLASSES)
    )

    /** Steps that apply to a job of this category and class, in phase order. */
    fun stepsFor(category: Int, waterClass: Int): List<Step> {
        val cat = category.coerceIn(1, 3)
        val cls = waterClass.coerceIn(1, 4)
        return STEPS.filter { cat in it.categories && cls in it.classes }.sortedBy { it.phase }
    }

    /** Worst category and class across the job's rooms (Cat 1 / Class 1 if there are no rooms). */
    fun jobCategoryAndClass(rooms: List<RoomEntity>): Pair<Int, Int> =
        (rooms.maxOfOrNull { it.waterCategory } ?: 1) to (rooms.maxOfOrNull { it.waterClass } ?: 1)

    /** True when this title is one of the steps marked safety-critical (hazards, PPE, containment, tear-out). */
    fun isSafetyStep(title: String): Boolean =
        STEPS.any { it.safetyCritical && it.title.equals(title.trim(), ignoreCase = true) }

    /** Step titles from [stepsFor] that aren't already on the job's task list. */
    fun missingTitles(category: Int, waterClass: Int, existingTitles: Collection<String>): List<String> {
        val have = existingTitles.map { it.trim().lowercase() }.toSet()
        return stepsFor(category, waterClass).map { it.title }.filter { it.lowercase() !in have }
    }
}
