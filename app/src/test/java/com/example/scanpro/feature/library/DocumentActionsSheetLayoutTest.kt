package com.example.scanpro.feature.library

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** UI-3 for the document actions sheet (H9): 360 x 640 dp, text scale 1 and 2, English and Tamil. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class DocumentActionsSheetLayoutTest {
    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()

    private val longName = "Acme Supplies Private Limited quarterly invoice number 4471 for the month of March 2026 final signed copy.pdf"
    private val keys = listOf("open", "select", "rename", "move", "favourite", "duplicate", "share", "save", "details", "trash")
    private val menu = DocumentCardMenu({}, {}, {}, {}, {}, onOpen = {}, onSelect = {}, onDuplicate = {}, onSaveToDevice = {})

    private fun check(fontScale: Float) {
        val doc = DocumentSummary("d1", longName, 1L, 2L, "", 3, null, 4096L, folderName = "Work")
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                ScanProTheme(themeMode = ThemeMode.LIGHT) { DocumentActionsSheet(doc, menu, onDismiss = {}) }
            }
        }
        // Taller than half the screen, so it opens at half height; a tap on the handle takes it to full height, where
        // every row can be scrolled to (the rows below the fold are reached this way, or by dragging the sheet up).
        val handleTop = compose.onNodeWithTag(com.example.scanpro.core.ui.SHEET_HANDLE_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top / compose.density.density
        assertTrue("opens at half height: handle at $handleTop dp", handleTop in 296f..344f)
        compose.onNodeWithTag(docSheetRowTag("open")).assertIsDisplayed()
        compose.onNodeWithTag(com.example.scanpro.core.ui.SHEET_HANDLE_TAG, useUnmergedTree = true).performClick()
        compose.waitForIdle()
        // Name: at most two lines.
        val layout = mutableListOf<TextLayoutResult>()
        val nameText = compose.onAllNodes(hasTestTag("file-name") and hasAnyAncestor(hasTestTag(DOC_SHEET_NAME_TAG)), useUnmergedTree = true).onFirst()
        nameText.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layout)
        assertTrue("name lines ${layout.firstOrNull()?.lineCount}", layout.isNotEmpty() && layout.first().lineCount <= 2)
        // Tooltip with the whole name on long-press.
        compose.onNodeWithTag(DOC_SHEET_NAME_TAG).performTouchInput { longClick() }
        compose.onNodeWithTag("file-name-tip").assertExists()
        // Every row is at least 48 dp tall; the sheet scrolls so the last one can be reached.
        keys.forEach { compose.onNodeWithTag(docSheetRowTag(it)).performScrollTo().assertHeightIsAtLeast(48.dp) }
        compose.onNodeWithTag(docSheetRowTag("trash")).assertIsDisplayed()
        // The details fold behind their own row (UX audit 2026-12-19, item 17): closed at first, opened by a tap.
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
        val created = app.getString(com.example.scanpro.R.string.lib_sheet_detail_created)
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText(created)).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag(docSheetRowTag("details")).performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNode(androidx.compose.ui.test.hasText(created)).assertExists()
        compose.onNodeWithTag(docSheetRowTag("trash")).performScrollTo().assertIsDisplayed()
    }

    @Test fun `english scale 1`() = check(1f)
    @Test fun `english scale 2`() = check(2f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 1`() = check(1f)
    @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") @Test fun `tamil scale 2`() = check(2f)
}
