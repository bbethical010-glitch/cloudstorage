package com.pratham.cloudstorage

import android.content.SharedPreferences

/** Profiles share NodeSecurity's app-private transaction and revocation lock.
 * Legacy SAF .profiles.json is never opened, served, overwritten or automatically imported.
 */
class ProfileManager(private val prefs: SharedPreferences) {
    fun ownerGeneration(): String = checkNotNull(NodeSecurity.ownerGeneration(prefs)) { "Complete owner setup first" }
    fun listProfiles(): List<SecurityProfile> = NodeSecurity.listProfiles(prefs)

    fun create(displayName: String, role: String, password: String): SecurityProfile =
        NodeSecurity.createProfile(prefs, displayName, role, password)

    fun update(profileId: String, revision: Long, displayName: String?, role: String?, password: String?): SecurityProfile? =
        NodeSecurity.updateProfile(prefs, profileId, displayName, role, password = password, expectedRevision = revision)

    fun delete(profileId: String, revision: Long): Boolean = NodeSecurity.deleteProfile(prefs, profileId, revision)

    /** Local UI work queued before owner replacement must never mutate the replacement owner. */
    fun <T> locally(expectedGeneration: String, action: ProfileManager.() -> T): T = synchronized(NodeSecurity) {
        check(NodeSecurity.ownerGeneration(prefs) == expectedGeneration) { "Owner changed; reopen Profiles" }
        action()
    }
}
