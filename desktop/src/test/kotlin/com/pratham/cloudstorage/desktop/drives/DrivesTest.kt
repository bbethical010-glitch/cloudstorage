package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.desktop.secrets.KeySpike
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrivesTest {
    private fun fixture(name: String) = javaClass.getResourceAsStream("/$name")!!.readBytes()

    @Test
    fun readsDiskutilPlistForAUsbPenDrive() {
        val info = DiskutilPlist.parse(fixture("diskutil-usb-fat32.plist"))
        assertEquals("USB", info["BusProtocol"])
        assertEquals(false, info["Internal"])
        assertEquals(true, info["Ejectable"])
        assertEquals(31457280000L, info["Size"])
        assertEquals("0E2F1C3A-5B7D-3E9F-A1B2-C3D4E5F60718", info["VolumeUUID"])
        // Values after an unsupported type (an array) are not shifted.
        assertEquals(null, info["SomeArray"])
    }

    @Test
    fun aUsbPenDriveIsExternalNamedByItsVolumeUuidAndCappedAt4Gb() {
        val drive = MacDrives.fromDiskutil(DiskutilPlist.parse(fixture("diskutil-usb-fat32.plist")), File("/Volumes/PENDRIVE"))!!
        assertEquals("0E2F1C3A-5B7D-3E9F-A1B2-C3D4E5F60718", drive.id)
        assertEquals("PENDRIVE", drive.name)
        assertTrue(drive.external)
        assertEquals("USB", drive.bus)
        assertEquals(4L * 1024 * 1024 * 1024 - 1, drive.maxFileBytes)
    }

    @Test
    fun macSystemVolumesAreNotOffered() {
        val recovery = mapOf("MountPoint" to "/Volumes/Recovery", "VolumeName" to "Recovery", "Internal" to true, "VolumeUUID" to "R")
        assertNull(MacDrives.fromDiskutil(recovery, File("/Volumes/Recovery")))
        // The same name on a plugged-in drive is still offered.
        val pen = recovery + mapOf("Internal" to false, "Ejectable" to true)
        assertTrue(MacDrives.fromDiskutil(pen, File("/Volumes/Recovery"))!!.external)
    }

    @Test
    fun anOpenedDiskImageIsNotADrive() {
        val image = mapOf("MountPoint" to "/Volumes/Installer", "VolumeName" to "Installer", "Internal" to false, "Ejectable" to true, "VolumeUUID" to "I", "BusProtocol" to "Disk Image")
        assertNull(MacDrives.fromDiskutil(image, File("/Volumes/Installer")))
        assertTrue(MacDrives.fromDiskutil(image + ("BusProtocol" to "Secure Digital"), File("/Volumes/Installer"))!!.external)
    }

    @Test
    fun aDriveMovedAsideByAnotherWithTheSameNameKeepsItsIdentity() {
        // Seen on a real pen drive: a second volume called NO NAME pushes it to "/Volumes/NO NAME 1".
        val pen = mapOf("MountPoint" to "/Volumes/NO NAME", "VolumeName" to "NO NAME", "Internal" to false, "VolumeUUID" to "P", "BusProtocol" to "USB")
        val before = MacDrives.fromDiskutil(pen, File("/Volumes/NO NAME"))!!
        val after = MacDrives.fromDiskutil(pen + ("MountPoint" to "/Volumes/NO NAME 1"), File("/Volumes/NO NAME 1"))!!
        assertEquals("/Volumes/NO NAME 1", after.mountPoint)
        assertEquals(DriveChanges(emptyList(), emptyList()), diffDrives(listOf(before), listOf(after)))
    }

    @Test
    fun theDiskutilReaderNeverFetchesTheDtd() {
        // The fixture names Apple's DTD URL; parsing must not touch the network (no exception, no hang offline).
        val started = System.nanoTime()
        DiskutilPlist.parse(fixture("diskutil-usb-fat32.plist"))
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test
    fun windowsBusTypesParseByDriveLetter() {
        val parsed = WindowsDrives.parseBusTypes("C|NVMe\r\nE|USB\r\nF|SD\r\n\r\nbad line\r\nG|\r\n")
        assertEquals(mapOf('C' to "NVMe", 'E' to "USB", 'F' to "SD"), parsed)
    }

    @Test
    fun aDriveBackOnANewLetterIsTheSameDrive() {
        val pen = DriveInfo("vol-1", "PENDRIVE", "E:\\", "FAT32", 32, 10, true, "USB")
        val ssd = DriveInfo("vol-2", "SSD", "F:\\", "exFAT", 1000, 900, true, "USB")
        val moved = pen.copy(mountPoint = "G:\\")
        val changes = diffDrives(listOf(pen, ssd), listOf(moved))
        assertEquals(emptyList(), changes.pluggedIn)
        assertEquals(listOf(ssd), changes.removed)
        assertNull(ssd.maxFileBytes)
    }

    @Test
    fun nodeIdMatchesThePhoneFormat() {
        val id = KeySpike.nodeIdOf(ByteArray(91) { it.toByte() })
        assertTrue(Regex("[0-9A-F]{64}").matches(id), id)
    }
}
