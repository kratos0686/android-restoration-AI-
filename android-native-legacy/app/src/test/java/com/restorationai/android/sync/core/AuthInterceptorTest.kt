package com.restorationai.android.sync.core

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AuthInterceptorTest {
    private val server = MockWebServer()
    private val refreshes = mutableListOf<Boolean>()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client(tokens: AuthTokenProvider) = OkHttpClient.Builder().addInterceptor(AuthInterceptor(tokens)).build()
    private fun get(c: OkHttpClient) = c.newCall(Request.Builder().url(server.url("/api/x")).build()).execute()

    @Test
    fun addsBearerHeader() {
        server.enqueue(MockResponse().setBody("ok"))
        get(client { "abc" }).close()
        assertEquals("Bearer abc", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun noTokenSendsNoHeader() {
        server.enqueue(MockResponse().setBody("ok"))
        get(client(NoAuthTokenProvider)).close()
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun unauthorizedTriggersOneRefreshAndRetry() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("ok"))
        val response = get(client { force -> refreshes += force; if (force) "new" else "old" })
        assertEquals(200, response.code)
        response.close()
        assertEquals(listOf(false, true), refreshes)
        assertEquals("Bearer old", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer new", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun secondUnauthorizedThrowsAuthExpired() {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))
        try {
            get(client { "t" })
            fail("expected AuthExpiredException")
        } catch (e: AuthExpiredException) {
            assertEquals(2, server.requestCount)
        }
    }
}
