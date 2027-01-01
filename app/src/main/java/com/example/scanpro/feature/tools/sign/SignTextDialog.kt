package com.example.scanpro.feature.tools.sign

import com.example.scanpro.core.designsystem.onPaperAccent
import androidx.compose.foundation.layout.displayCutoutPadding
import android.graphics.Typeface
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.res.ResourcesCompat
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.InkColourRow
import com.example.scanpro.core.text.takeWhole
import com.example.scanpro.core.ui.InkColors
import com.example.scanpro.data.signatureLibraryFor
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One bundled handwriting font for typed signatures (OFL 1.1 or Apache 2.0; credited under Settings, About, Licences). */
internal data class SignFont(val id: String, val name: String, val res: Int)

internal val SignFonts = listOf(
    SignFont("dancing_script", "Dancing Script", R.font.signature_dancing_script),
    SignFont("sacramento", "Sacramento", R.font.signature_sacramento),
    SignFont("mr_dafoe", "Mr Dafoe", R.font.signature_mr_dafoe),
    SignFont("satisfy", "Satisfy", R.font.signature_satisfy)
)

/** True when [text] holds letters from an Indian script (Devanagari to Malayalam), which the handwriting fonts do not cover. */
internal fun needsSystemFont(text: String): Boolean = text.any { it.code in 0x0900..0x0DFF }

private const val PREFS = "sign_text_prefs"
private const val KEY_FONT = "font"
private const val KEY_COLOUR = "colour"

/**
 * Add a typed signature or text: a large live preview, the four handwriting fonts as big cards (each showing the typed
 * words in its own font), the last font and colour remembered, and "Save to my signatures". [offerMatch] (Sign PDF)
 * adds a "Match PDF" card first; [matchLook] is the PDF's own look as a screen font.
 */
@Composable
internal fun SignTextDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Color, Typeface?, Boolean) -> Unit,
    // Starts as today's date, the usual thing to put beside a signature (Edit PDF's Sign mode starts empty: a typed name).
    initial: String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()),
    offerMatch: Boolean = false,
    matchLook: suspend () -> Typeface = { Typeface.DEFAULT }
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE) }
    var text by rememberSaveable { mutableStateOf(initial) }
    var colourArgb by rememberSaveable { mutableIntStateOf(prefs.getInt(KEY_COLOUR, InkColors.first().second.toArgb())) }
    var fontId by rememberSaveable { mutableStateOf(prefs.getString(KEY_FONT, SignFonts.first().id) ?: SignFonts.first().id) }
    var match by rememberSaveable { mutableStateOf(offerMatch) }
    var save by rememberSaveable { mutableStateOf(false) }
    val matched by produceState<Typeface?>(null, offerMatch) { if (offerMatch) value = matchLook() }
    val scope = rememberCoroutineScope()
    val fallback = needsSystemFont(text)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.systemBarsPadding().displayCutoutPadding().padding(horizontal = 12.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss, modifier = Modifier.requiredSize(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                    Text(stringResource(R.string.sign_text_title), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                }
                Box(Modifier.weight(1f)) {
                    SignTextBody(
                        text = text, onText = { text = it },
                        colour = Color(colourArgb), onColour = { colourArgb = it.toArgb() },
                        fontId = fontId, onFont = { fontId = it; match = false },
                        match = match, onMatch = { match = true }, offerMatch = offerMatch,
                        save = save, onSave = { save = it }
                    )
                }
                Button(
                    enabled = text.isNotBlank(),
                    onClick = {
                        val colour = Color(colourArgb)
                        prefs.edit().putInt(KEY_COLOUR, colourArgb).putString(KEY_FONT, fontId).apply()
                        val face: Typeface? = when {
                            match -> matched ?: Typeface.DEFAULT
                            fallback -> Typeface.DEFAULT
                            else -> ResourcesCompat.getFont(context, SignFonts.first { it.id == fontId }.res) ?: Typeface.DEFAULT
                        }
                        if (save) {
                            val clean = text.replace('\n', ' ').trim()
                            val library = signatureLibraryFor(context)
                            scope.launch(Dispatchers.IO) {
                                val bitmap = SignStamps.textStampBitmap(clean, colour.toArgb(), face)
                                try { library.save(bitmap, typed = true) } finally { bitmap.recycle() }
                            }
                        }
                        onConfirm(text, colour, face, match)
                    },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 56.dp)
                ) { Text(stringResource(R.string.sign_text_add), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** The dialog's body (field, big preview, colours, font cards, save box) apart from its window, so a test can render it. */
@Composable
internal fun SignTextBody(
    text: String,
    onText: (String) -> Unit,
    colour: Color,
    onColour: (Color) -> Unit,
    fontId: String,
    onFont: (String) -> Unit,
    match: Boolean,
    onMatch: () -> Unit,
    offerMatch: Boolean,
    save: Boolean,
    onSave: (Boolean) -> Unit
) {
    val fallback = needsSystemFont(text)
    val shown = text.ifBlank { stringResource(R.string.sign_type_placeholder) }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { onText(it.takeWhole(80)) },
            singleLine = true,
            label = { Text(stringResource(R.string.sign_text_label)) },
            modifier = Modifier.fillMaxWidth()
        )
        // Large live preview, on white like the page. A fixed height, so it cannot grow with the font size setting.
        val previewFamily = if (fallback || match) null else SignFonts.firstOrNull { it.id == fontId }?.let { FontFamily(Font(it.res)) }
        Box(
            Modifier
                .fillMaxWidth()
                .requiredHeight(120.dp)
                .background(Color.White, RoundedCornerShape(16.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(shown, style = MaterialTheme.typography.displaySmall.copy(fontFamily = previewFamily, fontSize = 40.sp, lineHeight = 52.sp), color = if (text.isBlank()) Color.LightGray else colour, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (fallback) {
            Text(stringResource(R.string.sign_type_script_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        InkColourRow(presets = InkColors, selected = colour, onSelect = onColour)
        if (offerMatch) {
            FontCard(label = stringResource(R.string.sign_font_match), sample = shown, family = null, colour = colour, selected = match, onClick = onMatch)
        }
        SignFonts.forEach { font ->
            FontCard(
                label = font.name,
                sample = shown,
                family = if (fallback) null else FontFamily(Font(font.res)),
                colour = if (text.isBlank()) Color.LightGray else colour,
                selected = !match && fontId == font.id,
                onClick = { onFont(font.id) }
            )
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(value = save, role = Role.Checkbox, onValueChange = onSave).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = save, onCheckedChange = null, modifier = Modifier.padding(end = 4.dp))
            Column {
                Text(stringResource(R.string.sign_type_save), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.sign_lib_local), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A big option card: the typed words in the font itself, with the font's name small above. */
@Composable
private fun FontCard(label: String, sample: String, family: FontFamily?, colour: Color, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White, shape)
            .border(if (selected) 3.dp else 1.dp, if (selected) onPaperAccent() else MaterialTheme.colorScheme.outlineVariant, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 88.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color(0xFF555555))
        Text(sample, style = MaterialTheme.typography.headlineMedium.copy(fontFamily = family, fontSize = 30.sp, lineHeight = 40.sp), color = colour, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
