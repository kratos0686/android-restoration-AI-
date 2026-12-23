package com.restorationai.android.sync.core

/*
 * Wire formats for the backend's item sync API (POST /api/projects/:id/sync and
 * POST /api/projects/:id/media), copied from docs/2026-10-18-sync-backend-and-web-plan.md.
 * Parsed with Moshi's Kotlin reflection adapter (ApiClient.moshi). Unknown fields are ignored.
 *
 * Everything in sync/core is plain Kotlin/JVM (no Android imports) so it can be unit tested
 * without a device.
 */

/** One change made on this device. `opId` makes replays harmless; `id` is the item's stable client id. */
data class WireOp(
    val opId: String,
    val id: String,
    val kind: String,
    val parentId: String?,
    val patch: Map<String, Any?>,
    val baseRev: Int? = null,
    val delete: Boolean = false,
    val clientEditedAt: Long
)

data class SyncRequest(val ops: List<WireOp>, val cursor: Long)

/** status is "applied", "duplicate" or "rejected". */
data class OpResult(
    val opId: String,
    val id: String,
    val status: String,
    val rev: Int? = null,
    val conflict: Boolean? = null,
    val reason: String? = null
)

data class WireItem(
    val id: String,
    val projectId: String,
    val kind: String,
    val parentId: String? = null,
    val data: Map<String, Any?> = emptyMap(),
    val rev: Int = 0,
    val seq: Long = 0,
    val deleted: Boolean = false,
    val conflict: Boolean = false,
    val updatedAt: Long = 0,
    val updatedBy: String = ""
)

data class SyncResponse(
    val results: List<OpResult> = emptyList(),
    val changes: List<WireItem> = emptyList(),
    val cursor: Long,
    val hasMore: Boolean = false
)

data class MediaResponse(val id: String, val url: String, val bytes: Long = 0, val mimetype: String = "")

data class MeterOcrRequest(val imageBase64: String, val mimeType: String = "image/jpeg")

data class MeterOcrResponse(
    val moisture: Double? = null,
    val tempF: Double? = null,
    val rh: Double? = null,
    val confidence: Double = 0.0
)

object OpStatus {
    const val APPLIED = "applied"
    const val DUPLICATE = "duplicate"
    const val REJECTED = "rejected"

    /** True when the server is done with the op and it can leave the outbox. */
    fun isFinal(status: String): Boolean = status == APPLIED || status == DUPLICATE || status == REJECTED
}
