# Round 2: verified findings, merged and ranked (2026-12-17, HEAD `2f6ba909`)

Read-only check of the six round-1 notes against the code at `2f6ba909`. Nothing was built, run or seen on a phone. Line
numbers are at `2f6ba909`. The review screen is being rebuilt by another helper, so review-layout items are marked
"in progress" and not ranked here.

## In short (for the owner)

- Of 92 round-1 points: **55 confirmed, 12 partly right, 6 already fixed, 1 wrong, 18 that need a phone or your decision.**
- **What matters most and can be fixed without asking you:**
  1. Compress makes scans from other apps blurry, even on "High Quality".
  2. If a save fails after Done, the scan is missing from "Unsaved scans" until the app restarts.
  3. On a new install, text reading can give up quietly after about 2 minutes while the language pack downloads.
  4. A scan you bring back (Undo or Continue) can come back with its pages in the wrong order, the two ID card sides
     as extra pages, or (with Save now) uncropped photos.
  5. A full phone is not recognised as "phone full" at the last step of a save.
  6. Redact (text) quietly drops stamps, highlights and filled-in form values on the pages it changes.
  7. The app deletes the oldest unsaved scan once there are more than 10. It does this silently, but the screen
     promises to keep them for 30 days.
- **14 questions for you** are listed in the table under "OWNER DECISION". The biggest: should Share wait a few seconds
  so the PDF has searchable text, and should the 1.6 s launch animation play on every start?
- Speed points (save time, camera smoothness, battery) are code readings only. They need numbers from your phone before
  anyone changes them.

## Ranked list

Rank = user impact × how likely it happens, then effort. "Review files" = touches `ScanReviewScreen.kt` or
`CameraScannerScreen.kt`, which the review helper is editing (merge after it lands).

| # | Item | Source | Tag | Effort | Review files |
|---|------|--------|-----|--------|--------------|
| 1 | Compress turns text-less scans into 65-122 dpi pictures, even at High | tools 4 | FIX NOW | M | no |
| 2 | After Done, the camera never lets go of the scan: a failed save is hidden from Unsaved scans | bugs B2 | FIX NOW | S | yes (dispose block) |
| 3 | Text reading after save: gives up silently, "model downloading" and no-Play-services count as failures, a stop loses all pages read | bugs B6 + stability S4 + bugs "readingText" | FIX NOW | S-M | no |
| 4 | Resumed scan: pages in the wrong order (mtime after rotate/retake) | bugs B3 | FIX NOW | S-M | yes (small, camera part) |
| 5 | Phone full during the database write is not "no space" (retries, raw English SQLite text) | stability S6 | FIX NOW | S | no |
| 6 | Redact (text) drops annotations and form values on matched pages | tools 6 | FIX NOW | S | no |
| 7 | More than 10 never-saved scans: oldest deleted silently (copy promises 30 days) | stability S1 (+ bugs "also seen") | FIX NOW (hard rule) | S | no |
| 8 | Resumed ID card (both sides) comes back as three pages | bugs B5 | FIX NOW | S | yes (finishScan) |
| 9 | Save now of a never-saved scan saves whole photos (no crop detection) | bugs B4 (part) | FIX NOW | S | no |
| 10 | OCR script pickers in the document and tools say nothing about Tamil/Telugu/Kannada/Malayalam | tools 2, UX 16 (Settings part fixed in `dd2975f5`) | FIX NOW | S | no |
| 11 | Translate: six targets with fixed English labels; document-screen errors all "failed" | tools 8 | FIX NOW | S | no |
| 12 | PDF to Word: no complex-script size/font, English placeholder inside the file | tools 7 | FIX NOW | S | no |
| 13 | PDF import: every unlock error shown as "wrong password" | stability S9 | FIX NOW | S | no |
| 14 | Scheduled backup failures are silent until the 30-day reminder | stability S7 | FIX NOW | S | no |
| 15 | Camera on a full phone: auto-capture fires again and again with the same error | stability S10 | FIX NOW | S | yes (capture part) |
| 16 | Greyscale / Invert drop the text layer and halve resolution; single-tool hint does not say so | tools 5 | FIX NOW (hint S; keep text M) | S/M | no |
| 17 | One unreadable photo makes the whole scan unsaveable, forever | stability S2 | FIX NOW | M | no |
| 18 | Legacy Indian-font PDFs read as gibberish, OCR skipped | tools 1 | FIX NOW | M | no |
| 19 | Forms filled in an Indian script look empty in most viewers; Flatten refused | tools 3 | FIX NOW | M | no |
| 20 | Quit dialog's Save skips the ID card composition | bugs B8 | FIX NOW | S | yes (quit dialog) |
| 21 | Rename / favourite / bin made while text commits can be undone | bugs B10 | FIX NOW | S-M | no |
| 22 | Error messages without a next step | UX 7 | FIX NOW | S-M | no |
| 23 | Permanently deleted scan can come back via Recover after a kill mid-delete | stability S5 (b) | FIX NOW | S | no |
| 24 | Temp leftovers from killed writes never swept from document folders | stability S8 | FIX NOW | S | no |
| 25 | Compress to a custom size: raster path does not flatten forms/annotations | tools 10 | FIX NOW | S | no |
| 26 | Merge/Split/Extract drop Title/Author/Subject | tools 12 | FIX NOW | S | no |
| 27 | Restore of a backup has no free-space check up front | stability S11 | FIX NOW | S | no |
| 28 | `AuroraBackground` runs its infinite animation even when not animated | perf X4 | FIX NOW | S | no |
| 29 | Split/Extract may copy shared resources into every part | tools 9 | FIX NOW (test first) | S-M | no |
| 30 | Redaction read-back skips non-ASCII terms | tools 13 | FIX NOW | S | no |
| 31 | "Page N of M" page numbers are English only | tools 11 | FIX NOW | M | no |
| 32 | Edit re-render replaces the JPEG before the stale marker | stability S15 | FIX NOW | S | no |
| 33 | Start-up PDF catch-up runs straight after the first refresh | perf X2 | FIX NOW | S | no |
| 34 | `SplitCompat.install` on sideload builds | perf X5 | FIX NOW | S | no |
| 35 | Gallery import is in-process (not resumable after a kill), OCR not deferred | stability S3 | FIX NOW (later) | M | no |
| 36 | Discard's Undo window cut short by any newer message | bugs B9 | FIX NOW (later) | S-M | no |
| O1 | Share during the first seconds sends a PDF without text; PDF built twice | bugs B7 | OWNER DECISION | M | no |
| O2 | Launch animation: about 1.65 s, taps blocked, every cold start | perf 1 | OWNER DECISION | S | no |
| O3 | Library health check and daily copy before Home shows | perf 2 (design note exists) | OWNER DECISION + DEVICE CHECK | M | no |
| O4 | Enhance's linear ink stretch doubles paper grain; Magic Colour ≈ Auto with Enhance on | quality 1, 3 | OWNER DECISION (A/B) | S-M | no |
| O5 | Page finder misses on your own photos; folds; full-size test photos | quality 2, 4, 8 | OWNER DECISION | L | no |
| O6 | Compact Home once there are documents | UX 1 | OWNER DECISION | M | no |
| O7 | First run: camera-only ask, one Skip (vs restoring welcome pages, R193) | UX 2 | OWNER DECISION | S-M | no |
| O8 | One-time backup card + amber stale Backup row | UX 4 | OWNER DECISION | S-M | no |
| O9 | Document page opens on a large page, title tap to rename | UX 6 | OWNER DECISION | M-L | no |
| O10 | App lock "Lock after" choice | UX 8 | OWNER DECISION | S | no |
| O11 | Haptic tick on capture | UX 10 | OWNER DECISION | S | yes |
| O12 | Tools: Most used tiles repeated in their groups | UX 11 | OWNER DECISION | S | no |
| O13 | Suggested folder at save, rename "Insights", date headers in Files | UX 3 | OWNER DECISION | M | no |
| O14 | Whole app pinned to the highest refresh rate | perf 7 (F488 chose it) | OWNER DECISION + DEVICE CHECK | S | no |
| O15 | Half-finished import folders kept for ever (they feed Settings > Recover) | stability S5 (a) | OWNER DECISION | S | no |
| O16 | Tamil/Telugu/Kannada/Malayalam OCR via a downloadable engine (new dependency) | tools 2 (L), R155 | OWNER DECISION | L | no |
| D1 | Save is page by page at full size (10 pages ≈ 10-20 s, inferred) | perf 3 | DEVICE CHECK | - | - |
| D2 | Baseline profile is whole-package wildcards; no measured profile | perf 4, R167 | DEVICE CHECK | S-M | - |
| D3 | Sharpness check holds the next shot | perf 5 | DEVICE CHECK | S-M | yes |
| D4 | Post-shot inspections compete with the live analyser | perf 6 | DEVICE CHECK | S-M | yes |
| D5 | Live detector has no frame-rate cap | perf 8 | DEVICE CHECK | S | - |
| D6 | TextureView preview, viewer 1.5× render, `largeHeap`, `documents` table has no index | perf X3, X6, X7, 10 | DEVICE CHECK | - | - |
| D7 | Exposure metered at one point on white paper | quality 9 | DEVICE CHECK | M | yes |
| D8 | Grey after Enhance: `neutralisePaper` gain has no upper bound | bugs "also seen" | DEVICE CHECK (bench) | S | - |
| D9 | Clipping metric, poster wash-out (R328, already open), corner refinement | quality 5, 7, 10 | DEVICE CHECK (bench) | S-M | - |
| D10 | Biometric "unavailable" lock-out, picker limit below 100, blank-page small marks, PDF/A veraPDF, non-Latin Protect password | stability S13, S18; tools 14, 15, 16 | DEVICE CHECK / test first | S | - |
| - | Review polish (blank filter tiles, greyed Enhance switch, unlabelled round buttons, Name cell), review prefetch | UX 9, perf 9 | in progress (review helper) | - | yes |

## FIX NOW: details

Each item gives the files and lines, the smallest fix, the test that should cover it, the effort, and whether it touches
the review files.

**1. Compress on text-less scans** (`imaging/CompressPdfEngine.kt:113` `hasSearchableText`, `:127-170` strategy, `:343-365`
raster at `targetScale * 2` px/pt; presets `:49-51`). Verified: no text layer → every preset goes to `rasterCompressPdf`;
HIGH = 1.7 px/pt ≈ 122 dpi whatever the scan's own resolution. Many PDFs that people compress (scans from other apps,
WhatsApp) have no text layer, so this is likely to happen often. Fix: for PDFs without a text layer, run `recompressEmbeddedImages` first
(native-relative scale, so HIGH ≈ 0.85 × native); use the raster path only when that gives no gain or the page is vector
without images; floor effective resolution at about 150 dpi. Test: `CompressPdfEngineTest`: an image-only 300 dpi page at
HIGH and BALANCED keeps ≥ 150 dpi effective and is smaller than the input; the existing no-growth test still passes. M. No review files.

**2. Camera's SCREEN claim never released after Done** (`scanner/ui/CameraScannerScreen.kt:546-549` claim; dispose
`:1715-1740` releases only for Discard-with-Undo or `shouldDeleteCaptureSession`, which is false once `completed`;
`ScanSession.kt:126-150`; `work/KeptScans.kt:59-72, 95` drop held sessions, `retry` returns silently). Verified: no other
`release(…, SCREEN)` exists. The hand-over claim is taken synchronously at enqueue (`ImportScanWorker.kt:343`), so
releasing SCREEN at dispose is safe. Fix: in `onDispose`, `else if (scanState.completed) ScanSessionClaims.release(sessionId,
SCREEN)` (also not on a configuration change). Test: put the decision in `CaptureSessionPolicy.kt` (e.g. `releaseClaimOnDispose`)
with a unit test, plus a `KeptScanStoreTest` case: session with `SESSION_IMPORT_FAILED`, no claims → listed and `retry`
re-enqueues. S. **Review files: yes** (dispose block, not layout).

**3. Text reading after save** (`work/ScanTextWorker.kt:34-55, 61-62`; `imaging/OcrEngine.kt:62-75` throws
`msg_ocr_model_downloading` at once for a missing non-Latin model; `data/DocumentImporter.kt:466-516`). Verified: 4 runs with
20 s linear backoff (≈ 2 min), then `giveUpPendingText` with no message; a model download or missing Play services counts
as an ordinary failure; pages read are committed only after the whole loop, so a stop (10-minute limit, background
kill) loses them; per-page failures do still commit the pages that worked (bugs B6 overstated this). `readingText` is
true only while the worker runs. Fix: (a) commit every 10 pages (`commitPages` already merges safely); (b) a
"model downloading" failure re-enqueues with a 15-minute delay and a network constraint instead of using up an attempt; no
Play services → stop at once; (c) on give-up, show "Text could not be read. Use Run OCR again." (d) report "reading" while
queued. `setForeground` is optional (a new visible notification), so leave it out unless the owner wants it. Test: no
`work-testing` dependency exists, and adding one needs the owner's yes, so test a pure `ScanTextRetry.decide(kind,
attempt)` and extend `ScanTextAfterSaveTest` with a 25-page document cancelled after page 12 (pages 1-10 kept). S-M. No review files.

**4. Resumed pages in the wrong order** (`scanner/ScanSession.kt:157-161` sorts by `lastModified`;
`CameraScannerScreen.kt:524-533`; Rotate rewrites EXIF in place, `ScanReviewScreen.kt:490, 515`; photo names are random UUIDs,
`CameraScannerScreen.kt:1207-1208`). Verified. Fix: write `pages.txt` (file names in order) into the session folder whenever
`pages` changes (one `snapshotFlow` on IO); `sessionPhotos` lists those names first in that order, then any others by mtime,
and ignores names with a path separator. Test: `ScanSessionTest`: order file wins after a file's mtime is bumped; unlisted
photos appended; missing names skipped; `../x` ignored. S-M. **Review files: yes** (one effect in the camera screen).
Carrying every review edit (outline, filter, name: bugs B4 and stability S16) in the same file is the follow-up (M), after
the review rebuild.

**5. SQLite "disk full" not recognised** (`core/text/OutOfSpace.kt:10-14`; `work/ImportScanWorker.kt:217-218`). Verified:
only "ENOSPC" and "No space left on device" match. Fix: also match `SQLiteFullException` and messages that contain `SQLITE_FULL`
or "database or disk is full". Test: `OutOfSpaceTest`: `RuntimeException("database or disk is full (code 13 SQLITE_FULL)")`
→ true; `retriesAutomatically` false for it. S. No review files.

**6. Redact (text) loses annotations** (`imaging/PdfCropRedactTools.kt:1053-1100` draws from the unflattened `temp`; the box
redaction at `:1010` uses `needsFlatten` / `renderableCopy`). Verified. Fix: same `flatCopy` step as `redactBoxes`, render
matched pages from it. Test: `PdfCropRedactToolsTest`: a matched page with a stamp annotation and a filled field: the draw
seam receives the flattened copy (or the output page keeps the stamp's pixels). S. No review files.

**7. Unsaved-scan cap deletes silently** (`work/CacheCleaner.kt:51-52, 70`; copy `strings_kept_scans.xml:5, 11` promises 30
days; `KeptScans.kt:50` says only discard and expiry delete). Verified, and `CacheCleanerTest` asserts the deletion. It needs
11 killed or crashed scans, so it is rare. P0 was overstated (P2), but it breaks the hard rule "never silently delete user
data". Fix: drop the count cap and keep the 30-day expiry. If disk use must be bounded, use a size cap above e.g. 2 GB, show
a notice first, and record the change in `AUDIT_FINDINGS.md` (it reverses an earlier problem-8 choice). Test: `CacheCleanerTest`:
11 never-saved sessions all kept; a 31-day-old one removed. S. No review files.

**8. ID card sides reappear** (`CameraScannerScreen.kt:1110-1135`: composes `id_<uuid>.jpg`, clears the list, side photos stay in
the folder that `sessionPhotos` lists). Verified. Fix: after a successful compose, move both sides into `sessionDir/id_sides/`
(sub-folders are not listed, as for book spreads). Do not delete them: they are the originals. Test: helper `stashIdSides`
plus `ScanSessionTest`: after stashing, `sessionPhotos` lists only the composite. S. **Review files: yes** (finishScan).

**9. Save now without a record saves uncropped photos** (`work/KeptScans.kt:120-142` sends empty crops;
`data/DocumentImporter.kt:109` `detectCrops = false`; `:390-392`). Verified. Fix: in the no-record branch, set a
`KEY_DETECT_CROPS` flag that the worker passes through as `importImages(detectCrops = true)` (gallery imports stay unchanged).
Test: `KeptScanStoreTest` (flag set without a request file, not set with one); an importer test where empty crops +
detectCrops calls the detector seam. S. No review files.

**10. OCR script note missing in the pickers** (`feature/document/DocumentScreen.kt:~902`, `feature/tools/ToolChoices.kt:~124`;
`settings_ocr_scripts_note` already exists in six languages, `dd2975f5`). Fix: show the same line under both pickers. Test: a
Robolectric render of the tool picker with the note visible at 200 % text (pattern `OcrLanguageTierLayoutTest`). S. The
second half of tools 2, not reporting "made searchable" when the words read are in the wrong script, is M and can come later.

**11. Translate** (`intelligence/TranslationEngine.kt:11-18`; `feature/document/DocumentScreen.kt:945-968` generic toast;
`feature/tools/convert/TranslatePdfPage.kt:83, 145`, which already uses `toolFailureText`). Fix: add ta, te, kn, bn, gu, mr,
ur (all ML Kit Translate codes); labels from `Locale.forLanguageTag(tag).getDisplayLanguage(appLocale)`, not fixed English;
the document screen uses `toolFailureText`. Test: `TranslationEngineTest`: every target maps to a `TranslateLanguage` code;
labels are localised under a Hindi locale. S. No review files.

**12. PDF to Word complex scripts** (`imaging/DocxExporter.kt:36` English placeholder, `:77` styles without `w:szCs`, `w:cs="Calibri"`).
Fix: add `w:szCs` (22 and 36), `w:cs="Nirmala UI"`, and take the placeholder text as a parameter from strings. Test:
`DocxExporterTest` asserts `szCs` and the cs font, and that the placeholder comes from the argument. S. Word rendering is
still unverified.

**13. PDF import unlock errors** (`data/DocumentImporter.kt:184-189`). Fix: catch `InvalidPasswordException` only; let the rest
reach the normal mapping (`outOfSpaceMessageRes`, "could not open"). Test: an importer test where a corrupt encrypted PDF
given a password does not raise `PdfPasswordRequiredException(wrongPassword = true)`. S.

**14. Backup failures silent** (`work/ScheduledBackupWorker.kt:37, 39, 73, 78`; only `AppNotifications.backupDue`, `:92`).
Fix: notify on FAILED / FOLDER_LOST / PASSWORD_LOST (not PAUSED), under the existing failures switch (`dd2975f5`), with
strings in six languages. Test: a pure `shouldNotify(status)` plus a `ScheduledBackupTest` case. S.

**15. Camera on a full phone** (`CameraScannerScreen.kt:1345-1356`: `analyzer.rearm()` on every error, and `AutoCaptureGate.rearm`
clears the previous signature, so a steady page fires again). Fix: on `ERROR_FILE_IO`, do not rearm; switch auto-capture off
for the session and show the "phone full" status once. Test: a `CaptureSessionPolicy` function `rearmAfterCaptureError(code)`
with a unit test. S. **Review files: yes** (capture part).

**16. Greyscale / Invert** (`imaging/PdfCleanupTools.kt:64, 271-310, 377-415`). Now: one line in the single-tool hint, "Text
in the result can no longer be selected or searched" (six languages), S. Later: convert embedded images at native
resolution and keep the content stream, M. Test: a string-presence render test now; `PdfCleanupToolsTest` text-survives
case later.

**17. One bad photo blocks the scan** (`data/DocumentImporter.kt:378-450` one try for all pages, `folder.deleteRecursively()`;
`KeptScans.retryInput` drops only missing files). Fix: skip a page whose decode fails, finish with the rest, keep the bad
photo in the session, and say "1 page could not be read". Test: `ImportScanPipelineTest` with a zero-byte JPEG among
three. M.

**18. Legacy-font PDFs** (`imaging/ConvertToolChecks.kt:81`; `PdfToTextEngine.kt:90-130`). Fix: per-page "text looks wrong"
check (share of U+FFFD, private-use and Latin-1-supplement letters; fonts without ToUnicode) → treat as needing OCR and tell
the user. Test: a fixture page built with a private-use font is flagged; a normal page is not. M.

**19. Forms in an Indian script** (`imaging/PdfFormEngine.kt:~104-147`; `PdfToolsEngine.kt:858` comment). Fix: when the form font
lacks the glyphs, draw the value as a `PdfTextImage` picture clipped to the widget, keep `/V`, and allow Flatten. Test:
`EditingToolsAuditFixesTest`: Devanagari value → page content has an image inside the widget rectangle; Flatten succeeds. M.

**20. Quit dialog Save and ID cards** (`CameraScannerScreen.kt:1820` calls `saveReviewed()`; composition only in `finishScan`,
`:1106-1135`). Partly right: missing crops are still found by `inspector.of` (`:1006-1008`), so the pages are not
uncropped; only the composition is skipped. Fix: when the ID both-sides condition holds, call `finishScan()`. Test: an
extracted `quitSaveRoute` policy with a unit test. S. **Review files: yes.**

**21. Metadata race** (`data/DocumentStore.kt:274-305` writes the whole row under `pdfLock`; `:307-313` metadata under
`metadataLock`). Verified; the move to the bin (`trashedAt`) is also in the row, so it can be undone too. The window is
milliseconds. Fix: have `mutateDocument` read and write inside `synchronized(pdfLock(id))` (compute the suspend block
first, then re-apply only its changed fields to a fresh read under the lock). Test: `DocumentStore` test with a commit seam
that renames between read and write. S-M.

**22-36** (one line each; tests in brackets): 22 errors with cause and next step, `strings_errors.xml`, six languages
(string tests); 23 write a `.deleting` marker before the row delete in `DocumentStore.kt:453-458`, sweep marked folders,
and Recover skips them (`LibraryRecoveryTest`); 24 sweep `.*.part`, `.pdf_jpeg_*`, `*.tmp_*` older than 1 h in document
folders (`CacheCleanerTest`); 25 flatten before `rasterCompressPdf` (`CompressPdfEngineTest` with a filled form); 26 carry
Title/Author/Subject/Keywords in Merge/Split/Extract (`PdfToolsEngine.kt:146-400`) as Compress does (merge test); 27
`StorageSpace.requireFree(cacheDir, 3 × size)` before restore (`ImportLowStorageTest` pattern); 28 create the infinite
transition only when `animated` (`core/designsystem/Brand.kt:370-395`; Robolectric `waitForIdle` returns with
`animated = false`); 29 build a PDF with `/Resources` on the page tree root, then apply `cleanResources` in
`addImportedPage` (`PdfToolsEngine.kt:729`) only if the parts are too big; 30 scan UTF-16BE strings for non-ASCII terms in
`verifyRedacted` (`PdfCropRedactTools.kt:931`); 31 localised page-number label through `PdfTextImage`
(`PdfToolModels.kt:215`); 32 write the stale marker before `renderAndOcr` replaces the JPEG; 33 delay the stale-PDF catch-up
in `DocumentLibrary.kt:34-43` by a few seconds; 34 skip `SplitCompat.install` on sideload builds
(`ScanProApplication.kt:46`); 35 stage gallery picks into a session folder and use `ImportScanWorker` with deferred text; 36
an Undo message is not cut short by an unrelated message (`ScanProApp.kt:155-175`).

## OWNER DECISION: questions

| # | Question | Recommendation |
|---|----------|----------------|
| O1 | Share right after saving sends a PDF without searchable text. Should Share wait a few seconds for the text? | Yes: show "Adding text…" for up to about 10 s, with a "Share now" choice. |
| O2 | The launch animation blocks the app for about 1.6 s on every start. Play it only after install or update? | Yes, and let taps through as soon as the app shows. |
| O3 | Check the library after Home appears instead of before (design note ready)? | Measure on your phone first; if it costs over 200 ms, yes. |
| O4 | Try a cleaner-paper Enhance and a more natural Magic Colour, side by side on 6 of your photos? | Yes, an A/B before any change. |
| O5 | Send 5-10 full-size photos (a folded page, a poster, a receipt) and allow the page finder to be trained on them? | Yes: the biggest quality gain left. |
| O6 | Make Home compact once you have documents (smaller banner, Recent near the top)? | Yes. |
| O7 | First run: ask only for the camera, ask for notifications after the first save, one Skip? (Your request to bring back the welcome pages pulls the other way.) | Camera-only ask and Skip, yes; decide the welcome pages separately. |
| O8 | One-time card "Your scans live only on this phone: set up a backup", and an amber Backup row when it is old? | Yes. |
| O9 | Open a saved scan on a large first page (like the review), tap the title to rename? | Yes, after the review rebuild lands. |
| O10 | Add "Lock after: Immediately / 30 s / 5 min / 15 min" to app lock? | Yes. |
| O11 | A light vibration on each capture? | Yes, following the phone's touch-feedback setting. |
| O12 | Tools: stop showing the Most used tools a second time in their groups? | Yes. |
| O13 | Suggest an existing folder at save, rename the "Insights" tab, date headers in Files? | Rename and date headers now; folder suggestion later. |
| O14 | Keep the whole app at 120 Hz, or normal rate on the camera and viewer to save battery? | Normal rate on camera and viewer, after a battery check on your phone. |
| O15 | Delete half-finished import leftovers (they show in Settings > Recover) automatically? | No: show their size in Recover with a Delete button. |
| O16 | Add Tamil/Telugu/Kannada/Malayalam text recognition (an extra download of 10-15 MB each, a new dependency)? | Not now; the plain notice is enough for this release. |

## DEVICE CHECK

These need numbers from a phone, and nothing should change before then: D1-D10 in the table. Measure first: cold start with
and without the intro (O2) and with 500 documents (O3); `gfxinfo` framestats for Done on 10 pages, page flips in the review,
and auto-capture of 5 pages (D1, D3, D4); 10 minutes on the camera at 60 Hz and at 120 Hz (O14, D5); run the macrobenchmark
once (R167). Perf 3 option (a), moving the session photo with `renameTo`, is **rejected**: the session photo is the only
copy until the import marker is written, and retry depends on it.

## Rejected / already fixed / merged

- **Already fixed:** bugs B1 (Google pages cleaned twice, `09b57f80`); perf X1 and quality 6 (bench does not compile,
  `67a9a22c`); UX 5 (ID auto-capture, glare hint, per-option texts, `2f6ba909`); UX 13 (Google cancel message, already in
  `66ab9b52` before round 1: `main_compat_scanner_none_back`); UX 14 (notifications row shows the real state, `dd2975f5`).
- **Partly fixed:** UX 16 and tools 2: the Settings OCR row names the missing scripts (`dd2975f5`), but the document and tools
  pickers do not (item 10). UX 1: the bottom padding now clears the scan button (`dd2975f5`); the rest is O6. UX 12:
  Unsaved scans and Continue exist (`66ab9b52`); "Continue on Home" is part of O6.
- **Rejected:** stability S17 (WAL user_version not read): `databaseVersion` already reads the WAL first
  (`DocumentDatabase.kt:406-409`). Perf 3 (a) `renameTo`: see above.
- **Claims corrected:** S1 is P2, not P0 (rare, but FIX NOW because of the hard rule). S3: gallery imports do run under
  `OperationForegroundService`, so a kill is less likely than stated. B6: per-page failures still commit the pages that
  worked; only a stop loses them. B8: pages are not left uncropped. Perf 5: the sharpness check is skipped with flash or a
  required shutter sound. Perf 6: `Dispatchers.Default` is bounded by the core count, so jobs queue rather than each
  getting its own thread. S18: AOSP's photo picker limit is 100, the same as `MAX_IMPORT_IMAGES`, so this is only a risk on
  unusual OEM builds.
- **Merged:** B6 + S4 + "readingText" (item 3); B4 + S16 (items 4 and 9; full state later); bugs "cap" + S1 (item 7); tools
  2 + UX 16 (item 10); perf X1 + quality 6.
- **Already recorded elsewhere:** quality 5 is R328 (open); perf 2 is the design note `LIBRARY_CHECK_AFTER_FIRST_FRAME.md`
  (F611 left the timing unchanged); perf 4 and the device numbers are R167; tools 2 (L) is R155; UX 2 relates to R193.
- **Low and not scheduled:** S12 (duplicate restore prompt), S14 (clock set ahead, then a reboot, empties the bin: rare and
  documented in `TrashClock`), S19 (OEM battery tip), S20 (fine as is), UX 15 and 18, quality 10.
