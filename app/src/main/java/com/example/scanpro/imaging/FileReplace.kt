package com.example.scanpro.imaging

import android.os.Build
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Moves one finished file over another in the same folder without ever writing into the one that is there. */
internal object FileReplace {
    /**
     * Puts the finished [temp] in [target]'s place. A failed rename is tried once more as an atomic move. If that fails
     * too, [temp] is copied only when there is no [target] yet: copying over a good file could leave it cut short, so
     * then this throws and the old file stays as it was. [temp] may still exist afterwards; the caller deletes it.
     */
    fun replace(
        temp: File,
        target: File,
        rename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
        atomicMove: (File, File) -> Boolean = ::moveAtomically,
    ) {
        if (rename(temp, target) || atomicMove(temp, target)) return
        if (target.exists()) throw IOException("Could not replace ${target.name}")
        try {
            temp.copyTo(target)
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private fun moveAtomically(from: File, to: File): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && runCatching {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }.isSuccess
}

/** Runs [step] on this picture; when it throws, [free] releases the picture first, so a retry does not start with it still held. */
internal inline fun <T, R> T.freedOnFailure(free: (T) -> Unit, step: (T) -> R): R = try {
    step(this)
} catch (error: Throwable) {
    free(this)
    throw error
}
