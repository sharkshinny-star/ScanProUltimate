package com.example.scanpro.feature.tools.image

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.scenes.FileLoadingAnimation
import com.example.scanpro.feature.tools.PREF_ENHANCE_IMG_LOOK
import com.example.scanpro.feature.tools.PREF_ENHANCE_IMG_SHADOWS
import com.example.scanpro.feature.tools.ToolPage
import com.example.scanpro.feature.tools.ToolSection
import com.example.scanpro.feature.tools.readToolChoice
import com.example.scanpro.feature.tools.readToolInt
import com.example.scanpro.feature.tools.saveToolChoice
import com.example.scanpro.feature.tools.saveToolInt
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
import com.example.scanpro.imaging.ImageToolsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The label of each look: the scanner's own filter names, so a look reads the same here as after a scan. */
private val ImageLook.labelRes: Int
    get() = when (this) {
        ImageLook.ORIGINAL -> R.string.data_filter_original
        ImageLook.AUTO -> R.string.data_filter_auto
        ImageLook.COLOUR -> R.string.data_filter_color
        ImageLook.BW -> R.string.data_filter_bw
    }

/**
 * Enhance photo (P3-1): one page for any picture with the scanner's looks (Auto Clean, Magic Colour, B&W), shadow
 * removal, and Rotate and Mirror. The preview shows the result on the screen-sized copy; Save writes a new picture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EnhanceImagePage(
    context: Context,
    uri: Uri,
    onDismiss: () -> Unit,
    onConfirm: (ImageEnhanceConfig) -> Unit,
) {
    val load by rememberImageLoad(context, uri)
    val image = (load as? ImageLoad.Ready)?.image
    val unreadable = load is ImageLoad.Failed
    var look by rememberSaveable { mutableStateOf(readToolChoice(context, PREF_ENHANCE_IMG_LOOK, ImageLook.AUTO)) }
    var shadows by rememberSaveable { mutableStateOf(readToolInt(context, PREF_ENHANCE_IMG_SHADOWS, listOf(0, 1), 0) == 1) }
    var rotation by rememberSaveable { mutableIntStateOf(0) }
    var flip by rememberSaveable { mutableStateOf(false) }
    val config = ImageEnhanceConfig(look, shadows, rotation, flip)

    // Worked out off the main thread on the preview-sized copy; the original is shown if the filters cannot run.
    val preview by produceState<Bitmap?>(null, image, config) {
        val source = image?.preview ?: return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching { ImageToolsEngine.applyEnhance(source, config) }.getOrDefault(source)
        }
    }

    ToolPage(
        title = stringResource(R.string.tools_card_enhance_img),
        demoToolId = "enhance_img",
        onClose = onDismiss,
        actionLabel = stringResource(R.string.tools_enhance_img_action),
        onAction = {
            saveToolChoice(context, PREF_ENHANCE_IMG_LOOK, look)
            saveToolInt(context, PREF_ENHANCE_IMG_SHADOWS, if (shadows) 1 else 0)
            onConfirm(config)
        },
        actionEnabled = image != null && config.changesAnything,
        actionSupport = when {
            unreadable -> stringResource(R.string.img_tool_unreadable_short)
            !config.changesAnything -> stringResource(R.string.tools_enhance_img_unchanged)
            else -> null
        },
    ) {
        // A fixed height: the picture inside fits it, whatever its shape (CLAUDE.md layout rule).
        Box(
            Modifier
                .fillMaxWidth()
                .requiredHeight(260.dp)
                .clip(RoundedCornerShape(20.dp))
                .chequerboard()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .testTag("enhance-preview"),
            contentAlignment = Alignment.Center,
        ) {
            val shown = preview
            when {
                shown != null -> Image(
                    shown.asImageBitmap(),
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

        ToolSection(stringResource(R.string.tools_enhance_img_section_look)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageLook.entries.forEach { option ->
                    FilterChip(
                        selected = look == option,
                        onClick = { look = option },
                        label = { Text(stringResource(option.labelRes)) },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-look-${option.name}"),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(value = shadows, role = Role.Switch, onValueChange = { shadows = it })
                    .testTag("enhance-shadows"),
            ) {
                Text(
                    stringResource(R.string.tools_enhance_img_shadows),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Switch(checked = shadows, onCheckedChange = null)
            }
        }

        ToolSection(stringResource(R.string.tools_enhance_img_section_turn)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { rotation = (rotation + 90) % 360 },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-rotate"),
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.img_crop_rotate), modifier = Modifier.padding(start = 8.dp))
                }
                FilterChip(
                    selected = flip,
                    onClick = { flip = !flip },
                    leadingIcon = { Icon(Icons.Default.Flip, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(R.string.img_crop_flip)) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("enhance-mirror"),
                )
            }
        }
    }
}
