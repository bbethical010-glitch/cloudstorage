package com.pratham.cloudstorage

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Some phones force-stop apps that run for long, also one that is exempt from Android's battery saving. Nothing of the
 * app runs any more then: no alarm, no restart, no message. So the person is told the next time they open it.
 *
 * Device evidence (2026-12-27, vivo V2025 / Android 13): "stop com.pratham.cloudstorage due to stop by com.vivo.abe",
 * 33 minutes after the app was last on screen, with the cloud on.
 */
internal object StoppedByPhone {
    /** [again]: it happened although the person said that the setting against it is made. */
    data class Stop(val at: Long, val again: Boolean)

    private const val PREFS = "cloud_storage_app"
    private const val LOOKED_UNTIL = "phone_stop_looked_until"
    private const val AT = "phone_stop_at"
    private const val AGAIN = "phone_stop_again"
    private const val USER_REQUESTED = 10

    /**
     * Battery controls that were seen doing it. Android writes the same reason down when a person presses "Force stop" or
     * an update is installed, so an unknown name is not taken for the phone.
     */
    private val batteryControls = Regex("""\bby (com\.vivo\.abe)(?![\w.])""")

    fun byPhone(reason: Int, description: String?): Boolean = reason == USER_REQUESTED && batteryControls.containsMatchIn(description.orEmpty())

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * The stop the person has not answered yet, or null. Needs Android 11; older ones don't say who stopped an app.
     * The first look begins at the time this version was installed: older stops are not brought up after an update of
     * Enablit, but one that came before the person ever saw Home is (V2025, 2026-12-27: three minutes after the update).
     */
    @Synchronized
    fun find(context: Context, now: Long = System.currentTimeMillis()): Stop? {
        val prefs = prefs(context)
        if (!prefs.contains(LOOKED_UNTIL)) prefs.edit().putLong(LOOKED_UNTIL, installedAt(context)?.coerceAtMost(now) ?: now).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val looked = prefs.getLong(LOOKED_UNTIL, now)
            val newest = runCatching {
                (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getHistoricalProcessExitReasons(context.packageName, 0, 0)
                    .filter { it.timestamp > looked && byPhone(it.reason, it.description) }.maxOfOrNull { it.timestamp }
            }.onFailure { DebugEventLogger.failure("PHONE_STOP_LOOK", it) }.getOrNull()
            if (newest != null) {
                val edit = prefs.edit().putLong(LOOKED_UNTIL, newest)
                // With the cloud off nobody missed anything.
                if (prefs.getBoolean("node_was_running", false)) {
                    val again = BackgroundUse.setAt(context).let { it in 1 until newest }
                    DebugEventLogger.log("CLOUD_STOPPED_BY_PHONE at=${Instant.ofEpochMilli(newest)} settingMade=$again")
                    edit.putLong(AT, newest).putBoolean(AGAIN, again)
                }
                edit.apply()
            }
        }
        return if (prefs.contains(AT)) Stop(prefs.getLong(AT, 0), prefs.getBoolean(AGAIN, false)) else null
    }

    @Suppress("DEPRECATION")
    private fun installedAt(context: Context): Long? = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }
        .onFailure { DebugEventLogger.failure("PHONE_STOP_INSTALLED_AT", it) }.getOrNull()?.takeIf { it > 0 }

    fun answered(context: Context) = prefs(context).edit().remove(AT).remove(AGAIN).apply()

    /** "at 1:01 AM", "yesterday at 1:01 AM", "on December 24 at 1:01 AM". */
    fun whenItWas(context: Context, at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
        val time = DateFormat.getTimeFormat(context).apply { timeZone = java.util.TimeZone.getTimeZone(zone) }.format(at).replace('\u202f', ' ')
        val day: LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (day) {
            today -> "at $time"
            today.minusDays(1) -> "yesterday at $time"
            else -> "on ${DateUtils.formatDateRange(context, java.util.Formatter(), at, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR, zone.id)} at $time"
        }
    }
}

/**
 * The setting against [StoppedByPhone]. Its page may only be opened by the phone's own apps, and Android doesn't say how it
 * is set, so Enablit opens the Battery page before it, explains the rest, and goes by what the person says.
 */
internal object BackgroundUse {
    private const val PREFS = "cloud_storage_app"
    private const val SET_AT = "background_use_set_at"

    /** Read on the V2025, word for word: the first choice there has the name of the page. */
    const val PAGE = "Background power consumption management"
    val CHOICES = listOf(PAGE, "Restrict background power usage", "Don't restrict background power usage")

    /** Only phones whose page is known; for others there is the general advice about the battery. */
    fun onThisPhone(): Boolean = AutoLaunchGuidance.currentFamily() == AutoLaunchGuidance.Family.VIVO

    /** When the person said that it is made; 0 for never. */
    fun setAt(context: Context): Long = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(SET_AT, 0)
    fun toDo(context: Context): Boolean = onThisPhone() && setAt(context) == 0L

    fun made(context: Context, now: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(SET_AT, now).apply()
        StoppedByPhone.answered(context)
    }

    fun openBattery(context: Context) {
        fun open(action: String) = context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        runCatching { open(Intent.ACTION_POWER_USAGE_SUMMARY) }
            .recoverCatching { DebugEventLogger.failure("OPEN_BATTERY", it); open(android.provider.Settings.ACTION_SETTINGS) }
            .onFailure { DebugEventLogger.failure("OPEN_SETTINGS", it) }
    }
}
