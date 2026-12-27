package com.example.scanpro.feature.tools

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet
import com.example.scanpro.core.ui.DecisionStyle
import kotlinx.coroutines.Job

/**
 * One run of a PDF tool. Tools run one at a time; a run left in the background while it only waits for a download gives its
 * turn away ([waiting]) and takes one again when nothing else runs or is open.
 */
internal class ToolRun {
    @Volatile var waiting = false
        set(value) { field = value; if (value) waited = true }

    /** It gave its turn away once: what the view model holds now (typed passwords, names, Try again) belongs to other tools. */
    @Volatile var waited = false
        private set
}

/** The run that gave its turn away, for its banner: what it is doing, and [job] to stop it. */
data class WaitingTool(val title: String, val status: String, val job: Job)

/** Why a tool did not start: [title] still runs ("Compressing PDF", null while a file is only being opened); [stop] ends it. */
class StillWorking(val title: String?, internal val job: Job, val stop: () -> Unit)

/** Says which tool is still running, with a way to stop it. A window, so it also shows over an editor whose Save was refused. */
@Composable
internal fun StillWorkingSheet(running: StillWorking, onDismiss: () -> Unit) {
    val name = running.title?.trimEnd('…', '.', ' ')
    DecisionSheet(
        title = stringResource(R.string.msg_tools_still_working),
        body = if (name.isNullOrBlank()) stringResource(R.string.tools_busy_body) else stringResource(R.string.tools_busy_body_named, name),
        actions = listOf(
            DecisionAction(stringResource(R.string.tools_busy_wait), DecisionStyle.PRIMARY, "still_working_wait", onDismiss),
            DecisionAction(stringResource(R.string.tools_busy_stop), DecisionStyle.DESTRUCTIVE, "still_working_stop") { onDismiss(); running.stop() }
        ),
        onDismiss = onDismiss
    )
}
