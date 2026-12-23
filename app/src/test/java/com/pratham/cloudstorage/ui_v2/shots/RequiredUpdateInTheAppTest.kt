package com.pratham.cloudstorage.ui_v2.shots

import android.content.Context
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ControlState
import com.pratham.cloudstorage.MainActivity
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real main screen, offline, with the minimum it last heard of. Opt-in: -PgraphiteShots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class RequiredUpdateInTheAppTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createEmptyComposeRule()
    private val before = ProxySelector.getDefault()

    /** No request may leave the test: the live backend must never decide its outcome. */
    @Before fun offline() = ProxySelector.setDefault(object : ProxySelector() {
        override fun select(uri: URI?) = listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1)))
        override fun connectFailed(uri: URI?, sa: SocketAddress?, e: IOException?) = Unit
    })
    @After fun online() = ProxySelector.setDefault(before)

    private fun openWithMinimum(minimum: Long, check: () -> Unit) {
        RuntimeEnvironment.getApplication().getSharedPreferences("control_plane", Context.MODE_PRIVATE)
            .edit().putLong("min_app_version_code", minimum).commit()
        // Both cases run in one process; a fresh start of the app has nothing in memory yet.
        ControlPlane::class.java.getDeclaredField("stateFlowInternal").apply { isAccessible = true }
            .let { @Suppress("UNCHECKED_CAST") (it.get(ControlPlane) as MutableStateFlow<ControlState?>).value = null }
        ActivityScenario.launch(MainActivity::class.java).use { check() }
    }

    private fun shows(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test fun anOldVersionOpensOnTheUpdateScreen() = openWithMinimum(BuildConfig.VERSION_CODE + 1L) {
        rule.waitUntil(20_000) { shows("Time for a quick update") }
        rule.onNodeWithText("Update Enablit").assertExists()
    }

    @Test fun aSupportedVersionOpensAsUsual() = openWithMinimum(BuildConfig.VERSION_CODE.toLong()) {
        rule.waitUntil(20_000) { rule.onAllNodes(isRoot()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithText("Time for a quick update").assertDoesNotExist()
    }
}
