package com.example.scanpro.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.IntentCompat
import com.example.scanpro.R

/**
 * Opens the system's file or photo picker (or save dialog) for [input], and says so plainly when this phone has no app
 * for it instead of closing ScanPro (T3). Some phones ship without the Files app or with it turned off (kiosk and work
 * profiles, some Android Go and TV builds); `launch` then throws [ActivityNotFoundException]. Returns whether it opened.
 */
fun <I> ActivityResultLauncher<I>.launchOrExplain(context: Context, input: I): Boolean = try {
    launch(input)
    true
} catch (missing: ActivityNotFoundException) {
    Toast.makeText(context, R.string.core_no_app_found, Toast.LENGTH_SHORT).show()
    false
}

/**
 * The file shared with ScanPro (`EXTRA_STREAM`), or null. Another app writes these extras: a wrong type, a class this app
 * cannot read, or Android 13's typed-getter bug used to throw here and close ScanPro on the share (T3).
 */
fun sharedStream(intent: Intent): Uri? =
    runCatching { IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) }.getOrNull()
        // Some senders put the file only in ClipData (audit F1).
        ?: runCatching { intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri }.getOrNull()

/** The files shared with ScanPro by `ACTION_SEND_MULTIPLE`; empty when the extras cannot be read (see [sharedStream]). */
fun sharedStreams(intent: Intent): List<Uri> =
    runCatching { IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.filterNotNull() }
        .getOrNull().orEmpty()

/** At most this many files from one share are imported; the rest are left out and the user is told (code-scanning #8). */
const val MAX_SHARED_IMPORTS = 200

/**
 * Whether [uri] is a content:// URI served by another app, so it may be imported. file:// URIs and URIs from ScanPro's
 * own providers ([ownPackage] or `ownPackage.*`) are refused, so another app can't point the importer at ScanPro's private
 * files. The authority is compared without a user prefix (`0@`) or port, and ignoring case: Android resolves
 * `content://0@<package>.files/…` to ScanPro's own provider, so a raw prefix check let such a URI through (code-scanning #7).
 */
fun isForeignContentUri(uri: Uri, ownPackage: String): Boolean {
    if (!uri.scheme.equals("content", ignoreCase = true)) return false
    val authority = uri.encodedAuthority?.let(Uri::decode)?.substringAfterLast('@')?.substringBefore(':')?.trim()?.lowercase()
    if (authority.isNullOrEmpty()) return false
    val own = ownPackage.lowercase()
    return authority != own && !authority.startsWith("$own.")
}
