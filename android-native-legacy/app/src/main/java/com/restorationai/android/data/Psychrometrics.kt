package com.restorationai.android.data

import kotlin.math.exp
import kotlin.math.ln

object Psychrometrics {

    /**
     * Calculates Dew Point in Fahrenheit.
     * T in Fahrenheit, RH in % (0 - 100)
     */
    fun calculateDewPointF(temperatureF: Double, rh: Double): Double {
        val limitedRH = rh.coerceIn(1.0, 100.0)
        // Convert F to C
        val tempC = (temperatureF - 32.0) * 5.0 / 9.0
        
        // Magnus-Tetens formula constants
        val a = 17.625
        val b = 243.04
        
        val gamma = ln(limitedRH / 100.0) + (a * tempC) / (b + tempC)
        val dewPointC = (b * gamma) / (a - gamma)
        
        // Convert C to F
        return (dewPointC * 9.0 / 5.0) + 32.0
    }

    /**
     * Calculates Saturated Vapor Pressure (Pws) in inches of Mercury (inHg).
     * Standard Antoine or Magnus-type estimation optimized for HVAC/Restoration.
     */
    fun calculateSaturatedVaporPressure(temperatureF: Double): Double {
        // T must be in Fahrenheit
        return exp(16.54 - 3985.0 / (temperatureF + 389.5))
    }

    /**
     * Calculates Actual Vapor Pressure (Pw) in inches of Mercury (inHg).
     */
    fun calculateVaporPressure(temperatureF: Double, rh: Double): Double {
        val pws = calculateSaturatedVaporPressure(temperatureF)
        return pws * (rh.coerceIn(0.0, 100.0) / 100.0)
    }

    /**
     * Calculates Grains Per Pound (GPP).
     * Standard Atmospheric pressure at sea level is 29.921 inHg.
     */
    fun calculateGPP(temperatureF: Double, rh: Double): Double {
        val pw = calculateVaporPressure(temperatureF, rh)
        val barometricPressure = 29.921
        if (barometricPressure - pw <= 0) return 0.0
        return 4354.0 * (pw / (barometricPressure - pw))
    }

    /**
     * Provides dry recommendations based on Genders standard IICRC S500 guidelines.
     */
    fun getDryingRecommendation(temperatureF: Double, rh: Double, isWoodFloorPresent: Boolean): String {
        val gpp = calculateGPP(temperatureF, rh)
        return when {
            gpp > 80.0 -> {
                "Critical Moisture Load: Heavy dehumidification needed. Ensure LGR or desiccant dehumidifiers are placed immediately. Check containment bounds."
            }
            gpp > 55.0 -> {
                "Moderate Moisture Load: Maintain consistent airflow. Ensure dehumidifiers are active and purging water successfully."
            }
            gpp > 40.0 -> {
                if (isWoodFloorPresent) {
                    "Sensitive Drying Stage: Wood flooring requires low GPP (<40 GPP) to prevent cupping. Speed up drying process with drying mats."
                } else {
                    "Progressive Drying State: Air parameters are within drying goals. Monitor closely for the next 24 hours."
                }
            }
            else -> {
                "Goal Reached: Room air has stabilized beneath dry thresholds (<40 GPP). Technicians can schedule equipment de-mobilization."
            }
        }
    }
}
