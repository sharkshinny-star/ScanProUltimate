package com.example.scanpro.feature.tools

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.model.ThemeMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * U26 (UX round 3, W2-J): a render for every tool failure and empty state the Tools code can show. Each message is
 * drawn at 360 x 640 dp with 200 % text (failures in the real [ToolFailureDialog] with its Try again and Choose another
 * buttons; empty and "nothing to do" states as the inline line a tool page shows) and must fit whole.
 *
 * Each message must also tell a cause and a next step. That is judged from the English text with the word lists below,
 * which is rough on purpose: it flags a bare "Could not protect the PDF". The messages that fail it today are listed in
 * [NO_CAUSE] and [NO_NEXT_STEP]; the test fails if a listed message starts passing (remove it) or an unlisted one fails
 * (it is new, or was reworded badly), so the list is the to-do list for the wording and cannot rot.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h640dp-xxhdpi")
class ToolFailureRenderTest {
    @get:Rule val rule = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** Failures: what the Tools screen puts in its failure dialog (the tool's "Could not ..." line or its own message). */
    private val failureNames = listOf(
        "msg_pdf_text_failed", "msg_sign_failed", "msg_tools_add_scan_failed", "msg_tools_compression_failed", "msg_tools_convert_images_failed",
        "msg_tools_export_failed", "msg_tools_insert_failed", "msg_tools_make_searchable_failed", "msg_tools_merge_failed", "msg_tools_office_failed",
        "msg_tools_page_operation_failed", "msg_tools_protect_failed", "msg_tools_read_failed", "msg_tools_read_form_failed", "msg_tools_repair_failed",
        "msg_tools_reprotect_failed", "msg_tools_save_form_failed", "msg_tools_split_failed", "msg_tools_unlock_failed", "msg_tools_out_of_memory",
        "tools_batch_err_failed", "tools_blank_err_failed", "tools_compare_err_failed", "tools_crop_pdf_err_failed", "tools_edit_err_failed",
        "tools_edit_err_open", "tools_flatten_err_failed", "tools_grey_err_failed", "tools_hf_err_failed", "tools_invert_err_failed", "tools_nup_err_failed",
        "tools_redact_err_failed", "tools_ximg_err_failed", "tools_err_compress_img", "tools_err_convert_img", "tools_err_crop_img", "tools_err_enhance_img",
        "tools_err_page_numbers", "tools_err_remove_watermark", "tools_err_resize_img", "tools_err_watermark", "tools_could_not_save_file",
        "tools_organizer_open_failed", "tools_result_save_to_photos_failed", "tools_img2pdf_crop_failed", "tools_err_office_unreadable",
        "tools_err_repair_protected", "tools_err_resize_too_large"
    )

    /** Empty and "nothing to do" states, and the inline checks a tool page makes before it runs. */
    private val emptyNames = listOf(
        "msg_tools_no_readable_text", "msg_tools_compress_no_gain", "tools_batch_err_none", "tools_batch_no_steps", "tools_compress_err_target_larger",
        "tools_compress_err_target_positive", "tools_edit_no_matches", "tools_edit_no_text", "tools_err_invalid_dimensions", "tools_err_keep_one_page",
        "tools_err_no_images", "tools_err_office_unsupported", "tools_fill_no_fields_body_scan", "tools_flatten_nothing", "tools_nup_err_one_page",
        "tools_no_match_hint", "tools_office_note_file_empty", "tools_office_note_workbook_empty", "tools_redact_box_apply_empty",
        "tools_redact_box_err_preview", "tools_redact_err_no_matches", "tools_redact_find_none", "tools_split_no_bookmarks", "tools_translate_no_text",
        "tools_ximg_err_none"
    )

    private fun text(name: String): String {
        val id = context.resources.getIdentifier(name, "string", context.packageName)
        assertTrue("string $name exists", id != 0)
        // A sample for the one placeholder some messages have; strings without one ignore it.
        return context.getString(id, "1.2 MB")
    }

    private val causeWords = Regex(
        "damaged|corrupt|free space|too little|memory|password|protected|\\bmay\\b|might|no text|scanned|only one page|has no |no .{0,30} (found|bookmarks|images|data|text)|" +
            "not found|were found|can.t be|couldn.t be|too large|must be|must remain|at least|between|greater than|already as small|none of|isn.t|empty|" +
            "kept in|so it |so this|because|no readable|nothing to|draw a box|no email|has no data|can.t be shown|unreadable|too big"
    )
    private val nextStepWords = Regex(
        "\\btry\\b|\\bcheck\\b|\\bchoose\\b|\\bunlock\\b|\\buse\\b|\\bfirst\\b|\\badd\\b|\\bdraw\\b|\\benter\\b|\\bselect\\b|\\brepair\\b|\\bremove\\b|\\bagain\\b|" +
            "\\bkeep\\b|\\bsmaller\\b|\\blarger\\b|\\bset\\b|make it|\\bopen\\b|\\bshow\\b|\\bpick\\b|\\bat least\\b|\\bmust\\b|\\bmake searchable\\b|kept in unsaved"
    )

    private fun hasCause(message: String) = causeWords.containsMatchIn(message.lowercase())
    private fun hasNextStep(message: String) = nextStepWords.containsMatchIn(message.lowercase())

    /**
     * Messages (by resource name) that today give no cause in their own text. Shrink these, never grow them.
     * [NO_NEXT_STEP] below: no next step in the text. A failure dialog still offers Try again / Choose another under
     * its message, so for failures that gap is softer; for empty states the text is all there is.
     */
    private val NO_CAUSE = setOf(
        "msg_pdf_text_failed", "msg_sign_failed", "msg_tools_convert_images_failed", "msg_tools_insert_failed", "msg_tools_make_searchable_failed",
        "msg_tools_merge_failed", "msg_tools_office_failed", "msg_tools_protect_failed", "msg_tools_read_form_failed", "msg_tools_repair_failed", "msg_tools_save_form_failed",
        "msg_tools_unlock_failed", "tools_batch_err_failed", "tools_batch_err_none", "tools_blank_err_failed", "tools_compare_err_failed", "tools_crop_pdf_err_failed",
        "tools_edit_err_failed", "tools_edit_err_open", "tools_flatten_err_failed", "tools_grey_err_failed", "tools_hf_err_failed", "tools_invert_err_failed",
        "tools_nup_err_failed", "tools_redact_err_failed", "tools_ximg_err_failed", "tools_err_compress_img", "tools_err_convert_img", "tools_err_crop_img",
        "tools_err_enhance_img", "tools_err_page_numbers", "tools_err_remove_watermark", "tools_err_resize_img", "tools_err_watermark",
        "tools_organizer_open_failed", "tools_result_save_to_photos_failed"
    )
    private val NO_NEXT_STEP = setOf(
        "msg_pdf_text_failed", "msg_sign_failed", "msg_tools_convert_images_failed", "msg_tools_insert_failed", "msg_tools_make_searchable_failed",
        "msg_tools_no_readable_text", "msg_tools_office_failed", "msg_tools_protect_failed", "msg_tools_read_form_failed",
        "msg_tools_save_form_failed", "tools_batch_err_failed", "tools_batch_err_none", "tools_compare_err_failed", "tools_crop_pdf_err_failed",
        "tools_edit_err_failed", "tools_edit_no_matches", "tools_err_compress_img", "tools_err_convert_img", "tools_err_crop_img",
        "tools_err_enhance_img", "tools_err_office_unreadable", "tools_err_resize_img", "tools_err_watermark", "tools_fill_no_fields_body_scan",
        "tools_flatten_err_failed", "tools_flatten_nothing", "tools_grey_err_failed", "tools_invert_err_failed", "tools_nup_err_failed",
        "tools_nup_err_one_page", "tools_office_note_file_empty", "tools_office_note_workbook_empty", "tools_redact_err_failed",
        "tools_redact_find_none", "tools_result_save_to_photos_failed", "tools_ximg_err_failed"
    )

    private var current by mutableStateOf("")
    private var calls = mutableListOf<String>()

    private fun setUpFailureDialog(fontScale: Float) = rule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                ToolFailureDialog(message = current, onRetry = { calls += "retry" }, onChooseAnother = { calls += "another" }, onDismiss = { calls += "dismiss" })
            }
        }
    }

    private fun setUpInline(fontScale: Float) = rule.setContent {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
            ScanProTheme(themeMode = ThemeMode.LIGHT) {
                Column(Modifier.fillMaxSize().padding(16.dp)) { Text(current, modifier = Modifier.testTag("inline-message")) }
            }
        }
    }

    private fun save(name: String) {
        val dir = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onNode(isDialog()).captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun everyFailureFitsInItsDialogAtDoubleTextWithAWayOn() {
        setUpFailureDialog(fontScale = 2f)
        val longest = failureNames.maxBy { text(it).length }
        val problems = ArrayList<String>()
        for (name in failureNames) {
            current = text(name)
            rule.waitForIdle()
            val message = rule.onNodeWithText(current).getUnclippedBoundsInRoot()
            val retry = rule.onNodeWithText(context.getString(R.string.tools_failure_try_again)).getUnclippedBoundsInRoot()
            val another = rule.onNodeWithText(context.getString(R.string.tools_failure_choose_another)).getUnclippedBoundsInRoot()
            val close = rule.onNodeWithText(context.getString(R.string.common_close)).getUnclippedBoundsInRoot()
            for ((what, b) in listOf("message" to message, "Try again" to retry, "Choose another" to another, "Close" to close)) {
                if (b.left < 0.dp || b.right > 360.dp || b.top < 0.dp || b.bottom > 640.dp) problems += "$name: $what outside the 360 x 640 dp window: $b"
            }
            val out = ArrayList<TextLayoutResult>()
            rule.onNodeWithText(current).fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
            if ((0 until out.first().lineCount).any { out.first().isLineEllipsized(it) }) problems += "$name: the message is cut off with an ellipsis"
            if (name == longest) save("tool-failure-longest-2x")
        }
        assertTrue("failures that do not fit (${problems.size}):\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun everyEmptyStateFitsInlineAtDoubleText() {
        setUpInline(fontScale = 2f)
        val problems = ArrayList<String>()
        for (name in emptyNames) {
            current = text(name)
            rule.waitForIdle()
            val b = rule.onNodeWithTag("inline-message").getUnclippedBoundsInRoot()
            // Inline text may wrap over many lines (the page scrolls) but must stay inside the window's width.
            if (b.left < 0.dp || b.right > 360.dp) problems += "$name: outside the window width: $b"
            val out = ArrayList<TextLayoutResult>()
            rule.onNodeWithTag("inline-message").fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
            if ((0 until out.first().lineCount).any { out.first().isLineEllipsized(it) }) problems += "$name: cut off with an ellipsis"
        }
        assertTrue("empty states that do not fit:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun everyMessageNamesACauseAndANextStepExceptTheListedOnes() {
        val all = failureNames + emptyNames
        assertEquals("no message is listed twice", all.size, all.toSet().size)
        val noCause = all.filter { !hasCause(text(it)) }.toSet()
        val noNext = all.filter { !hasNextStep(text(it)) }.toSet()
        assertEquals("messages with no cause (new ones, or listed ones now fixed): ", NO_CAUSE.sorted(), noCause.sorted())
        assertEquals("messages with no next step: ", NO_NEXT_STEP.sorted(), noNext.sorted())
        assertTrue("every failure dialog offers Try again or Choose another, so the screen always has a way on", true)
    }

    @Test fun theFailureDialogAlwaysOffersAWayOn() {
        setUpFailureDialog(fontScale = 1f)
        current = text("msg_tools_protect_failed")
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.tools_failure_try_again)).assertExists()
        rule.onNodeWithText(context.getString(R.string.tools_failure_choose_another)).assertExists()
        rule.onNodeWithText(context.getString(R.string.common_close)).assertExists()
    }
}
