package com.pratham.cloudstorage

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether the chosen pen drive, SSD or SD card is plugged into this phone. The server, the notification and the app's
 * screens all ask here, so they can't disagree. Android keeps the permission for a drive that was pulled out, so the
 * permission alone says nothing about that.
 *
 * It only says "gone" when that is known: Android doesn't list the drive as mounted, and the files can't be reached
 * either. Built-in storage, and folders that other apps offer, always count as here.
 */
object PhoneDrive {
    private data class Seen(val rootId: String, val here: Boolean)
    private val seen = MutableStateFlow<Seen?>(null)

    /** Costs nothing: it is asked twice for every 64 KB of a file. */
    fun here(rootId: String): Boolean = seen.value.let { it == null || it.rootId != rootId || it.here }

    val isGone: Boolean get() = seen.value?.here == false
    val gone: Flow<Boolean> = seen.map { it?.here == false }.distinctUntilChanged()

    /** Asks Android now. Blocks. One at a time: the server and the screens both ask, and an old answer must not replace a newer one. */
    @Synchronized fun look(context: Context) {
        val rootId = context.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).getString(MainActivity.PREF_SELECTED_URI, null)
        val now = rootId?.let { Seen(it, pluggedIn(context, Uri.parse(it))) }
        val before = seen.value
        if (now == before) return
        seen.value = now
        if (now != null && (before?.here == false || !now.here)) DebugEventLogger.log(if (now.here) "DRIVE_BACK" else "DRIVE_UNPLUGGED")
    }

    /** Looks again whenever something is plugged in or out, until it is cancelled. */
    suspend fun watch(context: Context) {
        val app = context.applicationContext
        val hints = Channel<Unit>(Channel.CONFLATED)
        val receiver = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { hints.trySend(Unit) } }
        val drives = IntentFilter().apply {
            for (what in listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED,
                Intent.ACTION_MEDIA_BAD_REMOVAL)) addAction(what)
            addDataScheme("file")
        }
        val usb = IntentFilter().apply { addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED) }
        ContextCompat.registerReceiver(app, receiver, drives, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(app, receiver, usb, ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            var closely = 0
            while (true) {
                withContext(Dispatchers.IO) { look(app) }
                // Android may not tell apps about every USB drive, so it is also asked now and then; and a drive that was
                // just plugged in takes some seconds until its files are there.
                val hint = withTimeoutOrNull(if (closely > 0) SOON_MS else LOOK_MS) { hints.receive() } != null
                closely = if (hint) CLOSE_LOOKS else maxOf(0, closely - 1)
            }
        } finally { app.unregisterReceiver(receiver) }
    }

    private fun pluggedIn(context: Context, tree: Uri): Boolean {
        if (tree.authority != SafChildren.EXTERNAL_STORAGE) return true
        val id = try { DocumentsContract.getTreeDocumentId(tree) } catch (_: IllegalArgumentException) { return true }
        val volume = id.substringBefore(':')
        if (volume.lowercase() in BUILT_IN) return true
        val mounted = try {
            context.getSystemService(StorageManager::class.java).storageVolumes.any { it.uuid.equals(volume, ignoreCase = true) && it.state in MOUNTED }
        } catch (failure: RuntimeException) { DebugEventLogger.failure("DRIVE_LOOK", failure); return true }
        return mounted || SafListing.exists(context, tree, id)
    }

    private val BUILT_IN = setOf("primary", "home", "raw")
    private val MOUNTED = setOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)
    private const val LOOK_MS = 10_000L
    private const val SOON_MS = 1_000L
    private const val CLOSE_LOOKS = 15
}
