package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.Composable
import com.pratham.cloudstorage.*
import com.pratham.cloudstorage.ui_v2.devices.ThisPhone
import com.pratham.cloudstorage.ui_v2.screens.FilesScreenV2

/** Other devices as the screens show them in tests. */
internal object DeviceSamples {
    private val all = setOf("DOWNLOAD", "UPLOAD", "CREATE_FOLDER", "RENAME", "DELETE")
    private const val DAY = 1_767_000_000_000
    val phone = ThisPhone("Docs/Enablit", true)
    val laptop = DeviceRow("A".repeat(64), "Laptop", OtherDevice.Kind.COMPUTER, "External SSD", true, all, "owner")
    val oldPhone = DeviceRow("B".repeat(64), "Old phone", OtherDevice.Kind.PHONE, "SD card", false, setOf("DOWNLOAD"), "guest")
    val root: CanonicalStoragePath = CanonicalStoragePath.parse("")

    fun entry(path: String, dir: Boolean = false, size: Long = 3_100_000, mime: String = "image/jpeg") = CanonicalStoragePath.parse(path).let {
        NativeFileEntry(it, NativeDocument(it.relative, it.segments.last(), dir, if (dir) null else size, DAY, if (dir) "" else mime, canCreate = dir, canRename = true, canDelete = true))
    }
    val entries = listOf(entry("Photos", dir = true), entry("Work", dir = true), entry("sunset.jpg"), entry("Resume.pdf", size = 188_000, mime = "application/pdf"),
        entry("budget.xlsx", size = 42_000, mime = "application/vnd.ms-excel"))
    val files = NativeFilesState(root, NativeFolder(root, NativeDocument("", "Laptop", true, canCreate = true), entries))

    fun state(current: DeviceRow? = null, files: NativeFilesState? = if (current != null) this.files else null) = OtherDevicesState(listOf(laptop, oldPhone), current, files)
    val away = laptop.copy(online = false).let { gone ->
        OtherDevicesState(listOf(gone, oldPhone), gone, NativeFilesState(root, null, error = "It may be off, asleep or not online. Open Enablit on it and turn its cloud on, then try again.", errorKind = NativeFilesErrorKind.DEVICE_OFFLINE))
    }
    val found = DeviceSignIn(laptop.nodeId, OtherDevice.Kind.COMPUTER, "Laptop", "", known = false, online = true)
    val fromWifi = DeviceSignIn("D".repeat(64), OtherDevice.Kind.PHONE, "Phone DDDD", "", known = false, online = true, code = WifiIdentity.code("D".repeat(64)))
    /** A Wi-Fi with one device that is known and one that is new. */
    val around = state().copy(devices = listOf(laptop.copy(near = true), oldPhone.copy(online = null, unsure = true)), findable = true, door = SameWifi.Door.OPEN,
        near = listOf(NearDevice(laptop.nodeId, OtherDevice.Kind.COMPUTER, "Laptop", true), NearDevice(fromWifi.nodeId, OtherDevice.Kind.PHONE, null, false)))
    val refused = found.copy(username = "owner", problem = DeviceProblem("That username or password isn't right", "Use the ones for that device, not the ones for this phone.", NativeFilesErrorKind.DEVICE_REFUSED, "DEVICE_WRONG_SIGN_IN"))

    @Composable
    fun Files(devices: OtherDevicesState, actions: OtherDevicesActions = OtherDevicesActions.NONE, onThisPhone: () -> Unit = {}) = FilesScreenV2(
        state = devices.files ?: files, folderUri = Uri.parse("content://x/tree/primary%3ADocs"),
        onNavigate = actions::navigate, onRefresh = actions::refresh, onCreateFolder = actions::createFolder, onRename = actions::renameFile, onDelete = actions::delete,
        onOpen = { actions.openElsewhere(it.document) }, onSelectStorageFolder = {}, onUploadFile = {}, onBack = {},
        place = devices.place, device = devices.current, actions = actions, onThisPhone = onThisPhone
    )
}
