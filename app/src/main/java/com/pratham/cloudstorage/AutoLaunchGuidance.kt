package com.pratham.cloudstorage

import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * Some OEMs withhold BOOT_COMPLETED from apps the user has not allowed to "auto launch", so the node
 * does not come back after a reboot. Device evidence (2026-12-10, OnePlus Nord 4 / Android 16): with
 * Auto launch off, BootReceiver never ran; with it on, the node restarted ~2 minutes after boot.
 *
 * Android exposes no API to read this setting, and the OEM screens are not exported to third-party
 * apps (the OnePlus list is permission-protected), so the app can only explain where it is and let the
 * owner confirm once.
 */
object AutoLaunchGuidance {
    enum class Family { OPLUS, VIVO, XIAOMI, HUAWEI }

    private const val PREFS = "cloud_storage_app"
    private const val KEY_ACKNOWLEDGED = "auto_launch_acknowledged"

    fun family(manufacturer: String?, brand: String?): Family? {
        val names = listOfNotNull(manufacturer, brand).map { it.trim().lowercase() }
        return when {
            names.any { it in setOf("oneplus", "oppo", "realme") } -> Family.OPLUS
            names.any { it in setOf("vivo", "iqoo") } -> Family.VIVO
            names.any { it in setOf("xiaomi", "redmi", "poco") } -> Family.XIAOMI
            names.any { it in setOf("huawei", "honor") } -> Family.HUAWEI
            else -> null
        }
    }

    fun steps(family: Family): String = when (family) {
        Family.OPLUS -> "Open Settings, search for “Auto launch”, and turn it on for Easy Storage Cloud."
        Family.VIVO -> "Open Settings, search for “Autostart” (or “Auto-start”), and allow Easy Storage Cloud."
        Family.XIAOMI -> "Open Settings, search for “Autostart”, and turn it on for Easy Storage Cloud."
        Family.HUAWEI -> "Open Settings, search for “App launch”, and let Easy Storage Cloud start automatically."
    }

    fun currentFamily(): Family? = family(Build.MANUFACTURER, Build.BRAND)

    fun isAcknowledged(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ACKNOWLEDGED, false)

    fun acknowledge(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ACKNOWLEDGED, true).apply()
    }

    /** Opens the Settings home, where the owner can search; the OEM list itself is not reachable. */
    fun openSettings(context: Context) {
        val settings = Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(settings) }.recoverCatching { context.startActivity(details) }
    }
}
