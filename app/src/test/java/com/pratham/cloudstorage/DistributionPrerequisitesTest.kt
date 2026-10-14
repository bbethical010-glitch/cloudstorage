package com.pratham.cloudstorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DistributionPrerequisitesTest {
    private val host = "invite.easystoragecloud.app"
    private val validNode = "b".repeat(64)

    @Test
    fun `manifest declares autoVerify app link and custom scheme`() {
        val manifest = File("src/main/AndroidManifest.xml").takeIf { it.exists() }
            ?: File("app/src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist", manifest.exists())
        val text = manifest.readText()

        assertTrue("Manifest must declare android:autoVerify=\"true\"", text.contains("android:autoVerify=\"true\""))
        assertTrue("Manifest must declare https scheme", text.contains("android:scheme=\"https\""))
        assertTrue("Manifest must declare pathPrefix=\"/join\"", text.contains("android:pathPrefix=\"/join\""))
        assertTrue("Manifest must declare easystoragecloud scheme", text.contains("android:scheme=\"easystoragecloud\""))
        assertTrue("Manifest must declare host=\"join\"", text.contains("android:host=\"join\""))
    }

    @Test
    fun `assetlinks json complies with digital asset links schema`() {
        val assetLinksFile = File("../github-pages/.well-known/assetlinks.json").takeIf { it.exists() }
            ?: File("github-pages/.well-known/assetlinks.json")
        assertTrue("assetlinks.json must exist", assetLinksFile.exists())
        val content = assetLinksFile.readText()

        assertTrue("Must declare handle_all_urls relation", content.contains("\"delegate_permission/common.handle_all_urls\""))
        assertTrue("Must declare namespace android_app", content.contains("\"namespace\": \"android_app\"") || content.contains("\"namespace\":\"android_app\""))
        assertTrue("Must declare package_name com.pratham.cloudstorage", content.contains("\"package_name\": \"com.pratham.cloudstorage\"") || content.contains("\"package_name\":\"com.pratham.cloudstorage\""))
        assertTrue("Must declare sha256_cert_fingerprints", content.contains("\"sha256_cert_fingerprints\""))

        val fpRegex = Regex("\"([0-9A-Fa-f]{2}:){31}[0-9A-Fa-f]{2}\"")
        assertTrue("Must contain colon-separated SHA-256 fingerprint", fpRegex.containsMatchIn(content))
    }

    @Test
    fun `public static pages exist and contain no leaked credentials`() {
        val pagesDir = File("../github-pages").takeIf { it.exists() } ?: File("github-pages")
        assertTrue("github-pages directory must exist", pagesDir.exists())

        val requiredPages = listOf(
            "index.html",
            "privacy/index.html",
            "support/index.html",
            "deletion/index.html",
            "terms/index.html",
            "join/index.html",
            ".well-known/assetlinks.json"
        )
        for (page in requiredPages) {
            val file = File(pagesDir, page)
            assertTrue("Required page $page must exist", file.exists())
            val text = file.readText()
            assertFalse("Page $page must not leak private passwords", text.contains("password123", ignoreCase = true))
            assertFalse("Page $page must not leak private session tokens", text.contains("X-Session-Token", ignoreCase = true))
            assertFalse("Page $page must not contain internal developer paths", text.contains("/home/", ignoreCase = true))
        }
    }

    @Test
    fun `join link contract strictly rejects ports userinfo and foreign hosts`() {
        val userinfo = "https://admin:secret@$host/join?code=$validNode&v=1"
        assertNull("URLs with userinfo must be rejected", JoinLinkContract.parseUri(userinfo, host))

        val port = "https://$host:8443/join?code=$validNode&v=1"
        assertNull("URLs with ports must be rejected", JoinLinkContract.parseUri(port, host))

        val foreign = "https://evil.attacker.com/join?code=$validNode&v=1"
        assertNull("URLs with foreign host must be rejected", JoinLinkContract.parseUri(foreign, host))

        val extraParam = "https://$host/join?code=$validNode&v=1&malicious=true"
        assertNull("URLs with unexpected query params must be rejected", JoinLinkContract.parseUri(extraParam, host))

        val nonHex = "https://$host/join?code=" + "z".repeat(64) + "&v=1"
        assertNull("Non-hex node ID must be rejected", JoinLinkContract.parseUri(nonHex, host))

        val shortNode = "https://$host/join?code=" + "b".repeat(63) + "&v=1"
        assertNull("Short node ID must be rejected", JoinLinkContract.parseUri(shortNode, host))
    }
}
