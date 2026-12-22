package com.pratham.cloudstorage.host

import android.app.Application
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Process
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.pratham.cloudstorage.HostCapacity
import com.pratham.cloudstorage.SafHostStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.File

/** The phone's storage adapter on a plugged-in pen drive or SD card, whose volume ID isn't a UUID. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SafHostStorageTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private fun storage(volume: String) = SafHostStorage(context, DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "$volume:"))

    @Before fun plugIn() {
        FakeDriveProvider.root = temporary.newFolder("drive").canonicalFile
        FakeDriveProvider.order = { it }
        Robolectric.buildContentProvider(FakeDriveGateway::class.java).create(ProviderInfo().apply {
            authority = FakeDriveProvider.AUTHORITY; exported = true; grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"; writePermission = "android.permission.MANAGE_DOCUMENTS"
        })
        val mount = File("/storage/1A2B-3C4D")
        val volume = StorageVolumeBuilder("public:8,1", mount, "Pen drive", Process.myUserHandle(), android.os.Environment.MEDIA_MOUNTED)
            .setFsUuid("1A2B-3C4D").setIsRemovable(true).build()
        Shadows.shadowOf(context.getSystemService(StorageManager::class.java)).addStorageVolume(volume)
        ShadowStatFs.registerStats(mount.absolutePath, 1_000, 250, 250)
    }

    @Test fun aPenDriveShowsItsOwnSize() {
        val pen = storage("1A2B-3C4D")
        assertEquals(HostCapacity(1_000L * ShadowStatFs.BLOCK_SIZE, 250L * ShadowStatFs.BLOCK_SIZE), pen.capacity())
        assertEquals(1_000L * ShadowStatFs.BLOCK_SIZE, pen.totalBytes())
        assertEquals(250L * ShadowStatFs.BLOCK_SIZE, pen.availableBytes())
    }

    @Test fun anUnpluggedDriveHasNoSizeInsteadOfAnError() = assertEquals(HostCapacity(0, 0), storage("FFFF-0000").capacity())

    /** Before a folder moves to the Bin every item in it is checked: 3 000 files took a minute at several questions each. */
    @Test fun walkingALargeFolderAsksOncePerFolderNotPerFile() {
        val folder = File(FakeDriveProvider.root, "Big").apply { mkdirs() }
        repeat(300) { File(folder, "f$it.txt").writeText("x".repeat(it)) }
        File(folder, "Inside").mkdir(); File(folder, "Inside/last.jpg").writeText("jpg")
        val big = storage("primary").root()!!.child("Big")!!
        FakeDriveProvider.questions.set(0)
        val children = big.children()
        assertEquals(301, children.size)
        val inside = children.single { it.isDirectory }
        assertEquals("Inside", inside.name); assertEquals(false, inside.isFile); assertNull(inside.mimeType)
        val file = children.single { it.name == "f42.txt" }
        assertEquals(listOf(true, 42L, FakeDriveProvider.FIXED_TIME, "text/plain"), listOf(file.isFile, file.size, file.lastModified, file.mimeType))
        assertEquals(listOf("last.jpg"), inside.children().map { it.name })
        org.junit.Assert.assertTrue("asked ${FakeDriveProvider.questions.get()} times", FakeDriveProvider.questions.get() <= 4)
        assertEquals("x".repeat(42), file.input()!!.use { it.reader().readText() })
    }

    @Test fun puttingBackIntoALargeFolderReadsItsNamesAtOnceAndNeverReplacesAFile() {
        val drive = FakeDriveProvider.root
        File(drive, "Big").mkdirs(); repeat(300) { File(drive, "Big/f$it.txt").writeText("$it") }
        val tree = DocumentsContract.buildTreeDocumentUri(FakeDriveProvider.AUTHORITY, "primary:")
        val bin = com.pratham.cloudstorage.SafBinStorage(context, tree)
        val big = com.pratham.cloudstorage.CanonicalStoragePath.parse("Big")
        FakeDriveProvider.questions.set(0)
        assertEquals((0 until 300).map { "f$it.txt" }.toSet(), bin.childNames(big))
        org.junit.Assert.assertTrue("asked ${FakeDriveProvider.questions.get()} times", FakeDriveProvider.questions.get() <= 6)
        assertNull(bin.childNames(com.pratham.cloudstorage.CanonicalStoragePath.parse("Not here")))
    }

    @Test fun foldersAreFoundByExactNamesInsideTheTree() {
        val storage = storage("primary")
        File(FakeDriveProvider.root, "Photos/Trip").mkdirs()
        assertEquals("primary:Photos/Trip", storage.folderId("/Photos/Trip"))
        for (path in listOf("photos", "Photos/Tri", "../Photos", "Photos/../..")) assertNull(path, storage.folderId(path))
        assertEquals(listOf("Trip"), storage.list("primary:Photos").map { it.name })
    }
}
