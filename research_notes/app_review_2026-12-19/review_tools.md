# Review: tools, viewer, settings, feedback, navigation, core/ui (read-only, nothing built or run)

Paths are under `app/src/main/java/com/example/scanpro/`. Every finding was traced in code; none was run on a device or in a test.
0 Blocker, 6 Major, 6 Minor. Not re-reported: anything found in `AUDIT_FINDINGS.md`. Imaging internals were only read at the call boundary
(redaction's rasterise + `verifyRedacted`, `OriginalPdfReplace`, `CacheCleaner` prefixes for viewer/tool temp copies all looked sound).

## Major

### M1. Viewer goes blank after markup "Replace this PDF"
- `feature/viewer/PdfViewerScreen.kt:377` (`viewerClosed`), `:390` (stale check), `:430` (`DisposableEffect(pdfUri, reloadKey)`), `:505` (`viewerClosed.set(true)` in `onDispose`), `:1256` (`reloadKey++`).
- `viewerClosed` is a remembered `AtomicBoolean` that is set to true in the effect's `onDispose` and never reset. `onDispose` also runs when the key changes, so after a save over the original (`onFinished(true)` -> `reloadKey++`) the old renderer is closed, `pdfRenderer = null`, and the reload's `openRendererFrom` sees `viewerClosed == true`, treats the new renderer as stale, closes it and returns without error. `pdfRenderer` stays null, so the `pageCount > 0 && pdfRenderer != null` branch (`:1008`) never shows again: no pages, no error, until the user leaves and reopens the file. The file itself is saved correctly, but it looks as if the save destroyed it.
- Also `ViewerMarkupSave.kt:140-141`: `snackbar.showSnackbar(savedOver)` suspends until the snackbar is gone before `onFinished(true)`, so for about 4 s the marks and the Save button are still live and a second Save writes the same annotations again.
- Fix: reset the flag at the start of the effect (`viewerClosed.set(false)`), or use a per-effect flag / check `job.isActive`; call `onFinished(true)` before (or launch separately from) the snackbar. Add a test that saves in place and asserts pages render.

### M2. Viewer markup "Save as copy": no confirmation, marks vanish
- `feature/viewer/ViewerMarkupSave.kt:145-146`, `feature/viewer/PdfViewerScreen.kt:1244`, `feature/viewer/ViewerMarkup.kt:154-157`.
- After the copy is written the flow sets `savedCopy = file` and calls `onFinished(false)`, which calls `markup.reset()` -> `active = false`. `MarkupSaveFlow` is only composed inside `if (markup.active)`, so it leaves composition in the same frame and its "Saved as ... / Share / Save to device / Done" dialog (held in its own `remember`) is never shown. No snackbar is shown for this path either. The user sees the strokes disappear from the page with no word about where the copy went (it is in Made with tools), which reads as lost work. No test covers `MarkupSaveFlow`.
- Fix: compose `MarkupSaveFlow` unconditionally (or hoist `savedCopy`/the result dialog to `PdfViewerScreen`), and only show the SaveSheet when `markup.active`.

### M3. A tool request from the viewer silently discards an open Edit PDF / Organise session
- `feature/tools/PdfToolsScreen.kt:475-480` (open request -> `startTool`), `:425-431`; `feature/tools/edit/EditPdfSessionViewModel.kt:155-165`.
- Tools keeps its state while another tab is shown. With an Edit PDF session holding unsaved changes on file A, the user goes to Files, opens file B in the viewer and picks Sign / Edit PDF / Mark up. `LaunchedEffect(openRequest)` calls `startTool` with no check; `editSession.start(B)` runs `dropFolder()` and `sign.clear()`: A's working copies and all unsaved edits are deleted without the "discard changes?" question that Back gives. For the option-page tools `ui.select()` just replaces `pendingUri`, so an Organise sheet with unsaved moves/rotations is re-keyed to B (its arrangement lost) and stays open underneath the new tool's page (`showOrganizerSheet` is never cleared).
- Fix: before taking an open request, if an editor has unsaved work (edit session with segments/pending, organiser/merge editor dirty, form with changes) ask Keep / Discard, and close the other pages' flags when discarding.

### M4. Viewer's tool menu does nothing when the Tools tab already has a screen on top
- `navigation/ScanProNavHost.kt:138-142` (`onOpenPdfInTool`), `:568-575` (`navigateToTopLevel`, `restoreState = true`).
- When the viewer was opened from Tools itself (result "Open" `PdfToolsScreen.kt:982`, part `:1000`, Split's preview `:1513`, the Viewer tool `:421`), the stack is Home > Tools > Viewer. `onTab(TOOLS)` pops to Home saving [Tools, Viewer] under the Tools id and then restores exactly that stack, so the user lands on the same viewer again. The request is written to the Tools entry underneath, which is not composed. Nothing visible happens for Sign, Compress, Protect, etc.; the tool then opens unexpectedly when the user later presses Back. The same happens from a Files viewer whenever the saved Tools stack has the viewer or QR generator on top.
- Fix: in `onOpenPdfInTool`, after switching, `popBackStack(ScanProDestinations.TOOLS, inclusive = false)` (or navigate without `restoreState` and pop to Tools) before handing the request over; add a nav test for Tools > result > viewer > Compress.

### M5. Sign PDF never asks for the password of a protected PDF
- `feature/tools/PdfToolsScreen.kt:1666-1671` (`OPENS_PAGES` lacks `"sign"`), `:453-459`, `:425`.
- `edit_pdf`, `annotate` and Stamp go through `prepareTool` (password prompt, unlocked working copy, result locked again). `"sign"` is not in the set, so `startTool` calls `forgetUnlockedSource()` and opens the Edit session straight on the encrypted URI with `locked = false`. `SignModePage` (`edit/SignModePage.kt:134`) opens it with `rememberPdfPreviewSession`, which cannot read it, and nothing in `EditPdfShell`/`EditPdfSessionViewModel` asks for a password. Sign is in the "popular" list and in the viewer menu, so a protected PDF there is a dead end. It looks like a leftover from when Sign had its own screen (E7 moved it into Edit PDF).
- Fix: add `"sign"` to `OPENS_PAGES` (the `toolReady` path already passes `isUnlockedCopy`), and extend `PdfToolsScreenHiltTest` with a protected PDF for sign.

### M6. Viewer Share "Selected pages" / "Smaller copy" of a protected PDF hands out an unprotected file without saying so
- `feature/viewer/PdfViewerScreen.kt:1289` (`source = openedFile`, the unlocked copy), `feature/viewer/ViewerShareSheet.kt:287-296`.
- Only "Whole PDF" shares the original. Pages and Smaller copy are built from the decrypted cache copy and shared as plain PDFs; the sheet shows no note. Everywhere else the app locks such results again (`restoreProtection`) or states that the result opens without a password (`msg_pdf_text_unprotected`). The viewer holds the password (`acceptedPassword`) so it could lock them. Restricted-only PDFs lose their restrictions the same way.
- Fix: when the viewer was unlocked with a password, run `PdfSecurity.protect(..., acceptedPassword, enforceMinimum = false)` on the pages/smaller copy before sharing, and show a one-line note for "As pictures" (cannot be protected).

## Minor

### m1. Fill form answers are lost if the app is killed in the background
- `feature/tools/PdfToolsViewModel.kt:727-743`: `FormSession` (all typed values) lives only in the ViewModel; nothing goes to `SavedStateHandle` or disk. Switching to another app to look up a number and coming back after the system reclaimed the process returns to Tools with the form gone. Edit PDF already survives this (session file in its folder). Fix: persist `values` (small map) in saved state or a session file keyed by the source, and reopen the form on restore (not for unlocked copies).

### m2. "Same settings on another PDF" re-uses the first file's page selection
- `feature/tools/PdfToolsViewModel.kt:788` (ocr), `:1484` (greyscale), `:1758` (invert), `:1762` (flatten): the `Repeat` lambdas capture `pages` (0-based indices chosen on file A) and apply them to file B, where they mean other pages or do not exist; nothing tells the user. `pdfToImages` (`:565`) already avoids this with `.takeIf { pages == null }`. Fix: same guard for these four (and for Split with typed ranges, `:578`, which otherwise fails with a range error on a shorter file).

### m3. A typed output name is lost when the run fails
- `feature/tools/PdfToolsViewModel.kt:516-518`: `named()` clears `chosenOutputName` as soon as the file name is built, before the tool has run. After a failure or Cancel, "Try again" produces the rule-based name ("X compressed.pdf") although the page still shows the typed name. Fix: clear it only when the result is kept (in `launchTool` after `kept = true`).

### m4. Viewer markup: failed in-place save gives a generic message even when the original is damaged
- `feature/viewer/ViewerMarkup.kt:262-281`, `ViewerMarkupSave.kt:150-153`: for `Outcome.Restored`/`RestoreFailed` the safety copy is moved to Made with tools and then `check(...)` throws; the UI shows only `viewer_mk_failed`. The comment "A failure leaves the PDF as it was" is not true for `RestoreFailed`, and the user is not told that the only good copy is "<name> (before markup).pdf" in Made with tools. The tools path does say it (`msg_edit_original_damaged`). Fix: return the outcome and show the same two messages.

### m5. Viewer markup "Save to device": failed copy leaves an empty file
- `feature/viewer/ViewerMarkupSave.kt:117-123`: on a failed `copyFileToUri` the document created by the picker is left behind as a 0-byte/partial PDF. `PdfToolsViewModel.saveTo` (`:299-304`) deletes it in the same situation. Fix: `DocumentsContract.deleteDocument` on failure (moot until M2 is fixed, since this dialog is currently never shown).

### m6. "Last backed up" is updated although documents were skipped
- `feature/settings/SettingsViewModel.kt:144`: `recordBackup()` runs whenever at least one package was written, also when `outcome.skipped > 0`. The message mentions the skipped count once, but the Backup page then shows a fresh "last backup" date for an incomplete backup. Fix: record only when `skipped == 0`, or store and show "N not backed up" beside the date.

## Checked and found sound (no finding)
- Save over the original (Edit PDF, Fill form, Fill scanned, viewer markup): safety copy first, hash check, restore on failure, non-cancellable (`OriginalPdfReplace`, `saveOverOriginal`).
- Protected sources in tools: unlocked copy in `cache/tool_input`, deleted on result/close/next start; results locked again or the message says they are not; passwords only in ViewModel memory, none in saved state or logs.
- Redact (text and boxes): pages rasterised, catalogue stripped, file verified after writing; output name avoids redacted words.
- Cancel/failure paths delete half-written outputs (`deleteIfFails`, split/zip clean-up); viewer and tool temp copies are covered by `CacheCleaner` prefixes.
- Page ranges (`PageRanges.parse`), bookmark/size split plans, extract/rotate/organise index and rotation handling: no off-by-one found.
