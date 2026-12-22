package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Bundle

/**
 * A PDF the viewer asked the Tools screen to open in one tool (Sign, Fill form, Edit PDF text, Compress, Protect). It
 * goes to the Tools screen through its saved state as a [Bundle] of strings, so it is read once and survives the
 * system closing the app in between.
 */
data class ToolOpenRequest(val toolId: String, val uri: Uri) {
    fun toBundle(): Bundle = Bundle().apply {
        putString(KEY_TOOL, toolId)
        putString(KEY_URI, uri.toString())
    }

    companion object {
        private const val KEY_TOOL = "tool"
        private const val KEY_URI = "uri"

        /** The request in [bundle], or null when it holds none. */
        fun fromBundle(bundle: Bundle?): ToolOpenRequest? {
            val tool = bundle?.getString(KEY_TOOL)?.takeIf { it.isNotBlank() } ?: return null
            val uri = bundle.getString(KEY_URI)?.takeIf { it.isNotBlank() } ?: return null
            return ToolOpenRequest(tool, Uri.parse(uri))
        }
    }
}

/**
 * One-shot: set by Home or Files > Processed ("Use with a tool") just before switching to the Tools tab, taken by the
 * Tools screen, which opens the tool on the file as it does for a file picked there. Kept in memory only, like
 * PhoneFilesToTools.
 */
object ToolUseRequest {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<ToolOpenRequest?>(null)
}

/**
 * One-shot: a tool the app-wide search was asked to open, set just before switching to the Tools tab and taken by the
 * Tools screen, which starts the tool as a tap on its tile does (its page, its introduction or the file picker). Kept
 * in memory only.
 */
object ToolLaunchRequest {
    val pending = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}
