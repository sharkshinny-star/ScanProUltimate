package com.example.scanpro.feature.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.R
import com.example.scanpro.core.plan.Plan
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import com.example.scanpro.core.util.findActivity

/**
 * Shown when a tool that needs Plus is opened without it (F807). It never appears today: the app's only plan allows every
 * tool (`core/plan/Plan.kt`). One honest sheet: what Plus adds, one payment with its price when the store has given it,
 * Restore purchase, and Not now. It closes by itself once Plus is owned. Never shown at start-up or over unsaved work:
 * it stands only where a tool would have opened.
 */
@Composable
internal fun PlusSheet(toolName: String, plan: Plan, onDismiss: () -> Unit) {
    val owned by plan.owned.collectAsStateWithLifecycle()
    val price by plan.price.collectAsStateWithLifecycle()
    LaunchedEffect(owned) { if (owned) onDismiss() }
    val activity = LocalContext.current.findActivity()
    DecisionSheet(
        title = stringResource(R.string.plus_title),
        body = stringResource(R.string.plus_body, toolName),
        header = {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag(PLUS_POINTS_TAG)) {
                listOf(R.string.plus_point_edit, R.string.plus_point_convert, R.string.plus_point_many).forEach { point ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(point), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        actions = listOf(
            DecisionAction(
                price?.let { stringResource(R.string.plus_buy_price, it) } ?: stringResource(R.string.plus_buy),
                DecisionStyle.PRIMARY, PLUS_BUY_TAG
            ) { activity?.let(plan::buy) },
            DecisionAction(stringResource(R.string.plus_restore), DecisionStyle.OUTLINED, PLUS_RESTORE_TAG) { plan.restore() },
            DecisionAction(stringResource(R.string.plus_not_now), DecisionStyle.SECONDARY, PLUS_NOT_NOW_TAG, onDismiss)
        ),
        onDismiss = onDismiss
    )
}

internal const val PLUS_POINTS_TAG = "plus_points"
internal const val PLUS_BUY_TAG = "plus_buy"
internal const val PLUS_RESTORE_TAG = "plus_restore"
internal const val PLUS_NOT_NOW_TAG = "plus_not_now"
