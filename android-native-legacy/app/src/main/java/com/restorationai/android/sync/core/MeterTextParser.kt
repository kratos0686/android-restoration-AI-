package com.restorationai.android.sync.core

import java.util.Locale
import kotlin.math.roundToInt

/** Values read off a meter display. Null means not found or not believable. The tech always confirms. */
data class MeterReading(
    val moisture: Double? = null,
    val tempF: Double? = null,
    val rh: Double? = null,
    val confidence: Double = 0.0
) {
    val isEmpty: Boolean get() = moisture == null && tempF == null && rh == null

    companion object {
        val EMPTY = MeterReading()

        /** Builds a reading, dropping implausible values and computing confidence. */
        fun of(moisture: Double?, tempF: Double?, rh: Double?): MeterReading {
            val m = moisture?.takeIf { it in 0.0..100.0 }
            val t = tempF?.takeIf { it in -20.0..200.0 }
            val h = rh?.takeIf { it in 0.0..100.0 }
            val confidence = when {
                t != null || h != null -> (listOfNotNull(t, h).size / 2.0)
                m != null -> 1.0
                else -> 0.0
            }
            return MeterReading(m, t, h, confidence)
        }
    }
}

/**
 * Pulls temperature, RH and material moisture out of OCR text from common digital meters
 * (thermo-hygrometers like "72.4 °F 45.2 %RH", pin/pinless moisture meters like "18.5 %MC" or "WME 22").
 */
object MeterTextParser {

    // A standalone number: not glued to other digits or dots, so "88.8.8" yields nothing.
    private const val NUM = """(?<![\d.])(-?\d{1,3}(?:\.\d{1,2})?)(?![\d.])"""
    private val numberThenUnit = Regex("$NUM\\s*(°\\s*F|º\\s*F|°\\s*C|º\\s*C|%\\s*RH|%\\s*MC|%|RH|MC|WME|REL|F|C)?(?![A-Z])")
    private val unitThenNumber = Regex("(?<![A-Z])(RH|MC|WME|REL|TEMP|T)\\s*[:=]?\\s*$NUM")

    fun parse(lines: List<String>): MeterReading {
        // ML Kit often splits a number and its unit into separate lines, so read it as one string.
        val text = lines.joinToString(" ").uppercase(Locale.US).replace(',', '.')
        val hasRhWord = text.contains("RH") || text.contains("HUMID")
        val hasMoistureWord = listOf("MC", "WME", "REL", "WOOD", "DRYWALL", "GYPSUM").any { text.contains(it) }

        var tempF: Double? = null
        var rh: Double? = null
        var moisture: Double? = null
        val barePercents = mutableListOf<Double>()
        val bareNumbers = mutableListOf<Double>()

        fun setRh(v: Double) { if (rh == null && v in 0.0..100.0) rh = v }
        fun setTemp(v: Double) { if (tempF == null && v in -20.0..200.0) tempF = v }
        fun setMoisture(v: Double) { if (moisture == null && v in 0.0..100.0) moisture = v }

        for (match in numberThenUnit.findAll(text)) {
            val value = match.groupValues[1].toDoubleOrNull() ?: continue
            val unit = match.groupValues[2].replace(" ", "").replace('º', '°')
            when (unit) {
                "°F", "F" -> setTemp(value)
                "°C", "C" -> setTemp(round1(value * 9.0 / 5.0 + 32.0))
                "%RH", "RH" -> setRh(value)
                "%MC", "MC", "WME", "REL" -> setMoisture(value)
                "%" -> barePercents += value
                else -> bareNumbers += value
            }
        }

        // Labels before the number ("RH 45.2", "WME 22") only fill what a unit suffix did not.
        for (match in unitThenNumber.findAll(text)) {
            val value = match.groupValues[2].toDoubleOrNull() ?: continue
            when (match.groupValues[1]) {
                "RH" -> setRh(value)
                "MC", "WME", "REL" -> setMoisture(value)
                "TEMP", "T" -> setTemp(value)
            }
        }

        // A bare "%": RH on a thermo-hygrometer, material moisture on a moisture meter.
        for (value in barePercents) {
            val looksLikeHygrometer = hasRhWord || (tempF != null && !hasMoistureWord)
            if (looksLikeHygrometer) setRh(value) else setMoisture(value)
        }
        // A lone unitless number on a moisture meter display.
        if (moisture == null && tempF == null && rh == null && hasMoistureWord && bareNumbers.size == 1) {
            setMoisture(bareNumbers.single())
        }

        return MeterReading.of(moisture, tempF, rh)
    }

    private fun round1(v: Double): Double = (v * 10).roundToInt() / 10.0
}
