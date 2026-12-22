package com.example.core.network

import com.example.BuildConfig
import com.example.core.database.SessionPreferences
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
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
    val database: String = "ok",
    val googleAuth: String = "unconfigured",
    val smsProvider: String = "devsms",
    val smsStatus: String = "unconfigured",
    val devsmsConfigured: Boolean = false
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
data class GoogleAuthRequest(
    val idToken: String,
    val nonce: String = "",
    val deviceName: String = "Android"
)

@JsonClass(generateAdapter = true)
data class GoogleLinkRequest(
    val idToken: String,
    val nonce: String = ""
)

@JsonClass(generateAdapter = true)
data class IdentityInfoDto(
    val provider: String,
    val email: String = "",
    val emailVerified: Boolean = false,
    val displayName: String = "",
    val createdAt: String = "",
    val lastUsedAt: String = ""
)

@JsonClass(generateAdapter = true)
data class IdentitiesResponseDto(
    val identities: List<IdentityInfoDto> = emptyList(),
    val hasPassword: Boolean = true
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
    val fullName: String,
    val email: String = "",
    val isNewUser: Boolean = false,
    val authProvider: String = "password"
)

@JsonClass(generateAdapter = true)
data class OtpRequestBody(
    val phone: String,
    val purpose: String,
    val deviceId: String = "android",
    val idempotencyKey: String = ""
)

@JsonClass(generateAdapter = true)
data class OtpRequestResponseDto(
    val requested: Boolean = false,
    val purpose: String = "",
    val expiresInSeconds: Int = 300,
    val cooldownSeconds: Int = 60,
    val retryAfterSeconds: Int = 0
)

@JsonClass(generateAdapter = true)
data class OtpVerifyBody(
    val phone: String,
    val purpose: String,
    val code: String
)

@JsonClass(generateAdapter = true)
data class OtpVerifyResponseDto(
    val verified: Boolean = false
)

@JsonClass(generateAdapter = true)
data class OtpRegisterRequest(
    val fullName: String,
    val phone: String,
    val password: String,
    val otpCode: String,
    val deviceName: String = "Android"
)

@JsonClass(generateAdapter = true)
data class OtpLoginRequest(
    val phone: String,
    val otpCode: String,
    val deviceName: String = "Android"
)

@JsonClass(generateAdapter = true)
data class PasswordResetRequest(
    val contact: String,
    val otpCode: String,
    val newPassword: String
)

@JsonClass(generateAdapter = true)
data class OtpConfirmRequest(
    val phone: String,
    val code: String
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
    val errors: Map<String, String> = emptyMap(),
    val latestSeq: Long = 0L,
    val serverTime: String = ""
)

@JsonClass(generateAdapter = true)
data class SyncStatusDto(
    val acceptedCount: Long = 0L,
    val openConflicts: Long = 0L,
    val rejectedCount: Long = 0L,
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
    val clientVersion: Long = 1L,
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

    @POST("auth/google")
    suspend fun googleAuth(@Body body: GoogleAuthRequest): ApiResponse<TokenPairDto>

    @POST("auth/google/link")
    suspend fun linkGoogle(
        @Header("Authorization") bearer: String,
        @Body body: GoogleLinkRequest
    ): ApiResponse<IdentityInfoDto>

    @DELETE("auth/google/unlink")
    suspend fun unlinkGoogle(
        @Header("Authorization") bearer: String
    ): ApiResponse<Map<String, Boolean>>

    @GET("auth/identities")
    suspend fun listIdentities(
        @Header("Authorization") bearer: String
    ): ApiResponse<IdentitiesResponseDto>

    @POST("auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): ApiResponse<TokenPairDto>

    @POST("auth/logout")
    suspend fun logout(@Header("Authorization") bearer: String): ApiResponse<Map<String, Boolean>>

    @POST("auth/otp/request")
    suspend fun requestOtp(
        @Body body: OtpRequestBody,
        @Header("Idempotency-Key") idempotencyKey: String = body.idempotencyKey
    ): ApiResponse<OtpRequestResponseDto>

    @POST("auth/otp/verify")
    suspend fun verifyOtp(@Body body: OtpVerifyBody): ApiResponse<OtpVerifyResponseDto>

    @POST("auth/otp/register")
    suspend fun otpRegister(@Body body: OtpRegisterRequest): ApiResponse<TokenPairDto>

    @POST("auth/otp/login")
    suspend fun otpLogin(@Body body: OtpLoginRequest): ApiResponse<TokenPairDto>

    @POST("auth/otp/confirm")
    suspend fun otpConfirm(
        @Header("Authorization") bearer: String,
        @Body body: OtpConfirmRequest
    ): ApiResponse<Map<String, Boolean>>

    @POST("auth/password/reset")
    suspend fun resetPassword(@Body body: PasswordResetRequest): ApiResponse<Map<String, Boolean>>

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
    fun createApi(
        baseUrl: String,
        sessionPreferences: SessionPreferences? = null
    ): PulDaftarApi {
        val safeUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
        if (sessionPreferences != null) {
            clientBuilder.authenticator(TokenRefreshAuthenticator(safeUrl, sessionPreferences))
        }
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
