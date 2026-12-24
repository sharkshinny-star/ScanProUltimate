package com.example.scanpro.release

import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** `scripts/ci/size-report.sh` only reports sizes (R161): a large APK must not fail the release job. */
class SizeReportScriptTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val script = listOf("../scripts/ci/size-report.sh", "scripts/ci/size-report.sh").map(::File).first { it.isFile }

    @Before
    fun needsBash() = assumeTrue(File("/bin/bash").canExecute())

    /** An empty (sparse) file of [mb] megabytes. */
    private fun file(dir: File, name: String, mb: Long) =
        RandomAccessFile(File(dir, name), "rw").use { it.setLength(mb * 1024 * 1024) }

    private fun run(apks: File, bundles: File): Pair<Int, String> {
        val process = ProcessBuilder("/bin/bash", script.absolutePath, apks.path, bundles.path)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        return process.waitFor() to output
    }

    @Test
    fun `an arm64 APK over 40 MB is listed and does not fail the job`() {
        val apks = folder.newFolder("apk")
        val bundles = folder.newFolder("bundle")
        file(apks, "app-arm64-v8a-release.apk", 50)
        file(bundles, "app-release.aab", 2)

        val (exit, output) = run(apks, bundles)

        assertEquals(output, 0, exit)
        assertTrue(output, "| app-release.aab | 2.0 |" in output)
        assertTrue(output, "| app-arm64-v8a-release.apk | 50.0 |" in output)
        assertTrue(output, "arm64 APK: 50.0 MB" in output)
    }

    @Test
    fun `a build without an arm64 APK still fails`() {
        val apks = folder.newFolder("apk")
        val bundles = folder.newFolder("bundle")
        file(bundles, "app-release.aab", 2)

        assertNotEquals(0, run(apks, bundles).first)
    }
}
