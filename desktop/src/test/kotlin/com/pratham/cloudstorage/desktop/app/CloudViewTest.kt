package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.desktop.drives.DriveState
import com.pratham.cloudstorage.desktop.drives.EjectResult
import com.pratham.cloudstorage.desktop.host.Service
import org.junit.Test
import java.io.File
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CloudViewTest {
    private fun rest(drive: DriveState? = DriveState.ONLINE, eject: EjectResult? = null, trouble: Trouble? = null, waiting: Boolean = false, fresh: Boolean = false) = restingStage(drive, eject, trouble, waiting, fresh)
    private fun face(drive: DriveState? = DriveState.ONLINE, eject: EjectResult? = null, network: Boolean = true, reachable: Boolean = true, moving: Boolean = false, service: Service = Service.OPEN) = faceOf(drive, eject, network, reachable, moving, service)

    @Test fun `the start screen offers to turn it on only when that can work`() {
        assertEquals(Stage.Ready, rest(fresh = true)); assertEquals(Stage.Resting, rest())
        assertEquals(Stage.Resting, rest(drive = null)) // Not looked yet: no claim about the drive.
        assertEquals(Stage.DriveAway, rest(DriveState.UNPLUGGED, fresh = true)); assertEquals(Stage.FolderGone, rest(DriveState.FOLDER_MISSING)); assertEquals(Stage.NotAllowed, rest(DriveState.NOT_ALLOWED))
        assertEquals(Stage.DidNotWork, rest(trouble = Trouble.FAILED)); assertEquals(Stage.NoInternet, rest(waiting = true))
        assertEquals(Stage.NeedsKey(false), rest(DriveState.UNPLUGGED, trouble = Trouble.KEY)); assertEquals(Stage.NeedsKey(true), rest(trouble = Trouble.KEY_GONE))
        // Without its drive, trying again can't help, whatever else went wrong.
        assertEquals(Stage.DriveAway, rest(DriveState.UNPLUGGED, trouble = Trouble.FAILED, waiting = true))
    }

    @Test fun `Windows is never told that it is safe before it is`() {
        assertEquals(Stage.DriveRemoved, rest(DriveState.EJECTED, EjectResult.SAFE_TO_UNPLUG)); assertEquals(Stage.AlmostRemoved, rest(DriveState.EJECTED, EjectResult.RELEASED))
        assertEquals(Face.REMOVED, face(DriveState.EJECTED, EjectResult.SAFE_TO_UNPLUG)); assertEquals(Face.ALMOST_REMOVED, face(DriveState.EJECTED, EjectResult.RELEASED))
    }

    @Test fun `on means reachable`() {
        assertEquals(Face.ON, face()); assertEquals(Face.MOVING, face(moving = true))
        assertEquals(Face.RECONNECTING, face(reachable = false, moving = true)); assertEquals(Face.NO_INTERNET, face(network = false, reachable = false))
        // The drive comes first: without it nothing opens, online or not.
        assertEquals(Face.DRIVE_AWAY, face(DriveState.UNPLUGGED, network = false, reachable = false)); assertEquals(Face.NOT_ALLOWED, face(DriveState.NOT_ALLOWED)); assertEquals(Face.FOLDER_GONE, face(DriveState.FOLDER_MISSING))
        assertEquals(Face.ON, face(DriveState.EJECTING)) // Until it is let go of.
    }

    @Test fun `a pause and a block say so, but the drive still comes first`() {
        assertEquals(Face.PAUSED, face(reachable = false, moving = true, service = Service.PAUSED)); assertEquals(Face.BLOCKED, face(service = Service.BLOCKED)) // The connection stays, but nobody gets through.
        assertEquals(Face.NO_INTERNET, face(network = false, reachable = false, service = Service.PAUSED))
        for (service in Service.entries) { assertEquals(Face.DRIVE_AWAY, face(DriveState.UNPLUGGED, service = service)); assertEquals(Face.REMOVED, face(DriveState.EJECTED, EjectResult.SAFE_TO_UNPLUG, service = service)) }
        for (face in listOf(Face.PAUSED, Face.BLOCKED)) { assertTrue(face.driveHere && !face.linkWorks); assertEquals(0, faceHoldMs(Face.MOVING, face)) }
    }

    @Test fun `a short drop is not shown, a pulled drive is at once`() {
        assertTrue(faceHoldMs(Face.ON, Face.RECONNECTING) >= 5_000); assertTrue(faceHoldMs(Face.MOVING, Face.NO_INTERNET) >= 5_000); assertTrue(faceHoldMs(Face.MOVING, Face.ON) >= 3_000)
        for (now in listOf(Face.DRIVE_AWAY, Face.REMOVED, Face.NOT_ALLOWED, Face.MOVING)) assertEquals(0, faceHoldMs(Face.ON, now))
        assertEquals(0, faceHoldMs(Face.RECONNECTING, Face.ON))
    }

    @Test fun `sizes and times read like a person says them`() {
        assertEquals("1.2 TB", Words.size(1_200_000_000_000)); assertEquals("41 GB", Words.size(41_000_000_000)); assertEquals("212 KB", Words.size(212_000)); assertEquals("1 MB", Words.size(999_999)); assertEquals("0 bytes", Words.size(0))
        assertEquals("1 file", Words.files(1)); assertEquals("4,120 files", Words.files(4120))
        val utc = ZoneId.of("UTC"); val now = 1_766_500_000_000 // 2025-12-23
        assertEquals("Today", Words.day(now, now, utc)); assertEquals("Yesterday", Words.day(now - 86_400_000, now, utc)); assertEquals("14 Dec", Words.day(now - 9 * 86_400_000L, now, utc)); assertEquals("23 Dec 2024", Words.day(now - 365 * 86_400_000L, now, utc))
        assertEquals("", Words.left(100, 0)); assertEquals("2 minutes left", Words.left(120, 1)); assertEquals("6 days left", Words.until(now + 6 * 86_400_000L, now)); assertEquals("24 hours left", Words.until(now + 86_400_000L, now))
    }

    @Test fun `all that moves is one line, with a time left only when every size is known`() {
        fun row(speed: Long, toGo: Long?) = Moving("1", "a", 1, false, "", true, speed = speed, toGo = toGo)
        assertEquals("2 files · 3 minutes left · 3 MB/s", Words.moving(listOf(row(1_000_000, 240_000_000), row(2_000_000, 300_000_000)), 2))
        assertEquals("2 files left · 3 MB/s", Words.moving(listOf(row(1_000_000, 240_000_000), row(2_000_000, null)), 2))
        assertEquals("2 files left", Words.moving(listOf(row(0, 5), row(0, 5)), 2))
    }

    @Test fun `started from source, it never gets near the owner's cloud`() {
        assertNull(System.getProperty("jpackage.app-path"))
        val base = createTempDir()
        try {
            val mode = AppMode.practice(base)
            assertTrue(mode.practice); assertNull(mode.reportsTo); assertTrue(mode.folder.startsWith(base.toPath())); assertTrue(mode.relay.startsWith("http://127.0.0.1"))
            assertEquals(EjectResult.SAFE_TO_UNPLUG, mode.ejector.eject(FolderDrives(File(base, "drives").apply { File(this, "Stick").mkdirs() }).look().drives.single()))
            assertFailsWith<IllegalArgumentException> { AppMode.practice(base, "https://easy-storage-relay.onrender.com") }
            assertFailsWith<IllegalArgumentException> { AppMode.practice(base, control = "https://easy-storage-control-api.pratham07work.workers.dev") }
            assertNull(AppMode.practice(base, control = null).control)
            assertTrue(AppMode.current().practice)
        } finally { base.deleteRecursively() }
    }

    @Test fun `an invited person's password is long enough and has no odd signs`() {
        val random = java.security.SecureRandom()
        val made = List(200) { com.pratham.cloudstorage.EasyPassword.of(random::nextInt) }
        assertTrue(made.all { it.matches(Regex("[a-z]+-[a-z]+-[a-z]+-\\d{3}")) }); assertEquals(200, made.toSet().size)
    }
}
