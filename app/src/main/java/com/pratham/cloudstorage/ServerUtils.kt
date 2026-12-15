package com.pratham.cloudstorage

import android.net.Uri
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder
import java.util.Collections
import java.util.Locale
import java.util.UUID

const val DEFAULT_PORT = 8080
const val LOCAL_BIND_HOST = "127.0.0.1"
private val NODE_ID_PATTERN = Regex("[A-Fa-f0-9]{64}")

fun buildLocalAccessUrl(port: Int = DEFAULT_PORT): String {
    require(port in 1..65535)
    return "http://$LOCAL_BIND_HOST:$port"
}

/** Sizes in the units people see elsewhere on Android and in the web console: decimal KB, MB and GB (G6). */
fun transferBytes(bytes: Long): String = when {
    bytes < 0 -> "unknown total"
    bytes >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB", bytes / 1e9)
    bytes >= 1_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1e6)
    bytes >= 1_000L -> String.format(Locale.US, "%.1f KB", bytes / 1e3)
    else -> "$bytes bytes"
}


/**
 * The embedded server is intentionally loopback-only. This legacy helper must
 * not turn host interface discovery into a false LAN advertisement.
 */
fun buildLocalAccessUrls(port: Int = DEFAULT_PORT): List<String> {
    require(port in 1..65535)
    return emptyList()
}

fun buildAdvertisedLocalAccessUrls(bindHost: String, port: Int = DEFAULT_PORT): List<String> {
    if (bindHost == LOCAL_BIND_HOST || bindHost == "localhost") return emptyList()
    return buildLanAccessUrls(port)
}

fun buildLanAccessUrls(port: Int = DEFAULT_PORT): List<String> {
    require(port in 1..65535)
    val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
    return Collections.list(interfaces)
        .flatMap { Collections.list(it.inetAddresses) }
        .filterIsInstance<Inet4Address>()
        .filter { address ->
            !address.isLoopbackAddress &&
                !address.isLinkLocalAddress &&
                !address.isAnyLocalAddress &&
                address.isSiteLocalAddress
        }
        .map { address -> "http://${address.hostAddress}:$port" }
        .distinct()
}

fun generateShareCode(): String {
    return UUID.randomUUID().toString()
        .replace("-", "")
        .take(10)
        .uppercase(Locale.US)
}

fun normalizeRelayBaseUrl(value: String): String {
    var normalized = value.trim()
    
    // Strip recurring protocol segments (fix for https://https:// bug)
    while (normalized.startsWith("https://https://", ignoreCase = true)) {
        normalized = normalized.substring(8)
    }
    while (normalized.startsWith("http://http://", ignoreCase = true)) {
        normalized = normalized.substring(7)
    }

    if (normalized.isEmpty()) return ""
    
    // Ensure it has a protocol
    if (!normalized.startsWith("http://", ignoreCase = true) && 
        !normalized.startsWith("https://", ignoreCase = true)) {
        normalized = "https://$normalized"
    }
    
    return normalized.trimEnd('/')
}

fun sanitizeUrl(url: String): String = normalizeRelayBaseUrl(url)

fun isValidNodeId(value: String): Boolean = NODE_ID_PATTERN.matches(value.trim())

fun normalizeNodeId(value: String): String? = value.trim().takeIf(::isValidNodeId)?.uppercase(Locale.US)

fun isLocalDevelopmentRelayBaseUrl(value: String): Boolean {
    val normalized = normalizeRelayBaseUrl(value)
    if (normalized.isBlank()) {
        return false
    }

    val host = runCatching { java.net.URI(normalized).host.orEmpty() }.getOrDefault("")
    return host.equals("127.0.0.1", ignoreCase = true) ||
        host.equals("localhost", ignoreCase = true) ||
        host.equals("0.0.0.0", ignoreCase = true) ||
        host.equals("::1", ignoreCase = true)
}

fun isAllowedRelayBaseUrl(value: String): Boolean {
    val normalized = normalizeRelayBaseUrl(value)
    val uri = runCatching { java.net.URI(normalized) }.getOrNull() ?: return false
    if (uri.userInfo != null || uri.query != null || uri.fragment != null || uri.host.isNullOrBlank()) return false
    return (uri.scheme.equals("https", ignoreCase = true)) ||
        (uri.scheme.equals("http", ignoreCase = true) && isLocalDevelopmentRelayBaseUrl(normalized))
}

fun resolveRelayBaseUrl(
    persistedValue: String,
    configuredValue: String
): String {
    val persisted = normalizeRelayBaseUrl(persistedValue)
    val configured = normalizeRelayBaseUrl(configuredValue)

    if (persisted.isBlank()) {
        return configured
    }

    return if (isLocalDevelopmentRelayBaseUrl(persisted) && configured.isNotBlank()) {
        configured
    } else {
        persisted
    }
}

object NodeUrlBuilder {
    private const val RELAY_BASE_DOMAIN = "https://relay.easystorage.cloud"
    const val CONTRACT_VERSION = "1"

    fun buildWebConsoleUrl(relayBaseUrl: String, shareCode: String): String? {
        val normalized = normalizeRelayBaseUrl(relayBaseUrl)
        val nodeId = normalizeNodeId(shareCode)
        if (normalized.isBlank() || nodeId == null || !isAllowedRelayBaseUrl(normalized)) {
            return null
        }
        return "$normalized/node/$nodeId"
    }

    fun buildRoleInviteUrl(relayBaseUrl: String, shareCode: String, inviteCode: String): String {
        val normalized = normalizeRelayBaseUrl(relayBaseUrl).ifBlank { RELAY_BASE_DOMAIN }
        require(isAllowedRelayBaseUrl(normalized)) { "Relay endpoint is not allowed" }
        val nodeId = normalizeNodeId(shareCode) ?: throw IllegalArgumentException("Invalid node identity")
        require(inviteCode.isNotBlank()) { "Invite code is required" }
        return "$normalized/#/console/$nodeId?invite=${encodeUrlSegment(inviteCode)}&v=$CONTRACT_VERSION"
    }

    /**
     * Standard URL for remote access via the relay browser
     */
    fun buildRelayBrowserUrl(shareCode: String): String {
        val nodeId = normalizeNodeId(shareCode) ?: throw IllegalArgumentException("Invalid node identity")
        return "$RELAY_BASE_DOMAIN/node/$nodeId"
    }

    fun buildRelayBrowserUrl(relayBaseUrl: String, shareCode: String): String? =
        buildWebConsoleUrl(relayBaseUrl, shareCode)

    fun buildInviteLink(shareCode: String): String {
        val nodeId = normalizeNodeId(shareCode) ?: throw IllegalArgumentException("Invalid node identity")
        val configuredHost = BuildConfig.APP_LINK_HOST.trim()
        return if (configuredHost.isNotBlank()) {
            Uri.Builder()
                .scheme("https")
                .authority(configuredHost)
                .appendPath("join")
                .appendQueryParameter("code", nodeId)
                .appendQueryParameter("v", CONTRACT_VERSION)
                .build()
                .toString()
        } else {
            Uri.Builder()
                .scheme("easystoragecloud")
                .authority("join")
                .appendQueryParameter("code", nodeId)
                .appendQueryParameter("v", CONTRACT_VERSION)
                .build()
                .toString()
        }
    }

    fun buildSharePayload(shareCode: String, relayBaseUrl: String = RELAY_BASE_DOMAIN): String {
        val inviteLink = buildInviteLink(shareCode)
        val publicUrl = buildRelayBrowserUrl(relayBaseUrl, shareCode) ?: buildRelayBrowserUrl(shareCode)
        return buildString {
            appendLine("Enablit node invite")
            appendLine()
            appendLine("Share code: $shareCode")
            appendLine("Invite link: $inviteLink")
            appendLine("Public console: $publicUrl")
            appendLine()
            append("Open the invite link in Enablit or paste the share code manually.")
        }
    }
}

fun encodeUrlSegment(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

private fun getLocalIpv4Address(): String? {
    val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
    return Collections.list(interfaces)
        .flatMap { Collections.list(it.inetAddresses) }
        .firstOrNull { address ->
            address is Inet4Address && !address.isLoopbackAddress && address.isSiteLocalAddress
        }
        ?.hostAddress
}


/**
 * S17: what a person can paste to identify a node - the 64-hex node ID, the console link
 * (`…/node/<id>`), or a join link (`easystoragecloud://join?code=<id>&v=1`) - normalized like
 * [normalizeNodeId]. Null otherwise (a short "connect code" cannot identify a node).
 */
fun nodeIdFromUserInput(raw: String): String? {
    val value = raw.trim()
    normalizeNodeId(value)?.let { return it }
    Regex("^https?://[^/?#]+/node/([A-Fa-f0-9]{64})/?$", RegexOption.IGNORE_CASE).find(value)?.let { return it.groupValues[1].uppercase(Locale.US) }
    return JoinLinkContract.parseQr(value, expectedHttpsHost = "")?.nodeId
}
