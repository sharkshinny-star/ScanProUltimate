package com.example.scanpro.feature.tools.kept

import android.content.ComponentName
import android.net.Uri
import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentDatabase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.feature.tools.HiltHostActivity
import com.example.scanpro.feature.tools.PdfToolsScreen
import com.example.scanpro.feature.tools.edit.FillScanViewModel
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ThemeMode
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowDialog

/** The "Continue editing" card on the real Tools screen: Continue, Remove, a missing original, and Undo after leaving. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi", application = HiltTestApplication::class)
class KeptWorkScreenHiltTest {
    private val hilt = HiltAndroidRule(this)
    private val registerHost = object : ExternalResource() {
        override fun before() {
            val app = ApplicationProvider.getApplicationContext<HiltTestApplication>()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, HiltHostActivity::class.java))
        }
    }
    private val rule = createAndroidComposeRule<HiltHostActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(hilt).around(registerHost).around(rule)

    @Inject lateinit var store: KeptWorkStore
    @Inject lateinit var db: DocumentDatabase
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var folderLock: FolderLock
    private val entries = listOf(FillEntry(0, 0.2f, 0.2f, 0.5f, 0.24f, "Ravi"))
    private lateinit var file: File

    @Before fun setUp() { hilt.inject(); PDFBoxResourceLoader.init(rule.activity) }

    private fun keep() {
        file = File(rule.activity.cacheDir, "kept_screen_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage()) }; doc.save(file) }
        store.put("k", KeptKind.FILL_SCAN, "fill_scan", Uri.fromFile(file).toString(), "Report.pdf", WorkDraft({ 1 }) { fillPayload(entries) })
        runBlocking { store.settle() }
    }

    private fun show() {
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { PdfToolsScreen(onOpenPdfViewer = { _, _ -> }) } }
        rule.waitUntil(20_000) { has(KEPT_CARD_TAG) }
    }

    private fun has(tag: String) = rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun press(tag: String) { rule.onAllNodes(hasTestTag(tag)).onFirst().performSemanticsAction(SemanticsActions.OnClick) }
    private fun fill() = ViewModelProvider(rule.activity)[FillScanViewModel::class.java]

    @Test fun continueOpensTheEditorWithTheWorkInIt() {
        keep(); show()
        assertTrue(rule.onAllNodes(hasText("Report.pdf", substring = true)).fetchSemanticsNodes().isNotEmpty())
        press(KEPT_CONTINUE_TAG)
        rule.waitUntil(20_000) { fill().state.value.uri != null }
        assertEquals(entries, fill().state.value.entries)
        rule.waitUntil(20_000) { !has(KEPT_CARD_TAG) }
    }

    /** Home's line goes to Tools, which then does what its own Keep editing button does (F1048). */
    @Test fun homesLineOpensTheWorkInTools() {
        keep()
        // No waiting for the card: it goes as soon as the work is opened.
        KeptContinueRequest.pending.value = "k"
        rule.setContent { ScanProTheme(themeMode = ThemeMode.LIGHT) { PdfToolsScreen(onOpenPdfViewer = { _, _ -> }) } }
        rule.waitUntil(20_000) { fill().state.value.uri != null }
        assertEquals(entries, fill().state.value.entries)
        org.junit.Assert.assertNull("asked for once", KeptContinueRequest.pending.value)
    }

    @Test fun aClosedLockedFolderKeepsItsScansNameOffTheCard() {
        val scan = ScanDocument(id = "locked", title = "Report", createdAt = 1, updatedAt = 1, pdfPath = "", pages = emptyList(), sizeBytes = 0, folderName = "Private")
        runBlocking(Dispatchers.IO) { db.saveDocument(scan); settings.setFolderLocked(FolderLock.key("Private"), true) }
        keep(); show()
        val named = hasText("Report.pdf", substring = true)
        rule.waitUntil(20_000) { rule.onAllNodes(hasText(rule.activity.getString(R.string.kept_private_name), substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, rule.onAllNodes(named).fetchSemanticsNodes().size)
        folderLock.unlockForSession("Private")
        rule.waitUntil(20_000) { rule.onAllNodes(named).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun leavingWithoutSavingCanBeUndoneAndIsThenKeptAgain() {
        keep(); show()
        press(KEPT_CONTINUE_TAG)
        rule.waitUntil(20_000) { fill().state.value.pageCount > 0 }
        rule.waitForIdle()
        rule.runOnUiThread { (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(20_000) { has("decision_discard") }
        press("decision_discard")
        rule.waitUntil(20_000) { fill().state.value.uri == null }
        val undo = hasText(rule.activity.getString(R.string.common_undo))
        rule.waitUntil(20_000) { rule.onAllNodes(undo).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("no card for work that was let go", !has(KEPT_CARD_TAG))
        rule.onAllNodes(undo).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(20_000) { fill().state.value.entries == entries }
    }

    @Test fun removeAsksOnceAndThenDeletes() {
        keep(); show()
        press(KEPT_REMOVE_TAG)
        rule.waitUntil(10_000) { has("kept_remove_confirm") }
        assertEquals("nothing is removed yet", 1, store.items.value.size)
        press("kept_remove_confirm")
        rule.waitUntil(10_000) { !has(KEPT_CARD_TAG) }
        runBlocking { store.settle() }
        assertTrue(!store.folder("k").exists())
    }

    @Test fun aMissingOriginalIsSaidAndTheWorkStays() {
        keep(); file.delete(); show()
        press(KEPT_CONTINUE_TAG)
        rule.waitUntil(10_000) { has("kept_choose_again") }
        assertNull(fill().state.value.uri)
        assertTrue("Fill scan has no copy to go on from", !has("kept_use_copy"))
        assertEquals(1, store.items.value.size)
    }
}
