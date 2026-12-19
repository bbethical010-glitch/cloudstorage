package com.pratham.cloudstorage

/** Short-lived preview capability bound to its issuing session, not an independent login. */
data class SessionMediaToken(val path: String, val expiresAt: Long, val sessionHash: String) {
    fun isValid(prefs: KeyValueStore, requestedPath: String, now: Long = System.currentTimeMillis()): Boolean =
        path == requestedPath && expiresAt > now && NodeSecurity.isSessionHashValid(prefs, sessionHash, now)
}
