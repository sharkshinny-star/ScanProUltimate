package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Bundle
import com.example.scanpro.data.JsonCodec
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import com.example.scanpro.work.ImportRequest
import com.example.scanpro.work.ImportScanWorker

/**
 * Pages the camera scanned for a tool (Add scan to PDF): the photos, with the outline, filter and sliders chosen for
 * each on the review screen. They go back to the Tools screen through its saved state as a [Bundle] of strings, the
 * same encoding the scan import uses, so they survive the app being closed by the system in between.
 */
data class ToolScanPages(
    val uris: List<Uri>,
    val crops: List<CropQuad>,
    val filters: List<PageFilter>,
    val adjustments: List<PageAdjustments?>
) {
    fun toBundle(): Bundle = Bundle().apply {
        putStringArrayList(KEY_URIS, ArrayList(uris.map { it.toString() }))
        putStringArrayList(KEY_CROPS, ArrayList(crops.map(JsonCodec::encodeCrop)))
        putStringArrayList(KEY_FILTERS, ArrayList(filters.map { it.name }))
        putStringArrayList(KEY_ADJUSTMENTS, ArrayList(adjustments.map { it?.let(JsonCodec::encodeAdjustments).orEmpty() }))
    }

    /** The same photos as a scan import, so they can be kept under "Unsaved scans" when they cannot be added. */
    fun toImportRequest(): ImportRequest = ImportScanWorker.inputFor(uris, ScanMode.DOCUMENT, crops, filters, adjustments)

    companion object {
        private const val KEY_URIS = "uris"
        private const val KEY_CROPS = "crops"
        private const val KEY_FILTERS = "filters"
        private const val KEY_ADJUSTMENTS = "adjustments"

        /** The pages in [bundle], or null when it holds none. */
        fun fromBundle(bundle: Bundle?): ToolScanPages? {
            val uris = bundle?.getStringArrayList(KEY_URIS)?.map(Uri::parse)?.takeIf { it.isNotEmpty() } ?: return null
            return ToolScanPages(
                uris = uris,
                crops = bundle.getStringArrayList(KEY_CROPS).orEmpty().map(JsonCodec::decodeCrop),
                filters = bundle.getStringArrayList(KEY_FILTERS).orEmpty()
                    .map { runCatching { PageFilter.valueOf(it) }.getOrDefault(PageFilter.ORIGINAL) },
                adjustments = bundle.getStringArrayList(KEY_ADJUSTMENTS).orEmpty()
                    .map { raw -> raw.takeIf { it.isNotBlank() }?.let(JsonCodec::decodeAdjustments) }
            )
        }
    }
}
