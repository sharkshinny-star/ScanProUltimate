package com.example.scanpro.feature.document

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * U4 / U5: the Scan saved sheet's Name field selects the old name when first focused and has a 48 dp clear button
 * inside it; Done is tonal so Share as PDF is the one main action. Rendered at 360 x 640 dp, at 100 % and 200 % text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi", application = Application::class)
class ScanSavedSheetNameFieldTest {
    @get:Rule val compose = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val renamed = mutableListOf<String>()
    private var tonalColour = Color.Unspecified

    private fun show(title: String = "Receipt Blue Bottle Coffee 2026-12-17") {
        val doc = ScanDocument(
            id = "d1", title = title, createdAt = 0L, updatedAt = 0L, pdfPath = "",
            pages = listOf(ScanPage("p1", "d1", 0, "", "", ocrText = "")), sizeBytes = 182_000L
        )
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                tonalColour = MaterialTheme.colorScheme.secondaryContainer
                ScanSavedSheet(
                    document = doc, busy = false, onRename = { renamed += it }, onSharePdf = {}, onShareJpg = {},
                    onSaveToDevice = {}, onSaveToDrive = {}, onPrint = {}, onDismiss = {}
                )
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val bitmap = compose.onAllNodes(isDialog()).onFirst().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun px(dp: Float) = with(Density(compose.density.density)) { dp.dp.toPx() }

    private fun selection() = compose.onNodeWithTag(SCAN_SAVED_NAME_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange)

    /** The name in the header is a button (F904); it opens the field, focused. */
    private fun openName() {
        compose.onNodeWithTag(SCAN_SAVED_RENAME_TAG).performClick()
        compose.waitForIdle()
    }

    private fun checkSelectsOldNameOnFirstFocus() {
        val title = "Receipt Blue Bottle Coffee 2026-12-17"
        show(title)
        openName()
        compose.waitForIdle()
        assertEquals("the whole old name is selected", TextRange(0, title.length), selection())
    }

    @Test fun theOldNameIsSelectedWhenTheFieldIsFirstFocused() = checkSelectsOldNameOnFirstFocus()

    @Test @Config(fontScale = 2.0f) fun theOldNameIsSelectedAtDoubleTextToo() = checkSelectsOldNameOnFirstFocus()

    @Test fun typingReplacesTheSelectedName() {
        show("Scan 1")
        openName()
        compose.onNode(hasSetTextAction()).performTextInput("Lease")
        compose.waitForIdle()
        val typed = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
        assertEquals("Lease", typed)
    }

    @Test fun anySecondTapPlacesTheCaretAsUsual() {
        show("Scan 1")
        openName()
        compose.waitForIdle()
        compose.onNodeWithTag(SCAN_SAVED_NAME_TAG).performClick()
        compose.waitForIdle()
        val range = selection()
        assertTrue("the second tap no longer selects everything: $range", range == null || range.collapsed)
    }

    private fun checkClearButton() {
        show("Receipt Blue Bottle Coffee 2026-12-17")
        openName()
        compose.onNodeWithTag(SCAN_SAVED_NAME_TAG).performScrollTo()
        val field = compose.onNodeWithTag(SCAN_SAVED_NAME_TAG).fetchSemanticsNode().boundsInRoot
        val clear = compose.onNodeWithTag(SCAN_SAVED_NAME_CLEAR_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals("48 dp wide", px(48f), clear.width, 1.5f)
        assertEquals("48 dp tall", px(48f), clear.height, 1.5f)
        val inside = Rect(field.left, field.top, field.right, field.bottom)
        assertTrue("the clear button $clear is inside the field $inside", clear.left >= inside.left && clear.right <= inside.right && clear.top >= inside.top && clear.bottom <= inside.bottom)
        compose.onNodeWithTag(SCAN_SAVED_NAME_CLEAR_TAG).performClick()
        compose.waitForIdle()
        val text = compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
        assertEquals("one tap empties the name", "", text)
        compose.onAllNodesWithTag(SCAN_SAVED_NAME_CLEAR_TAG).assertCountEquals(0)
        capture("scan_saved_name_cleared")
    }

    @Test fun theClearButtonIsBoundedAndEmptiesTheName() = checkClearButton()

    @Test @Config(fontScale = 2.0f) fun theClearButtonIsBoundedAtDoubleText() = checkClearButton()

    @Test fun doneIsTonalSoSharePdfIsTheMainAction() {
        show()
        compose.onNodeWithTag(SCAN_SAVED_DONE_TAG).assertIsEnabled()
        val done = compose.onNodeWithTag(SCAN_SAVED_DONE_TAG).captureToImage().asAndroidBitmap()
        // A pixel just inside the button's left edge, vertically centred, is its container colour.
        val sample = done.getPixel(done.width / 12, done.height / 2)
        assertEquals("Done is drawn in the tonal container colour", tonalColour.toArgb(), sample)
        capture("scan_saved_sheet_ux3")
    }

    @Test @Config(fontScale = 2.0f) fun doneStaysOnScreenAtDoubleText() {
        show()
        val done = compose.onNodeWithTag(SCAN_SAVED_DONE_TAG).fetchSemanticsNode().boundsInRoot
        val root = compose.onAllNodes(isDialog()).onFirst().fetchSemanticsNode().boundsInRoot
        assertTrue("Done $done is inside the sheet $root", done.bottom <= root.bottom && done.left >= root.left && done.right <= root.right)
        assertNotEquals(0f, done.height)
    }
}
