# R1 Stability and data safety (read-only review, commit befe8602, 2026-12-17)

Method: code reading only (no build, no device). Paths are under `app/src/main/java/com/example/scanpro/`.
Nothing here is measured; every "should" is unverified until a device check. None of the items below is already open in
AUDIT_FINDINGS.md / REMAINING_WORK.md (grepped for SQLiteFull, orphan, MAX_UNFINISHED, giveUpPending, "gave up").

## What is already solid (do not re-audit)
- Room: schemas 1..6 exported, 1->2 and 2->3 auto, 3->4, 4->5, 5->6 manual; **no fallbackToDestructiveMigration**;
  `MigrationChainTest` rebuilds every released schema. A newer DB opened by an older build is moved aside, never dropped
  (`DocumentDatabase.kt:359`). Corruption never deletes the file (`SafeOpenHelperFactory`), daily copies + `LibraryGuard`.
- Atomic writes everywhere that matters: page JPEG (`ImageProcessor.kt:1307`, tmp + rename), PDF (`DocumentStore.writePdf`,
  `.partial` + rename, stale marker written before the DB row), PdfExporter (`.part` + rename), DB copy, backup package.
- Backup format: PBKDF2 600k, chunked AES-GCM with final-chunk flag (truncation fails), wrong password vs damaged file
  distinguished, 2 GB cap, zip-slip guard, ENOSPC mapped, temp dirs wiped on every path.
- Delete order is record first, files second (`DocumentStore.kt:453`); trash purge guards against a clock jump.
- ImportScanWorker: request file for >10 KB input, done-marker against double import, 2 automatic retries, "Unsaved scans"
  fallback with reason; ScanTextWorker: note file survives process death, resumes at app start, never marks doc failed.
- Android 15 `onTimeout` handled in `OperationForegroundService`; FGS start refusals wrapped in runCatching.
- App lock: removing the screen lock switches app lock off instead of locking the owner out. Locked folders are only a
  privacy screen (documented), so there is no key that can be lost.
- Tests that exist: MigrationChainTest, LibraryGuardTest, LibraryRecoveryTest, MovedAsideLibraryTest, ImportLowStorageTest,
  PdfExportStorageTest, ScanTextAfterSaveTest (11 cases), ScanTextResumeTest, CacheCleanerTest, KeptScanStoreTest,
  ImportScanRetryTest, ImportDoneMarkerTest, BackupAllTest, ScheduledBackupTest, ChunkedAeadFuzzTest,
  EncryptedDocumentPackageTest, BackupFixtureTest, ImagingMemoryCeilingTest, DeviceMemoryTest, OutOfSpaceTest.
- **Untested:** no `TestListenableWorkerBuilder` anywhere: `doWork()` of ImportScanWorker, ScanTextWorker (retry/give-up
  counting), ScheduledBackupWorker and CleanupWorker has no test; no test for the SQLite disk-full exception; no test for
  orphan folders; camera low-storage path is "not unit-tested" by its own comment (`CaptureAssist.kt:203`).

## Findings, ranked

### S1  P0  Unsaved-scan cap silently deletes the user's oldest never-saved photos
- `work/CacheCleaner.kt:70` `unfinished.sortedByDescending{lastModified}.drop(MAX_UNFINISHED_SESSIONS).forEach{deleteRecursively()}`.
  Runs at every cold start (`ScanProApplication.kt:83`, `CacheCleaner.purge`), on the first camera open per process
  (`CameraScannerScreen.kt:1721`) and daily (`CleanupWorker`).
- Scenario: the camera or review is killed 11 times (OEM killer, crash, user swipes the app away mid-review). The 11th
  start of the app deletes the oldest session's photos. They exist nowhere else. The UI promises the opposite:
  `strings_kept_scans.xml` "Their photos are kept for 30 days" and each row says "Kept until <date>" (`KeptScansScreen.kt:219`).
  `KeptScans.kt:50` also says nothing deletes photos except discard and the 30-day expiry.
- Test: `CacheCleanerTest.kt:161` asserts the deletion, so it is deliberate (problem 8) but contradicts the copy.
- Fix: (a) never delete at the cap: instead stop adding, or keep the cap only for sessions older than 24 h and show a
  notice "oldest unsaved scan removed" first; (b) at minimum tell the user (intro line says "up to 10") and move the
  oldest into a dated note before deletion; (c) raise the cap and size-limit by bytes (500 MB) not count. Effort S.

### S2  P1  One unreadable photo makes the whole scan unsaveable (stuck in Unsaved scans)
- `imaging/ImageProcessor.kt:215,256` throws `err_could_not_decode_image`; `data/DocumentImporter.kt` `createDocument`
  has one try/catch around the whole page loop and `folder.deleteRecursively()` on any error, so 1 bad page of 40 fails all 40.
  `KeptScanStore.retryInput` only drops photos that are missing, not undecodable ones, so Retry fails identically forever.
- Scenarios: zero-byte or truncated JPEG after a crash mid-capture, HEIC/unsupported or cloud-only gallery file, a 48 MP file
  that OOMs even at the half-size retry. The only exits are "Share photos" or "Discard".
- Test: none for a bad photo in a batch (`ImportScanPipelineTest` has none).
- Fix: in the loop catch a per-page decode failure, skip it, record the skipped names, finish the document with the rest and
  show "1 page could not be read" (keep the bad file in the session until the user discards). Effort M.

### S3  P2  Gallery and "Add pages from gallery" imports are not durable
- `AppViewModel.kt:460` `importImages` runs in `operations.enqueue` (in-process, not WorkManager, no session staging),
  with `deferText=false`: up to 100 photos are rendered and OCR-read one by one before the document exists.
- Scenario: 80-photo gallery import on a 3 GB phone, process killed at photo 70 (Xiaomi/Oppo/Vivo kill under memory
  pressure). Nothing is saved, an orphan folder with `.importing` remains (see S5), the Photo Picker URI grants die with the
  process so it cannot even resume. Originals are still in the gallery, so no loss, but it is minutes of work and no message.
  The Google scanner path already stages into a session and uses ImportScanWorker (`work/GoogleScanStaging.kt`): the
  gallery path should do the same (gets retry, Unsaved scans, foreground service, deferred OCR).
- Fix: copy picked URIs into a `scanner session` folder at pick time, enqueue ImportScanWorker with `deferText=true`. Effort M.

### S4  P2  Deferred OCR gives up after about 2 minutes when the model is not ready or Play services is missing
- `work/ScanTextWorker.kt:49` retries 4 times with 20 s linear backoff (20+40+60 s), then `giveUpPendingText` clears the note.
  `imaging/OcrEngine.kt:70-74` throws "model still downloading" immediately (`waitForDownload=false`) and
  `requirePlayServices()` throws at once without Play services; both count as ordinary failures.
- Scenario: first install on a slow or offline connection (Latin model is fetched by Play services after install), or a
  default script such as Devanagari/Chinese whose model downloads on first use: every scan in the first minutes is saved with
  no text, name stays "Scan <date>", never searchable, no notice. Phones without Play services burn 4 attempts per scan for nothing.
- Test: `ScanTextAfterSaveTest.givingUpKeepsTheDocument...` covers give-up but not "model downloading"; worker `doWork` untested.
- Fix: distinguish "model downloading" (retry with a network constraint and a long backoff, do not count) from real
  failures; no Play services: stop at once, no retry; when giving up leave a visible "Text not read, tap to retry" state or
  re-enqueue on next app start for docs with blank OCR and `ocr` never attempted. Effort S-M.

### S5  P2  Orphan document folders are never swept (storage leak, and a deleted document can resurrect)
- Nothing outside Settings > Recover (`SettingsViewModel.kt:119`) looks at `documents/<id>` folders with no DB row. Sources:
  (a) a kill during `createDocument`/`importPdf`/restore (marker `.importing`, `LibraryRecovery.kt:21`); WorkManager then
  retries and creates a second, complete document, so the first folder (up to hundreds of MB) stays forever;
  (b) `deleteDocumentFilesAndRecord` (`DocumentStore.kt:453`) deletes the row then the folder: a kill between leaves the
  "permanently deleted" scan on disk, and Recover later brings it back as a new document (privacy).
- Test: only the recovery side (`LibraryRecoveryTest`).
- Fix: in `CleanupWorker` delete folders that have `.importing`, no DB row and are older than 24 h; for case (b) write a
  `.deleting` marker before the row delete and sweep those. Do NOT sweep unmarked orphans (they are the safety net after a
  library reset). Effort S.

### S6  P2  A full disk during a database write is not recognised as "no space"
- `core/text/OutOfSpace.kt:10` matches only "ENOSPC" / "No space left on device". Android's `SQLiteFullException` says
  "database or disk is full (code 13 SQLITE_FULL)" and `SQLiteDiskIOException` "disk I/O error"; neither matches.
- Effects: `ImportScanWorker.retriesAutomatically` (`:217`) retries a full phone twice (wasted, 10 s and 20 s, with a
  misleading "retrying" snackbar), then shows the raw English SQLite text in "Could not save scan: ...". Same for edits,
  backups and tools that use `outOfSpaceMessageRes`. The DB commit is the last step of a save, so a nearly full phone
  that passes the file copies fails exactly here.
- Test: none (`OutOfSpaceTest` has no SQLite case).
- Fix: add `it is SQLiteFullException` (and `SQLiteDiskIOException` whose message contains "IOERR_WRITE"/"3850") to
  `isOutOfSpace`. Effort S.

### S7  P2  Scheduled backup failures are silent
- `work/ScheduledBackupWorker.kt:78` records FAILED / FOLDER_LOST / PASSWORD_LOST / PARTIAL in prefs only; the only
  notification is the 30-day `backupDue` reminder (`CleanupWorker`), driven by `lastBackupAt`, so a user whose weekly
  scheduled backup fails every time is told only after 30 days.
- Likely real-world triggers: SD card or cloud folder revoked, device-transfer to a new phone (shared prefs move, the
  Keystore key does not: `data_extraction_rules.xml`; `KeystoreSecretBox.open` returns null so PASSWORD_LOST and the folder
  grant is also gone), storage-low constraint (`ScheduledBackup.kt:197` `setRequiresStorageNotLow`) never satisfied on a
  nearly full phone so the job never runs and no status changes at all.
- Also no read-back check of a written package (a SAF provider that reports success but truncates, e.g. a cloud provider,
  gets the 3 older good folders pruned after 3 such runs; `shouldPrune` only checks counts).
- Fix: `taskFailed` notification on FAILED/FOLDER_LOST/PASSWORD_LOST (channel exists); show "last backup N days ago" in red
  past 2x the period; verify size of the written document before counting it. Effort S (notice) + S (verify).

### S8  P3  Leftovers from killed writes inside document folders are never swept
- `.<name>.<uuid>.part` and `.pdf_jpeg_<uuid>/` (`PdfExporter.kt` export), `document.pdf.partial` / `.staged`,
  `*.jpg.tmp_<uuid>` are created inside `documents/<id>/`; their `finally` cleanup does not run on a kill. `CacheCleaner`
  only scans the cache, and its `pdf_jpeg_` prefix does not match the dot-prefixed name used in the exporter. A 100-page PDF
  `.part` is 50-150 MB. They go only when the document is deleted.
- Fix: at `finishScanText`/`ensurePdfNow` start and in CleanupWorker, delete files in each doc folder matching those patterns
  older than 1 h. Effort S.

### S9  P3  PDF import reports every unlock error as "wrong password"
- `DocumentImporter.kt:188` `catch (error: Exception) { throw PdfPasswordRequiredException(wrongPassword = true) }`: a full
  disk, a corrupt PDF or an unsupported encryption (AES-256 R6 with PDFBox 2.x port) is shown as a wrong password, so the
  user retypes a correct password forever. Fix: only treat `InvalidPasswordException` as wrong; map the rest via
  `outOfSpaceMessageRes` or "could not open". Effort S.

### S10  P3  Camera keeps retrying a failed shot on a full disk
- `CameraScannerScreen.kt:1305-1315` on `ERROR_FILE_IO` shows a status and calls `analyzer.rearm()`; with auto-capture on the
  next stable frame fires the shutter again: repeated shutter sound and the same error. No free-space check before a
  session (`StorageSpace` is used only by exporter/importer/store). Fix: below ~50 MB free, show a banner once and disable
  auto-capture; do not rearm on FILE_IO. Effort S.

### Smaller items (P3 unless stated)
- S11 Restore of a `.scanpro` has no free-space pre-check (`EncryptedDocumentPackage.import` copies the package to cache, extracts
  it (cap 2 GB each), then copies pages again and rebuilds the PDF: peak about 4 to 5x the package). ENOSPC is handled and cleaned up,
  but only after minutes of work. Add `StorageSpace.requireFree(cacheDir, 3 * size)` first. S.
- S12 Restoring the same backup twice creates duplicates: every restore uses a fresh UUID (`DocumentImporter.kt:172`), the
  manifest has no document id/hash. Add an "already in library (same title, pages, created)" prompt. M.
- S13 `MainActivity.kt:753` `authenticate()` else-branch (HW_UNAVAILABLE, UNSUPPORTED, SECURITY_UPDATE_REQUIRED) shows a message
  and returns: with app lock on there is no way in until the condition clears. Offer "turn off app lock after device PIN" or retry
  button on the lock screen. S.
- S14 `TrashClock.jumpedAhead` cannot compare across a reboot (own doc comment), so a phone clock set a year ahead then rebooted
  empties the recycle bin. Mitigate with a minimum of 1 purge per day and a "trash emptied N documents" notice; or require the
  clock to be monotonic vs the newest `updatedAt` in the library. S.
- S15 Edit re-render replaces the page JPEG before the DB commit (`DocumentStore.renderAndOcr` then `commitPages`): a kill in
  between leaves the image edited but the record and PDF old (no stale marker yet). The next edit repairs it; not data loss. Write
  the stale marker before the render. S.
- S16 Review-screen edits (crop, filter, sliders) are lost on process death; the photos survive (listed "Not finished"), the
  edits do not. Persist the per-page state to the session folder as the request file already does for hand-over. M.
- S17 DB downgrade from a WAL-only newer version: `databaseVersion()` reads the main-file header only
  (`DocumentDatabase.kt:~450`), the real `user_version` may still be in the `-wal`; Room then throws the missing-downgrade
  IllegalStateException on every start (crash loop, data intact). Checkpoint before reading, or read via `PRAGMA user_version`. S.
- S18 `PickMultipleVisualMedia(MAX_IMPORT_IMAGES = 100)` throws IllegalArgumentException if the device's
  `MediaStore.getPickImagesMaxLimit()` is below 100; `launchOrExplain` catches only ActivityNotFoundException. Unverified on
  OEM builds; clamp with the system limit. S.
- S19 OEM killers: nothing in the app detects a kill or tells the user to allow auto-start/unrestricted battery. Cheap local
  hint: on API 30+ read `ActivityManager.getHistoricalProcessExitReasons` at start; after 2 `REASON_LOW_MEMORY`/`REASON_OTHER`
  kills while a scan or import was pending, show a one-time tip (no telemetry). S-M.
- S20 ScanTextWorker's PDF rewrite: `runCatching { store.ensurePdfNow }` (`DocumentImporter.kt:511`) swallows failures and the
  note is then cleared. Safe (stale marker keeps the old PDF, rebuilt on share), but a failed rebuild on a full disk surfaces only
  when the user shares. Fine to leave; add a test that the stale marker survives.

## Top 10 by severity then effort
S1 (P0, S), S2 (P1, M), S6 (P2, S), S5 (P2, S), S4 (P2, S-M), S7 (P2, S), S3 (P2, M), S9 (P3, S), S8 (P3, S), S10 (P3, S).

## Suggested tests to add (JVM, no device)
1. `CacheCleanerTest`: 11 never-saved sessions keep all photos (after S1 fix) or notice is raised.
2. `ImportScanPipelineTest`: batch with one zero-byte JPEG saves the other pages and reports one skipped.
3. `OutOfSpaceTest`: `SQLiteFullException("database or disk is full (code 13 SQLITE_FULL)")` is out-of-space.
4. `TestListenableWorkerBuilder` for ScanTextWorker: model-downloading error is retried without consuming an attempt;
   no-Play-services stops at once.
5. Orphan sweep: folder with `.importing` and no row older than 24 h is removed; unmarked orphan is kept.
