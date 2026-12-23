package com.pratham.cloudstorage

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** This module runs on phones, Macs and PCs, so nothing in it may touch Android, not even by a full name in code. */
class NodeCoreBoundaryTest {
    private val android = Regex("\\b(android|androidx|dalvik|com\\.google\\.android|com\\.google\\.firebase)\\.[a-zA-Z]")

    private fun code(text: String) = text
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)) { "\n".repeat(it.value.count { c -> c == '\n' }) }
        .lines().map { line -> if (line.trimStart().startsWith("//")) "" else line }

    @Test fun nothingHereUsesAndroid() {
        val files = File("src/main").walkTopDown().filter { it.extension in setOf("kt", "java") }.toList()
        assertTrue(files.size > 40, "Expected the node sources, found ${files.size} files")
        val found = files.flatMap { file ->
            code(file.readText()).mapIndexedNotNull { i, line -> if (android.containsMatchIn(line)) "${file.name}:${i + 1} ${line.trim()}" else null }
        }
        assertEquals(emptyList(), found)
    }

    /** `remoteHost` asks the name service who is calling and holds up the server until it answers, or doesn't (12-24). */
    @Test fun nobodyLooksUpTheNameOfACaller() {
        val found = listOf(File("src/main"), File("../relay/src/main/kotlin")).flatMap { it.walkTopDown().filter { file -> file.extension == "kt" }.toList() }.also { assertTrue(it.size > 40) }
            .flatMap { file -> code(file.readText()).mapIndexedNotNull { i, line -> if (Regex("\\b(remoteHost|canonicalHostName)\\b").containsMatchIn(line)) "${file.name}:${i + 1} ${line.trim()}" else null } }
        assertEquals(emptyList(), found, "Use remoteAddress")
    }

    @Test fun theCheckSeesImportsAndFullNames() {
        assertTrue(code("import android.net.Uri").any(android::containsMatchIn))
        assertTrue(code("val t = android.os.SystemClock.elapsedRealtime()").any(android::containsMatchIn))
        assertTrue(code("/* android.net.Uri */\n// android.util.Log").none(android::containsMatchIn))
    }
}
