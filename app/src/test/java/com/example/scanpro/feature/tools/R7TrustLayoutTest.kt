package com.example.scanpro.feature.tools

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.data.BackupFile
import com.example.scanpro.data.BackupPreview
import com.example.scanpro.data.DuplicateChoice
import com.example.scanpro.feature.settings.FolderRestoreSheet
import com.example.scanpro.feature.settings.RESTORE_CONFIRM_TAG
import com.example.scanpro.feature.tools.convert.FILE_INFO_CONFIRM_TAG
import com.example.scanpro.feature.tools.convert.FILE_INFO_STAGE_ALL_TAG
import com.example.scanpro.feature.tools.convert.FILE_INFO_STAGE_PERSONAL_TAG
import com.example.scanpro.feature.tools.convert.FileInfoScreen
import com.example.scanpro.feature.tools.convert.SanitisePdfContent
import com.example.scanpro.feature.tools.convert.SanitiseScan
import com.example.scanpro.imaging.PdfSanitiseTools
import com.example.scanpro.imaging.PdfSanitiseTools.Category
import com.example.scanpro.imaging.ProtectRequest
import com.example.scanpro.imaging.metadata.DetectedFormat
import com.example.scanpro.imaging.metadata.FileFamily
import com.example.scanpro.imaging.metadata.FileMetadata
import com.example.scanpro.imaging.metadata.MetaField
import com.example.scanpro.imaging.metadata.MetaGroup
import com.example.scanpro.imaging.metadata.MetadataAbilities
import com.example.scanpro.imaging.metadata.MetadataEdit
import com.example.scanpro.imaging.metadata.Sensitivity
import com.example.scanpro.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI-3 for R7-a: Protect (T8), Sanitise (T24), File info (T4) and the folder restore summary (H12) at 360 x 640. */
internal abstract class R7TrustLayoutChecks {
    /** The word that says some apps ignore the limits, in this test's language. */
    protected open val ignoreWord = "ignore"
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val uri = Uri.parse("file:///nowhere/report.pdf")

    @Composable
    private fun Screen(fontScale: Float, content: @Composable () -> Unit) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) { content() }
        }
    }

    private fun SemanticsNodeInteraction.assertInside(): SemanticsNodeInteraction {
        val b = getUnclippedBoundsInRoot()
        assertTrue("$b outside 360 x 640", b.left >= (-0.5).dp && b.right <= 360.5.dp && b.bottom <= 640.5.dp)
        return this
    }

    private fun action() = rule.onNodeWithTag("tool-page-action")

    private fun checkButton() {
        val b = action().assertIsDisplayed().assertInside().getUnclippedBoundsInRoot()
        assertTrue("button ${b.height}", b.height >= 48.dp)
    }

    private fun checkWholeText(text: String) {
        val node = rule.onNodeWithText(text, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertInside()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertFalse("cut: $text", layout.hasVisualOverflow || layout.isLineEllipsized(layout.lineCount - 1))
        val card = rule.onNodeWithTag(PROTECT_RESTRICT_CARD_TAG).getUnclippedBoundsInRoot()
        val b = node.getUnclippedBoundsInRoot()
        assertTrue("$b outside card $card", b.top >= card.top && b.bottom <= card.bottom && b.right <= card.right)
    }

    protected fun protect(fontScale: Float) {
        var request: ProtectRequest? = null
        rule.setContent {
            Screen(fontScale) {
                PasswordDialog(isProtect = true, onDismiss = {}, onConfirmProtect = { request = it }, onConfirm = { error("plain confirm") })
            }
        }
        rule.onNodeWithTag(PROTECT_OPEN_CARD_TAG).performScrollTo().assertIsDisplayed().assertInside()
        rule.onNodeWithTag(PROTECT_RESTRICT_CARD_TAG).performScrollTo().assertIsDisplayed().assertInside()
        assertTrue(rule.onNodeWithTag(PROTECT_RESTRICT_CARD_TAG).getUnclippedBoundsInRoot().height >= 48.dp)
        checkButton()
        // The limits are only a request to other apps: the card says so before it is ticked, with no line cut.
        val limits = context.getString(R.string.r7_protect_option_restrict_example)
        assertTrue(limits, ignoreWord in limits)
        val tour = context.getString(R.string.tour_protect_restrict_body)
        assertTrue(tour, ignoreWord in tour)
        rule.onNodeWithTag(PROTECT_RESTRICT_CARD_TAG).assertIsOff()
        rule.onNodeWithText(context.getString(R.string.r7_protect_restrict_note)).assertDoesNotExist()
        listOf(context.getString(R.string.r7_protect_option_restrict), limits).forEach { checkWholeText(it) }
        // Restrictions only: one password, used as the owner password; the file opens without one.
        rule.onNodeWithTag(PROTECT_OPEN_CARD_TAG).performScrollTo().performClick()
        action().assertIsNotEnabled()
        rule.onNodeWithTag(PROTECT_RESTRICT_CARD_TAG).performScrollTo().performClick()
        rule.onNodeWithText(context.getString(R.string.r7_protect_restrict_note)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(TOOL_PASSWORD_FIELD_TAG).performScrollTo().performTextInput("owner-secret-1")
        rule.onNodeWithTag(TOOL_PASSWORD_CONFIRM_FIELD_TAG).performScrollTo().performTextInput("owner-secret-1")
        action().assertIsEnabled().performClick()
        assertEquals(ProtectRequest(openPassword = null, permissionsPassword = "owner-secret-1"), request)
        // Both: a second, different password for the permissions.
        request = null
        rule.onNodeWithTag(PROTECT_OPEN_CARD_TAG).performScrollTo().performClick()
        rule.onNodeWithTag(TOOL_PERMISSIONS_FIELD_TAG).performScrollTo().assertInside().performTextInput("perm-secret-2")
        rule.onNodeWithTag(TOOL_PERMISSIONS_CONFIRM_FIELD_TAG).performScrollTo().assertInside().performTextInput("perm-secret-2")
        checkButton()
        action().performClick()
        assertEquals(ProtectRequest(openPassword = "owner-secret-1", permissionsPassword = "perm-secret-2"), request)
    }

    protected fun sanitise(fontScale: Float) {
        val findings = PdfSanitiseTools.Findings(
            counts = mapOf(Category.METADATA to 4, Category.ATTACHMENTS to 1, Category.LINKS to 2),
            earlierVersions = 0,
            pageCount = 1,
            examples = mapOf(
                Category.METADATA to listOf(PdfSanitiseTools.Example("Author", "J. Smith"), PdfSanitiseTools.Example("Creator", "Word")),
                Category.ATTACHMENTS to listOf(PdfSanitiseTools.Example("", "notes.txt"))
            )
        )
        var chosen: Set<Category>? = null
        rule.setContent { Screen(fontScale) { SanitisePdfContent(uri, SanitiseScan.Found(findings), onDismiss = {}, onConfirm = { chosen = it }) } }
        val author = context.getString(R.string.r7_sanitise_example, context.getString(R.string.meta_field_author), "J. Smith")
        rule.onNodeWithText(author).performScrollTo().assertIsDisplayed().assertInside()
        rule.onNodeWithText(context.getString(R.string.r7_sanitise_example, context.getString(R.string.meta_field_created_with), "Word")).assertExists()
        rule.onNodeWithText("notes.txt").performScrollTo().assertIsDisplayed()
        // Ticked by default: details (4) and attachments (1), so the button says 5.
        val five = context.resources.getQuantityString(R.plurals.r7_sanitise_action_count, 5, 5)
        action().assertIsDisplayed()
        rule.onNode(hasText(five)).assertExists()
        checkButton()
        action().performClick()
        assertEquals(setOf(Category.METADATA, Category.ATTACHMENTS), chosen)
    }

    protected fun fileInfo(fontScale: Float) {
        val fields = listOf(
            MetaField("file.name", MetaGroup.FILE, "Name", "report.pdf"),
            MetaField("pdf.title", MetaGroup.DOCUMENT, "Title", "Quarterly plan", editable = true),
            MetaField("pdf.author", MetaGroup.DOCUMENT, "Author", "J. Smith", editable = true, sensitivity = Sensitivity.PERSONAL, source = "PDF"),
            MetaField("pdf.xmp", MetaGroup.TAGS, "XMP metadata", "Present", sensitivity = Sensitivity.PERSONAL, source = "XMP"),
            MetaField("pdf.pages", MetaGroup.CONTENTS, "Pages", "3", source = "PDF")
        )
        val meta = FileMetadata(
            "report.pdf", DetectedFormat(FileFamily.PDF, "PDF", "pdf", "application/pdf"), 1000, fields,
            MetadataAbilities(canEdit = true, canRemovePersonal = true, canRemoveAll = true)
        )
        var saved: MetadataEdit? = null
        rule.setContent { Screen(fontScale) { FileInfoScreen(FileInfoSession(uri, meta), onDismiss = {}, onSave = { saved = it }, onExport = {}) } }
        // Tapping a chip writes nothing; it stages.
        rule.onNodeWithTag(FILE_INFO_STAGE_PERSONAL_TAG).performScrollTo().assertInside().performClick()
        rule.waitForIdle()
        assertNull(saved)
        val two = context.resources.getQuantityString(R.plurals.meta_action_save_changes, 2, 2)
        rule.onNode(hasText(two)).assertExists()
        // Remove all (destructive) stages title and author and XMP: 3 fields, not the file's name or page count.
        rule.onNodeWithTag(FILE_INFO_STAGE_ALL_TAG).performScrollTo().assertInside().performClick()
        val three = context.resources.getQuantityString(R.plurals.meta_action_save_changes, 3, 3)
        rule.onNode(hasText(three)).assertExists()
        checkButton()
        action().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.r7_meta_remove_title, 3, 3)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.r7_meta_before_after, 5, 2), substring = true).assertExists()
        assertNull(saved)
        rule.onNodeWithTag(FILE_INFO_CONFIRM_TAG).performScrollTo().assertIsDisplayed().assertInside().performClick()
        rule.waitForIdle()
        assertEquals(MetadataEdit(removePersonal = true, removeAll = true), saved)
    }

    protected fun restoreSummary(fontScale: Float) {
        val files = List(42) { BackupFile(Uri.parse("file:///b/$it.scanpro"), "Doc $it.scanpro", 4_500_000L) }
        val preview = BackupPreview(files, 42 * 4_500_000L, createdAt = 1_797_076_800_000L, documents = 42, duplicates = 5)
        var picked: DuplicateChoice? = null
        rule.setContent { Screen(fontScale) { FolderRestoreSheet(preview, onConfirm = { picked = it }, onDismiss = {}) } }
        rule.waitForIdle()
        rule.onNodeWithText(context.resources.getQuantityString(R.plurals.r7_restore_summary_duplicates, 5, 5)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.r7_restore_replace)).performScrollTo().assertInside().performClick()
        val confirm = rule.onNodeWithTag(RESTORE_CONFIRM_TAG).performScrollTo().assertIsDisplayed().assertInside()
        assertTrue(confirm.getUnclippedBoundsInRoot().height >= 48.dp)
        confirm.performClick()
        assertEquals(DuplicateChoice.REPLACE, picked)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
internal class R7TrustLayoutTest : R7TrustLayoutChecks() {
    @Test fun protectAtNormalText() = protect(1f)
    @Test fun protectAtDoubleText() = protect(2f)
    @Test fun sanitiseAtNormalText() = sanitise(1f)
    @Test fun sanitiseAtDoubleText() = sanitise(2f)
    @Test fun fileInfoAtNormalText() = fileInfo(1f)
    @Test fun fileInfoAtDoubleText() = fileInfo(2f)
    @Test fun restoreSummaryAtNormalText() = restoreSummary(1f)
    @Test fun restoreSummaryAtDoubleText() = restoreSummary(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ta-w360dp-h640dp-xxhdpi")
internal class R7TrustTamilLayoutTest : R7TrustLayoutChecks() {
    override val ignoreWord = "புறக்கணி"
    @Test fun protectAtNormalText() = protect(1f)
    @Test fun protectAtDoubleText() = protect(2f)
    @Test fun sanitiseAtNormalText() = sanitise(1f)
    @Test fun sanitiseAtDoubleText() = sanitise(2f)
    @Test fun fileInfoAtNormalText() = fileInfo(1f)
    @Test fun fileInfoAtDoubleText() = fileInfo(2f)
    @Test fun restoreSummaryAtNormalText() = restoreSummary(1f)
    @Test fun restoreSummaryAtDoubleText() = restoreSummary(2f)
}
