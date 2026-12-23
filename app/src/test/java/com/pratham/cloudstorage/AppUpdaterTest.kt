package com.pratham.cloudstorage

import android.app.Activity
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.google.android.play.core.install.model.ActivityResult
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Runs against Google's own stand-in for Play. The real update needs a build installed from Play (device ledger). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdaterTest {
    private val app = RuntimeEnvironment.getApplication()
    private val play = FakeAppUpdateManager(app)
    private var storeOpened = 0
    private var storeWorks = true
    private val updater = AppUpdater(app, play) { storeOpened++; storeWorks }
    private val launcher = object : ActivityResultLauncher<IntentSenderRequest>() {
        override fun launch(input: IntentSenderRequest, options: ActivityOptionsCompat?) = Unit
        override fun unregister() = Unit
        override fun getContract(): ActivityResultContract<IntentSenderRequest, *> = throw UnsupportedOperationException()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun opened(required: Boolean = false) { updater.onAppInFront(required, launcher); idle() }
    private fun tapUpdate() { updater.update(launcher); idle() }

    @Test fun offersWhatPlayHasAndNothingOtherwise() {
        opened()
        assertNull(updater.state.value.offeredVersion)
        play.setUpdateAvailable(30)
        opened()
        assertEquals(30, updater.state.value.offeredVersion)
        assertFalse("opening the app never starts an update", play.isImmediateFlowVisible)
    }

    @Test fun laterHidesThisVersionButNotTheNext() {
        play.setUpdateAvailable(30); opened()
        updater.later()
        assertNull(updater.state.value.offeredVersion)
        opened()
        assertNull(updater.state.value.offeredVersion)
        play.setUpdateAvailable(31); opened()
        assertEquals(31, updater.state.value.offeredVersion)
    }

    @Test fun theButtonStartsPlaysOwnUpdateScreen() {
        play.setUpdateAvailable(30, AppUpdateType.IMMEDIATE)
        tapUpdate()
        assertTrue(play.isImmediateFlowVisible)
        assertEquals(0, storeOpened)
    }

    @Test fun withoutAnUpdateFromPlayTheStorePageOpens() {
        tapUpdate()
        assertFalse(play.isImmediateFlowVisible)
        assertEquals(1, storeOpened)
        assertFalse(updater.state.value.opening)
        assertFalse(updater.state.value.failed)
    }

    @Test fun anAnswerAfterTheScreenIsGoneDoesNothing() {
        play.setUpdateAvailable(30, AppUpdateType.IMMEDIATE)
        updater.update(launcher)
        updater.onAppInFront(true, launcher)
        updater.close()
        idle()
        assertFalse(play.isImmediateFlowVisible)
        assertEquals(0, storeOpened)
        assertNull(updater.state.value.offeredVersion)
    }

    @Test fun saysSoWhenNothingCouldBeOpened() {
        storeWorks = false
        tapUpdate()
        assertTrue(updater.state.value.failed)
        assertFalse(updater.state.value.opening)
    }

    @Test fun turningItDownIsNotAnErrorAndItCanBeTriedAgain() {
        play.setUpdateAvailable(30, AppUpdateType.IMMEDIATE)
        tapUpdate()
        updater.onResult(Activity.RESULT_CANCELED)
        assertEquals(AppUpdateUiState(), updater.state.value)
        updater.onResult(ActivityResult.RESULT_IN_APP_UPDATE_FAILED)
        assertTrue(updater.state.value.failed)
        tapUpdate()
        assertFalse(updater.state.value.failed)
    }

    @Test fun onlyARequiredUpdateThatWasCutShortCarriesOnByItself() {
        val unfinished = UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS
        assertTrue(UpdatePolicy.continueByItself(unfinished, required = true, turnedDown = false))
        assertFalse(UpdatePolicy.continueByItself(unfinished, required = false, turnedDown = false))
        assertFalse("no loop after a no", UpdatePolicy.continueByItself(unfinished, required = true, turnedDown = true))
        assertFalse(UpdatePolicy.continueByItself(UpdateAvailability.UPDATE_AVAILABLE, required = true, turnedDown = false))
        assertTrue(UpdatePolicy.canUpdateInPlace(unfinished, immediateAllowed = false))
        assertFalse(UpdatePolicy.canUpdateInPlace(UpdateAvailability.UPDATE_AVAILABLE, immediateAllowed = false))
    }

    @Test fun theStorePageIsThisApps() {
        val activity = org.robolectric.Robolectric.buildActivity(ComponentActivity::class.java).create().get()
        assertTrue(StorePage.open(activity))
        assertEquals("market://details?id=${activity.packageName}", shadowOf(activity).nextStartedActivity.dataString)
    }
}
