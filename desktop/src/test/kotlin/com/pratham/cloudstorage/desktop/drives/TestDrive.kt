package com.pratham.cloudstorage.desktop.drives

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import java.io.File

/** A folder standing in for a plugged-in drive, with what the operating system would say about it. */
class TestDrive(work: File, fileSystem: String = "APFS", folder: String = "") {
    val mount = File(work, "PEN").apply { mkdirs() }.canonicalFile
    val data = File(work, "app data").apply { mkdirs() }
    @Volatile var info = DriveInfo("pen-1", "Pen drive", mount.path, fileSystem, 1_000, 500, true, "USB")
    @Volatile var plugged: List<DriveInfo>? = null // null: just [info]
    @Volatile var unanswered = emptySet<String>()
    @Volatile var looks = 0
    @Volatile var ejects = 0
    @Volatile var ejectAnswer = EjectResult.SAFE_TO_UNPLUG
    var whileEjecting: () -> Unit = {}
    /** Counts folders put in the drive's place. They are all on one disk, which is all Windows tells volumes apart by. */
    @Volatile var swaps = 0
    private val stamps = VolumeStamp { root -> VolumeStamp.system.of(root) + if (DriveNames.onWindows) "#$swaps" else "" }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val mutex = Mutex()
    private val lister = object : DriveLister {
        override fun look(): DriveLook { looks++; return DriveLook(plugged ?: listOf(info), unanswered) }
        override fun fingerprint() = (plugged ?: listOf(info)).joinToString { it.id + it.mountPoint }
    }
    val hosting = DriveHosting(DriveChoice("pen-1", folder, "Pen drive"), data, scope, mutex, lister, { ejects++; whileEjecting(); ejectAnswer }, stamps)
    val storage get() = hosting.storage
    fun check() = hosting.check()
}
