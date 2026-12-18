package com.example.scanpro.data

import android.content.Context
import android.graphics.Bitmap
import com.example.scanpro.imaging.ImageProcessor
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Signatures the user chose to keep, so signing a page takes two taps instead of drawing again. They stay in
 * app-private storage, which is excluded from cloud and device-transfer backups.
 */
@Singleton
class SignatureLibrary @Inject constructor(@ApplicationContext context: Context) {
    private val dir = File(context.filesDir, "saved_signatures")
    private val _items = MutableStateFlow(emptyList<File>())
    /** Saved signature images: the default first, then newest first. */
    val items: StateFlow<List<File>> = _items.asStateFlow()
    private val _default = MutableStateFlow(readDefault())
    init { _items.value = ordered() }
    /** The file marked as the default signature (a star in "My signatures"), or null. */
    val defaultFile: StateFlow<File?> = _default.asStateFlow()

    /** [typed] marks a signature made from a typed name (kept in the file name, so no database is needed). */
    @Synchronized
    fun save(signature: Bitmap, typed: Boolean = false): File {
        dir.mkdirs()
        var stamp = System.currentTimeMillis()
        var file = File(dir, "${if (typed) "typed" else "sig"}_$stamp.png")
        while (file.exists()) file = File(dir, "${if (typed) "typed" else "sig"}_${++stamp}.png")
        ImageProcessor.saveSignature(signature, file)
        // The oldest beyond the limit go, never the default one.
        scan().filter { it.name != _default.value?.name }.drop(MAX_SAVED).forEach { it.delete() }
        _items.value = ordered()
        return file
    }

    @Synchronized
    fun setDefault(file: File?) {
        if (file != null && file.parentFile?.canonicalPath != dir.canonicalPath) return
        dir.mkdirs()
        val marker = File(dir, DEFAULT_MARKER)
        if (file == null) marker.delete() else marker.writeText(file.name)
        _default.value = file
        _items.value = ordered()
    }

    fun isTyped(file: File): Boolean = file.name.startsWith("typed_")

    @Synchronized
    fun delete(file: File) {
        // Only files from this library, never a path handed in from elsewhere.
        if (file.parentFile?.canonicalPath == dir.canonicalPath) file.delete()
        if (_default.value?.name == file.name) {
            File(dir, DEFAULT_MARKER).delete()
            _default.value = null
        }
        _items.value = ordered()
    }

    private fun scan(): List<File> =
        dir.listFiles { file -> file.isFile && file.name.endsWith(".png") }
            .orEmpty()
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenByDescending { it.name })

    private fun ordered(): List<File> {
        val all = scan()
        val def = _default.value?.name
        return all.sortedByDescending { it.name == def }
    }

    private fun readDefault(): File? {
        val name = runCatching { File(dir, DEFAULT_MARKER).readText().trim() }.getOrNull() ?: return null
        return File(dir, name).takeIf { it.isFile }
    }

    companion object {
        const val MAX_SAVED = 12
        private const val DEFAULT_MARKER = "default.txt"
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
internal interface SignatureLibraryEntryPoint {
    fun signatureLibrary(): SignatureLibrary
}

/**
 * The app's one [SignatureLibrary] (so every screen sees the same list), or, where Hilt is not running (a plain
 * Robolectric test), a library over the same folder.
 */
fun signatureLibraryFor(context: Context): SignatureLibrary = try {
    dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, SignatureLibraryEntryPoint::class.java).signatureLibrary()
} catch (_: Throwable) {
    SignatureLibrary(context.applicationContext)
}
