package com.restorationai.android.sync.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** In-memory outbox standing in for the Room store. */
class FakeOutboxStore : OutboxStore {
    val ops = mutableListOf<WireOp>()
    var cursor = 0L
    val rejected = mutableListOf<String>()
    val pulled = mutableListOf<WireItem>()

    override suspend fun pendingOps(localProjectId: Long, limit: Int) = ops.take(limit)
    override suspend fun cursor(localProjectId: Long) = cursor
    override suspend fun applySyncResponse(localProjectId: Long, sent: List<WireOp>, response: SyncResponse) {
        val finished = response.results.filter { OpStatus.isFinal(it.status) }.map { it.opId }.toSet()
        rejected += response.results.filter { it.status == OpStatus.REJECTED }.map { it.reason ?: "" }
        ops.removeAll { it.opId in finished }
        pulled += response.changes
        cursor = response.cursor
    }
}

fun op(n: Int) = WireOp(
    opId = "op$n", id = "item$n", kind = "reading", parentId = "room-1",
    patch = mapOf("temp" to 70.0, "rh" to 40.0), clientEditedAt = 1000L + n
)

class SyncEngineTest {
    private val server = MockWebServer()
    private lateinit var api: SyncApi

    @Before fun start() {
        server.start()
        api = ApiClient.create(server.url("/api/").toString(), NoAuthTokenProvider)
    }
    @After fun stop() = server.shutdown()

    private fun results(vararg pairs: Pair<String, String>) =
        pairs.joinToString(",") { (opId, status) -> """{"opId":"$opId","id":"x","status":"$status","rev":1}""" }

    @Test
    fun pushesPendingOpsAndClearsThem() = runBlocking {
        val store = FakeOutboxStore().apply { ops += listOf(op(1), op(2)) }
        server.enqueue(MockResponse().setBody("""{"results":[${results("op1" to "applied", "op2" to "duplicate")}],"changes":[],"cursor":7,"hasMore":false,"extra":"ignored"}"""))

        val outcome = SyncEngine(api, store).syncProject(1, "proj-abc")

        assertEquals(SyncOutcome.Done(pushed = 2, pulled = 0, conflicts = 0, rejected = 0), outcome)
        assertTrue(store.ops.isEmpty())
        assertEquals(7L, store.cursor)
        val request = server.takeRequest()
        assertEquals("/api/projects/proj-abc/sync", request.path)
        val body = request.body.readUtf8()
        assertTrue(body, body.contains("\"opId\":\"op1\"") && body.contains("\"cursor\":0"))
    }

    @Test
    fun pagesThroughHasMore() = runBlocking {
        val store = FakeOutboxStore()
        server.enqueue(MockResponse().setBody("""{"results":[],"changes":[{"id":"a","projectId":"p","kind":"room","data":{"name":"Kitchen"},"rev":3,"seq":1}],"cursor":1,"hasMore":true}"""))
        server.enqueue(MockResponse().setBody("""{"results":[],"changes":[{"id":"b","projectId":"p","kind":"room","conflict":true}],"cursor":2,"hasMore":false}"""))

        val outcome = SyncEngine(api, store).syncProject(1, "p")

        assertEquals(SyncOutcome.Done(pushed = 0, pulled = 2, conflicts = 1, rejected = 0), outcome)
        assertEquals("Kitchen", store.pulled.first().data["name"])
        assertEquals(2L, store.cursor)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun sendsBatchesOfAtMost200() = runBlocking {
        val store = FakeOutboxStore().apply { ops += (1..250).map { op(it) } }
        val first = (1..200).map { "op$it" to "applied" }.toTypedArray()
        val second = (201..250).map { "op$it" to "applied" }.toTypedArray()
        server.enqueue(MockResponse().setBody("""{"results":[${results(*first)}],"cursor":1}"""))
        server.enqueue(MockResponse().setBody("""{"results":[${results(*second)}],"cursor":2}"""))

        val outcome = SyncEngine(api, store).syncProject(1, "p")

        assertEquals(250, (outcome as SyncOutcome.Done).pushed)
        assertTrue(store.ops.isEmpty())
    }

    @Test
    fun networkErrorReturnsRetryAndKeepsOps() = runBlocking {
        val store = FakeOutboxStore().apply { ops += op(1) }
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        assertEquals(SyncOutcome.Retry, SyncEngine(api, store).syncProject(1, "p"))
        assertEquals(1, store.ops.size)
    }

    @Test
    fun serverErrorReturnsRetry() = runBlocking {
        val store = FakeOutboxStore().apply { ops += op(1) }
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(SyncOutcome.Retry, SyncEngine(api, store).syncProject(1, "p"))
        assertEquals(1, store.ops.size)
    }

    @Test
    fun authExpiredKeepsOps() = runBlocking {
        val store = FakeOutboxStore().apply { ops += op(1) }
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(SyncOutcome.AuthExpired, SyncEngine(api, store).syncProject(1, "p"))
        assertEquals(1, store.ops.size)
    }

    @Test
    fun rejectedOpLeavesOutboxAndIsReported() = runBlocking {
        val store = FakeOutboxStore().apply { ops += op(1) }
        server.enqueue(MockResponse().setBody("""{"results":[{"opId":"op1","id":"item1","status":"rejected","reason":"rh out of range"}],"cursor":3}"""))

        val outcome = SyncEngine(api, store).syncProject(1, "p")

        assertEquals(1, (outcome as SyncOutcome.Done).rejected)
        assertTrue(store.ops.isEmpty())
        assertEquals(listOf("rh out of range"), store.rejected)
    }

    @Test
    fun badRequestIsAPermanentFailure() = runBlocking {
        val store = FakeOutboxStore().apply { ops += op(1) }
        server.enqueue(MockResponse().setResponseCode(400))
        val outcome = SyncEngine(api, store).syncProject(1, "p")
        assertEquals(400, (outcome as SyncOutcome.Failed).httpCode)
    }
}
