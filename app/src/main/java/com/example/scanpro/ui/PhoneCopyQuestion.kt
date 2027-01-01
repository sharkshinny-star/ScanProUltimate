package com.example.scanpro.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.scanpro.R
import com.example.scanpro.core.ui.DecisionAction
import com.example.scanpro.core.ui.DecisionSheet

internal const val COPY_ON_PHONE_TAG = "copy_on_phone"
internal const val COPY_APP_ONLY_TAG = "copy_app_only"

/** "Where should your files be kept?" (F1021). [onAnswer] gets true for a copy on the phone; closing the sheet is "in the app". */
@Composable
internal fun PhoneCopyQuestion(onAnswer: (Boolean) -> Unit) = DecisionSheet(
    title = stringResource(R.string.phone_copy_title),
    body = stringResource(R.string.phone_copy_body),
    actions = phoneCopyChoices(onAnswer),
    onDismiss = { onAnswer(false) }
)

@Composable
internal fun phoneCopyChoices(onAnswer: (Boolean) -> Unit) = listOf(
    // Both plain: neither answer is pushed.
    DecisionAction(stringResource(R.string.phone_copy_both), tag = COPY_ON_PHONE_TAG) { onAnswer(true) },
    DecisionAction(stringResource(R.string.phone_copy_app), tag = COPY_APP_ONLY_TAG) { onAnswer(false) }
)
