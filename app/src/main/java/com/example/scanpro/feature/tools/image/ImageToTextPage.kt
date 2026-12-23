package com.example.scanpro.feature.tools.image

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.feature.tools.OcrScriptChoices
import com.example.scanpro.feature.tools.ToolHint
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.initialOcrScript
import com.example.scanpro.feature.tools.rememberOcrScriptChoice
import com.example.scanpro.model.OcrScript
import com.example.scanpro.feature.tools.PickedFileRow

/**
 * Image to text (P3-1): one picture, its writing system, and Read text. The words are read on the device with the same
 * OCR as Make searchable; the result is a .txt file the result card can copy, share or save.
 */
@Composable
internal fun ImageToTextPage(
    context: Context,
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (OcrScript) -> Unit,
) {
    val load by rememberImageLoad(context, uri)
    val image = (load as? ImageLoad.Ready)?.image
    val unreadable = load is ImageLoad.Failed
    // The last script used, or the app language's (Hindi starts on Devanagari), as in Make searchable.
    var script by rememberSaveable { mutableStateOf(initialOcrScript(context)) }

    ToolPage(
        title = stringResource(R.string.tools_card_img2text),
        demoToolId = "img2text",
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_img2text_action),
        onAction = {
            rememberOcrScriptChoice(context, script)
            onConfirm(script)
        },
        actionEnabled = image != null,
        actionSupport = if (unreadable) stringResource(R.string.img_tool_unreadable_short) else null,
    ) {
        PickedFileRow(uri)
        // A fixed height: the picture inside fits it, whatever its shape (CLAUDE.md layout rule).
        Box(
            Modifier
                .fillMaxWidth()
                .requiredHeight(220.dp)
                .clip(RoundedCornerShape(20.dp))
                .chequerboard()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .testTag("img2text-preview"),
            contentAlignment = Alignment.Center,
        ) {
            when {
                image != null -> Image(
                    remember(image) { image.preview.asImageBitmap() },
                    contentDescription = stringResource(R.string.img_tool_result),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                )
                unreadable -> Text(
                    stringResource(R.string.img_tool_unreadable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
                else -> FileLoadingAnimation(size = 88.dp)
            }
        }
        ToolHint(stringResource(R.string.tools_img2text_body))
        ToolSection(stringResource(R.string.tools_ocr_language)) {
            OcrScriptChoices(selected = script, onSelect = { script = it })
        }
    }
}
