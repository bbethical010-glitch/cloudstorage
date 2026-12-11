package com.pratham.cloudstorage.relay

import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal const val DEFAULT_TURN_CREDENTIAL_TTL_SECONDS = 6L * 60 * 60
internal const val MIN_TURN_CREDENTIAL_TTL_SECONDS = 10L * 60
internal const val MAX_TURN_CREDENTIAL_TTL_SECONDS = 24L * 60 * 60
internal const val MIN_TURN_SHARED_SECRET_LENGTH = 32
internal const val MAX_TURN_URLS = 8

/**
 * Self-hosted TURN (coturn `use-auth-secret`) using the TURN REST API credential scheme:
 * username = "<expiry unix seconds>:<nodeId>", credential = base64(HMAC-SHA1(secret, username)).
 *
 * The relay and coturn share [secret]; nothing long-lived ever leaves the relay. Credentials are
 * minted per request: for signed-in browsers via `/api/turn-credentials`, and for the phone with
 * every WebRTC offer forwarded to it (its tunnel outlives any single credential).
 *
 * coturn checks the expiry on every authenticated request, including allocation refreshes, so a
 * TURN session cannot outlive its credential. [ttlSeconds] defaults to 6 hours to cover long
 * transfers while keeping a leaked credential short-lived.
 */
internal data class TurnSecretConfig(
    val urls: List<String>,
    val secret: String,
    val ttlSeconds: Long
) {
    override fun toString(): String = "TurnSecretConfig(urls=$urls, secret=<redacted>, ttlSeconds=$ttlSeconds)"
}

internal object TurnRestCredentials {
    fun username(expiryEpochSeconds: Long, nodeId: String): String = "$expiryEpochSeconds:$nodeId"

    fun credential(secret: String, username: String): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA1"))
        return Base64.getEncoder().encodeToString(mac.doFinal(username.toByteArray(Charsets.UTF_8)))
    }

    /** One entry per TURN URL, all sharing one freshly minted username/credential, after [stun]. */
    fun iceServers(
        config: TurnSecretConfig,
        nodeId: String,
        nowMillis: Long,
        stun: List<Map<String, String>>
    ): List<Map<String, String>> {
        val user = username(nowMillis / 1_000 + config.ttlSeconds, nodeId)
        val password = credential(config.secret, user)
        return stun + config.urls.map { url ->
            linkedMapOf("urls" to url, "username" to user, "credential" to password)
        }
    }
}

/** Reads TURN_SHARED_SECRET / TURN_URLS / TURN_CREDENTIAL_TTL_SECONDS. Null when not configured. */
internal fun parseTurnSecretConfig(environment: Map<String, String>, ttlSeconds: Long): TurnSecretConfig? {
    val secret = environment["TURN_SHARED_SECRET"]?.trim().orEmpty()
    val rawUrls = environment["TURN_URLS"]?.trim().orEmpty()
    if (secret.isEmpty() && rawUrls.isEmpty()) return null
    if (secret.isEmpty() || rawUrls.isEmpty()) {
        // Optional: a half-configured deploy (secret not added in Render yet) runs without TURN.
        println("TURN_SECRET disabled: TURN_SHARED_SECRET and TURN_URLS must both be set")
        return null
    }
    if (secret.length < MIN_TURN_SHARED_SECRET_LENGTH || secret.any { it.isWhitespace() || it.isISOControl() }) {
        throw RelayConfigurationException("TURN_SHARED_SECRET must be at least $MIN_TURN_SHARED_SECRET_LENGTH characters without spaces")
    }
    val urls = rawUrls.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (urls.isEmpty() || urls.size > MAX_TURN_URLS) {
        throw RelayConfigurationException("TURN_URLS must list 1 to $MAX_TURN_URLS URLs")
    }
    urls.forEach { url ->
        if (!isValidTurnUrl(url)) throw RelayConfigurationException("TURN_URLS must contain only valid turn: or turns: URLs")
    }
    return TurnSecretConfig(urls, secret, ttlSeconds)
}
