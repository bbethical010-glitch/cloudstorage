package com.pratham.cloudstorage.ui_v2.shots

import android.content.Context
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ControlState
import com.pratham.cloudstorage.MainActivity
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ProblemReporter
import com.pratham.cloudstorage.SetupAgreement.State
import com.pratham.cloudstorage.host.FakeAndroidKeyStore
import com.pratham.cloudstorage.host.FakePush
import com.pratham.cloudstorage.nodeAuthStore
import com.pratham.cloudstorage.setupAgreement
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real main screen of an app that was set up before the question existed. Opt-in: -PgraphiteShots, as it needs the app's own resources. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class AgeQuestionInTheAppTest {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val sent = CopyOnWriteArrayList<String>()
    private val push = FakePush()
    private val service = embeddedServer(Netty, port = 0, host = "127.0.0.1") {
        routing { route("/{...}") { handle {
            sent += call.request.path(); call.receiveText()
            call.respondText("""{"ok":true}""", ContentType.Application.Json)
        } } }
    }

    @Before fun anAppThatCheckedInBefore() {
        FakeAndroidKeyStore.install()
        NodeSecurity.establishLocalOwner(app.nodeAuthStore(), "owner", "synthetic owner password")
        app.getSharedPreferences("control_plane", Context.MODE_PRIVATE).edit().putLong("last_attempt_at", 5L).putLong("last_checkin_at", 5L).commit()
        app.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putString("selected_uri", "content://drive/tree/primary%3ACloud").commit()
        freshMemory(); service.start()
        ControlPlane.push = push; ControlPlane.serviceUrl = "http://127.0.0.1:${runBlocking { service.resolvedConnectors().first().port }}"
    }
    @After fun stop() { service.stop(0, 0); ControlPlane.serviceUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/'); ControlPlane.push = FakePush(); freshMemory() }

    private fun freshMemory() = ControlPlane::class.java.getDeclaredField("stateFlowInternal").apply { isAccessible = true }
        .let { @Suppress("UNCHECKED_CAST") (it.get(ControlPlane) as MutableStateFlow<ControlState?>).value = null }
    private fun waitFor(text: String) = rule.waitUntil(20_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    /** The start-up picture lies over everything first, and takes the first tap. */
    private fun theQuestion() {
        waitFor("Who will use this cloud?")
        rule.waitUntil(20_000) { rule.onAllNodes(hasContentDescription("Enablit is starting")).fetchSemanticsNodes().isEmpty() }
    }
    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); rule.waitForIdle() }
    private val named get() = sent.filter { it.startsWith("/v1/node/") }

    @Test fun `someone under 18 goes on with a parent, and the record is deleted`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            theQuestion()
            assertEquals(emptyList<String>(), named)
            rule.onNodeWithText("Agree to the Terms and go on").assertIsNotEnabled()
            tap("Someone under 18"); tap("Go on with a parent or guardian")
            waitFor("Ask your parent or guardian to do this part")
            rule.waitUntil(20_000) { named == listOf("/v1/node/forget") }
            rule.onNodeWithText("Agree to the Terms and go on").assertIsNotEnabled()
            tap("I'm 18 or older, and I'm their parent or guardian"); tap("I allow them to use Enablit"); tap("Agree to the Terms and go on")
            rule.waitUntil(20_000) { app.setupAgreement().state == State.UNDER_18 }
            rule.onNodeWithText("Ask your parent or guardian to do this part").assertDoesNotExist()
        }
        assertEquals(listOf("/v1/node/forget"), named)
        assertFalse("token" in push.asked || "on" in push.asked)
    }

    @Test fun `both parts can be reported, and the report doesn't say which it was`() {
        fun screenOfTheReport(): String { tap("Report a problem"); return (ProblemReporter.stage.value as ProblemReporter.Stage.Writing).problem.screen!!.also { ProblemReporter.close(); rule.waitForIdle() } }
        ActivityScenario.launch(MainActivity::class.java).use {
            theQuestion(); val first = screenOfTheReport()
            tap("Someone under 18"); tap("Go on with a parent or guardian"); waitFor("Ask your parent or guardian to do this part")
            assertEquals(first, screenOfTheReport())
        }
    }

    @Test fun `an adult answers once, and then the phone checks in`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            theQuestion()
            tap("I'm 18 or older"); tap("Agree to the Terms and go on")
            rule.waitUntil(20_000) { "/v1/node/checkin" in named }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitForIdle(); rule.onNodeWithText("Who will use this cloud?").assertDoesNotExist()
        }
        assertFalse("/v1/node/forget" in named)
    }
}
