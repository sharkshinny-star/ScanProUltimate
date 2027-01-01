package com.example.scanpro.core.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** U25 (UX round 3, W2-K): the shared file row and grid card. Pure text rules first, then renders at 360 dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h800dp-xxhdpi")
class FileItemTest {
    @get:Rule val compose = createComposeRule()

    private val longName = "Electricity bill for the flat on the second floor, March and April 2026 final copy.pdf"
    private fun model(name: String = "Invoice March.pdf") = FileItemModel("k", name, where = "Made with tools", sizeBytes = 1_258_291L, modifiedAt = System.currentTimeMillis() - 3 * 3_600_000L)

    @Test fun titleDropsTheExtensionAndTheBadgeKeepsIt() {
        assertEquals("Invoice March", fileTitleWithoutExtension("Invoice March.pdf"))
        assertEquals(".pdf", fileExtensionBadge("Invoice March.PDF".replace("PDF", "pdf")))
        assertEquals(".pdf", fileExtensionBadge("Invoice.PDF"))
        assertEquals("report v1.2", fileTitleWithoutExtension("report v1.2.pdf"))
        assertEquals("Notes", fileTitleWithoutExtension("Notes"))
        assertNull(fileExtensionBadge("Notes"))
        assertEquals(".bashrc", fileTitleWithoutExtension(".bashrc"))
        assertEquals("trailing.", fileTitleWithoutExtension("trailing."))
        assertEquals("a.verylongextension", fileTitleWithoutExtension("a.verylongextension"))
        assertEquals(".png", fileExtensionBadge("Photo.png"))
    }

    @Test fun theMetaLineIsWhereSizeWhenAndSkipsWhatIsMissing() {
        assertEquals("Scans · 1.2 MB · 3 hr. ago", fileMetaLine("Scans", "1.2 MB", "3 hr. ago"))
        assertEquals("On this phone · 3 hr. ago", fileMetaLine("On this phone", null, "3 hr. ago"))
        assertEquals("Scans", fileMetaLine("Scans", "", null))
        assertEquals("", fileMetaLine("", null, null))
    }

    private fun show(fontScale: Float = 1f, content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { Box(Modifier.fillMaxSize().padding(16.dp)) { content() } }
        }
    }

    private fun lineCount(tag: String): Int {
        val node = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        val out = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
        return out.first().lineCount
    }

    private fun save(name: String) {
        val dir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun rowShowsTitleWithoutExtensionBadgeAndMetaAndKeepsTapsApart() {
        var row = 0; var long = 0; var more = 0
        var thumbPx = 0
        show { FileItemRow(model(), thumbnail = { px -> thumbPx = px; Box(Modifier.fillMaxSize().background(Color.LightGray)) }, onClick = { row++ }, onLongClick = { long++ }, onMore = { more++ }) }
        compose.onNodeWithTag("file-item-title", useUnmergedTree = true).assertIsDisplayed()
        assertEquals("Invoice March", compose.onNodeWithTag("file-item-title", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString { it.text })
        assertEquals(".pdf", compose.onNodeWithTag("file-item-badge", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString { it.text })
        val meta = compose.onNodeWithTag("file-item-meta", useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.joinToString { it.text }
        assertTrue("meta is Where, size, when: $meta", meta.startsWith("Made with tools · ") && meta.count { it == '·' } == 2)
        // Memory: the slot is told the row's size (64 dp at xxhdpi = 192 px), not a full-size decode.
        assertEquals(192, thumbPx)
        compose.onNodeWithTag("file-item-more").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("More is its own tap", 1, more); assertEquals(0, row)
        compose.onNodeWithTag("file-item-thumb", useUnmergedTree = true).performClick()
        assertEquals(1, row)
        compose.onNodeWithTag("file-item-thumb", useUnmergedTree = true).performTouchInput { longClick() }
        assertEquals(1, long)
        // Merged for a screen reader: one description with name, type and meta; More stays its own node.
        val description = compose.onAllNodesWithTag("file-item-row").fetchSemanticsNodes().first().children.first().config.getOrNull(SemanticsProperties.ContentDescription)!!.joinToString()
        assertTrue(description, description.startsWith("Invoice March, .pdf, Made with tools"))
    }

    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    @Test fun aLongNameAtDoubleTextStaysInTwoLinesInsideTheWindow() {
        show(fontScale = 2f) { FileItemRow(model(longName), thumbnail = { Box(Modifier.fillMaxSize().background(Color.LightGray)) }, onClick = {}, onMore = {}) }
        // The name is cut in the middle, so its text layout is not offered (TalkBack would match it to the whole name): the height says it.
        val title = compose.onNodeWithTag("file-item-title", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("two lines of 20 sp at twice the text size: $title", title.bottom - title.top <= 81.dp)
        assertTrue("meta lines ${lineCount("file-item-meta")}", lineCount("file-item-meta") <= 2)
        val row = compose.onNodeWithTag("file-item-row").getUnclippedBoundsInRoot()
        assertTrue("row inside the window: $row", row.left >= 0.dp && row.right <= 360.dp)
        val more = compose.onNodeWithTag("file-item-more").getUnclippedBoundsInRoot()
        assertTrue("More inside the row: $more vs $row", more.right <= row.right && more.top >= row.top && more.bottom <= row.bottom)
        assertTrue("More is 48 dp: $more", more.right - more.left >= 48.dp && more.bottom - more.top >= 48.dp)
        val thumb = compose.onNodeWithTag("file-item-thumb", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(FILE_ROW_THUMB_WIDTH, thumb.right - thumb.left)
        assertEquals(FILE_ROW_THUMB_HEIGHT, thumb.bottom - thumb.top)
        assertTrue("row is bounded: ${row.bottom - row.top}", row.bottom - row.top < 260.dp)
        save("file-item-row-long-2x")
    }

    @Test fun rowRender() {
        show { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FileItemRow(model(), thumbnail = { Box(Modifier.fillMaxSize().background(Color.LightGray)) }, onClick = {}, onMore = {})
            FileItemRow(model(longName), thumbnail = { Box(Modifier.fillMaxSize().background(Color.LightGray)) }, onClick = {}, selected = true)
        } }
        compose.waitForIdle()
        save("file-item-row")
    }

    @Test fun cardsInATwoColumnGridKeepTheirThumbnailRatioAndTheirMoreButtonInside() {
        val models = (1..4).map { model(if (it % 2 == 0) longName else "Invoice $it.pdf") }
        show {
            LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(models) { m -> FileItemCard(m, thumbnail = { Box(Modifier.fillMaxSize().background(Color.LightGray)) }, onClick = {}, onMore = {}) }
            }
        }
        val cards = compose.onAllNodesWithTag("file-item-card")
        assertEquals(4, cards.fetchSemanticsNodes().size)
        for (i in 0 until 4) {
            val b = cards[i].getUnclippedBoundsInRoot()
            assertTrue("card $i inside the window: $b", b.left >= 0.dp && b.right <= 360.dp)
        }
        val thumb = compose.onAllNodesWithTag("file-item-thumb", useUnmergedTree = true)[0].getUnclippedBoundsInRoot()
        val ratio = (thumb.right - thumb.left).value / (thumb.bottom - thumb.top).value
        assertEquals("thumbnail is 3:4", 0.75f, ratio, 0.01f)
        val card = cards[0].getUnclippedBoundsInRoot()
        val more = compose.onAllNodesWithTag("file-item-more")[0].getUnclippedBoundsInRoot()
        assertTrue("More inside its card: $more vs $card", more.left >= card.left && more.right <= card.right && more.top >= card.top)
        assertTrue("More is 48 dp", more.right - more.left >= 48.dp)
        save("file-item-cards")
    }
}
