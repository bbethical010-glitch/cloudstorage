package com.pratham.cloudstorage.desktop.secrets

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.Win32Exception
import com.sun.jna.platform.win32.WinCrypt
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Where this system keeps secrets, under [name]; [folder] is Enablit's own data folder. */
fun systemSecret(name: String, folder: Path): SecretSlot {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        os.startsWith("mac") -> MacKeychainSecret(service = "Enablit", account = name)
        os.startsWith("windows") -> WindowsProtectedSecret(folder.resolve("$name.protected"))
        else -> throw UnsupportedOperationException("Enablit runs on macOS and Windows")
    }
}

/**
 * An item in the user's login Keychain. macOS gives it to the app that made it and asks the person about any other;
 * until Enablit is signed (DT8), an updated Enablit counts as another app and asks once.
 *
 * Direct calls, not a library: "there is none" and "you may not have it" must never look alike (see [KeyUnavailable]).
 */
internal class MacKeychainSecret(service: String, account: String) : SecretSlot {
    @Suppress("FunctionName")
    private interface Security : Library {
        fun SecKeychainFindGenericPassword(
            keychain: Pointer?, serviceLength: Int, service: ByteArray, accountLength: Int, account: ByteArray,
            length: IntByReference?, data: PointerByReference?, item: PointerByReference?
        ): Int
        fun SecKeychainAddGenericPassword(
            keychain: Pointer?, serviceLength: Int, service: ByteArray, accountLength: Int, account: ByteArray,
            length: Int, data: ByteArray, item: PointerByReference?
        ): Int
        fun SecKeychainItemDelete(item: Pointer): Int
        fun SecKeychainItemFreeContent(attributes: Pointer?, data: Pointer?): Int
    }

    @Suppress("FunctionName")
    private interface CoreFoundation : Library { fun CFRelease(ref: Pointer) }

    private val service = service.toByteArray()
    private val account = account.toByteArray()

    override fun read(): ByteArray? {
        val length = IntByReference(); val data = PointerByReference()
        val status = security.SecKeychainFindGenericPassword(null, service.size, service, account.size, account, length, data, null)
        if (status == NOT_FOUND) return null
        if (status != 0) throw refused(status)
        val memory = data.value ?: return ByteArray(0)
        return try { memory.getByteArray(0, length.value).also { memory.clear(length.value.toLong()) } }
        finally { security.SecKeychainItemFreeContent(null, memory) }
    }

    override fun create(secret: ByteArray) {
        val status = security.SecKeychainAddGenericPassword(null, service.size, service, account.size, account, secret.size, secret, null)
        if (status != 0) throw refused(status)
    }

    override fun delete() {
        val item = PointerByReference()
        // Without asking for the secret itself, so it also works on one that macOS won't hand over.
        val status = security.SecKeychainFindGenericPassword(null, service.size, service, account.size, account, null, null, item)
        if (status == NOT_FOUND) return
        if (status != 0) throw refused(status)
        val deleted = try { security.SecKeychainItemDelete(item.value) } finally { coreFoundation.CFRelease(item.value) }
        if (deleted != 0 && deleted != NOT_FOUND) throw refused(deleted)
    }

    private fun refused(status: Int) = KeyUnavailable(KeyUnavailable.Reason.REFUSED, "The Keychain answered $status")

    private companion object {
        const val NOT_FOUND = -25300 // errSecItemNotFound, SecBase.h
        val security: Security by lazy { Native.load("Security", Security::class.java) }
        val coreFoundation: CoreFoundation by lazy { Native.load("CoreFoundation", CoreFoundation::class.java) }
    }
}

/**
 * A file encrypted by Windows (DPAPI) for the signed-in Windows account. Another account, or the same file on another
 * computer, can't open it. It lives under `%LOCALAPPDATA%`, which does not travel with a roaming profile.
 */
internal class WindowsProtectedSecret(private val file: Path) : SecretSlot {
    override fun read(): ByteArray? {
        if (Files.notExists(file)) return null
        val bytes = try { Files.readAllBytes(file) } catch (error: IOException) {
            throw KeyUnavailable(KeyUnavailable.Reason.REFUSED, "The key file can't be read", error)
        }
        return try { Crypt32Util.cryptUnprotectData(bytes, PURPOSE, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, null) } catch (error: Win32Exception) {
            throw KeyUnavailable(KeyUnavailable.Reason.DAMAGED, "Windows can't open the key for this account", error)
        }
    }

    override fun create(secret: ByteArray) {
        PrivateFiles.write(file, Crypt32Util.cryptProtectData(secret, PURPOSE, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, "Enablit", null), replace = false)
    }

    override fun delete() { Files.deleteIfExists(file) }

    private companion object {
        /** Not a secret: keeps another program's data from being taken for this key. Changing it loses every key. */
        val PURPOSE = "Enablit node key".toByteArray()
    }
}
