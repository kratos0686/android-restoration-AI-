package com.restorationai.android.data

import org.json.JSONObject
import java.util.Locale

/**
 * What a technician said or typed in the field, split into the things the app can save.
 * Ported from the web app's voice log, but nothing here is made up: a value the tech didn't
 * say stays null, and the tech checks everything before it is saved.
 */
data class FieldLog(
    val roomName: String? = null,
    val tempF: Double? = null,
    val rh: Double? = null,
    val mc: Double? = null,
    val material: String? = null,
    val location: String? = null,
    val tasks: List<String> = emptyList(),
    val readByGemini: Boolean = false
) {
    val isEmpty: Boolean
        get() = roomName == null && tempF == null && rh == null && mc == null && material == null && tasks.isEmpty()
}

object FieldLogParser {

    /** Building materials a moisture reading is usually taken on, longest phrases first so "carpet pad" beats "carpet". */
    val MATERIALS = listOf(
        "Sill plate", "Carpet pad", "Subfloor", "Drywall", "Baseboard", "Hardwood", "Laminate", "Concrete",
        "Plaster", "Insulation", "Cabinet", "Ceiling", "Carpet", "Stud", "Joist", "Tile", "Trim"
    )

    private val NUM = """(\d{1,3}(?:\.\d+)?)"""
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val TEMP = listOf(
        Regex("""$NUM\s*(?:°\s*F?|degrees?(?:\s*f(?:ahrenheit)?)?|deg\b|F\b)""", opts),
        Regex("""(?:temp(?:erature)?)\s*(?:of|at|is)?\s*$NUM""", opts)
    )
    private val RH = listOf(
        Regex("""$NUM\s*(?:%|percent)\s*(?:RH\b|R\.H\.|relative humidity|humidity)""", opts),
        Regex("""(?:RH|relative humidity|humidity)\s*(?:of|at|is)?\s*$NUM""", opts)
    )
    private val MC = listOf(
        Regex("""$NUM\s*(?:%|percent)\s*(?:MC\b|moisture)""", opts),
        Regex("""(?:MC|moisture content|moisture)\s*(?:of|at|is|reading)?\s*$NUM""", opts)
    )
    private val DIRECTION = Regex("""\b(north|south|east|west)(?:\s*(?:side|wall))?\b""", opts)
    private val TASK_START = Regex(
        """^(?:add|need to|needs|remember to|to ?do|order|bring|schedule|call|set up|pull|remove|install|replace|check|move)\b""",
        opts
    )

    /** Reads the log on the phone, with no network. */
    fun parse(text: String, roomNames: List<String>): FieldLog {
        val tempF = first(TEMP, text)?.takeIf { it in 32.0..140.0 }
        val rh = first(RH, text)?.takeIf { it in 0.0..100.0 }
        val mc = first(MC, text)?.takeIf { it in 0.0..100.0 }
        val lower = text.lowercase(Locale.US)
        val material = MATERIALS.firstOrNull { m -> Regex("""\b${Regex.escape(m.lowercase(Locale.US))}s?\b""").containsMatchIn(lower) }
        val location = DIRECTION.find(text)?.let { m -> m.groupValues[1].replaceFirstChar { it.uppercase() } + if (m.value.contains("wall", true)) " wall" else "" }
        return FieldLog(
            roomName = matchRoom(text, roomNames),
            tempF = tempF,
            rh = rh,
            mc = mc,
            material = material,
            location = location,
            tasks = tasks(text)
        )
    }

    /**
     * The job's room whose name appears in the text as whole words; the longest match wins ("Master bath"
     * over "Bath"), and "Bath" is not found inside "bathroom".
     */
    fun matchRoom(text: String, roomNames: List<String>): String? =
        roomNames.filter { name ->
            name.isNotBlank() &&
                Regex("""(?<![\p{L}\p{N}])${Regex.escape(name.trim())}(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }.maxByOrNull { it.length }

    fun tasks(text: String): List<String> =
        text.split(Regex("""[.!?;\n]+(?:\s|$)"""))
            .map { it.trim().trimEnd('.', ',') }
            .filter { it.isNotEmpty() && TASK_START.containsMatchIn(it) }
            .map { it.replaceFirstChar { c -> c.uppercase() } }

    /**
     * Gemini's JSON answer, checked the same way as the phone's own reading. Values out of range are
     * dropped and a room name that isn't on the job is matched against the job's rooms or left blank.
     */
    fun fromGeminiJson(json: String, roomNames: List<String>): FieldLog? = try {
        val o = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
        fun num(key: String, range: ClosedFloatingPointRange<Double>): Double? =
            if (o.has(key) && !o.isNull(key)) o.optDouble(key).takeIf { !it.isNaN() && it in range } else null
        fun str(key: String): String? = if (o.has(key) && !o.isNull(key)) o.optString(key).trim().takeIf { it.isNotEmpty() } else null
        val room = str("roomName")?.let { said ->
            roomNames.firstOrNull { it.equals(said, ignoreCase = true) } ?: matchRoom(said, roomNames)
        }
        val tasks = o.optJSONArray("tasks")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { t -> t.isNotEmpty() } } } ?: emptyList()
        FieldLog(
            roomName = room,
            tempF = num("tempF", 32.0..140.0),
            rh = num("rhPercent", 0.0..100.0),
            mc = num("mcPercent", 0.0..100.0),
            material = str("material"),
            location = str("location"),
            tasks = tasks,
            readByGemini = true
        )
    } catch (e: Exception) {
        null
    }

    /** Gemini's reading with any gap filled from the phone's own reading of the same text. */
    fun merge(ai: FieldLog, local: FieldLog): FieldLog = ai.copy(
        roomName = ai.roomName ?: local.roomName,
        tempF = ai.tempF ?: local.tempF,
        rh = ai.rh ?: local.rh,
        mc = ai.mc ?: local.mc,
        material = ai.material ?: local.material,
        location = ai.location ?: local.location,
        tasks = ai.tasks.ifEmpty { local.tasks }
    )

    private fun first(patterns: List<Regex>, text: String): Double? =
        patterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.toDoubleOrNull() }
}
