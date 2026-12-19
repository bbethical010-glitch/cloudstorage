package com.pratham.cloudstorage

import android.net.Uri

/** Links that open this app, so they use its link domain ([BuildConfig.APP_LINK_HOST]). */
fun NodeUrlBuilder.buildInviteLink(shareCode: String): String {
    val nodeId = normalizeNodeId(shareCode) ?: throw IllegalArgumentException("Invalid node identity")
    val configuredHost = BuildConfig.APP_LINK_HOST.trim()
    return if (configuredHost.isNotBlank()) {
        Uri.Builder()
            .scheme("https")
            .authority(configuredHost)
            .appendPath("join")
            .appendQueryParameter("code", nodeId)
            .appendQueryParameter("v", NodeUrlBuilder.CONTRACT_VERSION)
            .build()
            .toString()
    } else {
        Uri.Builder()
            .scheme("easystoragecloud")
            .authority("join")
            .appendQueryParameter("code", nodeId)
            .appendQueryParameter("v", NodeUrlBuilder.CONTRACT_VERSION)
            .build()
            .toString()
    }
}

fun NodeUrlBuilder.buildSharePayload(shareCode: String, relayBaseUrl: String = NodeUrlBuilder.RELAY_BASE_DOMAIN): String {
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
