package com.restorationai.android.sync.core

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

/** Backend endpoints the field app uses. Paths are relative to API_BASE_URL (which ends in /api/). */
interface SyncApi {
    @POST("projects/{id}/sync")
    suspend fun sync(@Path("id") projectId: String, @Body body: SyncRequest): SyncResponse

    @Multipart
    @POST("projects/{id}/media")
    suspend fun uploadMedia(
        @Path("id") projectId: String,
        @Part file: MultipartBody.Part,
        @Part("mediaId") mediaId: RequestBody
    ): MediaResponse

    @POST("ai/meter-ocr")
    suspend fun meterOcr(@Body body: MeterOcrRequest): MeterOcrResponse
}
