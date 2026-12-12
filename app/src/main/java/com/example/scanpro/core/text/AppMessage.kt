package com.example.scanpro.core.text

import com.example.scanpro.imaging.OfficeConversionException

/** Whether [error] carries a message the app wrote for people, not a library's internal text (E01). */
fun isAppMessage(error: Throwable): Boolean =
    error is UserFacingException ||
        error is UserFacingPluralException ||
        error is OfficeConversionException

/**
 * The text shown when work fails (E01): [outOfSpace] when the disk was full, the app's own message when [error] has
 * one, and otherwise [fallback]. Messages from libraries and the platform (often English, often internal) never reach
 * the user as text, in any language.
 */
fun failureText(error: Throwable, fallback: String, outOfSpace: String? = null): String =
    outOfSpace ?: error.message?.takeIf { isAppMessage(error) && it.isNotBlank() } ?: fallback
