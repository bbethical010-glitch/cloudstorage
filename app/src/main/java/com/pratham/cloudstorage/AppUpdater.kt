package com.pratham.cloudstorage

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What to do with Google Play's answer. Kept apart from Play's classes so every case can be tested. */
internal object UpdatePolicy {
    /** An update that Play has, or one that was begun and not finished. */
    fun available(availability: Int): Boolean =
        availability == UpdateAvailability.UPDATE_AVAILABLE ||
            availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS

    fun canUpdateInPlace(availability: Int, immediateAllowed: Boolean): Boolean =
        availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ||
            (availability == UpdateAvailability.UPDATE_AVAILABLE && immediateAllowed)

    /** An unfinished update carries on by itself only when it is required and nobody just turned it down. */
    fun continueByItself(availability: Int, required: Boolean, turnedDown: Boolean): Boolean =
        required && !turnedDown && availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS

    fun offer(availability: Int, availableVersion: Int, putOffVersion: Int): Int? =
        availableVersion.takeIf { available(availability) && it != putOffVersion }
}

data class AppUpdateUiState(
    /** Version to offer in the card that can be closed, or null. */
    val offeredVersion: Int? = null,
    /** From the tap until Play's own screen, the store or an error shows. */
    val opening: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Updates the app through Google Play. Play shows its own full-screen update; where it can't (the app wasn't
 * installed from Play, or Play is missing) the store page opens instead. Whether an update is *required* is decided
 * by [ControlPlane.updateRequired], never here.
 */
class AppUpdater(
    private val context: Context,
    private val play: AppUpdateManager,
    private val openStore: () -> Boolean = { StorePage.open(context) },
) {
    private val prefs = context.applicationContext.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val stateInternal = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = stateInternal.asStateFlow()
    private var turnedDown = false
    private var closed = false

    /** The screen is gone. Play may still answer afterwards; nothing may open or start from it then. */
    fun close() { closed = true }

    /** The app came to the front: see whether Play has something, and pick up a required update that was cut short. */
    fun onAppInFront(required: Boolean, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        play.appUpdateInfo.addOnSuccessListener { info ->
            if (closed) return@addOnSuccessListener
            val availability = info.updateAvailability()
            change { it.copy(offeredVersion = UpdatePolicy.offer(availability, info.availableVersionCode(), prefs.getInt(PUT_OFF, 0))) }
            if (UpdatePolicy.continueByItself(availability, required, turnedDown)) startInPlace(info, launcher)
        }.addOnFailureListener {
            // Not installed from Play, or Play is missing: there is nothing to offer.
            change { it.copy(offeredVersion = null) }
        }
    }

    fun update(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        if (stateInternal.value.opening) return
        turnedDown = false
        change { it.copy(opening = true, failed = false) }
        // Play accepts each answer once, so every try starts with a new one.
        play.appUpdateInfo.addOnSuccessListener { info ->
            if (closed) return@addOnSuccessListener
            val inPlace = UpdatePolicy.canUpdateInPlace(info.updateAvailability(), info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE))
            if (!inPlace || !startInPlace(info, launcher)) goToStore()
        }.addOnFailureListener { goToStore() }
    }

    /** Play's screen closed. After a finished update the app restarts, so this is normally a "no" or an error. */
    fun onResult(resultCode: Int) {
        turnedDown = resultCode != Activity.RESULT_OK
        change { it.copy(opening = false, failed = resultCode != Activity.RESULT_OK && resultCode != Activity.RESULT_CANCELED) }
    }

    fun openStorePage() = goToStore()

    /** Closes the card for this version; the next version shows it again. */
    fun later() {
        val version = stateInternal.value.offeredVersion ?: return
        prefs.edit().putInt(PUT_OFF, version).apply()
        change { it.copy(offeredVersion = null) }
    }

    private fun startInPlace(info: AppUpdateInfo, launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean = try {
        play.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build())
    } catch (_: IntentSender.SendIntentException) {
        false
    } catch (_: ActivityNotFoundException) {
        false
    }

    private fun goToStore() {
        if (closed) return
        val opened = openStore()
        change { it.copy(opening = false, failed = !opened) }
    }

    private fun change(update: (AppUpdateUiState) -> AppUpdateUiState) {
        stateInternal.value = update(stateInternal.value)
    }

    private companion object {
        const val PUT_OFF = "put_off_version"
    }
}

/** This app's page on Google Play: in the Play app, or in a browser on phones without it. */
object StorePage {
    // The debug build shares the release package name, so both lead to the same page.
    fun open(context: Context): Boolean {
        val inPlay = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}")).setPackage("com.android.vending")
        val inBrowser = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${context.packageName}"))
        return listOf(inPlay, inBrowser).any { intent ->
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }
}
