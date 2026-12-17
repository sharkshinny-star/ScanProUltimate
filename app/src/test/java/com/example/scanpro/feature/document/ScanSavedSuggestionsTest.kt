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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.intelligence.CalendarDate
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W4-D on the "scan saved" sheet: up to three name chips under the Name field (one tap applies; a typed name is
 * never replaced). Rendered at 360 x 640 dp, at 100 % and 200 % text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ScanSavedSuggestionsTest {
    @Suppress("DEPRECATION")
    @get:Rule val compose = createComposeRule()

    private val today = CalendarDate(2026, 12, 17)

    private val receipt = "BLUE BOTTLE COFFEE\nLatte 4.50\nCroissant 3.20\nSubtotal 7.70\nTax 0.67\nTotal $8.37\nThank you\n12/12/2026"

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
                    onCopy = {}, today = today
                )
            }
        }
        compose.waitForIdle()
    }

    private fun nameText() = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text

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
        compose.onNodeWithTag(SCAN_SAVED_NAME_TAG).performClick()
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
        compose.waitForIdle()
        compose.onAllNodesWithTag(SCAN_SAVED_NAMES_TAG).assertCountEquals(1)
        assertTrue(chipTexts().isNotEmpty())
    }

    @Test
    fun `a suggestion equal to the current name is not offered`() {
        show(receipt, title = "Receipt · Blue Bottle Coffee · 12 Dec")
        assertTrue("Receipt · Blue Bottle Coffee · 12 Dec" !in chipTexts())
    }

    private fun checkChipsStayInsideTheSheet() {
        show(receipt.replace("BLUE BOTTLE COFFEE", "THE VERY LONG NAMED BLUE BOTTLE COFFEE AND TEA ROASTERS"))
        val density = compose.density.density
        val field = compose.onNodeWithTag(SCAN_SAVED_NAME_TAG).fetchSemanticsNode().boundsInRoot
        // The row is as wide as the sheet's content and no wider, and one chip tall (a 48 dp touch target), however long the names.
        val row = compose.onNodeWithTag(SCAN_SAVED_NAMES_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("the row stays within the name field's edges: $row vs $field", row.left >= field.left - 1f && row.right <= field.right + 1f)
        assertTrue("the row is one chip tall, not stretched: ${row.height / density} dp", row.height <= 64f * density)
        var seen = 0
        for (tag in (0 until MAX_NAME_SUGGESTIONS).map(::scanSavedNameChipTag)) {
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
}
