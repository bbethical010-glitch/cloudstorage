package com.pratham.cloudstorage

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * The only accepted node-join payloads. A node ID is an address, never an
 * authentication credential, and must be the self-certifying 64-hex identity
 * advertised by the relay.
 */
object JoinLinkContract {
    private const val CONTRACT_VERSION = "1"
    private const val CUSTOM_SCHEME = "easystoragecloud"
    private const val CUSTOM_HOST = "join"
    private const val HTTPS_SCHEME = "https"
    private const val JOIN_PATH = "/join"
    private val NODE_ID = Regex("[A-Fa-f0-9]{64}")

    enum class Source { CUSTOM_SCHEME, APP_LINK, QR_CODE }

    data class Target(val nodeId: String, val source: Source)

    fun parseUri(raw: String, expectedHttpsHost: String): Target? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (uri.userInfo != null || uri.fragment != null || uri.port != -1) return null

        val source = when {
            uri.scheme.equals(CUSTOM_SCHEME, ignoreCase = true) &&
                uri.host.equals(CUSTOM_HOST, ignoreCase = true) &&
                uri.rawPath.orEmpty().isBlank() -> Source.CUSTOM_SCHEME
            uri.scheme.equals(HTTPS_SCHEME, ignoreCase = true) &&
                uri.host.equals(expectedHttpsHost.trim(), ignoreCase = true) &&
                uri.rawPath == JOIN_PATH -> Source.APP_LINK
            else -> return null
        }
        return parseCode(uri.rawQuery)?.let { Target(it, source) }
    }

    /**
     * The QR/deep-link payload for a node, or null when [nodeId] is not a valid 64-hex identity
     * (never a placeholder payload that the scanner would reject). Round-trips through [parseQr].
     */
    fun qrPayload(nodeId: String): String? =
        nodeId.trim().takeIf { NODE_ID.matches(it) }?.let { "$CUSTOM_SCHEME://$CUSTOM_HOST?code=${it.uppercase()}&v=$CONTRACT_VERSION" }

    fun parseQr(raw: String, expectedHttpsHost: String): Target? {
        val value = raw.trim()
        if (NODE_ID.matches(value)) return Target(value.uppercase(), Source.QR_CODE)
        return parseUri(value, expectedHttpsHost)?.copy(source = Source.QR_CODE)
    }

    private fun parseCode(rawQuery: String?): String? {
        val query = rawQuery ?: return null
        val fields = query.split('&')
        if (fields.size != 2) return null
        val pairs = fields.map { it.split('=', limit = 2) }
        if (pairs.any { it.size != 2 }) return null
        val values = pairs.associate { it[0] to it[1] }
        if (values.keys != setOf("code", "v") || values["v"] != CONTRACT_VERSION || values["code"].orEmpty().isBlank()) return null
        val decoded = runCatching { URLDecoder.decode(values["code"], StandardCharsets.UTF_8.name()) }.getOrNull() ?: return null
        return decoded.takeIf { NODE_ID.matches(it) }?.uppercase()
    }
}
