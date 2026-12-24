package com.example.scanpro.feature.viewer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.FitTextLines
import com.example.scanpro.core.designsystem.bottomBarPadding
import com.example.scanpro.core.designsystem.cappedFontScale
import com.example.scanpro.core.ui.AppBottomSheet

/**
 * The viewer's top bar while reading (F795): Back, the whole name on up to two lines with the page under it, then [actions]
 * (Search and More). At least 64 dp high and as high as its name needs; the text grows to 1.3 times at most, so two lines
 * and the page line never push the page off a phone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewerTitleBar(title: String, pageLine: String?, onBack: () -> Unit, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets).heightIn(min = 64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
            Column(Modifier.weight(1f).padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp).testTag(VIEWER_TITLE_TAG)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.cappedFontScale(),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (pageLine != null) {
                    Text(
                        text = pageLine,
                        style = MaterialTheme.typography.bodySmall.cappedFontScale(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            actions()
        }
    }
}

/** Under the top bar of a PDF opened from another app: it is only shown, not kept, until [onAdd] copies it into the library. */
@Composable
internal fun NotInLibraryRow(enabled: Boolean, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = modifier.fillMaxWidth().testTag(VIEWER_NOT_IN_LIBRARY_TAG)) {
        Row(Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.viewer_not_in_library),
                style = MaterialTheme.typography.bodyMedium.cappedFontScale(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(vertical = 4.dp)
            )
            val says = stringResource(R.string.viewer_add_to_library)
            TextButton(onClick = onAdd, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp).testTag(VIEWER_ADD_TAG).semantics { contentDescription = says }) {
                Text(stringResource(R.string.doc_add), style = MaterialTheme.typography.labelLarge.cappedFontScale(), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** One action of the viewer's bottom bar. */
internal class ViewerBarAction(val key: String, val icon: ImageVector, val label: String, val onClick: () -> Unit)

/**
 * The viewer's actions, each with its name, where the thumb is (F795): the document page has its actions at the bottom too.
 * Equal shares of the width; at least 56 dp high; a label takes two lines and gets smaller before a word is cut.
 */
@Composable
internal fun ViewerBottomBar(actions: List<ViewerBarAction>, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp, shadowElevation = 8.dp, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().bottomBarPadding().padding(horizontal = 8.dp, vertical = 6.dp).testTag(VIEWER_BAR_TAG),
            horizontalArrangement = Arrangement.SpaceEvenly,
            // From the top, so the icons stay in one line when a large font wraps one label.
            verticalAlignment = Alignment.Top
        ) {
            actions.forEach { action ->
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button, onClick = action.onClick)
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .testTag(viewerBarTag(action.key)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(2.dp))
                    // A fifth of a phone is narrow: the label grows to 1.3 times at most, then gets smaller before a word is cut.
                    FitTextLines(action.label, style = MaterialTheme.typography.labelMedium.cappedFontScale(), textAlign = TextAlign.Center, minScale = 0.6f)
                }
            }
        }
    }
}

/** What else can be made of the PDF: the tools that are not on the bar, and Print. The sheet closes, then the row's action runs. */
@Composable
internal fun ViewerToolsSheet(rows: List<ViewerBarAction>, onDismiss: () -> Unit) {
    AppBottomSheet(onDismissRequest = onDismiss, fullHeightOnly = true, closeOnBack = true) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp).testTag(VIEWER_TOOLS_SHEET_TAG)) {
            Text(
                stringResource(R.string.lib_quick_pdf_tools),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp).semantics { heading() }
            )
            rows.forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { onDismiss(); row.onClick() }
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .testTag(viewerBarTag(row.key)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(row.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(16.dp))
                    Text(row.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

internal const val VIEWER_TITLE_TAG = "viewer_title"
internal const val VIEWER_NOT_IN_LIBRARY_TAG = "viewer_not_in_library"
internal const val VIEWER_ADD_TAG = "viewer_add_to_library"
internal const val VIEWER_BAR_TAG = "viewer_bar"
internal const val VIEWER_TOOLS_SHEET_TAG = "viewer_tools_sheet"

/** The tag of the bar action or sheet row [key] ("share", "markup", "sign", "edit_pdf", "tools", "fill", "compress", "protect", "print"). */
internal fun viewerBarTag(key: String) = "viewer_bar_$key"
