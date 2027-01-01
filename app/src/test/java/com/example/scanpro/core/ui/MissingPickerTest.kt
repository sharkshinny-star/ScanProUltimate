package com.example.scanpro.core.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.SAVE_SHEET_SAVE_TAG
import com.example.scanpro.feature.tools.edit.WatermarkEditor
import com.example.scanpro.feature.viewer.MarkupSaveFlow
import com.example.scanpro.feature.viewer.ViewerMarkup
import com.example.scanpro.feature.viewer.ViewerMarkupSaver
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

/**
 * Phones where the Files app is missing or turned off: the picker and save buttons say that no app was found instead of
 * closing ScanPro. The registry here throws as Android does when nothing answers the intent.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-xxhdpi")
class MissingPickerTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var asked = 0

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private val noApps = object : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked++
                throw ActivityNotFoundException("No Activity found to handle Intent")
            }
        }
    }

    private fun show(content: @Composable () -> Unit) =
        rule.setContent { CompositionLocalProvider(LocalActivityResultRegistryOwner provides noApps) { ScanProTheme { content() } } }

    private fun pdf(): File {
        val file = File(context.cacheDir, "missing_picker_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage()); doc.save(file) }
        return file
    }

    private fun tap(matcher: SemanticsMatcher) {
        rule.waitUntil(20_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(matcher).performClick()
        rule.waitForIdle()
    }

    private fun button(label: Int) = hasText(context.getString(label)) and hasClickAction()

    private fun assertExplained() {
        assertEquals("the picker was asked for", 1, asked)
        assertEquals(context.getString(R.string.core_no_app_found), ShadowToast.getTextOfLatestToast())
    }

    @Test fun importingASignaturePhotoExplains() {
        show { SignatureLibrarySheet(emptyList(), null, { false }, {}, {}, {}, {}, { _, _ -> }, {}) }
        tap(button(R.string.sign_lib_import))
        assertExplained()
    }

    @Test fun choosingAWatermarkPictureExplains() {
        val uri = Uri.fromFile(pdf())
        show { WatermarkEditor(uri, onDismiss = {}, onConfirm = {}) }
        tap(button(R.string.add_image_kind_picture))
        tap(hasTestTag("wm_choose_picture"))
        assertExplained()
    }

    @Test fun savingAMarkedUpCopyToTheDeviceExplains() {
        val uri = Uri.fromFile(pdf())
        val markup = ViewerMarkup()
        markup.active = true
        markup.add(markup.newStroke(0, listOf(0.1f, 0.1f, 0.3f, 0.2f, 0.5f, 0.1f)))
        show {
            var requested by remember { mutableStateOf(true) }
            MarkupSaveFlow(
                markup = markup, pdfUri = uri, openedFile = null, password = null, title = "report.pdf",
                pageSizePt = { 612f to 792f }, sheetRequested = requested, onSheetDismiss = { requested = false },
                snackbar = remember { SnackbarHostState() }, onFinished = { markup.reset() },
                saverFor = { ViewerMarkupSaver(it, { file -> file }) }
            )
        }
        tap(hasTestTag(SAVE_SHEET_SAVE_TAG))
        tap(button(R.string.viewer_mk_save_device))
        assertExplained()
    }

    /** Every file, folder and photo picker (Split's "Save all" too) opens through [launchOrExplain], or catches the failure itself. */
    @Test fun noPickerIsLaunchedWithoutACatch() {
        val declared = Regex(
            """va[lr] (\w+)\s*=\s*(?:rememberLauncherForActivityResult|registerForActivityResult)\(\s*(?:contract\s*=\s*)?(?:ActivityResultContracts\.)?""" +
                """(?:GetContent|GetMultipleContents|OpenDocument|OpenMultipleDocuments|OpenDocumentTree|CreateDocument|PickVisualMedia|PickMultipleVisualMedia)\("""
        )
        var pickers = 0
        val bare = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val source = file.readText()
            val names = declared.findAll(source).map { it.groupValues[1] }.toSet()
            pickers += names.size
            source.lines().filter { line -> names.any { Regex("""\b$it\.launch\(""").containsMatchIn(line) } && "runCatching" !in line }
                .map { "${file.name}: ${it.trim()}" }
        }.toList()
        assertTrue("the pickers were found in the source ($pickers)", pickers > 20)
        assertEquals(emptyList<String>(), bare)
    }
}
