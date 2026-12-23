package com.restorationai.android.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.restorationai.android.BuildConfig
import com.restorationai.android.sync.core.ApiClient
import com.restorationai.android.sync.core.AuthTokenProvider
import com.restorationai.android.sync.core.NoAuthTokenProvider
import com.restorationai.android.sync.core.SyncApi

/**
 * One place that knows where the backend is and how to sign requests.
 *
 * STUB: the plan signs in with Firebase Auth. There is no Firebase project wired into this app yet,
 * so [tokenProvider] defaults to [NoAuthTokenProvider] (no Authorization header). When Firebase is
 * added, set it once at startup, e.g.
 *   SyncServices.tokenProvider = AuthTokenProvider { force ->
 *       Tasks.await(FirebaseAuth.getInstance().currentUser!!.getIdToken(force)).token }
 */
object SyncServices {
    private const val TAG = "SyncServices"

    /** Backend base URL from -PapiBaseUrl or API_BASE_URL in .env. Empty means sync is off. */
    val baseUrl: String? = ApiClient.normalizeBaseUrl(BuildConfig.API_BASE_URL)

    val enabled: Boolean get() = baseUrl != null

    @Volatile
    var tokenProvider: AuthTokenProvider = NoAuthTokenProvider
        set(value) {
            field = value
            cached = null
        }

    @Volatile
    private var cached: SyncApi? = null

    /** The Retrofit client, or null when sync is off or the URL is malformed. */
    fun api(): SyncApi? {
        cached?.let { return it }
        val url = baseUrl ?: return null
        return try {
            ApiClient.create(url, tokenProvider).also { cached = it }
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "API_BASE_URL is not a valid URL: $url", e)
            null
        }
    }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }
    }
}
