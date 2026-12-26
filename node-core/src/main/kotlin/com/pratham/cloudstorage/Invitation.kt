package com.pratham.cloudstorage

/**
 * The message that brings someone to another device's files. The app reads the link and the name out of it, so all of it
 * can be pasted, also with what a messenger puts around it. The password is never in it: whoever sees the message alone
 * can't open anything.
 */
object Invitation {
    /** [name] is who the person signs in as, [from] whose device it is. */
    data class Read(val link: String, val name: String?, val from: String?)

    fun write(from: String?, link: String, name: String): String {
        val who = from?.let(::plain)?.takeIf { it.isNotEmpty() }
        return """
            ${who ?: "Someone"} $INVITES

            In the Enablit app: on Home, choose “Connect to a device” and paste this whole message. Then type the password you were told.
            Without the app: open the link in a browser and sign in.

            Link: $link
            Name: ${plain(name)}
        """.trimIndent()
    }

    /** What a pasted text leads to: an invitation, or a link by itself in any form Enablit shows one. Null when there is none. */
    fun read(pasted: String): Read? {
        val text = pasted.take(MOST).trim()
        val link = LINK.find(text)?.value?.let(::toDevice) ?: text.takeIf { nodeIdFromUserInput(it) != null } ?: return null
        if (!text.contains(INVITES)) return Read(link, null, null)
        // The name comes last, as some fields make one line of the message.
        val name = NAME.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 64 }
        val from = text.substringBefore(INVITES).lines().last().substringAfterLast(": ").trim(' ', '>', '*', '_', '\t').takeIf { it.isNotEmpty() && it.length <= 64 && it != "Someone" }
        return Read(link, name, from)
    }

    /** The address in a browser and the older invitation links lead to the same device as its own link. */
    private fun toDevice(found: String): String? = PAGE.find(found)?.let { "${it.groupValues[1]}/node/${it.groupValues[2]}" } ?: found.trimEnd('.', ',', ')', '>', '*').takeIf { nodeIdFromUserInput(it) != null }
    private fun plain(name: String) = name.filterNot { it.isISOControl() }.trim().take(64)

    /** As much of a text as is looked at. */
    const val MOST = 4_000
    private const val INVITES = "invites you to open files with Enablit."
    private val LINK = Regex("(?:https?|easystoragecloud)://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val PAGE = Regex("^(https?://[^/?#]+)/(?:#/)?(?:node|console)/([A-Fa-f0-9]{64})(?![A-Fa-f0-9])", RegexOption.IGNORE_CASE)
    private val NAME = Regex("Name: ([^\\r\\n]+)")
}
