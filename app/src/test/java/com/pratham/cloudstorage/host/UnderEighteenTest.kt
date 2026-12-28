package com.pratham.cloudstorage.host

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.gson.Gson
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.ControlState
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.NodeAutoStart
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ProblemReports
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.nodeAuthStore
import com.pratham.cloudstorage.setupAgreement
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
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

/** What a phone sends the control service, by who its cloud is for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UnderEighteenTest {
    private class Sent(val path: String, val body: String)

    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val agreement get() = app.setupAgreement()
    private val sent = CopyOnWriteArrayList<Sent>()
    private val paths get() = sent.map { it.path }
    private var forgetStatus = 200
    private var minimum = 0L
    private val push = FakePush()
    private val service = embeddedServer(Netty, port = 0, host = "127.0.0.1") {
        routing {
            get("/v1/public/config") {
                sent += Sent(call.request.path(), call.request.headers.names().filter { it.startsWith("X-", ignoreCase = true) }.joinToString())
                call.respondText("""{"min_app_version_code":$minimum}""", ContentType.Application.Json)
            }
            post("/{...}") {
                sent += Sent(call.request.path(), call.receiveText())
                val status = if (call.request.path() == "/v1/node/forget") forgetStatus else 200
                call.respondText(if (status == 200) """{"ok":true}""" else """{"error":"internal_error"}""", ContentType.Application.Json, HttpStatusCode.fromValue(status))
            }
        }
    }

    @Before fun start() {
        FakeAndroidKeyStore.install()
        NodeSecurity.establishLocalOwner(app.nodeAuthStore(), "owner", "synthetic owner password")
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        DebugEventLogger.clear()
        restart()
        ControlPlane.push = push
        service.start()
        ControlPlane.serviceUrl = "http://127.0.0.1:${runBlocking { service.resolvedConnectors().first().port }}"
    }

    @After fun stop() {
        service.stop(0, 0)
        ControlPlane.serviceUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/')
        ControlPlane.push = FakePush()
        restart()
    }

    /** What a new process of the app has: nothing in memory, everything on the disk. */
    private fun restart() {
        fun field(name: String) = ControlPlane::class.java.getDeclaredField(name).apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (field("stateFlowInternal").get(ControlPlane) as MutableStateFlow<ControlState?>).value = null
        field("triedAt").set(ControlPlane, null)
        field("versionAskedAt").set(ControlPlane, null)
    }

    /** Everything that leads to a check-in or a push token: the start of the cloud, the six-hour job, a new token, opening the app. */
    private fun everyOccasion() = runBlocking {
        ControlPlane.checkIn(app, "start")
        ControlPlane.checkIn(app, "periodic")
        ControlPlane.onNewPushToken(app, "another-token")
        ControlPlane.appOpened(app)
        // The one a new token starts runs beside this; they take turns.
        Thread.sleep(300)
        ControlPlane.checkIn(app, "periodic")
        Unit
    }

    private fun childsCloud(record: Boolean = false) { agreement.answerUnder18(record); agreement.parentAgrees() }
    private fun anAdultsCloudThatCheckedIn() = runBlocking {
        agreement.answerAdult(); ControlPlane.checkIn(app, "start")
        assertEquals(listOf("/v1/node/checkin"), paths); sent.clear(); push.asked.clear()
    }

    @Test fun `nothing is sent before the question is answered, in a new installation`() {
        everyOccasion(); restart(); everyOccasion()
        assertEquals(emptyList<String>(), paths)
        assertFalse(push.asked.any { it != "off" })
    }

    @Test fun `nothing is sent before the question is answered, in an app that checked in before the update`() = runBlocking {
        // What version 1.0.6 left behind.
        app.getSharedPreferences("control_plane", Context.MODE_PRIVATE).edit().putLong("last_attempt_at", 5L).putLong("last_checkin_at", 5L).putString("fcm_token", "old").commit()
        restart(); everyOccasion()
        assertEquals(emptyList<String>(), paths); assertEquals(emptyList<String>(), push.asked)
        assertTrue("the cloud goes on", agreement.mayRunCloud)
        assertFalse("nothing can be asked for before the answer either", ControlPlane.forget(app))
        assertEquals(emptyList<String>(), paths)

        // Someone under 18 used it: the record goes at once, and nothing follows.
        agreement.answerUnder18(ControlPlane.recordMayExist(app))
        assertTrue(ControlPlane.agreementChanged(app)); assertEquals(listOf("/v1/node/forget"), paths)
        agreement.parentAgrees(); assertTrue(ControlPlane.agreementChanged(app))
        everyOccasion(); restart(); everyOccasion()
        assertEquals(listOf("/v1/node/forget"), paths); assertFalse("token" in push.asked || "on" in push.asked)
        assertNull(app.getSharedPreferences("control_plane", Context.MODE_PRIVATE).getString("fcm_token", null))
    }

    @Test fun `a cloud for someone under 18 sends no check-in and asks for no push token`() {
        childsCloud()
        everyOccasion(); restart(); everyOccasion()
        assertEquals(emptyList<String>(), paths)
        assertFalse("token" in push.asked || "on" in push.asked)
        ControlPlane.setShareDeviceDetails(app, true)
        assertFalse(ControlPlane.shareDeviceDetails(app))
        assertFalse(ControlPlane.pushToAsk(app))
    }

    @Test fun `turning check-ins on again does not work for someone under 18`() = runBlocking {
        childsCloud(); ControlPlane.startCheckInsAgain(app)
        assertEquals(emptyList<String>(), paths)
    }

    @Test fun `an adult's cloud checks in as before`() = runBlocking {
        agreement.answerAdult(); ControlPlane.agreementChanged(app)
        val body = sent.single().body
        assertEquals("/v1/node/checkin", paths.single())
        assertEquals("synthetic-token", Gson().fromJson(body, Map::class.java)["fcmToken"])
        assertTrue("on" in push.asked)
        restart(); ControlPlane.checkIn(app, "periodic")
        assertEquals(listOf("/v1/node/checkin", "/v1/node/checkin"), paths)
        assertEquals(1, push.asked.count { it == "on" })
    }

    @Test fun `an adult who had the record deleted stays silent after answering`() = runBlocking {
        app.getSharedPreferences("control_plane", Context.MODE_PRIVATE).edit().putBoolean("forgotten", true).commit()
        agreement.answerAdult(); ControlPlane.agreementChanged(app); everyOccasion()
        assertEquals(emptyList<String>(), paths); assertFalse("token" in push.asked)
    }

    @Test fun `without notifications the token goes`() = runBlocking {
        anAdultsCloudThatCheckedIn()
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        ControlPlane.checkIn(app, "periodic")
        assertEquals(listOf("off"), push.asked)
        val body = Gson().fromJson(sent.single().body, Map::class.java)
        assertEquals(false, body["notificationsEnabled"]); assertFalse("fcmToken" in body)
    }

    @Test fun `deleting the record takes the token along`() = runBlocking {
        anAdultsCloudThatCheckedIn(); assertTrue(ControlPlane.forget(app)); assertEquals(listOf("off"), push.asked)
    }

    @Test @Config(sdk = [31], application = Application::class) fun `on Android 12 the app asks before there is a token`() = runBlocking {
        agreement.answerAdult(); ControlPlane.agreementChanged(app)
        assertTrue(ControlPlane.pushToAsk(app)); assertFalse("token" in push.asked || "on" in push.asked)
        assertFalse("fcmToken" in Gson().fromJson(sent.single().body, Map::class.java))
        ControlPlane.answerPush(app, false); Thread.sleep(500)
        assertFalse(ControlPlane.pushToAsk(app)); assertFalse("token" in push.asked)
        ControlPlane.answerPush(app, true); Thread.sleep(500)
        assertEquals("synthetic-token", Gson().fromJson(sent.last().body, Map::class.java)["fcmToken"])
    }

    @Test fun `it still learns that an update is required, without a word about the phone`() = runBlocking {
        childsCloud(); minimum = BuildConfig.VERSION_CODE + 1L
        ControlPlane.checkVersion(app)
        assertTrue(ControlPlane.updateRequired(app))
        assertEquals("/v1/public/config" to "", sent.single().let { it.path to it.body })
    }

    @Test fun `withdrawing turns the cloud off, deletes the record and stays that way`() = runBlocking {
        app.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        app.getSharedPreferences("cloud_storage_app", Context.MODE_PRIVATE).edit().putString("selected_uri", folder.toString()).putString("relay_base_url", "https://relay.example").putBoolean("node_was_running", true).commit()
        childsCloud(record = true)
        assertTrue(NodeAutoStart.startIfWanted(app, "app_opened")); shadowOf(app).nextStartedService

        agreement.withdraw(ControlPlane.recordMayExist(app)); assertTrue(ControlPlane.agreementChanged(app))
        assertEquals(listOf("/v1/node/forget"), paths)
        for (reason in listOf("app_opened", "boot", "app_updated")) assertFalse(NodeAutoStart.startIfWanted(app, reason))
        assertNull(shadowOf(app).nextStartedService)
        everyOccasion(); assertEquals(listOf("/v1/node/forget"), paths)
    }
    private val folder = Uri.parse("content://drive/tree/primary%3ACloud")

    @Test fun `a cloud that never sent anything has nothing to delete`() = runBlocking {
        childsCloud(); assertFalse(ControlPlane.recordMayExist(app)); ControlPlane.checkVersion(app); sent.clear()
        assertFalse(ControlPlane.recordMayExist(app))
        agreement.withdraw(ControlPlane.recordMayExist(app)); assertTrue(ControlPlane.agreementChanged(app))
        assertEquals(emptyList<String>(), paths)
    }

    @Test fun `a check-in whose answer was lost still counts as a record`() = runBlocking {
        val url = ControlPlane.serviceUrl
        agreement.answerAdult(); ControlPlane.serviceUrl = "http://127.0.0.1:1"; ControlPlane.checkIn(app, "start")
        ControlPlane.serviceUrl = url; restart()
        assertTrue(ControlPlane.recordMayExist(app))
    }

    @Test fun `a deletion that fails is said, tried again, and nothing else is sent meanwhile`() = runBlocking {
        anAdultsCloudThatCheckedIn(); forgetStatus = 500
        agreement.answerUnder18(ControlPlane.recordMayExist(app))
        assertFalse(ControlPlane.agreementChanged(app)); assertTrue(ControlPlane.deleteFailed.value); assertTrue(agreement.deletePending)
        agreement.parentAgrees()
        ControlPlane.checkIn(app, "periodic"); ControlPlane.appOpened(app)
        assertEquals("not again at once", listOf("/v1/node/forget"), paths)

        restart(); forgetStatus = 200; ControlPlane.checkIn(app, "periodic")
        assertEquals(listOf("/v1/node/forget", "/v1/node/forget"), paths)
        assertFalse(agreement.deletePending); assertFalse(ControlPlane.deleteFailed.value)
        restart(); everyOccasion(); assertEquals(2, sent.size)
    }

    @Test fun `a record that wasn't deleted doesn't say in the log whose it was`() = runBlocking {
        fun lines() = DebugEventLogger.events.value.map { it.substringAfter("] #").substringAfter(' ') }.toSet().also { DebugEventLogger.clear() }
        anAdultsCloudThatCheckedIn(); forgetStatus = 500; DebugEventLogger.clear()
        assertFalse(ControlPlane.forget(app)); val adult = lines()
        assertTrue(adult.toString(), adult.any { "CONTROL_FORGET" in it })
        agreement.answerUnder18(ControlPlane.recordMayExist(app)); ControlPlane.agreementChanged(app); assertEquals(adult, lines())
        agreement.parentAgrees(); ControlPlane.agreementChanged(app); assertEquals(adult, lines())
        agreement.withdraw(ControlPlane.recordMayExist(app)); ControlPlane.agreementChanged(app); assertEquals(adult, lines())
    }

    @Test fun `the answer is in no check-in, log or report`() = runBlocking {
        val all = StringBuilder()
        fun report() = Gson().toJson(ProblemReports.compose(app, AppProblem("Couldn't save your answer", "SETUP_SAVE", screen = "Setup"), "", true))
        forgetStatus = 500
        agreement.answerAdult(); ControlPlane.agreementChanged(app); all.append(report())
        agreement.answerUnder18(ControlPlane.recordMayExist(app)); ControlPlane.agreementChanged(app); all.append(report())
        agreement.parentAgrees(); ControlPlane.agreementChanged(app); all.append(report())
        restart(); forgetStatus = 200
        agreement.withdraw(ControlPlane.recordMayExist(app)); ControlPlane.agreementChanged(app); NodeAutoStart.startIfWanted(app, "boot"); all.append(report())
        sent.forEach { all.append(it.body) }; DebugEventLogger.events.value.forEach { all.append(it) }
        // Times are left out: on the day the Terms are from, every one of them starts with their version.
        val said = all.replace(Regex("\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z"), "")
        for (word in listOf("under18", "under_18", "under 18", "adult", "parent", "guardian", "withdr", "agreement", SetupAgreement.TERMS_VERSION))
            assertFalse("\"$word\" in $said", said.contains(word, ignoreCase = true))
    }
}
