package com.example.scanpro.ui.screenshots

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.feature.tools.pages.OrganizerHint
import com.example.scanpro.feature.tools.pages.OrganizerPageCard
import com.example.scanpro.feature.tools.pages.OrganizerTopBar
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.feature.tools.PickFile
import com.example.scanpro.feature.tools.ToolPickSheetContent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.scanpro.feature.tools.ReorderablePageGrid
import com.example.scanpro.feature.tools.pages.ThumbnailPageModel
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = Application::class)
class ToolsScreenshotTest(private val dark: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params() = listOf(arrayOf<Any>(false), arrayOf<Any>(true))
    }

    @Suppress("DEPRECATION")
    @get:Rule
    val compose = createComposeRule()
    private val outDir = File(System.getProperty("user.dir"), "build/screenshots")

    @Before
    fun setUp() {
        assumeTrue(System.getProperty("scanpro.screenshots") == "true")
        outDir.mkdirs()
    }

    @Test
    fun organiser() = shoot("20-organiser") { Organiser("organize", "Organise pages", "Save (7)") }

    @Test
    fun organiserExtract() = shoot("21-organiser-extract") { Organiser("extract", "Extract pages", "Extract (2)") }

    @Test
    fun organiserRotate() = shoot("22-organiser-rotate") { Organiser("rotate", "Rotate pages", "Save PDF") }

    @Test
    fun landing() = shoot("23-tools-landing") { PdfToolsScreen() }

    /** The foot of the Tools tab with the Advanced group open: tools only, no "Made with tools" or "Recent PDFs" below them. */
    @Test
    fun landingBottom() = shoot("27-tools-bottom", beforeCapture = {
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("tools-advanced-toggle"))
        compose.onNodeWithTag("tools-advanced-toggle").performClick()
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("advanced-batch"))
    }) { PdfToolsScreen() }

    /** The step before a tool's file picker: Browse files on top, then up to six recent files. */
    @Test
    fun pickSheet() = shoot("26-tools-pick-sheet") {
        val now = System.currentTimeMillis()
        val files = listOf(
            "Invoice_2026_03.pdf" to 3L * 60_000, "Merged document.pdf" to 3L * 3_600_000, "Project specification draft.pdf" to 26L * 3_600_000,
            "Passport scan.pdf" to 3L * 86_400_000, "Lease agreement.pdf" to 9L * 86_400_000, "Tax return 2025.pdf" to 40L * 86_400_000
        ).mapIndexed { i, (name, ago) ->
            PickFile(android.net.Uri.parse("content://docs/$i"), name, now - ago, (180_000L * (i + 2)), null)
        }
        Surface(Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
            androidx.compose.foundation.layout.Box(Modifier.padding(top = 120.dp)) {
                ToolPickSheetContent(files, several = false, maxPick = 6, onBrowse = {}, onUse = {}, onRemoveRecent = {}, onClearRecent = {})
            }
        }
    }

    @Test
    fun pdfInfo() = shoot("24-tools-pdf-info") {
        // The dialog's content on a page of its own: under Robolectric a text field inside a Dialog never lets
        // Compose go idle, so the dialog window itself cannot be captured here.
        val info = com.example.scanpro.imaging.PdfInfo(
            title = "Quarterly report", author = "A. Author", creator = "Writer 7", producer = "Some PDF Library 2.1",
            created = 1_700_000_000_000L, pageCount = 12, version = "1.7", sizeBytes = 1_234_567, hasXmp = true
        )
        Surface(Modifier.fillMaxSize()) {
            com.example.scanpro.feature.tools.convert.PdfInfoContent(
                info = info, title = info.title, author = info.author, subject = "", keywords = "",
                onTitle = {}, onAuthor = {}, onSubject = {}, onKeywords = {}, onRemoveAll = {},
                modifier = Modifier.padding(24.dp)
            )
        }
    }

    @Test
    fun blankPages() = shoot("25-tools-blank-pages") {
        PdfToolsScreen(overlayContent = {
            com.example.scanpro.feature.tools.pages.BlankPagesDialog(
                found = com.example.scanpro.feature.tools.BlankPagesFound(android.net.Uri.EMPTY, 12, listOf(2, 6, 11)),
                onDismiss = {}, onRemove = {}
            )
        })
    }

    /** The organiser as the Tools tab shows it: the editor owns the screen, so no landing title or bottom bar. */
    @Composable
    private fun Organiser(mode: String, title: String, save: String) {
        val pages = (0 until 7).map { ThumbnailPageModel(it, rotation = if (mode == "rotate" && it == 1) 90 else 0, selected = mode != "extract" || it in setOf(0, 3)) }
            .map { if (mode == "organize" && it.index == 2) it.copy(selected = false) else it }
        PdfToolsScreen(editorOpen = true, bottomBar = { Text("BOTTOM BAR SHOULD NOT SHOW") }, overlayContent = {
            Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), topBar = {
                OrganizerTopBar(
                    title = title, onClose = {}, canUndo = true, onUndo = {}, menuEnabled = true, menuOpen = false,
                    onMenuOpenChange = {}, menu = {}, saveLabel = save, saveEnabled = true, onSave = {}, showSave = false
                )
            }, bottomBar = {
                // As the real screen (UX audit 2026-12-19, item 4): Save is the bottom button, with the removed pages over it.
                val kept = pages.count { it.selected }
                com.example.scanpro.feature.tools.pages.OrganizerSaveBar(
                    label = com.example.scanpro.feature.tools.pages.organizerActionLabel(mode, kept, pages.size), enabled = true, onSave = {},
                    removedCount = if (mode == "organize") pages.size - kept else 0
                )
            }) { pad ->
                androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(pad)) {
                    // The real organiser's line over the pages (Rotate pages had none before 2026-12-16).
                    OrganizerHint(mode, extractsEverything = false)
                    ReorderablePageGrid(items = pages, key = { it.index }, onMove = { _, _ -> }, modifier = Modifier.weight(1f).fillMaxWidth()) { item, index, dragging ->
                        OrganizerPageCard(item = item, position = index + 1, thumbnail = page(item.index), mode = mode, isDragging = dragging,
                            // Organise shows two pages chosen (the fourth picked first); Extract numbers its pages in order.
                            picked = mode == "organize" && item.index in setOf(3, 0),
                            pickOrder = when (mode) {
                                "organize" -> listOf(3, 0).indexOf(item.index).takeIf { it >= 0 }?.plus(1)
                                "extract" -> if (item.selected) pages.take(index + 1).count { it.selected } else null
                                else -> null
                            },
                            onTogglePick = if (mode == "organize") ({}) else null,
                            onClick = {}, onPreview = {}, onMore = {})
                    }
                }
            }
        })
    }

    /** A drawn page: a heading and text lines reaching the corners, where the old controls covered it. */
    private fun page(n: Int): Bitmap {
        val bmp = Bitmap.createBitmap(360, 480, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.rgb(252, 251, 247))
        val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(40, 40, 50); textSize = 26f; isFakeBoldText = true }
        c.drawText("PAGE ${n + 1} HEADING", 14f, 34f, ink)
        val line = android.graphics.Paint().apply { color = android.graphics.Color.rgb(150, 150, 165) }
        var y = 60f
        while (y < 470f) { c.drawRect(14f, y, 346f - (y.toInt() * 7 % 90), y + 8f, line); y += 22f }
        return bmp
    }

    private fun shoot(name: String, beforeCapture: () -> Unit = {}, content: @Composable () -> Unit) {
        compose.setContent { ScanProTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) { content() } }
        repeat(6) {
            compose.mainClock.advanceTimeBy(500)
            compose.waitForIdle()
            Thread.sleep(150)
        }
        beforeCapture()
        repeat(3) { compose.mainClock.advanceTimeBy(500); compose.waitForIdle() }
        val image: Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "$name-${if (dark) "dark" else "light"}.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
