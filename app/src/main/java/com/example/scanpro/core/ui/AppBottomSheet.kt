package com.example.scanpro.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import kotlinx.coroutines.launch

internal const val SHEET_HANDLE_TAG = "sheet_drag_handle"

/**
 * The app's bottom sheet: the shared sheets ([DecisionSheet], the tools' choice and save sheets, the file actions) open
 * through this one, so they behave alike.
 *
 * - A handle on top, 48 dp tall and as wide as the sheet, named for TalkBack. Dragging it (or the sheet) moves the sheet.
 *   Material wraps the handle in its own click area and TalkBack actions (expand, collapse, close), so the handle adds
 *   only its name: a tap at half height opens the sheet to full height.
 * - Content taller than half the screen opens at half height and is dragged (or tapped) to full height, where it
 *   scrolls. Shorter content opens whole, as before: a sheet that fits in half the screen has only that height.
 * - With [fullHeightOnly] the sheet always opens whole: for a sheet with a Save or confirm button pinned at its foot,
 *   which would be below the screen's edge at half height.
 * - Material's sheet insets include the keyboard, so the content ends above it and never under it; a half-height sheet
 *   goes to full height when the keyboard opens, so the field being typed in is on screen.
 * - With [closeOnBack] Back closes the sheet in one step also from full height, where Material's own Back first goes down
 *   to half height.
 * - When [showWhole] becomes true the sheet goes to full height (content was opened in it that half height would hide); it
 *   can still be dragged down.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    fullHeightOnly: Boolean = false,
    closeOnBack: Boolean = false,
    showWhole: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = fullHeightOnly)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        dragHandle = { AppSheetDragHandle() }
    ) {
        val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        LaunchedEffect(keyboardOpen) {
            if (keyboardOpen && sheetState.currentValue == SheetValue.PartiallyExpanded) sheetState.expand()
        }
        LaunchedEffect(showWhole) {
            if (showWhole) {
                // Two frames: the sheet's heights are worked out again first for the content that was just opened.
                repeat(2) { withFrameNanos {} }
                if (sheetState.hasExpandedState) sheetState.expand()
            }
        }
        if (closeOnBack) {
            val scope = rememberCoroutineScope()
            BackHandler(enabled = sheetState.currentValue == SheetValue.Expanded && sheetState.hasPartiallyExpandedState) {
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() }
            }
        }
        content()
    }
}

/** The sheet's handle: a 48 dp target across the sheet with the small bar in its middle. */
@Composable
private fun AppSheetDragHandle() {
    val label = stringResource(R.string.sheet_drag_handle)
    Box(
        Modifier.fillMaxWidth().requiredHeight(48.dp).testTag(SHEET_HANDLE_TAG).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.requiredSize(width = 40.dp, height = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant))
    }
}
