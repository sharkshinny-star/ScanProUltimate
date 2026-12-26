package com.example.scanpro.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.PasswordEye

internal const val IMPORT_PASSWORD_FIELD_TAG = "import-password-field"

/**
 * Asks for the password of a protected PDF that is being imported. Moved out of `ScanProApp` unchanged, plus (F427) a
 * show/hide eye and the keyboard's Done key doing what the Import button does. [request] only keys the typed text, so
 * a new request starts empty. [permissions]: the PDF opens, but its limits need the permissions password.
 */
@Composable
internal fun PdfImportPasswordDialog(request: Any?, wrongPassword: Boolean, onCancel: () -> Unit, permissions: Boolean = false, onImport: (String) -> Unit) {
    var password by remember(request) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.ui_pdf_password_title)) },
        text = {
            PdfImportPasswordFields(password, { password = it }, wrongPassword, permissions, onDone = { if (password.isNotEmpty()) onImport(password) })
        },
        confirmButton = { TextButton(enabled = password.isNotEmpty(), onClick = { onImport(password) }) { Text(stringResource(R.string.ui_pdf_password_import)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** The dialog's body, apart from its window, so a layout test can render the real field (dialogs with a text field never go idle in Robolectric). */
@Composable
internal fun PdfImportPasswordFields(password: String, onPasswordChange: (String) -> Unit, wrongPassword: Boolean, permissions: Boolean = false, onDone: () -> Unit) {
    var passwordVisible by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(stringResource(if (permissions) R.string.ui_pdf_password_permissions_body else R.string.ui_pdf_password_body))
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            singleLine = true,
            isError = wrongPassword,
            label = { Text(stringResource(if (permissions) R.string.r7_protect_permissions_label else R.string.ui_password_label)) },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            // A password type (even while shown) keeps the keyboard from learning the password or suggesting it later.
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            trailingIcon = { PasswordEye(passwordVisible) { passwordVisible = !passwordVisible } },
            modifier = Modifier.padding(top = 12.dp).testTag(IMPORT_PASSWORD_FIELD_TAG)
        )
        if (wrongPassword) {
            Text(stringResource(R.string.ui_pdf_password_wrong), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
