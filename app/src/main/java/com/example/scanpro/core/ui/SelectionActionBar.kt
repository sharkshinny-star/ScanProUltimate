package com.example.scanpro.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.designsystem.cappedFontScale

/** The row of actions in [SelectionActionBar] (layout tests measure it). */
const val SELECTION_ACTION_BAR_TAG = "selection_action_bar"

/** The fixed height of the actions row, whatever the text size (ground rule F294). */
val SELECTION_ACTION_BAR_HEIGHT = 64.dp

/**
 * One action of [SelectionActionBar]: an icon over a short visible [label]. [description] is what TalkBack reads when
 * the short label alone would not say enough ("Move the selected documents to the recycle bin"); it defaults to
 * the label. [tag] is a test tag.
 */
class SelectionBarAction(
    val icon: ImageVector,
    val label: String,
    val onClick: () -> Unit,
    val description: String = label,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val tag: String? = null
)

/**
 * What can be done with the selected items, at the bottom of the screen where a thumb reaches it: up to five labelled
 * actions of equal width. The row is always [SELECTION_ACTION_BAR_HEIGHT] tall; labels are one line and grow at most
 * 1.15 times with the font size, so the bar never grows over the list. With [insetForNavigationBar] it also pads for
 * the system navigation bar (when it replaces a screen's own bottom bar).
 */
@Composable
fun SelectionActionBar(actions: List<SelectionBarAction>, modifier: Modifier = Modifier, insetForNavigationBar: Boolean = true) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().semantics { isTraversalGroup = true; traversalIndex = 1f }
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)))
            Row(
                Modifier.fillMaxWidth().requiredHeight(SELECTION_ACTION_BAR_HEIGHT).padding(horizontal = 4.dp).testTag(SELECTION_ACTION_BAR_TAG),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                actions.take(5).forEach { BarAction(it) }
            }
            if (insetForNavigationBar) Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun RowScope.BarAction(action: SelectionBarAction) {
    val colour = if (action.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .padding(horizontal = 2.dp, vertical = 4.dp)
            .clip(shape)
            .then(if (action.tag != null) Modifier.testTag(action.tag) else Modifier)
            .clickable(enabled = action.enabled, role = Role.Button, onClick = action.onClick)
            // One node, read by its full description; the visible label is the short form of the same words.
            .clearAndSetSemantics {
                contentDescription = action.description
                role = Role.Button
                if (action.enabled) onClick { action.onClick(); true } else disabled()
            }
            .alpha(if (action.enabled) 1f else 0.38f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(action.icon, contentDescription = null, tint = colour, modifier = Modifier.size(24.dp))
        Text(
            action.label,
            style = MaterialTheme.typography.labelMedium.cappedFontScale(1.15f),
            color = colour,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp)
        )
    }
}
