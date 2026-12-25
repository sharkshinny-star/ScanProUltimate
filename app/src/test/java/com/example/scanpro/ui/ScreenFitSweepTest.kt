package com.example.scanpro.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.work.KeptScan
import com.example.scanpro.feature.kept.KeptScansScreen
import com.example.scanpro.feature.qr.QrGeneratorScreen
import com.example.scanpro.feature.tools.ThreePagePdfRenderer
import com.example.scanpro.feature.tools.TOOL_SCREENS
import com.example.scanpro.feature.tools.ToolScreenFixture
import com.example.scanpro.feature.tools.edit.AnnotatePageImages
import com.example.scanpro.feature.tools.image.ImagesToPdfEditor
import com.example.scanpro.feature.tools.image.StraightenPagesEditor
import com.example.scanpro.feature.tools.pages.PdfPageOrganizerSheet
import com.example.scanpro.feature.tools.redact.RedactBoxesEditor
import com.example.scanpro.feature.trash.TrashScreen
import com.example.scanpro.feature.viewer.PdfViewerScreen
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The screens line up on every phone: each is shown at a window size and handed the bars a phone of that size reports
 * (three buttons 48 dp, gestures 24 dp, none; status bar 24 or 40 dp; on its side, the buttons on the right and the
 * camera cut-out on the left), at normal and at double text size. The main bottom button stands 8 to 16 dp above the
 * navigation bar, never under it; the top bar starts right under the status bar; no empty band of more than 24 dp lies
 * between a page and the bar under it; and on a wide window the button and the page keep a sensible width, centred.
 *
 * The bars are the ones a phone would report, handed to the window by the test: no maker's phone has been tried here.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h640dp-xhdpi", shadows = [ThreePagePdfRenderer::class])
internal class ScreenFitSweepTest(private val screen: String, private val width: Int, private val height: Int, private val fontScale: Float) {
    private class Bars(val name: String, val status: Int, val bottom: Int, val right: Int = 0, val cutTop: Int = 0, val cutLeft: Int = 0)

    companion object {
        private val ALL_SIZES = listOf(320 to 569, 360 to 640, 360 to 804, 393 to 873, 412 to 915, 600 to 960, 840 to 900, 1280 to 800, 804 to 360, 360 to 400)
        private val FEW_SIZES = listOf(320 to 569, 412 to 915, 804 to 360)

        /** The frames the app's screens are built from: every size. The rest are built on them: three sizes. */
        private val FRAMES = listOf("compress", "organiser", "merge", "redactBoxes", "HOME", "FILES", "TOOLS", "DOCUMENT", "REVIEW", "viewer", "SCAN_SAVED_SHEET")
        private val OTHERS = listOf("SETTINGS", "SAVING", "CHOOSE_A_FILE_SHEET", "imagesToPdfOrder", "straighten", "watermark", "trash", "kept", "qrGenerator", "nup", "officeToPdf", "redact", "enhanceImage")

        /** Pages whose content has no fixed bottom button of its own (tabs, a list to the foot, a floating button). */
        private val NO_BUTTON = setOf("HOME", "FILES", "TOOLS", "SETTINGS", "DOCUMENT", "REVIEW", "viewer", "SAVING", "trash", "kept", "qrGenerator", "SCAN_SAVED_SHEET", "CHOOSE_A_FILE_SHEET")

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}x{2} font={3}")
        fun params(): List<Array<Any>> {
            val only = System.getenv("SCANPRO_SWEEP_ONLY")?.split(",")
            fun of(screens: List<String>, sizes: List<Pair<Int, Int>>, font: Float) = screens.flatMap { s -> sizes.map { arrayOf<Any>(s, it.first, it.second, font) } }
            // Every combination with SCANPRO_SWEEP_FULL=1; the suite keeps the sizes where something can go wrong.
            val all = if (System.getenv("SCANPRO_SWEEP_FULL") == "1") of(FRAMES, ALL_SIZES, 1f) + of(FRAMES, FEW_SIZES, 2f) + of(OTHERS, FEW_SIZES, 1f) + of(OTHERS, listOf(320 to 569), 2f)
            else of(FRAMES, listOf(360 to 640, 804 to 360, 1280 to 800), 1f) + of(FRAMES + OTHERS, listOf(320 to 569), 2f)
            return all.filter { only == null || it[0] in only }
        }
    }

    @get:Rule(order = 0) val window = object : ExternalResource() {
        override fun before() {
            RuntimeEnvironment.setQualifiers("en-rUS-w${width}dp-h${height}dp-" + (if (width > height) "land" else "port") + "-xhdpi")
            RuntimeEnvironment.setFontScale(fontScale)
        }
    }
    @get:Rule(order = 1) val rule = Sweep.newRule()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val sideways get() = width > height && height < 480

    private fun bars(): List<Bars> = when {
        sideways -> listOf(Bars("buttons at the side", 24, 0, right = 48, cutLeft = 32), Bars("gestures", 24, 24, cutLeft = 32))
        // The upper half of a split screen has the status bar and no navigation bar; the lower half the other way round.
        height == 400 -> listOf(Bars("upper half", 24, 0), Bars("lower half, buttons", 0, 48))
        else -> listOf(Bars("buttons", 24, 48), Bars("gestures, tall status bar", 40, 24, cutTop = 40), Bars("no navigation bar", 24, 0))
    }

    @Test fun linesUp() {
        PDFBoxResourceLoader.init(app)
        val fixture = ToolScreenFixture(rule)
        val samples = Sweep.samples()
        Sweep.edgeToEdge(rule)
        rule.setContent { Shown(fixture, samples) }
        rule.waitForIdle(); Thread.sleep(200); Sweep.settle(rule)
        val found = linkedSetOf<String>()
        bars().forEach { bars ->
            Sweep.applyInsets(rule, bars.status, bars.bottom, bars.right, bars.cutTop, bars.cutLeft)
            check(bars).forEach { found += "$it [${bars.name}]" }
            shoot(bars.name)
        }
        System.getenv("SCANPRO_FIT_OUT")?.let { out -> if (found.isNotEmpty()) File(out).appendText(found.joinToString("") { "$screen\t${width}x$height\t$fontScale\t${it.replace('\n', ' ')}\n" }) }
        assertTrue("$screen at $width x $height, text ${fontScale}x:\n" + found.joinToString("\n"), found.isEmpty())
    }

    @Composable
    private fun Shown(fixture: ToolScreenFixture, samples: SweepSamples) {
        SweepScreen.entries.firstOrNull { it.name == screen }?.let { SweepContent(it, samples); return }
        ScanProTheme(themeMode = ThemeMode.LIGHT) {
            val white = remember { AnnotatePageImages { _, w -> Bitmap.createBitmap(w, w * 842 / 595, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) } } }
            val snackbar = remember { SnackbarHostState() }
            when (screen) {
                // As the Tools tab hosts it: the tab keeps clear of the system bars, the organiser does not again.
                "organiser" -> Scaffold { padding -> Box(Modifier.fillMaxSize().padding(padding)) { PdfPageOrganizerSheet(fixture.pdf, "delete", onClose = {}, onApply = { _, _, _ -> }) } }
                "redactBoxes" -> RedactBoxesEditor(fixture.pdf, onDismiss = {}, onConfirm = { _, _ -> }, images = white, imagePageCount = 2)
                "imagesToPdfOrder" -> ImagesToPdfEditor(listOf(fixture.picture, fixture.wide), { it.lastPathSegment.orEmpty() }, onDismiss = {}, onConfirm = {})
                "straighten" -> StraightenPagesEditor(fixture.pdf, onDismiss = {}, onConfirm = {}, images = white)
                "viewer" -> PdfViewerScreen(title = "Lease.pdf", pdfUri = fixture.pdf, onBack = {}, onShare = {}, onOpenTool = {})
                "trash" -> TrashScreen(
                    documents = samples.summaries.take(3).map { it.copy(isTrashed = true, trashedAt = System.currentTimeMillis()) },
                    busy = false, snackbarHostState = snackbar, onBack = {}, onRestore = {}, onDeleteForever = {}, onEmptyTrash = {}
                )
                "kept" -> KeptScansScreen(listOf(KeptScan("k1", samples.pageFiles, ScanMode.DOCUMENT, System.currentTimeMillis(), "Not enough storage")), snackbar, {}, {}, {}, {})
                "qrGenerator" -> QrGeneratorScreen(onBack = {}, render = { _, _, _ -> null }, canSaveToGallery = true, onOutput = { _, _, _ -> })
                else -> TOOL_SCREENS.getValue(screen).content(fixture)
            }
        }
    }

    private val density get() = app.resources.displayMetrics.density
    private fun SemanticsNode.box(): Rect = positionInRoot.let { Rect(it.x / density, it.y / density, (it.x + size.width) / density, (it.y + size.height) / density) }
    private fun SemanticsNode.flat(): List<SemanticsNode> = listOf(this) + children.flatMap { it.flat() }
    private fun SemanticsNode.words() = flat().flatMap { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.firstOrNull().orEmpty().take(40)
    private val SemanticsNode.scrolls get() = config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
    private val SemanticsNode.scrollsSideways get() = config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null

    private fun check(bars: Bars): List<String> {
        val found = mutableListOf<String>()
        // The topmost window: the sheet or the editor's own window when one is open.
        val root = rule.onAllNodes(isRoot()).fetchSemanticsNodes().maxBy { it.flat().size }
        if (root.size.width / density < width - 1f || root.size.height / density < height - 1f) return listOf("the window is ${root.size.width / density} x ${root.size.height / density} dp, not the whole screen")
        val nodes = root.flat()
        val floor = height - bars.bottom
        val fixed = nodes.filter { n -> n.config.getOrNull(SemanticsActions.OnClick) != null && n.size.width > 0 && n.size.height > 0 && generateSequence(n.parent) { it.parent }.none { it.scrolls } }
            .filterNot { it.box().let { b -> b.width >= width * 0.95f && b.height >= height * 0.8f } }
        assertTrue("$screen shows nothing to tap", nodes.any { it.config.getOrNull(SemanticsActions.OnClick) != null })
        fixed.forEach { n ->
            val b = n.box()
            if (b.bottom > floor + 0.5f && b.top < height) found += "under the navigation bar by ${(b.bottom - floor).toInt()} dp: ${n.words()}"
            if (b.top < maxOf(bars.status, bars.cutTop) - 0.5f && b.bottom > 0f) found += "under the status bar by ${(maxOf(bars.status, bars.cutTop) - b.top).toInt()} dp: ${n.words()}"
            // A chip further along a row that scrolls sideways is not under the bar, it is still to come.
            val along = generateSequence(n.parent) { it.parent }.any { it.scrollsSideways }
            if (b.right > width - bars.right + 0.5f && !along) found += "under the buttons at the side: ${n.words()}"
            if (b.left < bars.cutLeft - 0.5f && b.width < width * 0.9f) found += "under the camera cut-out at the side: ${n.words()}"
        }
        val isSheet = screen in setOf("SCAN_SAVED_SHEET", "CHOOSE_A_FILE_SHEET")
        if (!isSheet) {
            val top = nodes.filter { n -> n in fixed || n.config.getOrNull(SemanticsProperties.Text) != null && generateSequence(n.parent) { it.parent }.none { it.scrolls } }.filter { it.size.height > 0 }.minOfOrNull { it.box().top }
            if (top != null && top - bars.status > 20f && top < height / 3f) found += "the top bar starts ${(top - bars.status).toInt()} dp under the status bar"
        }
        val button = fixed.filter { it.box().let { b -> b.width >= minOf(width, 720) * 0.4f && b.top > height / 2f } }.maxByOrNull { it.box().bottom }
        if (screen !in NO_BUTTON) {
            if (button == null) found += "no main button in the lower half"
            else {
                val b = button.box()
                val gap = floor - b.bottom
                if (gap < 7.5f || gap > 16.5f) found += "the main button stands ${gap.toInt()} dp above the navigation bar: ${button.words()}"
                if (b.width > 721f) found += "the main button is ${b.width.toInt()} dp wide"
                val left = b.left - bars.cutLeft; val right = width - bars.right - b.right
                if (width >= 840 && kotlin.math.abs(left - right) > 40f) found += "the main button is not centred: ${left.toInt()} dp left, ${right.toInt()} dp right"
            }
        }
        // The page and the bar under it: the page's room must reach the bar.
        val page = nodes.filter { it.scrolls && it.size.width / density > width * 0.5f }.maxByOrNull { it.box().bottom }
        val bar = page?.let { p -> nodes.filter { n -> (n.config.getOrNull(SemanticsProperties.Text) != null || n.config.getOrNull(SemanticsActions.OnClick) != null) && n.size.height > 0 && n.box().top >= p.box().bottom - 0.5f && generateSequence(n.parent) { it.parent }.none { it.scrolls } }.minOfOrNull { it.box().top } }
        if (page != null) {
            val under = (bar ?: floor.toFloat()) - page.box().bottom
            // A page shorter than its room ends where it ends: only one that goes on must reach the bar.
            val goesOn = page.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { it.maxValue() > 0f } == true
            if (goesOn && under > 24.5f) found += "an empty band of ${under.toInt()} dp under the page"
            if (page.box().height < 72f) found += "only ${page.box().height.toInt()} dp left for the page"
        }
        return found
    }

    /** Pictures to look at, with SCANPRO_FIT_SHOTS naming a folder. */
    private fun shoot(state: String) {
        val dir = System.getenv("SCANPRO_FIT_SHOTS") ?: return
        runCatching {
            val image = Sweep.picture()
            File(dir).mkdirs()
            File(dir, "$screen-${width}x$height-$fontScale-${state.replace(Regex("[ ,]+"), "_")}.jpg").outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 70, it) }
        }
    }
}
