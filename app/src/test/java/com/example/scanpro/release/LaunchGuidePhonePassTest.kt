package com.example.scanpro.release

import android.Manifest
import com.example.scanpro.ui.firstRunPermissions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The launch guide's phone pass must expect what the app does, or the owner records false failures (play-5). */
class LaunchGuidePhonePassTest {
    private val steps = File("../docs/playstore-release/LAUNCH_GUIDE.md").readText()
        .substringAfter("## 4. Phone pass").substringBefore("\n## 5. ")
        .lines().filter { it.startsWith("- [ ] ") }

    private fun step(words: String) = steps.single { it.contains(words) }

    @Test
    fun `the first-run steps match the permissions the app asks for`() {
        assertEquals("the first run changed: update the phone pass", listOf(Manifest.permission.CAMERA), firstRunPermissions())
        assertTrue(step("The permission page asks for").contains("the camera only"))
        assertTrue(step("asks once about notifications").contains("Scan saved"))
        val checklist = File("../docs/release/PLAY_STORE_CHECKLIST.md").readText()
        assertFalse(checklist.contains("welcome page asks for nothing"))
    }

    @Test
    fun `translation and the location prompt are covered`() {
        assertTrue(step("Translate").contains("language pack"))
        assertTrue(step("Use my current location").contains("Deny"))
    }

    @Test
    fun `the steps are numbered in order`() {
        assertEquals(steps.indices.map { it + 1 }, steps.map { it.removePrefix("- [ ] ").substringBefore(":").toInt() })
    }
}
