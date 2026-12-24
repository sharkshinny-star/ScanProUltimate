package com.example.scanpro.release

import org.junit.Assert.assertEquals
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
    fun `the foreground service form names scan saves and the automatic backup and promises no Cancel button`() {
        // play-6: both run in the foreground without a Cancel button (OperationForegroundService.workerForeground).
        val guide = File("../docs/playstore-release/LAUNCH_GUIDE.md").readText()
            .substringAfter("### Foreground service (data sync)").substringAfter("```text").substringBefore("```").trim()
        val declarations = File("../docs/playstore-release/PLAYSTORE_DECLARATIONS.md").readText()
            .substringAfter("## 5. Foreground service").substringAfter("**Description:** \"").substringBefore("\"")
            .replace(Regex("\\s+"), " ")
        assertEquals("the two copies of the description differ", guide, declarations)
        listOf("saving or importing scanned pages", "automatic backup, if the user has switched that on")
            .forEach { assertTrue("the description does not mention \"$it\"", guide.contains(it)) }
        assertFalse(guide.contains("Cancel button"))
        val checklist = File("../docs/release/PLAY_STORE_CHECKLIST.md").readText().lines()
            .single { it.contains("**Foreground service declaration") }
        assertFalse(checklist.contains("Cancel button"))
        assertTrue("the checklist must point to the one text", checklist.contains("LAUNCH_GUIDE.md"))
    }

    @Test
    fun `the older checklist and declarations do not contradict the launch guide`() {
        // play-7: LAUNCH_GUIDE.md section 5 holds the answers to enter; these two files kept superseded ones.
        val checklist = File("../docs/release/PLAY_STORE_CHECKLIST.md").readText()
        val declarations = File("../docs/playstore-release/PLAYSTORE_DECLARATIONS.md").readText()
        listOf(checklist, declarations).forEach {
            assertTrue("no pointer to the answers", it.substringBefore("\n## ").contains("LAUNCH_GUIDE.md` section 5"))
        }
        listOf("Diagnostics**", "Other app performance data**", "**Device or other IDs**").forEach { name ->
            val row = checklist.lines().single { it.startsWith("|") && it.contains(name) }
            assertTrue(row, row.contains("Collected and shared"))
        }
        val permissions = checklist.lines().single { it.contains("`MANAGE_EXTERNAL_STORAGE` stripped for Play") }
        Regex("<uses-permission\\s+android:name=\"android\\.permission\\.(\\w+)\"").findAll(manifest)
            .forEach { assertTrue("${it.groupValues[1]} is missing", permissions.contains("`${it.groupValues[1]}`")) }
        val policyLine = checklist.lines().single { it.contains("`docs/privacy-policy/index.html` completed") }
        assertEquals("ticked only without gaps", !policy.contains("[OWNER TO CONFIRM"), policyLine.startsWith("- [x]"))
        assertFalse(declarations.contains("Not hosted yet"))
    }

    @Test
    fun `the version at the top is the newest in the change log`() {
        val top = Regex("<strong>Version:</strong> ([0-9.]+)").find(policy)!!.groupValues[1]
        val newest = Regex("<li><strong>([0-9.]+),").find(section("changes"))!!.groupValues[1]
        assertTrue("top $top, change log $newest", top == newest)
    }
}
