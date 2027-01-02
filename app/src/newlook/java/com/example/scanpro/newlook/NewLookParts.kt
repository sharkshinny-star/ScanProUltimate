package com.example.scanpro.newlook

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The small bar that says "this can be pulled". */
@Composable
internal fun GrabHandle(modifier: Modifier = Modifier) {
    Box(modifier.padding(top = 8.dp, bottom = 2.dp).requiredSize(44.dp, 5.dp).background(Color.White.copy(alpha = 0.5f), CircleShape))
}

/** A round button on a coloured ground: 48 dp to touch, 40 dp to look at. */
@Composable
internal fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, ground: Color = Color.White.copy(alpha = 0.17f)) {
    Box(
        modifier.requiredSize(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.requiredSize(40.dp).background(ground, CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp)) }
    }
}

/** A pill with words; [filled] is the one main action of its row. Never shorter than 48 dp, never taller. */
@Composable
internal fun PillButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = false,
    ground: Color = Color.White.copy(alpha = 0.17f), words: Color = LocalContentColor.current, icon: ImageVector? = null
) {
    Row(
        modifier.requiredHeight(48.dp).clip(CircleShape).background(if (filled) Color.White else ground).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text, color = words, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = words)
    }
}

/**
 * The drawer's search field. Its height is required, not asked for: focused or not, and whatever its parent offers, it
 * stays 54 dp (F294: a search field in a slot once grew to the whole screen).
 */
@Composable
internal fun SearchPill(query: String, onQuery: (String) -> Unit, hint: String, clearLabel: String, modifier: Modifier = Modifier) {
    Row(
        modifier.testTag(NewLookTags.SEARCH).fillMaxWidth().requiredHeight(54.dp).background(Color.White.copy(alpha = 0.17f), CircleShape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(22.dp))
        Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text(hint, color = Color.White.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = query, onValueChange = onQuery, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White), cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)
            )
        }
        if (query.isNotEmpty()) RoundIconButton(Icons.Filled.Close, clearLabel, { onQuery("") }, ground = Color.Transparent)
    }
}

/** Two or three choices in one track; the chosen one is white with the paper's colour for its words. */
@Composable
internal fun SegTabs(labels: List<String>, chosen: Int, onChoose: (Int) -> Unit, tone: Color, modifier: Modifier = Modifier) {
    Row(modifier.testTag(NewLookTags.TABS).fillMaxWidth().requiredHeight(52.dp).background(Color.Black.copy(alpha = 0.2f), CircleShape).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == chosen
            Box(
                Modifier.weight(1f).fillMaxSize().clip(CircleShape).background(if (on) Color.White else Color.Transparent)
                    .clickable(role = Role.Tab) { onChoose(i) }.semantics { selected = on },
                contentAlignment = Alignment.Center
            ) { Text(label, color = if (on) tone else Color.White, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** A paper in the drawer's grid: its page on a ground of its own colour, then its name. */
@Composable
internal fun PaperCard(paper: NewLookPaper, dark: Boolean, thumbnail: @Composable (NewLookPaper, Modifier) -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(28.dp)).background(paper.tone.soft(dark)).clickable(role = Role.Button, onClick = onOpen).padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 14.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.05f).clip(RoundedCornerShape(18.dp)).background(Color.White)) { thumbnail(paper, Modifier.fillMaxSize()) }
        Spacer(Modifier.requiredHeight(10.dp))
        Text(paper.title, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
        Text(paper.meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

/** One of the four tools people use most: a large block in a colour of its own. */
@Composable
internal fun ToolTile(tool: NewLookTool, tone: PaperTone, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.requiredHeight(112.dp).clip(RoundedCornerShape(30.dp)).background(tone.strong).clickable(role = Role.Button, onClick = onOpen).padding(16.dp)) {
        if (tool.icon != null) Icon(tool.icon, null, Modifier.align(Alignment.TopEnd).size(30.dp), tint = Color.White)
        Text(tool.name, Modifier.align(Alignment.BottomStart), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Every other tool: one line in its group. */
@Composable
internal fun ToolRow(tool: NewLookTool, tone: PaperTone, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.requiredHeight(60.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.requiredSize(38.dp).background(tone.strong, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            if (tool.icon != null) Icon(tool.icon, null, Modifier.size(21.dp), tint = Color.White)
        }
        Text(tool.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A scan that was started and never saved: one line with its one action. */
@Composable
internal fun UnfinishedRow(text: String, action: String, tone: PaperTone, dark: Boolean, onFinish: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().requiredHeight(56.dp).background(tone.soft(dark), CircleShape).padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.requiredHeight(48.dp).clip(CircleShape).background(tone.strong).clickable(role = Role.Button, onClick = onFinish).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(action, color = Color.White, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
    }
}

/** The white pill that closes the drawer: a small shutter and its words. */
@Composable
internal fun BackToCameraPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.testTag(NewLookTags.BACK_TO_CAMERA).requiredHeight(56.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button, onClick = onClick).padding(start = 7.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(Modifier.requiredSize(42.dp).background(Color(0xFF111111), CircleShape), contentAlignment = Alignment.Center) { Box(Modifier.requiredSize(30.dp).background(Color.White, CircleShape)) { Box(Modifier.padding(4.dp).fillMaxSize().background(Color(0xFF111111), CircleShape)) } }
        Text(text, color = Color(0xFF111111), fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/**
 * The new shutter: a white button inside a ring that fills in waves while the 3-2-1 runs, with the number on the button.
 * [progress] is 0..1 across the whole count, [number] 3, 2, 1 or null. Made for the second step, when the camera screen
 * hands over its count (docs/NEW_LOOK.md); nothing draws it on the real camera yet.
 */
@Composable
fun ShutterRing(progress: Float, number: Int?, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, ringColour: Color = Color.White, size: Dp = 88.dp) {
    Box(modifier.requiredSize(size).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            val r = this.size.minDimension / 2 - stroke
            drawCircle(Color.White.copy(alpha = 0.4f), r, style = Stroke(stroke))
            if (progress > 0f) {
                val whole = wavyRing(center, r, amplitude = 2.dp.toPx(), waves = 14)
                val part = Path()
                PathMeasure().apply { setPath(whole, false); getSegment(0f, length * progress.coerceIn(0f, 1f), part, true) }
                drawPath(part, ringColour, style = Stroke(stroke * 1.1f, cap = StrokeCap.Round))
            }
        }
        Box(Modifier.requiredSize(size * 0.7f).background(Color.White, if (number != null) RoundedCornerShape(20.dp) else CircleShape), contentAlignment = Alignment.Center) {
            if (number != null) Text(number.toString(), color = Color(0xFF111111), fontWeight = FontWeight.ExtraBold, fontSize = 28.sp)
        }
    }
}

/** A circle whose radius waves in and out [waves] times, starting at the top and running clockwise. */
internal fun wavyRing(centre: Offset, radius: Float, amplitude: Float, waves: Int, steps: Int = 180): Path = Path().apply {
    for (i in 0..steps) {
        val t = i / steps.toFloat() * 2f * PI.toFloat() - PI.toFloat() / 2f
        val r = radius + amplitude * sin(waves * t)
        val x = centre.x + r * cos(t)
        val y = centre.y + r * sin(t)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

/** The one line of guidance over the camera ("Hold still"): white, 44 dp, as wide as its words and no wider than the screen allows. */
@Composable
fun HintPill(text: String, modifier: Modifier = Modifier) {
    Box(modifier.requiredHeight(44.dp).background(Color.White, CircleShape).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color(0xFF111111), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Pages shot so far, and the way on: a small picture slot, the count and "Done". Shown only from the first page. */
@Composable
fun DoneTray(count: Int, text: String, tone: Color, onClick: () -> Unit, modifier: Modifier = Modifier, picture: @Composable (Modifier) -> Unit = {}) {
    if (count <= 0) { Spacer(modifier.requiredSize(56.dp)); return }
    Row(modifier.requiredHeight(56.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button, onClick = onClick).padding(start = 6.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            Box(Modifier.requiredSize(36.dp, 44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFE6E6E6))) { picture(Modifier.fillMaxSize()) }
            Box(Modifier.align(Alignment.TopEnd).requiredHeight(22.dp).requiredWidth(22.dp).background(tone, CircleShape), contentAlignment = Alignment.Center) {
                Text(count.coerceAtMost(99).toString(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1)
            }
        }
        Text(text, color = Color(0xFF111111), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
    }
}
