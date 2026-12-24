package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditLogger
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.MainActivity
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFileRepository
import com.pratham.cloudstorage.NativeFilesController
import com.pratham.cloudstorage.NodeBin
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.PhoneLibrary
import com.pratham.cloudstorage.PhoneLibraryState
import com.pratham.cloudstorage.SafListing
import com.pratham.cloudstorage.SafNativeDocuments
import com.pratham.cloudstorage.SearchIndexManager
import com.pratham.cloudstorage.nodeAuthStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/** Recent, search, favorites and the Bin of the phone's own screens, over a fake drive and with the cloud off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PhoneLibraryTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val tree = DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "primary:")
    private val drive get() = FakeDriveProvider.root
    /** One thread, as the app's main thread is. */
    private val main = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + main.asCoroutineDispatcher())
    private val told = CopyOnWriteArrayList<String>()
    private lateinit var library: PhoneLibrary
    private lateinit var files: NativeFilesController

    private fun file(path: String, text: String = path) = File(drive, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun onMain(work: () -> Unit) = main.submit(work).get()
    private fun until(what: String, met: (PhoneLibraryState) -> Boolean): PhoneLibraryState {
        val end = System.currentTimeMillis() + 10_000
        while (!met(library.state.value)) { check(System.currentTimeMillis() < end) { "$what: told $told, now ${library.state.value}" }; Thread.sleep(5) }
        return library.state.value
    }
    private fun heard(title: String) { val end = System.currentTimeMillis() + 10_000; while (title !in told) { check(System.currentTimeMillis() < end) { "$title: $told ${files.state.value.notice}" }; Thread.sleep(5) } }
    private fun settled(title: String) { val end = System.currentTimeMillis() + 10_000; while (files.state.value.run { working || loading || notice?.title != title }) { check(System.currentTimeMillis() < end) { "$title: ${files.state.value}" }; Thread.sleep(5) } }
    private fun listIsKept() { val end = System.currentTimeMillis() + 10_000; while (!File(context.noBackupFilesDir, "drive-index-v1.gz").exists()) { check(System.currentTimeMillis() < end) { "the list wasn't kept" }; Thread.sleep(5) } }
    private fun PhoneLibraryState.names() = recent.orEmpty().map { it.path.relative }.sorted()
    private fun found(path: String): NativeFileEntry = until(path) { state -> state.recent.orEmpty().any { it.path.relative == path } }.recent!!.first { it.path.relative == path }

    @Before fun plugIn() {
        FakeAndroidKeyStore.install(); AuditLogger.forget(); SafListing.forgetThisRun()
        FakeDriveProvider.root = temporary.newFolder("drive").canonicalFile
        FakeDriveProvider.order = { it }; FakeDriveProvider.silent = false; FakeDriveProvider.failing = null
        Robolectric.buildContentProvider(FakeDriveGateway::class.java).create(ProviderInfo().apply {
            authority = FakeDriveProvider.AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
        context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        NodeSecurity.establishLocalOwner(context.nodeAuthStore(), "Sam", "synthetic owner password")
        context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).edit().putString(MainActivity.PREF_SELECTED_URI, tree.toString()).commit()
        file("Holiday/Trip plan.pdf"); file("Holiday/Day 1/sunset.jpg"); file("trip.txt"); file("Work/cv.pdf"); File(drive, "Trips").mkdir(); file("SecureVault/secret.bin")
        library = PhoneLibrary(context, scope, { _, title, _, _ -> told += title }, main.asCoroutineDispatcher())
        val bin = NodeBin.store(context, tree); val owner = NodeSecurity.listProfiles(context.nodeAuthStore()).first { it.isOwner }
        files = NativeFilesController(scope, { NativeFileRepository(SafNativeDocuments(context, tree), { bin.moveToBin(it.relative, owner.profileId, owner.displayName) }, library::changed) {} })
        onMain { files.refresh() }
        onMain { library.readAgain() } // The index is one for the whole app, so an earlier test's may still be in it.
        val end = System.currentTimeMillis() + 10_000
        while (files.state.value.folder == null) { check(System.currentTimeMillis() < end) { "${files.state.value}" }; Thread.sleep(5) }
        until("first reading") { it.names() == listOf("Holiday/Day 1/sunset.jpg", "Holiday/Trip plan.pdf", "Work/cv.pdf", "trip.txt") }
    }
    @After fun unplug() { FakeDriveProvider.failing = null; scope.cancel(); main.shutdownNow(); AuditLogger.forget() }

    @Test fun searchFindsFoldersAndFilesInEveryFolder() {
        onMain { library.search("  TRIP ") }
        assertEquals(listOf("Trips", "Holiday/Trip plan.pdf", "trip.txt"), until("results") { it.results?.words == "TRIP" }.results!!.entries.map { it.path.relative }.let { it.take(1) + it.drop(1).sorted() })
        onMain { library.search("secret") }
        assertEquals("what is kept locked isn't shown", emptyList<NativeFileEntry>(), until("results") { it.results?.words == "secret" }.results!!.entries)
        onMain { library.search(" ") }
        assertNull(library.state.value.results)
    }

    @Test fun whatIsChangedInTheAppShowsAtOnceEverywhere() {
        onMain { library.favorite("Holiday/Trip plan.pdf", "Trip plan.pdf", true) }
        until("favorite") { it.favoritePaths == setOf("Holiday/Trip plan.pdf") }
        onMain { files.renameAnywhere(found("Holiday/Trip plan.pdf"), "Plan.pdf") }; settled("Renamed")
        until("renamed") { "Holiday/Plan.pdf" in it.names() && it.favorites?.singleOrNull()?.run { path == "Holiday/Plan.pdf" && entry != null } == true }
        onMain { files.moveAnywhere(found("Holiday/Plan.pdf"), CanonicalStoragePath.parse("Work")) }; settled("Moved")
        until("moved") { "Work/Plan.pdf" in it.names() && "Holiday/Plan.pdf" !in it.names() && it.favoritePaths == setOf("Work/Plan.pdf") }
        assertEquals("Holiday/Trip plan.pdf", File(drive, "Work/Plan.pdf").readText())
        assertEquals(listOf(AuditAction.FILE_MOVE to "Work/Plan.pdf", AuditAction.FILE_RENAME to "Holiday/Plan.pdf"), AuditLogger.history.value.map { it.action to it.path })
        assertEquals(setOf("Sam"), AuditLogger.history.value.map { it.actor }.toSet())
    }

    @Test fun aNameThatIsTakenIsNeverWrittenOver() {
        file("Work/trip.txt", "the other one")
        onMain { files.moveAnywhere(found("trip.txt"), CanonicalStoragePath.parse("Work")) }; settled("Couldn't move it")
        assertEquals("trip.txt", File(drive, "trip.txt").readText()); assertEquals("the other one", File(drive, "Work/trip.txt").readText())
        assertTrue(AuditLogger.history.value.isEmpty())
    }

    @Test fun aFileGoesToTheBinAndComesBackWithItsStar() {
        onMain { library.favorite("Work/cv.pdf", "cv.pdf", true) }; until("favorite") { it.favoritePaths.isNotEmpty() }
        onMain { files.deleteAnywhere(found("Work/cv.pdf")) }; settled("Moved to the Bin")
        val gone = until("in the Bin") { it.bin?.size == 1 && "Work/cv.pdf" !in it.names() && it.favorites?.singleOrNull()?.entry == null }
        assertEquals("a star isn't lost with the file", "Work/cv.pdf", gone.favorites!!.single().path)
        gone.bin!!.single().run { assertEquals("cv.pdf", name); assertEquals("Work", folder); assertEquals(30, daysLeft) }
        assertFalse(File(drive, "Work/cv.pdf").exists())
        onMain { library.putBack(gone.bin!!.single()); library.putBack(gone.bin!!.single()) }; heard("Put back") // Tapped twice.
        until("back") { it.bin?.isEmpty() == true && it.leavingBin.isEmpty() }
        assertEquals("Work/cv.pdf", File(drive, "Work/cv.pdf").readText())
        assertEquals(1, told.count { it == "Put back" }); assertFalse(told.any { it.startsWith("Couldn't") })
        onMain { library.readAgain() }
        until("the star has its file again") { it.favorites?.singleOrNull()?.entry != null }
        assertEquals(listOf(AuditAction.FILE_RESTORE, AuditAction.FILE_DELETE), AuditLogger.history.value.map { it.action })
        onMain { library.putBack(gone.bin!!.single()) }; heard("Couldn't put it back")
    }

    @Test fun emptyingTheBinErasesOnlyWhatIsInIt() {
        for (path in listOf("trip.txt", "Work/cv.pdf")) { onMain { files.deleteAnywhere(found(path)) }; until(path) { state -> state.bin.orEmpty().any { path.endsWith(it.name) } } }
        until("two") { it.bin?.size == 2 }
        onMain { library.emptyBin() }; heard("The Bin is empty")
        until("empty") { it.bin?.isEmpty() == true && it.leavingBin.isEmpty() }
        AuditLogger.history.value.first().run { assertEquals(AuditAction.BIN_EMPTY, action); assertEquals("Sam", actor); assertEquals("", path) }
        assertEquals(listOf("Holiday/Day 1/sunset.jpg", "Holiday/Trip plan.pdf", "SecureVault/secret.bin"), drive.walk().filter { it.isFile }.map { it.relativeTo(drive).path }.sorted().toList())
    }

    /** Phone test 2026-12-24: after a start, Home had no newest files for 35 to 50 s, until 8,900 files were read. */
    @Test fun afterAStartTheLastListIsThereWhileTheDriveIsRead() = runBlocking {
        val before = found("Holiday/Trip plan.pdf")
        SearchIndexManager(context, tree).buildIndex(); listIsKept()
        File(drive, "trip.txt").delete()
        val next = SearchIndexManager(context, tree)
        val seen = CopyOnWriteArrayList<List<String>>()
        val watching = CoroutineScope(Dispatchers.Unconfined).launch { next.version.collect { if (next.ready) seen += next.recentEntries(10) { true }.map { it.path.relative }.sorted() } }
        next.refreshIfOlderThan(60_000, 10_000)
        watching.cancel()
        assertEquals("the last list, then what is there now", listOf(true, false), seen.map { "trip.txt" in it })
        assertEquals(before.document.id, next.at(listOf("Holiday/Trip plan.pdf")).values.single().document.id)
        assertEquals(listOf("Holiday/Trip plan.pdf"), next.named("plan") { true }.map { it.path.relative })
    }

    @Test fun theLastListIsNeverShownForADriveThatIsAwayOrAnotherFolder() = runBlocking {
        found("trip.txt")
        val other = SearchIndexManager(context, DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "primary:Work"))
        other.buildIndex(); assertEquals(listOf("cv.pdf"), other.recentEntries(10) { true }.map { it.path.relative })
        listIsKept(); val kept = File(context.noBackupFilesDir, "drive-index-v1.gz").lastModified()
        val back = SearchIndexManager(context, tree); back.buildIndex(); assertEquals(4, back.recentEntries(10) { true }.size)
        val end = System.currentTimeMillis() + 10_000
        while (File(context.noBackupFilesDir, "drive-index-v1.gz").lastModified() == kept) { check(System.currentTimeMillis() < end); Thread.sleep(5) }
        FakeDriveProvider.failing = "primary:"
        val away = SearchIndexManager(context, tree); away.buildIndex()
        assertFalse(away.ready)
    }

    @Test fun aDriveThatCannotBeReadIsSaidAndNotShownAsEmpty() {
        FakeDriveProvider.failing = "primary:"
        onMain { library.readAgain() }
        until("unread") { it.driveUnread }
        FakeDriveProvider.failing = null
        onMain { library.readAgain() }
        assertEquals(4, until("read again") { !it.driveUnread && it.recent != null }.recent!!.size)
    }
}
