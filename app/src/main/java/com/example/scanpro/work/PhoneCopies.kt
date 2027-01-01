package com.example.scanpro.work

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.example.scanpro.core.diagnostics.SafeLog
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.core.util.fileSafeName
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.PhoneCopySetting
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.feature.tools.kept.PrivateNames
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The copies in Download/ScanAnyTime, for who switched them on ([PhoneCopySetting], F1021). Nothing from a locked folder is ever
 * copied, nor anything made from a PDF that was opened with its password (the tools leave those out): a copy there can be read
 * by other apps. When the list of locked folders cannot be read, nothing is copied.
 */
@Singleton
class PhoneCopies @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val settings: SettingsStore
) {
    /** Called when scan [id] is saved: copied now, or as soon as its text is read. */
    suspend fun scanSaved(id: String) {
        if (!PhoneCopySetting.isOn(context)) return
        PhoneCopySetting.waitFor(context, id)
        if (!repository.hasPendingText(id)) copyWaiting(id)
    }

    /** Copies scan [id] if it is still waiting for its copy. */
    suspend fun copyWaiting(id: String) {
        if (!PhoneCopySetting.isOn(context) || !PhoneCopySetting.takeWaiting(context, id)) return
        quietly {
            val locked = lockedFolders() ?: return@quietly
            val document = repository.loadDocument(id) ?: return@quietly
            if (FolderLock.hides(locked, document.folderName)) return@quietly
            put(File(repository.ensurePdf(id).pdfPath), fileSafeName(document.title) + ".pdf")
        }
    }

    /** Copies a tool's finished [files]; how many were copied. */
    suspend fun toolFinished(files: List<File>): Int {
        if (!PhoneCopySetting.isOn(context)) return 0
        var copied = 0
        quietly {
            val locked = lockedFolders() ?: return@quietly
            // A scan reaches a tool under its title: a result named after a scan of a locked folder stays in the app.
            val private = PrivateNames.of(repository.loadOtherSummaries("", Int.MAX_VALUE) + repository.loadTrashSummaries(), locked)
            if (files.none { private.gives(it.name) }) copied = files.count { put(it, it.name) }
        }
        return copied
    }

    private suspend fun lockedFolders(): Set<String>? = withTimeoutOrNull(5_000) { settings.lockedFolders.first() }

    /** A copy that fails never spoils the scan or the result it was made from. */
    private suspend fun quietly(work: suspend () -> Unit) = withContext(Dispatchers.IO) {
        try {
            work()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            SafeLog.w("PhoneCopies", "The copy on the phone was not made", error)
        }
    }

    /** A name already there gets a number from Android, so nothing is replaced. */
    private fun put(file: File, name: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !file.isFile) return false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ScanAnyTime")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            checkNotNull(resolver.openOutputStream(uri)).use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            true
        } catch (error: Exception) {
            // Never a half-written entry.
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access { fun phoneCopies(): PhoneCopies }

    companion object {
        /** For code Hilt does not build; asked for only when copies are on. */
        fun of(context: Context): PhoneCopies = EntryPointAccessors.fromApplication(context.applicationContext, Access::class.java).phoneCopies()
    }
}
