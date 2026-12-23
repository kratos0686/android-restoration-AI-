package com.restorationai.android.data

import kotlin.math.ceil
import kotlin.math.max

/**
 * Drying equipment counts for one room, using the usual IICRC S500 rules of thumb.
 *
 * - Dehumidifier capacity (pints/day, AHAM) = room volume / class factor.
 *   The class factors follow the LGR chart: Class 1 = 100, Class 2 = 50, Class 3 = 40.
 *   Class 4 is specialty drying, so 40 is only a starting point there.
 * - Air movers: one per 50 to 70 SF of wet floor (60 SF used as the target).
 * - HEPA air scrubber: 6 air changes an hour, so CFM = volume x 6 / 60.
 *   Suggested for Category 2 and 3 water, where containment is expected.
 *
 * Ported from the web app's src/utils/equipmentSizing.ts (removed with web/; still in git history).
 * The constants come from the LGR dehumidifier sizing chart and IICRC S500 air mover guidance above,
 * which is where to check them. The web version raised any ceiling under 6 ft to 6 ft; here the
 * entered height is used, so a crawlspace isn't sized as a full room.
 */
object EquipmentSizing {

    /** Default rated capacity of one dehumidifier, pints/day AHAM. */
    const val DEFAULT_DEHU_PPD = 110

    /** Default working airflow of one air scrubber, CFM. */
    const val DEFAULT_SCRUBBER_CFM = 500

    data class Result(
        val floorSqFt: Double,
        val cubicFeet: Double,
        val classFactor: Int,
        val requiredPpd: Int,
        val dehumidifiers: Int,
        val airMoversMin: Int,
        val airMoversMax: Int,
        val airMoversTarget: Int,
        val scrubberCfm: Int,
        val scrubbers: Int,
        val containmentSuggested: Boolean,
        val specialtyDrying: Boolean
    ) {
        /** One line a tech can read on the job, e.g. "2 dehus (176 PPD), 4-5 air movers". */
        fun summary(): String {
            val movers = if (airMoversMin == airMoversMax) "$airMoversMin" else "$airMoversMin-$airMoversMax"
            val dehuWord = if (dehumidifiers == 1) "dehu" else "dehus"
            val moverWord = if (airMoversMax == 1) "air mover" else "air movers"
            val base = "$dehumidifiers $dehuWord ($requiredPpd PPD), $movers $moverWord"
            return if (containmentSuggested) {
                val scrubWord = if (scrubbers == 1) "scrubber" else "scrubbers"
                "$base, $scrubbers $scrubWord ($scrubberCfm CFM at 6 ACH)"
            } else base
        }
    }

    fun classFactor(waterClass: Int): Int = when (waterClass) {
        1 -> 100
        2 -> 50
        else -> 40 // Class 3 and Class 4
    }

    fun calculate(
        widthFt: Double,
        lengthFt: Double,
        ceilingHeightFt: Double,
        waterClass: Int,
        waterCategory: Int,
        dehuPpd: Int = DEFAULT_DEHU_PPD,
        scrubberCfmRating: Int = DEFAULT_SCRUBBER_CFM
    ): Result {
        val floor = max(1.0, widthFt * lengthFt)
        val height = max(1.0, ceilingHeightFt)
        val cubicFeet = floor * height
        val factor = classFactor(waterClass)
        val requiredPpd = ceil(cubicFeet / factor).toInt()
        val dehus = max(1, ceil(requiredPpd.toDouble() / max(1, dehuPpd)).toInt())
        val moversMin = max(1, ceil(floor / 70.0).toInt())
        val moversMax = max(1, ceil(floor / 50.0).toInt())
        val moversTarget = max(1, ceil(floor / 60.0).toInt())
        val scrubberCfm = ceil(cubicFeet * 6.0 / 60.0).toInt()
        val scrubbers = max(1, ceil(scrubberCfm.toDouble() / max(1, scrubberCfmRating)).toInt())
        return Result(
            floorSqFt = floor,
            cubicFeet = cubicFeet,
            classFactor = factor,
            requiredPpd = requiredPpd,
            dehumidifiers = dehus,
            airMoversMin = moversMin,
            airMoversMax = moversMax,
            airMoversTarget = moversTarget,
            scrubberCfm = scrubberCfm,
            scrubbers = scrubbers,
            containmentSuggested = waterCategory >= 2,
            specialtyDrying = waterClass >= 4
        )
    }

    fun forRoom(room: RoomEntity): Result = calculate(
        widthFt = room.widthFt.toDouble(),
        lengthFt = room.heightFt.toDouble(),
        ceilingHeightFt = room.ceilingHeightFt,
        waterClass = room.waterClass,
        waterCategory = room.waterCategory
    )
}
