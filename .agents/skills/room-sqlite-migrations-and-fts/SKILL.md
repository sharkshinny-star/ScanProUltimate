---
name: room-sqlite-migrations-and-fts
description: Audits Room database schemas, auto-migrations, manual SQL migrations, indexing, FTS4/FTS5 virtual full-text tables, WAL journal mode, transactions, foreign key constraints, and database downgrade/corruption recovery. Use when modifying Room entities, changing DAOs, creating database migrations, or optimizing search queries.
metadata:
  author: ScanPro Team
  keywords:
  - room-database
  - sqlite
  - migrations
  - fts4
  - fts5
  - full-text-search
  - database-integrity
  - schema-versioning
---

# Room, SQLite Migrations & FTS Audit Skill

This skill provides protocols for auditing Room database changes, preventing fatal startup migration crashes, and ensuring full-text search (FTS) index synchronization.

---

## 1. Schema Migration Safety (Zero-Crash App Updates)

### The Invariant
Existing users upgrading the app from Google Play must NEVER experience `IllegalStateException: A migration from X to Y was required but not found`.

### Audit Rules
- [ ] **Export Schema Validation**: Ensure `room.schemaLocation` is configured in `build.gradle.kts` and schema JSON files are committed to version control.
- [ ] **Migration Testing**: For every increment of database `version`, write an automated migration test using `MigrationTestHelper` verifying:
  1. Creating database at version `N`.
  2. Executing `migration_N_M`.
  3. Validating all existing rows, columns, and foreign keys remain intact.
- [ ] **Destructive Fallback Isolation**: `fallbackToDestructiveMigration()` must NEVER be enabled on production builds unless explicitly approved for alpha/debug builds.
- [ ] **Default Value Requirement**: Adding non-null columns in migrations must always provide a safe SQLite `DEFAULT` value (e.g. `ALTER TABLE documents ADD COLUMN is_favorite INTEGER NOT NULL DEFAULT 0`).

---

## 2. FTS4 / FTS5 Full-Text Search Synchronization

### The Invariant
The full-text search index (`doc_fts` / `ocr_fts`) must always mirror the exact content of the primary document/page tables without orphaned or missing search tokens.

### Audit Rules
- [ ] **Trigger-Based Synchronization**: If Room FTS table is external-content backed (`content_rowid`), verify SQLite triggers (`AFTER INSERT`, `AFTER UPDATE`, `AFTER DELETE`) are installed and tested:
  - `UPDATE` triggers must delete the old content row and insert the new content row.
  - `DELETE` triggers must clean up the FTS index entry immediately.
- [ ] **Unicode Mark Preservation**: Tokenizers must preserve combining diacritics and Indic matras (`\p{M}`) alongside `\p{L}` and `\p{N}`.
- [ ] **Prefix Search Hygiene**: When appending wildcard `*` to queries, escape user-provided quotes (`"`), asterisks (`*`), and boolean operators (`AND`, `OR`, `NOT`) to prevent SQLite syntax exceptions.
- [ ] **FTS Rebuild Utility**: Provide an internal maintenance/recovery method (`INSERT INTO fts_table(fts_table) VALUES('rebuild')`) executed on database version upgrades or data restoration.

---

## 3. SQLite Concurrency, Transactions & WAL Safety

### Audit Rules
- [ ] **WAL Mode**: Verify `enableWriteAheadLogging()` is active for concurrent reads while background writes occur.
- [ ] **Atomic Transactions**: Multi-table mutations (e.g. inserting a document and its 20 pages) must execute within `@Transaction` or `db.withTransaction { ... }`.
- [ ] **Thread Concurrency**: Database operations must run strictly on background dispatchers (`Dispatchers.IO`), never on the Android main thread.
- [ ] **Database Downgrade & Corruption Recovery**: In the event of catastrophic physical database corruption (e.g. disk sector corruption), catch `SQLiteDatabaseCorruptException` and provide structured recovery without hard crashing the application.
