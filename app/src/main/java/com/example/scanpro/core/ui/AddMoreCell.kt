package com.example.scanpro.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal const val ADD_MORE_TAG = "add_more"

/** The dashed, lightly tinted look of an empty page. */
@Composable
private fun Modifier.emptyPage(corner: Dp): Modifier {
    val outline = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(corner)
    return this.clip(shape).background(outline.copy(alpha = 0.06f)).drawBehind {
        val w = 2.dp.toPx()
        drawRoundRect(
            outline.copy(alpha = 0.75f), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(corner.toPx()),
            style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
        )
    }
}

@Composable
private fun PlusDisc(size: Dp) {
    Box(Modifier.size(size).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(size * 0.55f))
    }
}

/**
 * The empty page after the last one in a grid of pages: a dashed outline, a big plus, [title] and what can be added
 * ([detail]). As big as a page cell: as wide as the slot, [aspect] wide by high plus [extraHeight] (the row under a page).
 * It is only a button: never a page, never in the reorder, the undo steps or the file.
 */
@Composable
fun AddMoreCell(title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, aspect: Float = 0.74f, extraHeight: Dp = 0.dp) {
    // At a large text size the smaller words go, so the name and the plus always fit; TalkBack still hears both.
    val large = LocalDensity.current.fontScale >= 1.5f
    Box(
        modifier.fillMaxWidth().emptyPage(14.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = listOfNotNull(title, detail).joinToString(", "); role = Role.Button; onClick { onClick(); true } }
            .testTag(ADD_MORE_TAG)
    ) {
        Column { Spacer(Modifier.fillMaxWidth().aspectRatio(aspect)); Spacer(Modifier.height(extraHeight)) }
        Column(
            Modifier.matchParentSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            PlusDisc(if (large) 44.dp else 52.dp)
            Spacer(Modifier.height(8.dp))
            Text(
                title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (detail != null && !large) Text(
                detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** [AddMoreCell] for a list of files: one row, as wide as a file. */
@Composable
fun AddMoreRow(title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 4.dp).emptyPage(16.dp).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 84.dp).padding(horizontal = 16.dp, vertical = 12.dp).testTag(ADD_MORE_TAG),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlusDisc(48.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The small empty page at the end of a strip of page thumbnails: a plus only, named [label] for TalkBack. */
@Composable
fun AddMoreThumb(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 56.dp, height: Dp = 80.dp) {
    Box(
        modifier.size(width = width, height = height).emptyPage(8.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { onClick(); true } }
            .testTag(ADD_MORE_TAG),
        contentAlignment = Alignment.Center
    ) { PlusDisc(minOf(width, height) * 0.57f) }
}
