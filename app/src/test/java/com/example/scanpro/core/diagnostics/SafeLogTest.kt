package com.example.scanpro.core.diagnostics

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F400: warnings kept in release builds never carry a file path, a file name or an exception message. */
class SafeLogTest {

    @Test
    fun summaryNamesTheExceptionClassesButNotTheirMessages() {
        val error = IOException("copy failed", FileNotFoundException("/data/user/0/app/files/Tax return 2026/page_001.jpg"))
        val text = SafeLog.withSummary("Failed decoding a page photo", error)
        assertEquals("Failed decoding a page photo (IOException <- FileNotFoundException)", text)
        assertFalse(text.contains("Tax return"))
        assertFalse(text.contains("page_001"))
    }

    @Test
    fun noErrorLeavesTheMessageAlone() {
        assertEquals("Nothing to add", SafeLog.withSummary("Nothing to add", null))
    }

    @Test
    fun aCauseLoopStops() {
        val a = IllegalStateException("a")
        val b = IllegalArgumentException("b", a)
        a.initCause(b)
        assertTrue(SafeLog.summary(a).split(" <- ").size <= 5)
    }

    /** Release keeps Log.w and Log.e; none of them may interpolate a path, a file name or an exception's message. */
    @Test
    fun releaseLogsInterpolateNoPathsNamesOrMessages() {
        val root = File("src/main/java").takeIf { it.isDirectory } ?: File("app/src/main/java")
        val call = Regex("""Log\.[we]\(([^\n]*)""")
        val leak = Regex("""\$\{?(path|candidates|file\.name|file\.path|[a-zA-Z]+\.absolutePath|uri|[a-zA-Z]+\.message)\b(?!\.size)""")
        val offenders = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                val args = call.find(line)?.groupValues?.get(1) ?: return@mapIndexedNotNull null
                if (leak.containsMatchIn(args)) "${file.name}:${index + 1}" else null
            }
        }.toList()
        assertTrue("Release logs print paths or messages: $offenders", offenders.isEmpty())
    }
}
