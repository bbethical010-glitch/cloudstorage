package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.Composable
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.BinItem
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DriveInfo
import com.pratham.cloudstorage.FavoriteItem
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.NativeFilesState
import com.pratham.cloudstorage.NativeFolder
import com.pratham.cloudstorage.PhoneFilesActions
import com.pratham.cloudstorage.PhoneLibraryState
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2
import com.pratham.cloudstorage.ui_v2.screens.FilesTab
import com.pratham.cloudstorage.ui_v2.screens.HomeScreenV2
import com.pratham.cloudstorage.ui_v2.screens.SharedWith
import com.pratham.cloudstorage.ui_v2.tour.MissionTour
import com.pratham.cloudstorage.ui_v2.tour.MissionTourController

/** A pen drive on this phone, as in the approved mockup of the layout. */
internal object PhoneSamples {
    private val now = System.currentTimeMillis()
    private const val HOUR = 3_600_000L
    val CODE = "7a2f9f4e".repeat(8)
    val LINK = "https://enablit.onrender.com/node/$CODE"
    val folder: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/1234-5678%3A")

    fun entry(path: String, ago: Long, size: Long = 2_400_000, mime: String = "image/jpeg", dir: Boolean = false) = CanonicalStoragePath.parse(path).let {
        NativeFileEntry(it, NativeDocument("id/$path", it.segments.last(), dir, if (dir) null else size, now - ago, if (dir) "" else mime, canCreate = dir, canRename = true, canDelete = true, canMove = true))
    }
    val recent = listOf(
        entry("Photos/beach.jpg", 5 * 60_000L), entry("Holiday/Trip plan.pdf", 40 * 60_000L, 420_000, "application/pdf"), entry("Work/Notes.txt", 24 * HOUR, 2_000, "text/plain"),
        entry("Holiday/Holiday.mov", 25 * HOUR, 1_200_000_000, "video/quicktime"), entry("Work/Resume.pdf", 24 * HOUR, 188_000, "application/pdf"))
    val library = PhoneLibraryState(
        drive = DriveInfo("SanDisk pen drive", true, null, 128_000_000_000, 87_000_000_000), recent = recent,
        favorites = listOf(FavoriteItem("Holiday", entry("Holiday", HOUR, dir = true)), FavoriteItem("Work", entry("Work", 24 * HOUR, dir = true)),
            FavoriteItem("Papers/Passport.pdf", entry("Papers/Passport.pdf", 90 * 24 * HOUR, 1_200_000, "application/pdf")), FavoriteItem("Holiday/Trip plan.pdf", recent[1]), FavoriteItem("Old/Lost.jpg", null)),
        bin = listOf(BinItem("1", "IMG_2041.jpg", "Photos", false, 5, 29), BinItem("2", "Old notes.txt", "", false, 5, 24), BinItem("3", "Holiday 2024", "", true, 0, 11), BinItem("4", "Draft.pdf", "Work", false, 5, 1)),
        owner = "Sam")
    val low = library.copy(drive = DriveInfo("SanDisk pen drive", true, null, 128_000_000_000, 3_000_000_000))
    val people = listOf(SharedWith("Alice", VaultRole.Viewer), SharedWith("Bob", VaultRole.Editor))
    val links = com.pratham.cloudstorage.FileLinksState(listOf("Holiday/Trip plan.pdf" to 5 * HOUR, "Photos/beach.jpg" to 71 * HOUR, "Holiday/Holiday.mov" to 160 * HOUR, "Work/Resume.pdf" to 161 * HOUR)
        .mapIndexed { n, (path, left) -> com.pratham.cloudstorage.FileLink("token$n", path, false, now + left, "https://enablit.onrender.com/#/share/token$n") })
    private fun event(action: AuditAction, actor: String, path: String, ago: Long) = AuditEvent(actor = actor, action = action, path = path, sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS, timestamp = now - ago)
    val events = listOf(event(AuditAction.FILE_UPLOAD, "Sam", "Photos/beach.jpg", 5 * 60_000L), event(AuditAction.FILE_DOWNLOAD, "Alice", "Holiday/Trip plan.pdf", 20 * 60_000L),
        event(AuditAction.LOGIN_SUCCESS, "Bob", "", 30 * 60_000L), event(AuditAction.SHARE_CREATED, "Sam", "Holiday", 25 * HOUR), event(AuditAction.FILE_DELETE, "Sam", "Photos/IMG_2041.jpg", 26 * HOUR))
    fun tour() = MissionTourController(null, MissionTour.initial(null, emptySet(), 0, false))
    fun state(at: String = "") = CanonicalStoragePath.parse(at).let { path ->
        fun inside(name: String) = if (at.isEmpty()) name else "$at/$name"
        NativeFilesState(path, NativeFolder(path, NativeDocument("root", "Drive", true, canCreate = true), listOf(
            entry(inside("Photos"), HOUR, dir = true), entry(inside("Holiday"), HOUR, dir = true), entry(inside("Work"), 24 * HOUR, dir = true), entry(inside("Music"), 12 * 24 * HOUR, dir = true),
            entry(inside("Budget.xlsx"), 6 * 24 * HOUR, 42_000, "application/vnd.ms-excel"), entry(inside("Cat.jpg"), 9 * 24 * HOUR), entry(inside("Resume.pdf"), 24 * HOUR, 188_000, "application/pdf"))))
    }

    @Composable fun Home(on: Boolean, weather: WeatherState, library: PhoneLibraryState = this.library, tour: MissionTourController? = null, actions: PhoneFilesActions = PhoneFilesActions.NONE) = HomeScreenV2(
        isNodeRunning = on, isNodeStarting = false, tunnelStatus = if (on) "Connected" else "Stopped", shareCode = CODE, consoleUrl = LINK, folderUri = folder,
        onToggleNode = {}, onSelectFolder = {}, onCopyCode = {}, onShareInvite = { _, _ -> error("nobody is invited here") }, onOpenFiles = {}, library = library, actions = actions, devices = DeviceSamples.state().devices, weather = weather, tour = tour)

    @Composable fun Files(tab: FilesTab, at: String = "", library: PhoneLibraryState = this.library, actions: PhoneFilesActions = PhoneFilesActions.NONE) = FilesScreenV2(
        state = state(at), folderUri = folder, onNavigate = {}, onRefresh = {}, onCreateFolder = {}, onRename = { _, _ -> }, onDelete = {}, onOpen = {}, onSelectStorageFolder = {}, onUploadFile = {}, onBack = {},
        drive = "SanDisk pen drive", library = library, phoneActions = actions, tab = tab)
}
