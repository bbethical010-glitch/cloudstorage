package com.pratham.cloudstorage.host

import android.app.Application
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.NodeIdentity
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.nodeAuthStore
import com.pratham.cloudstorage.setupAgreement
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** "Delete this phone's record": what the app sends, and that nothing brings the record back by itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ForgetThisPhoneTest {
    private class Sent(val path: String, val nodeId: String?, val signature: String?, val body: String)

    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val sent = CopyOnWriteArrayList<Sent>()
    private var forgetStatus = 200
    private val service = embeddedServer(Netty, port = 0, host = "127.0.0.1") {
        routing {
            post("/{...}") {
                sent += Sent(call.request.path(), call.request.header("X-Node-Id"), call.request.header("X-Node-Signature"), call.receiveText())
                val status = if (call.request.path() == "/v1/node/forget") forgetStatus else 200
                call.respondText(if (status == 200) """{"ok":true}""" else """{"error":"not_found"}""", ContentType.Application.Json, HttpStatusCode.fromValue(status))
            }
        }
    }

    @Before fun start() {
        FakeAndroidKeyStore.install()
        NodeSecurity.establishLocalOwner(app.nodeAuthStore(), "owner", "synthetic owner password")
        app.setupAgreement().answerAdult()
        ControlPlane.push = FakePush()
        service.start()
        ControlPlane.serviceUrl = "http://127.0.0.1:${runBlocking { service.resolvedConnectors().first().port }}"
    }

    @After fun stop() {
        service.stop(0, 0)
        ControlPlane.serviceUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/')
        ControlPlane.push = FakePush()
    }

    private fun paths() = sent.map { it.path }

    @Test fun aDeletedRecordStaysDeletedUntilTheOwnerTurnsCheckInsOn() = runBlocking {
        ControlPlane.setShareDeviceDetails(app, true)
        ControlPlane.checkIn(app, "test")
        assertTrue(ControlPlane.forget(app))
        assertTrue(ControlPlane.forgotten(app))
        assertFalse(ControlPlane.shareDeviceDetails(app))
        val request = sent.last()
        assertEquals("""{"forget":true}""", request.body)
        assertEquals(NodeIdentity.getOrCreate(app).nodeId, request.nodeId)
        assertTrue(!request.signature.isNullOrBlank())

        ControlPlane.checkIn(app, "periodic")
        assertEquals(listOf("/v1/node/checkin", "/v1/node/forget"), paths())

        ControlPlane.startCheckInsAgain(app)
        assertFalse(ControlPlane.forgotten(app))
        assertEquals("/v1/node/checkin", paths().last())
    }

    @Test fun withoutAConfirmationNothingChanges() = runBlocking {
        forgetStatus = 404 // A service from before this existed.
        assertFalse(ControlPlane.forget(app))
        assertFalse(ControlPlane.forgotten(app))
        ControlPlane.checkIn(app, "periodic")
        assertEquals(listOf("/v1/node/forget", "/v1/node/checkin"), paths())
    }
}
