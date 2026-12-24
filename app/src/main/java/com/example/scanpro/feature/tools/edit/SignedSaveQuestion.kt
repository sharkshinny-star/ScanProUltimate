package com.example.scanpro.feature.tools.edit

import android.net.Uri
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingState
import com.example.scanpro.feature.tools.SaveRequest
import com.example.scanpro.feature.tools.SaveTarget
import com.example.scanpro.imaging.SIGNATURE_CHECK_TIMEOUT_MS
import com.example.scanpro.imaging.SignatureState
import com.example.scanpro.imaging.answerWithin

/** What [check] says about [source], run once per source off the main thread; null until it answers, UNKNOWN when too slow. */
@Composable
internal fun rememberSignatureState(source: Uri, check: (Uri) -> SignatureState): SignatureState? {
    var signed by remember(source) { mutableStateOf<SignatureState?>(null) }
    LaunchedEffect(source) { signed = answerWithin(SIGNATURE_CHECK_TIMEOUT_MS, SignatureState.UNKNOWN) { check(source) } }
    return signed
}

/**
 * The step between the Save sheet and the save of a filled form: [request] is saved at once when the PDF is not [signed],
 * waits while that is still being checked (null), and is asked about first when the PDF is, or might be, digitally signed.
 * Compose it after the editor's own window, so that it is on top.
 */
@Composable
internal fun SignedSaveQuestion(request: SaveRequest, signed: SignatureState?, onSave: () -> Unit, onCancel: () -> Unit) {
    val unsure = signed == SignatureState.UNKNOWN
    when {
        signed == null -> AlertDialog(
            onDismissRequest = onCancel,
            text = { FileLoadingState(stringResource(R.string.cvt_repair_checking), Modifier.fillMaxWidth()) },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } }
        )
        signed == SignatureState.NOT_SIGNED -> LaunchedEffect(request) { onSave() }
        request.target == SaveTarget.REPLACE_ORIGINAL -> SignedOriginalWarning(onConfirm = onSave, onDismiss = onCancel, unsure = unsure)
        else -> SignedCopyWarning(onConfirm = onSave, onDismiss = onCancel, unsure = unsure)
    }
}
