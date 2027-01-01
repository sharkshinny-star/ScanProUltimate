package com.example.scanpro.ui

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.AppViewModel
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.viewer.RecordingPdfPage
import com.example.scanpro.feature.viewer.RecordingPdfRenderer
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.time.Duration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Performance audit 2026-12-22, finding 8: a start made just to show another app's PDF tells Android it is fully drawn
 * once the first page has been drawn, and not before (while the file is still loading).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi",
    shadows = [RecordingPdfRenderer::class, RecordingPdfPage::class]
)
class ExternalPdfViewerFullyDrawnTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule val folder = TemporaryFolder()

    @Before fun reset() = RecordingPdfRenderer.reset()

    @Test
    fun fullyDrawnIsReportedWhenTheFirstPageIsShown() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Application>())
        val file = folder.newFile("sent.pdf")
        PDDocument().use { doc -> repeat(RecordingPdfRenderer.PAGES) { doc.addPage(PDPage()) }; doc.save(file) }
        val reporter = rule.activity.fullyDrawnReporter
        assertFalse("nothing reported before the viewer exists", reporter.isFullyDrawnReported)
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ExternalPdfOnly(AppViewModel.ExternalPdfViewRequest(Uri.fromFile(file), "sent.pdf"), onClose = {}, onAddToLibrary = {})
            }
        }
        // AndroidX makes the report from the window's next drawn frame. Robolectric's window is never really drawn, so
        // the draw is announced by hand, from the start: a report that came too early would show in the first wait.
        fun frameDrawn(): Boolean {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            rule.activity.window.decorView.viewTreeObserver.dispatchOnDraw()
            return reporter.isFullyDrawnReported
        }
        // The quick, softer picture (half the page's width) counts: it is the first page the reader sees.
        fun pageDrawn() = RecordingPdfRenderer.drawn.any { it >= 360 }
        rule.waitUntil(timeoutMillis = 20_000) {
            val reported = frameDrawn()
            assertTrue("not reported while no page has been drawn", !reported || pageDrawn())
            pageDrawn()
        }
        rule.waitUntil(timeoutMillis = 20_000) { frameDrawn() }
    }
}
