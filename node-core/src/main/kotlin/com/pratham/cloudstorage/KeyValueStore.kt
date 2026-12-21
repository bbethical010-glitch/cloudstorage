package com.pratham.cloudstorage

/**
 * The small private store behind accounts, sessions, invitations, shares and favorites. The phone backs it with
 * SharedPreferences (AndroidKeyValueStore.kt); the method names and meanings match, so stored data is unchanged.
 */
interface KeyValueStore {
    /**
     * The underlying store. [NodeSecurity] remembers stores whose last write failed and must recognise the same
     * one through a different wrapper, so adapters return what they wrap.
     */
    val identity: Any get() = this

    fun contains(key: String): Boolean
    fun getString(key: String, defValue: String?): String?
    fun getInt(key: String, defValue: Int): Int
    fun getLong(key: String, defValue: Long): Long
    fun getBoolean(key: String, defValue: Boolean): Boolean
    fun edit(): Editor

    /** Changes made together: [commit] writes all of them or reports failure by returning false. */
    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putLong(key: String, value: Long): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun remove(key: String): Editor
        fun commit(): Boolean
        fun apply()
    }
}
