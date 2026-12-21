package com.pratham.cloudstorage

/**
 * S14: the vault key exists only in the owner's browser (web console). The native app therefore
 * must not write plaintext into SecureVault (it would break the encrypted listing and defeat the
 * vault) nor hand `.vault1` ciphertext to a viewer as if it were the file.
 */
object VaultPathPolicy {
    const val VAULT_FOLDER = "SecureVault"
    const val NATIVE_WRITE_MESSAGE =
        "SecureVault is locked on this phone. Open Enablit in your browser and unlock it to add, create or rename things inside."
    const val NATIVE_OPEN_MESSAGE =
        "This file is locked in SecureVault. Open Enablit in your browser and unlock it to see this file."

    fun isInVault(path: CanonicalStoragePath): Boolean = path.segments.firstOrNull() == VAULT_FOLDER

    fun isEncryptedItem(path: CanonicalStoragePath, name: String): Boolean =
        isInVault(path) || name.endsWith(".vault1")
}
