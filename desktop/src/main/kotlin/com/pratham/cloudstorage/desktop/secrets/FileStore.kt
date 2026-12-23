package com.pratham.cloudstorage.desktop.secrets

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.pratham.cloudstorage.KeyValueStore
import com.pratham.cloudstorage.NodeLog
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** A store's file is there but can't be used. It is left as it is: read as empty, it would cost the owner their account. */
class StoreDamaged(name: String, cause: Throwable) : IOException("$name can't be read", cause)

/**
 * The computer's counterpart of the phone's SharedPreferences: one private JSON file. A commit that returns true is on
 * the disk; one that returns false changed nothing. Only [ComputerData] makes these, one per file.
 */
internal class FileStore(private val file: Path) : KeyValueStore {
    /** Null while the file can't be used; [damage] says why. */
    @Volatile private var values: Map<String, Any>? = null
    private var damage: Throwable? = null

    init {
        try { values = read() } catch (error: Exception) { damage = error }
    }

    /** This store, or [StoreDamaged]: callers must find out here, as some of the shared code reads errors as "nothing stored". */
    fun usable(): KeyValueStore { all(); return this }

    private fun all(): Map<String, Any> = values ?: throw StoreDamaged(file.fileName.toString(), damage ?: IOException("not loaded"))

    override fun contains(key: String) = all().containsKey(key)
    override fun getString(key: String, defValue: String?): String? = all()[key]?.let { it as String } ?: defValue
    override fun getInt(key: String, defValue: Int): Int = all()[key]?.let { it as Int } ?: defValue
    override fun getLong(key: String, defValue: Long): Long = all()[key]?.let { it as Long } ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = all()[key]?.let { it as Boolean } ?: defValue
    override fun edit(): KeyValueStore.Editor = Edit()

    /** Empties the store, a damaged one included: the way back when its file can't be read any more. */
    @Synchronized fun clear() { save(emptyMap()); damage = null }

    private inner class Edit : KeyValueStore.Editor {
        private val changes = LinkedHashMap<String, Any?>()
        override fun putString(key: String, value: String?) = also { changes[key] = value }
        override fun putInt(key: String, value: Int) = also { changes[key] = value }
        override fun putLong(key: String, value: Long) = also { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = also { changes[key] = value }
        override fun remove(key: String) = also { changes[key] = null }
        override fun apply() { commit() }
        override fun commit(): Boolean = synchronized(this@FileStore) {
            try {
                val next = LinkedHashMap(all())
                changes.forEach { (key, value) -> if (value == null) next.remove(key) else next[key] = value }
                if (next != values) save(next)
                true
            } catch (error: Exception) {
                NodeLog.e("FileStore", "${file.fileName} could not be saved", error)
                false
            }
        }
    }

    private fun save(next: Map<String, Any>) {
        val json = JsonObject()
        next.forEach { (key, value) ->
            json.add(key, JsonObject().apply {
                when (value) {
                    is String -> addProperty("string", value)
                    is Int -> addProperty("int", value)
                    is Long -> addProperty("long", value)
                    is Boolean -> addProperty("boolean", value)
                }
            })
        }
        PrivateFiles.write(file, JsonObject().apply { addProperty("version", 1); add("values", json) }.toString().toByteArray(), replace = true)
        values = next
    }

    private fun read(): Map<String, Any> {
        // notExists, not !exists: a folder that doesn't answer is not an empty store.
        if (Files.notExists(file)) return emptyMap()
        val json = JsonParser.parseString(String(Files.readAllBytes(file), Charsets.UTF_8)).asJsonObject
        require(json["version"]?.asInt == 1) { "unknown version" }
        return json.getAsJsonObject("values").entrySet().associate { (key, typed) ->
            val (type, value) = typed.asJsonObject.entrySet().single()
            value as JsonPrimitive
            key to when (type) {
                "string" -> value.asString
                "int" -> value.asInt
                "long" -> value.asLong
                "boolean" -> value.asBoolean
                else -> error("unknown type")
            }
        }
    }
}
