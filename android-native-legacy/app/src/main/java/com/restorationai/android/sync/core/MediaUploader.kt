package com.restorationai.android.sync.core

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException

/** A photo saved on the device whose file has not reached the server yet. */
data class PendingMedia(val photoId: String, val filePath: String, val attempts: Int)

interface PendingMediaStore {
    suspend fun pendingMedia(localProjectId: Long): List<PendingMedia>

    /** Saves the durable URL and queues the photo item update, in one transaction. */
    suspend fun markUploaded(photoId: String, url: String)

    /** Counts the attempt. Permanent failures stop retrying and show on the photo. */
    suspend fun markFailed(photoId: String, permanent: Boolean, reason: String)
}

sealed class UploadOutcome {
    data class Done(val uploaded: Int, val failed: Int) : UploadOutcome()
    object Retry : UploadOutcome()
    object AuthExpired : UploadOutcome()
}

/**
 * Uploads compressed photos to POST /projects/:id/media. A photo file is never deleted here:
 * it stays on the device as the offline copy, and only its row changes once the server confirms.
 */
class MediaUploader(private val api: SyncApi, private val store: PendingMediaStore) {

    suspend fun uploadPending(localProjectId: Long, remoteProjectId: String): UploadOutcome {
        var uploaded = 0
        var failed = 0
        var retry = false

        for (media in store.pendingMedia(localProjectId)) {
            val file = File(media.filePath)
            if (!file.exists()) {
                store.markFailed(media.photoId, permanent = true, reason = "Photo file is missing on this device")
                failed++
                continue
            }
            val part = MultipartBody.Part.createFormData("file", file.name, file.asRequestBody(JPEG))
            try {
                val response = api.uploadMedia(remoteProjectId, part, media.photoId.toRequestBody(TEXT))
                store.markUploaded(media.photoId, response.url)
                uploaded++
            } catch (e: AuthExpiredException) {
                return UploadOutcome.AuthExpired
            } catch (e: IOException) {
                store.markFailed(media.photoId, permanent = false, reason = e.message ?: "Network error")
                retry = true
            } catch (e: HttpException) {
                if (isPermanent(e.code())) {
                    store.markFailed(media.photoId, permanent = true, reason = "Server refused the photo (HTTP ${e.code()})")
                    failed++
                } else {
                    store.markFailed(media.photoId, permanent = false, reason = "Server error (HTTP ${e.code()})")
                    retry = true
                }
            }
        }
        return if (retry) UploadOutcome.Retry else UploadOutcome.Done(uploaded, failed)
    }

    companion object {
        private val JPEG = "image/jpeg".toMediaType()
        private val TEXT = "text/plain".toMediaType()

        /** 4xx other than 401/408/429 will never succeed on retry (e.g. 413 too large, 415 wrong type). */
        fun isPermanent(code: Int): Boolean = code in 400..499 && code != 401 && code != 408 && code != 429
    }
}
