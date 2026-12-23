package com.restorationai.android.sync.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FakeMediaStore(vararg media: PendingMedia) : PendingMediaStore {
    val pending = media.toMutableList()
    val uploaded = mutableMapOf<String, String>()
    val failures = mutableListOf<Triple<String, Boolean, String>>()

    override suspend fun pendingMedia(localProjectId: Long) = pending.toList()
    override suspend fun markUploaded(photoId: String, url: String) {
        uploaded[photoId] = url
        pending.removeAll { it.photoId == photoId }
    }
    override suspend fun markFailed(photoId: String, permanent: Boolean, reason: String) {
        failures += Triple(photoId, permanent, reason)
        if (permanent) pending.removeAll { it.photoId == photoId }
    }
}

class MediaUploaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var api: SyncApi

    @Before fun start() {
        server.start()
        api = ApiClient.create(server.url("/api/").toString(), NoAuthTokenProvider)
    }
    @After fun stop() = server.shutdown()

    private fun photo(id: String) = PendingMedia(id, tmp.newFile("$id.jpg").apply { writeBytes(ByteArray(1024) { 7 }) }.path, 0)

    @Test
    fun successStoresDurableUrlAndKeepsLocalFile() = runBlocking {
        val p = photo("p1")
        val store = FakeMediaStore(p)
        server.enqueue(MockResponse().setBody("""{"id":"p1","url":"https://cdn.example/p1.jpg","bytes":1024,"mimetype":"image/jpeg"}"""))

        val outcome = MediaUploader(api, store).uploadPending(1, "proj")

        assertEquals(UploadOutcome.Done(uploaded = 1, failed = 0), outcome)
        assertEquals("https://cdn.example/p1.jpg", store.uploaded["p1"])
        assertTrue(java.io.File(p.filePath).exists())
        val request = server.takeRequest()
        assertEquals("/api/projects/proj/media", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
    }

    @Test
    fun serverErrorKeepsPhotoQueuedForRetry() = runBlocking {
        val store = FakeMediaStore(photo("p1"))
        server.enqueue(MockResponse().setResponseCode(500))

        assertEquals(UploadOutcome.Retry, MediaUploader(api, store).uploadPending(1, "proj"))
        assertEquals(1, store.pending.size)
        assertEquals(false, store.failures.single().second)
    }

    @Test
    fun tooLargeOrWrongTypeStopsRetrying() = runBlocking {
        val store = FakeMediaStore(photo("p1"), photo("p2"))
        server.enqueue(MockResponse().setResponseCode(413))
        server.enqueue(MockResponse().setResponseCode(415))

        assertEquals(UploadOutcome.Done(uploaded = 0, failed = 2), MediaUploader(api, store).uploadPending(1, "proj"))
        assertTrue(store.pending.isEmpty())
        assertTrue(store.failures.all { it.second })
    }

    @Test
    fun missingFileIsAPermanentFailure() = runBlocking {
        val store = FakeMediaStore(PendingMedia("gone", "/no/such/file.jpg", 0))
        assertEquals(UploadOutcome.Done(uploaded = 0, failed = 1), MediaUploader(api, store).uploadPending(1, "proj"))
        assertEquals(0, server.requestCount)
    }
}
