package com.example.scanpro.feature.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import com.example.scanpro.R
import com.example.scanpro.core.ui.CoachMarks
import com.example.scanpro.core.ui.CoachMarksState
import com.example.scanpro.core.ui.CoachStep
import com.example.scanpro.core.ui.isTalkBackOn
import com.example.scanpro.core.ui.rememberCoachMarksState
import com.example.scanpro.core.ui.rememberPoliteAnnouncer
import com.example.scanpro.data.FirstRunHints
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Key of the result card's tour in [FirstRunHints]: armed after the welcome, seen once, reset by "Show introductions again". */
internal const val RESULT_TOUR_KEY = "result_save_share_tour"

/** Remembers that Save to device has been used once, so the small hint under the buttons can go. Kept apart from the tips, which "Show again" resets. */
internal object ResultSaveHint {
    private const val PREFS = "result_save_hint"
    private const val KEY_USED = "save_to_device_used"
    private fun prefs(context: Context) = (context.applicationContext ?: context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun used(context: Context): Boolean = prefs(context).getBoolean(KEY_USED, false)
    fun markUsed(context: Context) = prefs(context).edit { putBoolean(KEY_USED, true) }
}

/** An app that takes a shared PDF: its own label and icon, or (when none could be found) a generic stand-in. */
internal class ShareTarget(val label: String, val icon: Bitmap?, val generic: ImageVector? = null)

/**
 * Up to [limit] apps installed on this phone that accept a shared PDF, with their real icons and labels (the way the phone's
 * own share sheet shows them). Off the main thread. Empty when the query finds nothing (or is not allowed to see anything).
 */
internal suspend fun loadShareTargets(context: Context, limit: Int = 4): List<ShareTarget> = withContext(Dispatchers.IO) {
    runCatching {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_SEND).setType("application/pdf")
        val found = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        else @Suppress("DEPRECATION") pm.queryIntentActivities(intent, 0)
        found.filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .take(limit)
            .map { ShareTarget(it.loadLabel(pm).toString(), it.loadIcon(pm).toBitmap(96, 96)) }
    }.getOrDefault(emptyList())
}

/** Test hooks: force TalkBack on or off, capture the announcement, or replace the share-target query. */
internal class ResultCoachEnv(
    val talkBack: Boolean? = null,
    val announce: ((String) -> Unit)? = null,
    val shareTargets: (suspend (Context) -> List<ShareTarget>)? = null
)

/** What [ResultDialog] needs from the tour: the targets' state, whether it runs, and the hooks. */
internal class ResultCoach(
    val state: CoachMarksState,
    val steps: List<CoachStep>,
    private val running: Boolean,
    val talkBack: Boolean,
    val announce: (String) -> Unit,
    val finish: () -> Unit
) {
    /** The target the tour is on, or null when it is not running (or announced by TalkBack instead). */
    val currentKey: String? get() = if (running && !talkBack) steps.getOrNull(state.index)?.targetKey else null
    val showing: Boolean get() = running && steps.isNotEmpty()
}

@Composable
internal fun rememberResultCoach(file: File, multi: Boolean, env: ResultCoachEnv): ResultCoach {
    val context = LocalContext.current
    var running by remember { mutableStateOf(FirstRunHints.isDue(context, RESULT_TOUR_KEY)) }
    val state = rememberCoachMarksState()
    val isPdf = file.extension.equals("pdf", ignoreCase = true)
    val saveBody = stringResource(R.string.coach_save_body)
    val saveMore = stringResource(R.string.coach_save_more)
    val shareBody = stringResource(R.string.coach_share_body)
    val previewBody = stringResource(R.string.coach_preview_body)
    val steps = remember(multi, isPdf, saveBody, saveMore, shareBody, previewBody, env) {
        buildList {
            if (!multi) add(CoachStep("save", saveBody, saveMore))
            add(CoachStep("share", shareBody, extra = { SharePreviewRow(env) }))
            if (!multi && isPdf) add(CoachStep("open", previewBody))
        }
    }
    val talkBack = env.talkBack ?: isTalkBackOn(context)
    val announce = env.announce ?: rememberPoliteAnnouncer()
    return ResultCoach(state, steps, running, talkBack, announce) {
        if (running) {
            FirstRunHints.markSeen(context, RESULT_TOUR_KEY)
            running = false
        }
    }
}

/** The mini preview under "Share": installed apps, or generic chat, mail and cloud stand-ins. */
@Composable
private fun SharePreviewRow(env: ResultCoachEnv) {
    val context = LocalContext.current
    val targets by produceState<List<ShareTarget>?>(null) { value = env.shareTargets?.invoke(context) ?: loadShareTargets(context) }
    val loaded = targets ?: return
    val shown = loaded.ifEmpty {
        listOf(
            ShareTarget(stringResource(R.string.coach_generic_chat), null, Icons.Default.Chat),
            ShareTarget(stringResource(R.string.coach_generic_mail), null, Icons.Default.Email),
            ShareTarget(stringResource(R.string.coach_generic_cloud), null, Icons.Default.Cloud)
        )
    }
    Row(
        Modifier.fillMaxWidth().testTag(if (loaded.isEmpty()) "coach-share-generic" else "coach-share-apps"),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        shown.forEach { t ->
            Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (t.icon != null) Image(remember(t.icon) { t.icon.asImageBitmap() }, contentDescription = null, modifier = Modifier.size(40.dp))
                else Icon(t.generic ?: Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                Text(t.label, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Draws the tour over the area it is given; nothing when it is not running. */
@Composable
internal fun ResultCoachOverlay(coach: ResultCoach, modifier: Modifier) {
    if (!coach.showing) return
    CoachMarks(coach.state, coach.steps, onFinish = coach.finish, modifier = modifier, talkBack = coach.talkBack, announce = coach.announce)
}
