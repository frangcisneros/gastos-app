package com.gastosapp.data.feedback

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

sealed class FeedbackTransportResult {
    data class Success(val issueNumber: Int?, val issueUrl: String?) : FeedbackTransportResult()
    data class RetryableFailure(val reason: String) : FeedbackTransportResult()
    data class PermanentFailure(val reason: String) : FeedbackTransportResult()
}

interface FeedbackTransport {
    suspend fun send(payload: FeedbackRequestPayload): FeedbackTransportResult
}

/**
 * HTTP client for submitting feedback payloads to the Cloudflare Worker proxy.
 * Uses only HttpURLConnection without background polling or network-state listeners.
 */
class HttpFeedbackTransport(
    private val endpoint: String,
    private val token: String = "",
    private val allowCleartextLocal: Boolean = false,
) : FeedbackTransport {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun send(payload: FeedbackRequestPayload): FeedbackTransportResult {
        val trimmedEndpoint = endpoint.trim()
        if (!isValidEndpoint(trimmedEndpoint)) {
            return FeedbackTransportResult.PermanentFailure(
                "La URL de feedback no es válida o no está configurada."
            )
        }

        val serializedBody = json.encodeToString(payload)

        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(trimmedEndpoint)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    if (token.isNotBlank()) {
                        setRequestProperty("X-Feedback-Token", token.trim())
                    }
                }

                connection.outputStream.use { out ->
                    out.write(serializedBody.toByteArray(Charsets.UTF_8))
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val rawResponse = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val parsed = runCatching {
                    if (rawResponse.isNotBlank()) json.decodeFromString<FeedbackResponsePayload>(rawResponse)
                    else null
                }.getOrNull()

                when {
                    code in 200..299 && parsed?.ok == true -> {
                        FeedbackTransportResult.Success(
                            issueNumber = parsed.issueNumber,
                            issueUrl = parsed.issueUrl,
                        )
                    }
                    code in 200..299 -> {
                        FeedbackTransportResult.RetryableFailure(
                            parsed?.error?.takeIf { it.isNotBlank() } ?: "Respuesta inesperada del servidor"
                        )
                    }
                    code == 408 || code == 429 || code >= 500 -> {
                        FeedbackTransportResult.RetryableFailure(
                            parsed?.error?.takeIf { it.isNotBlank() } ?: "Error temporal del servidor ($code)"
                        )
                    }
                    else -> {
                        FeedbackTransportResult.PermanentFailure(
                            parsed?.error?.takeIf { it.isNotBlank() } ?: "Error HTTP $code"
                        )
                    }
                }
            } catch (_: UnknownHostException) {
                FeedbackTransportResult.RetryableFailure("Sin conexión a Internet")
            } catch (_: ConnectException) {
                FeedbackTransportResult.RetryableFailure("Sin conexión a Internet")
            } catch (_: SocketTimeoutException) {
                FeedbackTransportResult.RetryableFailure("Tiempo de espera agotado")
            } catch (e: IOException) {
                FeedbackTransportResult.RetryableFailure(
                    e.message?.takeIf { it.isNotBlank() } ?: "Sin conexión a Internet"
                )
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun isValidEndpoint(url: String): Boolean {
        if (url.isBlank()) return false
        if (url.startsWith("https://", ignoreCase = true)) return true
        if (allowCleartextLocal) {
            return url.startsWith("http://localhost", ignoreCase = true) ||
                url.startsWith("http://10.0.2.2", ignoreCase = true) ||
                url.startsWith("http://127.0.0.1", ignoreCase = true)
        }
        return false
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 15_000
    }
}
