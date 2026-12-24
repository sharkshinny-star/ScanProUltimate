package com.example.scanpro.core.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.example.scanpro.R
import com.example.scanpro.imaging.ImageProcessor
import com.example.scanpro.imaging.SignatureBackground
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.scanpro.core.designsystem.MainButton

/**
 * "My signatures": big cards (tap one to use it), a visible delete icon, a "Make default" star, and "Import from
 * photo". Everything here stays on the phone, and the sheet says so.
 */
@Composable
internal fun SignatureLibrarySheet(
    saved: List<File>,
    defaultFile: File?,
    isTyped: (File) -> Boolean,
    onUse: (File) -> Unit,
    onDelete: (File) -> Unit,
    onMakeDefault: (File) -> Unit,
    onDrawNew: () -> Unit,
    onImported: (Bitmap, Boolean) -> Unit,
    onBack: () -> Unit
) {
    var deleting by remember { mutableStateOf<File?>(null) }
    var importing by remember { mutableStateOf<Bitmap?>(null) }
    var importFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { signatureFromPhoto(context, uri) }.getOrNull() }
            if (result == null) importFailed = true else importing = result
        }
    }
    importing?.let { preview ->
        SignatureImportPreview(preview, onUse = { keep -> onImported(preview, keep) }, onBack = { importing = null })
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
            Text(
                stringResource(R.string.sign_lib_title),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
        }
        Text(
            stringResource(R.string.sign_lib_local),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            items(saved, key = { it.absolutePath }) { file ->
                SignatureCard(
                    file = file,
                    typed = isTyped(file),
                    isDefault = defaultFile?.name == file.name,
                    onUse = { onUse(file) },
                    onDelete = { deleting = file },
                    onMakeDefault = { onMakeDefault(file) }
                )
            }
        }
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(onClick = onDrawNew, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sign_lib_draw_new), style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(onClick = { picker.launchOrExplain(context, "image/*") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.sign_lib_import))
            }
            if (importFailed) {
                Text(stringResource(R.string.sign_lib_import_failed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.doc_delete_saved_signature)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(stringResource(R.string.doc_delete_saved_signature_message)) } },
            confirmButton = { TextButton(onClick = { onDelete(file); deleting = null }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
private fun SignatureCard(
    file: File,
    typed: Boolean,
    isDefault: Boolean,
    onUse: () -> Unit,
    onDelete: () -> Unit,
    onMakeDefault: () -> Unit
) {
    val image by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { ImageProcessor.decodeScaled(file.absolutePath, 600) }
    }
    val shape = RoundedCornerShape(16.dp)
    val useLabel = stringResource(R.string.doc_place_this_signature)
    Column(
        Modifier
            .fillMaxWidth()
            .border(if (isDefault) 2.dp else 1.dp, if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .clip(shape)
    ) {
        // The picture is a big tap target; the star and delete icons sit in their own row below it, 48 dp each.
        Box(
            Modifier
                .fillMaxWidth()
                .requiredHeight(96.dp)
                // White under the signature only (it is ink on paper): the star and Delete under it sit on the sheet, where
                // their colours read in the dark theme too (they all but vanished on a white card; F805).
                .background(Color.White)
                .clickable(onClickLabel = useLabel, onClick = onUse)
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            image?.let {
                Image(it.asImageBitmap(), contentDescription = stringResource(R.string.doc_saved_signature), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMakeDefault, modifier = Modifier.requiredSize(48.dp)) {
                Icon(
                    if (isDefault) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = stringResource(if (isDefault) R.string.sign_lib_is_default else R.string.sign_lib_make_default),
                    tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(Modifier.weight(1f))
            IconButton(onClick = onDelete, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.sign_lib_delete), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The photo's signature with its background removed, shown on white before it is used. */
@Composable
internal fun SignatureImportPreview(preview: Bitmap, onUse: (keep: Boolean) -> Unit, onBack: () -> Unit) {
    var keep by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.requiredSize(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
            Text(stringResource(R.string.sign_lib_import_preview), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sign_lib_import_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(
                Modifier
                    .fillMaxWidth()
                    .requiredHeight(160.dp)
                    .background(Color.White, RoundedCornerShape(16.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(preview.asImageBitmap(), contentDescription = stringResource(R.string.doc_saved_signature), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(value = keep, role = Role.Checkbox, onValueChange = { keep = it }).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = keep, onCheckedChange = null, modifier = Modifier.padding(end = 4.dp))
                Text(stringResource(R.string.doc_save_for_next_time), style = MaterialTheme.typography.bodyMedium)
            }
        }
        MainButton(onClick = { onUse(keep) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(stringResource(R.string.sign_lib_import_use), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Reads the picked photo (at most about 1600 px on its long side) and removes its background; null if unreadable or blank. */
internal fun signatureFromPhoto(context: android.content.Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    val photo = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    return try { removeBackground(photo) } finally { photo.recycle() }
}

/** [photo] with the paper removed, as a transparent bitmap cropped to the ink; null when no ink was found. */
internal fun removeBackground(photo: Bitmap): Bitmap? {
    val pixels = IntArray(photo.width * photo.height)
    photo.getPixels(pixels, 0, photo.width, 0, 0, photo.width, photo.height)
    val result = SignatureBackground.remove(pixels, photo.width, photo.height) ?: return null
    return createBitmap(result.width, result.height).also { it.setPixels(result.pixels, 0, result.width, 0, 0, result.width, result.height) }
}
