package com.example.scanpro.feature.viewer

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfLimits
import com.example.scanpro.imaging.PdfSecurity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a PDF that opens can still forbid, and what the question about it says. Pictures of the pages count as copying. */
internal enum class PdfRight(@StringRes val title: Int, @StringRes val body: Int) {
    PRINT(R.string.viewer_limit_print_title, R.string.viewer_limit_print_body) {
        override fun givenBy(limits: PdfLimits) = limits.canPrint
    },
    COPY(R.string.viewer_limit_copy_title, R.string.viewer_limit_copy_body) {
        override fun givenBy(limits: PdfLimits) = limits.canCopy
    },
    /** Changing what the pages say or how they look. */
    CHANGE(R.string.viewer_limit_change_title, R.string.viewer_limit_change_body) {
        override fun givenBy(limits: PdfLimits) = limits.canChange
    },
    /** Adding, removing, turning or ordering pages, and bookmarks. */
    PAGES(R.string.viewer_limit_change_title, R.string.viewer_limit_change_body) {
        override fun givenBy(limits: PdfLimits) = limits.canArrangePages
    },
    MARK_UP(R.string.viewer_limit_change_title, R.string.viewer_limit_change_body) {
        override fun givenBy(limits: PdfLimits) = limits.canMarkUp
    },
    /** Filling in a form, and signing. */
    FILL_IN(R.string.viewer_limit_change_title, R.string.viewer_limit_change_body) {
        override fun givenBy(limits: PdfLimits) = limits.canFillIn
    };

    abstract fun givenBy(limits: PdfLimits): Boolean
}

/**
 * Asks for the permissions password before something the PDF at [uri] forbids. The pages on screen can come from an
 * unlocked copy, which has lost the limits, so they are read from the PDF as it came, opened with [password] when it needs
 * one. The right password lifts them for as long as this gate lives (the PDF stays open); it is kept in memory only. Limits
 * that could not be read forbid nothing here. [known] are the limits when the caller has read (or lifted) them already.
 */
@Stable
internal class PdfPermissionGate(
    private val context: Context, private val uri: Uri, private val password: String?, private val scope: CoroutineScope,
    private var known: PdfLimits? = null
) {
    class Question(val right: PdfRight, val action: () -> Unit)

    /** The permissions password once it was typed, so that a marked-up copy gets the same one; null until then. */
    var accepted: String? = null
        private set
    private var waiting = false
    private val reading = Mutex()

    /** The question [PdfPermissionDialog] shows, null when there is none. */
    var question by mutableStateOf<Question?>(null)
        private set

    /** Reads the limits, once, off the main thread; called ahead of time so that [run] has nothing to wait for. */
    suspend fun read(): PdfLimits = reading.withLock {
        known ?: withContext(Dispatchers.IO) { PdfSecurity.limits(context, uri, password) }.also { known = it }
    }

    /** Does [action] when the PDF gives [right] or its limits were lifted, else asks first. Call it on the main thread. */
    fun run(right: PdfRight, action: () -> Unit) {
        val limits = known
        if (limits != null) return decide(limits, right, action)
        // A second tap while the first one waits would do it twice.
        if (waiting) return
        waiting = true
        scope.launch {
            try {
                decide(read(), right, action)
            } finally {
                waiting = false
            }
        }
    }

    private fun decide(limits: PdfLimits, right: PdfRight, action: () -> Unit) {
        if (accepted != null || right.givenBy(limits)) action() else question = Question(right, action)
    }

    fun cancel() {
        question = null
    }

    /** Lifts the limits and does what was asked for when [typed] is the permissions password; false when it is not. */
    suspend fun submit(typed: String): Boolean {
        val asked = question ?: return true
        if (!withContext(Dispatchers.IO) { PdfSecurity.isPermissionsPassword(context, uri, typed) }) return false
        accepted = typed
        // Cancelled while the password was being checked: nothing is done.
        if (question === asked) {
            question = null
            asked.action()
        }
        return true
    }
}

@Composable
internal fun rememberPdfPermissionGate(uri: Uri, password: String? = null, known: PdfLimits? = null): PdfPermissionGate {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(uri, password) { PdfPermissionGate(context, uri, password, scope, known) }
}

internal const val PDF_PERMISSION_DIALOG_TAG = "pdf_permission_dialog"
internal const val PDF_PERMISSION_CONFIRM_TAG = "pdf_permission_confirm"

/** The question of [gate], while it has one: what the PDF is protected against, and its permissions password. [onCancel] for a page that ends with it. */
@Composable
internal fun PdfPermissionDialog(gate: PdfPermissionGate, onCancel: () -> Unit = gate::cancel) {
    val question = gate.question ?: return
    val scope = rememberCoroutineScope()
    var typed by remember(question) { mutableStateOf("") }
    var error by remember(question) { mutableStateOf<Int?>(null) }
    var checking by remember(question) { mutableStateOf(false) }
    val submit: () -> Unit = {
        if (typed.isNotEmpty() && !checking) {
            checking = true
            scope.launch {
                try {
                    if (!gate.submit(typed)) error = R.string.viewer_wrong_password
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = R.string.viewer_could_not_open_file
                } finally {
                    checking = false
                }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onCancel,
        modifier = Modifier.testTag(PDF_PERMISSION_DIALOG_TAG),
        title = { Text(stringResource(question.right.title)) },
        text = {
            PdfPermissionFields(question.right, typed, { typed = it; error = null }, error?.let { stringResource(it) }, onDone = submit)
        },
        confirmButton = {
            TextButton(enabled = typed.isNotEmpty() && !checking, onClick = submit, modifier = Modifier.testTag(PDF_PERMISSION_CONFIRM_TAG)) {
                Text(stringResource(R.string.common_continue))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) } }
    )
}

/** The body of [PdfPermissionDialog], apart from its window, so a layout test can render the real field. It scrolls when it is too tall. */
@Composable
internal fun PdfPermissionFields(right: PdfRight, password: String, onPasswordChange: (String) -> Unit, error: String?, onDone: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        PdfPasswordFields(
            password, onPasswordChange, error, onDone,
            body = stringResource(right.body), label = stringResource(R.string.r7_protect_permissions_label)
        )
    }
}
