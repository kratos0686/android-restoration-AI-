package com.restorationai.android.sync

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.restorationai.android.sync.core.ImageSizing
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Shrinks a camera photo to the plan's limits: long edge at most 2048 px and at most 2 MB, as JPEG,
 * upright (EXIF rotation applied, since the metadata is dropped on re-encode).
 */
object ImageCompressor {

    /** Writes the compressed copy to [dest] and returns it. Throws IOException if [source] can't be read. */
    fun compress(source: File, dest: File): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw java.io.IOException("Not an image: ${source.name}")

        val sample = ImageSizing.inSampleSize(bounds.outWidth, bounds.outHeight, ImageSizing.MAX_LONG_EDGE)
        val decoded = BitmapFactory.decodeFile(source.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw java.io.IOException("Could not decode ${source.name}")

        val (tw, th) = ImageSizing.targetSize(decoded.width, decoded.height, ImageSizing.MAX_LONG_EDGE)
        val scaled = if (tw != decoded.width || th != decoded.height) {
            Bitmap.createScaledBitmap(decoded, tw, th, true).also { if (it !== decoded) decoded.recycle() }
        } else decoded

        val upright = rotate(scaled, exifDegrees(source))

        val bytes = ImageSizing.encodeUnderLimit(
            maxBytes = ImageSizing.MAX_BYTES,
            encode = { quality ->
                ByteArrayOutputStream().use { out ->
                    upright.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.toByteArray()
                }
            },
            sizeOf = { it.size.toLong() }
        )
        upright.recycle()
        dest.parentFile?.mkdirs()
        dest.writeBytes(bytes)
        return dest
    }

    private fun exifDegrees(file: File): Int = try {
        when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (e: Exception) {
        0
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
