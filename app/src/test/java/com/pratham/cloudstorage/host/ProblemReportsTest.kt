package com.pratham.cloudstorage.host

import android.app.Application
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ControlPlane
import com.pratham.cloudstorage.CrashRecorder
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.NativeFileProblem
import com.pratham.cloudstorage.NativeFileRepository
import com.pratham.cloudstorage.NativeFilesController
import com.pratham.cloudstorage.ProblemKind
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.ProblemReport
import com.pratham.cloudstorage.ProblemReporter
import com.pratham.cloudstorage.ProblemReports
import com.pratham.cloudstorage.ProblemReports.Outcome
import com.pratham.cloudstorage.TestNativeDocuments
import com.pratham.cloudstorage.ui_v2.components.AppNotice
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** "Report this problem": what leaves the phone, and that it gets there once, also from a phone without internet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ProblemReportsTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val bodies = CopyOnWriteArrayList<String>()
    @Volatile private var status = 201
    private val service = embeddedServer(Netty, port = 0, host = "127.0.0.1") {
        routing {
            post("/{...}") {
                val body = call.receiveText()
                if (call.request.path() == "/v1/public/problem-reports" && status == 201) bodies += body
                call.respondText("{}", status = HttpStatusCode.fromValue(status))
            }
        }
    }
    private val problem = AppProblem("Couldn't delete it", "FILES_DELETE OPERATION_FAILED")

    @Before fun start() {
        service.start()
        ControlPlane.serviceUrl = "http://127.0.0.1:${runBlocking { service.resolvedConnectors().first().port }}"
        DebugEventLogger.clear()
        File(app.filesDir, "problem_reports").deleteRecursively()
    }

    @After fun stop() {
        service.stop(0, 0)
        ControlPlane.serviceUrl = BuildConfig.CONTROL_API_BASE_URL.trimEnd('/')
        ProblemReporter.close()
    }

    private fun send(note: String = "", withDevice: Boolean = false, of: AppProblem = problem): Pair<ProblemReport, Outcome> = runBlocking {
        val report = ProblemReports.compose(app, of, note, withDevice)
        report to ProblemReports.submit(app, report)
    }

    @Test fun aReportArrivesWithTheLogAndLeavesNothingBehind() {
        DebugEventLogger.log("TUNNEL_STATUS Connected")
        val (report, outcome) = send("I was cleaning up.")
        assertEquals(Outcome.SENT, outcome)
        assertTrue(ProblemReports.waiting(app).isEmpty())
        val body = Gson().fromJson(bodies.single(), JsonObject::class.java)
        assertEquals(report.id, body["id"].asString)
        assertEquals("error", body["kind"].asString)
        assertEquals("I was cleaning up.", body["note"].asString)
        assertEquals(BuildConfig.VERSION_CODE, body["appVersionCode"].asInt)
        assertTrue(body["logs"].asString.contains("TUNNEL_STATUS Connected"))
        // What the person can look at first is everything that is sent.
        val shown = report.readable()
        body.entrySet().forEach { (key, value) -> if (key != "happenedAt") assertTrue("$key is not shown", shown.contains(value.asString)) }
    }

    /** Settings › Report a problem shows no log. It goes along all the same, and the report stays in the list. */
    @Test fun aReportWrittenByHandBringsTheLogAndIsKeptInTheList() {
        File(app.filesDir, "reports_made.json").delete()
        DebugEventLogger.log("TUNNEL_STATUS Connected")
        val online = ControlPlane.serviceUrl
        ProblemReporter.sendByHand(app, "It was slow.")
        repeat(200) { if (ProblemReporter.stage.value !is ProblemReporter.Stage.Done) Thread.sleep(25) }
        val body = Gson().fromJson(bodies.single(), JsonObject::class.java)
        assertTrue(body["logs"].asString.contains("TUNNEL_STATUS Connected")); assertEquals("It was slow.", body["note"].asString)
        ProblemReports.history(app).all().single().let { assertEquals(body["id"].asString, it.id); assertEquals("It was slow.", it.note); assertEquals(MadeReport.State.SENT, it.state) }
        assertFalse("the list keeps no log", File(app.filesDir, "reports_made.json").readText().contains("TUNNEL_STATUS"))
        ControlPlane.serviceUrl = "http://127.0.0.1:1"
        send("later"); assertEquals(MadeReport.State.WAITING, ProblemReports.history(app).all().first { it.note == "later" }.state)
        ControlPlane.serviceUrl = online
        assertTrue(ProblemReports.sendWaiting(app)); assertEquals(MadeReport.State.SENT, ProblemReports.history(app).all().first { it.note == "later" }.state)
        status = 400; send("refused"); assertEquals(MadeReport.State.NOT_SENT, ProblemReports.history(app).all().first { it.note == "refused" }.state)
    }

    @Test fun withoutInternetItWaitsAndThenArrivesOnce() {
        val online = ControlPlane.serviceUrl
        ControlPlane.serviceUrl = "http://127.0.0.1:1"
        val (report, outcome) = send()
        assertEquals(Outcome.SAVED, outcome)
        assertFalse(ProblemReports.sendWaiting(app))
        assertEquals(1, ProblemReports.waiting(app).size)
        ControlPlane.serviceUrl = online
        assertTrue(ProblemReports.sendWaiting(app))
        assertTrue(ProblemReports.sendWaiting(app))
        assertEquals(listOf(report.json()), bodies.toList())
        assertTrue(ProblemReports.waiting(app).isEmpty())
    }

    @Test fun aServiceThatCannotTakeItYetGetsItLaterAndARefusedOneIsNotRepeated() {
        for (busy in listOf(404, 429, 500, 503)) {
            status = busy
            assertEquals(Outcome.SAVED, send().second)
        }
        assertEquals(4, ProblemReports.waiting(app).size)
        status = 201
        assertTrue(ProblemReports.sendWaiting(app))
        assertEquals(4, bodies.size)
        status = 400
        assertEquals(Outcome.FAILED, send().second)
        assertTrue(ProblemReports.waiting(app).isEmpty())
    }

    @Test fun reportsDoNotPileUpOnThePhone() {
        status = 503
        repeat(12) { send() }
        assertEquals(10, ProblemReports.waiting(app).size)
        assertTrue(ProblemReports.sendWaiting(app, System.currentTimeMillis() + 8 * 24 * 60 * 60_000L))
        assertTrue(ProblemReports.waiting(app).isEmpty())
    }

    @Test fun namesInAFailureNeverLeaveThePhone() {
        val secrets = listOf("Holiday in Goa.jpg", "Tax papers", "priya", "/storage/1A2B-3C4D/Tax papers", "AB12".repeat(16))
        val failure = NativeFileProblem(secrets.joinToString(" "), cause = IllegalStateException(secrets.joinToString(" ")))
        val files = NativeFilesController(CoroutineScope(Dispatchers.Unconfined), { throw failure }, Dispatchers.Unconfined)
        files.refresh()
        assertTrue(files.state.value.error!!.contains("Tax papers")) // On the phone it may be named.
        val (report, _) = send("my code is ${secrets.last()} password: hunter22")
        val body = bodies.single()
        (secrets + "hunter22").forEach { assertFalse("“$it” was sent", body.contains(it, ignoreCase = true)) }
        // Still useful: what failed, and where in the code.
        assertTrue(body, body.contains("FILES_LIST kind=OPERATION_FAILED") && body.contains("NativeFileProblem") && body.contains("IllegalStateException"))
        assertNotNull(report.note)
    }

    /** The title and code of the message on screen, as they come from a delete and a rename that really fail. */
    @Test fun aFailedFileActionIsReportedWithoutTheNameInItsMessage() {
        val drive = TestNativeDocuments().apply { add("Goa beach.jpg"); add("Tax papers.pdf") }
        val repository = NativeFileRepository(drive, { throw java.io.IOException("cannot move /storage/1A2B-3C4D/Goa beach.jpg") }) {}
        val files = NativeFilesController(CoroutineScope(Dispatchers.Unconfined), { repository }, Dispatchers.Unconfined)
        fun entry(name: String) = files.state.value.folder!!.entries.first { it.document.name == name }
        fun reported(title: String) {
            val notice = files.state.value.notice!!
            assertFalse(notice.done)
            assertEquals(title, notice.title)
            send(of = AppNotice(notice.done, notice.title, notice.detail, code = notice.code).problem()!!)
        }
        files.refresh()
        files.delete(entry("Goa beach.jpg").document)
        reported("Couldn't delete it")
        files.rename(entry("Goa beach.jpg"), "Tax papers.pdf")
        reported("Couldn't rename it")
        assertEquals(2, bodies.size)
        bodies.forEach { body -> listOf("Goa", "Tax papers", "1A2B").forEach { assertFalse("“$it” was sent: $body", body.contains(it)) } }
        assertTrue(bodies[0], bodies[0].contains("FILES_DELETE ") && bodies[1].contains("FILES_RENAME "))
    }

    @Test fun theMakerAndModelAreOnlySentWhenTicked() {
        val model = android.os.Build.MODEL
        send()
        assertFalse(bodies[0].contains("\"device\"") || bodies[0].contains("Device:"))
        send(withDevice = true)
        assertTrue(bodies[1].contains("\"device\"") && bodies[1].contains(model))
    }

    @Test fun aFullLogStillFitsAndKeepsTheNewestEvents() {
        repeat(200) { DebugEventLogger.log("EVENT_$it a=\"b\" <x> " + "é=".repeat(360)) }
        val report = send().first
        assertTrue("${report.json().toByteArray().size}", report.json().toByteArray().size < 96 * 1024)
        assertTrue("${report.logs.length}", report.logs.length <= 64 * 1024)
        assertTrue(report.logs.contains("EVENT_199 ") && !report.logs.contains("EVENT_0 "))
    }

    /** The same text as in backend/test/problem-reports.test.ts, so both sides agree on the fields. */
    @Test fun theFieldsAreTheOnesTheServiceReads() = assertEquals(
        """{"id":"0123456789abcdef0123456789abcdef","kind":"crash","title":"Enablit closed unexpectedly","code":"java.lang.IllegalStateException at com.pratham.cloudstorage.X.y","screen":"Files","happenedAt":1797000000000,"note":"a=b \"c\"","appVersionName":"1.18","appVersionCode":18,"androidSdk":35,"device":"vivo V2238","logs":"line 1\nline 2"}""",
        ProblemReport("0123456789abcdef0123456789abcdef", "crash", "Enablit closed unexpectedly", "java.lang.IllegalStateException at com.pratham.cloudstorage.X.y",
            "Files", 1_797_000_000_000, "a=b \"c\"", "1.18", 18, 35, "vivo V2238", "line 1\nline 2").json()
    )

    @Test fun aCrashIsBroughtUpOnceWithWhatWasLoggedBeforeIt() {
        val crash = File(app.filesDir, "last_crash.txt")
        crash.writeText("old")
        // The first start with this check says nothing about older crashes.
        assertNull(CrashRecorder.unseen(app, crash.lastModified() + 1_000))
        assertNull(CrashRecorder.unseen(app))

        crash.writeText(CrashRecorder.record("main", RuntimeException("secret", IllegalStateException("secret")), java.time.Instant.now()))
        crash.setLastModified(System.currentTimeMillis() + 5_000)
        File(app.filesDir, "last_crash_events.txt").writeText("[t] #1 SCREEN Files\n[t] #2 TRANSFER_ENDED status=FAILED")
        val found = CrashRecorder.unseen(app)!!
        assertEquals(ProblemKind.CRASH, found.kind)
        assertEquals("Files", found.screen)
        assertTrue(found.code, found.code.startsWith("java.lang.IllegalStateException at com.pratham.cloudstorage.host.ProblemReportsTest."))
        assertEquals("the question stays until it is answered", found, CrashRecorder.unseen(app))
        send(of = found)
        assertTrue(bodies.single().contains("TRANSFER_ENDED status=FAILED"))
        assertFalse(bodies.single().contains("secret"))
        CrashRecorder.markSeen(app, crash.lastModified())
        assertNull(CrashRecorder.unseen(app))
    }
}
