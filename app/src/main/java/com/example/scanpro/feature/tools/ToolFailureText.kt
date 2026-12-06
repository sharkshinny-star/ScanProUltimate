package com.example.scanpro.feature.tools

import android.net.Uri
import com.example.scanpro.R

/**
 * Compare PDFs asks for one password per protected file. The one just typed goes to the file that asked, and to both when
 * the same file was picked twice (it would otherwise be asked about again for ever); the other keeps what it had.
 */
internal fun comparePasswordsAfterAnswer(
    asked: Uri,
    original: Uri,
    changed: Uri,
    typed: String,
    originalPassword: String?,
    changedPassword: String?
): Pair<String?, String?> =
    (if (asked == original) typed else originalPassword) to (if (asked == changed) typed else changedPassword)

/**
 * Compare PDFs locks its result with the changed file's password. When both files were protected with different
 * passwords the result holds text from both but only one password can open it: this is the one-line notice that says so
 * (R100, T5b). Null when there is nothing to say: one file or none protected, or the same password for both.
 */
@androidx.annotation.StringRes
internal fun compareLockNoticeRes(originalPassword: String?, changedPassword: String?): Int? =
    if (originalPassword != null && changedPassword != null && originalPassword != changedPassword) {
        R.string.tools_compare_locked_with_changed
    } else null

/** Whether [error] carries a message the app wrote for people, not a library's internal text (E01). */
internal fun isAppMessage(error: Throwable): Boolean =
    error is com.example.scanpro.core.text.UserFacingException ||
        error is com.example.scanpro.core.text.UserFacingPluralException ||
        error is com.example.scanpro.imaging.OfficeConversionException

/**
 * The text a failed tool shows (E01): [outOfSpace] when the disk was full, the app's own message when [error] has one,
 * and otherwise [fallback], the tool's "Could not …" line. Exceptions from libraries never reach the user as text.
 */
internal fun toolFailureText(error: Throwable, fallback: String, outOfSpace: String? = null): String =
    outOfSpace ?: error.message?.takeIf { isAppMessage(error) && it.isNotBlank() } ?: fallback

/** The message after Save in a result (E08): the copy's own name when the picker's provider gives one, else [generic]. */
internal fun savedCopyMessage(displayName: String?, named: (String) -> String, generic: String): String =
    displayName?.trim()?.takeIf { it.isNotEmpty() }?.let(named) ?: generic
