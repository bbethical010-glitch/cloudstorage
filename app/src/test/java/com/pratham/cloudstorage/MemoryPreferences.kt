package com.pratham.cloudstorage

import android.content.SharedPreferences

/** Storage-only test double. Authentication/serialization comes from production NodeSecurity. */
class MemoryPreferences(initial: Map<String, Any?> = emptyMap()) : SharedPreferences {
    private val values = initial.toMutableMap()
    var failCommit = false
    var failCommitAfterMemoryUpdate = false
    var commitCount = 0
    fun snapshot(): Map<String, Any?> = synchronized(values) { values.toMap() }
    override fun getAll(): MutableMap<String, *> = snapshot().toMutableMap()
    override fun contains(key: String?) = snapshot().containsKey(key)
    override fun getString(key: String?, defValue: String?) = snapshot()[key] as? String ?: defValue
    override fun getInt(key: String?, defValue: Int) = snapshot()[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long) = snapshot()[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float) = snapshot()[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean) = snapshot()[key] as? Boolean ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?) = snapshot()[key] as? MutableSet<String> ?: defValues
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private var clear = false
        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, value: MutableSet<String>?) = apply { changes[key] = value }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean = synchronized(values) {
            commitCount++
            if (failCommit) return false
            if (clear) values.clear()
            changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
            !failCommitAfterMemoryUpdate
        }
        override fun apply() { commit() }
    }
}
