package com.pratham.cloudstorage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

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

@Volatile private var phoneDevices: OtherDeviceStore? = null
private val opening = Any()
/** One for the whole app: a transfer goes on while the screens come and go. */
fun OtherDeviceStore.Companion.of(context: Context): OtherDeviceStore = phoneDevices ?: synchronized(opening) { phoneDevices ?: OtherDeviceStore(context.applicationContext.filesDir, KeystoreTokenSeal).also { phoneDevices = it } }

/** What to tell the person about a problem with another device. [code] is for the log and for reports. */
data class DeviceProblem(val title: String, val why: String, val kind: NativeFilesErrorKind, val code: String)

/** Plain words for what went wrong with the device called [name]. */
internal fun OtherCloudProblem.about(name: String): DeviceProblem {
    val group = when (kind) {
        OtherCloudProblem.Kind.NO_INTERNET -> NativeFilesErrorKind.DEVICE_NO_INTERNET
        OtherCloudProblem.Kind.SERVICE_DOWN -> NativeFilesErrorKind.DEVICE_SERVICE_DOWN
        OtherCloudProblem.Kind.OFF -> NativeFilesErrorKind.DEVICE_OFFLINE
        OtherCloudProblem.Kind.SIGN_IN_AGAIN -> NativeFilesErrorKind.DEVICE_SIGN_IN
        OtherCloudProblem.Kind.DRIVE_UNPLUGGED, OtherCloudProblem.Kind.DRIVE_SILENT -> NativeFilesErrorKind.DEVICE_DRIVE
        else -> NativeFilesErrorKind.DEVICE_REFUSED
    }
    return words(name, phone = true).let { DeviceProblem(it.title, it.why, group, "DEVICE_$kind $code") }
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
