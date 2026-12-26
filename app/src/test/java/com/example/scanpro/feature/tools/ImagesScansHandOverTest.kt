package com.example.scanpro.feature.tools

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.phonepdfs.PhoneFilesToTools
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ScanSessionClaims
import com.example.scanpro.scanner.scannerSessionRoot
import com.example.scanpro.work.KeptScanStore
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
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

/**
 * On the real Tools screen: camera pages already among the pictures of Images to PDF are listed under "Unsaved scans" at
 * once when a file from another screen closes that editor. They used to stay held, so not listed, until a restart.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = HiltTestApplication::class)
class ImagesScansHandOverTest {
    private val hilt = HiltAndroidRule(this)
    private val registerHost = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<HiltTestApplication>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, HiltHostActivity::class.java))
        }
    }
    private val rule = createAndroidComposeRule<HiltHostActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(registerHost).around(rule)

    private var scanned by mutableStateOf<ToolScanPages?>(null)
    private val root get() = scannerSessionRoot(rule.activity)

    @Before fun setUp() { hilt.inject(); clear() }
    @After fun clear() {
        PhoneFilesToTools.pending.value = null
        ScanSessionClaims.clearForTests()
        scannerSessionRoot(ApplicationProvider.getApplicationContext()).deleteRecursively()
    }

    private fun picture(file: File): Uri {
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(file)
    }

    private fun has(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun pages(n: Int) = rule.onAllNodes(hasText(rule.activity.resources.getQuantityString(R.plurals.core_pages, n, n), substring = true))
        .fetchSemanticsNodes().isNotEmpty()
    private fun listed() = KeptScanStore.collect(root, emptySet(), ScanSessionClaims.sessions.value).map { it.id }

    @Test fun pagesAlreadyAddedAreListedWhenAnotherRequestClosesTheEditor() {
        rule.setContent {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                PdfToolsScreen(onOpenPdfViewer = { _, _ -> }, onScanForTool = {}, scannedPages = scanned, onScannedPagesTaken = { scanned = null })
            }
        }
        val mine = picture(File(rule.activity.cacheDir, "mine.jpg"))
        PhoneFilesToTools.pending.value = PhoneFilesToTools.Request(PhoneFilesToTools.IMAGES_TO_PDF, listOf(mine))
        rule.waitUntil(20_000) { pages(1) }

        // As the camera screen leaves it after Done: the photo on disk, its session still held.
        val photo = picture(File(root, "$SESSION/raw_0.jpg"))
        ScanSessionClaims.claim(SESSION, ScanSessionClaims.SCREEN)
        scanned = ToolScanPages(listOf(photo), listOf(CropQuad.DEFAULT), listOf(PageFilter.ORIGINAL), listOf(null))
        rule.waitUntil(20_000) { pages(2) }
        rule.waitForIdle()
        assertEquals("still in use here", emptyList<String>(), listed())

        PhoneFilesToTools.pending.value = PhoneFilesToTools.Request(PhoneFilesToTools.MERGE, listOf(mine, mine))
        rule.waitUntil(20_000) { has("decision_discard") }
        rule.onAllNodes(hasTestTag("decision_discard")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(20_000) { !has("decision_discard") }

        val deadline = System.currentTimeMillis() + 10_000
        while (listed().isEmpty() && System.currentTimeMillis() < deadline) { rule.waitForIdle(); Thread.sleep(20) }
        assertEquals(listOf(SESSION), listed())
    }

    private companion object { const val SESSION = "images-scan" }
}
