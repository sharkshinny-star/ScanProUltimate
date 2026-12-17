package com.example.scanpro.ui

import android.os.Build
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R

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
