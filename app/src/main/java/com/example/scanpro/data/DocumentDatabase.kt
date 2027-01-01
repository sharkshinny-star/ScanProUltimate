package com.example.scanpro.data

import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanMode
import com.example.scanpro.model.ScanPage
import android.content.Context
import android.database.Cursor
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.map
import androidx.room.Embedded
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import androidx.room.FtsOptions
import androidx.room.PrimaryKey
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.RandomAccessFile
import java.text.Normalizer
import java.util.Locale

// Stay under SQLite's historical 999 bound-variable limit for IN (...) queries.
private const val SQL_VARIABLE_CHUNK = 900

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "pdf_path") val pdfPath: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean,
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    @ColumnInfo(name = "folder_name") val folderName: String,
    @ColumnInfo(name = "pdf_quality") val pdfQuality: String,
    @ColumnInfo(name = "pdf_page_size") val pdfPageSize: String,
    @ColumnInfo(name = "searchable_pdf") val searchablePdf: Boolean,
    @ColumnInfo(name = "page_numbers") val pageNumbers: Boolean,
    @ColumnInfo(name = "scan_mode") val scanMode: String,
    @ColumnInfo(name = "ocr_script") val ocrScript: String,
    @ColumnInfo(name = "trashed_at") val trashedAt: Long,
    /** [TitleSortKey] of [title]: what sorting by name orders by (version 5, R95). */
    @ColumnInfo(name = "title_sort", defaultValue = "") val titleSort: String = ""
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["document_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["document_id"]),
        Index(value = ["document_id", "position"], unique = true),
    ],
)
data class PageEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "document_id") val documentId: String,
    val position: Int,
    @ColumnInfo(name = "source_path") val sourcePath: String,
    @ColumnInfo(name = "image_path") val imagePath: String,
    @ColumnInfo(name = "ocr_text") val ocrText: String,
    @ColumnInfo(name = "ocr_edited", defaultValue = "0") val ocrEdited: Boolean = false,
    @ColumnInfo(name = "ocr_words_json", defaultValue = "") val ocrWordsJson: String = "",
    @ColumnInfo(name = "image_revision", defaultValue = "0") val imageRevision: Int = 0,
    val filter: String,
    @ColumnInfo(name = "rotation_degrees") val rotationDegrees: Int,
    @ColumnInfo(name = "crop_json") val cropJson: String,
    @ColumnInfo(name = "adjustments_json") val adjustmentsJson: String,
    @ColumnInfo(name = "annotations_json") val annotationsJson: String,
)

/**
 * Separate FTS table keeps OCR search fast even with thousands of pages.
 * We intentionally mirror page/document ids instead of relying on an external-content
 * FTS table so updates remain explicit and easy to reason about.
 */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "page_fts")
data class PageFtsEntity(
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "page_id") val pageId: String,
    val content: String,
)

/** A document row with its page count and first page, for lists; see [DocumentSummary]. */
internal data class DocumentSummaryRow(
    @Embedded val document: DocumentEntity,
    @ColumnInfo(name = "page_count") val pageCount: Int,
    @ColumnInfo(name = "cover_path") val coverPath: String?,
)

/** Folder, favourite flag and tags of one active document; see [DocumentFacet]. */
internal data class DocumentFacetRow(
    @ColumnInfo(name = "folder") val folder: String,
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    @ColumnInfo(name = "favorite") val favorite: Boolean,
)

/** A page a word was found on: its entry in the text index, its document and its place there (null when the page has gone). */
internal data class OcrMatch(val entry: Long, val documentId: String, val position: Int?)

/** An [entry] in the text index and the page it is for. */
internal data class TextEntry(val entry: Long, val page: String)

/** The text around the word on the page with this [entry] in the text index. */
internal data class OcrSnippet(val entry: Long, val text: String?)

private const val SUMMARY_COLUMNS = "d.*, " +
    "(SELECT COUNT(*) FROM pages p WHERE p.document_id = d.id) AS page_count, " +
    "(SELECT p.image_path FROM pages p WHERE p.document_id = d.id ORDER BY p.position ASC LIMIT 1) AS cover_path"

@Dao
internal interface ScanDao {
    @Query("SELECT * FROM documents WHERE trashed_at = 0 ORDER BY updated_at DESC")
    fun loadActiveDocuments(): List<DocumentEntity>

    @Query("SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 ORDER BY d.updated_at DESC")
    fun loadActiveSummaries(): List<DocumentSummaryRow>

    @Query("SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at > 0 ORDER BY d.trashed_at DESC")
    fun loadTrashSummaries(): List<DocumentSummaryRow>

    @Query("SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.id IN (:ids)")
    fun loadSummaries(ids: List<String>): List<DocumentSummaryRow>

    // The Files list, paged. An empty folder means every folder; the folder name compares ignoring case,
    // like the folder chips do. The direction is a parameter: one CASE orders ascending, the other descending,
    // and whichever does not apply is NULL for every row (R35).
    @Query(
        "SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 " +
            "AND (:folder = '' OR TRIM(d.folder_name) = :folder COLLATE NOCASE) AND (:favoritesOnly = 0 OR d.is_favorite = 1) " +
            "AND (:tag = '' OR LOWER(d.tags_json) LIKE '%\"' || LOWER(:tag) || '\"%' ESCAPE '\\') " +
            "ORDER BY (CASE WHEN :ascending = 1 THEN d.updated_at END) ASC, (CASE WHEN :ascending = 0 THEN d.updated_at END) DESC, d.id"
    )
    fun pagedByUpdated(folder: String, favoritesOnly: Boolean, tag: String, ascending: Boolean): PagingSource<Int, DocumentSummaryRow>

    @Query(
        "SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 " +
            "AND (:folder = '' OR TRIM(d.folder_name) = :folder COLLATE NOCASE) AND (:favoritesOnly = 0 OR d.is_favorite = 1) " +
            "AND (:tag = '' OR LOWER(d.tags_json) LIKE '%\"' || LOWER(:tag) || '\"%' ESCAPE '\\') " +
            "ORDER BY (CASE WHEN :ascending = 1 THEN d.created_at END) ASC, (CASE WHEN :ascending = 0 THEN d.created_at END) DESC, d.id"
    )
    fun pagedByCreated(folder: String, favoritesOnly: Boolean, tag: String, ascending: Boolean): PagingSource<Int, DocumentSummaryRow>

    @Query(
        "SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 " +
            "AND (:folder = '' OR TRIM(d.folder_name) = :folder COLLATE NOCASE) AND (:favoritesOnly = 0 OR d.is_favorite = 1) " +
            "AND (:tag = '' OR LOWER(d.tags_json) LIKE '%\"' || LOWER(:tag) || '\"%' ESCAPE '\\') " +
            "ORDER BY (CASE WHEN :ascending = 1 THEN d.title_sort END) ASC, (CASE WHEN :ascending = 0 THEN d.title_sort END) DESC, d.id"
    )
    fun pagedByName(folder: String, favoritesOnly: Boolean, tag: String, ascending: Boolean): PagingSource<Int, DocumentSummaryRow>

    @Query(
        "SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 " +
            "AND (:folder = '' OR TRIM(d.folder_name) = :folder COLLATE NOCASE) AND (:favoritesOnly = 0 OR d.is_favorite = 1) " +
            "AND (:tag = '' OR LOWER(d.tags_json) LIKE '%\"' || LOWER(:tag) || '\"%' ESCAPE '\\') " +
            "ORDER BY (CASE WHEN :ascending = 1 THEN d.size_bytes END) ASC, (CASE WHEN :ascending = 0 THEN d.size_bytes END) DESC, d.id"
    )
    fun pagedBySize(folder: String, favoritesOnly: Boolean, tag: String, ascending: Boolean): PagingSource<Int, DocumentSummaryRow>

    @Query("SELECT COUNT(*) FROM documents WHERE trashed_at = 0")
    fun countActive(): Int

    @Query("SELECT COUNT(*) FROM documents WHERE trashed_at = 0 AND is_favorite = 1")
    fun countFavorites(): Int

    @Query("SELECT DISTINCT TRIM(folder_name) FROM documents WHERE trashed_at = 0 AND TRIM(folder_name) != ''")
    fun loadFolderNames(): List<String>

    /** Every folder name as it is written, the recycle bin's too: folders in use first, then the ones changed last. */
    @Query(
        "SELECT folder_name FROM documents WHERE TRIM(folder_name) != '' GROUP BY folder_name " +
            "ORDER BY MIN(trashed_at) > 0, MAX(updated_at) DESC",
    )
    fun loadFolderSpellings(): List<String>

    @Query("SELECT DISTINCT tags_json FROM documents WHERE trashed_at = 0 AND tags_json != '' AND tags_json != '[]'")
    fun loadTagsJson(): List<String>

    @Query("SELECT folder_name AS folder, tags_json AS tags_json, is_favorite AS favorite FROM documents WHERE trashed_at = 0")
    fun loadFacetRows(): List<DocumentFacetRow>

    /**
     * Sets the favourite flag of an active document; the number of rows changed (0 when it already had that value).
     * The modified time is left alone: starring is not an edit, and it would move the document to the top of a list
     * sorted by modified time and make its thumbnail reload.
     */
    @Query("UPDATE documents SET is_favorite = :favorite WHERE id = :id AND trashed_at = 0 AND is_favorite != :favorite")
    fun updateFavorite(id: String, favorite: Boolean): Int

    /** Which of [ids] are active documents (in the library, not in the recycle bin). */
    @Query("SELECT id FROM documents WHERE id IN (:ids) AND trashed_at = 0")
    fun loadActiveIds(ids: List<String>): List<String>

    @Query("SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 ORDER BY d.updated_at DESC, d.id LIMIT :limit")
    fun loadRecentSummaries(limit: Int): List<DocumentSummaryRow>

    @Query("SELECT $SUMMARY_COLUMNS FROM documents d WHERE d.trashed_at = 0 AND d.id != :excludeId ORDER BY d.updated_at DESC, d.id LIMIT :limit")
    fun loadOtherSummaries(excludeId: String, limit: Int): List<DocumentSummaryRow>

    @Query(
        "SELECT updated_at AS updatedAt, size_bytes AS sizeBytes, is_favorite AS isFavorite, folder_name AS folder, tags_json AS tags " +
            "FROM documents WHERE id = :id AND trashed_at = 0 LIMIT 1",
    )
    fun loadActiveStamp(id: String): DocumentStamp?

    @Query("SELECT * FROM documents WHERE trashed_at > 0 ORDER BY trashed_at DESC")
    fun loadTrashDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    fun loadDocument(id: String): DocumentEntity?

    @Query("SELECT * FROM pages WHERE document_id = :documentId ORDER BY position ASC")
    fun loadPages(documentId: String): List<PageEntity>

    @Query("SELECT * FROM documents WHERE id IN (:ids)")
    fun loadDocuments(ids: List<String>): List<DocumentEntity>

    @Query("SELECT * FROM pages WHERE document_id IN (:documentIds) ORDER BY document_id, position ASC")
    fun loadPagesForDocuments(documentIds: List<String>): List<PageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putDocument(document: DocumentEntity)

    // Targeted UPDATEs, never REPLACE (which deletes the row and cascade-deletes its pages). Each writer
    // touches only its own columns, so a background PDF rebuild and a rename can't overwrite each other.
    @Query(
        "UPDATE documents SET title = :title, title_sort = :titleSort, updated_at = :updatedAt, is_favorite = :isFavorite, " +
            "tags_json = :tagsJson, folder_name = :folderName, scan_mode = :scanMode, trashed_at = :trashedAt " +
            "WHERE id = :id",
    )
    fun updateMetadata(
        id: String,
        title: String,
        titleSort: String,
        updatedAt: Long,
        isFavorite: Boolean,
        tagsJson: String,
        folderName: String,
        scanMode: String,
        trashedAt: Long,
    )

    @Query("UPDATE documents SET size_bytes = :sizeBytes WHERE id = :id")
    fun updateSize(id: String, sizeBytes: Long)

    @Query(
        "UPDATE documents SET pdf_quality = :pdfQuality, pdf_page_size = :pdfPageSize, searchable_pdf = :searchablePdf, " +
            "page_numbers = :pageNumbers, updated_at = :updatedAt WHERE id = :id",
    )
    fun updatePdfSettings(id: String, pdfQuality: String, pdfPageSize: String, searchablePdf: Boolean, pageNumbers: Boolean, updatedAt: Long)

    /**
     * Writes [document] over its row and returns 1, or 0 when it has none. For a document that is there this comes before
     * [putDocument], which replaces the row by deleting it first, and its pages with it.
     */
    @Update
    fun updateDocument(document: DocumentEntity): Int

    @Query("SELECT ocr_script FROM documents WHERE id = :id LIMIT 1")
    fun loadOcrScript(id: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putPages(pages: List<PageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun putFtsRows(rows: List<PageFtsEntity>)

    @Query("DELETE FROM pages WHERE document_id = :documentId")
    fun deletePagesForDocument(documentId: String)

    @Query("DELETE FROM pages WHERE id IN (:ids)")
    fun deletePages(ids: List<String>)

    @Query("DELETE FROM page_fts WHERE document_id = :documentId")
    fun deleteFtsForDocument(documentId: String)

    /** Which page of the document each of its entries in the text index is for. */
    @Query("SELECT docid AS entry, page_id AS page FROM page_fts WHERE document_id = :documentId")
    fun textEntries(documentId: String): List<TextEntry>

    @Query("DELETE FROM page_fts WHERE docid IN (:entries)")
    fun deleteTextEntries(entries: List<Long>)

    @Query("DELETE FROM documents WHERE id = :id")
    fun deleteDocument(id: String)

    /** Every page [ftsQuery] matches. */
    @Query(
        "SELECT page_fts.docid AS entry, page_fts.document_id AS documentId, pages.position AS position FROM page_fts " +
            "LEFT JOIN pages ON pages.id = page_fts.page_id WHERE page_fts MATCH :ftsQuery",
    )
    fun searchOcrMatches(ftsQuery: String): List<OcrMatch>

    /**
     * FTS4 `snippet()`: about a dozen words of page text (column 2, `content`) around the first match, for the pages with
     * these [entries] of the text index. All in one go: asked for document by document, each question read every match again,
     * so a common word in 700 documents took seconds (F887).
     */
    @Query(
        "SELECT docid AS entry, snippet(page_fts, :open, :close, '…', 2, 12) AS text FROM page_fts " +
            "WHERE page_fts MATCH :ftsQuery AND docid IN (:entries)",
    )
    fun ocrSnippets(ftsQuery: String, entries: List<Long>, open: String, close: String): List<OcrSnippet>

    /** Every page [ftsQuery] matches, with its text, for [IndicWordCheck]. A cursor, so the texts are not all in memory at once. */
    @Query(
        "SELECT page_fts.document_id, pages.position, page_fts.content FROM page_fts " +
            "JOIN pages ON pages.id = page_fts.page_id WHERE page_fts MATCH :ftsQuery",
    )
    fun searchOcrPages(ftsQuery: String): Cursor

    @Query(
        "SELECT * FROM documents WHERE trashed_at = 0 AND " +
            "(LOWER(title) LIKE '%' || LOWER(:query) || '%' ESCAPE '\\' OR " +
            "LOWER(folder_name) LIKE '%' || LOWER(:query) || '%' ESCAPE '\\' OR " +
            "LOWER(tags_json) LIKE '%' || LOWER(:query) || '%' ESCAPE '\\') " +
            "ORDER BY updated_at DESC",
    )
    fun searchMetadata(query: String): List<DocumentEntity>

    @Transaction
    fun replaceDocument(document: DocumentEntity, pages: List<PageEntity>, ftsRows: List<PageFtsEntity>) {
        putDocument(document)
        deletePagesForDocument(document.id)
        deleteFtsForDocument(document.id)
        if (pages.isNotEmpty()) putPages(pages)
        if (ftsRows.isNotEmpty()) putFtsRows(ftsRows)
    }
}

private const val DATABASE_NAME = "scanpro-room.db"
private const val DATABASE_VERSION = 6

/**
 * Version 6 (R185): a revision counter per page image, so a slow text recognition or re-read saves its result only
 * if the page was not redrawn meanwhile. Existing pages start at 0; nothing else changes.
 */
internal val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `pages` ADD COLUMN `image_revision` INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Version 5 (R95): a sort key beside each title, so sorting by name puts "Émile" among the E's (SQLite's NOCASE put
 * every accented or non-Latin name after Z) and "Scan 2" before "Scan 10"; the library list (SQL) and search results
 * (Kotlin) order by the same key. Filled here for the documents already in the library.
 */
internal val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `documents` ADD COLUMN `title_sort` TEXT NOT NULL DEFAULT ''")
        val keys = ArrayList<Pair<String, String>>()
        db.query("SELECT `id`, `title` FROM `documents`").use { c ->
            while (c.moveToNext()) keys += c.getString(0) to TitleSortKey.of(c.getString(1).orEmpty())
        }
        keys.forEach { (id, key) -> db.execSQL("UPDATE `documents` SET `title_sort` = ? WHERE `id` = ?", arrayOf<Any>(key, id)) }
    }
}

/**
 * Version 4 (F293): the page-text index uses SQLite's unicode61 tokenizer, which folds case (and accents) for every
 * script; the default one folded ASCII only, so "договор" or "österreich" never found "Договор" or "Österreich" in a
 * page's text. The index holds copies of the pages' text only, so it is rebuilt from the old one: nothing else changes.
 */
internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `page_fts_copy` (`document_id` TEXT NOT NULL, `page_id` TEXT NOT NULL, `content` TEXT NOT NULL)")
        db.execSQL("INSERT INTO `page_fts_copy` (`document_id`, `page_id`, `content`) SELECT `document_id`, `page_id`, `content` FROM `page_fts`")
        db.execSQL("DROP TABLE `page_fts`")
        db.execSQL(PAGE_FTS_CREATE_V4)
        db.execSQL("INSERT INTO `page_fts` (`document_id`, `page_id`, `content`) SELECT `document_id`, `page_id`, `content` FROM `page_fts_copy`")
        db.execSQL("DROP TABLE `page_fts_copy`")
    }
}

/** As Room creates it for [PageFtsEntity] (see `schemas/.../4.json`). */
internal const val PAGE_FTS_CREATE_V4 =
    "CREATE VIRTUAL TABLE IF NOT EXISTS `page_fts` USING FTS4(`document_id` TEXT NOT NULL, `page_id` TEXT NOT NULL, `content` TEXT NOT NULL, tokenize=unicode61)"

/**
 * When an older build opens a database written by a newer one (a downgrade or a rolled-back update), Room cannot
 * read it. Dropping its tables would erase the library's records and leave every file orphaned, so the database
 * is moved aside as "<name>.newer-v<version>" (with its -wal and -shm files) and the app starts with an empty one.
 * The moved file can be put back by hand, or by reinstalling the newer build and renaming it.
 */
internal fun setAsideNewerDatabase(context: Context, name: String, currentVersion: Int) {
    val file = context.getDatabasePath(name)
    if (!file.isFile) return
    val found = databaseVersion(file) ?: return
    if (found <= currentVersion) return
    for (suffix in DATABASE_JOURNAL_SUFFIXES) {
        val part = java.io.File(file.path + suffix)
        if (part.exists()) part.renameTo(java.io.File("${file.path}.newer-v$found$suffix"))
    }
}

/** A library database that an older build moved aside (see [setAsideNewerDatabase]); [version] is the schema it was written with. */
data class MovedAsideLibrary(val fileName: String, val version: Int)

private const val MOVED_ASIDE_MARK = ".newer-v"
private val DATABASE_JOURNAL_SUFFIXES = arrayOf("", "-wal", "-shm")

/** The moved-aside databases this build can read (written by a schema no newer than [currentVersion]), newest first. */
internal fun findMovedAsideLibraries(context: Context, name: String, currentVersion: Int): List<MovedAsideLibrary> {
    val folder = context.getDatabasePath(name).parentFile ?: return emptyList()
    val prefix = name + MOVED_ASIDE_MARK
    return folder.listFiles().orEmpty()
        .asSequence()
        .filter { it.isFile && it.name.startsWith(prefix) }
        // "-wal" and "-shm" files do not parse as a version, so only the main file of each database is listed.
        .mapNotNull { file -> file.name.removePrefix(prefix).toIntOrNull()?.let { MovedAsideLibrary(file.name, it) } }
        .filter { (_, version) -> version in (1..currentVersion) }
        .sortedByDescending { (_, version) -> version }
        .toList()
}

/** Renames a database file with its -wal and -shm files, so it is no longer offered. Nothing is deleted. */
internal fun renameDatabaseFiles(context: Context, fileName: String, newFileName: String) {
    val from = context.getDatabasePath(fileName).path
    val to = context.getDatabasePath(newFileName).path
    for (suffix in DATABASE_JOURNAL_SUFFIXES) {
        val part = java.io.File(from + suffix)
        if (part.exists()) part.renameTo(java.io.File(to + suffix))
    }
}

/**
 * SQLite's user_version, which Room sets to the schema version: 4 bytes, big-endian, at offset 60 of the file. Right
 * after a migration the new header can still be only in the -wal file (Room keeps the database open, and a process
 * killed before a checkpoint leaves it there), so a committed copy of the first page in the log wins; a downgrade then
 * still sees the newer schema and moves the library aside instead of failing to open. Files are only read.
 */
internal fun databaseVersion(file: java.io.File): Int? {
    if (!file.isFile) return null
    return walUserVersion(java.io.File(file.path + "-wal")) ?: databaseHeaderVersion(file)
}

/**
 * The user_version in the newest committed copy of page 1 in a SQLite write-ahead log, or null when the log holds
 * none. A frame belongs to the log while its salts match the log header's; a page-1 copy counts only once a commit
 * frame follows it, so a migration cut short (rolled back on the next open) is not taken for the new schema.
 */
internal fun walUserVersion(wal: java.io.File): Int? = runCatching {
    if (!wal.isFile || wal.length() < WAL_HEADER_BYTES) return@runCatching null
    RandomAccessFile(wal, "r").use { raf ->
        val magic = raf.readInt()
        if (magic != 0x377f0682 && magic != 0x377f0683) return@use null
        raf.readInt() // format version
        val pageSize = raf.readInt().let { if (it == 1) 65536 else it }
        if (pageSize < 512 || pageSize > 65536 || pageSize and (pageSize - 1) != 0) return@use null
        raf.readInt() // checkpoint sequence
        val salt1 = raf.readInt()
        val salt2 = raf.readInt()
        var position = WAL_HEADER_BYTES.toLong()
        var pending: Int? = null
        var committed: Int? = null
        val frameBytes = WAL_FRAME_HEADER_BYTES + pageSize
        while (position + frameBytes <= raf.length()) {
            raf.seek(position)
            val pageNumber = raf.readInt()
            val sizeAfterCommit = raf.readInt()
            if (raf.readInt() != salt1 || raf.readInt() != salt2) break
            if (pageNumber == 1) {
                raf.seek(position + WAL_FRAME_HEADER_BYTES + 60)
                pending = raf.readInt()
            }
            if (sizeAfterCommit != 0 && pending != null) {
                committed = pending
                pending = null
            }
            position += frameBytes
        }
        committed
    }
}.getOrNull()

private const val WAL_HEADER_BYTES = 32
private const val WAL_FRAME_HEADER_BYTES = 24

private fun databaseHeaderVersion(file: java.io.File): Int? = runCatching {
    RandomAccessFile(file, "r").use { raf ->
        if (raf.length() < 64) return@use null
        raf.seek(60)
        raf.readInt()
    }
}.getOrNull()

@Database(
    entities = [DocumentEntity::class, PageEntity::class, PageFtsEntity::class],
    version = DATABASE_VERSION,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
internal abstract class ScanRoomDatabase : RoomDatabase() {
    abstract fun scanDao(): ScanDao
}

/**
 * Small Room-backed facade that preserves the repository API while giving the app
 * transactions, foreign keys, schema validation and FTS-backed OCR search.
 * All calls are expected from Dispatchers.IO.
 */
@Singleton
class DocumentDatabase internal constructor(
    context: Context,
    private val databaseName: String,
) {
    @Inject constructor(@ApplicationContext context: Context) : this(context, DATABASE_NAME)

    private val appContext = context

    // Lazy: Hilt builds this singleton on the main thread, and the file checks below read from disk (about 460 ms
    // seen under StrictMode on a device). Every caller is on Dispatchers.IO, so the first use pays for it there.
    private val room by lazy {
        // R289: a corrupt file is moved aside and the newest good copy put back, never silently deleted.
        runCatching { LibraryGuard.prepare(context, databaseName) }
        setAsideNewerDatabase(context, databaseName, DATABASE_VERSION)
        Room.databaseBuilder(context, ScanRoomDatabase::class.java, databaseName)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            // R307: a corruption error during a session closes the library and keeps its file for the next start's
            // check; Room's default deleted it.
            .openHelperFactory(SafeOpenHelperFactory())
            // Records hold absolute paths; after a device-to-device transfer to a profile or storage with another data
            // folder they would point at nothing, so they are moved onto this install's folder when the library opens.
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    runCatching { rebaseStoredPaths(context.filesDir.absolutePath) { sql, args -> db.execSQL(sql, args) } }
                }
            })
            .build()
    }

    private val dao by lazy { room.scanDao() }

    /** The open helper Room was given; for the test that the library is opened through [SafeOpenHelperFactory]. */
    internal fun openHelperForTest() = room.openHelper

    /**
     * Saves [document] and its pages, and writes only what differs from what is stored: the pages that changed, came or went,
     * and their entries in the text index. A filter on one page of a document of 200 used to write all 200 again, 6.5 MB,
     * and so did every few pages of text read in the background (F887). [stored] is the pages as the database has them, for
     * a caller that has just read them under the locks that keep them so; otherwise they are read here.
     */
    fun saveDocument(document: ScanDocument, stored: List<ScanPage>? = null) {
        val entity = document.toEntity()
        val pages = document.pages.sortedBy(ScanPage::position)
        room.runInTransaction {
            val there = dao.updateDocument(entity) > 0
            if (!there) dao.putDocument(entity)
            val before = (if (there) stored ?: dao.loadPages(entity.id).map(PageEntity::toModel) else emptyList()).associateBy(ScanPage::id)
            val ids = pages.mapTo(HashSet(), ScanPage::id)
            val changed = pages.filter { before[it.id] != it }
            // The old rows go first: two pages that change places would each find the other's place taken.
            (changed.map(ScanPage::id).filter(before::containsKey) + (before.keys - ids)).chunked(SQL_VARIABLE_CHUNK).forEach(dao::deletePages)
            if (changed.isNotEmpty()) dao.putPages(changed.map { it.toEntity() })

            val entries = dao.textEntries(entity.id).groupBy(TextEntry::page, TextEntry::entry)
            val reindexed = pages.filter { entries[it.id]?.size != 1 || before[it.id]?.ocrText != it.ocrText }
            val again = reindexed.mapTo(HashSet(), ScanPage::id)
            entries.filterKeys { it !in ids || it in again }.values.flatten().chunked(SQL_VARIABLE_CHUNK).forEach(dao::deleteTextEntries)
            if (reindexed.isNotEmpty()) dao.putFtsRows(reindexed.map { PageFtsEntity(documentId = it.documentId, pageId = it.id, content = it.ocrText) })
        }
    }

    /**
     * The message for a library that was found corrupt at start-up (R289), once, or null. Opening the database first
     * makes sure the check has run before the answer is read.
     */
    fun takeRecoveryMessageRes(): Int? {
        room
        return when (LibraryGuard.takeNotice(appContext, databaseName)) {
            LibraryGuard.Outcome.RESTORED_FROM_COPY -> com.example.scanpro.R.string.msg_library_restored_from_copy
            LibraryGuard.Outcome.STARTED_EMPTY -> com.example.scanpro.R.string.msg_library_started_empty
            LibraryGuard.Outcome.NONE -> null
        }
    }

    /** Closes the database; for tests that move a library file aside. */
    internal fun close() = room.close()

    /** The libraries an older build moved aside that this build can read again, newest version first. */
    fun movedAsideLibraries(): List<MovedAsideLibrary> = findMovedAsideLibraries(appContext, databaseName, DATABASE_VERSION)

    /**
     * Copies the documents of a moved-aside library that this library does not have yet and returns how many were
     * added. Nothing already here is changed, and a document is skipped when its folder of files is gone. The
     * moved-aside file is then renamed, never deleted, so it can still be recovered by hand.
     */
    fun restoreMovedAsideLibrary(library: MovedAsideLibrary): Int {
        val source = Room.databaseBuilder(appContext, ScanRoomDatabase::class.java, library.fileName)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            // A moved-aside library is the user's only copy of those documents: never deleted on a corruption error.
            .openHelperFactory(SafeOpenHelperFactory())
            .build()
        var added = 0
        try {
            val from = source.scanDao()
            for (entity in from.loadActiveDocuments() + from.loadTrashDocuments()) {
                val existing = dao.loadDocument(entity.id)
                if (java.io.File(entity.pdfPath).parentFile?.isDirectory != true) continue
                val pages = from.loadPages(entity.id)
                var replacedRecoveryCopies = emptyList<String>()
                if (existing != null) {
                    // Library Recovery rebuilt this document from its files (flattened pages, no text, a date for a
                    // title): the moved-aside record is the better copy, and skipping it lost the text, titles,
                    // folders, tags and stars of every recovered document (F293). Only when the recovered copy was
                    // never edited (recovery sets both times alike), deleted, filed or tagged (none of those three
                    // changes the times), and every page picture the record needs is there.
                    val existingPages = dao.loadPages(entity.id)
                    val untouchedRecovery = existing.createdAt == existing.updatedAt && existing.trashedAt == 0L &&
                        existing.folderName.isBlank() && JsonCodec.decodeStringList(existing.tagsJson).isEmpty() && existingPages.isNotEmpty() &&
                        existingPages.all { java.io.File(it.sourcePath).name.startsWith("recovered_") }
                    if (!untouchedRecovery || pages.isEmpty() || pages.any { !java.io.File(it.imagePath).isFile }) continue
                    val kept = pages.flatMap { listOf(it.sourcePath, it.imagePath) }.toSet()
                    replacedRecoveryCopies = existingPages.map { it.sourcePath }.filter { it !in kept }
                }
                val ftsRows = pages.map { PageFtsEntity(documentId = it.documentId, pageId = it.id, content = it.ocrText) }
                dao.replaceDocument(entity, pages, ftsRows)
                // The recovery's copies of the rendered pictures are no longer referenced by any record.
                replacedRecoveryCopies.forEach { java.io.File(it).delete() }
                added++
            }
        } finally {
            source.close()
        }
        renameDatabaseFiles(appContext, library.fileName, "$databaseName.restored-v${library.version}-${System.currentTimeMillis()}")
        return added
    }

    /** Stops offering a moved-aside library without restoring it; the files are renamed, never deleted. */
    fun declineMovedAsideLibrary(library: MovedAsideLibrary) =
        renameDatabaseFiles(appContext, library.fileName, "$databaseName.declined-v${library.version}-${System.currentTimeMillis()}")

    fun loadAll(includeTrashed: Boolean = false): List<ScanDocument> = room.runInTransaction<List<ScanDocument>> {
        val docs = if (includeTrashed) {
            dao.loadActiveDocuments() + dao.loadTrashDocuments()
        } else {
            dao.loadActiveDocuments()
        }
        hydrateAll(docs)
    }

    /**
     * Documents with their record only and an empty page list: for checks and metadata-only saves (names, folders,
     * PDF state), which used to decode every page's text, crop and annotations of the whole library each time.
     * Never save these through a path that writes pages.
     */
    fun loadHeaders(includeTrashed: Boolean = false): List<ScanDocument> {
        val entities = if (includeTrashed) dao.loadActiveDocuments() + dao.loadTrashDocuments() else dao.loadActiveDocuments()
        return entities.map { it.toModel(pages = emptyList()) }
    }

    /** One document's record with an empty page list; see [loadHeaders]. */
    fun loadHeader(id: String): ScanDocument? = dao.loadDocument(id)?.toModel(pages = emptyList())

    /** Every folder name as it is written, the recycle bin's included: folders in use first, then the ones changed last. */
    fun folderSpellings(): List<String> = dao.loadFolderSpellings()

    /** True when a record (active or in the recycle bin) exists for [id]; no pages are read. */
    fun hasDocument(id: String): Boolean = dao.loadDocument(id) != null

    fun loadTrash(): List<ScanDocument> = room.runInTransaction<List<ScanDocument>> {
        hydrateAll(dao.loadTrashDocuments())
    }

    fun loadSummaries(): List<DocumentSummary> = dao.loadActiveSummaries().map { it.toSummary() }

    /**
     * The Files list as pages of summaries, straight from the database: it stays current by itself, because
     * Room invalidates the source whenever the documents or pages tables change.
     */
    fun pagedSummaries(folder: String, favoritesOnly: Boolean, sort: LibrarySort, ascending: Boolean = sort.defaultAscending, tag: String = ""): Flow<PagingData<DocumentSummary>> =
        Pager(PagingConfig(pageSize = 30, prefetchDistance = 30, enablePlaceholders = false)) {
            summarySource(folder, favoritesOnly, sort, ascending, tag)
        }.flow.map { data -> data.map { row -> row.toSummary() } }

    /** Everything [pagedSummaries] lists for the same filters, in the same order: one page as long as the list (Select all). */
    suspend fun listedSummaries(folder: String, favoritesOnly: Boolean, sort: LibrarySort, ascending: Boolean, tag: String): List<DocumentSummary> {
        while (true) {
            val source = summarySource(folder, favoritesOnly, sort, ascending, tag)
            when (val result = source.load(PagingSource.LoadParams.Refresh(key = null, loadSize = Int.MAX_VALUE, placeholdersEnabled = false))) {
                is PagingSource.LoadResult.Page -> return result.data.map { it.toSummary() }
                is PagingSource.LoadResult.Error -> throw result.throwable
                // The library changed during the read: read it again.
                is PagingSource.LoadResult.Invalid -> Unit
            }
        }
    }

    private fun summarySource(folder: String, favoritesOnly: Boolean, sort: LibrarySort, ascending: Boolean, tag: String): PagingSource<Int, DocumentSummaryRow> {
        // The tag is matched as a whole JSON string, quotes included, so "tax" does not match "taxi".
        // LIKE wildcards in the tag are escaped, so a tag "a_b" no longer also lists documents tagged "axb".
        val wantedTag = JsonCodec.encodeStringList(listOf(tag.trim())).removePrefix("[").removeSuffix("]").removeSurrounding("\"")
            .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            .takeIf { tag.isNotBlank() }.orEmpty()
        return when (sort) {
            LibrarySort.UPDATED -> dao.pagedByUpdated(folder.trim(), favoritesOnly, wantedTag, ascending)
            LibrarySort.CREATED -> dao.pagedByCreated(folder.trim(), favoritesOnly, wantedTag, ascending)
            LibrarySort.NAME -> dao.pagedByName(folder.trim(), favoritesOnly, wantedTag, ascending)
            LibrarySort.SIZE -> dao.pagedBySize(folder.trim(), favoritesOnly, wantedTag, ascending)
        }
    }

    fun loadOverview(recentLimit: Int): LibraryOverview = room.runInTransaction<LibraryOverview> {
        val facets = dao.loadFacetRows().map { (folder, tagsJson, favorite) ->
            DocumentFacet(
                folder = folder.trim(),
                favorite = favorite,
                tags = JsonCodec.decodeStringList(tagsJson).asSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList(),
            )
        }
        LibraryOverview(
            documentCount = dao.countActive(),
            favoriteCount = dao.countFavorites(),
            // One entry per folder whatever the case of its name, as the filter itself ignores case.
            folders = dao.loadFolderNames().asSequence().distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.toList(),
            tags = facets.asSequence().flatMap(DocumentFacet::tags).distinctBy { it.lowercase() }.sortedBy { it.lowercase() }.toList(),
            recent = dao.loadRecentSummaries(recentLimit).map { it.toSummary() },
            facets = facets,
        )
    }

    fun loadOtherSummaries(excludeId: String, limit: Int): List<DocumentSummary> =
        dao.loadOtherSummaries(excludeId, limit).map { it.toSummary() }

    fun loadActiveStamp(id: String): DocumentStamp? = dao.loadActiveStamp(id)

    fun loadTrashSummaries(): List<DocumentSummary> = dao.loadTrashSummaries().map { it.toSummary() }

    /** Summaries for [ids], in the same order (ids without a document are skipped). */
    fun loadSummaries(ids: List<String>): List<DocumentSummary> {
        val byId = ids.asSequence().chunked(SQL_VARIABLE_CHUNK).flatMap(dao::loadSummaries).associateBy { (doc) -> doc.id }
        return ids.mapNotNull { byId[it]?.toSummary() }
    }

    fun loadDocument(id: String): ScanDocument? = dao.loadDocument(id)?.let(::hydrate)

    /** Saves document-level fields only (title, tags, folder, favourite, mode, trash state); pages and PDF size are untouched. */
    fun saveDocumentMetadata(document: ScanDocument) {
        val entity = document.toEntity()
        dao.updateMetadata(
            id = entity.id,
            title = entity.title,
            titleSort = entity.titleSort,
            updatedAt = entity.updatedAt,
            isFavorite = entity.isFavorite,
            tagsJson = entity.tagsJson,
            folderName = entity.folderName,
            scanMode = entity.scanMode,
            trashedAt = entity.trashedAt,
        )
    }

    fun updateSize(id: String, sizeBytes: Long) = dao.updateSize(id, sizeBytes)

    /** Writes only a document's PDF settings (and its edit time), never its pages or search rows. */
    fun savePdfSettings(document: ScanDocument) = document.toEntity().let {
        dao.updatePdfSettings(it.id, it.pdfQuality, it.pdfPageSize, it.searchablePdf, it.pageNumbers, it.updatedAt)
    }

    /** Stars or unstars a document without reading its pages; false when it already had that value (or is gone). */
    fun setFavorite(id: String, favorite: Boolean): Boolean = dao.updateFavorite(id, favorite) > 0

    /** The ids among [ids] that are still active documents. */
    fun activeIds(ids: Collection<String>): Set<String> =
        ids.asSequence().chunked(SQL_VARIABLE_CHUNK).flatMap(dao::loadActiveIds).toSet()

    fun loadOcrScript(id: String): OcrScript? =
        dao.loadOcrScript(id)?.let { runCatching { OcrScript.valueOf(it) }.getOrNull() }

    fun deleteDocument(id: String) {
        room.runInTransaction {
            dao.deleteFtsForDocument(id)
            dao.deleteDocument(id)
        }
        // The daily copies still hold the record's text: the next start replaces them (LibraryGuard).
        runCatching { LibraryGuard.markCopiesStale(appContext, databaseName) }
    }

    /**
     * Every word of the query must be found somewhere in the document: in its title, folder or tags, or in
     * the text of any of its pages. Words may be on different pages, and a query can mix a title word with
     * a page-text word. A word of symbols only (the "&" in "Smith & Sons") is left out unless the query has nothing else:
     * page text has no index for symbols, so it would lose every document found by its text.
     */
    fun search(query: String): List<DocumentSummary> {
        val clean = query.trim()
        if (clean.isBlank()) return loadSummaries()
        val typed = clean.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        val words = typed.filter { LETTER_OR_DIGIT.containsMatchIn(it) }.ifEmpty { typed }.take(8)
        return room.runInTransaction<List<DocumentSummary>> {
            var matching: Set<String>? = null
            // Documents found by a word that is only in their page text, with that word's query and the first page it is
            // on: the result shows the text around it, or it would be unclear why the document matched.
            val textOnly = HashMap<String, Pair<String, OcrMatch>>()
            // The same for a word in an Indian script, whose page and snippet are already known from checking the text.
            val textChecked = HashMap<String, CheckedPage>()
            for (word in words) {
                val ids = HashSet<String>()
                // Escape LIKE wildcards so typing % or _ searches for those characters instead of matching everything.
                // SQLite's LOWER and LIKE fold ASCII only, so a word with other letters ("österreich", "договор")
                // never found a title written with a capital: such words are matched here, in Kotlin (F293).
                // Tags are stored as JSON, which writes / " and \ escaped, so a word with one of those is matched here too.
                val candidates = if (word.any { it.code > 127 || it == '/' || it == '"' || it == '\\' }) dao.loadActiveDocuments()
                else dao.searchMetadata(word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"))
                val indic = word.any { it in INDIC_SCRIPTS }
                val plainWord = plain(word)
                // A word in an Indian script can be spelt with other characters in the name than in the query (see [plain]).
                fun inName(name: String) = name.contains(word, true) || (indic && plain(name).contains(plainWord, true))
                candidates
                    .filter { entity -> inName(entity.title) || inName(entity.folderName) ||
                        JsonCodec.decodeStringList(entity.tagsJson).any(::inName) }
                    .forEach { ids += it.id }
                val inMetadata = HashSet(ids)
                if (indic) {
                    checkedPages(IndicWordCheck(word)).forEach { (id, page) ->
                        ids += id
                        if ((id !in inMetadata) && (id !in textOnly)) textChecked.putIfAbsent(id, page)
                    }
                } else (buildFtsQuery(word) ?: buildExactFtsQuery(word))?.let { safeQuery ->
                    val pages = HashMap<String, OcrMatch>()
                    for (match in runCatching { dao.searchOcrMatches(safeQuery) }.getOrDefault(emptyList())) {
                        val first = pages[match.documentId]
                        if (first == null || (match.position ?: Int.MAX_VALUE) < (first.position ?: Int.MAX_VALUE)) pages[match.documentId] = match
                    }
                    for ((id, page) in pages) {
                        ids += id
                        if ((id !in inMetadata) && (id !in textOnly) && (id !in textChecked)) textOnly[id] = safeQuery to page
                    }
                }
                matching = matching?.intersect(ids) ?: ids
                if (matching.isEmpty()) break
            }
            val found = matching.orEmpty()
            if (found.isEmpty()) return@runInTransaction emptyList()
            val entities = found.asSequence().chunked(SQL_VARIABLE_CHUNK)
                .flatMap(dao::loadDocuments)
                .filter { it.trashedAt == 0L }
                .toList()
            val snippets = HashMap<Long, String>()
            for ((ftsQuery, pages) in entities.mapNotNull { textOnly[it.id] }.groupBy({ it.first }, { it.second.entry })) {
                for (some in pages.chunked(SQL_VARIABLE_CHUNK)) runCatching {
                    dao.ocrSnippets(ftsQuery, some, SNIPPET_MATCH_START, SNIPPET_MATCH_END).forEach { found ->
                        found.text?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.let { snippets[found.entry] = it }
                    }
                }
            }
            loadSummaries(entities.asSequence().sortedByDescending(DocumentEntity::updatedAt).map(DocumentEntity::id).toList()).map { summary ->
                textChecked[summary.id]?.let { return@map summary.copy(matchSnippet = it.snippet, matchPage = it.position + 1) }
                val page = textOnly[summary.id]?.second ?: return@map summary
                // The page the words are on, so the hit can say "Found on page 3"; only with a snippet to go with it.
                val snippet = snippets[page.entry]
                summary.copy(matchSnippet = snippet, matchPage = page.position?.plus(1).takeIf { snippet != null })
            }
        }
    }

    /** The first page of each document that really has the word, out of the pages FTS finds for it (see [IndicWordCheck]). */
    private fun checkedPages(check: IndicWordCheck): Map<String, CheckedPage> {
        val found = HashMap<String, CheckedPage>()
        for (ftsQuery in check.candidateQueries) runCatching {
            dao.searchOcrPages(ftsQuery).use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getString(0)
                    val position = rows.getInt(1)
                    if (position >= (found[id]?.position ?: Int.MAX_VALUE)) continue
                    check.snippet(rows.getString(2))?.let { found[id] = CheckedPage(position, it) }
                }
            }
        }
        return found
    }

    private fun hydrate(entity: DocumentEntity): ScanDocument = entity.toModel(
        pages = dao.loadPages(entity.id).map(PageEntity::toModel),
    )

    /** Loads pages for many documents in batched IN queries instead of one query per document. */
    private fun hydrateAll(entities: List<DocumentEntity>): List<ScanDocument> {
        if (entities.isEmpty()) return emptyList()
        val pagesByDocument = entities.asSequence().map(DocumentEntity::id)
            .chunked(SQL_VARIABLE_CHUNK)
            .flatMap(dao::loadPagesForDocuments)
            .groupBy(PageEntity::documentId, PageEntity::toModel)
        return entities.map { it.toModel(pages = pagesByDocument[it.id].orEmpty()) }
    }
}

/**
 * Moves stored file paths that lie under another install's `files/documents/` (a device-to-device transfer to a
 * secondary user, work profile or adopted storage) onto [filesDir]. Paths already under [filesDir] are left alone.
 */
internal fun rebaseStoredPaths(filesDir: String, exec: (String, Array<Any>) -> Unit) {
    val prefix = filesDir.trimEnd('/') + "/"
    val marker = "/files/documents/"
    // substr from the "/documents/" part of the marker (6 characters past "/files"), so the stored tail is kept exactly.
    fun rebase(table: String, column: String) = exec(
        "UPDATE $table SET $column = ? || substr($column, instr($column, ?) + 6) " +
            "WHERE substr($column, 1, length(?)) != ? AND instr($column, ?) > 0",
        arrayOf(prefix.removeSuffix("/"), marker, prefix, prefix, marker),
    )
    rebase("documents", "pdf_path")
    rebase("pages", "source_path")
    rebase("pages", "image_path")
}

/** Devanagari to Sinhala: the scripts whose vowel signs FTS4 splits words at. */
private val INDIC_SCRIPTS = '\u0900'..'\u0DFF'

/** Zero-width non-joiner and joiner. */
private val JOINERS = Regex("[\u200C\u200D]")

/**
 * The letters with a nukta (the dot below) that have a character of their own which NFC never makes, by their spelling as
 * letter and dot: Devanagari, Bengali, Gurmukhi and Odia.
 */
private val NUKTA_LETTERS = ("\u0958\u0959\u095A\u095B\u095C\u095D\u095E\u095F\u09DC\u09DD\u09DF" +
    "\u0A33\u0A36\u0A59\u0A5A\u0A5B\u0A5E\u0B5C\u0B5D")
    .associate { Normalizer.normalize(it.toString(), Normalizer.Form.NFD) to it.toString() }

/** One spelling for the same word: composed the same way, without the invisible joiners. */
private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).replace(JOINERS, "")

/** A page that has the searched word: its place in the document (0 for the first page) and the text around the word. */
private class CheckedPage(val position: Int, val snippet: String)

/**
 * Whether a page really has a word written in an Indian script. FTS4's unicode61 tokenizer splits such words at every
 * vowel sign, so a match on "दिल्ली" only says that the page has the loose letters द and ल somewhere. FTS picks the
 * candidate pages and this checks their text: each token of the word must start a word there (prefixes still match).
 */
internal class IndicWordCheck(word: String) {
    /**
     * One query for each spelling of the word: FTS4 has a letter with a nukta as one letter when the page has it as one
     * character, and splits the word there when the dot is a character of its own. Most words have one spelling.
     */
    val candidateQueries: List<String> = word.replace(JOINERS, "").let { typed ->
        val split = Normalizer.normalize(typed, Normalizer.Form.NFD)
        val composed = NUKTA_LETTERS.entries.fold(Normalizer.normalize(typed, Normalizer.Form.NFC)) { text, (letters, one) ->
            text.replace(letters, one)
        }
        listOf(split, composed).mapNotNull(::candidateQuery).distinct()
    }

    /**
     * The word's letters as FTS tokens, the last one a prefix unless a sign follows it. Not [buildFtsQuery]: a term that
     * ends in a sign makes FTS4 read the next term's `content:` as a word to look for.
     */
    private fun candidateQuery(spelling: String): String? = ftsTokens(spelling).flatMap { token ->
        Regex("[\\p{L}\\p{N}]+").findAll(token).map { "content:${it.value}" + if (it.range.last == token.lastIndex) "*" else "" }
    }.takeIf { it.isNotEmpty() }?.joinToString(" ") ?: buildExactFtsQuery(spelling)

    /** What the text must have: words that start with each token, or for single letters just those letters on their own. */
    private val tokens = ftsTokens(plain(word)).map { "$it[\\p{L}\\p{M}\\p{N}]*" }
        .ifEmpty { singleLetters(plain(word)).map { "$it(?![\\p{L}\\p{M}\\p{N}])" } }
        .map { Regex("(?<![\\p{L}\\p{M}\\p{N}])$it", RegexOption.IGNORE_CASE) }

    /** About a dozen words of [content] around the first match, matches marked as FTS4 `snippet()` does; null without a match. */
    fun snippet(content: String): String? {
        val text = plain(content)
        if (!tokens.all { it.containsMatchIn(text) }) return null
        val words = text.trim().split(Regex("\\s+"))
        val first = words.indexOfFirst { word -> tokens.any { it.containsMatchIn(word) } }
        if (first < 0) return null
        val from = (first - 5).coerceAtLeast(0)
        val to = (from + 12).coerceAtMost(words.size)
        return words.subList(from, to).joinToString(
            separator = " ", prefix = if (from > 0) "…" else "", postfix = if (to < words.size) "…" else "",
        ) { word ->
            val token = tokens.firstOrNull { it.containsMatchIn(word) } ?: return@joinToString word
            token.replace(word) { SNIPPET_MATCH_START + it.value + SNIPPET_MATCH_END }
        }
    }
}

private fun ftsTokens(raw: String): List<String> =
    raw.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}\\p{M}]+"), " ")
        .trim()
        .split(Regex("\\s+"))
        .asSequence()
        .filter { (it.length >= 2) || it.any { c -> c.isDigit() || (c.code > 0x2E80) } }
        .take(8)
        .toList()

internal fun buildFtsQuery(raw: String): String? {
    val tokens = ftsTokens(raw)
    // FTS4 prefix queries are `term*` without quotes ("term"* never matches), and limiting each term to
    // the content column keeps short prefixes from matching document/page id fragments. Tokens are
    // letters and digits only, so they need no further escaping. Space-separated terms are ANDed.
    // A word in an Indian script matches too much this way, so search() uses IndicWordCheck for those instead.
    return tokens.takeIf { it.isNotEmpty() }?.joinToString(" ") { "content:$it*" }
}

private val LETTER_OR_DIGIT = Regex("[\\p{L}\\p{N}]")

/** The letters of a word that is nothing but single letters: "c", "a/c", "s.k.". */
private fun singleLetters(raw: String): List<String> =
    raw.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}\\p{M}]+")).filter { LETTER_OR_DIGIT.containsMatchIn(it) }.take(8)

/**
 * The query for a word [buildFtsQuery] has no query for, as it is nothing but single letters. They match only as whole
 * words: as a prefix, "c" would find nearly every page. Several ("a/c") are one phrase, so they must stand side by side;
 * FTS4 finds nothing for a phrase limited to a column, and the id columns never have two one-letter terms in a row.
 */
internal fun buildExactFtsQuery(raw: String): String? {
    if (ftsTokens(raw).isNotEmpty()) return null
    val letters = singleLetters(raw)
    return when (letters.size) {
        0 -> null
        1 -> "content:${letters.single()}"
        else -> letters.joinToString(" ", "\"", "\"")
    }
}

private fun ScanDocument.toEntity() = DocumentEntity(
    id = id,
    title = title,
    createdAt = createdAt,
    updatedAt = updatedAt,
    pdfPath = pdfPath,
    sizeBytes = sizeBytes,
    isFavorite = isFavorite,
    tagsJson = JsonCodec.encodeStringList(tags),
    folderName = folderName,
    pdfQuality = pdfQuality.name,
    pdfPageSize = pdfPageSize.name,
    searchablePdf = searchablePdf,
    pageNumbers = pageNumbers,
    scanMode = scanMode.name,
    ocrScript = ocrScript.name,
    trashedAt = if (isTrashed && trashedAt == 0L) System.currentTimeMillis() else trashedAt,
    titleSort = TitleSortKey.of(title)
)

private fun DocumentEntity.toModel(pages: List<ScanPage>) = ScanDocument(
    id = id,
    title = title,
    createdAt = createdAt,
    updatedAt = updatedAt,
    pdfPath = pdfPath,
    pages = pages,
    sizeBytes = sizeBytes,
    isFavorite = isFavorite,
    tags = JsonCodec.decodeStringList(tagsJson),
    folderName = folderName,
    pdfQuality = enumValueOrDefault(pdfQuality, PdfQuality.BALANCED),
    pdfPageSize = enumValueOrDefault(pdfPageSize, PdfPageSize.A4),
    searchablePdf = searchablePdf,
    pageNumbers = pageNumbers,
    scanMode = enumValueOrDefault(scanMode, ScanMode.DOCUMENT),
    ocrScript = enumValueOrDefault(ocrScript, OcrScript.LATIN),
    isTrashed = trashedAt > 0L,
    trashedAt = trashedAt,
)

private fun DocumentSummaryRow.toSummary() = DocumentSummary(
    id = document.id,
    title = document.title,
    createdAt = document.createdAt,
    updatedAt = document.updatedAt,
    pdfPath = document.pdfPath,
    pageCount = pageCount,
    coverPath = coverPath,
    sizeBytes = document.sizeBytes,
    isFavorite = document.isFavorite,
    tags = JsonCodec.decodeStringList(document.tagsJson),
    folderName = document.folderName,
    scanMode = enumValueOrDefault(document.scanMode, ScanMode.DOCUMENT),
    isTrashed = document.trashedAt > 0L,
    trashedAt = document.trashedAt,
)

internal fun ScanPage.toEntity() = PageEntity(
    id = id,
    documentId = documentId,
    position = position,
    sourcePath = sourcePath,
    imagePath = imagePath,
    ocrText = ocrText,
    ocrEdited = ocrEdited,
    ocrWordsJson = JsonCodec.encodeWords(ocrWords),
    imageRevision = imageRevision,
    filter = filter.name,
    rotationDegrees = rotationDegrees,
    cropJson = JsonCodec.encodeCrop(crop),
    adjustmentsJson = JsonCodec.encodeAdjustments(adjustments),
    annotationsJson = JsonCodec.encodeAnnotations(annotations),
)

internal fun PageEntity.toModel() = ScanPage(
    id = id,
    documentId = documentId,
    position = position,
    sourcePath = sourcePath,
    imagePath = imagePath,
    ocrText = ocrText,
    ocrEdited = ocrEdited,
    ocrWords = JsonCodec.decodeWords(ocrWordsJson),
    imageRevision = imageRevision,
    filter = enumValueOrDefault(filter, PageFilter.ORIGINAL),
    rotationDegrees = rotationDegrees,
    crop = JsonCodec.decodeCrop(cropJson),
    adjustments = JsonCodec.decodeAdjustments(adjustmentsJson),
    annotations = JsonCodec.decodeAnnotations(annotationsJson),
)

private inline fun <reified T : Enum<T>> enumValueOrDefault(value: String, fallback: T): T =
    runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)

/**
 * The key documents are sorted by name with (R95): accents and other marks folded away (é → e), case folded, and runs
 * of digits padded so numbers compare by value ("scan 0000000002" before "scan 0000000010").
 */
internal object TitleSortKey {
    private val MARKS = Regex("\\p{Mn}+")
    private val DIGITS = Regex("\\d+")

    fun of(title: String): String {
        val plain = Normalizer.normalize(title.trim(), Normalizer.Form.NFKD).replace(MARKS, "")
        return DIGITS.replace(plain.lowercase(Locale.ROOT)) { m -> m.value.trimStart('0').ifEmpty { "0" }.padStart(10, '0') }
    }
}
