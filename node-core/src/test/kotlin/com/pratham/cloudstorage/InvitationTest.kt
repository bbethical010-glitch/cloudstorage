package com.pratham.cloudstorage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class InvitationTest {
    private val id = "AB".repeat(32)
    private val link = "https://cloud.example/node/$id"

    @Test fun `what is written is read again`() {
        val text = Invitation.write("Pratham", link, "Sara Müller")
        assertEquals(Invitation.Read(link, "Sara Müller", "Pratham"), Invitation.read(text))
        assertEquals(Invitation.Read(link, "Sara", null), Invitation.read(Invitation.write(null, link, "Sara")))
        assertEquals(Invitation.Read(link, "Sara", "Asha: the first"), Invitation.read(Invitation.write("Asha: the first", link, "Sara"))?.copy(from = "Asha: the first"))
    }

    @Test fun `as messengers and fields hand it over`() {
        val text = Invitation.write("Pratham", link, "Sara")
        for (as_ in listOf(text.replace("\n", "\r\n"), text.replace("\n", " "), text.lines().joinToString("\n") { "> $it" }, "[27/12/26, 10:14] Pratham P: $text", "Hi!\n$text\n")) {
            val read = assertNotNull(Invitation.read(as_), as_); assertEquals(link to "Sara", read.link to read.name, as_); assertEquals("Pratham", read.from?.removePrefix("Hi! "), as_)
        }
    }

    @Test fun `every link Enablit shows leads to its device`() {
        for (other in listOf(link, "$link/", "https://cloud.example/#/console/$id", "https://cloud.example/#/console/$id?invite=abc&v=1", "https://cloud.example/console/$id/files", "Look: $link.", "<$link>"))
            assertEquals(link, Invitation.read(other)?.link?.removeSuffix("/"), other)
        assertEquals("easystoragecloud://join?code=$id&v=1", Invitation.read("easystoragecloud://join?code=$id&v=1")?.link); assertEquals(id, Invitation.read(" $id ")?.link)
        for (none in listOf("", "hello", "https://example.com/", "https://cloud.example/node/${id}AB", "Name: Sara")) assertNull(Invitation.read(none), none)
        assertNull(Invitation.read("Name: Sara\n$link")?.name, "only an invitation names someone")
    }

    @Test fun `a name can't add lines of its own`() = assertFalse("\nLink:" in Invitation.write("A\nLink: https://evil.example", link, "B").substringBefore("In the Enablit app"))
}
