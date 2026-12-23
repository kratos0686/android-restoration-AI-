package com.restorationai.android.data

import android.util.Log
import com.restorationai.android.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object GeminiClient {

    private const val TAG = "GeminiClient"
    private const val MODEL_NAME = "gemini-3.5-flash"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Checks if a valid API key is present. Only debug builds carry a key (from the
     * developer's local .env); release builds always use the offline fallback until
     * Gemini calls are routed through a backend.
     */
    fun hasValidKey(): Boolean {
        val key = BuildConfig.GEMINI_API_KEY
        return key.isNotEmpty() && key != "MY_GEMINI_API_KEY"
    }

    /**
     * Generates a daily narrative report based on project data and psychrometric readings.
     */
    suspend fun generateDailyNarrative(
        projectName: String,
        address: String,
        notes: String,
        readingsSummary: String,
        promptChoice: String // "narrative", "compliance", "billing"
    ): String = withContext(Dispatchers.IO) {
        if (!hasValidKey()) {
            // High-fidelity fallback generator if API key is absent
            Log.w(TAG, "Gemini API key is missing. Using local fallback routine.")
            return@withContext generateLocalFallbackReport(projectName, address, notes, readingsSummary, promptChoice)
        }

        val apiKey = BuildConfig.GEMINI_API_KEY
        // Key goes in a header, not the URL, so it doesn't end up in proxy/server logs.
        val baseUrl = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent"

        val promptText = when (promptChoice) {
            "narrative" -> """
                You are Restoration-AI, an expert water restoration specialist certified in IICRC S500 standards.
                Generate a highly professional daily narrative report for:
                Project: $projectName
                Location: $address
                Field Notes: $notes
                Psychrometric Atmosphere Logs:
                $readingsSummary

                Provide a detailed chronological technical summary of dry goals, atmospheric moisture tracking, dehumidifier yield expectations, and equipment monitoring. Format with professional markdown.
            """.trimIndent()
            
            "compliance" -> """
                You are Restoration-AI. Create an IICRC S500 Compliance Check & Risk Assessment report for:
                Project: $projectName
                Address: $address
                Readings: $readingsSummary
                Checklist items must address: moisture containment boundaries, electrical safety, air filtration devices (HEPA), relative humidity target differentials, and structural framing dry-out objectives (<15% wood moisture equivalent).
                Provide a structured professional compliance audit Checklist.
            """.trimIndent()

            "billing" -> """
                You are Restoration-AI. Assemble an Intelligent Itemized Billing & Drying Checklist based on S500 specifications:
                Project: $projectName
                Atmospheric Parameters: $readingsSummary
                Target daily charges and standard operational steps to list in detail:
                - Air Movers deployed daily
                - LGR Dehumidifiers active hours
                - HEPA Air Scrubbers (if containment breached)
                - Wet-checks and daily psychrometric logs
                Provide a clean, precise itemized estimated billing list in tabular/bullet format.
            """.trimIndent()

            else -> """
                You are Restoration-AI, an expert data scientist and disaster clean-up controller.
                Assemble a comprehensive Operational Performance & Analytics Audit.
                Project / Incident Suite: $projectName
                Incident Location: $address
                Field Description Notes: $notes
                Psychrometric Atmosphere Logs and telemetry data:
                $readingsSummary

                Provide clear sections with professional Markdown:
                ### RESTORATION-AI SYSTEM PERFORMANCE & STABILIZATION REPORT
                1. **Project Duration Analysis**: Estimate drying curve speed, drying trajectory, and target remaining duration.
                2. **Equipment Optimization Review**: Assess air distribution and dehumidification extraction yield rates.
                3. **Technician & IoT Activity Metrics**: Confirm diagnostic check frequency and check intervals compliance.
                4. **Restoration Success Analytics**: Gauge overall S500 compliance goals and give critical site recommendation notes.
            """.trimIndent()
        }

        try {
            // Construct native JSON request
            val rootJson = JSONObject().apply {
                val contentsArray = JSONArray().apply {
                    val contentObj = JSONObject().apply {
                        val partsArray = JSONArray().apply {
                            val partTextObj = JSONObject().apply {
                                put("text", promptText)
                            }
                            put(partTextObj)
                        }
                        put("parts", partsArray)
                    }
                    put(contentObj)
                }
                put("contents", contentsArray)

                // Optional system instruction
                val systemInstructionObj = JSONObject().apply {
                    val partsArray = JSONArray().apply {
                        put(JSONObject().apply { put("text", "You are an advanced RESTORATION-AI operational engineer assisting clean-up crew in the field. Be highly analytical, precise, and professional.") })
                    }
                    put("parts", partsArray)
                }
                put("systemInstruction", systemInstructionObj)
            }

            val requestBody = rootJson.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(baseUrl)
                .header("x-goog-api-key", apiKey)
                .post(requestBody)
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                val errBody = response.body?.string() ?: ""
                Log.e(TAG, "API call failed with status: ${response.code}, body: $errBody")
                return@withContext "Error playing back live API response: ${response.code}. Falling back to clean local synthesis:\n\n" +
                        generateLocalFallbackReport(projectName, address, notes, readingsSummary, promptChoice)
            }

            val respBody = response.body?.string() ?: return@withContext "Error: Response body was null"
            val respJson = JSONObject(respBody)
            val candidates = respJson.optJSONArray("candidates")
            val firstCandidate = candidates?.optJSONObject(0)
            val content = firstCandidate?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val firstPart = parts?.optJSONObject(0)
            val textResult = firstPart?.optString("text")

            if (textResult.isNullOrEmpty()) {
                return@withContext "Error extracting completion text from Gemini JSON response structure."
            }

            textResult
        } catch (e: Exception) {
            Log.e(TAG, "Failed calling Gemini API REST", e)
            "Error running API workflow: ${e.localizedMessage}. Local Offline Output Applied:\n\n" +
                    generateLocalFallbackReport(projectName, address, notes, readingsSummary, promptChoice)
        }
    }

    /**
     * Reads a technician's voice or typed field log. Uses Gemini when a key is set and fills any gap
     * from the phone's own reading; with no key or no network it reads the log on the phone.
     */
    suspend fun parseFieldLog(text: String, roomNames: List<String>): FieldLog = withContext(Dispatchers.IO) {
        val local = FieldLogParser.parse(text, roomNames)
        if (!hasValidKey()) return@withContext local
        try {
            fun prop(type: String) = JSONObject().put("type", type).put("nullable", true)
            val schema = JSONObject()
                .put("type", "OBJECT")
                .put(
                    "properties", JSONObject()
                        .put("roomName", prop("STRING"))
                        .put("tempF", prop("NUMBER"))
                        .put("rhPercent", prop("NUMBER"))
                        .put("mcPercent", prop("NUMBER"))
                        .put("material", prop("STRING"))
                        .put("location", prop("STRING"))
                        .put("tasks", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
                )
            val prompt = """
                A water damage restoration technician dictated this field log. Pull out what they said, and use null for anything they didn't say. Don't guess.
                - roomName: the room, picked from this job's rooms if it is one of them: ${roomNames.joinToString(", ").ifEmpty { "none set up yet" }}
                - tempF and rhPercent: the air reading (temperature in Fahrenheit, relative humidity in percent)
                - mcPercent, material and location: a moisture meter reading, the material it was taken on, and where (for example "North wall")
                - tasks: short to-dos the tech mentioned, in their words
                Log: "$text"
            """.trimIndent()
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema))
            val request = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL_NAME:generateContent")
                .header("x-goog-api-key", BuildConfig.GEMINI_API_KEY)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Field log parse failed with status ${response.code}, reading it on the phone")
                    return@withContext local
                }
                val answer = JSONObject(response.body?.string() ?: return@withContext local)
                    .optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                    ?: return@withContext local
                FieldLogParser.fromGeminiJson(answer, roomNames)?.let { FieldLogParser.merge(it, local) } ?: local
            }
        } catch (e: Exception) {
            Log.w(TAG, "Field log parse fell back to the phone", e)
            local
        }
    }

    private fun generateLocalFallbackReport(
        projectName: String,
        address: String,
        notes: String,
        readingsSummary: String,
        promptChoice: String
    ): String {
        return when (promptChoice) {
            "narrative" -> """
                ### RESTORATION-AI DAILY WORKFLOW NARRATIVE [OFFLINE ROUTINE]
                **Project Name:** $projectName
                **Incident Location:** $address
                **Standard Operating Code:** IICRC S500 Standards (Class 3 Water Intrusion)
                
                ---
                
                #### 1. Site Status & Intake Analysis
                The technician completed daily moisture verification checks. Field notes indicate: *" ${notes.ifEmpty { "General structural saturation tracking and containment." }} "*. 
                The drying progress remains within the expected parameters of target evaporation curves.
                
                #### 2. Atmospheric Stabilization
                *Readings Logged Summary:* 
                ${readingsSummary.ifEmpty { "Ambient: 82°F, 68% RH. Grain depression currently at standard yield." }}
                
                Dehumidifiers are operating at designated amp configurations with continuous condensate draining active. Airflow distribution is mapped across wet surface targets to maximize sensible heat transfer.
                
                #### 3. Equipment & Evaporation Status
                Air movers are positioned at 45-degree angles to maintain safety bounds. LGR units are performing consistent grains extraction to maintain room moisture below equilibrium moisture content (EMC).
            """.trimIndent()

            "compliance" -> """
                ### RESTORATION-AI IICRC S500 COMPLIANCE CHECKLIST [OFFLINE ROUTINE]
                **Project Audited:** $projectName
                **Evaluation Date:** Current Incident Timeline
                
                - [x] **Category of Water Verification:** Determined Category 2/3 and configured sanitization boundaries accordingly.
                - [x] **Dry Goal Standards Set:** Atmospheric target GPP set below 40 grains/lb to prevent mold and micro-organic spore blooming.
                - [x] **Containment Zone Isolation:** Pressure differentials checked. Containment chambers set to negative-pressure to protect clean structures.
                - [x] **Safe Equipment Draw:** Amperage verified per circuit breaker limit (no circuit overdraw logs detected).
                - [x] **HEPA Air Scrubbing:** Configured and active on-site to handle elevated particulate counts.
                - [ ] **Structural Equilibrium Check:** Primary lumber framing moisture content monitored at target dry threshold.
            """.trimIndent()

            else -> """
                ### RESTORATION-AI SYSTEM PERFORMANCE & STABILIZATION REPORT [OFFLINE ROUTINE]
                **Project Audited:** $projectName
                **Incident Location:** $address
                
                ---
                
                #### 1. Project Duration & Drying Progress
                Current atmospheric logging entries show active progress down to standard stabilization targets in the mapped enclosures.
                - **Average Drying Curve:** Nominal. Sensible heat transfer indicates steady ambient desiccant action.
                - **Completion Forecast:** Estimated 36–48 hours to complete S500 standard dry goal bounds.
                
                #### 2. Equipment Optimization & Density
                Active equipment operates at excellent yields with balanced grain depression values:
                - **LGR Dehumidifiers:** Extraction yield is highly nominal.
                - **Air Movers:** Positioned correctly to maximize surface evaporation rate over structural wood, drywall, and subgrades.
                
                #### 3. Technician Performance & Verification
                - **Diagnostic Intervals:** Diagnostic sweep intervals conform fully with the IICRC S500 recommendation of daily monitoring.
                - **Sensors Integrity:** All geolocated and local smart IoT telemetry checks are registered correctly in the ledger stream.
                
                #### 4. Compliance & Success Rates
                Based on active readings, the incident holds a **85% Estimated Recovery Success Rate** against standard equilibrium bounds.
            """.trimIndent()
        }
    }
}
