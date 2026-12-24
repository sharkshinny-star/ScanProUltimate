package com.example.scanpro.feature.tools

import com.example.scanpro.core.designsystem.scenes.toolDemoScene
import org.junit.Assert.assertEquals
import org.junit.Test

/** F829 (owner, 2026-12-25): Add scan and six more tools had a "How it works" card with words and no moving picture. */
class ToolDemoCoverageTest {
    @Test
    fun everyToolWithAFirstPageOrAnOptionsPageHasItsOwnAnimation() {
        val without = (PAGE_TOOL_IDS + ALL_TOOLS.map { it.id }).toSet()
            // The QR maker shows the code itself as you type, and the viewer opens the file: neither has the card.
            .minus(setOf(QR_GENERATOR_ID, VIEWER_TOOL.id))
            .filter { toolDemoScene(it) == null }
        assertEquals("tools with no animation", emptyList<String>(), without)
    }
}
