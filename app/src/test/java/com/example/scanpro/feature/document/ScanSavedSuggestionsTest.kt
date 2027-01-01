package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.work.DateReminders
import java.io.File
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W4-D and W8-D on the "scan saved" sheet: up to three name chips under the Name field (one tap applies; a typed name is
 * never replaced) and the "Remind me" chips for a due date in the text (nothing is queued until a tap). Rendered at
 * 360 x 640 dp, at 100 % and 200 % text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ScanSavedSuggestionsTest {
    @Suppress("DEPRECATION")
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val today = CalendarDate(2026, 12, 17)
    private val utc = TimeZone.getTimeZone("UTC")
    private val nowMs = today.atHourMillis(10, utc)

    private val receipt = "BLUE BOTTLE COFFEE\nLatte 4.50\nCroissant 3.20\nSubtotal 7.70\nTax 0.67\nTotal $8.37\nThank you\n12/12/2026"
    private val receiptWithReturn = "$receipt\nReturn by 15/01/2027"

    private class FakeReminders(var notify: Boolean = true, var canAsk: Boolean = false) : ReminderActions {
        val scheduled = mutableListOf<Triple<String, CalendarDate, Int>>()
        val cancelled = mutableListOf<Pair<String, Int>>()
        var nowMs = 0L
        override fun slots(due: CalendarDate) = DateReminders.slots(due, nowMs, TimeZone.getTimeZone("UTC"))
        override fun canNotify() = notify
        override fun canAskPermission() = canAsk
        override fun schedule(documentId: String, due: CalendarDate, lead: Int): Boolean { scheduled += Triple(documentId, due, lead); return true }
        override fun cancel(documentId: String, lead: Int) { cancelled += documentId to lead }
    }

    private val fake = FakeReminders().also { it.nowMs = nowMs }
    private val renamed = mutableListOf<String>()
    private var dismissed = 0
    private var doc by mutableStateOf(document("", "Scan 1"))

    private fun document(text: String, title: String = "Receipt Blue Bottle Coffee") = ScanDocument(
        id = "d1", title = title, createdAt = 0L, updatedAt = 0L, pdfPath = "",
        pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = text)), sizeBytes = 182_000L
    )

    private fun show(text: String, title: String = "Receipt Blue Bottle Coffee") {
        doc = document(text, title)
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ScanSavedSheet(
                    document = doc, busy = false, onRename = { renamed += it }, onSharePdf = {}, onShareJpg = {},
                    onSaveToDevice = {}, onSaveToDrive = {}, onPrint = {}, onDismiss = { dismissed++ },
                    onCopy = {}, today = today, reminderActions = fake
                )
            }
        }
        compose.waitForIdle()
    }

    private fun nameText() = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.EditableText)?.text
        ?: compose.onNodeWithTag(SCAN_SAVED_RENAME_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

    /** The names are worked out on another thread, which the rule's idling does not wait for. */
    private fun awaitChips() = compose.waitUntil(10_000) { chipTexts().isNotEmpty() }

    private fun chipTexts() = (0 until MAX_NAME_SUGGESTIONS).mapNotNull { i ->
        compose.onAllNodesWithTag(scanSavedNameChipTag(i)).fetchSemanticsNodes().firstOrNull()
            ?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // ---- W4-D ----------------------------------------------------------------------------------------------------------

    @Test
    fun `up to three name chips sit under the name field and one tap applies the name`() {
        show(receipt)
        awaitChips()
        val chips = chipTexts()
        assertEquals("Receipt · Blue Bottle Coffee · 12 Dec", chips.first())
        assertTrue("at most three: $chips", chips.size in 1..3)
        compose.onNodeWithTag(scanSavedNameChipTag(0)).performClick()
        compose.waitForIdle()
        assertEquals("Receipt · Blue Bottle Coffee · 12 Dec", nameText())
        assertTrue("the applied name is no longer offered", "Receipt · Blue Bottle Coffee · 12 Dec" !in chipTexts())
        compose.onNodeWithTag(SCAN_SAVED_DONE_TAG).performClick()
        assertEquals(listOf("Receipt · Blue Bottle Coffee · 12 Dec"), renamed)
        assertEquals(1, dismissed)
    }

    @Test
    fun `another chip can be picked after the first`() {
        show(receipt)
        awaitChips()
        compose.onNodeWithTag(scanSavedNameChipTag(0)).performClick()
        compose.waitForIdle()
        val second = chipTexts().first()
        compose.onNodeWithTag(scanSavedNameChipTag(0)).performClick()
        compose.waitForIdle()
        assertEquals(second, nameText())
    }

    @Test
    fun `a name the user typed is never replaced and the chips go away`() {
        show(receipt)
        compose.onNodeWithTag(SCAN_SAVED_RENAME_TAG).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Coffee with Asha")
        compose.waitForIdle()
        compose.onAllNodesWithTag(SCAN_SAVED_NAMES_TAG).assertCountEquals(0)
        assertEquals("Coffee with Asha", nameText())
        compose.onNodeWithTag(SCAN_SAVED_DONE_TAG).performClick()
        assertEquals(listOf("Coffee with Asha"), renamed)
    }

    @Test
    fun `no chips until the text arrives, then they appear`() {
        show("")
        compose.onAllNodesWithTag(SCAN_SAVED_NAMES_TAG).assertCountEquals(0)
        doc = document(receipt, "Scan 1")
        // The names are worked out off the main thread (Dispatchers.Default), which waitForIdle does not wait for.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag(SCAN_SAVED_NAMES_TAG).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithTag(SCAN_SAVED_NAMES_TAG).assertCountEquals(1)
        assertTrue(chipTexts().isNotEmpty())
    }

    @Test
    fun `a suggestion equal to the current name is not offered`() {
        show(receipt, title = "Receipt · Blue Bottle Coffee · 12 Dec")
        assertTrue("Receipt · Blue Bottle Coffee · 12 Dec" !in chipTexts())
    }

    private fun checkChipsStayInsideTheSheet() {
        show(receiptWithReturn.replace("BLUE BOTTLE COFFEE", "THE VERY LONG NAMED BLUE BOTTLE COFFEE AND TEA ROASTERS"))
        val density = compose.density.density
        val field = compose.onNodeWithTag(SCAN_SAVED_SHARE_TAG).fetchSemanticsNode().boundsInRoot
        // The rows are as wide as the sheet's content and no wider, and one chip tall (a 48 dp touch target), however long the names.
        for (tag in listOf(SCAN_SAVED_NAMES_TAG, SCAN_SAVED_REMIND_TAG)) {
            // Scrolled to first: with the two-line name field and the larger header, a row can start below the fold at 200 %.
            compose.onNodeWithTag(tag).performScrollTo()
            compose.waitForIdle()
            val row = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag stays within the sheet's content: $row vs $field", row.left >= field.left - 1f && row.right <= field.right + 1f)
            assertTrue("$tag is one chip tall, not stretched: ${row.height / density} dp", row.height <= 64f * density)
        }
        var seen = 0
        val tags = (0 until MAX_NAME_SUGGESTIONS).map(::scanSavedNameChipTag) + listOf(scanSavedRemindChipTag(0), scanSavedRemindChipTag(1))
        for (tag in tags) {
            val b = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: continue
            seen++
            assertTrue("$tag is at most ${MAX_CHIP_WIDTH.value} dp wide: ${b.width / density}", b.width <= MAX_CHIP_WIDTH.value * density + 1f)
            assertTrue("$tag is one line tall: ${b.height / density} dp", b.height <= 56f * density)
        }
        assertTrue("saw the chips", seen >= 3)
    }

    @Test fun `chips stay inside the sheet`() = checkChipsStayInsideTheSheet()

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 2.0f)
    fun `chips stay inside the sheet at double text`() = checkChipsStayInsideTheSheet()

    // ---- W8-D ----------------------------------------------------------------------------------------------------------

    private fun remindChip(lead: Int) = compose.onNodeWithTag(scanSavedRemindChipTag(lead)).performScrollTo()

    @Test
    fun `a due date ahead offers the day and the day before, and nothing is queued until a tap`() {
        show(receiptWithReturn)
        compose.onNodeWithText(app.getString(R.string.r4_remind_on, "15 Jan 2027")).assertExistsOnScreen()
        compose.onNodeWithText(app.getString(R.string.r4_remind_day_before, "14 Jan 2027")).assertExistsOnScreen()
        assertEquals(emptyList<Any>(), fake.scheduled)
        capture("r4_scan_saved_chips")
    }

    @Test
    fun `tapping Remind me queues it, shows it as set, and a second tap cancels`() {
        show(receiptWithReturn)
        remindChip(0).performClick()
        compose.waitForIdle()
        assertEquals(listOf(Triple("d1", CalendarDate(2027, 1, 15), 0)), fake.scheduled)
        compose.onNodeWithText(app.getString(R.string.r4_remind_set, "15 Jan 2027")).assertExistsOnScreen()
        remindChip(0).performClick()
        compose.waitForIdle()
        assertEquals(listOf("d1" to 0), fake.cancelled)
        compose.onNodeWithText(app.getString(R.string.r4_remind_on, "15 Jan 2027")).assertExistsOnScreen()
        remindChip(1).performClick()
        compose.waitForIdle()
        assertEquals(1, fake.scheduled.last().third)
    }

    @Test
    fun `with notifications off nothing is queued and a line says why`() {
        fake.notify = false
        show(receiptWithReturn)
        remindChip(0).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<Any>(), fake.scheduled)
        compose.onNodeWithTag(SCAN_SAVED_REMIND_OFF_TAG).performScrollTo().assertExistsOnScreen()
        compose.onNodeWithText(app.getString(R.string.r4_remind_notifications_off)).assertExistsOnScreen()
        capture("r4_scan_saved_notifications_off")
    }

    @Test
    fun `asking for the notification permission does not queue anything by itself`() {
        fake.notify = false
        fake.canAsk = true
        show(receiptWithReturn)
        remindChip(0).performClick()
        compose.waitForIdle()
        assertEquals(emptyList<Any>(), fake.scheduled)
    }

    @Test
    fun `no chips for a past date, a date without a due word, or no text`() {
        show("Shop\nTotal \$3.00\nDue by 12/12/2026\nOpen on 20/12/2026")
        compose.onAllNodesWithTag(SCAN_SAVED_REMIND_TAG).assertCountEquals(0)
        doc = document("", "Scan 1")
        compose.waitForIdle()
        compose.onAllNodesWithTag(SCAN_SAVED_REMIND_TAG).assertCountEquals(0)
    }

    @Test
    fun `due tomorrow after 09-00 offers only the day itself`() {
        show("Rent\nDue by 18/12/2026")
        compose.onAllNodesWithTag(scanSavedRemindChipTag(0)).assertCountEquals(1)
        compose.onAllNodesWithTag(scanSavedRemindChipTag(1)).assertCountEquals(0)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsOnScreen() = assertExists()
