package com.example.scanpro.feature.tools

import com.example.scanpro.data.RecentPdf

/**
 * What Home's file rows can do beyond opening: the ⋮ sheet of a tool result ([ToolResultSheet]), of an opened PDF
 * ([RecentPdfSheet]), and where "See all" for results
 * goes (Files > Processed). These lists used to be on the Tools tab.
 */
class HomeFileActions internal constructor(
    internal val results: ToolResultActions,
    val onUseRecentWithTool: (RecentPdf, String) -> Unit,
    val onForgetRecent: (RecentPdf) -> Unit,
    val onClearRecent: () -> Unit,
    val onSeeAllResults: () -> Unit
)
