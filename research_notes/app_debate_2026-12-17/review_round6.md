# Review round 6: unpushed changes `2c15053b..HEAD` (2026-12-18)

Reviewer: independent read-only review (no edits to code, no Gradle, no device). Ten commits: `746b3c3e` … `82a45ae0`.
Every finding was checked against the code at HEAD; ones that depend on platform timing or OEM behaviour are marked
"plausible". Nothing here was measured on a phone.

## Verdict

**Go** for pushing. No high or medium-severity defect found. The app lock change keeps "restart always locks" (lock state
is in-memory in `AppViewModel`, `_sessionUnlocked = MutableStateFlow(false)`), and the exemption only keeps an unlocked
session open; it cannot unlock one. Findings 1-2 should be fixed or recorded as accepted risks in `AUDIT_FINDINGS.md`
before the L1 item is closed. The others are low-severity or nits.

## Findings (most severe first)

### 1. Low-medium (security, plausible): a screen-off can be forgotten when the stop counts as an own trip
- Where: `RelockClock.kt` `stopped()` (the `if (ownLaunch) { ownTripAt = nowMs; screenWentOff = false; return }` branch),
  `MainActivity.kt` `onStop` / `screenOffReceiver`.
- Scenario: the app starts a translucent or dialog-style activity (runtime-permission dialog, share chooser, photo-picker
  sheet). These only pause `MainActivity`. The user presses Power within 3 s (`OWN_LAUNCH_STOP_WINDOW_MS`).
  `ACTION_SCREEN_OFF` is usually delivered before the activity's `onStop`. `onScreenOff()` sets `screenWentOff = true`,
  then `onStop` arrives as an own trip and `stopped(ownLaunch = true)` sets it back to false. If the phone is woken within
  60 s, the app opens without asking again, even on "Immediately". The phone's own keyguard still applies, and the
  window is 3 s plus 60 s, so the exposure is small. It does break the documented promise that screen off always locks.
- Minimal fix: in `onStop`, treat the stop as an own trip only while the screen is on:
  `val ownTrip = ownLaunches.stopIsOwnTrip(now) && getSystemService(PowerManager::class.java).isInteractive`.
  Alternatively, clear `screenWentOff` when a launch is recorded, not in `stopped()`. Add a `RelockClockTest` case for
  "screen off, then own-trip stop".

### 2. Low (security trade-off, confirmed by design): a hidden leave inside an own trip gives up to 60 s, and folder locks follow it
- Where: `RelockClock.started()` returns false before the relock check; `AppViewModel.onAppStarted` then skips
  `folderLock.relockAll()` as well.
- Scenario: the user taps Share or Browse, presses Home inside the picker (or switches to another app from Recents),
  and comes back within 60 s: no unlock is asked. The same applies to locked folders. With the app lock off, folders
  relock after `LockAfter.DEFAULT` (30 s), so an own trip stretches that to 60 s. Process death during the trip still
  locks (new `AppViewModel`). Deep links or notification taps arriving during an own trip are covered by the same 60 s.
- Fix, or accept: record it as an accepted risk in `AUDIT_FINDINGS.md` (L1). If you want it tighter, cap the exemption
  with `min(OWN_TRIP_MAX_MS, max(timeoutMs, 15 s))`, and never exempt folder relock (`relockAll`) when the trip was
  longer than the folder timeout.

### 3. Low (functional, plausible): the share sheet, photo picker and permission dialog may not get the exemption
- Where: `OwnLaunchTracker.stopIsOwnTrip` (3 s window).
- Scenario: the chooser (and on many versions the photo picker) is translucent, so `MainActivity` stops only when the
  user picks a target, often more than 3 s after the launch. That stop counts as a normal leave, so "Immediately" still
  asks again after a share. This fails safe (locks more), not open. Note it on the device-check list so nobody reads
  L1 as "share never relocks".

### 4. Low (tool pages, plausible): `returnToolPage` can be left stale and reopen a tool page later
- Where: `PdfToolsScreen.kt` unlock notice, "View PDF" button (`clearUnlockNotice(); onOpenPdfViewer(...)`, about line 1148);
  organiser `onOpenTool = { …; openTool(other, uri) }` (about line 1431); the `toolReady` entry (about line 471) does not clear it.
- Scenario: Unlock page → pick an unprotected PDF → notice → View PDF. `returnToolPage` stays `"unlock"`. A later
  options dialog reached through `toolReady`/`openTool` (not `launchTool`, `openRequest` or `ToolUseRequest`, which
  clear it) is cancelled, and `backToStartPage()` opens the Unlock page with `selectedTool` switched. A second case:
  Organise page → organiser → open Rotate → Cancel lands on the Organise page. That is arguably right, but it is not
  what the Rotate options promise.
- Cancel cannot loop: `backToStartPage` clears `returnToolPage`, so a second Cancel goes to the grid. No case found
  where a page reopens over a running job: successful editor saves close through `settleEditorSave`/`viewModel.close`,
  not through `onClosed`, and `LaunchedEffect(toolRunning)` clears the mark.
- Minimal fix: `ui.returnToolPage = null` in the View PDF branch and at the top of `openTool(tool, uri)` when
  `tool != ui.returnToolPage`.

### 5. Low (layout, plausible): the shared bottom-bar size only ever shrinks, and does not reset on width change
- Where: `ScanProBottomBar.kt` `remember(fontScale, locales) { mutableFloatStateOf(1f) }`; `FitText` shrinks
  `sharedScale` but never grows it.
- Scenarios:
  (a) The selected label is Bold, so the first time a long tab (Tamil Tools or Settings) is selected it may overflow and
  shrink the shared size. All five labels then jump smaller on that tab switch.
  (b) The manifest handles `orientation|screenSize|smallestScreenSize`, so rotation, split screen or a fold/unfold do
  not recreate the activity. The scale fitted to the narrowest width stays after the bar gets wider.
  Locale changes are handled (the key includes `locales`), and a font-size change recreates the activity, so both
  reset correctly.
- Minimal fix: add the bar's width to the key (`LocalConfiguration.current.screenWidthDp`, or `maxWidth` from a
  `BoxWithConstraints`), and fit against the Bold weight for every label so selection cannot change the size.

### 6. Low (readability): Files segment labels can reach half size
- Where: `LibraryScreen.kt` segment label `FitTextLines(..., minScale = 0.5f)` on `labelLarge.cappedFontScale()`.
- The floor is 14 sp × 1.3 × 0.5 ≈ 9.1 sp at the 130 % cap, and 7 sp at 100 % if a label ever fails to fit (for
  example, one long word with no break point). That is below a readable control-label size, especially in Tamil script.
  The 200 % test case shows the cap working, but the floor is the risk.
- Fix: use `minScale` 0.65 to 0.7 (the `FitTextLines` default is 0.7), and if Tamil still breaks at 200 %, allow 3 lines in the
  segment, which has a fixed height. Record a device check.

### 7. Low (data, plausible): a late `review.json` write can race the folder delete and leave an orphan folder
- Where: `SessionReviewWriter` (single-thread executor) and `CameraScannerScreen` dispose (`Thread { sessionDir.deleteRecursively() }`).
- Scenario: a debounced write already queued on the executor runs while Discard (without Undo) deletes the folder on
  another thread. `writeSessionReviewState` passes `isDirectory`, `deleteRecursively` removes the children, then
  `review.json.tmp` appears and the `rmdir` fails. Result: a folder containing only `review.json`, holding the typed
  document name. It is not listed (no photos) and `CacheCleaner.sweepSessions` removes it after a day. No photo or
  edit is applied anywhere. This is a privacy and tidiness issue only.
- Minimal fix: run the session delete on `SessionReviewWriter`'s executor (so it is ordered after pending writes), or
  re-check `session.isDirectory` after the rename and delete the file if the folder is gone.

### 8. Nit: `review.json` is read on the main thread
- `CameraScannerScreen` `remember(resumeSessionId) { lazy { readSessionReviewState(...) } }` reads the file during
  composition. The file is small, so this only matters under StrictMode. It can stay as it is.

### 9. Nit: the commit message says 19 strings; the diff removes 20 names
- `e35a1b9d` removes 20 distinct names from `values/`. All are also gone from hi, kn, ml, ta and te.

## Checked and found sound

- **App lock L1:**
  - Every launch path is covered: `startActivity` goes through `startActivityForResult(…, options)`; result
    launchers use `ActivityCompat.startActivityForResult` and `startIntentSenderForResult`; permissions go through
    `ActivityCompat.requestPermissions` and the delegate. A launch that throws clears the mark (`launchFailed`).
  - A launch that returns without stopping clears it in `onResume`.
  - A stale mark expires after 3 s.
  - Configuration recreation is skipped only through `isChangingConfigurations`. A configuration change of a
    background activity relaunches it without a second `onStop`, so it cannot skip a lock.
  - The screen-off receiver is registered in `onCreate` with `RECEIVER_NOT_EXPORTED` and unregistered in `onDestroy`;
    no leak. System broadcasts still arrive: on API 33+ as a protected broadcast, below that because the system uid
    holds the `DYNAMIC_RECEIVER_NOT_EXPORTED` permission.
  - The permission delegate is a stateless static object, so it does not leak the activity.
  - A restart always locks.
- **review.json:**
  - Writes go through a temp file and a rename (atomic replace), and are never made into a missing folder
    (`writeText` does not create parents).
  - The reader tolerates bad input: bad JSON gives null, and bad fields are dropped (including path names and partial
    outlines).
  - Keys are UUID file names, and a retake writes a new `raw_<uuid>.jpg` and removes the old entries, so stale edits
    cannot attach to a different photo.
  - The ID composite and book halves are mapped by name and kept whole on Save now.
  - Sessions without the file take the old path.
  - `cropsOf` keeps blank entries as null only when `detectCrops` is set. The only other sender of that flag sends an
    empty crops array, so older queued requests behave as before.
- **Backup B3-B5:**
  - The file cap only starts a new bundle and never drops a file.
  - Skip-identical compares length and every byte with each candidate, so a file with different content is never
    skipped. A user name like "Invoice (2024).pdf" only widens the candidate set.
  - `moveOrCopy` copies when the rename fails. If placing the file fails after a successful move, only the staged
    copy, which was going to be deleted anyway, is lost; the backup itself is untouched.
- **Tool pages:**
  - Every new `PAGE_TOOL_IDS` entry has a `pickKindFor`, a `startActionLabelRes` and an options path.
  - Browse and recent picks close the page (`startPageDone`).
  - The password, unlock-notice, form-without-fields and blank-pages paths return to the page once.
  - Compare and Batch accept 1 file (Compare then fills its second slot). Merge needs 2.
  - Repeat and "Continue with" do not pass through the page.
- **Removed strings:** no references in code, XML, tests or scripts. `UserFacingException.fromStorable` looks names up
  with `getIdentifier`, but falls back to the stored text when the id is 0.
- **Document page:** the height floor is 100 dp only above 130 % font, and 170 dp otherwise.
