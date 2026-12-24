package com.pratham.cloudstorage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Another phone or computer with Enablit that this phone knows. Its password is kept nowhere. */
data class OtherDevice(
    val nodeId: String,
    /** What this phone calls it. */
    val name: String,
    val kind: Kind,
    /** The online service the sign-in was made with. The sign-in is sent nowhere else. */
    val relay: String,
    val username: String,
    /** The sign-in, sealed by [TokenSeal]; null once it ended. */
    val sealed: String?,
    val permissions: Set<String>,
    /** Its drive or folder, as it last said. */
    val storage: String? = null,
    /** Whether it makes small pictures of files. */
    val pictures: Boolean = false
) {
    enum class Kind { PHONE, COMPUTER, UNKNOWN }
    fun may(what: String) = what in permissions
}

/** Keeps a sign-in so that only this app on this phone can read it. */
interface TokenSeal {
    fun seal(token: String, about: String): String
    /** Null when it can't be read any more: the person signs in again. */
    fun open(sealed: String, about: String): String?
}

/** AES-GCM under a key of its own that never leaves Android Keystore. The key of this phone's address is another one. */
object KeystoreTokenSeal : TokenSeal {
    private const val ALIAS = "enablit_other_devices_v1"
    private const val CIPHER = "AES/GCM/NoPadding"

    @Synchronized private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    override fun seal(token: String, about: String): String = Cipher.getInstance(CIPHER).run {
        init(Cipher.ENCRYPT_MODE, key())
        updateAAD(about.toByteArray())
        val bytes = doFinal(token.toByteArray())
        Base64.getEncoder().encodeToString(byteArrayOf(iv.size.toByte()) + iv + bytes)
    }

    override fun open(sealed: String, about: String): String? = try {
        val bytes = Base64.getDecoder().decode(sealed)
        val iv = bytes.copyOfRange(1, 1 + bytes[0])
        Cipher.getInstance(CIPHER).run {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            updateAAD(about.toByteArray())
            String(doFinal(bytes, 1 + iv.size, bytes.size - 1 - iv.size))
        }
    } catch (error: GeneralSecurityException) { DebugEventLogger.failure("OTHER_DEVICE_SEAL", error); null }
    catch (error: RuntimeException) { DebugEventLogger.failure("OTHER_DEVICE_SEAL", error); null }
}

/** The other devices this phone knows, in a private file that backups leave out. */
class OtherDeviceStore(private val folder: File, private val seal: TokenSeal = KeystoreTokenSeal) {
    private val file = File(folder, "other-devices-v1.json")
    private var kept: List<OtherDevice> = read()

    private fun about(nodeId: String, relay: String) = "$nodeId|$relay"

    private fun read(): List<OtherDevice> {
        if (!file.exists()) return emptyList()
        return try {
            JsonParser.parseString(file.readText()).asJsonArray.map { it.asJsonObject }.map { item ->
                fun text(name: String) = item[name]?.takeIf { it.isJsonPrimitive }?.asString
                OtherDevice(text("nodeId")!!.also { require(isValidNodeId(it)) }, text("name")!!, OtherDevice.Kind.valueOf(text("kind")!!), text("relay")!!, text("username").orEmpty(),
                    text("sealed"), item["permissions"].asJsonArray.mapTo(LinkedHashSet()) { it.asString }, text("storage"), item["pictures"]?.asBoolean == true)
            }
        } catch (error: Exception) {
            // Kept aside rather than overwritten by the next device that is added.
            DebugEventLogger.failure("OTHER_DEVICES_READ", error)
            runCatching { Files.move(file.toPath(), File(folder, "other-devices-v1.unreadable").toPath(), StandardCopyOption.REPLACE_EXISTING) }
            emptyList()
        }
    }

    private fun write(devices: List<OtherDevice>) {
        val body = JsonArray().apply {
            devices.forEach { device ->
                add(JsonObject().apply {
                    addProperty("nodeId", device.nodeId); addProperty("name", device.name); addProperty("kind", device.kind.name); addProperty("relay", device.relay)
                    addProperty("username", device.username); addProperty("sealed", device.sealed); addProperty("storage", device.storage); addProperty("pictures", device.pictures)
                    add("permissions", JsonArray().apply { device.permissions.forEach(::add) })
                })
            }
        }
        val temporary = File.createTempFile("devices-", ".tmp", folder)
        try {
            FileOutputStream(temporary).use { it.write(body.toString().toByteArray()); it.fd.sync() }
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { temporary.delete() }
        kept = devices
    }

    @Synchronized fun all(): List<OtherDevice> = kept
    fun get(nodeId: String): OtherDevice? = all().firstOrNull { it.nodeId == nodeId }

    /** Adds the device, or signs in again to one that is known. */
    @Synchronized fun signedIn(nodeId: String, name: String, kind: OtherDevice.Kind, relay: String, given: OtherCloudSignIn): OtherDevice {
        val old = get(nodeId)
        val device = OtherDevice(nodeId, name, if (kind == OtherDevice.Kind.UNKNOWN) old?.kind ?: kind else kind, relay, given.username,
            seal.seal(given.token, about(nodeId, relay)), given.permissions, old?.storage, old?.pictures == true)
        write(if (old == null) kept + device else kept.map { if (it.nodeId == nodeId) device else it })
        return device
    }

    @Synchronized fun change(nodeId: String, how: (OtherDevice) -> OtherDevice) {
        val old = get(nodeId) ?: return
        val new = how(old).also { require(it.nodeId == nodeId) }
        if (new != old) write(kept.map { if (it.nodeId == nodeId) new else it })
    }
    @Synchronized fun remove(nodeId: String) { if (get(nodeId) != null) write(kept.filterNot { it.nodeId == nodeId }) }

    fun token(device: OtherDevice): String? = device.sealed?.let { seal.open(it, about(device.nodeId, device.relay)) }

    companion object {
        @Volatile private var instance: OtherDeviceStore? = null
        /** One for the whole app: a transfer goes on while the screens come and go. */
        fun of(context: Context): OtherDeviceStore = instance ?: synchronized(this) { instance ?: OtherDeviceStore(context.applicationContext.filesDir).also { instance = it } }
    }
}

/** What to tell the person about a problem with another device. [code] is for the log and for reports. */
data class DeviceProblem(val title: String, val why: String, val kind: NativeFilesErrorKind, val code: String)

/** Plain words for what went wrong with the device called [name]. */
internal fun OtherCloudProblem.about(name: String): DeviceProblem {
    val (title, why, group) = when (kind) {
        OtherCloudProblem.Kind.NO_INTERNET -> Triple("No internet connection", "Turn on Wi-Fi or mobile data, then try again.", NativeFilesErrorKind.DEVICE_NO_INTERNET)
        OtherCloudProblem.Kind.SERVICE_DOWN -> Triple("Enablit's online service isn't answering", "Your devices meet there. Try again in a minute.", NativeFilesErrorKind.DEVICE_SERVICE_DOWN)
        OtherCloudProblem.Kind.OFF -> Triple("Can't reach $name", "It may be off, asleep or not online. Open Enablit on it and turn its cloud on, then try again.", NativeFilesErrorKind.DEVICE_OFFLINE)
        OtherCloudProblem.Kind.SIGN_IN_AGAIN -> Triple("Sign in to $name again", "A sign-in ends after a day, or when its password changes.", NativeFilesErrorKind.DEVICE_SIGN_IN)
        OtherCloudProblem.Kind.WRONG_SIGN_IN -> Triple("That username or password isn't right", "Use the ones for that device, not the ones for this phone.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.TOO_MANY_TRIES -> Triple("Too many tries", "Wait a few minutes, then try again.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.NOT_SET_UP -> Triple("$name isn't set up yet", "Open Enablit on it and set a username and password first.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.BLOCKED -> Triple("$name can't be opened", "Its cloud was turned off by Enablit. Open Enablit on it to see why.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.NOT_ALLOWED -> Triple("You can't do that on $name", "Your username there isn't allowed to. Ask whoever owns it.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.GONE -> Triple("It isn't there any more", "It was moved, renamed or deleted on $name.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.NAME_TAKEN -> Triple("That name is taken", "There is already something with that name.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.NAME_NOT_ALLOWED -> Triple("That name can't be used", "The drive in $name doesn't allow some of its characters.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.INTO_ITSELF -> Triple("It can't go there", "It is already in that folder, or the folder is inside it.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.TOO_BIG -> Triple("It's too large", "The drive in $name can't hold a file this large, or the folder has too many files to show here.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.DRIVE_FULL -> Triple("$name is full", "Make some room on its drive, then try again.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.DRIVE_UNPLUGGED -> Triple("The drive isn't plugged in", "Plug it back into $name, then try again.", NativeFilesErrorKind.DEVICE_DRIVE)
        OtherCloudProblem.Kind.DRIVE_SILENT -> Triple("The drive in $name isn't answering", "It may be busy or unplugged. Try again in a moment.", NativeFilesErrorKind.DEVICE_DRIVE)
        OtherCloudProblem.Kind.BUSY -> Triple("$name is busy", "Try again in a moment.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.NOT_CONFIRMED -> Triple("Not sure it worked", "The connection to $name broke off. Look in the folder before you try again.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.INCOMPLETE -> Triple("The file didn't arrive whole", "The connection broke off on the way. Try again.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.NOT_SAVED_HERE -> Triple("Couldn't save it on this phone", "This phone may be full. Make some room, then try again.", NativeFilesErrorKind.DEVICE_REFUSED)
        OtherCloudProblem.Kind.REFUSED -> Triple("That didn't work", "$name didn't accept it. Try again. If it keeps happening, report it to us.", NativeFilesErrorKind.DEVICE_REFUSED)
    }
    return DeviceProblem(title, why, group, "DEVICE_$kind $code")
}

/** [device]'s files as the Files screen lists and changes them. An item's id is its path: the other side tells no other. */
class OtherDeviceRepository(private val device: OtherDevice, private val cloud: OtherCloud, private val onProblem: (OtherCloudProblem) -> Unit = {}) : FilesRepository {
    private fun <T> asking(work: () -> T): T = try { work() } catch (problem: OtherCloudProblem) {
        onProblem(problem)
        problem.about(device.name).let { throw NativeFileProblem(it.why, it.kind, problem) }
    }

    override fun checkCurrent() = Unit

    private fun document(item: OtherCloudItem) = NativeDocument(item.path, item.name, item.directory, item.size, item.modified, item.mimeType ?: "application/octet-stream",
        canCreate = item.directory && device.may("CREATE_FOLDER"), canRename = device.may("RENAME"), canDelete = device.may("DELETE"))

    override fun list(path: CanonicalStoragePath): NativeFolder = asking {
        val entries = cloud.list(path).map { NativeFileEntry(CanonicalStoragePath.parse(it.path), document(it)) }
            .filterNot { it.document.directory && it.path.relative == VaultPathPolicy.VAULT_FOLDER } // Turned off for now, here as on this phone.
            .sortedWith(NativeFolder.ORDER)
        NativeFolder(path, NativeDocument(path.relative, path.segments.lastOrNull() ?: device.name, true, canCreate = device.may("CREATE_FOLDER")), entries)
    }

    private fun child(parent: CanonicalStoragePath, name: String): CanonicalStoragePath {
        if (name.isBlank() || name != name.trim() || name.toByteArray().size > 255) throw NativeFileProblem("Use a shorter name.", NativeFilesErrorKind.DEVICE_REFUSED)
        return try { parent.child(name) } catch (_: IllegalArgumentException) { throw NativeFileProblem("A name can't have a slash in it.", NativeFilesErrorKind.DEVICE_REFUSED) }
    }
    private fun parent(entry: NativeFileEntry) = CanonicalStoragePath.parse(entry.path.segments.dropLast(1).joinToString("/"))

    override fun createFolder(parent: CanonicalStoragePath, value: String): NativeFileEntry {
        val path = child(parent, value)
        asking { cloud.createFolder(parent, value) }
        return NativeFileEntry(path, NativeDocument(path.relative, value, true, 0, System.currentTimeMillis(), canCreate = true, canRename = device.may("RENAME"), canDelete = device.may("DELETE")))
    }

    override fun rename(entry: NativeFileEntry, value: String): NativeFileEntry {
        val path = child(parent(entry), value)
        asking { cloud.rename(parent(entry), entry.document.name, value) }
        return NativeFileEntry(path, entry.document.copy(id = path.relative, name = value))
    }

    override fun delete(entries: List<NativeFileEntry>) = asking { entries.forEach { cloud.delete(it.path) } }
    override fun move(entry: NativeFileEntry, destination: CanonicalStoragePath) = asking { cloud.move(entry.path, destination) }
}
