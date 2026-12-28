package com.pratham.cloudstorage

import java.util.Locale

/**
 * A new password for the owner, set on the device itself. The files, the people and what they may do stay. Everyone signs in
 * again, and links to single files end, because [NodeSecurity] starts a new generation. The cloud has to be off meanwhile.
 */
object OwnerPassword {
    private fun name(accounts: KeyValueStore) = NodeSecurity.getStoredUsername(accounts) ?: throw IllegalStateException("No owner yet")

    /** Whether [now] is the password. */
    fun matches(accounts: KeyValueStore, now: String): Boolean = NodeSecurity.verifyPasswordAndUpgradeIfNeeded(accounts, name(accounts), now)

    /** The name is stored in small letters for signing in. The one they typed, "Maya", stays in the list of people. */
    fun set(accounts: KeyValueStore, next: String) {
        val name = name(accounts)
        val typed = NodeSecurity.listProfiles(accounts).firstOrNull { it.isOwner }?.displayName?.takeIf { it.trim().lowercase(Locale.ROOT) == name }
        NodeSecurity.storePassword(accounts, typed ?: name, next)
    }
}
