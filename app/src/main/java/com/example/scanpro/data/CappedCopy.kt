package com.example.scanpro.data

import com.example.scanpro.R
import com.example.scanpro.core.text.userError
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Copies [input] into [destination], refusing more than [maxBytes] (an endless or huge pipe-backed URI must not fill the
 * disk). A null stream (a provider that could not open the file) and an over-size stream both throw a user-facing error,
 * and no partial file is left behind. Until the copy is whole it has another name, so one cut short because Android closed
 * the app is never taken for the file (half a photo came back as a page, F886). [input] is closed here.
 */
internal fun copyStreamCapped(input: InputStream?, destination: File, maxBytes: Long = MAX_IMPORT_BYTES) {
    val part = File(destination.parentFile, "${destination.name}.part")
    try {
        input.use { stream ->
            if (stream == null) userError(R.string.err_could_not_open_selected_file)
            part.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) userError(R.string.err_file_too_large_to_import, (maxBytes / (1024 * 1024)).toInt())
                    output.write(buffer, 0, read)
                }
            }
        }
        if (!part.renameTo(destination)) throw IOException("Could not finish ${destination.name}")
    } catch (error: Throwable) {
        part.delete()
        destination.delete()
        throw error
    }
}
