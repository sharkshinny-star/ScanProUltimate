package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.imaging.doc.DocModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F825 (owner, 2026-12-25): Edit text showed an empty outline until every page's words had been read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
open class DocPagesComingLayoutTest {
    @get:Rule val rule = createComposeRule()

    /** The app does this as it starts; without it the PDF fonts fail to load for every later test of the same process. */
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())

    private val vm = DocEditViewModel()
    private val words = CompletableDeferred<DocModel>()

    private fun show(fontScale: Float) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ScanProTheme {
                    DocEditScreen(
                        uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {},
                        source = DocEditTestKit.FakePages(count = 2), extract = { words.await() }
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun box(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun holds(fontScale: Float) {
        show(fontScale)
        val page = box(DOC_PAGE_TAG + 0)
        assertEquals("the page is as wide as the screen", 1080f, page.width, 1f)
        val note = box(DOC_COMING_NOTE_TAG)
        assertTrue("the note $note is on the screen and small", note.left >= 0f && note.right <= 1080f && note.bottom <= 1920f && note.height <= 1920f / 3)
        // A tap on the first line, before its words are known.
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { val k = width / 595f; down(Offset(120f * k, 107f * k)); up() }
        rule.waitForIdle()
        assertEquals(null, vm.focus)
        words.complete(DocEditTestKit.model())
        rule.waitUntil(5_000) { vm.model != null && vm.focus != null }
        assertEquals("the line tapped is open", 1, vm.focus?.blockId)
    }

    @Test fun font1() = holds(1f)
    @Test fun font2() = holds(2f)
}

/** The same in Tamil. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
class DocPagesComingLayoutTamilTest : DocPagesComingLayoutTest()
