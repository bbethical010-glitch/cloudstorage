package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.KeyValueStore
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Whether the chosen drive is here, and letting go of it. */
class HostedDriveTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var drive: TestDrive
    @org.junit.Before fun plugIn() { drive = TestDrive(temporary.root) }
    @After fun stop() = drive.scope.cancel()
    private val state get() = drive.hosting.state.value

    @Test fun itIsOnlineOnlyAfterTheSystemNamedIt() {
        assertEquals(DriveState.UNPLUGGED, state); assertFalse(drive.storage.available())
        drive.check(); assertEquals(DriveState.ONLINE, state); assertTrue(drive.storage.available())
    }

    @Test fun theSystemIsAskedOnlyWhenSomethingChanged() {
        drive.check(); val first = drive.looks
        repeat(20) { drive.check() }; assertEquals(first, drive.looks)
        drive.plugged = listOf(drive.info, drive.info.copy(id = "card", mountPoint = "/nowhere")); drive.check()
        assertTrue(drive.looks > first); assertEquals(DriveState.ONLINE, state)
    }

    @Test fun aDriveTheSystemCannotAskRightNowIsNotGone() {
        drive.check()
        drive.plugged = emptyList(); drive.unanswered = setOf(drive.info.mountPoint); drive.check()
        assertEquals(DriveState.ONLINE, state)
        drive.unanswered = emptySet(); drive.plugged = listOf(drive.info.copy(id = "card")); drive.check()
        assertEquals(DriveState.UNPLUGGED, state)
    }

    @Test fun twoDrivesWithOneIdentityAreNeverGuessedBetween() {
        val copy = drive.info.copy(mountPoint = File(temporary.root, "copy").apply { mkdir() }.canonicalPath)
        drive.plugged = listOf(copy, drive.info); drive.check(); assertEquals(DriveState.UNPLUGGED, state)
        drive.plugged = null; drive.check(); assertEquals(DriveState.ONLINE, state)
        drive.plugged = listOf(copy, drive.info); drive.check(); assertEquals(DriveState.ONLINE, state)
        File(drive.mount, "a.txt").writeText("a"); assertEquals("a.txt", drive.storage.root()!!.children().single().name)
    }

    @Test fun aSwapWhileItIsBeingCheckedIsNoticed() {
        val other = drive.info.copy(id = "pen-2"); var asked = 0
        val swapped = DriveHosting(DriveChoice("pen-1", "", "Pen"), drive.data, drive.scope, drive.mutex, { DriveLook(listOf(if (asked++ == 0) drive.info else other)) })
        swapped.check(); assertEquals(DriveState.UNPLUGGED, swapped.state.value); assertFalse(swapped.storage.available())
    }

    @Test fun aMissingFolderSaysSoAndIsPickedUpWhenItReturns() {
        val hosting = DriveHosting(DriveChoice("pen-1", "Shared", "Shared"), drive.data, drive.scope, drive.mutex, { DriveLook(listOf(drive.info)) })
        hosting.check(); assertEquals(DriveState.FOLDER_MISSING, hosting.state.value); assertEquals("STORAGE_ROOT_CHANGED", hosting.storage.unavailableCode)
        File(drive.mount, "Shared").mkdir(); hosting.check(); assertEquals(DriveState.ONLINE, hosting.state.value)
    }

    @Test fun ejectWaitsForTheChangeBeingMadeAndStopsNewOnes() = runBlocking {
        drive.check(); drive.mutex.lock()
        var during: Boolean? = null; drive.whileEjecting = { during = drive.storage.available() }
        val eject = drive.scope.async { drive.hosting.eject() }
        kotlinx.coroutines.withTimeout(5_000) { while (state != DriveState.EJECTING) kotlinx.coroutines.delay(5) }
        assertFalse(drive.storage.available()); assertEquals(0, drive.ejects)
        // The change that is running still reaches its end.
        File(drive.mount, "a.txt").writeText("a"); drive.storage.bin.moveToBin("a.txt", null, null)
        drive.mutex.unlock()
        assertEquals(EjectResult.SAFE_TO_UNPLUG, eject.await()); assertEquals(false, during); assertEquals(DriveState.EJECTED, state)
        assertEquals("a.txt", drive.storage.bin.entries().single().name)
        // Still in the socket: it stays off. Out and in again: it's back.
        repeat(20) { drive.check() }; assertEquals(DriveState.EJECTED, state)
        drive.plugged = emptyList(); drive.check(); assertEquals(DriveState.EJECTED, state)
        drive.plugged = null; drive.check(); assertEquals(DriveState.ONLINE, state)
    }

    /** Or Enablit's own reading would be what keeps the drive in use. */
    @Test fun searchStopsReadingForAnEjectAndKeepsItsList() = runBlocking {
        File(drive.mount, "a.txt").writeText("a"); drive.check(); drive.hosting.search.buildIndex()
        File(drive.mount, "b.txt").writeText("b"); drive.ejectAnswer = EjectResult.IN_USE
        fun found() = drive.hosting.search.recent(10) { true }.map { it.path }.toSet()
        drive.whileEjecting = { runBlocking { drive.hosting.search.buildIndex() }; assertEquals(setOf("a.txt"), found()) }
        assertEquals(EjectResult.IN_USE, drive.hosting.eject())
        drive.hosting.search.buildIndex(); assertEquals(setOf("a.txt", "b.txt"), found())
    }

    @Test fun aRefusedEjectKeepsTheDriveOnline() = runBlocking {
        drive.check(); drive.ejectAnswer = EjectResult.IN_USE
        assertEquals(EjectResult.IN_USE, drive.hosting.eject()); assertEquals(DriveState.ONLINE, state); assertTrue(drive.storage.available()); assertFalse(drive.mutex.isLocked)
        drive.whileEjecting = { error("broke") }
        assertFailsWith<IllegalStateException> { drive.hosting.eject() }; assertEquals(DriveState.ONLINE, state); assertFalse(drive.mutex.isLocked)
    }

    @Test fun onlyADriveThatIsHereAndCanBeTakenOutIsEjected() = runBlocking {
        assertEquals(EjectResult.NOT_EJECTABLE, drive.hosting.eject())
        drive.info = drive.info.copy(external = false); drive.check()
        assertEquals(EjectResult.NOT_EJECTABLE, drive.hosting.eject()); assertEquals(0, drive.ejects); assertTrue(drive.storage.available())
    }

    @Test fun whatCanBeChosen() {
        File(drive.mount, "Shared/Trip").mkdirs(); File(drive.mount, ".Trashes").mkdir()
        assertEquals(DriveChoice("pen-1", "", "Pen drive"), DriveChoice.of(drive.info))
        val trip = DriveChoice.of(drive.info, File(drive.mount, "Shared/Trip").toPath())
        assertEquals(DriveChoice("pen-1", "Shared/Trip", "Trip"), trip); assertEquals("drive:pen-1/Shared/Trip", trip.rootId)
        fun refused(info: DriveInfo, folder: File? = null) = assertFailsWith<DriveNotHostable> { DriveChoice.of(info, folder?.toPath()) }.reason
        assertEquals(DriveNotHostable.Reason.NO_IDENTITY, refused(drive.info.copy(id = "path:/Volumes/NO NAME")))
        assertEquals(DriveNotHostable.Reason.NOT_ON_DRIVE, refused(drive.info, temporary.newFolder("elsewhere")))
        assertEquals(DriveNotHostable.Reason.SYSTEM_FOLDER, refused(drive.info, File(drive.mount, ".Trashes")))
        val system = if (DriveNames.onWindows) (System.getenv("SystemDrive") ?: "C:") + "\\" else "/"
        assertEquals(DriveNotHostable.Reason.WHOLE_SYSTEM_DISK, refused(drive.info.copy(mountPoint = system, external = false)))
    }

    @Test fun theChoiceIsRemembered() {
        val store = Store(); assertNull(DriveChoice.load(store))
        val choice = DriveChoice("serial:1A2B3C4D:FAT32", "Shared/Trip", "Trip"); assertTrue(choice.save(store)); assertEquals(choice, DriveChoice.load(store))
    }

    private class Store : KeyValueStore, KeyValueStore.Editor {
        val all = HashMap<String, Any?>()
        override fun contains(key: String) = key in all
        override fun getString(key: String, defValue: String?) = all[key] as String? ?: defValue
        override fun getInt(key: String, defValue: Int) = defValue
        override fun getLong(key: String, defValue: Long) = defValue
        override fun getBoolean(key: String, defValue: Boolean) = defValue
        override fun edit() = this
        override fun putString(key: String, value: String?) = apply { all[key] = value }
        override fun putInt(key: String, value: Int) = this
        override fun putLong(key: String, value: Long) = this
        override fun putBoolean(key: String, value: Boolean) = this
        override fun remove(key: String) = apply { all.remove(key) }
        override fun commit() = true
        override fun apply() = Unit
    }

    @Test fun aFolderTheSystemKeepsBackIsNotCalledUnplugged() {
        org.junit.Assume.assumeFalse("folder permissions work differently on Windows", DriveNames.onWindows)
        val drive = TestDrive(temporary.newFolder())
        try {
            assertTrue(drive.mount.setReadable(false))
            drive.check(); assertEquals(DriveState.NOT_ALLOWED, drive.hosting.state.value); assertFalse(drive.storage.available())
            // Allowed in the system's settings meanwhile: no restart needed.
            assertTrue(drive.mount.setReadable(true))
            drive.check(); repeat(20) { drive.check() }; assertEquals(DriveState.ONLINE, drive.hosting.state.value)
        } finally { drive.mount.setReadable(true); drive.scope.cancel() }
    }
}
