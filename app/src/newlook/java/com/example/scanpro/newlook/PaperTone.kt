package com.example.scanpro.newlook

import androidx.compose.ui.graphics.Color

/**
 * The colour a paper gives the new look while it is in front of the fan: [strong] carries white words (drawer, main
 * buttons), [softLight] and [softDark] are its card backgrounds in the light and the dark theme.
 */
data class PaperTone(val strong: Color, val softLight: Color, val softDark: Color) {
    fun soft(dark: Boolean): Color = if (dark) softDark else softLight
}

object PaperTones {
    /** Each strong colour holds white words at 4.5:1 or better ([PaperToneTest]). */
    val all: List<PaperTone> = listOf(
        PaperTone(Color(0xFF0A6B58), Color(0xFFCDEBDF), Color(0xFF123F35)),
        PaperTone(Color(0xFFB93A12), Color(0xFFFFDCCD), Color(0xFF54210F)),
        PaperTone(Color(0xFF3B3A9E), Color(0xFFDEDEFB), Color(0xFF2B2A5E)),
        PaperTone(Color(0xFF8A1C48), Color(0xFFFBD9E5), Color(0xFF4D1730)),
        PaperTone(Color(0xFF00667A), Color(0xFFC9EAF1), Color(0xFF0C3E49)),
        PaperTone(Color(0xFF1747B5), Color(0xFFD6E2FF), Color(0xFF1B2F66))
    )

    /** The tone shown when there is no paper yet. */
    val brand: PaperTone get() = all.first()

    /**
     * The same paper always gets the same tone. It is chosen from the paper's id, not read from its picture: that keeps it
     * instant and steady; a tone taken from the page itself is a later step (docs/NEW_LOOK.md).
     */
    fun forKey(key: String): PaperTone = all[Math.floorMod(key.hashCode(), all.size)]
}

/** One paper as the new look shows it. [meta] is the ready-made second line ("2 pages, 22 Dec"). */
data class NewLookPaper(val id: String, val title: String, val meta: String, val coverPath: String?, val folder: String = "") {
    val tone: PaperTone get() = PaperTones.forKey(id)
}

/** One tool in the drawer's Tools tab; [group] is its heading ("Pages"), [featured] puts it among the four large tiles. */
data class NewLookTool(val id: String, val name: String, val group: String, val featured: Boolean = false, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null)
