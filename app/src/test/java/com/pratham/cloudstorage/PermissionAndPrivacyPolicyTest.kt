package com.pratham.cloudstorage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PermissionAndPrivacyPolicyTest {

    private fun resolveProjectFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app", relativePath),
            File("..", relativePath)
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw IllegalStateException("Could not resolve project file: $relativePath in $candidates")
    }

    /** Google Play takes nothing below Android 16 since 31 August 2026. */
    @Test
    fun theAppTargetsAndroid16() {
        val build = resolveProjectFile("build.gradle.kts").readText().takeIf { "targetSdk" in it }
            ?: resolveProjectFile("app/build.gradle.kts").readText()
        val target = Regex("""targetSdk = (\d+)""").find(build)!!.groupValues[1].toInt()
        assertTrue("targetSdk is $target", target >= 36)
    }

    /** Without it, Back on Android 16 skips an open menu or bottom sheet and leaves the app (docs/production/ANDROID_16.md). */
    @Test
    fun backStillClosesMenusAndSheetsOnAndroid16() {
        val application = Regex("""<application\b[^>]*>""").find(resolveProjectFile("src/main/AndroidManifest.xml").readText())!!.value
        assertTrue("Menus and sheets need the Back key until Compose is newer", """android:enableOnBackInvokedCallback="false"""" in application)
    }

    @Test
    fun testUnjustifiedPermissionsRemovedFromManifest() {
        val manifestFile = resolveProjectFile("src/main/AndroidManifest.xml")
        val content = manifestFile.readText()

        // Unjustified storage and media permissions must not be declared
        assertFalse(
            "READ_EXTERNAL_STORAGE must be removed as SAF is used exclusively",
            content.contains("android.permission.READ_EXTERNAL_STORAGE")
        )
        assertFalse(
            "READ_MEDIA_IMAGES must be removed as broad media access is prohibited",
            content.contains("android.permission.READ_MEDIA_IMAGES")
        )
        assertFalse(
            "READ_MEDIA_VIDEO must be removed as broad media access is prohibited",
            content.contains("android.permission.READ_MEDIA_VIDEO")
        )
        assertFalse(
            "READ_MEDIA_AUDIO must be removed as broad media access is prohibited",
            content.contains("android.permission.READ_MEDIA_AUDIO")
        )
        assertFalse(
            "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS must be removed as foreground service is used",
            content.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")
        )

        // Dead SDK metadata must not be declared
        assertFalse(
            "AdMob application ID meta-data must be removed",
            content.contains("com.google.android.gms.ads.APPLICATION_ID")
        )

        // Required and justified permissions must remain
        assertTrue(
            "INTERNET permission must be declared",
            content.contains("android.permission.INTERNET")
        )
        assertTrue(
            "ACCESS_NETWORK_STATE permission must be declared",
            content.contains("android.permission.ACCESS_NETWORK_STATE")
        )
        assertTrue(
            "FOREGROUND_SERVICE permission must be declared",
            content.contains("android.permission.FOREGROUND_SERVICE")
        )
        // Nothing uses it since 2026-12-29, and Google Play asks for a video of every type that is declared.
        assertFalse(
            "FOREGROUND_SERVICE_DATA_SYNC must stay out",
            content.contains("FOREGROUND_SERVICE_DATA_SYNC") || content.contains("""foregroundServiceType="dataSync"""")
        )
        assertTrue(
            "FOREGROUND_SERVICE_SPECIAL_USE permission must be declared for the always-on node",
            content.contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE")
        )
        // dataSync is stopped after 6 h per 24 h on Android 15+, so the node host must not use it.
        val serverService = Regex("""<service\s+android:name="\.ServerService"[\s\S]*?</service>""").find(content)?.value
        assertNotNull("ServerService must declare a <service> body with its special-use subtype", serverService)
        assertTrue("ServerService must be a specialUse foreground service",
            serverService!!.contains("""android:foregroundServiceType="specialUse""""))
        assertTrue("ServerService must explain its special use for Play review",
            serverService.contains("android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
        assertTrue(
            "POST_NOTIFICATIONS permission must be declared",
            content.contains("android.permission.POST_NOTIFICATIONS")
        )
        assertTrue(
            "RECEIVE_BOOT_COMPLETED permission must be declared",
            content.contains("android.permission.RECEIVE_BOOT_COMPLETED")
        )
        assertTrue(
            "WAKE_LOCK permission must be declared",
            content.contains("android.permission.WAKE_LOCK")
        )
        assertTrue(
            "CAMERA permission must be declared for the guarded document scanner",
            content.contains("android.permission.CAMERA")
        )
    }

    /** Without this Firebase makes a push token as soon as the app starts, before anyone said who the cloud is for. */
    @Test
    fun testFirebaseMakesNoTokenByItself() {
        val content = resolveProjectFile("src/main/AndroidManifest.xml").readText()
        assertTrue(Regex("android:name=\"firebase_messaging_auto_init_enabled\"\\s+android:value=\"false\"").containsMatchIn(content))
    }

    @Test
    fun testLauncherIconsAndBackupAttributesDeclaredInManifest() {
        val manifestFile = resolveProjectFile("src/main/AndroidManifest.xml")
        val content = manifestFile.readText()

        assertTrue(
            "android:icon must be declared in AndroidManifest.xml",
            content.contains("android:icon=\"@mipmap/ic_launcher\"")
        )
        assertTrue(
            "android:roundIcon must be declared in AndroidManifest.xml",
            content.contains("android:roundIcon=\"@mipmap/ic_launcher_round\"")
        )
        assertTrue(
            "android:allowBackup must be false",
            content.contains("android:allowBackup=\"false\"")
        )
        assertTrue(
            "android:dataExtractionRules must point to data_extraction_rules",
            content.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\"")
        )
        assertTrue(
            "android:fullBackupContent must point to backup_rules",
            content.contains("android:fullBackupContent=\"@xml/backup_rules\"")
        )
    }

    @Test
    fun testCameraScannerUsesRuntimePermissionGate() {
        val source = resolveProjectFile("src/main/java/com/pratham/cloudstorage/MainActivity.kt").readText()
        assertTrue("Document scanner must register a runtime permission result", source.contains("ActivityResultContracts.RequestPermission()"))
        assertTrue("Document scanner must check CAMERA before launching", source.contains("checkSelfPermission(this, Manifest.permission.CAMERA)"))
        assertTrue("Document scanner must route granted permission through the guarded launcher", source.contains("requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)"))
        assertTrue("QR scanner must use the same camera permission gate", source.contains("private fun launchQrScanner()"))
        assertTrue("Cancelled document captures must clear the temporary URI", source.contains("tempCameraUri = null"))
        assertTrue("Document capture cleanup must run even when saving fails", source.contains("filesViewModel.addScan(finished = ::discard)") && source.contains("contentResolver.delete(uri, null, null)") &&
            resolveProjectFile("src/main/java/com/pratham/cloudstorage/NativeFilesViewModel.kt").readText().contains(".invokeOnCompletion { finished() }"))
    }

    @Test
    fun testBackupAndDataExtractionRulesExcludeSensitiveState() {
        val dataExtractionRulesFile = resolveProjectFile("src/main/res/xml/data_extraction_rules.xml")
        val rulesContent = dataExtractionRulesFile.readText()

        assertTrue(
            "cloud-backup must exclude NodeAuthSettings.xml",
            rulesContent.contains("<exclude domain=\"sharedpref\" path=\"NodeAuthSettings.xml\"")
        )
        assertTrue(
            "cloud-backup must exclude cloud_storage_app.xml",
            rulesContent.contains("<exclude domain=\"sharedpref\" path=\"cloud_storage_app.xml\"")
        )
        assertTrue(
            "device-transfer must exclude NodeAuthSettings.xml",
            rulesContent.contains("<exclude domain=\"sharedpref\" path=\"NodeAuthSettings.xml\"")
        )
        assertTrue(
            "device-transfer must exclude cloud_storage_app.xml",
            rulesContent.contains("<exclude domain=\"sharedpref\" path=\"cloud_storage_app.xml\"")
        )

        val legacyBackupRulesFile = resolveProjectFile("src/main/res/xml/backup_rules.xml")
        val legacyContent = legacyBackupRulesFile.readText()
        assertTrue(
            "Legacy backup rules must exclude NodeAuthSettings.xml",
            legacyContent.contains("<exclude domain=\"sharedpref\" path=\"NodeAuthSettings.xml\"")
        )
        assertTrue(
            "Legacy backup rules must exclude cloud_storage_app.xml",
            legacyContent.contains("<exclude domain=\"sharedpref\" path=\"cloud_storage_app.xml\"")
        )
    }

    @Test
    fun testLocalOwnerResetRevokesAllSecurityState() {
        val prefs = MemoryPreferences()
        NodeSecurity.prepare(prefs)

        // Set up initial owner
        NodeSecurity.establishLocalOwner(prefs, "owner", "TestPassword123!")
        assertTrue("Owner setup should succeed", NodeSecurity.hasAccount(prefs))
        assertTrue("Node should be capable of serving", NodeSecurity.canServe(prefs))

        // Create role invite
        val invite = NodeSecurity.createInvite(prefs, "EDITOR", expiryHours = 24)
        assertNotNull("Invite must be created", invite)

        // Issue session
        val sessionToken = NodeSecurity.login(prefs, "owner", "TestPassword123!")
        assertNotNull("Session must be issued", sessionToken)

        // Reset owner locally
        NodeSecurity.resetLocalOwner(prefs)

        // Serving must now be prohibited
        assertFalse("Node cannot serve after owner reset", NodeSecurity.canServe(prefs))
        assertFalse("Account must be removed after owner reset", NodeSecurity.hasAccount(prefs))

        // Old session must be invalid
        val sessionValidation = NodeSecurity.sessionStatus(prefs, sessionToken!!)
        assertTrue("Old session must be revoked", sessionValidation is NodeSecurity.SessionStatus.Invalid)

        // Old invite must be revoked
        val foundInvite = NodeSecurity.findInvite(prefs, invite.code)
        assertTrue("Old invite must be revoked", foundInvite == null)
    }
}
