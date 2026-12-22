package com.example.scanpro.feature.tools

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Rect
import com.example.scanpro.R
import kotlin.math.min
import kotlin.math.max
import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutInfo
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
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
 * The loading animation sits in the middle, both ways, of the area its page will fill (the owner's screenshot: in Edit
 * text it sat in the top left corner). Each screen is held in its loading state by a file that never answers.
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

    /** The loader's middle against the middle of the area around it: the first layout clearly larger than it both ways. */
    private fun assertCentred(label: String?) {
        val loading = hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)
        rule.waitUntil(10_000) { rule.onAllNodes(loading, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        val node = rule.onAllNodes(loading, useUnmergedTree = true).fetchSemanticsNodes().single()
        val drawing = node.layoutInfo.coordinates.boundsInWindow()
        // With words under it, the two together are what is centred.
        val words = label?.let { rule.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates.boundsInWindow() } ?: drawing
        val loader = Rect(min(drawing.left, words.left), min(drawing.top, words.top), max(drawing.right, words.right), max(drawing.bottom, words.bottom))
        var around: LayoutInfo? = node.layoutInfo.parentInfo
        while (around != null && (around.width < loader.width * 1.6f || around.height < loader.height * 1.6f)) around = around.parentInfo
        val area = checkNotNull(around) { "nothing around the loader" }.coordinates.boundsInWindow()
        val px = rule.density.density
        val across = (loader.center.x - area.center.x) / px
        val down = (loader.center.y - area.center.y) / px
        assertTrue("$across dp off across, $down dp off down: loader $loader in $area", abs(across) <= 2f && abs(down) <= 2f)
        assertTrue("in the middle of the screen's width: $loader", abs(loader.center.x / px - 180f) <= 2f)
    }

    private fun show(label: String? = null, content: @Composable () -> Unit) {
        rule.setContent { MaterialTheme { content() } }
        assertCentred(label)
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

    @Test fun viewer() = show(context.getString(R.string.viewer_loading_document)) { PdfViewerScreen(title = "Waiting.pdf", pdfUri = uri, onBack = {}, onShare = {}) }

    @Test fun crop() = show {
        Column(Modifier.fillMaxSize()) {
            ManualCropSection(uri, 1, CropPlan(), onPlanChange = {}, allPages = true, onAllPagesChange = {}, pageIndex = 0, onPageChange = {})
        }
    }
}
