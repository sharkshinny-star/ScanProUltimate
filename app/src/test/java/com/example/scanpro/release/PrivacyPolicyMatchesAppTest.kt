package com.example.scanpro.release

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The published privacy policy must not contradict what the app does (play-3). Plain file reads, no Android needed. */
class PrivacyPolicyMatchesAppTest {
    private val policy = File("../docs/privacy-policy/index.html").readText()
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    /** The text from the heading with [id] to the next heading. */
    private fun section(id: String): String {
        val start = policy.indexOf("<h2 id=\"$id\">")
        assertTrue("no section $id", start >= 0)
        return policy.substring(start).substringAfter("</h2>").substringBefore("<h2 ")
    }

    private fun assertSays(section: String, vararg words: String) {
        val text = section(section)
        words.forEach { assertTrue("section $section does not mention \"$it\"", text.contains(it, ignoreCase = true)) }
    }

    @Test
    fun `location is described as the app uses it`() {
        assertTrue("the location permission went: update the policy", manifest.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertFalse(policy.contains("does not ask for your location", ignoreCase = true))
        val row = section("permissions").lines().single { it.contains("<td>Location") }
        assertFalse(row.contains("does not store it"))
        assertTrue("a shared location code is kept in the QR history", row.contains("QR history"))
    }

    @Test
    fun `everything kept on the phone is listed`() {
        assertSays("collect", "signatures", "recent searches", "unfinished work")
        assertSays("storage", "saved signatures", "unfinished work in the tools")
    }

    @Test
    fun `reminders are listed`() {
        val row = section("permissions").lines().single { it.contains("<td>Notifications") }
        assertTrue(row.contains("date in a document") && row.contains("backup"))
        assertSays("notifications", "date in a document", "backup", "drink water")
    }

    @Test
    fun `the rating card and the background service are not promised to wait for the user`() {
        assertFalse(section("network").contains("if you choose, showing its in-app rating card"))
        assertFalse(policy.contains("only for tasks you start"))
        assertSays("permissions", "automatic backup")
    }

    @Test
    fun `the version at the top is the newest in the change log`() {
        val top = Regex("<strong>Version:</strong> ([0-9.]+)").find(policy)!!.groupValues[1]
        val newest = Regex("<li><strong>([0-9.]+),").find(section("changes"))!!.groupValues[1]
        assertTrue("top $top, change log $newest", top == newest)
    }
}
