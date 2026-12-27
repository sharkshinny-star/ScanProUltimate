package com.example.scanpro.core.designsystem

import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The accent for marks drawn on the white of a page (an outline round a line of text, a crop frame, a handle). A page stays
 * white in the dark theme, where `primary` is a pastel that all but vanishes on white (1.7:1; F805): there the scheme's
 * `inversePrimary` is used, which is at least 6:1 on white in every palette.
 */
@Composable
fun onPaperAccent(): Color = MaterialTheme.colorScheme.let { if (isDarkTheme()) it.inversePrimary else it.primary }

/** The selection and its handles in a text field on the white of a page (F936). */
@Composable
fun onPaperSelectionColours(): TextSelectionColors = onPaperAccent().let { TextSelectionColors(handleColor = it, backgroundColor = it.copy(alpha = 0.4f)) }

/** A second accent on the white of a page (the word that was tapped, beside [onPaperAccent] for the others). */
@Composable
fun onPaperSecondAccent(): Color = MaterialTheme.colorScheme.let { if (isDarkTheme()) it.tertiaryContainer else it.tertiary }

/**
 * For a bar that has the page's own colour and is set off from it by a shadow only: a shadow does not show on a dark
 * screen, so there the bar is lifted a tone (F805). Nothing changes in the light theme.
 */
@Composable
fun barTonalElevation(): Dp = if (isDarkTheme()) 3.dp else 0.dp
