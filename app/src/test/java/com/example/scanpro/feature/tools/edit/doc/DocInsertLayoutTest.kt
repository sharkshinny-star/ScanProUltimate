package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.edit.EDIT_MORE_TAG
import com.example.scanpro.imaging.doc.NewGrid
import com.example.scanpro.imaging.doc.TableOp
import com.example.scanpro.imaging.doc.rebuiltPages
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1036: the Insert button and its sheet on the real screen, on small and wide screens, in long languages and at large text sizes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DocInsertLayoutTest {
    @get:Rule val rule = createComposeRule()
    @org.junit.Before fun pdfFonts() = com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val vm = DocEditViewModel().also { it.begin("file:///a.pdf"); it.loaded(DocEditTestKit.model()) }

    /** Every choice, one under the other, whole between the sides and at least 48 dp high, with the table's own on top. */
    private fun checkSheet(fontScale: Float) {
        val picked = ArrayList<Any>()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ScanProTheme { Surface(color = MaterialTheme.colorScheme.surface) { Column { DocInsertChoices(TableOp.entries, { picked += it }, { picked += it }, { picked += it }) } } }
            }
        }
        rule.onNodeWithTag(DOC_INSERT_TAG + "TABLE").performScrollTo().performClick()
        rule.waitForIdle()
        val scale = context.resources.displayMetrics.density
        val width = context.resources.displayMetrics.widthPixels
        val tags = TableOp.entries.map { DOC_TABLE_OP_TAG + it.name } + InsertKind.entries.map { DOC_INSERT_TAG + it.name } + DOC_INSERT_ADD_TABLE_TAG
        for (tag in tags) {
            val b = rule.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode().boundsInRoot
            assertTrue("$tag $b", b.left >= 0f && b.right <= width + 1f && b.height >= 48 * scale - 1f)
        }
        for (name in listOf(R.string.doc_insert_rows, R.string.doc_insert_columns)) {
            val b = rule.onNodeWithContentDescription(context.getString(R.string.doc_insert_more, context.getString(name))).performScrollTo().fetchSemanticsNode().boundsInRoot
            assertTrue("$b", b.right <= width + 1f && b.width >= 48 * scale - 1f)
        }
        rule.onNodeWithContentDescription(context.getString(R.string.doc_insert_more, context.getString(R.string.doc_insert_rows))).performScrollTo().performClick()
        rule.onNodeWithTag(DOC_INSERT_ADD_TABLE_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(DOC_TABLE_OP_TAG + "DELETE_ROW").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(listOf<Any>(NewGrid(4, 3), TableOp.DELETE_ROW), picked) }
        System.getenv("SCANPRO_SHOTS")?.let { to ->
            File(to, "insert_${context.resources.configuration.locales[0].language}_${context.resources.configuration.screenWidthDp}_$fontScale.png").outputStream().use {
                rule.onNodeWithTag(DOC_INSERT_TAG + "TABLE").performScrollTo()
                rule.onAllNodesRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 90, it)
            }
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesRoot() = onNode(androidx.compose.ui.test.isRoot())

    @Test fun sheet() = checkSheet(1f)
    @Test fun sheetLarge() = checkSheet(2f)
    @Test @Config(qualifiers = "ta-w360dp-h640dp-xxhdpi") fun sheetTamilLarge() = checkSheet(2f)
    @Test @Config(qualifiers = "ml-w320dp-h569dp-xhdpi") fun sheetMalayalamSmall() = checkSheet(1.3f)
    @Test @Config(qualifiers = "te-w804dp-h360dp-land-xxhdpi") fun sheetLandscape() = checkSheet(1f)
    @Test @Config(qualifiers = "w840dp-h1100dp-mdpi") fun sheetTablet() = checkSheet(1f)

    private fun show() {
        rule.setContent { ScanProTheme { DocEditScreen(uri = Uri.parse("file:///a.pdf"), vm = vm, host = DocEditTestKit.host, onMoveLine = {}, source = DocEditTestKit.FakePages()) } }
        rule.waitForIdle()
    }

    private fun tapFirst() {
        val scale = rule.onNodeWithTag(DOC_PAGE_TAG + 0).fetchSemanticsNode().size.width / 595f
        rule.onNodeWithTag(DOC_PAGE_TAG + 0).performTouchInput { click(Offset(73f * scale, 107f * scale)) }
        rule.waitForIdle()
    }

    @Test fun theBarsButtonPutsTheDateAtTheCursor() {
        show(); tapFirst()
        rule.runOnIdle { vm.focusBlock(0, 1, 5) }
        rule.onNodeWithContentDescription(context.getString(R.string.doc_insert)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_INSERT_TAG + "DATE").performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle {
            val text = vm.model!!.pages[0].textBlocks.first { it.id == 1 }.text
            assertTrue(text, Regex("Hello \\d+ \\S+ \\d{4} brave new world").matches(text))
            assertEquals(1, vm.focus?.blockId)
        }
    }

    @Test fun theMenuPutsATableInWhereNothingIsBeingTyped() {
        show()
        rule.onNodeWithTag(EDIT_MORE_TAG).performClick()
        rule.onNodeWithTag(DOC_OPEN_INSERT_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(DOC_INSERT_TAG + "TABLE").performScrollTo().performClick()
        rule.onNodeWithTag(DOC_INSERT_ADD_TABLE_TAG).performScrollTo().performClick()
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(listOf(0), vm.model!!.rebuiltPages()) }
    }
}
