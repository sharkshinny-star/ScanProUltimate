package com.example.scanpro.feature.feedback

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.ui.SupportMessage
import com.example.scanpro.core.ui.SupportTopic
import com.example.scanpro.core.ui.contactSupport
import kotlinx.coroutines.launch

internal const val SCAN_QUESTION_TAG = "scan_question"

/** What can be done at once about a scan that turned out badly. */
internal enum class ScanFix(@param:StringRes val label: Int) {
    RETAKE(R.string.scan_q_fix_retake),
    CROP(R.string.scan_q_fix_crop),
    CLEAN_UP(R.string.scan_q_fix_clean_up),
    FILTER(R.string.scan_q_fix_filter)
}

/** What can be wrong with a scan, in the words of someone looking at it, and what mends it (null: nothing in the app does). */
internal enum class ScanIssue(@param:StringRes val label: Int, val fix: ScanFix?) {
    BLURRY(R.string.scan_q_blurry, ScanFix.RETAKE),
    DARK(R.string.scan_q_dark, ScanFix.CLEAN_UP),
    EDGES(R.string.scan_q_edges, ScanFix.CROP),
    COLOURS(R.string.scan_q_colours, ScanFix.FILTER),
    HARD_TO_READ(R.string.scan_q_unreadable, ScanFix.FILTER),
    FINGER(R.string.scan_q_finger, ScanFix.CLEAN_UP),
    SLOW(R.string.scan_q_slow, null),
    OTHER(R.string.scan_q_other, null)
}

/** The fixes for the chosen issues, each once, in the order of [ScanFix]. */
internal fun fixesFor(issues: Collection<ScanIssue>): List<ScanFix> =
    issues.mapNotNull { it.fix }.toSet().sortedBy { it.ordinal }

/**
 * "How did your scan turn out?", once, inside the "Scan saved" sheet of the first scan (the owner's request of
 * 2026-12-22). Four or five stars: thanks, and nothing more. One to three: what is wrong, the button that mends it at
 * once, and an email to the developer, which leaves the phone only if the user sends it. Nothing is stored or counted,
 * and Google Play's rating card does not depend on the answer (no review gating).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScanQuestionCard(onFix: (ScanFix) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var rating by rememberSaveable { mutableIntStateOf(0) }
    var issues by rememberSaveable { mutableStateOf(emptyList<ScanIssue>()) }
    var skipped by rememberSaveable { mutableStateOf(false) }
    if (skipped) return
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth().testTag(SCAN_QUESTION_TAG)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        when {
                            rating == 0 -> R.string.scan_q_title
                            rating > 3 -> R.string.feedback_thanks_title
                            else -> R.string.scan_q_what_wrong
                        }
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite }
                )
                IconButton(onClick = { skipped = true }, modifier = Modifier.requiredSize(48.dp).testTag("scan_question_skip")) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.common_close))
                }
            }
            if (rating <= 3) {
                StarRow(rating = rating, onRate = { rating = it }, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            if (rating in 1..3) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
                    ScanIssue.entries.forEach { issue ->
                        FilterChip(
                            selected = issue in issues,
                            onClick = { issues = if (issue in issues) issues - issue else issues + issue },
                            label = { Text(stringResource(issue.label)) },
                            modifier = Modifier.testTag("scan_issue_${issue.name}")
                        )
                    }
                }
                fixesFor(issues).forEach { fix ->
                    FilledTonalButton(
                        onClick = { onFix(fix) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 8.dp, top = 4.dp).testTag("scan_fix_${fix.name}")
                    ) { Text(stringResource(fix.label), textAlign = TextAlign.Center) }
                }
                if (issues.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            val named = ScanIssue.entries.filter { it in issues }.joinToString { resources.getString(it.label) }
                            val mood = Mood.of(rating)
                            val lead = mood?.let { resources.getString(R.string.feedback_email_rating, it.rating, resources.getString(it.label)) + "\n" }.orEmpty()
                            scope.launch {
                                contactSupport(
                                    context, SupportTopic.ISSUE,
                                    SupportMessage(
                                        subject = resources.getString(R.string.feedback_email_issue_subject, named),
                                        text = lead + resources.getString(R.string.feedback_email_categories, named) + "\n\n"
                                    )
                                )
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).testTag("scan_question_send")
                    ) { Text(stringResource(R.string.scan_q_send), textAlign = TextAlign.Center) }
                    Text(
                        stringResource(R.string.scan_q_private),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp)
                    )
                }
            }
        }
    }
}
