package com.pratham.cloudstorage.relay

import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal class TurnCredentialsUnavailable(val status: HttpStatusCode, val errorCode: String) : Exception(errorCode)

private const val MAX_PROVIDER_RESPONSE_BYTES = 64 * 1024
private const val PROVIDER_CONCURRENCY_LIMIT = 4
private val providerSemaphore = Semaphore(PROVIDER_CONCURRENCY_LIMIT)

/** Called only after the requested Android node validates the caller's session. */
internal suspend fun fetchMeteredTurnCredentials(): String {
    if (!providerSemaphore.tryAcquire()) {
        throw TurnCredentialsUnavailable(HttpStatusCode.TooManyRequests, "turn_provider_busy")
    }
    try {
        return withContext(Dispatchers.IO) {
            val appName = System.getenv("METERED_APP_NAME")?.trim().orEmpty()
            val apiKey = System.getenv("METERED_API_KEY")?.trim().orEmpty()
            if (appName.isBlank() && apiKey.isBlank()) {
                throw TurnCredentialsUnavailable(HttpStatusCode.ServiceUnavailable, "turn_not_configured")
            }
            try {
                validateMeteredPair(appName, apiKey)
            } catch (_: RelayConfigurationException) {
                throw TurnCredentialsUnavailable(HttpStatusCode.ServiceUnavailable, "turn_configuration_invalid")
            }

            try {
                val encodedKey = URLEncoder.encode(apiKey, Charsets.UTF_8.name())
                val connection = URL("https://$appName.metered.live/api/v1/turn/credentials?apiKey=$encodedKey")
                    .openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "GET"
                    connection.instanceFollowRedirects = false
                    connection.setRequestProperty("Accept", "application/json")
                    connection.connectTimeout = 10_000
                    connection.readTimeout = 10_000
                    if (connection.responseCode != 200) {
                        throw TurnCredentialsUnavailable(HttpStatusCode.BadGateway, "turn_provider_unavailable")
                    }
                    val bytes = connection.inputStream.use { input ->
                        val output = java.io.ByteArrayOutputStream(MAX_PROVIDER_RESPONSE_BYTES)
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            if (output.size() + count > MAX_PROVIDER_RESPONSE_BYTES) {
                                throw TurnCredentialsUnavailable(HttpStatusCode.BadGateway, "turn_provider_response_too_large")
                            }
                            if (count > 0) output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                    val response = try {
                        decodeUtf8Strict(bytes)
                    } catch (_: RelayConfigurationException) {
                        throw TurnCredentialsUnavailable(HttpStatusCode.BadGateway, "turn_provider_invalid_response")
                    }
                    try {
                        validateTurnCredentialsJson(response)
                    } catch (_: RelayConfigurationException) {
                        throw TurnCredentialsUnavailable(HttpStatusCode.BadGateway, "turn_provider_invalid_response")
                    }
                    response
                } finally {
                    connection.disconnect()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (known: TurnCredentialsUnavailable) {
                throw known
            } catch (_: Exception) {
                // Do not expose the provider URL, API key, or transport exception to the caller.
                throw TurnCredentialsUnavailable(HttpStatusCode.BadGateway, "turn_provider_unavailable")
            }
        }
    } finally {
        providerSemaphore.release()
    }
}

/*
 * The connect/read timeouts bound each blocking socket operation. This provider
 * call intentionally has no stale-credential cache or absolute wall-clock
 * deadline; callers receive a fresh response or a sanitized provider error.
 */
