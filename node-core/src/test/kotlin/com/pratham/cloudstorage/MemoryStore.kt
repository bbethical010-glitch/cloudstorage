package com.pratham.cloudstorage

/** Storage-only test double. [failCommit] mimics SharedPreferences: memory changes, the disk write fails. */
class MemoryStore(initial: Map<String, Any?> = emptyMap()) : KeyValueStore {
    val values = initial.toMutableMap()
    var failCommit = false
    override fun contains(key: String) = values.containsKey(key)
    override fun getString(key: String, defValue: String?) = values[key] as? String ?: defValue
    override fun getInt(key: String, defValue: Int) = values[key] as? Int ?: defValue
    override fun getLong(key: String, defValue: Long) = values[key] as? Long ?: defValue
    override fun getBoolean(key: String, defValue: Boolean) = values[key] as? Boolean ?: defValue
    override fun edit(): KeyValueStore.Editor = object : KeyValueStore.Editor {
        private val changes = linkedMapOf<String, Any?>()
        override fun putString(key: String, value: String?) = also { changes[key] = value }
        override fun putInt(key: String, value: Int) = also { changes[key] = value }
        override fun putLong(key: String, value: Long) = also { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = also { changes[key] = value }
        override fun remove(key: String) = also { changes[key] = null }
        override fun commit(): Boolean {
            changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
            return !failCommit
        }
        override fun apply() { commit() }
    }
}

/** What an adapter does: a new wrapper around the same store each time. */
class WrappedStore(private val inner: MemoryStore) : KeyValueStore by inner {
    override val identity: Any get() = inner
}
