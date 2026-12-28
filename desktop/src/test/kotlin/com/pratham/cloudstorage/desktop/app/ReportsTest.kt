package com.pratham.cloudstorage.desktop.app

import com.google.gson.JsonParser
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.MadeReport
import com.pratham.cloudstorage.DebugEventLogger
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertFalse
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the service gets, and what waits here until it can. A stand-in for the service listens on this computer. */
class ReportsTest {
    @get:Rule val temporary = TemporaryFolder()
    @Volatile private var answer = 200
    private val got = CopyOnWriteArrayList<String>()
    private val service = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/v1/public/problem-reports") { call -> val body = String(call.requestBody.readBytes()); if (answer == 200) got += body; call.sendResponseHeaders(answer, -1); call.close() }
        start()
    }
    @After fun stop() = service.stop(0)
    private val reports by lazy { Reports(temporary.root.toPath().resolve("reports"), "http://127.0.0.1:${service.address.port}") }
    private val problem = AppProblem("Couldn't open", "FILE_OPEN", happenedAt = 1)
    private fun report(note: String = "") = reports.compose(problem, note, true, "Files")

    @Test fun `a report that arrived is not kept`() {
        assertEquals(Reports.Outcome.SENT, reports.send(report("my words"))); assertTrue(reports.waiting().isEmpty())
        JsonParser.parseString(got.single()).asJsonObject.run { assertEquals("my words", this["note"].asString); assertEquals("Files", this["screen"].asString); assertTrue(has("device")) }
    }

    @Test fun `without internet it waits, and arrives once, the same report`() {
        answer = 503; val report = report(); assertEquals(Reports.Outcome.SAVED, reports.send(report)); reports.sendWaiting(); assertEquals(1, reports.waiting().size)
        answer = 200; reports.sendWaiting(); reports.sendWaiting(); assertTrue(reports.waiting().isEmpty()); assertTrue(report.id in got.single())
    }

    @Test fun `one the service refuses is not sent for ever, and it says so`() { answer = 400; assertEquals(Reports.Outcome.FAILED, reports.send(report())); assertTrue(reports.waiting().isEmpty()) }

    @Test fun `ten wait at most, and none longer than a week`() {
        answer = 503; repeat(13) { reports.send(report()) }; assertEquals(10, reports.waiting().size)
        answer = 200; Files.setLastModifiedTime(reports.waiting().first(), FileTime.fromMillis(System.currentTimeMillis() - 8L * 86_400_000))
        reports.sendWaiting(); assertEquals(9, got.size); assertTrue(reports.waiting().isEmpty())
    }

    @Test fun `the list says how each one ended`() {
        fun states() = reports.history.all().map { it.state }
        reports.send(report("first")); answer = 503; reports.send(report()); assertEquals(setOf(MadeReport.State.SENT, MadeReport.State.WAITING), states().toSet()); assertFalse(reports.sendWaiting())
        answer = 200; assertTrue(reports.sendWaiting()); assertEquals(listOf(MadeReport.State.SENT, MadeReport.State.SENT), states()); assertFalse(reports.sendWaiting())
        answer = 400; reports.send(report()); assertEquals(1, states().count { it == MadeReport.State.NOT_SENT })
        answer = 503; repeat(12) { reports.send(report()) }; assertEquals(3, states().count { it == MadeReport.State.NOT_SENT }); assertEquals(10, states().count { it == MadeReport.State.WAITING })
        assertTrue(DebugEventLogger.events.value.isNotEmpty()); assertTrue("REPORT" in got.last()) // The log still goes to us,
        assertFalse("REPORT_" in temporary.root.resolve("reports/made.list").readText()) // and never into the list.
    }

    @Test fun `it fits what the service takes, keeping the newest lines`() {
        repeat(3_000) { DebugEventLogger.log("TEST_LINE $it " + "x".repeat(200)) }; DebugEventLogger.log("TEST_LAST")
        val report = report("é".repeat(3_000)); assertTrue(report.json().toByteArray().size <= 96 * 1024); assertTrue("TEST_LAST" in report.logs); assertEquals(1_000, report.note!!.length)
        assertNull(reports.compose(problem, " \n ", false, "Files").run { note ?: device })
    }
}
