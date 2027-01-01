package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class BackendApiResponse(
    val statusCode: Int,
    val body: String
)

/**
 * Authenticated HTTPS client for the independent Boti backend control plane.
 * Contains zero embedded backend secrets or service-account credentials.
 * Uses Firebase Auth ID token Bearer headers exclusively.
 */
class BotiBackendClient(
    private val baseUrl: String = ""
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && isAllowedUrl(baseUrl)

    private fun isAllowedUrl(raw: String): Boolean {
        return try {
            val url = URL(raw)
            when (url.protocol.lowercase()) {
                "https" -> true
                "http" -> BuildConfig.DEBUG && (url.host == "127.0.0.1" || url.host == "10.0.2.2")
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun postJson(
        path: String,
        idToken: String,
        payload: JSONObject,
        idempotencyKey: String? = null
    ): Result<BackendApiResponse> = withContext(Dispatchers.IO) {
        if (!isConfigured) {
            return@withContext Result.failure(
                IllegalStateException("Backend control plane URL is not configured; request queued for worker.")
            )
        }
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        val fullUrl = baseUrl.trimEnd('/') + cleanPath
        if (!isAllowedUrl(fullUrl)) {
            return@withContext Result.failure(SecurityException("Refusing insecure non-HTTPS backend URL."))
        }
        runCatching {
            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
                if (!idempotencyKey.isNullOrBlank()) {
                    setRequestProperty("Idempotency-Key", idempotencyKey.take(64))
                }
            }
            try {
                conn.outputStream.use { out ->
                    out.write(payload.toString().toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    throw IllegalStateException("Backend HTTP $code: ${body.take(200)}")
                }
                BackendApiResponse(statusCode = code, body = body)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun checkReadiness(): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext Result.success(false)
        val fullUrl = baseUrl.trimEnd('/') + "/readyz"
        runCatching {
            val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }
    }
}
