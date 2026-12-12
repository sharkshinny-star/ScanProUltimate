package com.example.scanpro.core.util

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

/**
 * The name a content provider shows for [uri] (the sender's file name), or null when it has none, is blank or the
 * provider fails. It asks the provider, which can be slow for a cloud file, so call it off the main thread.
 */
fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()?.takeIf { it.isNotBlank() }
