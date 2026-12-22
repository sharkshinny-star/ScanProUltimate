package com.example.scanpro.feature.tools

import android.content.ComponentName
import android.graphics.Insets
import android.net.Uri
import android.view.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.ui.pressSystemBack
import com.example.scanpro.data.ToolResultsStore
import com.example.scanpro.feature.tools.edit.EDIT_MODE_BAR_TAG
import com.example.scanpro.feature.tools.edit.doc.DOC_SCREEN_TAG
import com.example.scanpro.feature.tools.pages.FivePagePdfRenderer
import com.example.scanpro.feature.tools.pages.ORGANIZER_SAVE_BAR_TAG
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * The owner's video: the list of tools showed for a moment while a tool's first page faded out over the editor, and again
 * when the editor closed; and Edit PDF was drawn under the "Tools" title with the bottom bar below it. The real Tools
 * screen with its real view model: while a tool fills the tab in any form there is no list, title or bottom bar in any
 * frame, and as soon as nothing does, the list is there (never a blank tab).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29], qualifiers = "w360dp-h640dp-xxhdpi", application = HiltTestApplication::class, shadows = [FivePagePdfRenderer::class])
class ToolsTabFilledHiltTest {
    private val hilt = HiltAndroidRule(this)
    private val registerHost = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<HiltTestApplication>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, HiltHostActivity::class.java))
            PDFBoxResourceLoader.init(app)
        }
    }
    private val compose = createAndroidComposeRule<HiltHostActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(hilt).around(registerHost).around(compose)

    @Inject lateinit var results: ToolResultsStore

    @Before fun inject() {
        hilt.inject()
        ToolsMemory.forgetForTests()
    }

    private var taken by mutableIntStateOf(0)
    private var returned = 0
    private var asked by mutableStateOf<ToolOpenRequest?>(null)

    private fun pdf(dir: File, name: String, password: String? = null): File = File(dir, name).also { file ->
        PDDocument().use { doc ->
            repeat(5) { doc.addPage(PDPage()) }
            if (password != null) doc.protect(StandardProtectionPolicy(password, password, AccessPermission()).apply { encryptionKeyLength = 128 })
            doc.save(file)
        }
    }

    private fun show(request: ToolOpenRequest? = null, returnTo: (() -> Unit)? = null) {
        asked = request
        compose.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfToolsScreen(
                    onOpenPdfViewer = { _, _ -> },
                    openRequest = asked.takeIf { taken == 0 },
                    onOpenRequestTaken = { taken++ },
                    returnTo = returnTo,
                    bottomBar = { Box(Modifier.testTag(BAR).fillMaxWidth().requiredHeight(80.dp)) }
                )
            }
        }
        compose.waitForIdle()
    }

    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun lists() = count(hasTestTag("tools-list"))
    private fun back() = compose.runOnUiThread { pressSystemBack(compose.activity) }

    /** With the clock stopped, frame by frame until [done]: nothing of the tools list is on screen in any of them. */
    private fun noListUntil(what: String, done: () -> Boolean) {
        var frame = 0
        val until = System.currentTimeMillis() + 30_000
        while (true) {
            assertEquals("$what, frame $frame: the tools list", 0, lists())
            assertEquals("$what, frame $frame: the bottom bar", 0, count(hasTestTag(BAR)))
            if (done()) return
            check(System.currentTimeMillis() < until) { "$what did not happen in $frame frames" }
            compose.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper()
            Thread.sleep(3)
            frame++
        }
    }

    /** What moves a second past [what]: the fades are over and still no list. */
    private fun stillNoList(what: String) { var frames = 0; noListUntil(what) { frames++ > 40 } }

    private fun openFirstPage(tool: String) {
        compose.onNodeWithTag("tools-list").performScrollToNode(hasTestTag("tile-$tool"))
        compose.onNodeWithTag("tile-$tool").performClick()
        compose.waitUntil(20_000) { count(hasTestTag("tool-pick-row")) == 1 }
    }

    private fun waitForList() = compose.waitUntil(20_000) { lists() == 1 }

    /** Opens [tool] on a recent file, closes it, and leaves its first page. [opened] says its editor or options page is up. */
    private fun openAndCloseWithoutTheList(tool: String, opened: () -> Boolean) {
        pdf(results.dir(), "Made earlier.pdf"); results.refresh()
        show()
        assertEquals(1, lists())
        openFirstPage(tool)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("tool-pick-row").performClick()
        noListUntil("$tool opens", opened)
        stillNoList("$tool is open")
        back()
        noListUntil("$tool closes to its first page") { count(hasTestTag("tool-page-file-step")) == 1 }
        stillNoList("the first page is back")
        back()
        compose.mainClock.autoAdvance = true
        waitForList()
        assertEquals(0, count(hasTestTag("tool-page-file-step")))
        compose.onNodeWithTag("tools-list").assertIsDisplayed()
        compose.onNodeWithTag(BAR).assertIsDisplayed()
    }

    @Test fun organiseIsNeverOverTheToolsList() = openAndCloseWithoutTheList("organize") { count(hasTestTag(ORGANIZER_SAVE_BAR_TAG)) == 1 }

    /** An options page in a window of its own: the window is there (a root besides the tab's) and the first page is gone. */
    @Test fun anOptionsPageIsNeverOverTheToolsList() =
        openAndCloseWithoutTheList("compress") { count(hasTestTag("tool-page-file-step")) == 0 && count(isRoot()) >= 2 }

    @Test fun editPdfIsNeverOverTheToolsList() = openAndCloseWithoutTheList("edit_pdf") { count(hasTestTag(DOC_SCREEN_TAG)) == 1 }

    /** A tool opened on a file from another screen shows no list first, and closing it goes back there. */
    @Test fun aHandedOverFileOpensWithoutTheListAndClosesToWhereItCameFrom() {
        val file = pdf(compose.activity.cacheDir, "handed.pdf")
        compose.mainClock.autoAdvance = false
        show(ToolOpenRequest("organize", Uri.fromFile(file)), returnTo = { returned++ })
        noListUntil("the handed-over file opens") { count(hasTestTag(ORGANIZER_SAVE_BAR_TAG)) == 1 }
        assertEquals(1, taken)
        back()
        noListUntil("it goes back") { returned == 1 }
        stillNoList("the other screen slides in")
    }

    /**
     * Wherever a password is asked for: cancelled with nothing to go back to, the list is shown, not an empty tab. A dialog
     * with a text field never goes idle here (BUILD_AND_TEST.md), so nothing is asked of the screen while it is up.
     */
    @Test @Config(shadows = [LockedPdfRenderer::class]) fun aCancelledPasswordShowsTheList() {
        val locked = pdf(compose.activity.cacheDir, "locked.pdf", password = "secret")
        show()
        compose.mainClock.autoAdvance = false
        asked = ToolOpenRequest("split", Uri.fromFile(locked))
        framesUntil("the password dialog") { ShadowDialog.getLatestDialog()?.isShowing == true }
        val dialog = ShadowDialog.getLatestDialog()
        back()
        framesUntil("the dialog closed") { !dialog.isShowing }
        compose.mainClock.autoAdvance = true
        waitForList()
        assertEquals(1, count(isRoot()))
        compose.onNodeWithTag("tools-list").assertIsDisplayed()
    }

    private fun framesUntil(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 30_000
        while (!done()) {
            check(System.currentTimeMillis() < until) { what }
            compose.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper()
            Thread.sleep(3)
        }
    }

    /** A file that cannot be opened: once its message is closed, the list is shown. */
    @Test fun aFailedOpenShowsTheList() {
        val broken = File(compose.activity.cacheDir, "broken.pdf").apply { writeText("not a PDF at all") }
        show(ToolOpenRequest("fill", Uri.fromFile(broken)))
        compose.waitUntil(30_000) { count(isRoot()) >= 2 || lists() == 1 }
        if (lists() == 0) back()
        waitForList()
    }

    /** The bars' insets as a phone sends them: a 24 dp status bar and a 48 dp navigation bar. */
    private fun sendInsets() {
        // This asks for the (empty) insets again, so it is done and over before the real ones are sent.
        compose.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false) }
        compose.waitForIdle()
        compose.runOnUiThread {
            compose.activity.window.decorView.dispatchApplyWindowInsets(
                WindowInsets.Builder()
                    .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 24 * 3, 0, 0))
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48 * 3)).build()
            )
        }
        compose.waitForIdle()
    }

    /** Edit PDF is drawn in the tab: it has all of it, with the status bar's height taken once. */
    private fun editPdfHasTheWholeScreen() {
        show(ToolOpenRequest("edit_pdf", Uri.fromFile(pdf(compose.activity.cacheDir, "letter.pdf"))))
        compose.waitUntil(30_000) { count(hasTestTag(EDIT_MODE_BAR_TAG)) == 1 }
        sendInsets()
        assertEquals("the Tools title", 0, count(hasText(compose.activity.getString(R.string.tools_screen_title))))
        assertEquals("the bottom bar", 0, count(hasTestTag(BAR)))
        assertEquals(0, lists())
        val screen = compose.onNodeWithTag(DOC_SCREEN_TAG).getUnclippedBoundsInRoot()
        val bar = compose.onNodeWithTag(EDIT_MODE_BAR_TAG).getUnclippedBoundsInRoot()
        assertEquals("starts under the status bar: $screen", 24f, screen.top.value, 0.5f)
        assertTrue("its bar starts right under the status bar, not a second one lower: $bar", bar.top.value in 23.5f..33f)
        assertEquals("ends above the navigation bar, with nothing left of the hidden bottom bar: $screen", 640f - 48f, screen.bottom.value, 0.5f)
        assertEquals(360f, (screen.right - screen.left).value, 0.5f)
    }

    @Test @Config(sdk = [35]) fun editPdfHasTheWholeScreenInEnglish() = editPdfHasTheWholeScreen()
    @Test @Config(sdk = [35], fontScale = 2f) fun editPdfHasTheWholeScreenInEnglishAtDoubleText() = editPdfHasTheWholeScreen()
    @Test @Config(sdk = [35], qualifiers = "ta-w360dp-h640dp-xxhdpi") fun editPdfHasTheWholeScreenInTamil() = editPdfHasTheWholeScreen()
    @Test @Config(sdk = [35], qualifiers = "ta-w360dp-h640dp-xxhdpi", fontScale = 2f) fun editPdfHasTheWholeScreenInTamilAtDoubleText() = editPdfHasTheWholeScreen()

    private companion object { const val BAR = "bottom-bar" }
}
