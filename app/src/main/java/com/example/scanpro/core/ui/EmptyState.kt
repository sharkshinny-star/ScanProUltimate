package com.example.scanpro.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The one empty screen of the app: a small picture drawn from simple shapes, one sentence, one clear button. Files, an
// empty folder, a search with no result, the bin, the phone's files and Made with tools all use it, so "nothing here"
// looks and reads the same everywhere and always offers the way on.

/** What the picture of an empty screen shows. */
enum class EmptyArt { DOCUMENTS, FOLDER, SEARCH, BIN, PHONE, TOOLS, FAVOURITE }

/** A button of an empty screen. [tag] is its test tag, when a test needs to find it. */
class EmptyAction(val label: String, val onClick: () -> Unit, val enabled: Boolean = true, val icon: ImageVector? = null, val tag: String? = null)

/** Side of the picture of an empty screen. */
val EMPTY_ART_SIZE: Dp = 112.dp
const val EMPTY_STATE_TAG = "empty_state"
const val EMPTY_STATE_PRIMARY_TAG = "empty_state_primary"

/**
 * An empty screen: [art], the sentence [title] (a heading), an optional [hint], the [primary] button and, under it, the
 * [secondary] ones. [extra] sits between the text and the buttons, [footer] under them. Centred in the space it is
 * given, and it scrolls when that is too small (200 % text, a phone on its side), so no button is cut off. The caller
 * gives it a bounded slot (a weighted or fixed-height parent), never an unbounded one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmptyState(
    art: EmptyArt,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    primary: EmptyAction? = null,
    secondary: List<EmptyAction> = emptyList(),
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null
) {
    Box(modifier.fillMaxSize().padding(horizontal = 32.dp).testTag(EMPTY_STATE_TAG), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(vertical = 16.dp)
        ) {
            EmptyStateArt(art)
            Spacer(Modifier.height(20.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            if (hint != null) {
                Spacer(Modifier.height(6.dp))
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            extra?.invoke(this)
            if (primary != null) {
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = primary.onClick, enabled = primary.enabled,
                    modifier = Modifier.heightIn(min = 48.dp).testTag(primary.tag ?: EMPTY_STATE_PRIMARY_TAG)
                ) {
                    if (primary.icon != null) {
                        Icon(primary.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(primary.label, textAlign = TextAlign.Center)
                }
            }
            if (secondary.isNotEmpty()) {
                Spacer(Modifier.height(if (primary != null) 8.dp else 20.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    secondary.forEach { action ->
                        FilledTonalButton(
                            onClick = action.onClick, enabled = action.enabled,
                            modifier = Modifier.heightIn(min = 48.dp).then(if (action.tag != null) Modifier.testTag(action.tag) else Modifier)
                        ) { Text(action.label, textAlign = TextAlign.Center) }
                    }
                }
            }
            footer?.invoke(this)
        }
    }
}

/** The picture: a soft disc with [art] drawn on it in the theme's primary colour. Always [EMPTY_ART_SIZE] square. */
@Composable
fun EmptyStateArt(art: EmptyArt, modifier: Modifier = Modifier) {
    val disc = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val ink = MaterialTheme.colorScheme.primary
    val paper = MaterialTheme.colorScheme.surface
    Canvas(modifier.requiredSize(EMPTY_ART_SIZE)) {
        drawCircle(disc)
        when (art) {
            EmptyArt.DOCUMENTS -> page(ink, paper, 0.34f, 0.24f, 0.32f, 0.52f)
            EmptyArt.FOLDER -> folder(ink, paper)
            EmptyArt.SEARCH -> magnifier(ink)
            EmptyArt.BIN -> bin(ink, paper)
            EmptyArt.PHONE -> phone(ink, paper)
            EmptyArt.TOOLS -> tiles(ink)
            EmptyArt.FAVOURITE -> star(ink)
        }
    }
}

private fun DrawScope.line(ink: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 0.035f) =
    drawLine(ink, Offset(size.width * x1, size.height * y1), Offset(size.width * x2, size.height * y2), size.width * width, StrokeCap.Round)

private fun DrawScope.box(colour: Color, x: Float, y: Float, w: Float, h: Float, corner: Float = 0.05f, stroke: Boolean = false) = drawRoundRect(
    colour, Offset(size.width * x, size.height * y), Size(size.width * w, size.height * h), CornerRadius(size.width * corner),
    style = if (stroke) Stroke(size.width * 0.035f) else androidx.compose.ui.graphics.drawscope.Fill
)

/** A sheet of paper with three lines of text. */
private fun DrawScope.page(ink: Color, paper: Color, x: Float, y: Float, w: Float, h: Float) {
    box(paper, x, y, w, h)
    box(ink, x, y, w, h, stroke = true)
    for (i in 0..2) line(ink.copy(alpha = 0.6f), x + w * 0.22f, y + h * (0.3f + i * 0.2f), x + w * (if (i == 2) 0.55f else 0.78f), y + h * (0.3f + i * 0.2f), 0.025f)
}

private fun DrawScope.folder(ink: Color, paper: Color) {
    box(ink, 0.26f, 0.3f, 0.22f, 0.14f, corner = 0.04f)
    box(paper, 0.26f, 0.38f, 0.48f, 0.32f)
    box(ink, 0.26f, 0.38f, 0.48f, 0.32f, stroke = true)
}

private fun DrawScope.magnifier(ink: Color) {
    drawCircle(ink, size.width * 0.15f, Offset(size.width * 0.45f, size.height * 0.45f), style = Stroke(size.width * 0.04f))
    line(ink, 0.56f, 0.56f, 0.7f, 0.7f, 0.05f)
}

private fun DrawScope.bin(ink: Color, paper: Color) {
    box(paper, 0.34f, 0.4f, 0.32f, 0.34f)
    box(ink, 0.34f, 0.4f, 0.32f, 0.34f, stroke = true)
    line(ink, 0.3f, 0.34f, 0.7f, 0.34f, 0.04f)
    line(ink, 0.44f, 0.28f, 0.56f, 0.28f, 0.04f)
    line(ink.copy(alpha = 0.6f), 0.44f, 0.48f, 0.44f, 0.66f, 0.025f)
    line(ink.copy(alpha = 0.6f), 0.56f, 0.48f, 0.56f, 0.66f, 0.025f)
}

private fun DrawScope.phone(ink: Color, paper: Color) {
    box(paper, 0.36f, 0.22f, 0.28f, 0.56f, corner = 0.06f)
    box(ink, 0.36f, 0.22f, 0.28f, 0.56f, corner = 0.06f, stroke = true)
    line(ink.copy(alpha = 0.6f), 0.43f, 0.36f, 0.57f, 0.36f, 0.025f)
    line(ink.copy(alpha = 0.6f), 0.43f, 0.46f, 0.57f, 0.46f, 0.025f)
    line(ink, 0.47f, 0.7f, 0.53f, 0.7f, 0.03f)
}

/** Four tool tiles, one of them filled. */
private fun DrawScope.tiles(ink: Color) {
    box(ink, 0.3f, 0.3f, 0.18f, 0.18f)
    box(ink, 0.52f, 0.3f, 0.18f, 0.18f, stroke = true)
    box(ink, 0.3f, 0.52f, 0.18f, 0.18f, stroke = true)
    box(ink, 0.52f, 0.52f, 0.18f, 0.18f, stroke = true)
}

private fun DrawScope.star(ink: Color) {
    val centre = Offset(size.width / 2f, size.height * 0.52f)
    val path = Path()
    for (i in 0 until 10) {
        val radius = size.width * (if (i % 2 == 0) 0.24f else 0.1f)
        val angle = -PI / 2 + i * PI / 5
        val x = centre.x + radius * cos(angle).toFloat()
        val y = centre.y + radius * sin(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, ink)
}
