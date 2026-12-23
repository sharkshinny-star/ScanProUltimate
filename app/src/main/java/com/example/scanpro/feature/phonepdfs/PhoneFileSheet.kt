package com.example.scanpro.feature.phonepdfs

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.IconTile
import com.example.scanpro.core.ui.FILE_SHEET_PICTURE_HEIGHT
import com.example.scanpro.core.ui.FileActionsSheet

/**
 * The ⋮ sheet of a file on the phone (Files > On this phone). These files belong to the phone, not to the app, so there is
 * no Delete, Rename or Move here: the app has no Recycle bin for them and none of it could be undone. A PDF can be opened,
 * added to the library (a copy) and shared; a picture opened, converted and shared; an Office file converted, opened in
 * another app and shared; a text file opened in another app and shared.
 */
@Composable
internal fun PhoneFileSheet(file: PhoneFile, onDismiss: () -> Unit, onAction: (FileAction) -> Unit) {
    FileActionsSheet(
        name = file.name,
        facts = details(file),
        onDismiss = onDismiss,
        picture = { slot ->
            PhoneFileThumbnail(file, FILE_SHEET_PICTURE_HEIGHT, slot.clip(RoundedCornerShape(8.dp))) {
                val (icon, tone) = kindIcon(file.kind)
                IconTile(icon, tone, Modifier.fillMaxSize(), corner = 8.dp, iconSize = 32.dp)
            }
        }
    ) {
        val openHere = file.kind == PhoneFileKind.PDF || file.kind == PhoneFileKind.IMAGE
        if (openHere) Action("open", Icons.Rounded.Description, stringResource(R.string.phone_pdfs_open)) { onAction(FileAction.OPEN) }
        if (file.kind == PhoneFileKind.PDF) Action("add", Icons.Rounded.LibraryAdd, stringResource(R.string.phone_pdfs_add)) { onAction(FileAction.ADD) }
        else if (file.kind != PhoneFileKind.TEXT) Action("convert", Icons.Rounded.PictureAsPdf, stringResource(R.string.phone_files_convert)) { onAction(FileAction.CONVERT) }
        if (!openHere) Action("open-with", Icons.Rounded.OpenInNew, stringResource(R.string.phone_files_open_with)) { onAction(FileAction.OPEN_WITH) }
        Action("share", Icons.Rounded.Share, stringResource(R.string.phone_pdfs_share)) { onAction(FileAction.SHARE) }
    }
}
