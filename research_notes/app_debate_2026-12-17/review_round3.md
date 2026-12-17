# Review, round 3 (66a5da3c..2c1f7df4, 8 commits, unpushed)

Read-only code review on 2026-12-17. No Gradle, no device: nothing here was run. `BUILD_AND_TEST.md` has no result
recorded for these commits, so the tests named in the commit messages were not checked here either.

**Verdict: no-go as it stands. Go once M1 and M2 are fixed (both are small).** Everything else can follow.

## Major

### M1 (W3-D): a tool sent to the background is cancelled without a word when the user presses Back on Tools
- Where: `feature/tools/ProcessingOverlay.kt:117` (the overlay's `BackHandler`), `ToolProgressHost` (~l.310: the
  overlay is not drawn once `minimised`), `PdfToolsScreen.kt:168` (`hiltViewModel()`, so the VM belongs to the Tools
  back-stack entry), `PdfToolsViewModel.kt:382` (the job runs in `viewModelScope`), `onCleared` (~l.907).
- What happens: the user taps "Keep using the app", stays on the Tools tab and presses system Back. No `BackHandler`
  is composed any more, so the Tools entry is popped and not saved. Its ViewModel is cleared and `viewModelScope`
  cancels the merge or compress. `onCleared` sets `_minimised = false` before the cancel path runs, so the
  "cancelled" message is skipped too. The banner just disappears.
  - The same happens when the user goes to Home with the bottom bar (Tools is saved there, so that part is fine) and
    then presses Back on Home: the activity finishes and every ViewModel is cleared.
  - Before W3-D, Back opened the confirm-stop dialog, so this is a regression. The feature also invites the user to
    leave the screen.
- Fix: in the Tools route, add `BackHandler(enabled = minimised && running) { navController.navigateToTopLevel(HOME) }`
  so Tools is saved, not popped.
  - In `onCleared`, if a minimised job is still active, post a "<tool> stopped" message or notification before
    cancelling.
  - Longer term: run background tools in an app-scoped owner (OperationRunner), not in `viewModelScope`.
- Needs a device check.

### M2 (W3-C): the Saving screen says "Your scan could not be saved" for a scan that was saved
- Where: `SavingScanScreen.kt` `savingScanState` (SAVED comes only from the in-memory `openWhenIdleRequest`; "all
  runs finished" means FAILED), and `ImportScanWorker.kt:128-131` and `:133-141`.
- Scenario (a): the user leaves the app (Home button) while on the Saving screen. The work finishes in the background,
  but the shell's collector is paused, so the announcement is not consumed. The low-memory phone then kills the
  process. When the user returns, the navigation state is restored on Saving. `openWhenIdleRequest` is null in the new
  process and the WorkInfo is SUCCEEDED, so the screen shows FAILED.
- Scenario (b): the worker reruns after a kill between `ImportDoneMarker.write` and WorkManager recording success. It
  takes the marker path, or the "photos unavailable" path if the session folder was already deleted, and returns
  `success()` without announcing the document. The screen shows FAILED.
- In both cases the FAILED text sends the user to Unsaved scans, which lists nothing. The scan is safe, but the user
  is told it failed and may scan again.
- Fix: return `Result.success(workDataOf(KEY_DOCUMENT_ID to document.id))` in the success path, and in the marker
  path (`ImportDoneMarker.read` already gives the id).
  - In the ViewModel, map any SUCCEEDED run with a document id to SAVED and call `openSavedScan(id)`.
  - Show FAILED only when a run carries no id and the session has `SESSION_IMPORT_FAILED` (or an explicit "failed"
    output).
  - Add a test that restores the screen with a finished run.

## Minor

- **m1 (W6-B, plausible) `SettingsStore.kt:~335-365`: the cache can briefly go stale.**
  - `setFolderLocked` writes the cache directly, and the DataStore collector may then deliver an older emission that
    was already in flight. A folder just locked then reads as unlocked for a moment, and an undo save in that window
    writes `undo.json` for it.
  - If the `lockedFolders` flow ever throws, the collector dies and the latch never counts down. Every undo save for a
    document in a folder then waits 2 s on the single writer thread and is treated as locked.
  - Fix: `catch {}` in the collector and count the latch down on error. Drop the direct write, or ignore emissions
    older than it (a version counter).
- **m2 (W6-B) `DocumentStore.kt:94` with `UndoStore.kt:63`: "unknown" deletes saved undo history.**
  - Treating "not read yet" as locked is safe for privacy, but it runs `file.delete()`. A document in an unlocked
    folder, edited before the first read finishes, loses its saved undo history if the process then dies.
  - Fix: when unknown, skip the write and keep the file.
- **m3 (W3-C) `savingScanState`: the 10 s grace for "no run listed" can report FAILED when the hand-over is only slow**
  (cold WorkManager start on a low-end phone). The text then promises pages in Unsaved scans, where the session is not
  listed yet. It recovers to SAVING once the run is enqueued. Consider 30 s, or a "still preparing" wording.
- **m4 (W6-A) `BackgroundStopNotice.deliver`: the notice can be lost.** `canPost()` does not check the "failures"
  channel. If the user turned that channel off, the post is silently dropped and `markShown` still runs. Fix: check
  `getNotificationChannelCompat("failures")?.importance != IMPORTANCE_NONE`, otherwise fall back to the in-app message.
- **m5 (W6-A, plausible): `STOP_REASON_QUOTA` is counted as a battery stop.**
  - On Android 12+, an expedited job whose `setForeground` was refused (background start) can be stopped for quota or
    runtime on a long import, and the one-time notice then blames battery settings.
  - It is shown once only, so it is low harm. Consider leaving QUOTA out, or counting it only for non-expedited runs.
- **m6 (W6-C, flag for the owner): HD changes for existing users.** Existing users on phones with 3.3 GB of RAM or
  less who never touched the HD switch silently get HD off.
  - This is reasonable for out-of-memory risk, and a saved choice still wins.
  - But it changes behaviour for 3 GB phones that handled HD before. Mention it in What's new or the release notes, or
    apply the new default only to fresh installs.
- **m7 (W6-C) `CompatScanner.cannotOpen`: one failure blocks Google's scanner for a day.**
  - A one-off launch exception (a stale `IntentSender`) is remembered for 24 h in the process. Every Google tap then
    goes to the in-app camera, with no way to retry short of a force stop.
  - Expiry exists and the engine setting is not touched, so it can't block Google for ever.
  - Suggest remembering only `sender == null` (the memory refusal), a shorter window (about 1 h), or a "Try Google
    again" action.
- **m8 (W3-A/B): See all no longer opens the right list.**
  - `FilesSegmentRequest.openedList` is never set to true. `madeWithTools()` is always called with no argument, and
    `onSeeAllOpened` was removed.
  - `MadeWithToolsPane` keeps `showOpened` in `rememberSaveable(startOnOpened)`, so a later request could not change
    it anyway.
  - Home's Recent "See all" opens Files on whatever segment was last used, which can be On this phone.
  - Fix: add `FilesSegmentRequest.scans()` for Home's See all, and either wire `openedList` up properly (use
    `LaunchedEffect(startOnOpened)`) or remove it.
- **m9 (W3-A): old routes and a dead parameter.**
  - `PROCESSED` and `PHONE_PDFS` are still reachable. In Play builds (`!PhonePdfSource.available`), Home's phone-files
    entry opens `PHONE_PDFS`, and its Processed tile opens `PROCESSED`. That is a second, older Made with tools UI.
  - `LibraryRoute.onOpenProcessed` is now unused apart from a `remember` key.
  - The commit says builds without All files access get two segments, but `phoneFilesPane` is non-null for Files in
    every build, so there are always three.
  - Pick one: send Play builds to the segment and delete the routes, or document why they stay.
- **m10 (W3-B, plausible) `homeRecentMix`: duplicates can slip through.** It removes the duplicate only for `file://`
  opened URIs whose `uri.path` equals `file.absolutePath`. A result opened through a content URI or another path
  alias shows twice. Compare canonical paths, or the result's file name and size.
- **m11 (W3-A) `LibraryScreen` `datedEntries`: extra main-thread work.** It is recomputed on each page load in
  composition and builds about 3 `Calendar` objects per loaded document on the main thread. That is fine for hundreds
  of documents and measurable for thousands. Compute today, week and month starts once and compare longs.
- **Nits:**
  - `ux3_saving_hint` says the scan "opens when it is ready", but from a non-tab screen it is only announced.
  - `MetadataLock.checkMainThread` is a global static that tests toggle; reset it in `@After`.
  - A segment request that arrives while selecting switches away from the Scans selection; the segment buttons are
    disabled while selecting, but the request path is not.

## Checked and fine

- **W6-B, the lock itself:**
  - Every holder takes a non-suspending block: `commitPages`, `commitStructure`, `mutateDocument`, Catalog
    `deleteFolder` and `renameFolder`, and Trash `restore`. A suspend call inside one would not compile.
  - The work under the lock is database and file work only.
  - Lock order holds: PDF lock, then metadata lock, then `trashLock`. Neither the metadata-lock holders nor the trash
    paths take a PDF lock (`deleteDocumentFilesAndRecord` takes none).
  - All callers run under `withContext(IO)`. The main-thread check is `BuildConfig.DEBUG` only, so it cannot crash a
    release build.
  - "Unknown" counts as locked only for undo saving; no document is hidden and no other write is skipped.
- **W3-C, the save hand-off:**
  - Save cannot run twice: `resumed()` guards the button, the camera is popped, and the work is unique with
    `ExistingWorkPolicy.KEEP`.
  - Retry from the message re-enqueues (the old run has finished), and the screen goes back to SAVING.
  - Back leaves without cancelling, and `openSavedScan` pops Saving, so there is no back-stack loop.
  - The Google "Never review" path opens Saving from a tab only after the work is enqueued.
  - Unsaved scans and its Retry are unchanged.
- **W3-D, Keep using the app:**
  - There is still only one job at a time.
  - The banner's Stop goes to `cancel()`. A batch keeps the files it finished (C07); other tools clean up through
    `onNotKept`.
  - The ready message opens the Tools tab, and its result is restored there with the saved state.
  - `BackgroundTool` is cleared in `finally` and in `onCleared`, so nothing leaks.
- **W6-A, background survival:**
  - `RUN_AS_NON_EXPEDITED_WORK_REQUEST` is the right fallback when the quota runs out.
  - `getForegroundInfo` passes `FOREGROUND_SERVICE_TYPE_DATA_SYNC` on API 29+, matching the manifest's
    `SystemForegroundService` and the `FOREGROUND_SERVICE_DATA_SYNC` permission.
  - `setForeground` is inside `runCatching`.
  - The battery-settings intents are checked with `resolveActivity` and guarded against ActivityNotFound and
    SecurityException.
  - REQUEST_IGNORE_BATTERY_OPTIMIZATIONS is neither declared nor used.
  - Once-only rule: a `shown` flag, plus one in-app offer per process.
- **W6-C, the Google memory:** the engine setting is never written, and the memory expires after 24 h or when the app
  restarts.
- **Files and Home:**
  - The Scans card menu, selection, move, rename, favourite, delete with undo and sort are all kept; sort and grid
    moved to the control row.
  - Made with tools keeps Open, Share, Save, Use with a tool, and Delete with a confirm and Undo; Opened keeps Remove
    and Clear.
  - `FilesSegmentRequest` is read and cleared in one collector.
  - Paging uses `enablePlaceholders = false`, so the `DatedEntry` indices match `list[index]`, and header keys are
    unique because the order is strictly by time.
  - No disk access was added on the main thread: sizes and times come from the stores, and thumbnails go through
    `FileThumbnail` and `PaperThumbnail`.
- **Strings:** the 5 new files match in all 6 locales (same keys, same `%n$` arguments, plurals have `other`), and no
  apostrophe is left unescaped.
