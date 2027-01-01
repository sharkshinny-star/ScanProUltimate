package com.example.scanpro.ui

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.pressSystemBack
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.document.DocumentDetailScreen
import com.example.scanpro.feature.phonepdfs.PhoneFileActions
import com.example.scanpro.feature.phonepdfs.PhoneFilesPane
import com.example.scanpro.feature.phonepdfs.PhoneFilesState
import com.example.scanpro.feature.phonepdfs.PhonePdfsViewModel
import com.example.scanpro.feature.qr.QrHistoryScreen
import com.example.scanpro.data.ScanHistoryEntry
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.feature.viewer.OnePagePdfRenderer
import com.example.scanpro.feature.viewer.PdfViewerScreen
import com.example.scanpro.feature.viewer.SEARCH_FIELD_TAG
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Back and the top arrow end what was opened inside a screen (a search, another tab) before they leave it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenBackStepsTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var left = 0

    private fun text(@StringRes id: Int) = context.getString(id)
    private fun back() { rule.runOnUiThread { pressSystemBack(rule.activity) }; rule.waitForIdle() }
    private fun arrow() { rule.onNode(hasContentDescription(text(R.string.common_back)) and hasClickAction()).performClick(); rule.waitForIdle() }

    /** [BackHandler] outside stands for the navigation: a Back that reaches it leaves the screen. */
    private fun show(content: @Composable () -> Unit) {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { BackHandler { left++ }; content() } }
        rule.waitForIdle()
    }

    private fun fields(typed: String) = rule.onAllNodes(hasSetTextAction() and hasText(typed)).fetchSemanticsNodes().size

    @Test @Config(shadows = [OnePagePdfRenderer::class]) fun theViewersArrowEndsTheSearchThenLeaves() {
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, "steps_viewer.pdf")
        PDDocument().use { it.addPage(PDPage()); it.save(file) }
        show { PdfViewerScreen(title = "Invoice.pdf", pdfUri = Uri.fromFile(file), onBack = { left++ }, onShare = {}) }
        fun search() { rule.onNode(hasContentDescription(text(R.string.viewer_search_pdf)) and hasClickAction()).performClick(); rule.waitForIdle() }
        fun searching() = rule.onAllNodesWithTag(SEARCH_FIELD_TAG).fetchSemanticsNodes().size
        search(); assertEquals(1, searching())
        arrow()
        assertEquals(0, searching()); assertEquals(0, left)
        search(); back()
        assertEquals(0, searching()); assertEquals(0, left)
        arrow()
        assertEquals(1, left)
    }

    @Test fun aDocumentGoesBackToItsPagesThenLeaves() {
        val samples = SweepSamples(File(context.cacheDir, "steps_document").apply { mkdirs() })
        show {
            DocumentDetailScreen(
                document = samples.document, otherDocuments = emptyList(), busy = false, busyLabel = null,
                snackbarHostState = remember { SnackbarHostState() }, actions = noActions(samples.document, onBack = { left++ })
            )
        }
        fun tab(@StringRes id: Int) = rule.onAllNodes(hasText(text(id)) and hasClickAction()).onFirst()
        tab(R.string.doc_tab_text).performClick(); rule.waitForIdle()
        tab(R.string.doc_tab_text).assertIsSelected()
        back()
        tab(R.string.doc_tab_pages).assertIsSelected()
        assertEquals(0, left)
        tab(R.string.doc_tab_insights).performClick(); rule.waitForIdle()
        arrow()
        tab(R.string.doc_tab_pages).assertIsSelected()
        assertEquals(0, left)
        arrow()
        assertEquals(1, left)
    }

    @Test fun scannedCodesClearTheSearchThenLeave() {
        val saved = listOf(ScanHistoryEntry("https://example.org/a", 256, 8, 3L), ScanHistoryEntry("12345670", 32, 5, 1L))
        show { QrHistoryScreen(saved, saveHistory = true, onSaveHistoryChange = {}, onFavourite = { _, _ -> }, onRemove = {}, onClear = {}, onBack = { left++ }) }
        fun type() { rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("exam"); rule.waitForIdle(); assertEquals(1, fields("exam")) }
        type(); back()
        assertEquals(0, fields("exam")); assertEquals(0, left)
        type(); arrow()
        assertEquals(0, fields("exam")); assertEquals(0, left)
        arrow()
        assertEquals(1, left)
    }

    @Test fun phoneFilesClearTheSearchThenLeave() {
        shadowOf(context).grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        val vm = PhonePdfsViewModel(context, ToolResultsStore(context))
        @Suppress("UNCHECKED_CAST")
        val state = PhonePdfsViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(vm) as MutableStateFlow<PhoneFilesState>
        state.value = PhoneFilesState(hasAccess = true, all = emptyList(), query = "bill")
        show { PhoneFilesPane(actions = PhoneFileActions(onOpenPdf = { _, _ -> }, onAddToScanPro = {}, onOpenTools = {}), onNotNow = null, viewModel = vm) }
        // The pane asks the system about access again as it appears; the search is what this test is about.
        state.value = state.value.copy(hasAccess = true, query = "bill")
        rule.waitForIdle()
        back()
        assertEquals("", vm.state.value.query)
        assertEquals(0, left)
        back()
        assertEquals(1, left)
    }

    @Test fun toolsClearTheSearchThenLeave() {
        show { PdfToolsScreen() }
        rule.onNode(hasSetTextAction()).performTextInput("merge")
        rule.waitForIdle()
        assertEquals(1, fields("merge"))
        back()
        assertEquals(0, fields("merge")); assertEquals(0, left)
        rule.onNodeWithTag("tools-list").assertExists()
        back()
        assertEquals(1, left)
    }
}
