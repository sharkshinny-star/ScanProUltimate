# Review of batch 3 (`0edd5f31..b28d9b45`, 15 commits), 2026-12-17

Read-only review by an independent agent. No Gradle, no device: every finding comes from reading the code. A finding is
"confirmed" when the code path was traced end to end, "plausible" when a step depends on runtime behaviour not checked.

## Verdict

**No-go until M1 is fixed** (small change). Everything else can ship and be fixed afterwards.

## Findings, most severe first

### M1 (major, confirmed): a transient failure on one camera page now deletes that page for good
- `app/src/main/java/com/example/scanpro/data/DocumentImporter.kt:486-490` (`isUnreadablePhoto`), used at `:431`;
  `app/src/main/java/com/example/scanpro/work/ImportScanWorker.kt:170`.
- `isUnreadablePhoto` treats every `Exception` and every `OutOfMemoryError` as "this photo cannot be read". A camera
  scan of 10 HD pages on a low-memory phone where page 6 hits OOM while rendering (or an `IOException`/`SecurityException`
  from a busy disk or a lost grant) is now saved with 9 pages. The worker then deletes the scanner session
  (`sessionDirs.forEach { it.deleteRecursively() }`), so the only full copy of page 6 is gone. Its bytes survive only as
  an orphan in `documents/<id>/source/`, which no record points at, so the user cannot get it back and it leaks until
  the document is deleted. Before this batch the whole save failed, the worker retried twice (its comment counts OOM as
  "a passing failure") and the scan stayed under Unsaved scans.
- Fix (minimal): count as unreadable only decode failures of the photo itself (e.g. `BitmapFactory` returned null, a
  dedicated `UnreadableImageException`, `FileNotFoundException` for a gallery URI), never `OutOfMemoryError`, plain
  `IOException` or `SecurityException`. Also, when `skipped > 0` in `ImportScanWorker`, keep the session (or copy the
  skipped photos to Kept scans) instead of deleting it, and delete the orphan `source` file in the skip branch.

### m1 (minor, confirmed): a commit holds the global metadata lock while it waits for a PDF rebuild
- `app/src/main/java/com/example/scanpro/data/DocumentStore.kt:266-267, 285-286, 323`.
- No deadlock: I traced every holder. `metadataLock` holders (`mutateDocument`, `deleteFolder`, `renameFolder`,
  `DocumentTrash.restore`) never take a PDF lock, call a commit or suspend inside the lock, and no PDF-lock holder
  (`ensurePdfNow`, `compactPdf`, `regenerateAndSave`, `saveWithStalePdf`) takes `metadataLock`. All commit callers run
  on `Dispatchers.IO` (`PageEditor`, `PageOrganiser`, `DocumentImporter.readScanText`), so there is no main-thread
  `runBlocking` and no ANR.
- But the order is metadata lock, then `pdfLock(id)`. `metadataLock` is one lock for the whole library, and
  `pdfLock(X)` can be held for tens of seconds by `ensurePdfNow` (the start-up catch-up in `DocumentLibrary`, Share,
  Open). Example: an edit to a 200-page document whose PDF is being rebuilt blocks every rename, move, bin and restore
  of every other document until the rebuild ends.
- Fix: swap the order, `synchronized(pdfLock(id)) { underMetadataLock { ... } }`. This is safe because no
  `metadataLock` holder takes a PDF lock, and the monitor is re-entrant for `saveWithStalePdf`. Fix the KDoc at `:321`
  to match.

### m2 (minor, confirmed): Greyscale/Invert in place skips a picture that a second page also uses
- `app/src/main/java/com/example/scanpro/imaging/PdfCleanupTools.kt:377-378`.
- `finished += cos` runs before the picture is recoloured, and the next page checks `if (cos in finished) continue`
  before it looks in `replacement[cos]`. A page with its own `/Resources` that draws the same image object as an
  earlier page (duplicated pages, a repeated letterhead scan) keeps the original colour picture: the "greyscale" output
  has colour pages. The `resources.put(key, already)` branch can never run.
- Fix: check `replacement[cos]` first, then `finished`.

### m3 (minor, plausible): the legacy-font check sends normal Western pages to OCR
- `app/src/main/java/com/example/scanpro/imaging/ConvertToolChecks.kt:119-123`.
- `ODD_LATIN1` includes `£ ¥ ¢ §`, the spacing accents `´ ¨ ¸`, and `Å Æ Î Û Ù Ò Ý Þ Ð`. Pages that reach 8 odd
  characters and 3 % of visible characters include:
  - a UK bank statement or price list (two `£` per line over 30 lines is about 3 %);
  - a German statute's table of contents (`§` on every line);
  - TeX-made French or Spanish PDFs, where PDFBox extracts `é` as `´e`;
  - Danish or Norwegian capitals in headings;
  - forms with Wingdings check boxes in the private-use area that are not at the start of a line.
- Such a page is then read with OCR instead of its exact text layer, in PDF to Text, Word and the sparse-text rule. OCR
  can misread digits on a financial statement.
- Fix: drop the currency signs, `§` and the spacing accents from the list, and require some private-use or C1 code or a
  high share (for example 10 %).

### m4 (minor, plausible): `DiscardUndoHold` Undo can lose a race at the end of the window
- `app/src/main/java/com/example/scanpro/AppViewModel.kt:222-226`, `.../scanner/DiscardUndoHold.kt:27-47`.
- (a) The snackbar's 8 s starts when it is shown and the timer's 8 s starts at `hold()`. A tap on Undo near the end can
  come after `deleteSession` ran, so the camera resumes a session whose folder is gone.
  Fix: `if (!discardHold.isHolding(id)) return` before `requestDestination`, or make the window about 1 s longer than
  the message.
- (b) The timer's `finally` calls `timers.remove(sessionId)` and `release(UNDO)` without checking that it is still the
  current timer. If a cancelled timer's `finally` runs after a newer `hold()` for the same id, it removes the new
  timer's entry and claim, and a later `undo()` cannot cancel the delete. This needs the `finally` to be dispatched, not
  run inline, so it is unlikely with `Main.immediate`.
  Fix: `timers.remove(sessionId, thisJob)`, and release only when the removal succeeded.
- What works: pages are not deleted before the window ends, and the claim is released on every path (`finally`, Undo,
  scope cancelled). A closed app leaves the pages under Unsaved scans, as documented, so nothing is held for ever.

### m5 (minor, plausible): pruning inherited resources can drop pictures of nested forms
- `app/src/main/java/com/example/scanpro/imaging/PdfToolsEngine.kt` (`prunedInheritedResources` / `relies`) and
  `PdfCropRedactTools.kt:844-863` (`cleanResources`).
- `relies` checks only top-level forms for missing `/Resources`. A nested form F2 without resources, drawn by F1 (which
  has resources), takes its names from F1's resources at render time. `cleanResources` rewrites F1's own resources in
  place, in the source document, down to F1's own `Do` names, so F2's pictures vanish from Split, Merge, Extract and
  Organise output, and from later pages of the same run.
- Rare, but before this batch Split had no pruning at all. Patterns, shadings, ExtGState soft masks, fonts and
  annotation appearance streams are untouched (only `/XObject` is pruned), which is correct.
- Fix: make `relies` recurse, or skip pruning when any form reachable from the used names lacks `/Resources`.

### m6 (minor, confirmed): `.deleting` can outlive a failed delete
- `app/src/main/java/com/example/scanpro/data/DocumentStore.kt:476-477`.
- The marker is written before `db.deleteDocument`. If that throws (SQLite error, full disk), the document stays in the
  library with `.deleting` in its folder. If the database is later set aside and Recover runs, `LibraryRecovery` deletes
  this live document's files instead of bringing them back.
- Fix: `try { db.deleteDocument(id) } catch (e: Exception) { File(folder, DeletingMarker.NAME).delete(); throw e }`.

### m7 (minor, plausible): re-flattening a form filled earlier with Indian-script values
- `app/src/main/java/com/example/scanpro/imaging/PdfFormEngine.kt` (`drawnAsPicture`) and `PdfCleanupTools.kt:762-767`.
- Only fields written in this run are skipped by `prepareFormForFlatten`. Take a form filled earlier (Hindi value drawn
  as a picture, not flattened) and open it again in Fill forms with Flatten on. If the screen does not send that
  unchanged field's value back, `refreshAppearances` fails on it and the flatten is refused (B05). Not checked whether
  the screen sends every value.
- Fix: also skip fields whose current appearance stream holds only an image (or mark ours with a private key).

### n1 (nit): the folder picker's one-tap commit has no recovery from a mis-tap
- `app/src/main/java/com/example/scanpro/core/ui/FolderPickerDialog.kt:57`.
- A mis-tap in a long list moves the selected documents at once. Library moves have Undo elsewhere; check that the
  review screen's picker shows the chosen folder clearly.

## Checked and found correct

- **CacheCleaner:** `sweepDocumentTemps` patterns cannot match real files. Real files are `document.pdf`,
  `rendered/page_*.jpg`, `source/source_*.jpg` and `signatures/*`. The patterns need a leading dot, a 36-character
  UUID or `.pdf.partial`/`.pdf.staged`/`.tmp_<uuid>`, and files must be more than 24 h old. Gap (harmless): when
  `embedJpegs` runs on a `.part` work file it leaves `.<name>.<uuid>.part.staged`, which no pattern matches.
- **Restore free-space check:** 4× the package, skipped when the length is unknown, and re-checked after the copy. The
  ×4 may be cautious but it only refuses; nothing is lost.
- **createDocument when photos are skipped:** positions are counted over kept pages, and crops, filters and adjustments
  still use the original index. OCR errors are already swallowed in `renderAndOcr`. If all photos fail, the first error
  is thrown, as before. (M1 is about which errors count, not this logic.)
- **Redaction read-back stays fail-closed:** a text-extraction exception counts as a leak, an `Error` propagates, and
  the page-tree count is still checked.
- **Greyscale/Invert in place:**
  - The Decode reversal is correct for one grey channel, with the default `[1 0]`.
  - The mutable copy is handled (`copy()` returning null leads to the redraw fallback).
  - Stencil, `SMask` and `Mask` images, and pages with visible text, painted paths or forms, fall back to the redraw.
  - The invisible text layer stays.
  - Invert's black backdrop is prepended.
- **Document information copy:** Title, Author, Subject and Keywords only, never on Redact output.
- **Compress raster from the flattened copy:** made once and deleted in `finally`.
- **Tools pick sheet and Files > Processed:**
  - `ToolUseRequest` is cleared before `startTool` in one `LaunchedEffect`, so it is consumed exactly once.
  - Delete/Undo moved to `ProcessedFilesViewModel` and settles on dispose except during a configuration change.
  - The single-file path goes through `startTool`, so `repeatIfPending` still works.
  - Small race: `pickFiles` starts empty (`stateIn` initial value), so a tool tapped in the first frames opens the
    system picker directly.
- **Auto-capture default:** "new install" means `firstInstallTime == lastUpdateTime`, and the first value is saved, so
  existing users keep their stored choice or Manual. TalkBack users with no stored choice get Auto.
- **ID card and passport auto-finish:**
  - Guarded against retakes and replacement.
  - The delayed check re-reads `pages.size` and `completed`/`processing`/`reviewing`/`capturing`, and `finishScan`
    returns early when `completed` or `processing` is set, so a page cannot be finished twice.
  - A passport with fewer than `pageLimit` pages still waits for Done.
  - The delay uses the screen's `rememberCoroutineScope`, so leaving the screen cancels it.
- **Back-gesture exclusion:**
  - Review sliders: one per edge, each capped at 200 dp.
  - Crop corners: 96 dp squares, 192 dp per edge in a normal quadrilateral; the overlay is in a `BoxWithConstraints`,
    so it takes no layout space.
  - A skewed outline with three corners on one edge would ask for 288 dp; the system clips that, which is harmless.
- **Launch overlay:** the pointer modifier is dropped at `REVEAL_AT`; a tap before that still skips.
- **SplitCompat:** still installed for every Play or split install. `splitNames` is read after
  `super.attachBaseContext`. Only a sideloaded universal APK skips it, and on-demand modules cannot arrive there.
- **Start-up catch-up delay:** 5 s `delay` in the same app-scope coroutine; it is only delayed, never dropped.
- **Aurora:** switching between the infinite transition and a fixed state when `animated` changes is valid Compose.
- **Translate:** 59 tags, matching ML Kit `TranslateLanguage` (no Malayalam). Names come from `Locale`, `he` maps
  correctly, and the stored value is the tag, not the label.
- **Page numbers:**
  - The localised "Page N of M" is drawn as a picture inside the marked-content section, so Replace existing still
    finds ScanPro's own numbers.
  - The batch and dialog previews use the same strings.
- **Strings:**
  - Format arguments match in every string and plural (union over quantities) of the 9 changed files, across `values`,
    `hi`, `kn`, `ml`, `ta` and `te`.
  - Entry counts are equal in every locale, and there are no unescaped apostrophes.
