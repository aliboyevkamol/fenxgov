package com.example.core.network

import com.example.core.database.SessionPreferences
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Thread-safe OkHttp Authenticator that rotates expired PulDaftar server JWTs via /auth/refresh.
 * - Never retries /auth/refresh, /auth/login, /auth/register, or /auth/google to avoid loops.
 * - Clears server authentication flags if the refresh token is revoked or rejected (preserving offline data).
 * - Uses a Mutex so parallel 401 responses trigger only a single token rotation.
 */
class TokenRefreshAuthenticator(
    private val baseUrl: String,
    private val sessionPreferences: SessionPreferences
) : Authenticator {

    private val mutex = Mutex()
    private val refreshClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    override fun authenticate(route: Route?, response: Response): Request? {
        val path = response.request.url.encodedPath
        if (path.endsWith("/auth/refresh") ||
            path.endsWith("/auth/login") ||
            path.endsWith("/auth/register") ||
            path.endsWith("/auth/google")
        ) {
            return null
        }
        // Prevent infinite retry loops
        if (responseCount(response) >= 2) return null

        val attemptedAuth = response.request.header("Authorization")

        return runBlocking {
            mutex.withLock {
                val prefs = sessionPreferences.prefs.firstOrNull() ?: return@withLock null
                if (!prefs.isServerAuthenticated) return@withLock null

                // Another thread may have already rotated the token while we waited for the lock.
                val latestAccess = prefs.sessionToken
                if (!latestAccess.isNullOrBlank() && "Bearer $latestAccess" != attemptedAuth) {
                    return@withLock response.request.newBuilder()
                        .header("Authorization", "Bearer $latestAccess")
                        .build()
                }

                val refreshToken = prefs.refreshToken
                if (refreshToken.isNullOrBlank()) {
                    sessionPreferences.markServerSessionExpired()
                    return@withLock null
                }

                val safeBase = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
                val bodyJson = JSONObject().put("refreshToken", refreshToken).toString()
                val req = Request.Builder()
                    .url("${safeBase}auth/refresh")
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                val refreshResp = try {
                    refreshClient.newCall(req).execute()
                } catch (_: Exception) {
                    // Network failure during refresh: keep stored session for later retry.
                    return@withLock null
                }

                refreshResp.use { rr ->
                    if (!rr.isSuccessful) {
                        if (rr.code == 401 || rr.code == 403) {
                            sessionPreferences.markServerSessionExpired()
                        }
                        return@withLock null
                    }
                    val raw = rr.body?.string() ?: return@withLock null
                    val root = JSONObject(raw)
                    if (!root.optBoolean("success", false)) {
                        sessionPreferences.markServerSessionExpired()
                        return@withLock null
                    }
                    val data = root.optJSONObject("data") ?: return@withLock null
                    val newAccess = data.optString("accessToken", "")
                    val newRefresh = data.optString("refreshToken", "")
                    if (newAccess.isBlank()) {
                        sessionPreferences.markServerSessionExpired()
                        return@withLock null
                    }
                    sessionPreferences.updateServerTokens(
                        accessToken = newAccess,
                        refreshToken = newRefresh.ifBlank { null }
                    )
                    response.request.newBuilder()
                        .header("Authorization", "Bearer $newAccess")
                        .build()
                }
            }
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
