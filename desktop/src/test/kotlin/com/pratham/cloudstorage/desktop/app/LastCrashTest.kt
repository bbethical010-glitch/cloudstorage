package com.pratham.cloudstorage.desktop.app

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ProblemKind
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How the last run ended: only what is proven is asked about, and only once. */
class LastCrashTest {
    @get:Rule val temporary = TemporaryFolder()
    private val folder by lazy { temporary.root.toPath().resolve("last-run") }
    private val left by lazy { temporary.newFolder("left") }
    private fun run(pid: Long = 4242) = LastCrash(folder, listOf(left.toPath()), pid)
    private val problem = AppProblem("Something went wrong", "CRASH NullPointerException", ProblemKind.CRASH, 5)

    @Test fun `a failure is asked about until the person was asked`() {
        run().run { assertNull(begin()); note(problem, "files"); end() }
        repeat(2) { run().run { begin()!!.let { assertEquals(listOf("CRASH NullPointerException", "files", 5L), listOf(it.code, it.screen, it.happenedAt)) }; end() } }
        run().run { begin(); forget(); end() }; assertNull(run().begin())
    }

    /** The battery ran out, the person logged out, an installer closed it: no sign of a failure, so no question. */
    @Test fun `ending without a goodbye alone is not a failure`() { run().run { begin(); keepLog(listOf("one")) }; assertNull(run(4243).begin()) }

    @Test fun `a second copy changes nothing`() {
        run().run { begin(); note(problem, "home") }
        run(4243).run { note(problem.copy(code = "OTHER"), "home"); keepLog(listOf("other")); forget(); end() }
        assertEquals("CRASH NullPointerException", run(4244).begin()!!.code)
    }

    /** Java's own proof, made by a program that really breaks down. Windows has no signal to break one with, so there it is written by hand. */
    @Test fun `when the whole program broke down, the next start knows, with the log from then`() {
        val windows = System.getProperty("os.name").startsWith("Windows")
        val program = if (windows) null else ProcessBuilder(File(System.getProperty("java.home"), "bin/java").path, "-cp", System.getProperty("java.class.path"), Waits::class.java.name)
            .directory(left).redirectErrorStream(true).start()
        val pid = program?.pid() ?: 4242
        try {
            program?.inputStream?.bufferedReader()?.let { while (true) if (checkNotNull(it.readLine()) { "The program ended too early" } == "waiting") break }
            val before = run(pid); assertNull(before.begin()); before.keepLog(listOf("the last thing", "counting"))
            if (program == null) File(left, "hs_err_pid$pid.log").writeText("#\n# Problematic frame:\n# C  [webrtc-java.dll+0x12]  x\n#\n")
            else { ProcessBuilder("kill", "-SEGV", "$pid").start().waitFor(); assertTrue(program.waitFor(60, TimeUnit.SECONDS)) }
            assertTrue(File(left, "hs_err_pid$pid.log").isFile)
        } finally { program?.destroyForcibly() }
        val found = run(4243).begin()!!
        assertEquals("Enablit closed unexpectedly", found.title); assertTrue(Regex("CRASH_NATIVE [\\w.\\-]+").matches(found.code), found.code); assertEquals(listOf("the last thing", "counting"), found.logBefore)
    }

    @Test fun `an old file of another program with the same number is not ours`() {
        File(left, "hs_err_pid4242.log").run { writeText("# C  [x.dll+0x1]"); setLastModified(1_000) }
        run().begin(); assertNull(run(4243).begin())
    }

    @Test fun `only the name of the broken part is taken`() {
        assertEquals("libwebrtc-java.dylib", LastCrash.partIn("#\n# Problematic frame:\n# C  [libwebrtc-java.dylib+0x1a2b3c]  func+0x10\n# Core dump at /Users/maya/core"))
        assertEquals("", LastCrash.partIn("# C  0x0000\n/Users/maya/[secret+0x1]"))
    }
}

/** A program to break. */
internal object Waits { @JvmStatic fun main(args: Array<String>) { println("waiting"); Thread.sleep(60_000) } }
