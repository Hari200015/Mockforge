package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class HttpMethod(val label: String) {
    GET("GET"),
    POST("POST"),
    PUT("PUT"),
    PATCH("PATCH"),
    DELETE("DELETE");

    companion object {
        fun fromString(raw: String): HttpMethod =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: GET
    }
}

enum class ValidationStatus(val label: String) {
    PASSED("PASSED"),
    FAILED("FAILED"),
    SKIPPED("SKIPPED");

    companion object {
        fun fromString(raw: String): ValidationStatus =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: SKIPPED
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class MockWorkspace(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val basePath: String = "/api/v1",
    val description: String = "",
    val defaultLatencyMs: Long = 120L,
    val serverPort: Long = 8989L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MockEndpoint(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val name: String = "",
    val method: String = "GET",
    val path: String = "/items",
    val statusCode: Long = 200L,
    val latencyMs: Long = 80L,
    val responseBody: String = "{}",
    val requestSchema: String = "",
    val responseSchema: String = "",
    val headersJson: String = "{\"Content-Type\":\"application/json\"}",
    val enabled: Boolean = true,
    val validateContract: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RequestLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val workspaceId: String = "",
    val endpointId: String = "",
    val method: String = "GET",
    val requestPath: String = "",
    val statusCode: Long = 200L,
    val simulatedLatencyMs: Long = 0L,
    val evaluationMs: Double = 0.0,
    val requestBody: String = "",
    val responseBody: String = "",
    val validationStatus: String = "PASSED",
    val validationSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
