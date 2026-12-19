package com.example.scanpro.core.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

/** The numbered pill of [SelectionMark] (tests find it by this tag). */
const val SELECTION_MARK_TAG = "selection_mark"

/** The height of the pill; it is as wide as its number needs, and never narrower than it is tall. */
val SELECTION_MARK_SIZE = 24.dp

/**
 * The app's one mark for a selected item: a pill with the item's place in the pick order (1, 2, 3; that is also the
 * order a merge or a combined share uses). No tick. The item itself adds [selectionOutline]. An [order] below 1 draws
 * the pill without a number, for a caller that does not know the order.
 *
 * The pill has a fixed 24 dp height whatever the text size (it sits on thumbnails and in rows), so its number does not
 * follow the font scale; TalkBack reads "Selected" and the number.
 */
@Composable
fun SelectionMark(order: Int, modifier: Modifier = Modifier) {
    val selectedText = stringResource(R.string.lib_cd_selected)
    val spoken = if (order > 0) "$selectedText, $order" else selectedText
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 2.dp,
            modifier = modifier
                .requiredHeight(SELECTION_MARK_SIZE)
                .requiredWidthIn(min = SELECTION_MARK_SIZE, max = 48.dp)
                .testTag(SELECTION_MARK_TAG)
                .semantics { contentDescription = spoken }
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                if (order > 0) Text(order.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

/** The border of a selected item (2 dp, primary), the other half of the app's selection look; nothing when not selected. */
@Composable
fun Modifier.selectionOutline(selected: Boolean, shape: Shape): Modifier =
    if (selected) border(2.dp, MaterialTheme.colorScheme.primary, shape) else this
