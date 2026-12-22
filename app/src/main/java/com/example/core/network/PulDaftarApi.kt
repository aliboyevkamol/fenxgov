package com.example.core.network

import com.example.BuildConfig
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class ApiResponse<T>(
    val success: Boolean,
    val data: T? = null,
    val error: ApiError? = null
)

@JsonClass(generateAdapter = true)
data class ApiError(
    val code: String,
    val message: String
)

@JsonClass(generateAdapter = true)
data class HealthDto(
    val status: String,
    val version: String = "2.0.0",
    val database: String = "ok"
)

@JsonClass(generateAdapter = true)
data class AuthRegisterRequest(
    val fullName: String,
    val phone: String = "",
    val email: String = "",
    val password: String,
    val deviceName: String = "Android"
)

@JsonClass(generateAdapter = true)
data class AuthLoginRequest(
    val contact: String,
    val password: String,
    val deviceName: String = "Android"
)

@JsonClass(generateAdapter = true)
data class RefreshRequest(
    val refreshToken: String
)

@JsonClass(generateAdapter = true)
data class TokenPairDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val userId: String,
    val sessionId: String,
    val fullName: String
)

@JsonClass(generateAdapter = true)
data class SyncBatchRequest(
    val businessId: String? = null,
    val operations: List<SyncOperationDto>
)

@JsonClass(generateAdapter = true)
data class SyncOperationDto(
    val idempotencyKey: String,
    val scope: String = "PERSONAL",
    val businessId: String? = null,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val clientVersion: Long = 1L,
    val payloadJson: String = "{}"
)

@JsonClass(generateAdapter = true)
data class SyncBatchResponse(
    val acceptedKeys: List<String> = emptyList(),
    val conflictKeys: List<String> = emptyList(),
    val rejectedKeys: List<String> = emptyList(),
    val latestSeq: Long = 0L,
    val serverTime: String = ""
)

@JsonClass(generateAdapter = true)
data class SyncStatusDto(
    val acceptedCount: Long = 0L,
    val openConflicts: Long = 0L,
    val latestSeq: Long = 0L,
    val serverTime: String = ""
)

@JsonClass(generateAdapter = true)
data class SyncChangeDto(
    val seq: Long,
    val idempotencyKey: String,
    val scope: String,
    val businessId: String? = null,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val payloadJson: String = "{}",
    val processedAt: String = ""
)

interface PulDaftarApi {
    @GET("health")
    suspend fun health(): ApiResponse<HealthDto>

    @POST("auth/register")
    suspend fun register(@Body body: AuthRegisterRequest): ApiResponse<TokenPairDto>

    @POST("auth/login")
    suspend fun login(@Body body: AuthLoginRequest): ApiResponse<TokenPairDto>

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): ApiResponse<TokenPairDto>

    @POST("auth/logout")
    suspend fun logout(@Header("Authorization") bearer: String): ApiResponse<Map<String, Boolean>>

    @POST("sync/batch")
    suspend fun pushSyncBatch(
        @Header("Authorization") bearer: String,
        @Body body: SyncBatchRequest
    ): ApiResponse<SyncBatchResponse>

    @GET("sync/status")
    suspend fun syncStatus(@Header("Authorization") bearer: String): ApiResponse<SyncStatusDto>

    @GET("sync/changes")
    suspend fun syncChanges(
        @Header("Authorization") bearer: String,
        @Query("sinceSeq") sinceSeq: Long,
        @Query("limit") limit: Int = 100
    ): ApiResponse<List<SyncChangeDto>>
}

object NetworkFactory {
    fun createApi(baseUrl: String): PulDaftarApi {
        val safeUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
        if (BuildConfig.DEBUG) {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Authorization")
                redactHeader("Cookie")
            }
            clientBuilder.addInterceptor(logging)
        }
        return Retrofit.Builder()
            .baseUrl(safeUrl)
            .client(clientBuilder.build())
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(PulDaftarApi::class.java)
    }
}
