package com.example.scanpro.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * A little colour of its own for each paper's card in Files, Home and search (owner's choice, 2027-01-02, F1062): the
 * card keeps today's fill and takes a part of one of six soft colours, always the same one for the same paper.
 *
 * In light the colour is plain to see. In dark it is only a hint: the cards stay the calm greys of the dark look, each
 * leaning towards its colour, because full colours on black looked out of place (owner, same day).
 */
object PaperTints {
    private val light = listOf(Color(0xFFCDEBDF), Color(0xFFFFDCCD), Color(0xFFDEDEFB), Color(0xFFFBD9E5), Color(0xFFC9EAF1), Color(0xFFD6E2FF))
    private val dark = listOf(Color(0xFF1E5A4C), Color(0xFF6B3320), Color(0xFF3F3E7E), Color(0xFF65243F), Color(0xFF17525F), Color(0xFF2A4384))

    /** How much of the paper's colour a card takes: well over half in light, about a quarter in dark. */
    const val STRENGTH_LIGHT = 0.62f
    const val STRENGTH_DARK = 0.24f

    val count: Int get() = light.size

    /** Which of the colours a paper has: from its id, so it never changes and needs no picture to be read. */
    fun indexFor(key: String): Int = Math.floorMod(key.hashCode(), light.size)

    /** [card], today's card fill, with the paper's colour mixed in for a light or a [dark] screen. */
    fun on(card: Color, key: String, dark: Boolean): Color {
        val i = indexFor(key)
        return if (dark) lerp(card, this.dark[i], STRENGTH_DARK) else lerp(card, light[i], STRENGTH_LIGHT)
    }
}

/** [card] with the colour of the paper [key] mixed in, for the theme in use. */
@Composable
@ReadOnlyComposable
fun paperTint(card: Color, key: String): Color = PaperTints.on(card, key, dark = MaterialTheme.colorScheme.background.luminance() < 0.5f)
