# Review: data, backup, work, widget, core (non-UI), lock, trash, kept, library, phonepdfs, document, entry points

Read-only code review, 2026-12-19. Nothing was built, run or measured; every item below was read in the code at the
lines given. Paths are under `app/src/main/java/com/example/scanpro/` unless they start with `app/`.

Totals: 0 Blocker, 1 Major, 10 Minor.

Checked and found sound (no finding): exported components and intent handling (`MainActivity.dispatchIntent`,
`isForeignContentUri`, `ShortcutToken`, scan-mode whitelist), app lock gate and relock clock, FLAG_SECURE, notification
texts under lock, PendingIntent flags, FileProvider paths, backup and data-extraction rules, backup crypto (PBKDF2 600k,
chunked AES-GCM, nonce layout, truncation checks), zip-slip and zip-bomb guards on restore, Room migrations 1 to 6 and
the newer-database set-aside, `LibraryGuard`, recycle-bin locking and the clock-jump guard, delete ordering
(`DeletingMarker`), foreground-service start rules. Already known and not repeated: R288 (cache sweep of session
folders), redaction reversible in `.scanpro` backups (ARCHITECTURE.md:527), ML Kit network use.

## Major

### 1. Locked folders open when the settings file cannot be read (fails open, for the whole process)
- `data/SettingsStore.kt:66-68` (`preferences` turns an `IOException` into `emptyPreferences()`), `:373`
  (`lockedFolders` reads from it), `core/security/FolderLock.kt:27-35`.
- What goes wrong: on a read error the list of locked folders is emitted as empty, `loaded` becomes true and `hidden`
  becomes empty, so every locked folder's documents appear in All, Recent, search and the bin without an unlock.
  `catch` ends the flow, so it stays that way until the process restarts. The app lock next to it was written to
  fail closed (`SettingsStore.kt:120-122` emits `true`); folders were not. `UndoStore` also starts writing undo text
  for those folders (`DocumentStore.kt` `isLocked`).
- Fix: give `lockedFolders` its own `catch` that does not emit an empty set (emit nothing, or a "hide everything"
  marker as `FolderLock.ALL` does before loading), so a read error keeps folders hidden.

## Minor

### 2. Renaming a locked folder: unguarded settings write can crash, and the lock is not in place before the documents move
- `core/security/FolderLock.kt:57-65` (`rename` uses `scope.launch`, not `launchPreferenceWrite`),
  `core/di/CoroutineScopeModule.kt` (application scope has no exception handler),
  `feature/library/LibraryViewModel.kt:525-531`.
- What goes wrong: a failed DataStore write (full phone) throws `IOException` in the application scope, which closes
  the app. `renameFolder` says "the lock moves before the documents do", but `folderLock.rename` only starts the write
  and returns; `repository.renameFolder` runs at once. If the new name's lock is not written (failure or the process
  ending in between), the documents sit under the new name with no lock after the next start.
- Fix: make `rename` a suspend function that the operation awaits (new key written, then the documents, then the old
  key removed), and catch `IOException` so the rename is refused with a message instead.

### 3. Restoring an earlier file version can overwrite the current one with no safety copy
- `data/FileRecycleBin.kt:86-112` (`restore`), called from `feature/trash/TrashViewModel.kt:87-93`.
- What goes wrong: `current = runCatching { keepCopy(...) }.getOrNull()`; when the current file cannot be read (a
  provider error, a write-only grant, an empty file) `current` is null and the code still writes the old bytes over
  the file. The comment promises "a restore never loses the later edits"; in this case the later version is gone, and
  if the write then fails half-way there is nothing to put back.
- Fix: when `current` is null, do not write; return `NOT_WRITABLE` (the caller then keeps the old version as a new
  file in Made with tools).

### 4. Scheduled backup prunes by folder date, so a run made with the clock set back deletes the backup it just wrote
- `backup/ScheduledBackup.kt:178-180` (`toPrune` sorts by the date in the name and drops all but the newest three),
  `work/ScheduledBackupWorker.kt:61-64`.
- What goes wrong: with a wrong, earlier date on the phone (reset clock, time-zone mishap) the new folder sorts as the
  oldest and is deleted right after a complete run, and the status is recorded as OK. The bin has a guard for clock
  jumps (`TrashClock`); the backup has none.
- Fix: never prune the folder of the run that just finished (pass its name as `protect`, or prune only names that
  sort before it).

### 5. Read grants taken for every picked file are never released for non-PDF files
- `feature/phonepdfs/PhonePdfsScreen.kt:378` (`takePersistableUriPermission` for each file from the picker), `:390-395`
  (only PDFs go to `RecentPdfStore`, which releases beyond 12; images and Office files go to Tools or "Open with").
- What goes wrong: each picked image or Office file leaves a persisted grant for good. Android keeps a limited number
  per app (512 on Android 11+, 128 before) and drops the oldest when full: the scheduled-backup folder's grant is
  among the oldest, so after enough picks the scheduled backup stops with "folder lost", and old Recents rows die.
- Fix: take the lasting grant only for PDFs (in `RecentPdfStore.add`, which already does); for the others the
  picker's temporary grant is enough, or release it when the hand-over is done.

### 6. PDF-setting edits write a whole stale document row without the locks their siblings use
- `data/DocumentCatalog.kt:140-154` (`setPdfQuality`, `setPdfPageSize`, `setSearchablePdf` call
  `saveWithStalePdf(requireDocument(id).copy(...))`; `setPageNumbers` calls `regenerateAndSave(...)`),
  `data/DocumentStore.kt:431-441` (`db.saveDocument(final)` rewrites the row, all pages and the text index).
- What goes wrong: the document is read outside the PDF lock and the metadata lock, then written back whole. A
  checkpoint commit by `ScanTextWorker` (`DocumentImporter.kt:719-735`, every 5 pages right after a scan) that lands
  between the read and the lock is overwritten: those pages lose their recognised text, and since the worker then
  clears the pending note (`:780`) they are not read again. The window is short (the commit's own duration), so this
  is rare; it is the pattern R185 and B10 removed everywhere else.
- Fix: use `mutateDocument` (metadata-only write under `metadataLock`) plus the stale-PDF marker for the three
  settings; for page numbers do the same and let `ensurePdfNow` rebuild.

### 7. Crash reports keep the names of the user's own files in shared storage
- `core/diagnostics/AppDiagnostics.kt:42-50` (`redactPaths`), used by `core/crash/CrashReporter.kt:66`.
- What goes wrong: only the app's folders, `exports/` names and `content://` links are removed. An exception message
  for a phone file ("/storage/emulated/0/Download/Passport Jane Doe.pdf: open failed") stays in the report the user
  is later offered to share. Also `CrashReportFiles.write` stores the raw trace when redaction itself throws
  (`CrashReporter.kt:76`).
- Fix: also replace `/storage/...` and `/sdcard/...` paths up to the end of the name with `<file>`; on a redaction
  failure store the exception class names only.

### 8. Text of permanently deleted documents stays in the database copies
- `data/LibraryGuard.kt:118-136` (`copyIfDue` keeps three dated copies of the whole database, page text included),
  `:55-66` (`.corrupt-<time>` files are never removed), `data/DocumentDatabase.kt:581-584` (`.restored-v*` and
  `.declined-v*` are never removed).
- What goes wrong: "Delete permanently" and emptying the bin remove the record and files, but the document's title,
  tags and recognised text remain readable in the copies until three later copies have replaced them (three or more
  days of use; longer if the app is not opened), and for good in any set-aside file. Undo history is cleared on
  purpose for the same reason (`DocumentTrash.kt:31-33`), so this is a gap in the same promise.
- Fix: after a permanent delete, make the next copy at once and drop older ones (or delete the row from the copies);
  give set-aside files an age limit or a Settings row to remove them.

### 9. Provider calls on the main thread for files sent by another app
- `MainActivity.kt:524-527` (`typeOf` calls `contentResolver.getType`), used at `:563`, `:584-590` (once per shared
  file when the sender gives no usable type, up to `MAX_SHARED_IMPORTS`) and `:600`.
- What goes wrong: `getType` is a binder call into the sending app's provider, made in `onCreate`/`onNewIntent`. A
  slow, starting or hostile provider holds the main thread; several such calls in a row can end in "ScanPro isn't
  responding" at launch.
- Fix: resolve the types on `Dispatchers.IO` (the ViewModel already queues the import) and dispatch when done.

### 10. Document and page records hold absolute paths, while device-to-device transfer is allowed
- `data/DocumentDatabase.kt:789`, `:842-847` (`pdfPath`, `sourcePath`, `imagePath` stored as given, which are
  `absolutePath` values: `DocumentStore.kt:137`, `:392-393`), `app/src/main/res/xml/data_extraction_rules.xml:13-20`.
- What goes wrong: a transfer carries the database and the files to the new phone. If the app's data folder differs
  there (a secondary user or work profile, `/data/user/10/...`; adopted storage), every record points at files that
  are not at that path: documents open empty, and "Recover documents" skips them because the records exist.
- Fix: store paths relative to `filesDir/documents`, or rebase on load when the stored prefix is not this install's
  `filesDir`.

### 11. An earlier version with an unreadable date is purged at once
- `data/FileRecycleBin.kt:164-169` (`readEntry`: `at` missing or unparsable becomes 0), `:132-135` (`purgeExpired`
  deletes entries with `trashedAt < cutoff`).
- What goes wrong: a `.properties` file damaged by a crash or a full disk (name and uri present, date lost) makes its
  entry look older than any retention, so the next purge deletes a version the user was told is kept 30 days.
- Fix: for a missing date use the data file's `lastModified()` instead of 0.
