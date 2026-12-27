package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pratham.cloudstorage.NodeAutoStart
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ServerService
import com.pratham.cloudstorage.nodeAuthStore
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
import java.io.File

/** After an app update the phone's cloud stayed off until someone tapped it (found on a vivo, 2026-12-20). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NodeAutoStartTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE)
    private val folder = Uri.parse("content://drive/tree/primary%3ACloud")

    @Before fun setUpPhone() {
        FakeAndroidKeyStore.install()
        app.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        NodeSecurity.establishLocalOwner(app.nodeAuthStore(), "owner", "synthetic owner password")
        prefs.edit().putString("selected_uri", folder.toString()).putString("relay_base_url", "https://relay.example").putBoolean("node_was_running", true).commit()
    }

    @Test fun `a cloud that was on comes back with the same folder and address`() {
        assertTrue(NodeAutoStart.startIfWanted(app, "app_opened"))
        val start = shadowOf(app).nextStartedService
        assertEquals(ServerService::class.java.name, start.component!!.className)
        assertEquals(ServerService.ACTION_START_SERVER, start.action)
        assertEquals(folder.toString(), start.getStringExtra(ServerService.EXTRA_URI))
        assertEquals("https://relay.example", start.getStringExtra(ServerService.EXTRA_RELAY_BASE_URL))
    }

    @Test fun `a cloud turned off by hand stays off`() {
        prefs.edit().putBoolean("node_was_running", false).commit()
        assertFalse(NodeAutoStart.startIfWanted(app, "app_opened")); assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun `without access to the folder nothing starts`() {
        app.contentResolver.releasePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertFalse(NodeAutoStart.startIfWanted(app, "app_opened")); assertNull(shadowOf(app).nextStartedService)
        assertTrue("the wish to be on is kept", prefs.getBoolean("node_was_running", false))
    }

    @Test fun `opening the app does not record the cloud as turned off`() {
        val stopped = File("src/main/java/com/pratham/cloudstorage/MainActivity.kt").readText()
            .substringAfter("NodeStatus.STOPPED -> {").substringBefore("NodeStatus.ERROR -> {")
        assertFalse("a new process starts as STOPPED", stopped.contains("node_was_running"))
    }

    @Test fun `opening the app shows the cloud as waking up before the service reports`() {
        val resume = File("src/main/java/com/pratham/cloudstorage/MainActivity.kt").readText().substringAfter("override fun onResume()").substringBefore("override fun ")
        assertTrue(resume.contains("whenItStartsItself(NodeAutoStart.startIfWanted(") && resume.contains("showPendingNodeStatus(it)"))
    }
}
