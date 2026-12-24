package com.pratham.cloudstorage

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.util.Log

/** The phone's side of the `:node-core` ports: storage for accounts and shares, the system log, and the tunnel's host. */
private class SharedPreferencesStore(private val prefs: SharedPreferences) : KeyValueStore {
    override val identity: Any get() = prefs
    override fun contains(key: String) = prefs.contains(key)
    override fun getString(key: String, defValue: String?): String? = prefs.getString(key, defValue)
    override fun getInt(key: String, defValue: Int) = prefs.getInt(key, defValue)
    override fun getLong(key: String, defValue: Long) = prefs.getLong(key, defValue)
    override fun getBoolean(key: String, defValue: Boolean) = prefs.getBoolean(key, defValue)
    override fun edit(): KeyValueStore.Editor = Editor(prefs.edit())

    private class Editor(private val edit: SharedPreferences.Editor) : KeyValueStore.Editor {
        override fun putString(key: String, value: String?) = also { edit.putString(key, value) }
        override fun putInt(key: String, value: Int) = also { edit.putInt(key, value) }
        override fun putLong(key: String, value: Long) = also { edit.putLong(key, value) }
        override fun putBoolean(key: String, value: Boolean) = also { edit.putBoolean(key, value) }
        override fun remove(key: String) = also { edit.remove(key) }
        override fun commit(): Boolean = edit.commit()
        override fun apply() = edit.apply()
    }
}

fun SharedPreferences.asKeyValueStore(): KeyValueStore = SharedPreferencesStore(this)

/** A private store by its SharedPreferences file name. */
fun Context.keyValueStore(name: String): KeyValueStore = getSharedPreferences(name, Context.MODE_PRIVATE).asKeyValueStore()

/** Accounts, sessions and invitations. */
fun Context.nodeAuthStore(): KeyValueStore = keyValueStore(NodeSecurity.PREFS_NAME)

/** Sends `:node-core` log lines to logcat, with the tags and levels they had before the split. */
fun installAndroidNodeLog() {
    NodeLog.sink = NodeLog.Sink { level, tag, message, error ->
        when (level) {
            NodeLog.Level.DEBUG -> Log.d(tag, message)
            NodeLog.Level.INFO -> Log.i(tag, message)
            NodeLog.Level.WARN -> if (error == null) Log.w(tag, message) else Log.w(tag, message, error)
            NodeLog.Level.ERROR -> if (error == null) Log.e(tag, message) else Log.e(tag, message, error)
        }
    }
}

@Volatile private var traffic: RouteTraffic? = null

/** One for the whole app: the tunnel, the direct connections and the check-in count in the same place. */
fun Context.routeTraffic(): RouteTraffic = traffic ?: synchronized(RouteTraffic::class.java) {
    traffic ?: RouteTraffic(applicationContext.keyValueStore("route_traffic")).also { traffic = it }
}

fun androidTunnelHost(context: Context, rootUri: Uri, onPing: (Long?) -> Unit) = RelayTunnelHost(
    authStore = context.nodeAuthStore(),
    signChallenge = NodeIdentity::signChallenge,
    cacheDir = context.cacheDir,
    elapsedMs = SystemClock::elapsedRealtime,
    openPeers = { sendSignal -> PeerManager(context, rootUri, sendSignal) },
    onPing = onPing,
    traffic = context.routeTraffic()
)
