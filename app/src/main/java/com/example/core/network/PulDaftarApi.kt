package com.example.core.network

import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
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
data class SyncBatchRequest(
    val businessId: String,
    val operations: List<SyncOperationDto>
)

@JsonClass(generateAdapter = true)
data class SyncOperationDto(
    val idempotencyKey: String,
    val entityType: String,
    val entityId: String,
    val operation: String
)

@JsonClass(generateAdapter = true)
data class SyncBatchResponse(
    val acceptedKeys: List<String>,
    val rejectedKeys: List<String> = emptyList()
)

interface PulDaftarApi {
    @GET("health")
    suspend fun health(): ApiResponse<HealthDto>

    @POST("sync/batch")
    suspend fun pushSyncBatch(
        @Header("Authorization") bearer: String,
        @Body body: SyncBatchRequest
    ): ApiResponse<SyncBatchResponse>
}

object NetworkFactory {
    fun createApi(baseUrl: String): PulDaftarApi {
        val safeUrl = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()
        return Retrofit.Builder()
            .baseUrl(safeUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(PulDaftarApi::class.java)
    }
}
