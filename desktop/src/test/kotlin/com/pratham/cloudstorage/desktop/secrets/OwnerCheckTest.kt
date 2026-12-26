package com.pratham.cloudstorage.desktop.secrets

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The system's own calls, without the window that waits for a person. */
class OwnerCheckTest {
    private val os = System.getProperty("os.name").orEmpty()

    @Test fun `the system answers, and without a person it is a no`() {
        assumeTrue(os.startsWith("Mac") || os.startsWith("Windows"))
        val answer = OwnerCheckCheck.run()
        println("The system's answer: $answer") // Differs with the computer: a Mac without a password says something else.
        assertTrue(answer.startsWith("refused="))
    }

    /** Only on a computer for tests: it makes an account and takes it away again. */
    @Test fun `on Windows the right password of another account is not the owner`() {
        assumeTrue(os.startsWith("Windows") && System.getenv("ENABLIT_VHD_TEST") == "1")
        val name = "enablit-check"; val password = "aA1!" + UUID.randomUUID().toString().take(10)
        fun net(vararg words: String) = ProcessBuilder("net", "user", *words).redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() }
        assertEquals(0, net(name, password, "/add"))
        try {
            fun signIn(typed: String, who: String = "${System.getenv("COMPUTERNAME")}\\$name") = WindowsOwner.packed(who, typed).let { WindowsOwner.signIn(WindowsOwner.negotiate(), it, it.size().toInt()) }
            val right = signIn(password)
            assertEquals(0, right.problem, "as .\\name ${signIn(password, ".\\$name").problem}, as name ${signIn(password, name).problem}, package ${WindowsOwner.negotiate()}")
            assertNotNull(right.who); assertNotEquals(WindowsOwner.me(), right.who)
            assertEquals(WindowsOwner.LOGON_FAILURE, signIn("wrong $password").problem)
            WindowsOwner.packed(name, "").let { assertTrue(WindowsOwner.isEmpty(it, it.size().toInt())) }; WindowsOwner.packed(name, password).let { assertFalse(WindowsOwner.isEmpty(it, it.size().toInt())) }
        } finally { net(name, "/delete") }
    }
}
