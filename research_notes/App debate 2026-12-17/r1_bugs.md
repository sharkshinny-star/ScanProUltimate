# Round 1: bugs and correctness (read-only review at `befe8602`)

Scope: the after-scan commits since `7a67b076` (deferred OCR `ScanTextWorker`, Unsaved-scan drafts, quit dialog with
Undo, Google AI Scanner full mode and Add/Retake via Google, review default Always), the filter fidelity commit
(`66779fb5`), and the slim Scan saved sheet. Found by reading the code only: nothing was built, run or checked on a phone.
Line numbers are at `befe8602`. None of these is in the Open table of `AUDIT_FINDINGS.md`.

Severity: P0 data loss/crash, P1 wrong result, P2 degraded, P3 minor.

## B1 (P1, verified): Google AI Scanner pages are still cleaned twice on the default path

- `AppViewModel.kt:436-437` gives Google pages `GOOGLE_PAGE_FILTER` (Original) and Enhance off, but only in
  `importScan`, which is reached only when "Check pages before saving" is **Never** (`receiveGoogleScan`, `:412-421`,
  `googleScanOpensReview` = `mode != NEVER`, `:590`).
- With **Always** (the default since `66ab9b52`, `Models.kt:29`) and **If needed**, the pages go to the camera's review
  (`CameraScannerScreen.kt:714-719`): only `quads` are set for them, never `filters` or `adjustments`. `saveReviewed`
  (`:871-872`) then uses `filters[it] ?: sessionFilter ?: defaultFilter ?: scanMode.defaultFilter` and
  `adjustments[..] ?: newPageAdjustments` (`:379`, Enhance from settings), and the review shows the same default filter
  (`:1853`). So FULL-mode pages, already cleaned by Google, get the app's default filter and Enhance on top: the
  "cleaned twice" result the commit says it removed. The Google Append/Retake handler (`:737-763`) has the same gap.
- Fix: when `googlePageKeys` are added, also set `filters[key] = GOOGLE_PAGE_FILTER` and
  `adjustments[key] = newPageAdjustments.copy(enhance = false)`; add a test over the review path.

## B2 (P1, verified): after Done, the camera's session claim is never released, so a failed save is hidden from Unsaved scans

- `CameraScannerScreen.kt:527-530` claims the session as `SCREEN`; the only releases are in the dispose block
  (`:1686-1693`), for Discard-with-Undo or when `shouldDeleteCaptureSession` is true. After Done, `scanState.completed`
  is true (`:976`), so neither branch runs and the `SCREEN` claim stays for the life of the process
  (no other release: `grep ScanSessionClaims.release`). The comment at `:524-526` says the hand-over should take over
  "once the scan is done"; it never does.
- `KeptScanStore.scans` and `collect` drop held sessions (`work/KeptScans.kt:59-66`, `:95`), and `retry` looks the scan up
  with the held set (`:72`) and returns silently when not found.
- Scenario: scan, Done, the save fails for good (phone full, OOM after the two retries) → `ImportScanWorker.kt:146-156`
  writes the failure, posts a notification that opens **Unsaved scans** (`ACTION_OPEN_KEPT_SCANS`) and a snackbar with
  Retry. Tapping the notification shows a list without this scan; once the snackbar is gone there is no way to retry it
  until the process dies. Same after Continue and after Google pages that went through the review. The doc
  (`docs/AFTER_SCAN_JOURNEY.md` §2.3) promises the scan under Unsaved scans.
- Fix: release `SCREEN` in `saveReviewed` right after `onComplete` (the hand-over has claimed `HAND_OVER` by then), or in
  the dispose block when `completed`.

## B3 (P2, verified): a resumed scan (Undo after Discard, Continue, Save now) has its pages in the wrong order

- Resumed pages come from `sessionPhotos` (`scanner/ScanSession.kt`, sorted by `lastModified`), used at
  `CameraScannerScreen.kt:511-512` and `KeptScans.kt:185`/`retryInput`.
- Rotate in the review rewrites the photo's EXIF with `ExifInterface.saveAttributes()` (`ScanReviewScreen.kt:488-490`,
  `:514`), which rewrites the file and so moves its mtime to "now"; Retake writes a new `raw_*.jpg` and deletes the old
  (`CameraScannerScreen.kt:1200-1206`); a reorder in the review lives only in the in-memory list.
- Scenario: 3 pages, rotate page 1, Back, Discard, Undo → pages come back as 2, 3, 1. Same for a retaken page, and any
  reorder is lost. Same order for Save now of a "Not finished" scan after the app was killed.
- Fix: write the page order (and per-page state, see B4) to a small file in the session folder on every change, and
  read it on resume; fall back to mtime only without it.

## B4 (P2, verified): resuming a scan drops every review edit, and Save now of a not-finished scan saves uncropped photos

- `discardScanWithUndo` (`AppViewModel.kt:212-233`) and `cameraResume` carry only the session id; nothing of the
  review (mode, outlines, filters, adjustments, name, folder, ID composite, book halves) is on disk for a never-saved
  session. The KDoc promises "Undo opens the scan again where it was".
- Save now (`KeptScans.kt:120-142`, no request file) saves every photo in **Document** mode with empty crops;
  `importImages` passes `detectCrops = false` (`DocumentImporter.kt:109`, `:391`), so each page is the whole photo, desk
  and all. The KDoc of `retryInput` says "for the importer to outline itself", which is not what happens.
- Fix: same session state file as B3; for Save now without it, import with `detectCrops = true`.

## B5 (P2, verified): an ID card (both sides) that is resumed comes back as three pages

- `finishScan` composes front and back into `id_<uuid>.jpg` (`CameraScannerScreen.kt:1077-1097`) and only clears the
  list; the two side photos stay in the session folder.
- Undo after Discard, Continue, or Save now therefore lists front, back and the composed card (3 pages, B3 order, mode
  Document). Fix: move the sides into a sub-folder (as `BookSpreadStore` does for spreads) or delete them once composed.

## B6 (P2, plausible): long scans may never get their text; every attempt restarts from page 1

- `ScanTextWorker` (`work/ScanTextWorker.kt`) runs without `setForeground`, so it is subject to the 10-minute job limit
  and to being stopped in the background. `finishScanText` (`DocumentImporter.kt:461-516`) commits nothing until every
  page is read, so a stop loses all pages read so far; the next attempt starts again, and after `MAX_ATTEMPTS` (4) the
  note is removed (`giveUpPendingText`) with no message. Before `0d5112c9` the text was read inside the foreground
  `ImportScanWorker`.
- Scenario: 80-100 pages in Devanagari on a slow phone, or the user leaves the app on a phone with aggressive battery
  rules. Result: no searchable text, no text layer, date name kept.
- Fix: commit in batches (e.g. every 10 pages; `commitPages` already merges safely) and call `setForeground` as
  `ImportScanWorker` does; say "Text could not be read; Run OCR again" when giving up.

## B7 (P2, verified by design): Share as PDF in the first seconds sends a PDF without a text layer; the PDF is built twice

- The sheet appears as soon as the image-only PDF exists; `PrimaryShare` is enabled whatever `readingText` says
  (`ScanSavedSheet.kt:270`), and the snackbar's Share as PDF (`shareSavedScan`) also takes the current PDF. Share is the
  most common next tap, so many shared scans now lack searchable text, which they had before `0d5112c9`.
- Then `finishScanText` marks the PDF stale and `ensurePdfNow` (`:503`) rebuilds the whole PDF under `pdfLock`: every page
  is decoded twice per scan, and a Share tapped during that rebuild waits for it.
- Options: show "Reading text…" on the button and wait (with a "Share without text" choice), or add the text layer to the
  existing PDF instead of rebuilding it.

## B8 (P3, verified): "Save n pages" in the quit dialog skips the ID-card composition

- The quit dialog's Save calls `saveReviewed()` directly (`CameraScannerScreen.kt:1779`). Composition of the two sides
  and the wait for pending ID crop jobs (R102) happen only in `finishScan` (`:1073-1111`). With both sides shot and Back
  pressed before Done, the card is saved as two separate pages, each maybe uncropped.
- Fix: route the dialog's Save through `finishScan()`.

## B9 (P3, plausible): the Discard Undo window is cut short by any other message, and is lost if the app closes

- `ScanProApp.kt:156-175`: a newer message runs the old one's `onDismiss`, which deletes the discarded pages
  (`AppViewModel.kt:224-229`). A background save finishing ("Scan saved · Share as PDF") or the Google cancel message
  within 8 s deletes them with no Undo.
- Back out of the app within 8 s: the effect is cancelled while the message is still current, so `onDismiss` never runs
  and the `UNDO` claim stays until the process dies; after a restart the discarded scan shows under Unsaved scans as "Not
  finished" (intended by the KDoc, but surprising after an explicit Discard).

## B10 (P3, plausible): a rename or favourite made just as the text is saved can be lost

- `commitPages` writes the whole document row under `pdfLock` (`DocumentStore.kt:274-305`); `mutateDocument` writes
  metadata under the separate `metadataLock` (`:307-313`). If a rename from the Scan saved sheet lands between
  `requireDocument` and `db.saveDocument` in the worker's commit, the old title is written back (or the worker's new
  name is overwritten by a stale metadata write). The window is milliseconds, but the deferred text now commits
  automatically at the moment the user is most likely to rename (sheet open). Fix: take `metadataLock` in `commitPages`
  as well, or re-read the title inside the lock.

## Also seen (lower value)

- `MatFilters.neutralisePaper` (Grey after a flattened Enhance) applies `top / tint[c]` with no upper bound (tint is
  floored at 1). Unlike `paperStats.gains`, which is limited to `CAST_MIN..CAST_MAX_SATURATION`, a vivid paper or a page
  that is mostly a coloured picture gets gains of 5-10x on one channel, which flattens the ink contrast in the grey result.
  Suggest the same saturation window. P3, plausible.
- `CacheCleaner.sweepSessions` deletes never-saved scans beyond 10 without a word (`MAX_UNFINISHED_SESSIONS`). Better
  than the one day before, but it is still a silent deletion of the user's photos; a notice in Unsaved scans would match
  the hard rule. P3.
- `readingText` is true only while the worker runs, not while it is queued or waiting 20 s to retry, so the sheet can
  say nothing while text is still pending. P3.
