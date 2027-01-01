package com.example.scanpro.feature.feedback

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import com.example.scanpro.core.designsystem.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.MotionTokens
import com.example.scanpro.core.designsystem.rememberMotionEnabled
import com.example.scanpro.core.ui.SupportMessage
import com.example.scanpro.core.ui.SupportTopic
import com.example.scanpro.core.ui.contactSupport
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val SCAN_QUESTION_TAG = "scan_question"

/** What can be done at once about a scan that turned out badly. */
enum class ScanFix(@param:StringRes val label: Int) {
    RETAKE(R.string.scan_q_fix_retake),
    CROP(R.string.scan_q_fix_crop),
    CLEAN_UP(R.string.scan_q_fix_clean_up),
    FILTER(R.string.scan_q_fix_filter)
}

/** What can be wrong with a scan, in the words of someone looking at it, and what mends it (null: nothing in the app does). */
internal enum class ScanIssue(@param:StringRes val label: Int, val fix: ScanFix?) {
    EDGES(R.string.scan_q_edges, ScanFix.CROP),
    BLURRY(R.string.scan_q_blurry, ScanFix.RETAKE),
    DARK(R.string.scan_q_dark, ScanFix.CLEAN_UP),
    COLOURS(R.string.scan_q_colours, ScanFix.FILTER),
    OTHER(R.string.scan_q_other, null)
}

/** The three faces; [mood] is the same answer on the five-step scale of the rating sheet, for the email. */
internal enum class ScanFace(@param:StringRes val label: Int, val mood: Mood) {
    SAD(R.string.scan_q_sad, Mood.POOR),
    OKAY(R.string.scan_q_okay, Mood.OKAY),
    HAPPY(R.string.scan_q_happy, Mood.LOVED)
}

internal const val SCAN_FACES_TAG = "scan_question_faces"
private const val THANKS_MS = 2_200L

/**
 * "Happy with this scan?", once, inside the "Scan saved" sheet of the first scan (F904; the owner's request of
 * 2026-12-25). A happy face: thanks, and the row folds away. The others: what is wrong, the one button that mends it at
 * once, and an email to the developer, which leaves the phone only if the user sends it. The faces stay, so an answer
 * can be changed. Nothing is stored or counted, and Google Play's rating card does not depend on the answer (no review
 * gating).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScanQuestionCard(onFix: (ScanFix) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val motion = rememberMotionEnabled()
    var face by rememberSaveable { mutableStateOf<ScanFace?>(null) }
    var issue by rememberSaveable { mutableStateOf<ScanIssue?>(null) }
    var folded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(face) { if (face == ScanFace.HAPPY) { delay(THANKS_MS); folded = true } }
    AnimatedVisibility(
        visible = !folded, modifier = modifier,
        enter = EnterTransition.None,
        exit = if (motion) shrinkVertically(tween(MotionTokens.MEDIUM_MS)) + fadeOut(tween(MotionTokens.SMALL_MS)) else ExitTransition.None
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().testTag(SCAN_QUESTION_TAG)) {
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    .then(if (motion) Modifier.animateContentSize(tween(MotionTokens.MEDIUM_MS)) else Modifier)
            ) {
                val title: @Composable (Modifier) -> Unit = { place ->
                    Column(place) {
                        Text(
                            stringResource(
                                when (face) {
                                    null -> R.string.scan_q_title
                                    ScanFace.HAPPY -> R.string.feedback_thanks_title
                                    else -> R.string.scan_q_what_wrong
                                }
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }
                        )
                        if (face == ScanFace.HAPPY) {
                            Text(stringResource(R.string.scan_q_glad), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (face == ScanFace.HAPPY) {
                    title(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                } else if (LocalDensity.current.fontScale > 1.3f) {
                    title(Modifier.fillMaxWidth())
                    FaceRow(face, { face = it; issue = null }, motion, Modifier.align(Alignment.CenterHorizontally))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        title(Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        FaceRow(face, { face = it; issue = null }, motion)
                    }
                }
                if (face == ScanFace.SAD || face == ScanFace.OKAY) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        ScanIssue.entries.forEach { one ->
                            FilterChip(
                                selected = one == issue,
                                onClick = { issue = if (one == issue) null else one },
                                label = { Text(stringResource(one.label)) },
                                modifier = Modifier.testTag("scan_issue_${one.name}")
                            )
                        }
                    }
                }
                issue?.let { chosen ->
                    chosen.fix?.let { fix ->
                        FilledTonalButton(
                            onClick = { onFix(fix) },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp).testTag("scan_fix_${fix.name}")
                        ) { Text(stringResource(fix.label), textAlign = TextAlign.Center) }
                    }
                    TextButton(
                        onClick = {
                            val named = resources.getString(chosen.label)
                            val lead = face?.mood?.let { resources.getString(R.string.feedback_email_rating, it.rating, resources.getString(it.label)) + "\n" }.orEmpty()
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
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/** Not happy, okay, happy: three drawn faces, each a 48 dp button; the chosen one is larger on its own circle. */
@Composable
private fun FaceRow(chosen: ScanFace?, onChoose: (ScanFace) -> Unit, motion: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.selectableGroup().testTag(SCAN_FACES_TAG), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ScanFace.entries.forEach { face ->
            val on = face == chosen
            val grow by animateFloatAsState(if (on) 1f else 0.86f, if (motion) spring(dampingRatio = 0.45f, stiffness = 500f) else snap(), label = "face")
            val name = stringResource(face.label)
            val ink = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
            Canvas(
                Modifier
                    .requiredSize(48.dp)
                    .clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onChoose(face) })
                    .semantics { contentDescription = name }
                    .testTag("scan_face_${face.name}")
                    .graphicsLayer { scaleX = grow; scaleY = grow }
            ) {
                val line = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round)
                val s = 34.dp.toPx()
                val o = (size.width - s) / 2
                fun at(x: Float, y: Float) = Offset(o + s * x, o + s * y)
                drawCircle(ink, s * 0.42f, center, style = line)
                drawCircle(ink, s * 0.05f, at(0.36f, 0.41f))
                drawCircle(ink, s * 0.05f, at(0.64f, 0.41f))
                val mouth = Path().apply {
                    // The ends of the mouth and how far its middle is pulled up or down.
                    val (ends, pull) = when (face) {
                        ScanFace.SAD -> 0.69f to 0.52f
                        ScanFace.OKAY -> 0.64f to 0.64f
                        ScanFace.HAPPY -> 0.58f to 0.8f
                    }
                    val from = at(0.33f, ends); val middle = at(0.5f, pull); val to = at(0.67f, ends)
                    moveTo(from.x, from.y)
                    quadraticTo(middle.x, middle.y, to.x, to.y)
                }
                drawPath(mouth, ink, style = line)
            }
        }
    }
}
