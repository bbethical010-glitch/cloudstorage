package com.pratham.cloudstorage

/**
 * What the owner calls this phone or computer, for the people who may open it. Only its own screens set it, and only the
 * signed-in see it (`/api/storage`): it is not in the public status, the log or a report.
 */
object DeviceName {
    const val LIMIT = 40
    private const val KEY = "device_name"

    /** Null when nothing readable is left. For a name typed here and for one another device sent. */
    fun clean(text: String?): String? {
        if (text == null) return null
        val readable = StringBuilder()
        var at = 0
        while (at < text.length && at < 4 * LIMIT) {
            val point = text.codePointAt(at); at += Character.charCount(point)
            when (Character.getType(point).toByte()) {
                // Signs that turn the text around could make a name look like another.
                Character.CONTROL, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> readable.append(' ')
                Character.FORMAT -> if (point == JOINER) readable.appendCodePoint(point) // Holds some emoji together.
                else -> readable.appendCodePoint(point)
            }
        }
        val name = readable.toString().replace(Regex("\\s+"), " ").trim()
        // Not through the middle of an emoji.
        val end = if (name.length > LIMIT && Character.isHighSurrogate(name[LIMIT - 1])) LIMIT - 1 else LIMIT
        return name.take(end).trim().ifEmpty { null }
    }

    fun of(store: KeyValueStore): String? = clean(store.getString(KEY, null))
    /** False when it could not be kept. */
    fun set(store: KeyValueStore, name: String): Boolean = store.edit().putString(KEY, requireNotNull(clean(name))).commit()

    private const val JOINER = 0x200D
}
