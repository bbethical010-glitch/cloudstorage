package com.pratham.cloudstorage

/**
 * S14: the vault key exists only in the owner's browser (web console). The native app therefore
 * must not write plaintext into SecureVault (it would break the encrypted listing and defeat the
 * vault) nor hand `.vault1` ciphertext to a viewer as if it were the file.
 */
object VaultPathPolicy {
    const val VAULT_FOLDER = "SecureVault"
    const val NATIVE_WRITE_MESSAGE =
        "SecureVault is encrypted in your browser. Add, create or rename vault items from the web console after unlocking the vault."
    const val NATIVE_OPEN_MESSAGE =
        "This file is encrypted in your vault. Open it from the web console after unlocking the vault."

    fun isInVault(path: CanonicalStoragePath): Boolean = path.segments.firstOrNull() == VAULT_FOLDER

    fun isEncryptedItem(path: CanonicalStoragePath, name: String): Boolean =
        isInVault(path) || name.endsWith(".vault1")
}
