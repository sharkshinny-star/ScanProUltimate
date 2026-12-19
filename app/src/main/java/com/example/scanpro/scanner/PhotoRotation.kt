package com.example.scanpro.scanner

import androidx.exifinterface.media.ExifInterface
import java.io.File

/**
 * Review m2 (2026-12-19): turns [photo] by [degrees] in its EXIF orientation without ever leaving it half-written.
 * ExifInterface.saveAttributes rewrites the file in place (the original moves to `<name>.tmp` meanwhile), so a kill in
 * that window lost the page, and readers of the photo could catch it half-written. The tag is now set on a copy next to
 * the photo, which then replaces it in one rename. The copy's name does not end in `.jpg`, so a copy a killed run left
 * behind is never listed as a page.
 */
fun rotatePhotoAtomically(photo: File, degrees: Int) {
    val work = File(photo.parentFile, ".${photo.name}.turning")
    try {
        photo.copyTo(work, overwrite = true)
        ExifInterface(work.absolutePath).apply { rotate(degrees) }.saveAttributes()
        check(work.renameTo(photo)) { "could not replace ${photo.name}" }
    } finally {
        work.delete()
        File(work.path + ".tmp").delete()
    }
}
