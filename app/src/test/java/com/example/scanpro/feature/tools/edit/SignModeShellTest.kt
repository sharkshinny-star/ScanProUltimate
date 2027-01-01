package com.example.scanpro.feature.tools.edit

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** W2-C on the real Edit PDF screen: the Sign chip, Save following the stamps, and leaving Sign with stamps written. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class SignModeShellTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val sessions = mutableListOf<EditPdfSessionViewModel>()
    private val annotators = mutableListOf<AnnotatePdfViewModel>()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @After fun tearDown() {
        sessions.forEach { it.close() }
        annotators.forEach { it.close() }
        ShadowLooper.idleMainLooper()
    }

    private fun pdf(): File = File(context.cacheDir, "signshell_${System.nanoTime()}.pdf").also { file ->
        PDDocument().use { doc -> repeat(2) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
    }

    private fun signatureFile(): File = File(context.cacheDir, "signshell_sig_${System.nanoTime()}.png").also { file ->
        Bitmap.createBitmap(300, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }.let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun signIsInTheModeBarSaveFollowsTheStampsAndLeavingWritesThem() {
        val session = EditPdfSessionViewModel(context, SavedStateHandle()).also { sessions += it }
        val annotate = AnnotatePdfViewModel(context, SavedStateHandle()).also { annotators += it }
        val textEditor = EditPdfTextViewModel(SavedStateHandle())
        session.start(Uri.fromFile(pdf()), EditMode.SIGN)
        rule.setContent { MaterialTheme { EditPdfShell(session, textEditor, annotate, "Letter", onSave = { _, _, _ -> }, onClosed = {}) } }
        rule.waitForIdle()
        rule.onNodeWithTag("edit_mode_SIGN").assertIsSelected()
        rule.onNodeWithTag(SIGN_TOOLS_TAG).assertExists()
        rule.onNodeWithTag(EDIT_SAVE_TAG).assertIsNotEnabled()

        session.sign.addSaved(signatureFile())
        val until = System.currentTimeMillis() + 30_000
        while (session.sign.state.value.armed == null) {
            check(System.currentTimeMillis() < until) { "no stamp" }
            ShadowLooper.idleMainLooper(); Thread.sleep(15)
        }
        session.sign.place(1, 0.5f, 0.7f, 1.414f)
        rule.waitForIdle()
        rule.onNodeWithTag(EDIT_SAVE_TAG).assertIsEnabled()

        // By action, not by touch: with Sign chosen the bar is scrolled to it, and the Mark up chip is partly off the left edge.
        rule.onNodeWithTag("edit_mode_MARK_UP").performSemanticsAction(SemanticsActions.OnClick)
        val limit = System.currentTimeMillis() + 60_000
        while (session.state.value?.segments?.size != 1) {
            check(System.currentTimeMillis() < limit) { "the stamps were not written: mode=${session.state.value?.mode} busy=${session.busy.value} failure=${session.failure.value.takeIf { it != 0 }?.let(context::getString)}" }
            ShadowLooper.idleMainLooper(); Thread.sleep(15)
        }
        rule.waitForIdle()
        assertEquals(EditorKind.SIGN, session.state.value!!.segments.single().kind)
        assertEquals(EditMode.MARK_UP, session.state.value!!.mode)
        assertEquals(true, session.sign.state.value.isEmpty)
    }
}
