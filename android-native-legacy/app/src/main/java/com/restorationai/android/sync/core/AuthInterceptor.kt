package com.restorationai.android.sync.core

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Supplies the sign-in token for API calls. Called on OkHttp's background thread, so blocking is fine.
 * Returns null when nobody is signed in.
 */
fun interface AuthTokenProvider {
    fun token(forceRefresh: Boolean): String?
}

/** Sign-in is not set up yet (no Firebase Auth in this app), so requests go without a token. */
object NoAuthTokenProvider : AuthTokenProvider {
    override fun token(forceRefresh: Boolean): String? = null
}

/**
 * The server refused our token even after one refresh: the tech has to sign in again.
 * An IOException so OkHttp reports it through the normal failure path instead of crashing its thread.
 */
class AuthExpiredException(message: String = "Sign in again") : IOException(message)

/** Adds `Authorization: Bearer`; on a 401 refreshes the token once and retries, then gives up. */
class AuthInterceptor(private val tokens: AuthTokenProvider) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val first = chain.proceed(withToken(request, tokens.token(forceRefresh = false)))
        if (first.code != 401) return first
        first.close()

        val fresh = tokens.token(forceRefresh = true) ?: throw AuthExpiredException()
        val retry = chain.proceed(withToken(request, fresh))
        if (retry.code == 401) {
            retry.close()
            throw AuthExpiredException()
        }
        return retry
    }

    private fun withToken(request: Request, token: String?): Request =
        if (token.isNullOrEmpty()) request
        else request.newBuilder().header("Authorization", "Bearer $token").build()
}
