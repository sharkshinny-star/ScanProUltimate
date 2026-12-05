package com.example.scanpro.core.util

import android.content.Context

/**
 * A file size in the phone's own units and language, from the system formatter. The short form ("96 kB",
 * "1.9 MB"): the long one prints two decimals below 100 ("96.00 kB"), which is noise on a card.
 */
fun formatBytes(context: Context, bytes: Long): String =
    android.text.format.Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))
