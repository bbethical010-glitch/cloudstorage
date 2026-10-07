package com.pratham.cloudstorage.relay

import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

internal class TurnCredentialsUnavailable(val status: HttpStatusCode, val errorCode: String) : Exception(errorCode)

/** Called only after the requested Android node validates the caller's session. */
internal suspend fun fetchMeteredTurnCredentials(): String = withContext(Dispatchers.IO) {
    val appName = System.getenv("METERED_APP_NAME")?.trim().orEmpty()
    val apiKey = System.getenv("METERED_API_KEY")?.trim().orEmpty()
    if (appName.isBlank() || apiKey.isBlank()) {
        throw TurnCredentialsUnavailable(HttpStatusCode.ServiceUnavailable, "turn_not_configured")
    }
    if (!appName.matches(Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?"))) {
        throw TurnCredentialsUnavailable(HttpStatusCode.ServiceUnavailable, "turn_configuration_invalid")
    }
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
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
