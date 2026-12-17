# Review, UX round 2 (`880ef717..3ee6ff1e`, 19 commits), 2026-12-17

Independent read-only review. No Gradle, no device, no edits apart from this file. Each finding was checked against the
code at `3ee6ff1e`; "plausible" means that the code allows it but it was not run.

**Verdict: NO-GO as it stands, GO after N1 and R1 are fixed** (each is a few lines). Nothing in the security and backup
work blocks the release.

## Major

### N1. The notification permission is never asked on Android 13+ (regression, confirmed by reading the code)
`app/src/main/java/com/example/scanpro/ui/ScanProApp.kt:444-452`. The `LaunchedEffect(notificationsAskDue)` sets
`askedThisSession = true` before `delay(400)`. That write recomposes the scope, `notificationsAskDue` becomes false, the
effect's key changes, and Compose cancels the old coroutine while it is in `delay`. So `notificationsAskOpen = true` never
runs, and `FirstRunHints.markSeen` has already recorded the ask as done. This bug was already in the old code (`bb5ae574`)
but did no harm, because the first-run screen also asked. Since `09353a97` the first-run screen asks for the camera only,
so new users on Android 13+ are never asked. The rating ask further down sets `askedThisSession` after its delay, which is
the correct order. `FirstRunFlowTest` tests only the pure `notificationsAskDue()` and the dialog, never the effect.
**Fix:** `if (due) { delay(400); askedThisSession = true; markSeen(...); notificationsAskOpen = true }`, with nothing
that suspends after the first write. Also make `notificationsAskOpen` a `rememberSaveable`: with `remember`, a relock
while the dialog is open drops it, and the ask is already marked seen. Add a Robolectric test that drives a save, closes
the sheet, advances the clock and asserts the dialog.

### R1. The review Undo chip after "Rotate all" puts a crop that was not rotated on a page that was
`scanner/ui/ScanReviewScreen.kt:561-578` (`rotateAll`) against `:505-515`. `rotate()` turns `settled` and `undoTo`
(`:548-549`), but `rotateAll()` turns only `quads[k]` and `snapshot`. The current page's `liveLook` changes, the effect
treats that as a user change (`undoTo = settled`, the outline before the turn), and the chip appears for 5 s. Tapping it
writes the unrotated quad back while the photo's EXIF stays turned. For any page with a detected (not full-frame)
outline, the crop then sits on the wrong part of the page, and Save would keep it. **Fix:** in `rotateAll`, when
`uri in turned`, turn `settled`/`undoTo` exactly as `rotate()` does (or set `settled` to the new look and clear `undoTo`).

## Minor

- **R2. After a single Rotate while the chip is showing, the chip stays until the next change.** `ScanReviewScreen.kt:505-515`.
  The rotation changes `liveLook` and restarts the effect, which returns early (`before == now`) and never reaches
  `delay; undoTo = null`. Undo still goes to the right state. Fix: clear `undoTo` in `rotate()`, or run the timer when
  `before == now && undoTo != null`.
- **R3 (plausible). Changes the app makes by itself, after the review is open, raise the chip.** Background writes such as
  `CameraScannerScreen.kt:641` (auto WHITEBOARD filter) and `:1348` (curved book outline) change `liveLook` with no user
  action, so the chip offers to undo them. Fix: move `settled` on without setting `undoTo` for those writes (for example,
  a "system change" counter).
- **R4. "One undo per burst" covers every change made less than 5 s after the one before.** A crop drag, then 4 s later a
  filter: one tap undoes both. That matches the comment ("timer restarts with each change"), but the owner should know it
  is not "the last change". If it should be the last gesture only, end a burst when the kind of change differs.
- **I1. ID retake front/back: a narrow crash window can leave a duplicate page (plausible).**
  `CameraScannerScreen.kt:1963-1971`. `restoreIdSides` moves both sides into the session folder, then the composite is
  removed with `deleteInBackground`. If the process dies before that delete, a resumed scan has the sides (listed in
  `pages.txt`) plus the stray composite (appended as an unlisted photo): 3 pages. Delete the composite synchronously
  (on IO) before `pages.clear()`, or rename it into `id_sides/` first. The side order itself is sound: `order.txt` is front
  first, moves are all-or-nothing, older sessions without `order.txt` hide the option, and recomposing goes through
  `finishScan`. No side can be lost or swapped.
- **I2. Retake front/back is asynchronous with no guard.** Done/Save tapped in the same instant could save while
  `pages` is being swapped (plausible, a very narrow window). Set `scanState.processing = true` around the launch.
- **S1. Share-wait state is `rememberSaveable`.** `feature/document/ScanSavedSheet.kt:205`. After process death or a
  relock/unlock, `waitingToShare = true` comes back and the share sheet opens by itself 0-10 s later with no tap.
  Nothing leaks: while locked the sheet is out of composition, and the PDF is atomic (`readScanText` builds it beside the
  old file and renames it; `setTextReading(false)` comes after `ensurePdfNow`). Use `remember`. A double share needs the
  10 s timer and the text landing in the same frame (negligible). The ViewModel's `textRunSeen` cannot leak (a plain
  field). With text pending and no worker run seen, "Reading text…" stays and every Share waits the full 10 s (bounded).
- **L1. "Immediately" relocks after every trip out of the app**, including the system file/folder pickers, Share and a
  recreation for configuration changes not in the manifest (font size, density). Results are still delivered
  (`onActivityResult` comes before the next frame), so no data is lost, only an extra unlock. Say so in the option's
  text, or exempt `isChangingConfigurations`.
- **L2. Folder locks follow a hidden choice.** `AppViewModel.kt:261-265`. `folderLock.relockAll()` now uses Lock after
  even with app lock off, where the row is hidden (`SettingsPrivacyPage.kt` shows it only `if (appLock)`). A user who
  chose 15 min, then turned app lock off, gets locked folders that stay open 15 min with no visible setting. Use
  `DEFAULT` for folders when app lock is off, or show the row whenever a folder lock exists.
- **B1. A restored tool result can replace a file (race, plausible).** `data/DocumentImporter.kt:318-323`.
  `freeName()` then `renameTo()`: `rename(2)` replaces a target that appeared in between (a tool finishing at the same
  moment). Use `File.createNewFile()` on the free name first, or a link-and-unlink step, to claim it.
- **B2. `.restoring_*` partials are never swept.** A kill mid-copy leaves them in `filesDir/tool_results`. They are
  hidden from the list and left out of backups, but they take space for good. Add `.restoring_` to a start-up sweep.
- **B3. Bundles are split by bytes only.** `MAX_ENTRIES = 20_000` (`EncryptedDocumentPackage.kt:202`), so a 256 MB
  bundle of more than about 19,999 small files cannot be restored (BackupTooLarge). Also cap files per bundle (for
  example, 5,000).
- **B4. Restoring the same backup twice duplicates name clashes.** "x.pdf" saved as "x (2).pdf" the first time becomes
  "x (3).pdf" the second time, because only the same name is compared. Compare bytes against `name (n)` too.
- **B5. Restore copies between two folders on the same disc.** `item.file.copyTo(partial)` from cacheDir to filesDir
  needs a second copy of the space. `renameTo` first, with copy as the fallback.
- **H1. The Home backup card can flash for existing users who already back up.** `LibraryViewModel.kt:186`. `lastBackupAt`
  starts at `0L`, so until DataStore emits, `setUp` is false and the card shows (3+ documents, no schedule). Use a nullable
  initial value and show nothing until it is known. `ScheduledBackupStore(context).state()` is also read in composition
  on the main thread.
- **E1 (plausible). Edge hints are measured on the analysis frame, not on the cropped preview** (FILL_CENTER). A page
  cut off on screen may not touch the frame's edges, so no hint is given. `talkBackOn` is read once per screen.
- **T1. Newly unused strings, left in all 6 locales** (lint UnusedResources warnings): `tools_result_kept_note`,
  `ui_permissions_body`, `tools_most_used`, `tools_organizer_drag_hint`, `settings_notifications_off_body`,
  `ui_permission_notifications_title` (used only in tests now). `DocumentRepository.importEncryptedBackup` is dead code.

## Strings and glossary

- Format arguments, plurals (`other` present) and keys of all 12 new `strings_ux3_*.xml` files and the 5 changed files
  match across values, hi, kn, ml, ta and te (checked by script). No missing or extra keys.
- **G1 (minor, wording): "Your results" is still used after the rename to "Made with tools"** (`tools_results_title`,
  `phone_files_processed`):
  - `values/strings_ux3_result.xml:4` `ux3_result_saved_in` "Saved in Your results" (and its comment, and the
    `ToolResultDialog.kt` comment that says the list "is called Your results in Files too": no longer true);
  - `values/strings_edit_session.xml:14,19,22,24,25,26`;
  - `values/strings_tools.xml:494` (now unused) and `:541` `hint_tool_edit_pdf`;
  - `values/strings_hints.xml:10` (comment);
  - the five translations of these.
  Related: `toolbackup_ux3_file_name` "Tool results" and `toolbackup_ux3_restored` "tool results restored" use a third
  term; `lib_quick_pdf_tools`/`tip_tools_action` "PDF tools" against the tab now called "Tools".

## Checked, no problem found

- **Lock after.** Default 30 s for existing users (`fromStored(null)`, and the `stateIn` initial value). Unknown or
  damaged stored values become 30 s. It uses `elapsedRealtime` (changing the clock does nothing). Process death and reboot
  lock, because the unlocked state lives only in memory. Recents/onStop are counted. Rotation and uiMode are in
  `configChanges`. The setting can be changed only when unlocked.
- **Half-finished imports.** A folder is listed only with `.importing`, no `.deleting`, no DB record (bin included) and
  1 h untouched (`newestChange` includes the marker and the folder's own mtime). A running import or restore always
  touches its folder; the record is saved before the marker is cleared. Everything is checked again just before each
  delete, and the user confirms first. Scan sessions never carry the marker.
- **Tool-results packages.** The same envelope, key, chunked AES-GCM and temp-then-rename as documents. v1 document
  packages still take the old path (`kind` empty). An older app given v2 fails on `getJSONArray("pages")` with "could
  not decrypt", cleans up and makes nothing. Unknown kind or a newer version gives "newer version". Entry paths stay
  inside `outDir`, and names are reduced to plain names. Free space is checked on export and restore (4x). Decrypted
  `restore_*` folders are swept by `CacheCleaner`. Nothing overwrites, apart from the race in B1.
- **Tools landing.** No references to `MOST_USED_TOOL_IDS` remain. Labels are only display text, and TalkBack still reads
  the full title.
- **Organise selection.** Selections are kept by original index, so drag, undo and rotation keep them valid. Delete
  toggles keep/remove. Extract keeps order and turns, by design. Back clears the selection first.
- **Result dialog.** Stacks at fontScale >= 1.5, with each button at least 48 dp.
