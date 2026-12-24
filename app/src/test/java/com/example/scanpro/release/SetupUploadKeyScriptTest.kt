package com.example.scanpro.release

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** `scripts/setup-upload-key.sh` must pick a keytool that runs, not macOS's stub, before it asks for anything. */
class SetupUploadKeyScriptTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val script = listOf("../scripts/setup-upload-key.sh", "scripts/setup-upload-key.sh").map(::File).first { it.isFile }

    @Before
    fun needsBash() = assumeTrue(File("/bin/bash").canExecute())

    /** Runs the script in a temporary home folder, with a keytool that always fails first on the PATH. */
    private fun run(home: File, javaHome: String?): Pair<Int, String> {
        val stub = File(folder.newFolder("bin"), "keytool")
        stub.writeText("#!/bin/sh\nexit 1\n")
        stub.setExecutable(true)
        val answers = folder.newFile("answers").apply { writeText("Test Owner\ntest-password-1\ntest-password-1\n") }
        val process = ProcessBuilder("/bin/bash", script.absolutePath).redirectErrorStream(true).redirectInput(answers)
        process.environment().apply {
            put("HOME", home.path)
            put("PATH", stub.parent + File.pathSeparator + System.getenv("PATH"))
            remove("GRADLE_USER_HOME")
            if (javaHome == null) remove("JAVA_HOME") else put("JAVA_HOME", javaHome)
        }
        val started = process.start()
        val output = started.inputStream.bufferedReader().readText()
        return started.waitFor() to output
    }

    @Test
    fun `a keytool that does not run is refused before asking for a name or password`() {
        // On a Mac with Android Studio the script rightly finds its keytool instead.
        assumeTrue(File("/Applications").list().orEmpty().none { it.startsWith("Android Studio") })
        val home = folder.newFolder("home")

        val (exit, output) = run(home, javaHome = null)

        assertNotEquals(output, 0, exit)
        assertTrue(output, "keytool not found" in output)
        assertFalse(output, "This makes a NEW upload key" in output)
        assertEquals(output, 0, home.list().orEmpty().size)
    }

    @Test
    fun `a working JDK makes the key and saves the four signing values`() {
        val javaHome = System.getProperty("java.home")
        assumeTrue(File(javaHome, "bin/keytool").canExecute())
        val home = folder.newFolder("home")

        val (exit, output) = run(home, javaHome)

        assertEquals(output, 0, exit)
        assertTrue(output, File(home, "scanpro-keys/scanpro-upload.jks").length() > 0)
        val names = File(home, ".gradle/gradle.properties").readLines().map { it.substringBefore('=') }
        assertEquals(
            listOf("SCANPRO_KEYSTORE", "SCANPRO_KEYSTORE_PASSWORD", "SCANPRO_KEY_ALIAS", "SCANPRO_KEY_PASSWORD"),
            names,
        )
        assertFalse(output, "test-password-1" in output)
    }
}
