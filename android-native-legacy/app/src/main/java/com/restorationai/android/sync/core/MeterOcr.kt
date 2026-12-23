package com.restorationai.android.sync.core

import java.io.File

/** One-method wrapper around the on-device text recognizer (ML Kit in the app, a fake in tests). */
fun interface TextRecognizerPort {
    suspend fun recognize(image: File): List<String>
}

/**
 * Reads a meter photo on the device first. If that found less than half of the values and the phone
 * is online, asks the server's /ai/meter-ocr and keeps whichever result is more complete.
 * Offline it never calls the server. Results always go into editable fields for the tech to confirm.
 */
class MeterOcr(
    private val recognizer: TextRecognizerPort,
    private val server: (suspend (File) -> MeterReading?)?,
    private val isOnline: () -> Boolean
) {
    suspend fun read(image: File): MeterReading {
        val local = try {
            MeterTextParser.parse(recognizer.recognize(image))
        } catch (e: Exception) {
            MeterReading.EMPTY
        }
        if (local.confidence >= 0.5 || server == null || !isOnline()) return local

        val remote = try {
            server.invoke(image)
        } catch (e: Exception) {
            null
        } ?: return local
        return if (remote.confidence > local.confidence) remote else local
    }
}

/** Server answer, with the same plausibility limits as the on-device parser. */
fun MeterOcrResponse.toReading(): MeterReading {
    val checked = MeterReading.of(moisture, tempF, rh)
    return checked.copy(confidence = minOf(confidence, checked.confidence))
}
