package com.pratham.cloudstorage

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Forgiving reads of a request's JSON, with the same defaults and conversions as Android's `org.json`, which the
 * routes used before they moved here: a missing or unusable value gives the default, and numbers read as text.
 */
class JsonBody private constructor(private val json: JsonObject) {
    fun optString(key: String, default: String = ""): String = when (val value = json[key]) {
        null -> default
        else -> if (value.isJsonPrimitive) value.asString else value.toString()
    }

    fun optInt(key: String, default: Int): Int {
        val value = json[key]?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive ?: return default
        return if (value.isBoolean) default else value.asString.toDoubleOrNull()?.toInt() ?: default
    }

    fun optBoolean(key: String, default: Boolean): Boolean =
        when (json[key]?.takeIf { it.isJsonPrimitive }?.asString?.lowercase(java.util.Locale.ROOT)) {
            "true" -> true
            "false" -> false
            else -> default
        }

    /** The array at [key], empty when it is missing or something else. */
    fun items(key: String): List<JsonBody> = objects(json[key]?.takeIf { it.isJsonArray }?.asJsonArray ?: JsonArray())

    companion object {
        /** Throws when [text] isn't a JSON object. */
        fun parse(text: String): JsonBody = of(JsonParser.parseString(text))
        /** Throws when [text] isn't a JSON array of objects. */
        fun parseItems(text: String): List<JsonBody> = objects(JsonParser.parseString(text).asJsonArray)
        private fun of(element: JsonElement): JsonBody {
            require(element.isJsonObject) { "Expected a JSON object" }
            return JsonBody(element.asJsonObject)
        }
        private fun objects(array: JsonArray) = array.map(::of)
    }
}
