package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.NodeStatus
import com.pratham.cloudstorage.OwnerPassword
import com.pratham.cloudstorage.PasswordChange
import com.pratham.cloudstorage.ServerService
import com.pratham.cloudstorage.UploadNotificationManager
import com.pratham.cloudstorage.nodeAuthStore
import com.pratham.cloudstorage.ui_v2.screens.PasswordChanged
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A new password for the owner, on the phone itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PasswordChangeTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
    private val accounts get() = app.nodeAuthStore()
    private val folder = Uri.parse("content://drive/tree/primary%3ACloud")

    @Before fun setUpPhone() {
        FakeAndroidKeyStore.install()
        app.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        NodeSecurity.establishLocalOwner(accounts, "Maya", "synthetic owner password")
        accounts.edit().putBoolean("guest_access_enabled", true).commit()
        prefs.edit().putString("selected_uri", folder.toString()).putString("relay_base_url", "https://relay.example").commit()
        UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED)
    }
    @After fun tidy() { ServerService.isServiceRunning = false; UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED) }

    private fun change(now: String?, next: String = "a new synthetic password", unlocked: Boolean = false) = runBlocking { PasswordChange.run(app, now, next, unlocked) }
    private fun started() = shadowOf(app).nextStartedService
    private fun signsIn(password: String) = NodeSecurity.login(accounts, "maya", password) != null

    @Test fun aCloudThatWasOnIsOffMeanwhileAndComesBack() {
        ServerService.isServiceRunning = true; prefs.edit().putBoolean("node_was_running", true).commit(); UploadNotificationManager.updateNodeStatus(NodeStatus.ACTIVE)
        // As the service does it: it isn't running at once, and its port is free a moment later.
        var free = false
        val service = thread {
            while (shadowOf(app).nextStoppedService == null) Thread.sleep(10)
            assertTrue("changed while it was on", signsIn("synthetic owner password"))
            UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPING); ServerService.isServiceRunning = false; prefs.edit().putBoolean("node_was_running", false).commit()
            Thread.sleep(300); assertNull("started before the port was free", started()); free = true; UploadNotificationManager.updateNodeStatus(NodeStatus.STOPPED)
        }
        assertEquals(PasswordChanged.Yes(publicFolderOff = true), change("synthetic owner password"))
        service.join(); assertTrue(free)
        assertEquals(ServerService.ACTION_START_SERVER, started().action); assertTrue(prefs.getBoolean("node_was_running", false))
        assertTrue(signsIn("a new synthetic password")); assertFalse(signsIn("synthetic owner password"))
        assertEquals("Maya", NodeSecurity.listProfiles(accounts).single { it.isOwner }.displayName)
    }

    @Test fun withoutTheOldPasswordThePhoneHasToBeUnlocked() {
        assertEquals(PasswordChanged.WrongNow, change("something else")); assertEquals(PasswordChanged.WrongNow, change(null))
        assertTrue(signsIn("synthetic owner password"))
        assertTrue(change(null, unlocked = true) is PasswordChanged.Yes)
        assertTrue(OwnerPassword.matches(accounts, "a new synthetic password")); assertNull("a cloud that was off stays off", started())
    }
}
