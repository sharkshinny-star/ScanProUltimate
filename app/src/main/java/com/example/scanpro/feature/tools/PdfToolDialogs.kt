package com.example.scanpro.feature.tools

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.scanpro.core.ui.coachTarget
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfSecurity
import com.example.scanpro.core.designsystem.scenes.ProcessingDots
import com.example.scanpro.imaging.PdfToolsEngine
import kotlin.math.ln
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.example.scanpro.imaging.ProtectRequest

// PDF to images and Images to PDF moved to ConvertToolPages.kt (F211).

internal const val TOOL_PASSWORD_FIELD_TAG = "tool-password-field"
internal const val TOOL_PASSWORD_CONFIRM_FIELD_TAG = "tool-password-confirm-field"
internal const val TOOL_PERMISSIONS_FIELD_TAG = "tool-permissions-field"
internal const val TOOL_PERMISSIONS_CONFIRM_FIELD_TAG = "tool-permissions-confirm-field"
internal const val PROTECT_OPEN_CARD_TAG = "protect-option-open"
internal const val PROTECT_RESTRICT_CARD_TAG = "protect-option-restrict"

@Composable
internal fun PasswordDialog(
    isProtect: Boolean,
    initialError: String? = null,
    /** Set when Merge asks for the password of this file: the dialog names it and the button carries on merging. */
    mergeFileName: String? = null,
    /** The file being protected or unlocked, shown above the question; not set when Merge asks. */
    fileUri: Uri? = null,
    /** Unlock only: the file has limits, so its permissions password is the one asked for. */
    forPermissions: Boolean = false,
    /** Protect only: the picked file already needs a password, and the person chose to remove it first. */
    onUnlockInstead: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    /** T8, Protect: called instead of [onConfirm] with what was chosen (open password, restrictions or both). */
    onConfirmProtect: ((ProtectRequest) -> Unit)? = null,
    onConfirm: (String) -> Unit
) {
    val context = LocalContext.current
    // Protect: find out before any typing whether the file already needs a password to open. Null while checking.
    // A file that cannot be read at all counts as not protected here; the tool itself then explains the problem.
    val alreadyProtected by androidx.compose.runtime.produceState<Boolean?>(
        initialValue = if (isProtect && fileUri != null) null else false,
        key1 = fileUri,
        key2 = isProtect
    ) {
        if (isProtect && fileUri != null) {
            value = runCatching { PdfToolsEngine.needsOpenPassword(context, fileUri) }.getOrDefault(false)
        } else {
            // "Remove password first" turns this same dialog into Unlock: the old notice must not stay.
            value = false
        }
    }
    val blocked = alreadyProtected == true
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    // T8: the two kinds of protection, as option cards; a password to open is the default, as before.
    val choosing = isProtect && mergeFileName == null && onConfirmProtect != null
    var needOpen by rememberSaveable { mutableStateOf(true) }
    var restrict by rememberSaveable { mutableStateOf(false) }
    var permissions by remember { mutableStateOf("") }
    var permissionsConfirm by remember { mutableStateOf("") }
    val both = choosing && needOpen && restrict
    var errorText by remember(initialError) { mutableStateOf(initialError) }
    // Unlocking must accept whatever password the file already has, however short.
    val minimum = if (isProtect) PdfSecurity.MIN_PASSWORD_LENGTH else 1
    // Read here: the confirm button's onClick is not a composable scope.
    val tooShortError = pluralStringResource(R.plurals.tools_password_too_short, minimum, minimum)
    val enterPasswordError = stringResource(R.string.tools_password_enter)
    val mismatchError = stringResource(R.string.tools_password_mismatch)
    val samePasswordsError = stringResource(R.string.r7_protect_err_same_passwords)

    // One check for the button and for the keyboard's Done key (F427).
    val submit: () -> Unit = {
        if (alreadyProtected == null) {
            // Still checking: the fields are hidden then, so this only guards a later layout change (R215).
        } else if (blocked) {
            onUnlockInstead?.invoke() ?: onDismiss()
        } else if (password.length < minimum) {
            errorText = if (isProtect) tooShortError else enterPasswordError
        } else if (isProtect && confirm != password) {
            errorText = mismatchError
        } else if (both && permissions.length < minimum) {
            errorText = tooShortError
        } else if (both && permissionsConfirm != permissions) {
            errorText = mismatchError
        } else if (both && permissions == password) {
            errorText = samePasswordsError
        } else if (choosing && (needOpen || restrict)) {
            onConfirmProtect!!.invoke(
                ProtectRequest(
                    openPassword = password.takeIf { needOpen },
                    permissionsPassword = if (!restrict) null else if (needOpen) permissions else password
                )
            )
        } else if (!choosing) {
            onConfirm(password)
        }
    }

    // A full tool page (F146) instead of a pop-up: options on cards, the button always in reach at the bottom.
    ToolPage(
        title = stringResource(
                    when {
                        mergeFileName != null -> R.string.ui_pdf_password_title
                        isProtect -> R.string.tools_password_protect_title
                        else -> R.string.tools_unlock_pdf
                    }
                ),
        onClose = onDismiss,
        actionLabel = stringResource(
            when {
                mergeFileName != null -> R.string.tools_unlock_and_add
                blocked && onUnlockInstead != null -> R.string.tools_protect_remove_password_first
                blocked -> R.string.common_close
                isProtect -> R.string.tools_protect_pdf
                else -> R.string.tools_unlock_pdf
            }
        ),
        onAction = submit,
        // Waits the moment the check takes, so a protected file is never sent to be protected again.
        actionEnabled = alreadyProtected != null && (!choosing || needOpen || restrict),
        actionSupport = null,
        // Merge asks for a password on its own behalf: no demonstration of Protect or Unlock there.
        demoToolId = if (mergeFileName != null) null else if (isProtect) "protect" else "unlock"
    ) {
            Column {
                if (fileUri != null) {
                    PickedFileRow(fileUri)
                    Spacer(modifier = Modifier.height(12.dp))
                }
                if (alreadyProtected == null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                        ProcessingDots(MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.msg_tools_checking_protection),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    return@Column
                }
                if (blocked) {
                    AlreadyProtectedNotice()
                    return@Column
                }
                Text(
                    when {
                        mergeFileName != null -> stringResource(R.string.tools_merge_password_prompt, mergeFileName)
                        isProtect -> pluralStringResource(R.plurals.tools_password_protect_warning, PdfSecurity.MIN_PASSWORD_LENGTH, PdfSecurity.MIN_PASSWORD_LENGTH)
                        else -> stringResource(if (forPermissions) R.string.tools_unlock_limits_prompt else R.string.tools_password_unlock_prompt)
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (mergeFileName != null) {
                    // The pages leave the protected file behind: say so before the user carries on.
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.tools_merge_password_unprotected_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (choosing) {
                    ToolTour("protect", ready = password.isEmpty() && !restrict)
                    Spacer(modifier = Modifier.height(12.dp))
                    ProtectOptionCard(
                        title = stringResource(R.string.r7_protect_option_open),
                        example = stringResource(R.string.r7_protect_option_open_example),
                        checked = needOpen,
                        onChange = { needOpen = it; errorText = null },
                        modifier = Modifier.testTag(PROTECT_OPEN_CARD_TAG)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ProtectOptionCard(
                        title = stringResource(R.string.r7_protect_option_restrict),
                        example = stringResource(R.string.r7_protect_option_restrict_example),
                        checked = restrict,
                        onChange = { restrict = it; errorText = null },
                        modifier = Modifier.coachTarget("protect-restrict").testTag(PROTECT_RESTRICT_CARD_TAG)
                    )
                    if (!needOpen && !restrict) {
                        Text(
                            stringResource(R.string.r7_protect_choose_one),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    if (restrict) {
                        Spacer(modifier = Modifier.height(4.dp))
                        ToolHint(stringResource(R.string.r7_protect_restrict_note))
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorText = null },
                    label = {
                        Text(stringResource(if (choosing && !needOpen && restrict || !isProtect && forPermissions) R.string.r7_protect_permissions_label else R.string.tools_password_label))
                    },
                    singleLine = true,
                    isError = errorText != null,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    // Password type even while shown, so the keyboard never learns or suggests it.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (isProtect) ImeAction.Next else ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = stringResource(R.string.tools_password_toggle_visibility)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag(TOOL_PASSWORD_FIELD_TAG)
                )
                if (isProtect) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it; errorText = null },
                        label = { Text(stringResource(R.string.tools_password_confirm_label)) },
                        singleLine = true,
                        isError = errorText != null,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth().testTag(TOOL_PASSWORD_CONFIRM_FIELD_TAG)
                    )
                }
                if (both) {
                    // Both chosen: the permissions password must differ, or opening the file would lift the limits.
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = permissions,
                        onValueChange = { permissions = it; errorText = null },
                        label = { Text(stringResource(R.string.r7_protect_permissions_label)) },
                        singleLine = true,
                        isError = errorText != null,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth().testTag(TOOL_PERMISSIONS_FIELD_TAG)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = permissionsConfirm,
                        onValueChange = { permissionsConfirm = it; errorText = null },
                        label = { Text(stringResource(R.string.r7_protect_permissions_confirm)) },
                        singleLine = true,
                        isError = errorText != null,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth().testTag(TOOL_PERMISSIONS_CONFIRM_FIELD_TAG)
                    )
                }
                // The error sits right under the fields it is about.
                if (errorText != null) {
                    Text(
                        errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (isProtect && password.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    PasswordStrength(password)
                }
                // Protect: the file as it is now and as it will be (same pages, a little larger for the encryption),
                // after the choice it depends on.
                if (isProtect && fileUri != null) {
                    val facts by rememberPdfFacts(fileUri)
                    facts?.let { known ->
                        Spacer(modifier = Modifier.height(16.dp))
                        PdfOutcomeRow(known, known.pageCount?.let { PdfOutcome(it, known.sizeBytes + PROTECT_OVERHEAD_BYTES, approximate = true) })
                    }
                }
                if (isProtect) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ToolHint(stringResource(R.string.edit_protect_what_happens))
                }
            }
        }
}

/** About what encryption adds to a file: the encryption dictionary and a little padding per stream. */
private const val PROTECT_OVERHEAD_BYTES = 1_500L

/**
 * How hard [password] is to guess, as bits: its length times log2 of the characters it draws from (lower case, upper
 * case, digits, symbols, anything else). A rough upper bound (a dictionary word scores more than it deserves), so the
 * labels are cautious: under 45 bits weak, under 60 fair, under 80 good, then strong.
 */
internal fun passwordBits(password: String): Int {
    if (password.isEmpty()) return 0
    var pool = 0
    if (password.any { it in 'a'..'z' }) pool += 26
    if (password.any { it in 'A'..'Z' }) pool += 26
    if (password.any { it in '0'..'9' }) pool += 10
    if (password.any { it.code in 33..126 && !it.isLetterOrDigit() }) pool += 33
    if (password.any { it.code > 126 || it == ' ' }) pool += 64
    // The same character repeated ("aaaaaaaa") is one guess per length, whatever the pool.
    val distinct = password.toSet().size
    val length = if (distinct == 1) 1 else password.length
    return (length * ln(pool.coerceAtLeast(2).toDouble()) / ln(2.0)).toInt()
}

/** A bar and a word for [password]'s strength, from [passwordBits]. */
@Composable
private fun PasswordStrength(password: String) {
    val bits = passwordBits(password)
    val (label, colour) = when {
        bits < 45 -> R.string.edit_protect_strength_weak to MaterialTheme.colorScheme.error
        // Theme colours (T8), so the bar follows light, dark and dynamic colour instead of fixed hex.
        bits < 60 -> R.string.edit_protect_strength_fair to MaterialTheme.colorScheme.tertiary
        bits < 80 -> R.string.edit_protect_strength_good to MaterialTheme.colorScheme.primary
        else -> R.string.edit_protect_strength_strong to MaterialTheme.colorScheme.primary
    }
    val share = (bits / 100f).coerceIn(0.05f, 1f)
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(Modifier.fillMaxWidth(share).height(6.dp).background(colour))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.edit_protect_strength, stringResource(label), bits),
            style = MaterialTheme.typography.bodySmall,
            color = colour
        )
    }
}

/**
 * T8: one kind of protection as a card that can be ticked on its own or with the other one. Same look as the
 * [ChoiceOptionCard]s (fill and heavier outline when on), but a checkbox role, since both can be chosen together.
 */
@Composable
private fun ProtectOptionCard(title: String, example: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(if (checked) 2.dp else 1.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.wrapContentSize())
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium)
                Text(example, style = MaterialTheme.typography.bodySmall, color = choiceHintColour(checked))
            }
        }
    }
}

/** Protect PDF on a file that already needs a password to open: says so instead of asking for a new one. */
@Composable
private fun AlreadyProtectedNotice() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(top = 2.dp).size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(
                    stringResource(R.string.tools_protect_already_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.tools_protect_already_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}
