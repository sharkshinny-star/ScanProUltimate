package com.example.scanpro.navigation

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.document.DocumentActions
import com.example.scanpro.feature.document.DocumentDetailScreen
import com.example.scanpro.feature.viewer.awaitViewerBar
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI audit row 16 (P2-3): Files and the open document side by side only on a window 840 dp or wider. A phone, upright
 * or on its side, keeps one screen at a time (unchanged). On a tablet the list keeps a phone-sized width and the real
 * document screen fills the rest, its actions inside its pane.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w1280dp-h800dp-land-xhdpi")
class FilesListDetailTest {
    @Suppress("DEPRECATION")
    @get:Rule val rule = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val document = ScanDocument(
        id = "d1", title = "Lease agreement", createdAt = 0L, updatedAt = 0L, pdfPath = File(app.filesDir, "documents/d1.pdf").path,
        pages = (1..4).map { ScanPage("p$it", "d1", it - 1, "", "", ocrText = "") }, sizeBytes = 300_000L
    )

    private fun twoPane(): Boolean {
        var value: Boolean? = null
        rule.setContent { value = isListDetailWindow() }
        rule.waitForIdle()
        return value!!
    }

    private fun boundsDp(tag: String): Rect {
        val d = rule.density.density
        return rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let { Rect(it.left / d, it.top / d, it.right / d, it.bottom / d) }
    }

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun aPhoneUprightKeepsOneScreen() = assertFalse(twoPane())

    @Test @Config(qualifiers = "w740dp-h360dp-land-xxhdpi")
    fun aPhoneOnItsSideKeepsOneScreen() = assertFalse(twoPane())

    @Test fun aTabletShowsTheDocumentBesideTheList() {
        var wide = false
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                wide = isListDetailWindow()
                ListDetailLayout(
                    twoPane = true,
                    list = { Box(Modifier.fillMaxSize()) { Text("Files list") } },
                    detail = {
                        DocumentDetailScreen(
                            document = document,
                            otherDocuments = emptyList(),
                            busy = false,
                            busyLabel = null,
                            snackbarHostState = remember { SnackbarHostState() },
                            actions = DocumentActions(
                                onLoadMarkupBase = { File("unused") },
                                // The PDF is "made" at once: the document as it is, and this context.
                                onWithFreshPdf = { _, ready -> ready(document, app) },
                                onBack = { },
                                onRename = { _ -> },
                                onTags = { _ -> },
                                onFolder = { _ -> },
                                onToggleFavorite = { },
                                onPdfQuality = { _ -> },
                                onPdfPageSize = { _ -> },
                                onSearchablePdf = { _ -> },
                                onPageNumbers = { _ -> },
                                onScanMode = { _ -> },
                                onApplyFilter = { _, _ -> },
                                onRotate = { _ -> },
                                onCrop = { _, _ -> },
                                onAdjustments = { _, _, _ -> },
                                onResetPage = { _ -> },
                                onMove = { _, _ -> },
                                onDuplicatePage = { _ -> },
                                onExtractPage = { _ -> },
                                onSplitBook = { _, _ -> },
                                onDeletePage = { _ -> },
                                onSign = { _, _, _, _ -> },
                                onTextAnnotation = { _, _ -> },
                                onHighlight = { _ -> },
                                onRedact = { _ -> },
                                onUndoAnnotation = { _ -> },
                                onWatermark = { _ -> },
                                onApplyMarkup = { _, _ -> },
                                onAppendImages = { _ -> },
                                onMergeWith = { _ -> },
                                onReOcr = { },
                                onUpdateOcrText = { _, _ -> },
                                onOcrScript = { _ -> },
                                onExportIdCopy = { },
                                onExportLongImage = { },
                                onExportOcrTextFile = { },
                                onSplitDocument = { },
                                onExportProtectedPdf = { _ -> },
                                onExportEncryptedBackup = { _ -> },
                                onSavePdfTo = { _ -> },
                                onDeleteDocument = { }
                            )
                        )
                    }
                )
            }
        }
        rule.waitForIdle()
        assertTrue("a 1280 dp window is two-pane", wide)
        val list = boundsDp(LIST_PANE_TAG)
        val detail = boundsDp(DETAIL_PANE_TAG)
        assertEquals(0f, list.left, 0.5f)
        assertTrue("list ${list.width} dp is phone-sized", list.width in 359.5f..480.5f)
        assertTrue("detail starts after the list", detail.left >= list.right - 0.5f)
        assertEquals(1280f, detail.right, 0.5f)
        val d = rule.density.density
        val more = rule.onNodeWithContentDescription(app.getString(R.string.doc_more_options)).fetchSemanticsNode().boundsInRoot
        assertTrue("the document's menu button is inside its pane", more.left / d >= detail.left - 0.5f && more.right / d <= detail.right + 0.5f)
        val title = rule.onNodeWithText("Lease agreement", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("the title is in the document pane", title.left / d >= detail.left - 0.5f)
    }

    @Test @Config(sdk = [34], shadows = [com.example.scanpro.feature.viewer.OnePagePdfRenderer::class])
    fun aTabletShowsAPdfBesideTheList() {
        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(app)
        val file = File(app.cacheDir, "pane_sample.pdf")
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc -> doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage()); doc.save(file) }
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ListDetailLayout(
                    twoPane = true,
                    list = { Text("On this phone") },
                    detail = {
                        com.example.scanpro.feature.viewer.PdfViewerScreen(
                            title = "Bank statement.pdf",
                            pdfUri = android.net.Uri.fromFile(file),
                            onBack = {},
                            onShare = {}
                        )
                    }
                )
            }
        }
        rule.awaitViewerBar()
        val detail = boundsDp(DETAIL_PANE_TAG)
        val d = rule.density.density
        for (label in listOf(R.string.common_more, R.string.common_back)) {
            val b = rule.onNodeWithContentDescription(app.getString(label)).fetchSemanticsNode().boundsInRoot
            assertTrue("${app.getString(label)} inside the PDF's pane", b.left / d >= detail.left - 0.5f && b.right / d <= detail.right + 0.5f)
        }
        // Share is on the viewer's bottom bar (F795), which stays inside the pane too.
        for (tag in listOf(com.example.scanpro.feature.viewer.VIEWER_BAR_TAG, com.example.scanpro.feature.viewer.viewerBarTag("share"))) {
            val b = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            assertTrue("$tag inside the PDF's pane", b.left / d >= detail.left - 0.5f && b.right / d <= detail.right + 0.5f)
        }
    }

    @Test fun theEmptyPaneSaysWhatToDo() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ListDetailLayout(twoPane = true, list = { Text("Files list") }, detail = { DocumentPaneEmpty() })
            }
        }
        rule.waitForIdle()
        val text = rule.onNodeWithText(app.getString(R.string.files_pane_empty)).fetchSemanticsNode().boundsInRoot
        assertTrue("shown in the detail pane", text.left / rule.density.density >= boundsDp(DETAIL_PANE_TAG).left - 0.5f)
    }

    @Test fun theListKeepsItsStateWhenTheWindowCrossesTheTwoPaneWidth() {
        var two by mutableStateOf(false)
        var created = 0
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ListDetailLayout(
                    twoPane = two,
                    list = { remember { created++; mutableIntStateOf(7) }; Text("Files list") },
                    detail = { DocumentPaneEmpty() }
                )
            }
        }
        rule.waitForIdle()
        two = true
        rule.waitForIdle()
        two = false
        rule.waitForIdle()
        assertEquals("the list was composed once, not recreated on each switch", 1, created)
    }

    /** R222: narrowing with a document open carries it to full screen once; widening again shows an empty pane, not the old one. */
    @Test fun aDocumentOpenInThePaneMovesToFullScreenWhenTheWindowNarrowsAndDoesNotComeBack() {
        var two by androidx.compose.runtime.mutableStateOf(true)
        val carried = mutableListOf<String>()
        lateinit var pane: DocumentPane
        rule.setContent {
            pane = rememberDocumentPane(active = true, twoPane = two, onCarryToFullScreen = { carried += it })
            val nav = pane.nav!!
            NavHost(nav, startDestination = PANE_EMPTY) {
                composable(PANE_EMPTY) { Text("pane empty") }
                composable(ScanProDestinations.DOCUMENT, arguments = listOf(navArgument(ScanProDestinations.DOCUMENT_ID_ARG) { type = NavType.StringType })) { entry ->
                    Text("document ${entry.arguments?.getString(ScanProDestinations.DOCUMENT_ID_ARG)}")
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("pane empty").assertExists()
        rule.runOnUiThread { pane.open("d1") }
        rule.waitForIdle()
        rule.onNodeWithText("document d1").assertExists()
        // Opening another replaces the one shown.
        rule.runOnUiThread { pane.open("d2") }
        rule.waitForIdle()
        rule.onNodeWithText("document d2").assertExists()

        two = false
        rule.waitForIdle()
        assertEquals(listOf("d2"), carried)
        two = true
        rule.waitForIdle()
        rule.onNodeWithText("pane empty").assertExists()
        two = false
        rule.waitForIdle()
        assertEquals("not carried a second time", listOf("d2"), carried)
    }
}
