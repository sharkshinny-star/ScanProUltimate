package com.example.scanpro.core.ui

import android.app.Application
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.tools.ToolFailureDialog
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.LinkSafety
import com.example.scanpro.scanner.ui.LinkPreviewDialog
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI-3 for the DecisionSheet (plan A4, R1-c): the Edit shell's unsaved-changes sheet, the camera's quit sheet, the tool
 * failure sheet and the link sheet, at 360 x 640 dp, text at 100 % and 200 %, English and Tamil. Every action must sit
 * whole inside the window and be at least 48 dp tall.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class DecisionSheetLayoutTest {
    @get:Rule val rule = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun host(fontScale: Float, tag: String, content: @Composable () -> Unit) = rule.setContent {
        val cfg = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        val ctx = app.createConfigurationContext(cfg)
        val base = LocalDensity.current
        CompositionLocalProvider(
            LocalContext provides ctx, LocalConfiguration provides cfg,
            LocalDensity provides Density(base.density, fontScale)
        ) { ScanProTheme(themeMode = ThemeMode.LIGHT) { content() } }
    }

    private fun checkTags(vararg tags: String) {
        rule.waitForIdle()
        for (t in tags) {
            val b = rule.onNodeWithTag(t).getUnclippedBoundsInRoot()
            assertTrue("$t at least 48 dp tall: $b", (b.bottom - b.top) >= 48.dp)
            assertTrue("$t inside the window: $b", b.left >= 0.dp && b.right <= 360.dp && b.top >= 0.dp && b.bottom <= 640.dp)
        }
    }


    // Compose rules cannot be re-hosted in one test, so each combination is its own test.
    private fun editExit(scale: Float, tag: String) {
        host(scale, tag) {
            UnsavedChangesSheet(body = androidx.compose.ui.res.pluralStringResource(com.example.scanpro.R.plurals.unsaved_body_pages, 2, 2, "A rather long report name 2026.pdf"), onSave = {}, onDiscard = {}, onKeepEditing = {})
        }
        checkTags("decision_save", "decision_keep", "decision_discard")
    }

    private fun quit(scale: Float, tag: String) {
        host(scale, tag) {
            DecisionSheet(
                title = androidx.compose.ui.res.stringResource(com.example.scanpro.R.string.scan_quit_title),
                body = androidx.compose.ui.res.pluralStringResource(com.example.scanpro.R.plurals.scan_quit_body_pages, 4, 4),
                actions = listOf(
                    DecisionAction(androidx.compose.ui.res.pluralStringResource(com.example.scanpro.R.plurals.scan_quit_save_pages, 4, 4), DecisionStyle.PRIMARY, "quit_save") {},
                    DecisionAction(androidx.compose.ui.res.stringResource(com.example.scanpro.R.string.scan_quit_discard), DecisionStyle.DESTRUCTIVE, "quit_discard") {}
                ),
                onDismiss = {}
            )
        }
        checkTags("quit_save", "quit_discard")
    }

    private fun failure(scale: Float, tag: String) {
        host(scale, tag) {
            ToolFailureDialog("Could not read this PDF. It may be damaged.", onRetry = {}, onChooseAnother = {}, onDismiss = {}, onRepair = {})
        }
        checkTags("failure_try_again", "failure_choose_another", "failure_repair", "failure_close")
    }

    private fun link(scale: Float, tag: String) {
        host(scale, tag) {
            LinkPreviewDialog(LinkSafety.check("https://example.com/a/very/long/path/that/keeps/going/and/going?with=query&and=more")!!, onOpen = {}, onCopy = {}, onDismiss = {})
        }
        checkTags("link_open", "link_copy")
    }

    @Test fun editExitEn1() = editExit(1f, "en")
    @Test fun editExitEn2() = editExit(2f, "en")
    @Test fun editExitTa1() = editExit(1f, "ta")
    @Test fun editExitTa2() = editExit(2f, "ta")
    @Test fun quitEn1() = quit(1f, "en")
    @Test fun quitEn2() = quit(2f, "en")
    @Test fun quitTa1() = quit(1f, "ta")
    @Test fun quitTa2() = quit(2f, "ta")
    @Test fun failureEn1() = failure(1f, "en")
    @Test fun failureEn2() = failure(2f, "en")
    @Test fun failureTa1() = failure(1f, "ta")
    @Test fun failureTa2() = failure(2f, "ta")
    @Test fun linkEn1() = link(1f, "en")
    @Test fun linkEn2() = link(2f, "en")
    @Test fun linkTa1() = link(1f, "ta")
    @Test fun linkTa2() = link(2f, "ta")
}
