package com.example.scanpro.ui

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.scanpro.R
import com.example.scanpro.data.FirstRunHints
import kotlinx.coroutines.delay

/**
 * Whether the one-off notification ask is due (U22): only after a first "Scan saved" sheet has come and gone, never in
 * a session that already asked something else, on Android 13 and later, for someone new (hints armed, not asked
 * before) who has not already allowed it.
 */
internal fun notificationsAskDue(
    sawScanSaved: Boolean,
    scanSavedOpen: Boolean,
    askedThisSession: Boolean,
    sdk: Int,
    hintDue: Boolean,
    alreadyGranted: Boolean
): Boolean = sawScanSaved && !scanSavedOpen && !askedThisSession && sdk >= Build.VERSION_CODES.TIRAMISU && hintDue && !alreadyGranted

/**
 * One line of context before Android's own notification prompt, which cannot say why it asks. "Allow" opens the system
 * prompt; "Not now" asks for nothing and the question is not repeated (Settings > Notifications can still turn them on).
 */
@Composable
internal fun NotificationsAskDialog(onAllow: () -> Unit, onNotNow: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(R.string.ux3_notify_title)) },
        text = { Text(stringResource(R.string.ui_permission_notifications_body)) },
        confirmButton = { TextButton(onClick = onAllow, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ui_permissions_allow)) } },
        dismissButton = { TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ui_permissions_not_now)) } }
    )
}

/**
 * The one-off notification ask, end to end (U22): once [notificationsAskDue], waits a beat after the "Scan saved" sheet has
 * slid away, then marks the ask done and opens [NotificationsAskDialog]. The wait comes first, and nothing suspends after the
 * first state write: writing [onAsked] makes the ask no longer due, which cancels this effect (N1: with the flag set before
 * the delay the dialog never opened, and the ask was already recorded as done). The open state survives a relock.
 */
@Composable
internal fun NotificationsAskHost(
    sawScanSaved: Boolean,
    scanSavedOpen: Boolean,
    askedThisSession: Boolean,
    onAsked: () -> Unit,
    sdk: Int = Build.VERSION.SDK_INT
) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var open by rememberSaveable { mutableStateOf(false) }
    val due = notificationsAskDue(
        sawScanSaved = sawScanSaved,
        scanSavedOpen = scanSavedOpen,
        askedThisSession = askedThisSession,
        sdk = sdk,
        hintDue = FirstRunHints.isDue(context, FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE),
        alreadyGranted = sdk >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    )
    LaunchedEffect(due) {
        if (due) {
            delay(400)
            onAsked()
            FirstRunHints.markSeen(context, FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE)
            open = true
        }
    }
    if (open) {
        NotificationsAskDialog(
            onAllow = {
                open = false
                if (sdk >= Build.VERSION_CODES.TIRAMISU) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            },
            onNotNow = { open = false }
        )
    }
}
