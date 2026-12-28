package com.pratham.cloudstorage

import io.ktor.serialization.gson.gson
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.io.ByteArrayInputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Links to single files made on the phone, against the routes that the phone's cloud really has. */
class FileLinksTest {
    private object Drive : ShareStorage {
        private val files = mapOf("Papers/Trip plan.pdf" to "the plan", "Private/other/secret.txt" to "not yours")
        override fun entry(path: CanonicalStoragePath) = files[path.relative]?.let { ShareStorage.Entry(path.segments.last(), path.relative, false, it.length.toLong(), 0) }
        override fun children(path: CanonicalStoragePath) = emptyList<ShareStorage.Entry>()
        override fun input(path: CanonicalStoragePath) = files[path.relative]?.let { ByteArrayInputStream(it.toByteArray()) }
        override fun stage(parent: CanonicalStoragePath, name: String): ShareStorage.PendingUpload? = null
    }
    private val accounts = MemoryPreferences().also { NodeSecurity.establishLocalOwner(it, "owner", "synthetic owner password") }
    private val shares = PublicShareAccess({ NodeSecurity.ownerGeneration(accounts) })
    private val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") {
        install(ContentNegotiation) { gson() }; install(DoubleReceive)
        routing { nodeAuthorization(accounts); route("/api") { nodeShareRoutes(accounts, shares, Drive) { _, token -> "https://relay.example/#/share/$token" } } }
    }.start(wait = false)
    private val real = runBlocking { server.resolvedConnectors().first().port }
    @Volatile private var port: Int? = real
    private val said = CopyOnWriteArrayList<Triple<Boolean, String, String?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val links = FileLinks(scope, accounts, { done, title, _, code -> said += Triple(done, title, code) }, { port })
    @After fun tidy() { scope.cancel(); server.stop(0, 200) }

    private fun until(what: String, ready: (FileLinksState) -> Boolean): FileLinksState { repeat(400) { links.state.value.let { if (ready(it)) return it }; Thread.sleep(20) }; throw AssertionError("Never happened: $what. It is ${links.state.value.copy(all = null)}") }
    private fun make(path: String, hours: Int = 24) = runBlocking { links.make(NativeFileEntry(CanonicalStoragePath.parse(path), NativeDocument(path, path.substringAfterLast('/'), false)), hours) }

    @Test fun aLinkIsMadeListedAndStopped() {
        links.look(); assertEquals(emptyList<FileLink>(), until("the empty list") { it.all != null }.all)
        val before = System.currentTimeMillis()
        val made = (make("Papers/Trip plan.pdf", 1) as LinkMade.Yes).link
        assertEquals("Trip plan.pdf", made.name); assertEquals("https://relay.example/#/share/${made.token}", made.url); assertFalse(made.directory)
        assertTrue("${made.expiresAt - before}", made.expiresAt - before in 3_590_000..3_660_000)
        assertEquals(listOf(made), until("it in the list") { it.all?.size == 1 }.all)
        links.stop(made); assertTrue(until("it to be gone") { it.all?.isEmpty() == true && it.stopping.isEmpty() }.all!!.isEmpty())
        assertEquals(Triple(true, "Link stopped", null), said.single())
        // Stopped on a laptop meanwhile: it is over all the same.
        links.stop(made); until("the second time") { said.size == 2 }; assertTrue(said.last().first)
    }

    @Test fun afterANewPasswordItGoesOnAndTheOldLinksAreGone() {
        make("Papers/Trip plan.pdf")
        assertTrue(OwnerPassword.matches(accounts, "synthetic owner password")); assertFalse(OwnerPassword.matches(accounts, "something else"))
        val mia = NodeSecurity.createProfile(accounts, "Mia", "VIEWER", "synthetic mia password")
        OwnerPassword.set(accounts, "a new synthetic password")
        assertTrue(OwnerPassword.matches(accounts, "a new synthetic password")); assertFalse(OwnerPassword.matches(accounts, "synthetic owner password"))
        assertTrue("the people stay", NodeSecurity.listProfiles(accounts).any { it.profileId == mia.profileId }); assertTrue(NodeSecurity.login(accounts, "mia", "synthetic mia password") != null)
        links.look(); assertEquals(emptyList<FileLink>(), until("the list") { it.all != null && it.all!!.isEmpty() }.all)
        assertTrue(make("Papers/Trip plan.pdf") is LinkMade.Yes)
    }

    @Test fun whatGoesWrongIsSaid() {
        fun why(made: LinkMade) = (made as LinkMade.No).let { it.why to it.problem.code }
        assertEquals("This file isn't there any more." to "LINK_MAKE SHARE_PATH_NOT_FOUND", why(make("Papers/Gone.pdf")))
        val made = (make("Papers/Trip plan.pdf") as LinkMade.Yes).link
        port = null
        assertEquals("Turn your cloud on first." to "LINK_MAKE CLOUD_OFF", why(make("Papers/Trip plan.pdf")))
        links.stop(made); until("the answer") { said.isNotEmpty() }; assertEquals(Triple(false, "The link still works", "LINK_STOP CLOUD_OFF"), said.single())
        // With the cloud off nothing is known, and that isn't a fault.
        assertNull(until("nothing known") { it.stopping.isEmpty() && it.all == null }.all); assertFalse(links.state.value.unread)
        port = 1; links.look(); assertNull(until("a failure") { it.unread }.all)
    }

    @Test fun howLongALinkStillWorks() {
        fun left(minutes: Long) = com.pratham.cloudstorage.ui_v2.screens.linkLeft(minutes * 60_000, 0)
        assertEquals(listOf("ended", "less than an hour left", "1 hour left", "23 hours left", "1 day left", "2 days left", "7 days left"), listOf(left(0), left(59), left(60), left(1380), left(1440), left(2700), left(10_079)))
    }
}
