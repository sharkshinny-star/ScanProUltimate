package com.example.scanpro.feature.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.remember
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.cappedFontScale

/** Height of the Files segment row: one line of label, a comfortable touch target. */
internal val FILES_SEGMENT_HEIGHT = 44.dp

/** Test tag of the segment row, and the prefix of each chip's tag ("files-segment-scans", "-tools", "-phone"). */
internal const val FILES_SEGMENT_ROW_TAG = "files-segment-row"
internal fun filesSegmentTag(segment: FilesSegment) = "files-segment-" + segment.name.lowercase()

/**
 * The Files segments as three pill chips on one line: an icon and a short label ("Scans", "Tools", "Phone"), the selection
 * shown by the fill alone (no tick that steals width). TalkBack reads the full name ("Made with tools", "On this phone").
 * The chips share the width while their labels fit; with a longer script or a 200 % font they keep their own width and the
 * row scrolls sideways, the chosen chip scrolled into view. A label is never cut or wrapped. Fixed height, so no parent can
 * stretch it.
 */
@Composable
internal fun FilesSegmentRow(
    segments: List<FilesSegment>,
    selected: FilesSegment,
    enabled: Boolean,
    onSelect: (FilesSegment) -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = 8.dp
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxWidth().testTag(FILES_SEGMENT_ROW_TAG)) {
        // Each chip is at least a share of the row, so short labels fill it evenly; longer ones push past it and scroll.
        val share: Dp = ((maxWidth - 32.dp - spacing * (segments.size - 1)) / segments.size).coerceAtLeast(72.dp)
        Row(
            Modifier.horizontalScroll(scroll).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            segments.forEach { option ->
                val full = stringResource(
                    when (option) {
                        FilesSegment.SCANS -> R.string.phone_files_tab_mine
                        FilesSegment.TOOLS -> R.string.phone_files_processed
                        FilesSegment.PHONE -> R.string.phone_files_tab_phone
                    }
                )
                val short = stringResource(
                    when (option) {
                        FilesSegment.SCANS -> R.string.phone_files_tab_mine
                        FilesSegment.TOOLS -> R.string.nav_tab_tools
                        FilesSegment.PHONE -> R.string.files_seg_phone
                    }
                )
                val on = option == selected
                val requester = remember { BringIntoViewRequester() }
                LaunchedEffect(on) { if (on) requester.bringIntoView() }
                val container = animateColorAsState(
                    if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface, label = "segment"
                )
                Surface(
                    shape = CircleShape,
                    color = container.value,
                    contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    border = if (on) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .bringIntoViewRequester(requester)
                        .requiredHeight(FILES_SEGMENT_HEIGHT)
                        .widthIn(min = share)
                        .alpha(if (enabled) 1f else 0.6f)
                        .testTag(filesSegmentTag(option))
                        .semantics { contentDescription = full }
                        .selectable(selected = on, enabled = enabled, role = Role.Tab, onClick = { onSelect(option) })
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            when (option) {
                                FilesSegment.SCANS -> Icons.Rounded.Description
                                FilesSegment.TOOLS -> Icons.Rounded.Handyman
                                FilesSegment.PHONE -> Icons.Rounded.PhoneAndroid
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            short,
                            style = MaterialTheme.typography.labelLarge.cappedFontScale(),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}
