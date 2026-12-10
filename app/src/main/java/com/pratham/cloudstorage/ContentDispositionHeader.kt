package com.pratham.cloudstorage

/**
 * Builds and reads `Content-Disposition` download names (RFC 6266 / RFC 5987).
 *
 * The header carries an ASCII `filename` for old clients and a UTF-8 `filename*` with the exact name, so
 * folders and files with spaces, quotes or non-ASCII characters keep their names in browsers instead of
 * becoming `My_Photos.zip` or garbled text.
 */
object ContentDispositionHeader {
    private const val ATTR_CHARS = "!#$&+-.^_`|~"

    fun value(name: String, disposition: String = "attachment"): String {
        val safe = name.ifBlank { "download" }
        val fallback = buildString {
            safe.forEach { char -> append(if (char.code in 0x20..0x7E && char != '"' && char != '\\') char else '_') }
        }
        return "$disposition; filename=\"$fallback\"; filename*=UTF-8''${encode(safe)}"
    }

    /** The download name from a header, preferring `filename*`; directory parts are removed. */
    fun fileName(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val extended = Regex("""filename\*\s*=\s*([^']*)'[^']*'([^;\s]+)""", RegexOption.IGNORE_CASE).find(header)
        val name = extended?.let { match ->
            runCatching { decode(match.groupValues[2], match.groupValues[1].ifBlank { "UTF-8" }) }.getOrNull()
        } ?: Regex("""filename\s*=\s*"((?:[^"\\]|\\.)*)"""", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)
            ?.replace(Regex("""\\(.)"""), "$1")
        ?: Regex("""filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)?.trim()
        return name?.substringAfterLast('/')?.substringAfterLast('\\')?.trim()?.takeIf { it.isNotEmpty() && it != "." && it != ".." }
    }

    private fun encode(name: String): String = buildString {
        name.toByteArray(Charsets.UTF_8).forEach { byte ->
            val char = (byte.toInt() and 0xFF).toChar()
            if (char.isLetterOrDigit() && char.code < 0x80 || char in ATTR_CHARS) append(char)
            else append('%').append("%02X".format(byte.toInt() and 0xFF))
        }
    }

    private fun decode(value: String, charset: String): String {
        val bytes = java.io.ByteArrayOutputStream()
        var index = 0
        while (index < value.length) {
            val char = value[index]
            if (char == '%' && index + 2 < value.length) {
                bytes.write(value.substring(index + 1, index + 3).toInt(16)); index += 3
            } else { bytes.write(char.code); index++ }
        }
        return String(bytes.toByteArray(), java.nio.charset.Charset.forName(charset))
    }
}
