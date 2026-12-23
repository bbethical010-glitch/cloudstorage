package com.pratham.cloudstorage.desktop.drives

import com.pratham.cloudstorage.NodeLog
import com.sun.jna.Native
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference

enum class EjectResult {
    /** The system has let go of the drive: it can be taken out. */
    SAFE_TO_UNPLUG,
    /** Everything is written and Enablit has let go, but Windows still lists the drive: "Safely Remove Hardware" comes next. */
    RELEASED,
    /** Another program has files open on it. Nothing changed. */
    IN_USE,
    /** Enablit is still finishing a change to the files. Nothing changed. */
    STILL_WORKING,
    /** Not a drive that can be taken out, or it isn't here. */
    NOT_EJECTABLE,
}

fun interface DriveEjector {
    fun eject(drive: DriveInfo): EjectResult

    companion object {
        fun forThisOs(): DriveEjector = when {
            DriveNames.onWindows -> WindowsEjector
            System.getProperty("os.name").orEmpty().startsWith("Mac") -> MacEjector
            else -> DriveEjector { EjectResult.NOT_EJECTABLE }
        }
    }
}

internal object MacEjector : DriveEjector {
    /** Lets go of every volume on the same stick or disk, as Finder does. macOS writes everything out first, or refuses. */
    override fun eject(drive: DriveInfo): EjectResult = try {
        if (SystemCommand.run(30, "diskutil", "eject", drive.mountPoint).exit == 0) EjectResult.SAFE_TO_UNPLUG else EjectResult.IN_USE
    } catch (failure: Exception) {
        NodeLog.w("Drive", "Eject did not finish (${failure::class.simpleName})")
        EjectResult.IN_USE
    }
}

internal object WindowsEjector : DriveEjector {
    private const val FSCTL_LOCK_VOLUME = 0x00090018
    private const val FSCTL_DISMOUNT_VOLUME = 0x00090020
    private const val IOCTL_STORAGE_EJECT_MEDIA = 0x002D4808
    private const val DRIVE_REMOVABLE = 2

    /**
     * Locking the volume succeeds only when nobody has a file open on it, and writes everything out. A pen drive or card
     * is then ejected. A USB hard disk or SSD can't be from here: Windows does that itself in "Safely Remove Hardware".
     */
    override fun eject(drive: DriveInfo): EjectResult {
        val letter = drive.mountPoint.take(2)
        val access = WinNT.GENERIC_READ or WinNT.GENERIC_WRITE
        val volume = Kernel32.INSTANCE.CreateFile("\\\\.\\$letter", access, WinNT.FILE_SHARE_READ or WinNT.FILE_SHARE_WRITE, null, WinNT.OPEN_EXISTING, 0, null)
        if (volume == WinBase.INVALID_HANDLE_VALUE) {
            NodeLog.w("Drive", "The volume could not be opened (${Native.getLastError()})")
            return EjectResult.IN_USE
        }
        fun tell(code: Int) = Kernel32.INSTANCE.DeviceIoControl(volume, code, null, 0, null, 0, IntByReference(), null)
        try {
            // Virus scanners and Explorer often hold a drive for a moment.
            if ((1..10).none { attempt -> tell(FSCTL_LOCK_VOLUME).also { if (!it && attempt < 10) Thread.sleep(300) } }) return EjectResult.IN_USE
            if (!tell(FSCTL_DISMOUNT_VOLUME)) return EjectResult.IN_USE
            val removable = Kernel32.INSTANCE.GetDriveType(drive.mountPoint) == DRIVE_REMOVABLE
            return if (removable && tell(IOCTL_STORAGE_EJECT_MEDIA)) EjectResult.SAFE_TO_UNPLUG else EjectResult.RELEASED
        } finally { Kernel32.INSTANCE.CloseHandle(volume) }
    }
}
