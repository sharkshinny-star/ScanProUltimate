package com.example.scanpro.feature.tools

import androidx.compose.ui.test.onNodeWithText
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.PAGE_OUTLINE_AREA_TAG
import com.example.scanpro.core.designsystem.scenes.PAGE_OUTLINE_TAG
import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.SignatureLibrary
import com.example.scanpro.feature.tools.edit.AnnotatePdfEditor
import com.example.scanpro.feature.tools.edit.AnnotatePdfViewModel
import com.example.scanpro.feature.tools.edit.EditHost
import com.example.scanpro.feature.tools.edit.EditSignDraft
import com.example.scanpro.feature.tools.edit.FillScanEditor
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.feature.tools.edit.SignModePage
import com.example.scanpro.feature.tools.edit.SignPageSource
import com.example.scanpro.feature.tools.edit.doc.DOC_SCREEN_TAG
import com.example.scanpro.feature.tools.edit.doc.DocEditScreen
import com.example.scanpro.feature.tools.edit.doc.DocEditTestKit
import com.example.scanpro.feature.tools.edit.doc.DocEditViewModel
import com.example.scanpro.feature.tools.redact.ManualCropSection
import com.example.scanpro.feature.viewer.PdfViewerScreen
import com.example.scanpro.imaging.CropPlan
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The outline of the page that is opening sits where that page will be, as large as fits (the owner's screenshot: in Edit
 * text the loader sat in the top left corner). Each screen is held in its loading state by a file that never answers.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class LoaderCentredTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** A named pipe nobody writes to: opening it waits, as a slow cloud file does. */
    private val waiting = File(context.cacheDir, "waiting_${System.nanoTime()}.pdf")
    private val uri = Uri.fromFile(waiting)

    @Before fun makePipe() {
        check(ProcessBuilder("mkfifo", waiting.path).start().waitFor() == 0) { "no named pipe" }
    }

    @After fun release() {
        scope.cancel()
        // Lets every reader go on (to an empty file) and end.
        runCatching { RandomAccessFile(waiting, "rw").use { Thread.sleep(50) } }
        waiting.delete()
    }

    /**
     * The outline of the page against the area the page will fill: in its middle (at its top where the viewer's first page
     * is, [atTop]), as large as fits, with the area itself in the middle of the screen's width.
     */
    private fun assertPlaced(label: String?, atTop: Boolean) {
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(PAGE_OUTLINE_TAG, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        fun bounds(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow()
        val page = bounds(PAGE_OUTLINE_TAG)
        val area = bounds(PAGE_OUTLINE_AREA_TAG)
        val px = rule.density.density
        // With words under it, the two together are what is placed.
        val words = label?.let { rule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow() }
        val bottom = words?.bottom ?: page.bottom
        val where = "page $page, words $words in $area"
        assertTrue(where, abs(page.center.x - area.center.x) / px <= 2f && abs(area.center.x / px - 180f) <= 2f)
        if (atTop) assertTrue(where, abs(page.top - area.top) / px <= 2f)
        else assertTrue(where, abs((page.top + bottom) / 2f - area.center.y) / px <= 2f)
        assertTrue("as large as fits: $where", (area.width - page.width) / px <= 2f || (area.height - (bottom - page.top)) / px <= 2f)
        assertTrue("nothing past the area: $where", bottom <= area.bottom + 1f && (words == null || words.top >= page.bottom))
    }

    private fun show(label: String? = null, atTop: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { MaterialTheme { content() } }
        assertPlaced(label, atTop)
    }

    @Test fun editText() {
        val vm = DocEditViewModel()
        show { DocEditScreen(uri, vm, DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages(), extract = { awaitCancellation() }) }
        // Below the bar, in the middle of what is left of the screen.
        val screen = rule.onNodeWithTag(DOC_SCREEN_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("$screen", screen.height / rule.density.density >= 600f)
    }

    @Test fun markUp() {
        val vm = AnnotatePdfViewModel(context, SavedStateHandle()).also { it.open(uri) }
        try { show { AnnotatePdfEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = { _, _ -> null }) } } finally { vm.close() }
    }

    @Test fun fillScan() {
        val vm = FillScanViewModel(context, SavedStateHandle()).also { it.open(uri) }
        try { show { FillScanEditor(vm, onDismiss = {}, onConfirm = { _, _ -> }, images = { _, _ -> null }) } } finally { vm.close() }
    }

    @Test fun sign() {
        val draft = EditSignDraft(context, SavedStateHandle(), scope, SignatureLibrary(context)) { File(context.cacheDir, "loader_stamps").apply { mkdirs() } }
        val source = SignPageSource(1, render = { _, _ -> awaitCancellation() })
        show { SignModePage(uri, draft, 0, onClose = {}, host = EditHost(bar = {}, onClose = {}), pages = source) }
    }

    @Test fun viewer() = show(context.getString(R.string.viewer_loading_document), atTop = true) { PdfViewerScreen(title = "Waiting.pdf", pdfUri = uri, onBack = {}, onShare = {}) }

    @Test fun crop() = show {
        Column(Modifier.fillMaxSize()) {
            ManualCropSection(uri, 1, CropPlan(), onPlanChange = {}, allPages = true, onAllPagesChange = {}, pageIndex = 0, onPageChange = {})
        }
    }
}
