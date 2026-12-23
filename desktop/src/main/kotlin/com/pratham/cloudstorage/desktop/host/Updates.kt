package com.pratham.cloudstorage.desktop.host

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.KeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A version of the app for computers: three plain numbers, compared as numbers (1.10.0 comes after 1.9.0). */
data class Version(val major: Int, val minor: Int, val fix: Int) : Comparable<Version> {
    override fun compareTo(other: Version) = compareValuesBy(this, other, Version::major, Version::minor, Version::fix)
    override fun toString() = "$major.$minor.$fix"
    companion object {
        private val SHAPE = Regex("([1-9]\\d{0,2})\\.(\\d{1,3})\\.(\\d{1,5})")
        /** Null for anything else, like "from source": it is never compared, so nobody is told to update it. */
        fun of(text: String?): Version? = SHAPE.matchEntire(text.orEmpty().trim())?.destructured?.let { (a, b, c) -> Version(a.toInt(), b.toInt(), c.toInt()) }
    }
}

/** A newer Enablit than this one. [needed]: this one may not be used any more. */
data class NewVersion(val version: Version, val needed: Boolean)

/**
 * Whether there is a newer Enablit for this computer. It asks for the public settings of the control service, as the
 * phone does for its minimum version, and tells nothing about this computer. It is no part of the check-ins: those only
 * happen while the cloud is on, and stop when the owner deletes the record.
 *
 * Fails open: a service that can't be reached or that says something unreadable changes nothing. Only the version is
 * taken from it. Where to download is fixed in the app, so that nobody who gets at the settings can send people elsewhere.
 */
class Updates(private val settings: KeyValueStore, private val serviceUrl: String?, current: String, system: ComputerSystem? = ComputerSystem.here, private val clock: () -> Long = System::currentTimeMillis) {
    private val mine = Version.of(current)
    private val platform = system?.platform
    private var askedAt: Long? = null
    private var worked = true

    private fun newest() = Version.of(settings.getString(NEWEST, null))
    private fun oldest() = Version.of(settings.getString(OLDEST, null))

    /** What is known now. */
    fun ready(): NewVersion? {
        val mine = mine ?: return null; val newest = newest()?.takeIf { it > mine } ?: return null
        return NewVersion(newest, needed = oldest()?.let { mine < it } == true)
    }

    /** The same, unless the person said "Later" to this very version. What is needed can't wait. */
    fun toSay(): NewVersion? = ready()?.takeIf { it.needed || settings.getString(LATER, null) != it.version.toString() }

    suspend fun later() = withContext(Dispatchers.IO) {
        val version = ready()?.takeIf { !it.needed }?.version ?: return@withContext // To what is needed there is no "Later".
        if (!settings.edit().putString(LATER, version.toString()).commit()) throw IOException("commit")
    }

    /** Whether it has ever heard from the service; before that, "you have the newest one" would be a guess. */
    val heard: Boolean get() = mine != null && settings.getString(NEWEST, null) != null

    /** Called often. By the clock on the wall, like the check-ins, and sooner while someone waits to be let in again. */
    suspend fun lookIfDue() {
        if (serviceUrl == null || platform == null || mine == null) return
        val now = clock(); val every = if (ready()?.needed == true) NEEDED_MS else if (worked) EVERY_MS else SOON_MS
        askedAt?.let { if (now >= it && now - it < every) return }
        askedAt = now
        withContext(Dispatchers.IO) {
            val answer = try { get() } catch (failure: IOException) {
                // Once, not every minute: a computer that is offline would push everything else out of the log.
                if (worked) DebugEventLogger.log("UPDATE_LOOK ${failure::class.simpleName}"); null
            }
            worked = answer != null
            if (answer == null) return@withContext
            // Empty means that there is nothing to say. Anything else that isn't a version is a mistake, and changes nothing.
            fun said(name: String): String? = (answer.get(name) as? com.google.gson.JsonPrimitive)?.takeIf { it.isString }?.asString?.trim()?.takeIf { it.isEmpty() || Version.of(it) != null }
            val newest = said("desktop_latest_$platform") ?: return@withContext; val oldest = said("desktop_min_$platform") ?: return@withContext
            if (newest == settings.getString(NEWEST, null) && oldest == settings.getString(OLDEST, null)) return@withContext
            if (!settings.edit().putString(NEWEST, newest).putString(OLDEST, oldest).commit()) throw IOException("commit")
            DebugEventLogger.log("UPDATE_LOOK newest=${newest.ifEmpty { "none" }} oldest=${oldest.ifEmpty { "none" }}")
        }
    }

    private fun get(): JsonObject {
        val connection = (URL("$serviceUrl/v1/public/config").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS; useCaches = false; instanceFollowRedirects = false; setRequestProperty("User-Agent", "Enablit desktop")
        }
        try {
            if (connection.responseCode != 200) throw IOException("status ${connection.responseCode}")
            val text = connection.inputStream.use { String(it.readNBytes(MOST_BYTES)) }
            return try { JsonParser.parseString(text).asJsonObject } catch (unreadable: RuntimeException) { throw IOException("unreadable", unreadable) }
        } finally { connection.disconnect() }
    }

    companion object {
        private const val NEWEST = "update_newest"; private const val OLDEST = "update_oldest"; private const val LATER = "update_later"
        private const val TIMEOUT_MS = 15_000; private const val MOST_BYTES = 16 * 1024
        internal const val EVERY_MS = 6 * 60 * 60_000L; internal const val SOON_MS = 30 * 60_000L; internal const val NEEDED_MS = 60_000L
    }
}
