package com.restorationai.android.report

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import java.io.File
import java.io.FileOutputStream

/** A finger stroke on the signature pad, as x/y points in pad pixels. */
typealias SignatureStroke = List<Pair<Float, Float>>

/** Draws signature strokes black on white and saves them as a PNG. */
object SignatureImage {

    fun save(strokes: List<SignatureStroke>, widthPx: Int, heightPx: Int, out: File): File {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = (w / 160f).coerceIn(3f, 8f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        strokes.filter { it.isNotEmpty() }.forEach { stroke ->
            if (stroke.size == 1) {
                canvas.drawPoint(stroke[0].first, stroke[0].second, paint)
            } else {
                val path = Path()
                path.moveTo(stroke[0].first, stroke[0].second)
                stroke.drop(1).forEach { (x, y) -> path.lineTo(x, y) }
                canvas.drawPath(path, paint)
            }
        }
        out.parentFile?.mkdirs()
        try {
            val written = FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!written) {
                out.delete()
                throw java.io.IOException("Could not encode the signature PNG")
            }
        } finally {
            bitmap.recycle()
        }
        return out
    }
}
