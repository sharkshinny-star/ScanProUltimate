package com.example.scanpro.data

import android.net.Uri
import android.provider.DocumentsContract
import com.example.scanpro.backup.EncryptedDocumentPackage
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.R
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric

/**
 * U32 (audit R334): the files the tools made are backed up with the documents, in a package of their own encrypted with
 * the same key, and restore puts them back. Document packages and older backups restore exactly as before.
 */
class ToolResultsBackupTest : RepositoryTestBase() {
    private val password = "correct horse"
    private lateinit var folder: FakeTreeProvider
    private val tree: Uri = DocumentsContract.buildTreeDocumentUri(FakeTreeProvider.AUTHORITY, "root")
    private val results get() = File(context.filesDir, ToolResultsStore.DIR).apply { mkdirs() }

    @Before fun setUpFolder() {
        folder = Robolectric.buildContentProvider(FakeTreeProvider::class.java).create(FakeTreeProvider.AUTHORITY).get()
        folder.dir = File(context.cacheDir, "picked-folder").apply { mkdirs() }
    }

    private fun result(name: String, bytes: ByteArray, modifiedAt: Long = 1_700_000_000_000L): File =
        File(results, name).apply { writeBytes(bytes); setLastModified(modifiedAt) }

    private fun toolPackages() = folder.files.filter { it.value.startsWith(context.getString(R.string.toolbackup_ux3_file_name)) }

    /** A package from the picked folder as a file restore can read (restore deletes its own copy). */
    private fun packageUri(id: String): Uri {
        val copy = File(context.cacheDir, "pick_${id}_${System.nanoTime()}.scanpro")
        File(folder.dir, id).copyTo(copy, overwrite = true)
        return Uri.fromFile(copy)
    }

    @Test fun toolResultsGoInTheirOwnPackageAndComeBack() = runBlocking {
        newDocument(1, title = "Letter")
        val merged = byteArrayOf(1, 2, 3, 4, 5)
        val signed = ByteArray(70_000) { (it % 251).toByte() }
        result("Merged.pdf", merged, modifiedAt = 1_700_000_000_000L)
        result("Signed.pdf", signed, modifiedAt = 1_700_000_100_000L)
        result(".partial_work", byteArrayOf(9)) // a hidden working file is not a result
        val progress = mutableListOf<Pair<Int, Int>>()

        val outcome = repository.backupAll(tree, password) { done, total -> progress += done to total }

        assertEquals(BackupOutcome(written = 1, skipped = 0, toolResults = 2), outcome)
        assertEquals(listOf(1 to 2, 2 to 2), progress)
        assertEquals(2, folder.packages.size)
        val tools = toolPackages()
        assertEquals(1, tools.size)
        assertTrue(tools.values.single().endsWith(".scanpro"))

        // The phone is replaced: the results are gone, then restored from the package.
        results.deleteRecursively()
        val restored = repository.restoreBackup(packageUri(tools.keys.single()), password)
        assertEquals(RestoreOutcome.ToolResults(added = 2, alreadyThere = 0), restored)
        assertArrayEquals(merged, File(results, "Merged.pdf").readBytes())
        assertArrayEquals(signed, File(results, "Signed.pdf").readBytes())
        assertEquals(1_700_000_100_000L, File(results, "Signed.pdf").lastModified())
        assertFalse(File(results, ".partial_work").exists())
        // No working files are left in the results folder or the cache.
        assertTrue(results.listFiles().orEmpty().none { it.name.startsWith(".") })
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("restore_") || it.name.startsWith("backup_") })
    }

    @Test fun restoringTwiceAddsNothingAndANameClashNeverReplacesAFile() = runBlocking {
        newDocument(1)
        result("Report.pdf", byteArrayOf(1, 1, 1))
        repository.backupAll(tree, password)
        val id = toolPackages().keys.single()

        // Still on the phone, byte for byte: nothing is copied again.
        assertEquals(RestoreOutcome.ToolResults(added = 0, alreadyThere = 1), repository.restoreBackup(packageUri(id), password))
        assertEquals(listOf("Report.pdf"), results.list().orEmpty().sorted())

        // A different file now has that name: it is kept and the restored one comes back beside it.
        File(results, "Report.pdf").writeBytes(byteArrayOf(7, 7))
        assertEquals(RestoreOutcome.ToolResults(added = 1, alreadyThere = 0), repository.restoreBackup(packageUri(id), password))
        assertArrayEquals(byteArrayOf(7, 7), File(results, "Report.pdf").readBytes())
        assertArrayEquals(byteArrayOf(1, 1, 1), File(results, "Report (2).pdf").readBytes())
    }

    @Test fun documentPackagesAreUnchangedAndStillRestoreAsDocuments() = runBlocking {
        val doc = newDocument(2, title = "Unchanged")
        result("Extra.pdf", byteArrayOf(3))
        repository.backupAll(tree, password)
        val documentId = folder.packages.keys.single { it !in toolPackages().keys }

        val outcome = repository.restoreBackup(packageUri(documentId), password)
        assertTrue(outcome is RestoreOutcome.Document)
        assertEquals("Unchanged", (outcome as RestoreOutcome.Document).document.title)
        assertEquals(doc.pages.size, outcome.document.pages.size)
        assertEquals("Unchanged", restoreDocumentBackup(packageUri(documentId), password).title)
    }

    @Test fun theToolPackageIsVersion2WithoutPagesSoOlderAppsRefuseItInsteadOfMakingADocument() = runBlocking {
        newDocument(1)
        result("A.pdf", byteArrayOf(1))
        repository.backupAll(tree, password)
        val copy = File(context.cacheDir, "inspect.scanpro")
        File(folder.dir, toolPackages().keys.single()).copyTo(copy, overwrite = true)
        val out = File(context.cacheDir, "inspect_out")
        val restored = EncryptedDocumentPackage.readAny(copy, out, password.toCharArray())
        assertTrue(restored is EncryptedDocumentPackage.RestoredToolResults)
        val manifest = JSONObject(File(out, "manifest.json").readText())
        assertEquals(2, manifest.getInt("version"))
        assertEquals("toolResults", manifest.getString("kind"))
        // An app from before U32 reads "pages" first and fails with its usual "could not read the backup".
        assertFalse(manifest.has("pages"))
        out.deleteRecursively()
        Unit
    }

    @Test fun aRestoredNameIsClaimedBeforeTheRenameSoNothingThatAppearsMeanwhileIsReplaced() {
        // B1: claimFreeName creates the file it returns, so a second claim for the same name (a tool finishing at the same
        // moment) gets the next free name instead of the same one, and an existing result is never returned.
        val dir = results
        File(dir, "Report.pdf").writeBytes(byteArrayOf(7))
        val first = ToolResultsStore.claimFreeName(dir, "Report.pdf")
        assertEquals("Report (2).pdf", first.name)
        assertTrue("claimed on disk at once", first.exists())
        val second = ToolResultsStore.claimFreeName(dir, "Report.pdf")
        assertEquals("Report (3).pdf", second.name)
        assertArrayEquals(byteArrayOf(7), File(dir, "Report.pdf").readBytes())
        // A free name is claimed as itself.
        assertEquals("New.pdf", ToolResultsStore.claimFreeName(dir, "New.pdf").name)
    }

    @Test fun restoringKeepsEveryOtherFileAndLeavesNoClaimOrPartialBehind() = runBlocking {
        newDocument(1)
        result("Report.pdf", byteArrayOf(1, 1, 1))
        repository.backupAll(tree, password)
        val id = toolPackages().keys.single()
        File(results, "Report.pdf").writeBytes(byteArrayOf(7, 7))
        repository.restoreBackup(packageUri(id), password)
        assertEquals(listOf("Report (2).pdf", "Report.pdf"), results.list().orEmpty().sorted())
        assertArrayEquals(byteArrayOf(1, 1, 1), File(results, "Report (2).pdf").readBytes())
    }

    @Test fun committedOldFormatSamplesStillRestoreAsDocuments() = runBlocking {
        for (name in listOf("sample-v1.scanpro", "sample-v2.scanpro")) {
            val copy = File(context.cacheDir, "fixture-$name").also { File("src/test/resources/backup/$name").copyTo(it, overwrite = true) }
            val outcome = repository.restoreBackup(Uri.fromFile(copy), "fixture password")
            assertTrue(name, outcome is RestoreOutcome.Document)
            assertEquals(name, "Fixture", (outcome as RestoreOutcome.Document).document.title)
        }
    }

    @Test fun aPackageOfAKindThisVersionDoesNotKnowSaysItIsNewer() {
        val manifest = """{"version":3,"kind":"somethingNew","pages":[{"file":"pages/0000.jpg"}]}"""
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("manifest.json")); z.write(manifest.toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("pages/0000.jpg")); z.write(ByteArray(8)); z.closeEntry()
            }
        }.toByteArray()
        val salt = ByteArray(16) { 1 }
        val iv = ByteArray(12) { 2 }
        val key = SecretKeySpec(
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, 100_000, 256)).encoded, "AES"
        )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        val file = File(context.cacheDir, "newer.scanpro")
        DataOutputStream(file.outputStream()).use { it.write("SPK1".toByteArray()); it.writeInt(100_000); it.write(salt); it.write(iv); it.write(cipher.doFinal(zip)) }
        val out = File(context.cacheDir, "newer_out")
        try {
            EncryptedDocumentPackage.readAny(file, out, password.toCharArray())
            fail("expected a refusal")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_ux3_backup_newer, expected.messageRes)
        }
        assertFalse(out.exists())
    }

    @Test fun backupStopsWithTheNoSpaceMessageWhenAToolPackageCannotBeStaged() = runBlocking {
        newDocument(1)
        result("Big.pdf", ByteArray(4_000))
        // Room for the document's package, not for staging the tool results.
        StorageSpace.availableBytes = { 0L }
        try {
            repository.backupAll(tree, password)
            fail("expected the no-space error")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_no_space, expected.messageRes)
        }
        assertTrue(toolPackages().isEmpty())
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("backup_") })
    }

    @Test fun restoreChecksFreeSpaceForToolPackagesToo() = runBlocking {
        newDocument(1)
        result("Big.pdf", ByteArray(10_000))
        repository.backupAll(tree, password)
        val uri = packageUri(toolPackages().keys.single())
        results.deleteRecursively()
        StorageSpace.availableBytes = { 0L }
        try {
            repository.restoreBackup(uri, password)
            fail("expected the no-space error")
        } catch (expected: UserFacingException) {
            assertEquals(R.string.err_backup_no_space, expected.messageRes)
        }
        assertFalse(File(results, "Big.pdf").exists())
    }

    @Test fun bundlesAreAlsoSplitByFileCountSoNoneExceedsWhatRestoreAccepts() {
        // Review B3: a restore refuses a package of more than MAX_ENTRIES entries, whatever its size.
        assertTrue(TOOL_BUNDLE_MAX_FILES < EncryptedDocumentPackage.MAX_ENTRIES)
        val dir = File(context.cacheDir, "many").apply { mkdirs() }
        val files = (0 until 7).map { File(dir, "f$it").apply { writeBytes(byteArrayOf(1)) } }
        val (bundles, _) = toolResultBundles(files, maxBytes = 1_000, maxFiles = 3)
        assertEquals(listOf(3, 3, 1), bundles.map { it.size })
        assertEquals(files, bundles.flatten())
        // By default a bundle of small files stops at TOOL_BUNDLE_MAX_FILES.
        val small = List(TOOL_BUNDLE_MAX_FILES + 1) { files[0] }
        assertEquals(listOf(TOOL_BUNDLE_MAX_FILES, 1), toolResultBundles(small).first.map { it.size })
    }

    @Test fun restoringTwiceAfterANameClashAddsNoNumberedCopy() = runBlocking {
        // Review B4: "Report.pdf" came back as "Report (2).pdf" beside a different file; a second restore must find it there.
        newDocument(1)
        result("Report.pdf", byteArrayOf(1, 1, 1))
        repository.backupAll(tree, password)
        val id = toolPackages().keys.single()
        File(results, "Report.pdf").writeBytes(byteArrayOf(7, 7))
        assertEquals(RestoreOutcome.ToolResults(added = 1, alreadyThere = 0), repository.restoreBackup(packageUri(id), password))
        assertEquals(RestoreOutcome.ToolResults(added = 0, alreadyThere = 1), repository.restoreBackup(packageUri(id), password))
        assertEquals(listOf("Report (2).pdf", "Report.pdf"), results.list().orEmpty().sorted())

        // The " (3)" case: "Report (2).pdf" is also taken by something else, so the copy went to "Report (3).pdf".
        File(results, "Report (2).pdf").writeBytes(byteArrayOf(8))
        assertEquals(RestoreOutcome.ToolResults(added = 1, alreadyThere = 0), repository.restoreBackup(packageUri(id), password))
        assertArrayEquals(byteArrayOf(1, 1, 1), File(results, "Report (3).pdf").readBytes())
        assertEquals(RestoreOutcome.ToolResults(added = 0, alreadyThere = 1), repository.restoreBackup(packageUri(id), password))
        assertEquals(listOf("Report (2).pdf", "Report (3).pdf", "Report.pdf"), results.list().orEmpty().sorted())
    }

    @Test fun numberedCopiesAreMatchedOnlyByTheirOwnName() {
        val names = listOf("Report.pdf", "Report (2).pdf", "Report (12).pdf", "Report (1).pdf", "Report (2).txt", "Report.pdf (2)",
            "Other (2).pdf", "Report (x).pdf", "a+b (2)", "aab (2)", "Report (2) (2).pdf")
        val byUnnumbered = names.groupBy(::unnumberedName)
        val present = names.toSet()
        assertEquals(listOf("Report (12).pdf", "Report (2).pdf", "Report.pdf"), restoredCopies(byUnnumbered, present, "Report.pdf").sorted())
        // Regex characters in a name are taken literally; a name that is itself numbered finds its own copies.
        assertEquals(listOf("a+b (2)"), restoredCopies(byUnnumbered, present, "a+b"))
        assertEquals(listOf("Report (2) (2).pdf", "Report (2).pdf"), restoredCopies(byUnnumbered, present, "Report (2).pdf").sorted())
        assertEquals(emptyList<String>(), restoredCopies(byUnnumbered, present, "New.pdf"))
    }

    @Test fun restoreMovesFromTheCacheAndCopiesOnlyWhenTheMoveFails() {
        // Review B5: on the same disc the restored file is renamed, not copied, so it never needs its space twice.
        val from = File(context.cacheDir, "staged").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val to = File(results, ".restoring_test")
        moveOrCopy(from, to)
        assertFalse("moved, not copied", from.exists())
        assertArrayEquals(byteArrayOf(4, 5, 6), to.readBytes())
        to.delete()
        // Another disc (the rename is refused): copied instead, the staged file is left for the clean-up.
        from.writeBytes(byteArrayOf(9))
        moveOrCopy(from, to) { _, _ -> false }
        assertTrue(from.exists())
        assertArrayEquals(byteArrayOf(9), to.readBytes())
        to.delete()
    }

    @Test fun bundlesAreSplitBySizeAndOversizedFilesAreCounted() {
        val dir = File(context.cacheDir, "bundles").apply { mkdirs() }
        val files = listOf(40, 40, 30, 100, 10).mapIndexed { i, size -> File(dir, "f$i").apply { writeBytes(ByteArray(size)) } }
        val (bundles, tooLarge) = toolResultBundles(files, maxBytes = 80)
        assertTrue(tooLarge.isEmpty())
        assertEquals(listOf(listOf("f0", "f1"), listOf("f2"), listOf("f3"), listOf("f4")), bundles.map { b -> b.map { it.name } })
        // A resumed run recognises the same bundle by its files.
        assertEquals(bundleId(bundles[0]), bundleId(listOf(files[0], files[1])))
        assertFalse(bundleId(bundles[0]) == bundleId(bundles[1]))
    }

    @Test fun toolResultsAloneAreBackedUpAndComeBack() = runBlocking {
        assertFalse(repository.hasAnythingToBackUp())
        result(".partial_work", byteArrayOf(9))
        assertFalse("a hidden working file is nothing to back up", repository.hasAnythingToBackUp())
        result("Merged.pdf", byteArrayOf(1, 2, 3))
        result("Signed.pdf", byteArrayOf(4, 5))
        assertTrue(repository.hasAnythingToBackUp())

        assertEquals(BackupOutcome(written = 0, skipped = 0, toolResults = 2), repository.backupAll(tree, password))
        results.deleteRecursively()
        val listed = folder.files.map { (id, name) -> File(folder.dir, id).let { BackupFile(Uri.fromFile(it), name, it.length()) } }
        val preview = repository.previewBackupFolder(listed, password)
        val restored = repository.restoreBackupFolder(preview.files, password, DuplicateChoice.SKIP)
        assertEquals(2, restored.toolResults)
        assertEquals(0, restored.failed)
        assertArrayEquals(byteArrayOf(1, 2, 3), File(results, "Merged.pdf").readBytes())
        assertArrayEquals(byteArrayOf(4, 5), File(results, "Signed.pdf").readBytes())
    }

    @Test fun noToolResultsMeansNoExtraPackage() = runBlocking {
        newDocument(1)
        assertEquals(BackupOutcome(written = 1, skipped = 0), repository.backupAll(tree, password))
        assertTrue(toolPackages().isEmpty())
    }
}
