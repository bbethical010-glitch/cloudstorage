package com.pratham.cloudstorage

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An early `return@Column` (or Row, Box…) out of an inline Compose layout lambda is mis-tracked by this project's
 * Compose compiler: the Activity tab's empty list crashed the whole app with "Index -5 out of bounds" in SlotTable.
 * Use if/else instead. This scans the app sources so the pattern cannot come back unnoticed.
 */
class ComposeEarlyReturnGuardTest {
    private val pattern = Regex("""return@(Column|Row|Box|BoxWithConstraints|LazyColumn|LazyRow|Card|GCard|Surface|Scaffold|FlowRow|item|items)\b""")

    @Test
    fun noEarlyReturnsOutOfComposeLayoutLambdas() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val hits = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { i, line -> if (pattern.containsMatchIn(line.substringBefore("//")) && !line.trimStart().startsWith("*")) "${file.path}:${i + 1}: ${line.trim()}" else null }
        }.toList()
        assertTrue("Early return out of a Compose layout lambda (use if/else):\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
