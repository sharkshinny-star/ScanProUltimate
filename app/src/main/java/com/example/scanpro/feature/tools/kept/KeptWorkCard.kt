package com.example.scanpro.feature.tools.kept

import com.example.scanpro.core.designsystem.softLift
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import com.example.scanpro.core.ui.DecisionAction
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle

internal const val KEPT_CARD_TAG = "kept_card"
internal const val KEPT_CONTINUE_TAG = "kept_continue"
internal const val KEPT_REMOVE_TAG = "kept_remove"
internal const val KEPT_HOME_TAG = "kept_home"
internal const val KEPT_ALL_TAG = "kept_show_all"

/** The one small card on the Tools tab for work left unfinished when the app was closed: the newest, the others on request. */
@Composable
internal fun KeptWorkCard(items: List<KeptWork>, onContinue: (KeptWork) -> Unit, onRemove: (KeptWork) -> Unit, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    var all by rememberSaveable { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = modifier.fillMaxWidth().testTag(KEPT_CARD_TAG)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            (if (all) items else items.take(1)).forEachIndexed { i, work ->
                if (i > 0) HorizontalDivider(Modifier.padding(end = 8.dp, bottom = 12.dp))
                KeptRow(work, onContinue, onRemove)
            }
            if (items.size > 1) TextButton(onClick = { all = !all }, modifier = Modifier.heightIn(min = 48.dp).testTag(KEPT_ALL_TAG)) {
                Text(if (all) stringResource(R.string.kept_show_less) else stringResource(R.string.kept_show_all, items.size))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeptRow(work: KeptWork, onContinue: (KeptWork) -> Unit, onRemove: (KeptWork) -> Unit) {
    val name = work.shownName()
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text(
            if (name == null) stringResource(R.string.kept_continue_pictures) else stringResource(R.string.kept_continue_editing, name),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 8.dp)
        )
        if (work.pages > 0) Text(pluralStringResource(R.plurals.kept_pages, work.pages, work.pages), style = MaterialTheme.typography.bodySmall)
        // The buttons wrap to a second line where a language or a large text needs it.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            Button(onClick = { onContinue(work) }, modifier = Modifier.heightIn(min = 48.dp).testTag(KEPT_CONTINUE_TAG)) {
                Text(stringResource(R.string.annotate_keep_editing))
            }
            TextButton(onClick = { onRemove(work) }, modifier = Modifier.heightIn(min = 48.dp).testTag(KEPT_REMOVE_TAG)) {
                Text(stringResource(R.string.kept_remove))
            }
        }
    }
}

/** Home's tap on [KeptHomeRow]: the Tools tab goes on with this kept work once it is on screen. */
internal object KeptContinueRequest {
    val pending = MutableStateFlow<String?>(null)
}

/**
 * Home's one slim line for the newest unfinished work (owner, 2027-01-01: no larger than that); nothing when all is finished.
 * Removing it, and the others, stay on the Tools tab.
 */
@Composable
internal fun KeptHomeRow(work: KeptWork, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = work.shownName()
    Surface(
        onClick = onClick, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).softLift(RoundedCornerShape(24.dp)).testTag(KEPT_HOME_TAG)
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.EditNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
                if (name == null) stringResource(R.string.kept_continue_pictures) else stringResource(R.string.kept_continue_editing, name),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** The name to show for [this], or null for the pictures of a new PDF: nothing of a closed locked folder's scan (F793). */
@Composable
private fun KeptWork.shownName(): String? = if (isPrivate) stringResource(R.string.kept_private_name) else name

/** Asked once before kept work is deleted. */
@Composable
internal fun RemoveKeptSheet(work: KeptWork, onRemove: () -> Unit, onDismiss: () -> Unit) = DecisionSheet(
    title = stringResource(R.string.kept_remove_title),
    body = work.shownName()?.let { stringResource(R.string.kept_remove_body, it) } ?: stringResource(R.string.kept_remove_body_pictures),
    actions = listOf(
        DecisionAction(stringResource(R.string.kept_keep), DecisionStyle.PRIMARY, "kept_keep", onDismiss),
        DecisionAction(stringResource(R.string.kept_remove), DecisionStyle.DESTRUCTIVE_TEXT, "kept_remove_confirm", onRemove)
    ),
    onDismiss = onDismiss
)

/** More unfinished files than are kept: nothing goes until the person says so. */
@Composable
internal fun TooManyKeptSheet(oldest: KeptWork, onRemoveOldest: () -> Unit, onDismiss: () -> Unit) = DecisionSheet(
    title = stringResource(R.string.kept_too_many_title),
    body = oldest.shownName()?.let { stringResource(R.string.kept_too_many_body, KeptWorkStore.MAX_KEPT, it) }
        ?: stringResource(R.string.kept_too_many_body_pictures, KeptWorkStore.MAX_KEPT),
    actions = listOf(
        DecisionAction(stringResource(R.string.kept_keep_all), DecisionStyle.PRIMARY, "kept_keep_all", onDismiss),
        DecisionAction(stringResource(R.string.kept_remove_oldest), DecisionStyle.DESTRUCTIVE_TEXT, "kept_remove_oldest", onRemoveOldest)
    ),
    onDismiss = onDismiss
)

/** The PDF the kept work belongs to was moved, deleted or changed: what can still be done. [onUseCopy] is null when there is no copy to go on from. */
@Composable
internal fun OriginalMissingSheet(
    work: KeptWork, state: OriginalState, onContinueAnyway: () -> Unit, onUseCopy: (() -> Unit)?, onChooseAgain: () -> Unit,
    onRemove: () -> Unit, onDismiss: () -> Unit
) {
    // It starts the sentence.
    val name = work.shownName().orEmpty().let { if (work.isPrivate) it.replaceFirstChar(Char::uppercase) else it }
    val changed = state == OriginalState.CHANGED
    DecisionSheet(
        title = stringResource(if (changed) R.string.kept_changed_title else R.string.kept_gone_title),
        body = stringResource(if (changed) R.string.kept_changed_body else R.string.kept_gone_body, name),
        actions = listOfNotNull(
            if (changed) DecisionAction(stringResource(R.string.kept_continue_anyway), DecisionStyle.PRIMARY, "kept_anyway", onContinueAnyway)
            else onUseCopy?.let { DecisionAction(stringResource(R.string.kept_use_copy), DecisionStyle.PRIMARY, "kept_use_copy", it) },
            DecisionAction(stringResource(R.string.kept_choose_again), DecisionStyle.OUTLINED, "kept_choose_again", onChooseAgain),
            DecisionAction(stringResource(R.string.kept_remove), DecisionStyle.DESTRUCTIVE_TEXT, "kept_remove_gone", onRemove)
        ),
        onDismiss = onDismiss
    )
}
