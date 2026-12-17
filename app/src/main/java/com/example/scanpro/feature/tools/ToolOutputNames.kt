package com.example.scanpro.feature.tools

/**
 * The word a tool adds after the source name on its result: "<name> <past participle>" ("Invoice compressed.pdf"). Kept in
 * one place so the names stay in one style; the engine makes each unique ("Invoice compressed (2).pdf").
 */
internal object ToolOutputNames {
    fun resized(width: Int, height: Int) = "resized ${width}x$height"
    const val WATERMARK_REMOVED = "watermark removed"
    const val PAGE_NUMBERS_REMOVED = "page numbers removed"
    const val GREYSCALED = "greyscaled"
    const val HEADER_FOOTER = "with header and footer"
    const val PDF_A = "archived"

    /** Every suffix, for the test that keeps them in one style. */
    fun all(): List<String> = listOf(
        resized(800, 600), WATERMARK_REMOVED, PAGE_NUMBERS_REMOVED, GREYSCALED, HEADER_FOOTER, PDF_A
    )
}
