package com.restorationai.android.sync

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.restorationai.android.sync.core.TextRecognizerPort
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** On-device text recognition (ML Kit, bundled Latin model, works offline). Returns the text lines. */
class MlKitTextRecognizer(private val context: Context) : TextRecognizerPort {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun recognize(image: File): List<String> {
        val input = InputImage.fromFilePath(context, Uri.fromFile(image))
        return suspendCancellableCoroutine { cont ->
            recognizer.process(input)
                .addOnSuccessListener { text ->
                    cont.resume(text.textBlocks.flatMap { block -> block.lines.map { it.text } })
                }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
    }
}
