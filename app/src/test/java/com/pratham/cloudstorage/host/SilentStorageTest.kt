package com.pratham.cloudstorage.host

import android.app.Application
import android.content.Context
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.NativeFileProblem
import com.pratham.cloudstorage.NativeFilesErrorKind
import com.pratham.cloudstorage.NodeBin
import com.pratham.cloudstorage.SafBinStorage
import com.pratham.cloudstorage.SafHostStorage
import com.pratham.cloudstorage.SafListing
import com.pratham.cloudstorage.SafNativeDocuments
import com.pratham.cloudstorage.SafShareStorage
import com.pratham.cloudstorage.SearchIndexManager
import com.pratham.cloudstorage.SearchIndexUnavailableException
import com.pratham.cloudstorage.StorageNotAnsweringException
import com.pratham.cloudstorage.SyncEntry
import com.pratham.cloudstorage.SyncManager
import com.pratham.cloudstorage.SyncStatus
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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

/** A drive that lists every folder as empty while its files are all there must never be taken at its word (device run 2026-12-22). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SilentStorageTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val tree = DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "primary:")
    private val drive get() = FakeDriveProvider.root
    private fun storage() = SafHostStorage(context, tree)
    private fun names(path: String) = storage().run { list(folderId(path)!!).map { it.name } }
    private fun path(value: String) = CanonicalStoragePath.parse(value)
    private fun file(path: String, text: String = path) = File(drive, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun silent(block: () -> Any?) { assertThrows(StorageNotAnsweringException::class.java) { block() } }

    @Before fun plugIn() {
        FakeDriveProvider.root = temporary.newFolder("drive").canonicalFile
        FakeDriveProvider.order = { it }
        FakeDriveProvider.silent = false
        SafListing.forgetThisRun()
        Robolectric.buildContentProvider(FakeDriveGateway::class.java).create(ProviderInfo().apply {
            authority = FakeDriveProvider.AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
    }
    @After fun speakAgain() { FakeDriveProvider.silent = false; SafListing.forgetThisRun() }

    @Test fun aWrongEmptyAnswerIsAnErrorAlsoAfterTheAppRestarts() {
        file("notes.txt"); file("Photos/one.jpg"); File(drive, "Nothing").mkdir()
        assertEquals(listOf("Nothing", "Photos", "notes.txt"), names("").sorted())
        val photos = storage().folderId("Photos")!!; val folder = storage().root()!!.child("Photos")!!
        FakeDriveProvider.silent = true
        repeat(2) {
            silent { names("") }; silent { storage().list(photos) }; silent { storage().folderId("Photos") }
            silent { storage().root()!!.children() }; silent { folder.children() }; silent { storage().root()!!.child("Photos") }
            SafListing.forgetThisRun() // The second round is a freshly started app.
        }
        FakeDriveProvider.silent = false
        assertEquals(listOf("one.jpg"), names("Photos"))
        assertEquals(emptyList<String>(), names("Nothing"))
    }

    @Test fun whatIsReallyEmptyStaysEmpty() {
        assertEquals("a new drive", emptyList<String>(), names(""))
        file("Photos/one.jpg"); file("last.txt")
        assertEquals(2, names("").size); assertEquals(1, names("Photos").size)
        File(drive, "Photos/one.jpg").delete()
        assertEquals("emptied by another app", emptyList<String>(), names("Photos"))
        val photos = storage().folderId("Photos")!!
        File(drive, "Photos").delete()
        assertEquals("a folder deleted by another app", emptyList<String>(), storage().list(photos))
        File(drive, "last.txt").delete()
        assertEquals("everything deleted by another app", emptyList<String>(), names(""))
    }

    @Test fun anUnpluggedDriveIsNotAnEmptyOne() {
        file("notes.txt"); assertEquals(1, names("").size)
        FakeDriveProvider.root = File(drive.parentFile, "gone")
        silent { names("") }
    }

    @Test fun sharesTheBinAndThePhonesOwnScreenSayItToo() {
        file("Photos/one.jpg"); file(".trash/${"a".repeat(32)}/old.txt"); names("")
        val shares = SafShareStorage(context, tree); val bin = SafBinStorage(context, tree); val own = SafNativeDocuments(context, tree)
        assertEquals(1, shares.children(path("Photos")).size); assertEquals(setOf("one.jpg"), bin.childNames(path("Photos"))); assertEquals(1, bin.binFolders().size)
        assertEquals(2, own.children(own.root()).size)
        FakeDriveProvider.silent = true
        silent { shares.children(path("Photos")) }; silent { bin.childNames(path("Photos")) }; silent { bin.binFolders() }
        val problem = assertThrows(NativeFileProblem::class.java) { own.children(own.root()) }
        assertEquals(NativeFilesErrorKind.PROVIDER_UNAVAILABLE, problem.kind)
    }

    @Test fun aFileWhoseMoveToTheBinWasNeverConfirmedIsNotErased() {
        file("Photos/one.jpg", "sun"); names("")
        val bin = NodeBin.store(context, tree)
        FakeDriveProvider.loseMoveReply = true
        val entry = try { bin.moveToBin("Photos/one.jpg", "owner", "Pat") } finally { FakeDriveProvider.loseMoveReply = false }
        assertEquals("sun", File(drive, ".trash/${entry.id}/one.jpg").readText())
        assertEquals(listOf("Photos/one.jpg"), bin.entries().map { it.originalPath })
    }

    @Test fun searchIsUnavailableRatherThanEmpty() = runBlocking {
        file("Photos/one.jpg"); file("notes.txt")
        val search = SearchIndexManager(context, tree)
        search.buildIndex()
        assertEquals(2, search.recent(10) { true }.size)
        FakeDriveProvider.silent = true
        search.buildIndex()
        assertThrows(SearchIndexUnavailableException::class.java) { search.recent(10) { true } }
        Unit
    }

    @Test fun aFolderSyncDeletesNothingAndTriesAgainLater() = runBlocking {
        file("From/one.txt", "1"); file("From/Deep/two.txt", "2")
        context.getSharedPreferences("sync_prefs", Context.MODE_PRIVATE).edit().putString("sync_root_uri", tree.toString())
            .putString("sync_entries_v2", Gson().toJson(mapOf("From" to SyncEntry("From", "To", intervalHours = 24)))).commit()
        val sync = SyncManager(context)
        assertEquals(SyncStatus.SYNCED, sync.triggerSync("From").status)
        fun copies() = File(drive, "To").walk().filter { it.isFile }.map { it.name to it.readText() }.toMap()
        assertEquals(mapOf("one.txt" to "1", "two.txt" to "2"), copies())

        FakeDriveProvider.silent = true
        val result = sync.triggerSync("From")
        assertEquals(SyncStatus.ERROR, result.status); assertTrue(result.retryable)
        assertEquals(mapOf("one.txt" to "1", "two.txt" to "2"), copies())
        assertEquals(setOf("From", "To"), drive.list()!!.toSet())

        // Both still work once it answers: a changed file is replaced, and a file really deleted goes from the copy too.
        FakeDriveProvider.silent = false
        file("From/one.txt", "changed"); File(drive, "From/Deep/two.txt").delete()
        assertEquals(SyncStatus.SYNCED, sync.triggerSync("From").status)
        assertEquals(mapOf("one.txt" to "changed"), copies())
    }
}
