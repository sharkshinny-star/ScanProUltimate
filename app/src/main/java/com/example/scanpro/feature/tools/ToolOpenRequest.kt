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
