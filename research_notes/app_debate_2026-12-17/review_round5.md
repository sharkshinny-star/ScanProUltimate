# Review round 5 (2026-12-18): unpushed range `2e58fb0c..58bdb076`

Read-only review of 8 commits: gallery staging (R332 #35), W6-E diagnostics, W6-D sweeps, W4-B tool pages, W4-C Edit PDF
toolbar, W8-B pen-ink remover, W8-E fill-and-sign stamps, W5-B suggested folder. No Gradle run, no device. "Plausible"
means read from the code but not reproduced.

## Verdict: no-go until M1, M2 and M4 are fixed (all small); M3 can ship as a device-check item

Nothing in the range deletes a source photo, and old `PageAdjustments`/`FillEntry` data still parses. But gallery import
now drops photos it used to import (M1), and it can stop part-way with no message (M2). Both are regressions from the old
`importImages` path.

## Major

**M1. Gallery import stops at the first unreadable photo, and the rest are never imported (regression from S2).**
`work/GoogleScanStaging.kt:57-68` (`break` on the first copy failure). Before this change, `importImages` skipped photos
it could not read and saved the rest with an "N photos skipped" message (`onPagesSkipped`). Now any single failure stops
the copying: a cloud-only Google Photos item, a revoked grant, a photo over `MAX_IMPORT_BYTES`.
Scenario: pick 40 photos and the 5th cannot be opened. Pages 1-4 go to "Unsaved scans" with "Could not save the scan:
…". Photos 6-40 are never copied, and nothing says how many were left out. Out of space is the only failure where
stopping is right.
Fix: in `stage()`, stop only on an out-of-space error (`outOfSpaceMessageRes(error) != null`). For any other failure,
count it as skipped and go on. Hand the pages on normally and show `ImportScanWorker.skippedPhotosMessage(count)`. Add a
test where photo 2 of 5 throws and 4 pages are enqueued.

**M2. Staging runs in the activity-scoped `AppViewModel`, so a destroyed activity cancels it silently.** (Plausible.)
`AppViewModel.kt:478` (`viewModelScope.launch` and `operations.keepAlive`). `keepAlive` only starts the foreground
notification: the block still runs in the caller's job (`OperationRunner.kt:248-262`). Before this change, gallery import
ran in the app-wide `operations.enqueue` queue.
Scenario: during a 100-photo copy the user swipes the task away (the foreground service keeps the process alive), or
presses Back on Android 11 or older. The `CancellationException` is rethrown in `stage()`. The rest is never copied and no
message is shown. The pages already copied stay as a "not finished" scan with no request file.
On Retry, `KeptScans.retryInput` sends `KEY_DETECT_CROPS=1` with empty filters and adjustments. So the gallery photos
get auto-cropped and lose the default look, which the gallery path never does. Process death mid-copy has the same
outcome.
Fix: run `stageAndSave` in an app-wide scope (the `OperationRunner` scope, or an injected `@ApplicationScope`). Also
write the request file (as `keepUnsaved` does) before the first copy, so an interrupted stage keeps its look and has no
auto-crop on retry.

**M3. Pen-ink mask can catch dark print that has a colour cast.** (Plausible; needs photos from a real device.)
`imaging/InkRemoval.kt:29-33,58`. HSV saturation is `(max-min)/max`, which grows as brightness falls, and the brightness
floor is only 30. `cleanUp` runs on the raw camera colours, before Enhance's white balance (`MatFilters.kt:79-85`).
Black text shot under cool light, for example RGB(40,45,68), has V=68, S≈105 and hue ≈113. That passes the blue seed
test (S≥100), and its JPEG colour fringes pass the edge test. The tests only use neutral black (22,22,24) and grey
(85,85,88), so they cannot catch this.
Fix: add an absolute chroma floor (max−min ≥ ~45 on 0..255) and raise the brightness floor for seeds (~60). Or divide by
an estimate of the paper colour before converting to HSV. Add a test with bluish-cast black text, and record a device
check (R55-style).

**M4. The tool start page covers the Tools screen's messages and progress.** (Confirmed in code; needs a device check.)
`ToolPageScaffold.kt` `ToolStartPage` uses `ToolPage(windowed = true)`, which is a full-screen `Dialog` window, and
`ToolPage` has no snackbar host. The start page stays up until an options flag is set
(`PdfToolsScreen.kt` `LaunchedEffect(optionsUp)`).
Scenario: the user taps a recent file that is gone. `checkRecent` removes it and posts `tools_recent_unavailable`, but
the snackbar is drawn under the dialog: the row just disappears. Likewise a damaged or unreadable PDF in `prepareTool`
gives no visible feedback, and nothing shows while it is busy.
Fix: in `useChosenFiles`, set `ui.toolPageId = null` once a readable file is chosen and before `startTool` or
`usePickedPdfs` (keep it open for a stale file and show the message inside the page). Or draw the page with
`windowed = false` inside the screen's `Scaffold`.

## Minor

- **m1. A session being staged is not held, so "Unsaved scans" lists it as not finished while it is still copying.**
  `GoogleScanStaging.stage` never calls `ScanSessionClaims.claim`; `ImportScanWorker.enqueue` only claims it later, at
  hand-over. A Retry during the copy enqueues `import-scan-<id>` with the partial photos (`KEEP` then drops the
  staging's own enqueue), and the worker deletes the whole session afterwards, including the later copies. A Discard
  during the copy deletes the folder under the copier. Sources stay in the gallery.
  Fix: claim `session.name` from `mkdirs` until `handOn` returns.
- **m2. The "Clean up all pages" hint is out of date in all 6 locales.** `doc_clean_up_all_pages_hint` still says
  "Apply the two switches above to every page" (`values*/strings_document.xml:128/146`). There are now three clean-ups,
  and pen ink is carried (`PageEditor.kt:114`). Reword to "Apply the clean-up choices above to every page".
- **m3. The ink hint over-promises.** `r5_ink_hint` says only black and grey print stays. Thin blue or red printed
  text (headings, links, logos, red "PAID" stamps) also passes the 4 % blob limit and gets lifted, and so does a pink
  highlighter (hue 165-179, S>100). Add "Blue or red print may be lifted too; check the preview." Add a test that
  records what happens to a red heading.
- **m4. Ink removal peak memory at 12 MP (plausible).** Rough peak: the HSV copy (36 MB), CV_32S labels (48 MB), six
  8-bit masks (~72 MB) and `filledFull` (36 MB), on top of the page itself. Release `hsv` and `part` right after
  `inRange`, run `connectedComponentsWithStats` on a mask at about 2000 px, and release `labels` before the fill. It
  should be checked on a 3-4 GB phone during a multi-page export.
- **m5. The selected stamp is an index, so it can point at a different entry.** `FillScanEditor.kt` `tap()`
  (`entry.tick -> viewModel.remove(hit)`) and `setText` with blank text both remove an entry without resetting
  `selected`. Removing an earlier entry shifts the indices, so the stamp controls, drag, ± and Delete then act on
  another stamp, or on nothing. Fix: set `selected = -1` (or shift it down) on every removal, or select by identity.
- **m6. Initials privacy wording.** `r5_stamp_initials_hint` says "Kept on this phone only". But
  `data_extraction_rules.xml` allows `sharedpref` in device-to-device transfer, so `fill_scan_stamps.xml` moves to a new
  phone. Cloud backup is excluded, and nothing is logged. Either exclude that file from `<device-transfer>` or reword to
  "Not uploaded anywhere". Also, `getSharedPreferences` is read on the main thread when `FillScanViewModel` is created
  (StrictMode disk read).
- **m7. Tool page navigation.** Opening options clears `toolPageId`, so Cancel on the options page (or on the unlock
  password prompt) goes back to the Tools grid, not to the file step. Merge's `chosen` is `remember`, not saveable; it
  resyncs through `SideEffect`, so it is harmless today but fragile.
- **m8. Reference files are not updated.** No `.md` changed in the range: `AUDIT_FINDINGS.md` (R332 #35 and W-items),
  `BUILD_AND_TEST.md` and `AGENT_HANDOFF.md`. There are no device-check entries for the UI changes (W4-B, W4-C, W8-B,
  W8-E, W5-B), which `CLAUDE.md` requires.

## Checked and fine

- **JSON compatibility.** `"ink"` is written only when not `NONE` and read with a `NONE` default
  (`JsonCodec.kt:78,95`), so old pages and downgrades are safe. `FillEntry` decode accepts the old six-part form
  (`FillScanViewModel.decode`).
- **Pen ink and undo.** Undo snapshots whole pages, so the new field goes with them. `isNeutral` and `changesPixels`
  include `penInk`. "Clean up all pages" carries the ink choice (`PageEditor.kt:114`). The camera review cannot set
  pen ink, so the review cache key (`CameraScannerParts.kt:424`) is unaffected.
- **Gallery happy path.** Picker URIs are read straight away into app storage, and sources are never deleted. The
  100-image limit is kept. Free space is checked before and after each photo. The default filter and Enhance are applied
  (`settings.newPageFilter`/`newPageAdjustments`). `ImportScanWorker` deletes the session on success (line 203), and
  unique work with `KEEP` prevents a double import. If staging fails after some pages were copied, those pages are kept
  under "Unsaved scans" with Retry. Decoding and EXIF use the same `createDocument` path as before.
- **Stamps.** Coordinates are in display space, and the page sizes come from `Shape.displayWidth/Height` (rotation-
  and CropBox-aware). Cross and dot are drawn through `shape.toUser`, so they work on turned pages. Date and initials go
  through the existing embedded-font text path, so they are searchable. Resize is bounded to 10-96 pt and kept on the
  page. Initials are capped at 6 characters, are not logged, and are excluded from cloud backup.
- **Folder suggestion.** It only returns a name from `folders` (closed locked folders are left out by the caller), and
  samples from folders that are not offered are dropped. It never creates a folder. The read is bounded to 300 summaries
  on `Dispatchers.IO` (`DocumentCatalog.loadOtherSummaries`). `showFolderSuggestion` checks the folder again against
  `folders`.
- **Diagnostics.** Only hardware facts, the Play services status and the HD switch are reported. Camera and package
  lookups are each wrapped in `runCatching`. The report is built on `Dispatchers.IO` (`Support.kt:79,163`).
- **Tool pages.** All six tools reach their options flag (`PdfToolsUiState.kt:153-161`). The protect and unlock password
  flows still go through `askPassword`. The `page_numbers` chooser goes through `launchTool` to the page. `toolPageId` is
  in the Saver, so it survives rotation.
- **Edit PDF.** Strike-through, wrap, Styles and Typography are behind "Show more formatting" (only while a selection is
  active). Colour is the toolbar's "A" button. Delete is one tap: a blank-text edit (or dropping a new box) that undo
  reverses.
- **Strings.** All five `strings_r5_*` files have the same keys in all 6 locales, and the `%1$s` placeholders match.
