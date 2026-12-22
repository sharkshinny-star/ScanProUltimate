# Review 2 (UI, gestures, review fixes): `0c003034..f3ea7716`

Read-only review of the checkout at `f3ea7716`. Nothing was built or run; every finding was read in code, none was
reproduced. Paths are under `app/src/main/java/com/example/scanpro/`. Items already listed as open under R360-R362 are
left out.

Counts: Blocker 0, Major 1, Minor 6.

## Major

### 1. Remembered "Images (JPG)" is applied to scans that have no way to change it back
- Where: `scanner/ui/CameraScannerScreen.kt:906-913` (applies `LAST_SAVE_AS_IMAGES_KEY`), `:1137-1141` (the picker
  gate in `saveReviewed`), `:1252` (fast save calls `saveReviewed()`), `:2248` (the format choice is hidden when
  `reviewViaGoogle`).
- What goes wrong: after Images is chosen once in a Save step, every later new scan starts with
  `scanState.saveAsImages = true`. Two paths then have no format control:
  - Google AI Scanner pages: `onSaveAsImagesChange` is null, so the Save step shows no format cards and the summary
    line leaves the format out, yet Save opens the system folder picker. Cancelling it saves nothing
    ("no folder chosen"), every time.
  - Fast save (Check pages before saving is not Always): the camera's Done opens the folder picker with no review
    shown. Cancel saves nothing and leaves the user on the camera.
  Before this range `saveAsImages` always started false, so neither path could reach the picker. The scan is not
  lost, but it cannot be saved as a PDF until the user finds the Save step of an ordinary reviewed scan and switches
  back.
- Fix: apply the remembered format only where the choice is offered (skip when `reviewViaGoogle`), and in
  `saveReviewed` ask for a folder only when the review's Save step was on screen for this scan; fast save always saves
  a PDF. Add a test for each path.

## Minor

### 2. Move "Undo" says "Move undone" but does nothing when the target is a closed locked folder
- Where: `feature/library/LibraryViewModel.kt:374-401` (`moveToFolder`, `moveBack`), `data/DocumentCatalog.kt:100-107`
  (`setFolder` joins an existing folder of the same name, any case), `core/ui/FolderPickerDialog.kt:91-94` (a typed
  name is accepted).
- What goes wrong: typing the name of a locked, closed folder in the Move dialog moves the document into it (it leaves
  the list). The message offers Undo; `moveBack` skips every document whose current folder is hidden, and the queued
  operation still shows `lib_msg_move_undone`. The document stays in the locked folder while the app says it is back.
- Fix: in `moveToFolder`, offer no Undo (or refuse the move and say why) when `FolderLock.hides(hidden, folder)`; in
  `moveBack`, show the success message only when at least one document moved.

### 3. Undo of a removed page stays live while Save runs, and the restored page is not saved
- Where: `scanner/ui/ScanReviewScreen.kt:317-348` (`removePage`, Long snackbar), `scanner/ui/CameraScannerScreen.kt:1142-1143`
  (`inputs = pages.toList()` snapshot at Save).
- What goes wrong: swipe a thumbnail up (or Delete), tap Save, then tap Undo on the still-showing "Page n removed"
  message. The page goes back into `pages` after the save took its snapshot, so the saved document is without it, and
  the session's files go when the save completes. The window is short (the save's crop step), but Undo then reports a
  page that is silently lost.
- Fix: dismiss `reviewSnackbar.currentSnackbarData` when `blocked` becomes true (a `LaunchedEffect(blocked)`), and
  ignore `ActionPerformed` while blocked.

### 4. A thumbnail can stay lifted and faded when its swipe is cut short
- Where: `scanner/ui/ScanReviewParts.kt:330-338` (the `pointerInput(canRemove)` loop).
- What goes wrong: once a swipe up has started (`swipingKey = key`, `swipeUp < 0`), the loop leaves without
  `settleBack()` when the pointer's change is missing from an event (`?: break`), and the whole block is cancelled
  without clean-up when `canRemove` changes mid-gesture (a rotation or the save starting, or another page's removal
  leaving one page). `swipingKey` and `swipeUp` are then never reset, so that thumbnail stays shifted up and
  part-transparent until it is swiped again.
- Fix: wrap the gesture in `try { ... } finally { if (started && swipingKey == key) settleBack() }`, and reset both in
  a `LaunchedEffect(canRemove)`.

### 5. Rename in place: a tap elsewhere neither saves nor cancels the typed name
- Where: `core/ui/InlineRenameField.kt:72-96`, `feature/library/LibraryScreen.kt:481-486`.
- What goes wrong: the field ends only on Done, the tick, Back, or loss of focus. A tap on another row does not take
  focus from a text field in touch mode, so it opens that document (or a swipe bins it) while the rename is still
  open; the typed name is not saved. The rename dialog this replaced was modal. Hardware-keyboard users also cannot
  reach the tick: moving focus to it cancels the rename (`onFocusChanged` -> `finish(null)`).
- Fix: while `renamingDocument != null`, put a full-screen tap catcher behind the row that calls `finishRename` with
  the current text (or null), and commit rather than cancel when focus moves to the tick.

### 6. The summary line can change after it was read: the remembered folder arrives late
- Where: `scanner/ui/CameraScannerScreen.kt:906-913`.
- What goes wrong: the remembered folder is applied only when `folders` first contains it, in a `LaunchedEffect`
  that is not tied to the review being shown or to `processing`. If the list arrives after Save was tapped,
  `scanState.documentFolder` changes during the save and the document goes to a folder the summary line did not show
  (`:1181` reads it at the end of the save); if it arrives never, the scan is saved outside any folder with no word
  that the remembered one is gone. Narrow in practice (the list normally loads before the first photo), not excluded
  by the code.
- Fix: do not apply while `scanState.processing || scanState.completed`; mark `saveDefaultsApplied` once the folder
  list has loaded without the remembered name.

### 7. An unrestricted copy is left in the cache when the "Share anyway?" question is lost
- Where: `feature/viewer/ViewerShareSheet.kt` (`var unrestricted by remember { ... }`, `UnrestrictedShareDialog`).
- What goes wrong: when the limits cannot be put on a copy of a restricted PDF, the copy waits in plain `remember`
  state. A rotation or leaving the viewer drops the question without running Cancel's `file.delete()`, so a copy
  without the source's limits stays in the cache until the hourly sweep (if its name matches a swept prefix).
- Fix: delete the file in a `DisposableEffect(file) { onDispose { if (stillPending) file.delete() } }`, or keep the
  path in `rememberSaveable` so the question returns.

## Checked and found sound (no finding)

- Double tap on Save: `saveReviewed` returns while `processing` or `completed` (`CameraScannerScreen.kt:1136`).
- Remembered folder: only a folder in `saveFolders`, which leaves out closed locked folders (`AppViewModel.kt:118`);
  never applied to a scan started inside a folder, a retake, an append or a resumed scan.
- Swipe to bin: distance only, same call as the sheet (`moveManyToTrash`, which skips hidden folders and offers Undo);
  off while selecting and while renaming; TalkBack custom actions for all three; width 0 and empty action lists are safe.
- Locked folders: rows of a closed locked folder are not in the list, so no swipe, preview card or rename can reach
  them; a folder closing while a card or sheet is open removes the row and its dialog with it.
- Rename: blank refused, trimmed, 120 characters, same-name allowed and said, queued behind a running job.
- `PreviewedBackHandler`: `onBack` runs only when the gesture completes; Organise still asks before discarding.
- `ReviewZoom`: scale kept to 1..5, no division by zero, offsets bounded for a zero-size box.
- `animateItem` keys in Files and on the review strip are unique (document id, page Uri).
- Restricted-PDF share: limits read before any copy; a failure shares nothing; protected copies are locked again.
- No new `core.ui` import in `scanner` in this range; `SelectionActionBar` and the saved sheet use fixed sizes.

## Not covered

Organise chrome, viewer menu groups, Phone files, Settings and Tools-tab changes were only skimmed (diff headers and
back handlers); `IdShare` date masks were read for logic but no OCR input was tried.
