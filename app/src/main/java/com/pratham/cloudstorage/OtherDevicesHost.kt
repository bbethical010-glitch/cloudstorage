package com.pratham.cloudstorage

import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pratham.cloudstorage.ui_v2.screens.remoteRelayAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Keeps [OtherDevicesModel] while the phone is turned, and what the person was about to do while Android asks them for files. */
class OtherDevicesViewModel(app: Application) : AndroidViewModel(app) {
    val model = OtherDevicesModel(viewModelScope, OtherDeviceStore.of(app), app.cacheDir, DeviceTransfers.shared,
        saved = SavedFiles(app.keyValueStore("saved_from_devices")), stillThere = { place, size -> DeviceTransfers.stillThere(app, place, size) }, own = app.nodeAuthStore(), wifi = PhoneWifi.of(app), settings = PhoneWifi.settings(app), relay = {
        remoteRelayAddress(app.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE).getString(MainActivity.PREF_RELAY_BASE_URL, null).orEmpty())
    })
    var adding: OtherDevicesModel.Target? = null
    var saving: Pair<OtherDevicesModel.Target, NativeDocument>? = null
}

/** The activity's part of [OtherDevicesActions]: asking Android for files and places, and opening other apps. */
class OtherDevicesHost(private val activity: ComponentActivity) : OtherDevicesActions {
    private val kept: OtherDevicesViewModel by activity.viewModels()
    val model get() = kept.model

    private val pickFiles = activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        val target = kept.adding.also { kept.adding = null }
        if (picked.isEmpty()) return@registerForActivityResult
        if (target == null) { DebugEventLogger.log("OTHER_DEVICE_SEND forgotten"); return@registerForActivityResult model.lost() }
        val context = activity.applicationContext
        // Not the screen's: turning the phone would leave out the rest.
        kept.viewModelScope.launch {
            for (uri in picked) try {
                val (file, size) = withContext(Dispatchers.IO) { DeviceTransfers.picked(context, uri) }
                model.send(target, file, size)
            } catch (error: java.io.IOException) { model.notSent(target, error) } catch (error: RuntimeException) { if (error is kotlinx.coroutines.CancellationException) throw error; model.notSent(target, error) }
        }
    }

    private val chooseWhere = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val (target, document) = kept.saving.also { kept.saving = null } ?: return@registerForActivityResult Unit.also { if (uri != null) { DebugEventLogger.log("OTHER_DEVICE_SAVE forgotten"); model.lost() } }
        val context = activity.applicationContext
        if (uri != null) model.save(target, document, { DeviceTransfers.at(context, uri) }, null)
    }

    override fun addFiles() {
        kept.adding = model.target() ?: return
        try { pickFiles.launch(arrayOf("*/*")) } catch (error: Exception) { kept.adding = null; model.cantPick(error) }
    }

    override fun save(document: NativeDocument) {
        val target = model.target() ?: return
        val context = activity.applicationContext
        // Older Android can't put a file in Downloads without being asked where.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return model.save(target, document, { DeviceTransfers.inDownloads(context, document) }, "Downloads")
        kept.saving = target to document
        try { chooseWhere.launch(document.name) } catch (error: Exception) { kept.saving = null; model.cantPick(error) }
    }

    override fun saveAgain(yes: Boolean) = model.saveAgain(yes)

    override fun openElsewhere(document: NativeDocument) = model.openElsewhere(document, { it.forOtherApps(activity.applicationContext, document) }) { uri: Uri, type ->
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, type)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("Selected file", uri)
            })
        } catch (error: Exception) { model.cantOpen(error) }
    }

    override fun found(nodeId: String, kind: OtherDevice.Kind, invited: Invitation.Read?) = model.found(nodeId, kind, invited)
    override fun signIn(username: String, password: String, name: String) = model.signIn(username, password, name)
    override fun leaveSignIn() = model.leaveSignIn()
    override fun choose(nodeId: String?) = model.choose(nodeId)
    override fun signInAgain() = model.signInAgain()
    override fun rename(nodeId: String, name: String) = model.rename(nodeId, name)
    override fun nameThis(name: String) = model.nameThis(name)
    override fun remove(nodeId: String) = model.remove(nodeId)
    override fun look() = model.look()
    override fun navigate(path: CanonicalStoragePath) = model.navigate(path)
    override fun refresh() = model.refresh()
    override fun createFolder(name: String) = model.createFolder(name)
    override fun renameFile(document: NativeDocument, name: String) = model.renameFile(document, name)
    override fun move(document: NativeDocument, destination: CanonicalStoragePath) = model.move(document, destination)
    override fun delete(document: NativeDocument) = model.delete(document)
    override suspend fun folders(path: CanonicalStoragePath) = model.folders(path)
    override fun meet(nodeId: String) = model.meet(nodeId)
    override fun setFindable(on: Boolean) = model.setFindable(on)
    override fun lookAround(on: Boolean) = model.lookAround(on)
}
