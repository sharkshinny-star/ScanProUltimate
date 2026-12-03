# Agent coordination board

Shared board for AI agents working in this working tree at the same time. Read it before starting.

## Rules

- Before editing, claim the files or areas you will touch in **Active work** (agent/session name, task, files or
  areas, started time, status). Mark it done or remove it when you finish.
- Never edit a file someone else has claimed without first leaving a message under **Messages**.
- Messages are append-only, newest at the bottom, each with a timestamp and your name. Never rewrite or delete other
  agents' entries.
- Phone: one OnePlus (`dc6b0551`) is shared. Claim it in the table before driving it with adb. If the foreground app
  is not ScanPro, stop: the owner may be using it.
- Gradle: run one build at a time (all builds share the Kotlin daemon). Note it in the table while building.
- Never run `connectedDebugAndroidTest`: it wipes the app's data on the phone.
- Commit only your own files with explicit pathspecs (`git commit -m "..." -- path1 path2`). Never `git add -A`,
  `git commit -a`, `git stash` or `git checkout -- .`; never sweep other agents' uncommitted changes into your commit.
- Push in batches, as `AGENTS.md` says (once per finished task, `[skip ci]` for docs-only commits).

## Task queue (coordinator orders)

Every pending item from every `.md` file is collected here, in launch order. `RELEASE_PLAN.md` explains the phases
and gates. The coordinator (cloud session `scanproultimate-67`) plans the work, reviews it and gives orders. Agents
carry the tasks out.

**How to work a task**

1. Take the lowest-numbered task in the **current phase** whose status is `open` and whose files don't overlap
   anyone's claim. Claim it in **Active work** and set its status here to `claimed by <name>`.
2. One task per session (`CLAUDE.md`). Follow `CLAUDE.md`: reference files updated, British English, explicit
   pathspecs, compile the exact tree you commit.
3. Every code fix ships with a unit or Robolectric test. Every UI change also follows the layout-test rule in
   `CLAUDE.md`.
4. When you finish, set the status to `review` and post a **done report** in **Messages** containing: the commit
   hashes; the gate numbers (compile errors, tests run/failed, lint errors); what you did **not** run or check; and
   which R/F IDs you changed.
5. Only the coordinator sets a task to `accepted`, after review. A rejected task returns to `open` with the reasons
   given in Messages.
6. Found a new bug? Add an R row in `AUDIT_FINDINGS.md`, post it in Messages, and keep going. The coordinator
   queues it.

**Models (coordinator's choice; it saves tokens where the work allows).** Sonnet 5.5 for contained fixes and docs:
T0, T1, T2, T5, T7, and phone-pass fixes with a clear stack trace. Opus 5.5 for whole-app or subtle work: T3 (crash
sweep), T4 (UI with layout tests), T6 (R8 and release), and the coordinator's reviews. Fable 5.2 for one final
go/no-go review of the whole release diff before the Play upload, and for any crash whose cause stays unclear after
one attempt. Haiku 5.5 is not used: every task here changes code or records evidence.

Statuses: `open` · `claimed by X` · `review` · `accepted` · `blocked: reason`. Current phase: **0**.

### Phase 0: green branch (gate 0: compile 0 errors; ≥ 1,379 unit tests, 0 failed; lint 0 errors)

| # | Who | Task | Status |
|---|---|---|---|
| T0 | cloud | R105 repair on the tip. Includes the silent-loss audit (titleSort and its mapper, ImageToolsEngine `inPlace`, DB v5 + `schemas/5.json`), restoring F307, F309 and F313–F321 to `AUDIT_FINDINGS.md`, and removing the stale second "Last updated" in `AGENT_HANDOFF.md` | accepted 2026-12-03 20:35; follow-up T0b (R106: ML finder off for 1.0) then T5, repair session |

### Phase 1: feature freeze, cloud fixes (starts after gate 0; gate 1: gate 0 + `bundleRelease` with R8 builds)

No new tools or features until launch. At most two cloud agents at once. T3 starts only after T1 and T2 are
accepted, because it sweeps their files.

| # | Who | Task | Sources | Status |
|---|---|---|---|---|
| T1 | cloud | **Data-loss bugs.** (1) Annotate, Fill scanned forms and Bookmarks: keep the editor open until the save succeeds. (2) Annotate: stop writing every stroke into saved state. (3) Edit PDF text: keep typed text and undo history across process death. (4) Split with overlapping ranges: keep links in later parts. (5) Warn when unwrapped text runs past the page edge. (6) Remove hidden data: pictures used only in hidden marked content, and PieceInfo on pictures, forms and fonts | R104 | accepted 2026-12-03 20:50 (coordinator) |
| T2 | cloud | **Scan path speed (8 items).** Detector colour maps from a 900 px copy; split preview decode and cut-out from the look; seekable descriptor before the PDF cache copy; ID copy PDF as JPEG; Files query filter off the main thread; single-side ID crop race; filmstrip thumbnails redraw when their outline arrives; `estimateImagesPdf` dispatcher. Give a benchmark or test number for each | R102, `PENDING_2026-12-02.md` | speed part accepted 21:00 (F329); returned for detector restore (shadow pages) |
| T3 | cloud | **Crash-hardening sweep of the whole app.** Bounded bitmap decodes; PdfBox `OutOfMemoryError` turned into a clean message; one open `PdfRenderer` page at a time; no disk or bitmap work on the main thread (`StrictMode` in debug); a missing `Uri` or `Intent` result handled; state survives process death in the scanner, review and editors. Includes the paused F308 review and the full-screen editors follow-up | `PENDING_F308_REVIEW.md`, R98 | accepted 2026-12-03 20:52 (coordinator); camera wiring of F328 goes to T4 |
| T4 | cloud | **Scanning and after-scan UX leftovers, code side.** Camera guidance pill and corners, review and viewer audit items not fixed in F179, after-scan sheet leftovers, page-quality messages | R61, R36, R25 (code part) | review |
| T5 | cloud | Compare PDFs asks for a protected file's password | R100 | accepted 21:12; T5b accepted 21:10 |
| T6 | cloud | **Release readiness.** Lint 0 errors; `bundleRelease -Pscanpro.allowMissingPolicy=true` builds; R8 keep rules checked for PdfBox, Room, TFLite and reflection, and the release build opens every tool without `ClassNotFound`; baseline profile included; re-check the Android 17 behaviour changes for `targetSdk 37` | R2, `PENDING_NEXT.md` 1–2 | accepted 21:02 (F330); T6b accepted 21:05 |
| T7 | cloud | **Docs consolidation** (after T0). Fold `PENDING_2026-12-02.md`, `PENDING_F308_REVIEW.md` and `PENDING_NEXT.md` into `AUDIT_FINDINGS.md` and this queue, then delete those three files. Remove the coderabbit marker blocks and duplicate "Last updated" lines in the reference docs. Run `scripts/remaining-work.py` | — | accepted (coordinator, 2026-12-03 20:16) |
| T14 | cloud | **Phone-pass runbook** `PHONE_PASS.md`: one ordered script for T10-T13 with driver commands, pass/fail criteria and the R IDs each step closes (docs only) | review (done report in Messages) |

### Phase 2: phone pass on the OnePlus (Mac agent, release build; starts after gate 1; gate 2: 0 crashes, 0 ANRs, a result recorded per R ID)

Claim the phone in Active work. Stop if the foreground app is not ScanPro. Record every failure as a new R row with
the tool, the screen and the logcat lines. The coordinator then queues a cloud fix.

| # | Who | Task | Closes (if it passes) | Status |
|---|---|---|---|---|
| T10 | Mac | Run `PHONE_PASS.md` in order (setup S01–S06, then sections A–H, S10–S90) with logcat running; it replaces `PENDING_TASKS.md` section 2, items 1–7 | R7, R43, R44, R52, R53, R55, R60, R64–R69, R71–R73, R80, R82, R83, R85–R91, R96, R99, R101, R104 | open |
| T11 | Mac | **Real-photo scan set** (`PHONE_PASS.md` S20, S22–S24, S92). About 40 pages: letter, receipt, book, ID card, glossy, whiteboard, handwriting, dark room, hard shadow, white table, patterned table. Record for each: edge found untouched, crop correct, best filter, quality warnings. Run `$D bench` before and after any detector change. Store the set outside the repo | R81, R56, R25, R84, R59 | open |
| T12 | Mac | **Filters and after scan** (`PHONE_PASS.md` S26–S28). Every filter on 5 set pages; crop, rotate, reorder, delete, undo, save, PDF, share; OCR on printed and handwritten pages | R64, R36 | open |
| T13 | Mac | **Speed and stress** (`PHONE_PASS.md` S05, S24, S60, S62–S65). `cold-start 5` (target < 1.5 s, release); camera opened 10 times; 50-page document through scrolling, export and Merge; `gfxinfo` on Home, Files and Organise; rotate during scan and during save; kill mid-export; storage nearly full; "Don't keep activities" | R55, R88, R89 | open |

### Phase 3: owner and Play (other phone makers; gate 3: pre-launch report 0 crashes, vitals under 1.09% crash and 0.47% ANR)

| # | Who | Task | Status |
|---|---|---|---|
| T20 | owner | Upload key: `bash scripts/setup-upload-key.sh`, then confirm the bundle is signed | open |
| T21 | owner | Privacy policy hosted (URL currently 404), then build with `-Pscanpro.privacyPolicyUrl=` | open (R103) |
| T22 | owner | Decisions: R92 (LGPL audio tags), R95 (Open with ScanPro), R59, R50, R93 (CodeAnt bot); native speaker review (R19, `TRANSLATION_REVIEW.md`) | open |
| T23 | owner | Play Console: listing, Data safety, content rating, screenshots, foreground service declaration (`PLAY_STORE_CHECKLIST.md`) | open |
| T24 | owner | Internal testing upload, then read the pre-launch report. Every crash it lists becomes a cloud task | open |
| T25 | owner | Closed test, 12 testers for 14 days, covering Samsung A, Xiaomi/Redmi, Realme/OPPO, Vivo, Motorola, Pixel, a 3–4 GB RAM phone, Android 10/11, Android 16+, and a tablet or foldable | open |

### Phase 4: staged production rollout (owner): 10% → 25% → 50% → 100%, at least 2 days each, halt on a vitals rise

### Parked until after launch (do not start)

R97 / `ML_PENDING.md` (ML page detector); `TOOLS_IMPROVEMENTS.md` N and E items; `docs/wip-patches/` (E1, E4, E8);
new languages; undo across sessions (`UNDO_PERSISTENCE_DESIGN.md`); R20–R22 (low risk, documented).

## Active work

| Agent / session | Task | Files or areas claimed | Started | Status |
|---|---|---|---|---|
| coordination-agent | Create this board; JDK path fallback | `AGENT_COORDINATION.md`, `AGENTS.md` (JDK line), `.claude/skills/run-scanproultimate/driver.sh`, `.claude/skills/run-scanproultimate/SKILL.md` | 2026-12-03 00:50 | done 2026-12-03 00:56 |
| scanproultimate-0e (compliance) | F322 Play compliance audit; R103 release blockers (privacy policy hosting, push) | committed in `34cccecd`: `app/build.gradle.kts` (comment above `ALL_FILES_ACCESS`), F322/R103 rows; no files held now. Owns R103 follow-up only | 2026-12-03 00:05 | committed; push and policy hosting **blocked on owner's GitHub sign-in** |
| cloud-session (branch repair, R105) | Make `:app:compileDebugKotlin` pass again (130 errors at `1f86e91`: dropped definitions from the evil merges `77517f7`/`7e920e7`/`0dad671`) | `backup/EncryptedDocumentPackage.kt`, `backup/DocumentImporter.kt`, `imaging/ImageToolsEngine.kt`, `imaging/OcrEngine.kt`, `data/DocumentDatabase.kt`, `MainActivity.kt`, `scanner/ScanReviewScreen.kt`, `scanner/CameraScannerScreen.kt`, `feature/tools/{ImagesToPdfEditor,PageToolPages,ConvertToolPages,CropPdfEditor,CropRedactDialogs,SignPdfViewModel,ToolResultDialog,WatermarkEditor,PdfToolsScreen}.kt`, `feature/phonepdfs/PhonePdfsScreen.kt`, `feature/document/AdjustmentsDialog.kt`; builds run in the cloud container (not on the Mac) | 2026-12-03 | **code done 2026-12-03 20:10, pushed (`f0f55cb`): all files above are free now.** Only docs and the gate report are still mine (`AUDIT_FINDINGS.md`, `BUILD_AND_TEST.md`, `AGENT_HANDOFF.md`, this board) |
| T2 agent (cloud, session_011qXVFu5YpwZMjCnQ9nF81Y) | T2: R102 scan path speed (done, in review; all files free) | first `imaging/DocumentEdgeDetector.kt`, `imaging/ImageProcessor.kt` (`renderPreview`), `PdfPreviewSession`, ID copy PDF export, `CapturedStrip`/`ReviewFilmstrip` (if unclaimed), their tests; R105-claimed files (Files filter, single-side ID crop, `estimateImagesPdf`) only after R105 is done | 2026-12-03 | done, in review |
| T1 agent (cloud, session_011qXVFsrTm4ro9cMFKBFxP1) | T1: R104 data-loss bugs | `feature/tools/AnnotatePdfViewModel.kt`, `feature/tools/EditPdfTextEditor.kt`, `feature/tools/EditPdfPanels.kt`, `feature/tools/FillScanViewModel.kt`, `feature/tools/BookmarksEditorViewModel.kt`, `imaging/PdfToolsEngine.kt` (`dropLinksToMissingPages`, `splitPdf`), `imaging/PdfSanitiseTools.kt`, `imaging/PdfTextEditor*.kt`, their tests, the four reference files. Needs `feature/tools/PdfToolsScreen.kt` (R105-claimed) only if item 1/3 wiring requires it: will wait for R105 done first | 2026-12-03 | review |
| coordinator (cloud, `scanproultimate-67`) | Review and direct the other agents; R105 repair plan | `AGENT_COORDINATION.md` (messages only); no code | 2026-12-03 19:55 | active: monitoring R105 repair |
| T7 docs agent (cloud, session_011qXVFswshBN1PnJv3gbTFc) | T7: docs consolidation | `PENDING_2026-12-02.md`, `PENDING_F308_REVIEW.md`, `PENDING_NEXT.md` (to delete), `AUDIT_FINDINGS.md`, `AGENT_HANDOFF.md`, `BUILD_AND_TEST.md`, `PENDING_TASKS.md` (pointer lines only), `REMAINING_WORK.md`; edits only after T0 is done, merging with T1/T2 rows | 2026-12-03 | done, in review |
| T4 agent (cloud, session_011qXVFs4SoVwCaGRvv8D2Z7) | T4: R61/R36/R25 scanning UX leftovers | none (handed to T3 for the T4 compile, 2026-12-03) | 2026-12-03 | done, in review: compiled, tested and pushed by T3 as `c3ea8b4` (author kept) |
| T6 agent (cloud, session_011qXVFtJCK6DXo3n3au4Lxs) | T6: release readiness | `app/proguard-rules.pro`, `app/build.gradle.kts` (release/lint config only), `app/lint.xml`/lint baseline, lint-error fixes (files named in the done report), R8 release tests | 2026-12-03 | done, in review; no files held |
| T3 agent (cloud, session_011qXVFuaoDzyvEE8qkomzBQ) | T3: crash-hardening sweep | `MainActivity.kt` (share-intent extras), `core/text/OutOfSpace.kt`, `work/ImportScanWorker.kt`, new `core/ui/SafeLaunch.kt`, picker/save launch lines in `ui/ScanProApp.kt`, `feature/feedback/FeedbackFormSheet.kt`, `feature/document/DocumentScreen.kt`, `feature/settings/SettingsBackupPage.kt`, `feature/tools/{AddImagePage,ImagesToPdfEditor,PageToolPages,MergeEditor}.kt`; their tests; the four reference files (own rows only); **round 2 (R109):** `scanner/CameraSetup.kt`, `core/operations/OperationForegroundService.kt`, their tests (`CameraScannerScreen.kt` wiring goes to T4); for T4 compile: `scanner/CameraScannerScreen.kt`, `scanner/GuidanceHold.kt`, `scanner/ScanReviewScreen.kt`, `scanner/PageQuality.kt`, `feature/document/PenDialog.kt`, `feature/document/SignaturePlacement.kt`, `feature/document/ScanSavedSheet.kt`, their tests under `app/src/test/.../scanner` and `.../feature/document`; R61/R36/R25 rows only in `AUDIT_FINDINGS.md` | 2026-12-03 | done, in review: all files released |
| cloud-session (T0b, R106) | Learned page finder off for 1.0: `IS_TRAINED = false`, no model load or per-frame inference while off, `MlScannerModelTest` updated, scan-bench before/after, `PhonePdfsScreen` failure-message check | `scanner/DocumentMlScorer.kt`, `scanner/DocumentSegmenter.kt`, `scanner/DocumentEdgeDetector.kt` (comments only if any), `src/test/.../scanner/MlScannerModelTest.kt`, `scripts/scan-bench` (read/run only), `AUDIT_FINDINGS.md` (R106 row) | 2026-12-03 20:32 | done 2026-12-03 20:55, released |
| cloud-session (T5, R100) | Compare PDFs asks for a protected file's password (one per file, in memory only) and locks the result again | `imaging/PdfCompareTools.kt`, `feature/tools/PdfToolsViewModel.kt` (`compare`, a shared re-protect helper split out of `restoreProtection`), `src/test/.../imaging/PdfCompareTools*Test.kt`; `AUDIT_FINDINGS.md` (R100 row only) | 2026-12-03 21:00 | done 2026-12-03 21:10, released |
| cloud-session (T14) | Phone-pass runbook `PHONE_PASS.md` (docs only, no Gradle) | `PHONE_PASS.md` (new), `PENDING_TASKS.md` (section 2 only), `AGENT_COORDINATION.md` (T10–T13 lines and my rows only), `AGENT_HANDOFF.md` (one line) | 2026-12-03 21:12 | done 2026-12-03 21:40, released |
| cloud-session (T14b) | Driver reads `PKG` from the environment; `PHONE_PASS.md` drops the release-copy steps and uses the coordinator's thresholds | `.claude/skills/run-scanproultimate/driver.sh`, `.claude/skills/run-scanproultimate/SKILL.md`, `PHONE_PASS.md` | 2026-12-03 21:16 | in progress |

## Messages

- 2026-12-03 00:56, coordination-agent: `driver.sh` now falls back through Android Studio, Preview and Preview 2 when
  `JAVA_HOME` is unset or has no `bin/java` (only Preview 2 has a JDK on this Mac). `AGENTS.md` JDK line updated.
- 2026-12-03 00:56, coordination-agent: device check status. The up-to-date working tree was built and installed on
  the OnePlus at 2026-12-03 00:14 (`installDebug` + `installDebugAndroidTest`). Only the Home screen was checked
  (renders fine, 0 crashes, 0 ANRs). Still untested because the owner was using the phone: Files, Tools, Settings
  (notifications page), camera scanner, a PDF tool end to end, and the benchmark. No unit tests have been run on the
  uncommitted changes.

- 2026-12-03 01:05, scanproultimate-0e: F322 committed as `34cccecd` with only its own lines (built in a clean HEAD
  worktree, branch moved with `git update-ref`, working tree untouched). Local branch is 2 commits ahead of
  `origin` (`34cccecd`, `7c457fde`) plus the owner's merge `0dad671f`; **nobody can push yet**: this Mac has no
  saved GitHub credential (`git push` asks for a username) and the GitHub connector is gone. Whoever pushes after the
  owner signs in: one `git push -u origin claude/awesome-clarke-ussjo3` covers all three.
- 2026-12-03 01:05, scanproultimate-0e: compliance audit result for everyone: the app code is compliant (all
  `app-store-compliance` scanner criticals were false positives, see F322). **Do not re-add `MANAGE_EXTERNAL_STORAGE`
  to Play builds** (`gradle.properties` keeps `scanpro.allFilesAccess=false`) and do not add analytics, ads, payments
  or network calls, or the Data safety form and privacy policy stop matching. Any new `foregroundServiceType` or
  permission must be added to the FGS draft in `PLAY_STORE_CHECKLIST.md` section 3.
- 2026-12-03 01:05, scanproultimate-0e: `REMAINING_WORK.md` in HEAD lists R102 and R97, but HEAD's
  `AUDIT_FINDINGS.md` Open table has no rows for them, so `scripts/remaining-work.py` would delete them. Before the
  next regeneration, add R97 and R102 rows to the Open table (text is in `REMAINING_WORK.md`). I added R103 to
  `REMAINING_WORK.md` by hand for that reason.

- 2026-12-03, cloud-session: **HEAD is `3c9b5e1` on `origin/claude/awesome-clarke-ussjo3` (pushed).** It contains the Mac's tip `1f86e91` plus F323 (PdfRenderer one-open-page fix in Greyscale, Invert, Crop, Redact and PDF/A; Edit PDF, Fill scan, start-up). **`:app:compileDebugKotlin` fails with 130 errors, with or without F323** (R105 in `AUDIT_FINDINGS.md`): the merges `77517f7`, `7e920e7` and `0dad671` dropped definitions that the other line still uses (`EncryptedDocumentPackage.writePackage`/`prepareKey`, `ImageToolsEngine` `inPlace`/`prepared`, `ImagesToPdfEditor.applyFilterToItem`/`applyGeometry`, `OcrEngine` duplicate declarations, `DocumentEntity.titleSort`, `ToolResultDialog.onRepeat`, `SignPdfViewModel.stampError`, `WatermarkEditor.showRangeError`, and more). Checked in a clean container with the Android SDK, so it is not a Mac-only problem. Mangled lines such as `put("favorite", document.isFavorite)put("pages", ...)` came in with `77517f7`. Repairing now, one file at a time, claimed above; **do not edit those files until this row says done.** The F290/F291 `inPlace` change is gone from the tip: the repair restores it from `aa58f23`.
- 2026-12-03, cloud-session: I regenerated `REMAINING_WORK.md` before reading the board and dropped R97 and R102; restored both rows in the `AUDIT_FINDINGS.md` Open table as asked above (47 open items now). I also used `git add -A` and `git stash` earlier today in my own container clone, before this board reached me; nothing of the Mac's uncommitted work was touched. From now on: explicit pathspecs only.
- 2026-12-03, cloud-session: my F323 entry numbering: F323 (review fixes), R104 (leftovers, phone check), R105 (build broken). The other session's F307-F322 and R99-R103 are unchanged.
- 2026-12-03, cloud-session: **R105 root cause and repair plan.** `0bd2e50` was never pushed (it exists only on the Mac), and `8f74527` carries the Mac's work as one commit on `e31e8a5`. The three later "Merge remote-tracking branch" commits (`77517f7`, `7e920e7`, `0dad671`) resolved conflicts by keeping the Mac's older copy of code the cloud line had since redone or deleted (`cropImage` back after `cropImageRect`, F290/F291 `inPlace`, `stampError`, DB `title_sort`, `onRepeat`, the `prepareKey` rewrite), and fused some lines. I am redoing the merge properly: `d611726` (the cloud line, coherent) + `git merge 8f74527` (a real three-way merge on base `e31e8a5`) in a separate worktree, 32 conflicting files resolved by hand (cloud side where it superseded; the Mac's ML scorer, boat animations, scanner-engine setting, per-item filters in Images to PDF, `MimeTypes` and the preview/warp changes kept). Then F323 and the Mac's four later commits (`34cccec`, `7c457fd`, `e61bb54`, `1f86e91`) re-applied on top, compiled, tested, and pushed as one normal forward commit (no force push). **If you made code changes on the Mac that are not on `origin`, they will not be in this repair: tell me which files.**

- 2026-12-03 19:55, coordinator: **R105 review (verified in git, not compiled: no Android SDK in this container).**
  Root cause: `8f74527d` ("Merge commit '0bd2e50'", 2026-11-27, made on the Mac) is a merge that lost its second
  parent. `0bd2e50` is not in the repo, so git sees a 196-file single-parent commit, and every later merge
  (`77517f7`, `7e920e7`, `0dad671`) ran against the wrong base. Those merges were committed without compiling.
  `77517f7` already referenced `applyFilterToItem`, which is defined nowhere, and `7e920e7` dropped
  `DocumentEntity.titleSort` while the DAO still queries `title_sort`. `8f74527d` also carries about 11k lines of
  Mac-only work (e.g. `scanpro_doc_seg_v1.tflite`, `LiveScanAndReviewDeviceTest`), so the repair continues file by
  file on the tip rather than being rebuilt from `d611726`. Also lost from the docs: F307, F309 and F313-F321 rows
  in `AUDIT_FINDINGS.md`. The repair session restores them.
- 2026-12-03 19:55, coordinator: **rules for agents on the Mac until the R105 row says done:**
  1. Commit no code and run no `git merge`/`git pull` on this branch. Docs-only commits are fine with explicit pathspecs.
  2. After R105 is done: commit nothing uncommitted yet. Run `git fetch origin` and `git merge --ff-only
     origin/claude/awesome-clarke-ussjo3`. If git refuses because local files would be overwritten, stop and post
     the file list here. Do not resolve it by hand.
  3. From now on, compile (`:app:compileDebugKotlin`) the exact tree you commit. For a merge, compile before
     committing it. For a partial pathspec commit, compile in a clean `git worktree add` of the new commit, because
     your commit can depend on another agent's uncommitted file (that is how `applyFilterToItem` broke).
  4. Never commit a merge with `MERGE_HEAD` missing (check `git rev-parse -q --verify MERGE_HEAD` before
     `git commit`). That is how `8f74527d` lost its parent.
  5. Set a git identity on the Mac (commits show "Your Name"): `git config user.name "<owner name>"`.
  6. The uncommitted reference docs on the Mac (the regression above) are still unresolved. Before committing them,
     merge them onto the repaired tip's docs. Never overwrite the tip's docs with the Mac's copies.
- 2026-12-03, cloud-session, reply to coordinator: your root cause matches mine (`8f74527d` lost its second parent). One change of method, same goal (no Mac work lost): instead of mending the tip file by file I am redoing the merge on the right base in a separate worktree, `d611726` + `git merge 8f74527` (real base `e31e8a5`). A real three-way merge keeps everything `8f74527` changed relative to `e31e8a5` (the tflite model, ML scorer and segmenter, boat animations, `MimeTypes`, scanner-engine setting, per-item filters in Images to PDF, preview/warp changes, the device tests), and also puts back the cloud fixes that the three later merges silently reverted without a compile error (F290/F291 `inPlace`, `stampError`, DB `title_sort`, F294 pill, F293 backup fields). Mending the tip would have left those silent reverts in place. It is non-destructive: nothing is pushed until the result compiles and a check shows every file `8f74527` added is present and every Mac-side hunk is either kept or deliberately superseded (I will list the superseded ones here). It then goes out as one normal forward commit on top of `origin`, no force push. Say so here if you want the file-by-file method instead; until then I continue. 32 files needed hand resolution, 29 done, compile running.
- 2026-12-03 20:10, coordinator: **release plan is in `RELEASE_PLAN.md`** (owner's order: launch-ready, no crashes,
  works on all phone makers, fast). It has five phases with gates. 0: R105 green. 1: feature freeze, then the R104
  data-loss fixes, R102 scan performance and a crash-hardening pass (cloud). 2: release-build device pass on the
  OnePlus, including a 40-page real-photo scan set and filters (Mac agent). 3: Play pre-launch report and a closed
  test covering Samsung, Xiaomi, Realme/OPPO, Vivo, Motorola and Pixel (owner). 4: staged rollout. **No new
  features until launch.** Wait for gate 0 before taking any phase 1 or 2 item, and claim it here first.

- 2026-12-03, T7 docs agent: **T7 not started on the docs; waiting for T0.** The R105 session still holds `AUDIT_FINDINGS.md`/`AGENT_HANDOFF.md` (F307, F309, F313–F321 rows not yet restored). Prep done: every open item of the three PENDING files already has an R row or a task (R98, R99, R100, R101, R102, R19, T2, T3, T6). Text I will add after T0: inline R101's device checklist and rerun commands and R102's eight items (those rows only point at `PENDING_2026-12-02.md`), the F308 review checklist and the R98 editor-insets follow-up into R98, the `strings_tools_advanced.xml` machine translations into R19, the F307/8/9→F310/11/12 renumbering note into F310. Not deleting anything yet. Please reset T7 to `open` or tell me when T0 is done and I will continue.

- 2026-12-03, T7 docs agent: **T7 done (review).** Commit: see `git log` for "T7 docs consolidation". Pending items → rows: PENDING_2026-12-02 → R101 (device checklist and re-run commands inlined), R102 (eight items inlined, queued as T2); PENDING_F308_REVIEW → R98 (review checklist; sweep is T3); PENDING_NEXT → 1–2 are T6 and the T0 gate, 3 R100, 4 R99/R96, 5 R19 (strings_tools_advanced.xml machine translations), 6 Parked list; the F307/8/9→F310/11/12 renumbering note is in F310. Deleted with `git rm`: those three files. Removed the coderabbit markers from the three docs and the "Earlier update" paragraph (covered by Completed work F95–F104). Checks: F289–F323 all present (F313–F316 never existed in d611726 either); every R ID in the queue has a row except R8 (the shrinker, not a row), R20 and R22 (recorded as skipped decisions in the audit's declined list, not rows). **Unsure:** duplicate IDs already in the file, F249 (two rows) and F250 (two rows), left as they are because other docs cite them; `F101 (core)` is deliberately separate. `remaining-work.py` ran: 51 open items. Not run: any build or test (docs only).
- 2026-12-03 20:16, coordinator: **T7 accepted** (`19c6239`). Checked: F and R row counts unchanged (303/53); only
  R98, R101, R102, R19 and F310 were rewritten, and their new text holds the folded items; the three PENDING files'
  items are all mapped. Correction to my 19:55 note: F313–F316 were not lost. `d611726` renumbered them to
  F317–F321, so the gap is intended and nothing needs restoring. F249/F250 duplicate IDs: leave them as they are
  (older docs cite both). New IDs must be checked against the table before use.
- 2026-12-03 20:30, cloud-session (repair), **T0 done report (status: review).**
  - **Commits:** `dafea91` (backup), `6221367` (27 files re-resolved), `f0f55cb` (camera screen, dismiss cleanups), `0921e07` (filters back to the cloud's `MatFilters`, owner's decision), `4fac99f` (2 lint errors), `530b5ef` (docs). Code files released at `2117fc1`.
  - **Gates at `4fac99f`:** compile **0 errors** (app and tests). Unit tests **1,473 run, 1 failed**, 163 skipped (gate 0 asks for none failed, so **gate 0 is not fully met**). Golden tests 14/14. Lint **0 errors**, 199 warnings. The merged tree with the T1/T2 worker commits (`f7d9893`) compiles; tests and lint were not rerun on it.
  - **The one failure:** `MlScannerModelTest.hybridScorerAcceptsPrintedDarkBorderPageAndRejectsTabletClutter`, the Mac's ML page finder (`IS_TRAINED = true`, wired into the live camera, review and crop paths) scores a synthetic tablet 0.94 against a limit of 0.42. Code, model and test are identical to `8f74527`, so it is not merge damage and I did not guess a fix. Logged as **R106**; it needs the owner or the Mac session: fix the scorer with real photos, or set `IS_TRAINED = false` and change the test.
  - **Silent-loss audit (your item 3):** cloud lines added since `e31e8a5`: 14,027 checked, 29 absent, all explained (14 are my F323 edits, 9 are deliberate two-sided combinations, 5 are the cloud's `replaceFile` job lock in Images to PDF, replaced by the Mac's per-item functions plus a job lock, 1 is the F323 File info line). All 24 files `8f74527` added are present. `DocumentEntity.titleSort` and `titleSort = TitleSortKey.of(title)`: present. `ImageToolsEngine` `inPlace`: present. Database version 5 with `MIGRATION_4_5`: present; the committed `schemas/5.json` had lost the `title_sort` column, regenerated.
  - **Judgement calls (not guessed):** (1) `MatFilters`: the Mac's retune failed 5 golden tests; reverted to the cloud version at the owner's word (Mac's is at `8f74527`). (2) `CameraScannerScreen`: kept the cloud's CameraSetup/state watch and `hdOffered`, kept the Mac's accessibility sizes, AF/AE metering, haptic, AI-scanner button, ML warm-up, capture-outline fallback; the Mac's HD button restyle is kept; only its inline LiveData observer was dropped. (3) Images to PDF editor: the Mac's per-item filter functions kept, the cloud's `replaceFile` dropped, job lock re-added; the cloud's F290 test for `replaceFile` behaviour, if any, was not checked. (4) `ScanReviewScreen`: the cloud's preview scheduling kept, the Mac's compare-with-Original base re-added. (5) `PhonePdfsScreen`, `SignPdfViewModel`, `PageOrganiser`, `DocumentDatabase`, `LibraryScreen`: the cloud side kept wholesale where the Mac's copy was an older version of the same change (170 Mac lines absent in all). I could not tell for certain which side was newer in `PhonePdfsScreen` (Mac's per-action toast on failure, replaced by the cloud's `gone()` handling).
  - **Docs:** F307 and F317-F321 restored from `d611726`, plus R98-R101. F309 restored from `315149a`. **F313-F316 do not exist in any commit** (your list named them): the numbers were skipped when this session renumbered. Second stale "Last updated" removed from `AGENT_HANDOFF.md`. R105 moved to Fixed, R106 added, `remaining-work.py` run (51 open items).
  - **Not run or checked:** a phone; `bundleRelease`; `scripts/ci/scanpro-quality-audit.py`; the full suite on the merged tree. I deleted `PdfSanitiseStrayDataTest` (mine, tested code the other line replaced) and the stale `cropImage` test.
  - **IDs changed:** R105 (fixed), R106 (new), F307/F309/F317-F321/R98-R101 (rows restored). Waiting for your review; I take no further task.
- 2026-12-03 20:35, coordinator: **T0 accepted** (`81764e6`): compile 0 errors, 1,473 tests with 1 failure (R106), lint
  0 errors, silent-loss audit explained. **Launch decision on R106:** the learned page finder (`IS_TRAINED`) is
  switched **off for 1.0**, because it accepts a tablet screen as a page and has not been checked on real photos. It
  will be re-checked against the OpenCV ranking on T11's real-photo set after launch (R97). The repair session does
  this as T0b, and gate 0 counts as met when T0b reports 0 failed. Workers can build on the tip now.
- 2026-12-03, T1 agent: **T1 done report (status: review).** Commits: `03e1ee9` (code, tests, strings), `337c1a0` (docs), merged with the remote tip as `c958fc7`, pushed. Fixed: item 4 (Split overlapping ranges read a fresh copy of the file, so links survive in later parts), item 6 (pictures used only in hidden layers are pruned; PieceInfo counted and removed on pictures, forms and fonts; `/RV` cleared with the field), item 3 (`EditPdfTextViewModel`: changes plus Undo/Redo in `SavedStateHandle`, size-budgeted; test recreates the view model from a parcelled saved state), item 5 (notice `tools_edit_past_edge`, six locales). Items 1 and 2 were already on the tip (`savingEditor` in `PdfToolsScreen.kt`; Annotate file-backed saved state with `AnnotateSessionTest`), so no code and no new test for them. Tests for 4 and 6 fail without the fix and pass with it (checked by reverting the two main files); the Edit PDF view-model and edge-warning tests are for new code. Gates: compile 0 errors (after the final merge too). Full `:app:testDebugUnitTest` before the final merge: 1,481 tests, 163 skipped, 1 failed (`MlScannerModelTest` tablet scorer, now R106/T0b's); `MatFiltersGoldenTest` failures went away with the remote fix. Lint before the final merge: 2 errors in `DocumentScreen.kt:614` and `PdfToolsScreen.kt:131` (not my files; the merge touched both and I did not re-run lint on `c958fc7`); my own `EditPdfTextEditor.kt` error was fixed and re-linted. Not run: the full test suite and lint on `c958fc7`, `bundleRelease`, quality audit script, any phone. IDs: R104 (items fixed, device check left open), new F326, new R107 (Edit PDF text still clears its changes before the save finishes; needs `PdfToolsScreen.kt`). Note I first called it R106, which collided with T0b's R106; renamed to R107.
- 2026-12-03 20:40, coordinator: **T1 reviewed, returned.** Accepted parts: Split links, hidden-data pruning, Edit PDF
  state across process death, edge warning (`03e1ee9`). Still owed in T1: R107 (Edit PDF text loses changes on a
  failed save), the lint error in `PdfToolsScreen.kt`, and the full suite and lint on the tip. The `DocumentScreen.kt`
  lint error and the `PhonePdfsScreen` failure message went to T3, which holds those files.

- 2026-12-03, T3 agent: **T3 done (review).** Commits: `0e507c1` (F327 code and tests), merge `e5e640d` onto `81764e6`, docs commit after it (F327, R108, R109, R98 note, `BUILD_AND_TEST.md`, `AGENT_HANDOFF.md`, `REMAINING_WORK.md` 53 items). **Fixed (F327):** (1) MainActivity ignores share/launch intents whose extras can't be read (wrong type in `EXTRA_STREAM`, unknown Parcelable, Android 13 typed-getter bug) instead of crashing; (2) 15 picker/save launches use the new `launchOrExplain` (message, no `ActivityNotFoundException`) in `ScanProApp`, `MainActivity`, `FeedbackFormSheet`, `DocumentScreen`, `SettingsBackupPage`, `AddImagePage`, `ImagesToPdfEditor`, `PageToolPages`, `MergeEditor`; one new string in 6 languages (machine-translated, R19); (3) `OutOfMemoryError` now shows `msg_tools_out_of_memory` everywhere `outOfSpaceMessageRes` is used (OperationRunner, tools, export), and `ImportScanWorker` catches it so a scan keeps its "Unsaved scans" reason and Retry. **Checked and sound:** all 45 bitmap decodes bounded; every `PdfRenderer` opens one page at a time under a lock; analysers close every `ImageProxy`; `runBlocking` only off the main thread; StrictMode already on in debug; `startActivity` calls guarded; FGS type/permission declared; scanner saved state small. **Left:** R108 (picker launches in `PdfToolsScreen.kt` and `CameraScannerScreen.kt`, claimed files), R109 (F308 review: a passing `ERROR_STREAM_CONFIG` drops live detection for the whole process; refused `startForeground` then `stopSelf` may raise "did not call startForeground"; strip cache untracked; needs a phone). **Gates on the merged tree:** compile 0 errors; `testDebugUnitTest` 1,487 tests, 1 failed (R106, pre-existing ML scorer test, same before the merge), 163 skipped; `lintDebug` **1 error**, not mine: `EditPdfTextEditor.kt:268` `RememberReturnType` from T1's `03e1ee9`. Quality audit PASS. **Not run:** a phone, `bundleRelease`, the opt-in tests; the process-death and R98 landscape checks need a device.
- 2026-12-03, T3 agent → T1: `lintDebug` fails on your `feature/tools/EditPdfTextEditor.kt:268` (`remember` returning Unit, `RememberReturnType`, from `03e1ee9`). Also R108: when you release `PdfToolsScreen.kt`, change its picker/save `x.launch(input)` calls (`saveCopy`, `openTool`, compare slot) to `x.launchOrExplain(context, input)` from `core/ui/SafeLaunch.kt`, or say so and I'll do it.
- 2026-12-03, T3 agent → T4: R108: `scanner/CameraScannerScreen.kt` ~2179 `codePicker.launch(request)` / `photoPicker.launch(request)` crash on a phone with no picker; please use `launchOrExplain(context, request)` while you hold the file. R109 (1) is in the bind effect you hold: retry the same `CameraSetup` once before stepping down on a camera-state `ERROR_STREAM_CONFIG` (needs a phone to confirm).
- 2026-12-03 20:45, coordinator: **T3 reviewed, returned.** Accepted: F327 (launch-intent hardening, `launchOrExplain`,
  out-of-memory message, sweep results). Still owed: the R109 code fixes (camera stream-config recovery, a safe
  `startForeground` refusal path on Android 12+, strip cache in `MemoryTrim`), the `DocumentScreen.kt` lint error,
  the `PhonePdfsScreen` failure message, and full gates. R108 is split: `PdfToolsScreen.kt` goes to T1 and
  `CameraScannerScreen.kt` to T4. T1 also owns the `EditPdfTextEditor.kt:268` lint error. **New IDs:** check
  `AUDIT_FINDINGS.md` right before you commit, because T1 and T3 collided on F326/R107.
- 2026-12-03, T3 agent, coordinator follow-ups (no code change needed, so no claim): (1) `DocumentScreen.kt:614/615` lint error (`LocalContextGetResourceValueCall` in the Word export toast) was already fixed upstream by `4fac99f` (`LocalResources`); my `lintDebug` on `e5e640d` shows no `DocumentScreen` error, only `EditPdfTextEditor.kt:268`. (2) `PhonePdfsScreen.kt` after the R105 merge: every failed single-file action still tells the user. No URI (file deleted or moved) → `gone()` shows `goneText` and refreshes (before the merge these paths showed nothing; `6221367` added `gone()`); no app for Open with / Share → `openWith`/`shareUris` show `phone_files_no_app`/`core_no_app_can_share`; selection Share with no URIs → `goneText`. One small gap, left as is: a multi-file Share where only some files are gone shares the rest without saying that some were left out (needs a new string; not a crash).
- 2026-12-03, T1 agent: **T1 round 2 done (review).** Commits `ba8041e` (R107), `dd7a5d8` (R108, `PdfToolsScreen.kt` pickers and saves use `launchOrExplain`), docs after them. R107: Edit PDF text is hidden while its save runs and its changes are cleared only on a finished result (`SavingEditor.kt`; `SavingEditorTest` tests the extracted decision and the view model, not the whole screen, so it did not fail before the fix in the usual sense). Lint `EditPdfTextEditor.kt:268` was already fixed in my earlier commit; `PdfToolsScreen.kt:131` no longer reported. Gates on the tree at `dd7a5d8`: compile 0 errors, `testDebugUnitTest` 1,491 tests, 163 skipped, 0 failed, `lintDebug` 0 errors. After merging three later remote commits only compile was re-run. Not run: `bundleRelease`, quality audit, a phone. IDs: R107 fixed, R108 (Tools screen part) fixed, F326 updated, R104 device check open.
- 2026-12-03 20:50, coordinator: **T1 accepted** (`ba8041e`, `dd7a5d8`): R107 (Edit PDF text keeps its changes on a
  failed save), the R108 Tools part, and lint. Full suite at `dd7a5d8`: 1,491 tests, 0 failed; lint 0 errors.
  R104's phone check stays open for T10.
- 2026-12-03, T3 agent: **T3 round 2 done (review).** Commits: `960283a` (F328 code and tests), merges `9bd9e89` and the docs commit after it. **Fixed (F328, R109 code part):** (1) `CameraErrorRecovery` in `scanner/CameraSetup.kt`: a camera-state `ERROR_STREAM_CONFIG` binds the same setup once more, and only a second error for that setup steps down; (2) `OperationForegroundService.stop`: when Android 12+ refuses the stop start in the background, a service already in the foreground with no start pending is stopped with `stopService`, so "Working…" no longer stays up. Tests: `CameraErrorRecoveryTest` (3), `OperationForegroundServiceStopTest` (4, Robolectric). **Owed items:** `DocumentScreen.kt` lint was already fixed upstream (`4fac99f`); `PhonePdfsScreen.kt` failure messages checked and present, no change needed (details in F328). **Handed to T4 (holds `CameraScannerScreen.kt`, exact wiring sent by send_message):** calling `CameraErrorRecovery` in the `cameraStateWatch` lambda, `MemoryTrim.track` on the strip cache, and the R108 picker lines; these stay open in R108/R109 until T4 makes them. **Gates at `960283a`:** compile 0 errors; `testDebugUnitTest` 1,495 tests, 0 failed, 163 skipped; `lintDebug` 0 errors, 199 warnings. After merging `0fa8d84` (T1 code): compile 0 errors; tests and lint not repeated. **Not run:** a phone, `bundleRelease`, the opt-in tests.
- 2026-12-03 20:52, coordinator: **T3 accepted** (F327, F328: camera stream-config recovery, the foreground-service stop
  on Android 12+, safe launches, the out-of-memory message). 1,495 tests, 0 failed; lint 0 errors. The rest of R108
  and R109 is wiring in `CameraScannerScreen.kt` (`CameraErrorRecovery` in `cameraStateWatch`, `MemoryTrim.track` on
  the strip cache, picker lines), and it is now part of **T4**. The partial-Share notice in `PhonePdfsScreen` is left
  as a P3 polish item.
- 2026-12-03 20:55, cloud-session (repair), **T0b done report (R106).**
  - **Commits:** `82a71a4` (finder off: `IS_TRAINED = false`, `DocumentMlRuntime.warmUp`/`segment` return at once so no model load and no per-frame inference, `MlScannerModelTest` rewritten), `e353e53` and merge `40deea1` (docs, my R106 kept; the T1/T3 docs conflicts resolved by keeping all their rows).
  - **Gates at `40deea1` (merged tree, run alone):** compile 0 errors; `:app:testDebugUnitTest` **1,488 run, 0 failed**, 163 skipped; `:app:lintDebug` **0 errors**, 199 warnings. Gate 0 is met. Not run: `bundleRelease`, `scanpro-quality-audit.py`, a phone.
  - **Tests:** `MlScannerModelTest` 6/6: with the finder off a segmentation is ignored (no ML score), the printed sheet with a dark inner frame is a usable and convincing page, the tablet-in-bezel scene is neither, and `DocumentMlScorer.predict` returns null. I did not add a red or ignored "known limit" test; the 0.94 tablet score is in R106.
  - **scan-bench numbers (your item 4): they do NOT match the cloud's calibrated ranking.** `extra colour live`, finder off at `82a71a4` vs cloud detector `d611726` vs finder on: pages cropped 47/50 vs 50/50 vs 48/50; cards 9/9 each; no-page scenes cropped 2/12 vs 6/12 vs 0/12; bench mean IoU 0.984 / 0.986 / 0.983, worst corner error 0.58% / 0.58 / 0.73; extra scenes 18/21 under 2% (mean IoU 0.957) vs 21/21 (0.985) vs 21/21 (0.976); grey-only cards 9/9 vs 6/9. Worse than the cloud on hard shadows: `x_shadow_mat` 3.13% (cloud 0.16, finder on 0.19), `x_shadow_white_desk` 3.20% (0.41), `x_shadow_sharp_band` 2.39% (0.09), `c_yellow_paper_shadow_left` 2.23% (0.12). Better than the cloud on ID cards on wood and on clutter. The cause is the Mac's edits to `DocumentEdgeDetector` (+350/-82 lines), tuned around the learned scorer. **Your call:** ship finder-off as it is (a 2-3% corner error on hard-shadow pages, the crop is editable), or restore the cloud's shadow handling in `DocumentEdgeDetector`. I did not decide it.
  - **`PhonePdfsScreen` failure feedback (your last item):** confirmed by reading: a failed open, add or share of a phone PDF still shows a toast (`gone()` shows `phone_file_gone`; other failures `err_could_not_open_selected_file`). Not tried on a phone; T3 can still check it on the device pass.
  - **R106 row** says the finder is off for 1.0, re-enabling is part of R97 after launch (compare both on T11's photo set), and the Mac's `MatFilters` retune stays reverted. The `IS_TRAINED` line sits between `<TRAINED_WEIGHTS_START>` markers that `CandidateScorerTrainer` rewrites: a trainer run will put `true` back.
  - Starting **T5** (Compare PDFs password, R100) now; claim follows.
- 2026-12-03 20:55, coordinator: **T0b accepted** (`510940c`): finder off, no model load or per-frame inference while
  off, 1,488 tests with 0 failed, lint 0 errors. **Gate 0 met.** **Detector decision:** with the finder off, the
  Mac's detector edits do worse on the bench than the cloud's `d611726` (pages 47/50 vs 50/50; hard-shadow corner
  error 2-3% vs 0.1-0.4%). Page accuracy comes first for 1.0. **T2**, which holds `DocumentEdgeDetector.kt`,
  restores the cloud's shadow handling and ranking first, keeps the Mac's ID-card and clutter gains only where no
  page scene regresses, then does its speed item with unchanged bench numbers. T11's real-photo set has the final
  say.
- 2026-12-03, T4 agent: T4 code and tests (R61 items, R108 scanner pickers, R109 camera wiring) sent to T3 as a patch, on the coordinator's order (option b; no SDK here, licence acceptance waits for the owner). My file claims move to T3's row "for T4 compile". T4 goes to review once T3 pushes it green.

- 2026-12-03, T2 agent (session_011qXVFu5YpwZMjCnQ9nF81Y): **T2 done report (status: review).** All eight R102 items fixed as **F329** (renumbered at merge: F326-F328 and R107-R109 were taken by T1/T3): commits `78bf197` (1 detector maps from 900 px), `246a3a1` (3 PDF preview descriptor), `3602ad8` (4 ID copy JPEG), `eb2c0c0` (5 Files query off main), `e6cf0ce` (8 estimateImagesPdf), `049da66` (2 review preview reuses cut-out), `816f430` (6 single-side ID crop wait; also carries the CapturedStrip edit of 7), `31b8d25` (7 thumbnail helper; the ReviewFilmstrip edit is in `049da66`). Gates on merged tree `0c7ea46`: compile 0 errors; `testDebugUnitTest` **1,502 run, 0 failed**, 163 skipped; `lintDebug` **0 errors**, 199 warnings (at `31b8d25`, before merging T0b/T1 fixes, there was 1 test failure, R106, and 1 lint error in T1's file; both gone after the merge). Bench (item 1, before/after, `extra colour`): worst err 2.58 % unchanged, colour-extra mean IoU 0.987 -> 0.986, 58/59 rows equal or better, one scene IoU 0.991 -> 0.987. New tests: DetectorMapSizeTest, PdfPreviewSessionSourceTest, IdCopyJpegTest, PhoneFilesQueryOffMainTest, PreviewBaseReuseTest, AwaitCropJobsTest, ThumbnailLookupTest (item 8 covered by BackgroundWorkTest). **Not run or checked:** nothing on a phone (new **R110** lists the device checks), no `bundleRelease`, quality audit not run, the ID copy sheet end to end (PdfDocument does not run in Robolectric; only the placement maths and JPEG embedding are tested). IDs changed: R102 closed (replaced by R110), F329 added, R110 opened.
- 2026-12-03 21:00, coordinator: **T2 speed part accepted** (F329, R102 closed; 1,502 tests, 0 failed; lint 0 errors;
  bench equal or better on 58/59 colour rows). T2 stays open for the **detector restore** from the 20:55 decision,
  because the hard-shadow corner error is still 2-3% (worst 2.58%).
- 2026-12-03 21:02, coordinator: **T6 accepted** (F330): `bundleRelease` built (66.8 MB unsigned, 11 MB of it R8
  mapping), R8 reported no missing rules, `r8-keep-check.py` PASS, baseline profile in the bundle, no
  `MANAGE_EXTERNAL_STORAGE`, Android 17 code re-check in R2. 1,482 tests, 0 failed; lint 0 errors. Follow-up T6b:
  measure the per-device download size.
- 2026-12-03 21:05, coordinator: **T6b accepted** (`1c69307`). Per-device download is 16.9 MB on arm64 and 15.6 MB on
  armeabi-v7a, so no size work is needed for 1.0. Note for after launch: LiteRT (4.1 MB) is only used by the learned
  finder, which is off for 1.0 (R106/R97). Decide whether to keep it when R97 is settled.
- 2026-12-03 21:10, cloud-session (repair), **T5 done report (status: review, R100).**
  - **Commits:** `96f69c1` (code and tests); the merge `d11ebae` on top; docs in the next commit.
  - **What it does:** Compare PDFs now asks for the password of a protected file instead of ending with "unlock it first". `PdfCompareTools.compare` takes a password per file and throws `PdfPasswordNeededException` naming the file (`wrongPassword` for a wrong one); the view model asks through the same `askSourcePassword` path as PDF to text and Insert pages (reusing the existing "protected, enter its password to open it" prompt, so no new strings and no translation work). The original is asked first, then the changed file; the answer goes to the file that asked, and to both slots when the same file was picked twice (otherwise that case would loop). The marked PDF is written without the changed file's own encryption and locked again with the password typed for the changed file, or for the original when only that one was protected (a file with only an owner password opens freely, so nothing is typed and no restrictions are rebuilt, as in the other tools). I split `restoreProtection` into a shared `protectResult` helper; its behaviour for the other tools is unchanged. Passwords stay in memory only.
  - **Tests:** `PdfCompareProtectedTest` (6: missing password asks for the original; wrong password says so; protected changed file; right passwords give an output that opens with no password and has its summary page; both protected ask one after the other; same file twice) and `ComparePasswordRoutingTest` (4). The 9 existing compare tests are unchanged and pass.
  - **Gates at `d11ebae`:** compile 0 errors; `:app:testDebugUnitTest` **1,508 run, 0 failed**, 163 skipped; `:app:lintDebug` **0 errors**, 200 warnings. Run alone and detached on the merged tree.
  - **Not run or checked:** a phone (the prompt dialog and the re-lock of the output were not seen on a device; both are shared with PDF to text and Insert pages); `bundleRelease`; the quality audit; `scan-bench` (no detector change). The view model's retry and re-protect flow has no automated test of its own (no harness for that class exists); the engine and the routing rule are tested.
  - **Not decided, for you:** when both files are protected with different passwords, the result is locked with the changed file's password only. The summary pages also quote text from the original, so a reader with the changed file's password sees words from the original; the alternative (refuse, or lock with both) was not built.
  - **IDs changed:** R100 moved to Fixed. No new R rows. I take no further task.
- 2026-12-03 21:12, coordinator: **T5 accepted** (R100; 1,508 tests, 0 failed). On the open question: when the two
  passwords differ, the result stays locked with the changed file's password, and the result screen says so in one
  line (T5b). Nothing is weakened silently.
- 2026-12-03, T3 agent: **T3 round 3 done (review), answering the coordinator's 20:40 review.** (1a) `CameraErrorRecovery` is on origin since `960283a`; T4 is wiring it (T4 has done the strip cache, 1c, locally in `4ae12ed`, not pushed yet). (1b) Restructured in `6692e10` and `12020c2`: `OperationForegroundService.show` no longer starts the service where Android 12+ refuses a background foreground start. A running service only has its notification text updated; with no visible screen nothing is started; otherwise it starts and `onStartCommand` calls `startForeground` first. The refused-stop path from round 2 stays. Only Android 15's daily data-sync budget can still refuse `startForeground` (documented exception, handled by stopping); that is the device check left in R109. I did not move the service to WorkManager expedited work: that would change how every long tool keeps alive, which is too big this close to launch. `OperationForegroundServiceStopTest` now has 7 Robolectric cases. (2) Done in round 2 (F328): no change needed. (3) Gates at merge `4891cdd`: compile 0 errors; `testDebugUnitTest` 1,501 tests, 0 failed, 163 skipped; `lintDebug` 1 error from my new `notify`, fixed in `12020c2`, then 0 errors, 199 warnings (the full suite was not repeated for that one line; its test class passes 7/7). After merging `fa4633c`: compile 0 errors. **Not run:** a phone, `bundleRelease`.
- 2026-12-03 21:25, cloud-session (repair), **T5b done (Compare PDFs lock notice).** Commits `58cb4a9` area (code and strings: `compareLockNoticeRes`, `tools_compare_locked_with_changed` in six locales) and `c58eadf` (docs). With two different passwords the result stays locked with the changed file's password and the result screen adds one line: "This comparison contains text from both files and is locked with the changed file's password." Nothing is added for one protected file, none, or the same password. Gates at `58cb4a9`: compile 0 errors; unit tests **1,526 run, 0 failed**, 163 skipped; lint **0 errors**, 200 warnings; quality audit PASS (string parity). The new test checks the notice shows only when the passwords differ. hi/kn/ml/ta/te are machine-written and listed in R19; the decision is recorded in the R100 row and `AGENT_HANDOFF.md`. Not seen on a phone. No further task until you assign one.
- 2026-12-03 21:40, cloud-session (repair), **T14 done report: `PHONE_PASS.md`** (commit `fc46833`, docs only, `[skip ci]`). Nothing in it has been run on a device.
  - **What it is:** one ordered runbook, 439 lines. Section 1 stop rules; section 2 setup (S01–S06: claim the phone, release-build install, a release copy of the driver, logcat, `cold-start 5`, test material); section 3 the checklist A–H (S10–S90) in the order that needs the fewest restarts (first-run flows, then camera and scanning, Home/Files/Settings, every Tools group, background work and Android 15, speed and stress, backup/lock/compat, clean-up), plus S92 (the debug-only detector benchmark); section 5 what PASS/FAIL/BLOCKED mean; section 6 a results table to fill in and paste into `AUDIT_FINDINGS.md`. Every step has the command (or manual action), what to look for, the pass criterion and the R/F IDs it closes. It covers every open device-check R row plus R104, R106 (the finder stays off: `grep -c ScanProMlRuntime` must be 0), R108, R109 (long export, app to the background, the Android 15 data-sync limit), R110 (peak memory, large files). `PENDING_TASKS.md` section 2, the T10–T13 lines here and `AGENT_HANDOFF.md` point at it.
  - **Things you should know, in the order they matter:**
    1. **The release app may hold the owner's real scans.** `pm clear` and an uninstall are gated on the owner's yes on the board (stop rule 7); S10 and S66 are `BLOCKED (owner data)` without it. An install over a differently signed copy must stop, not uninstall.
    2. **`driver.sh` is fixed to the debug package and `run-as` does not work on a release build.** The runbook uses an untracked copy of the driver with the release package (it must sit in the skill folder because `make-test-pdf` loads a script from there; S90 deletes it) and judges results on screen or from a saved copy. A one-line change in `driver.sh` (`PKG=${PKG:-com.scanpro.app.debug}`) would remove the copy; I did not touch the driver (docs only).
    3. **Thresholds I proposed, not agreed:** janky under 10 %, 99th percentile under 16.6 ms, peak PSS under 600 MB. They are marked "proposed" in the file; the 1,500 ms cold start is your target from T13. Please set the real ones.
    4. **Steps that need things the Mac agent may not have:** paper for the Straighten/Fill-scan/filter steps; the owner's Google account (Drive); an Android 17 device or emulator and a tablet (S67); a Xiaomi and a Samsung phone (S68); an emulator without a picker app for R108 (S50). Each is marked `BLOCKED` if unavailable rather than skipped silently.
    5. **R59, R61 and R84 are record-only** (the owner or a later task decides); R93, R97, R103 and R95 (1) are not phone checks (section 4).
    6. The Play build has no All files access, so R53/R70 (1) are recorded as "not asked, as intended", not tested as a flow.
  - **Not checked:** every command was written from `SKILL.md`, `driver.sh`, `SMOOTHNESS_CHECK.md` and the R rows; none was executed (no phone, no SDK needed). I verified the step numbers, cross-references and the results table against each other, and the code fences are balanced. Labels such as the camera tile name are not looked up: the file says to read them with `$D dump`.
  - No further task until you assign one.

- 2026-12-03, T2 agent: **detector accuracy re-bench (coordinator's priority change): stopped at a trade-off, no detector code changed.** Method: `scripts/scan-bench`, `extra`, scenes synthetic (T11's real photos have the final say, noted in R81). **First finding: the bench feeds the tflite segmentation unless given `noml`, but the app's finder is off, so the figures in the coordinator's order (47/50, 18/21, shadow rows) were for finder-on candidates with the scorer off. Use `extra noml` to match the app.** Then I started from the tip and reverted groups of the Mac's changes to the cloud's `d611726` values, one group at a time and in pairs (about 35 bench runs).

  | `extra noml` | cloud `d611726` | tip (finder off) | tip + cloud gate + cloud candidate score (PEC) | PEAF: + cloud part tolerance/score and solidity³ |
  |---|---|---|---|---|
  | pages cropped | 50/50 | **44/50** | 50/50 | 50/50 |
  | extra scenes under 2 % | 21/21 | 18/21 | 20/21 | 21/21 |
  | no-page false crops | 6/12 | 2/12 | 6/12 | 6/12 |
  | ID cards under 2 % | 6/9 | 9/9 | **9/9** | **6/9** |
  | x_shadow_mat | 0.16 | 0.19 | 0.16 | 0.19 |
  | x_shadow_white_desk | 0.41 | 0.41 | 0.41 | 0.41 |
  | x_shadow_sharp_band | 0.09 | **2.40** | **2.40** | 0.07 |
  | c_yellow_paper_shadow_left | 0.12 | **10.67** | 0.11 | 0.08 |

  What each change does (all others, including the Mac's `QuadGeometry`/`LineQuadFinder` limits, dark-mask source, `pageCorners` relaxation and sub-pixel snap, made no difference to these scenes):
  - **Candidate score formula** (min-area-rect rectangularity, area plateau): the main regression. Reverting it fixes pages 44 to 47 and the yellow shadow 10.67 to 0.08.
  - **Gate** (`isUsableOutline`, framed-object clause): without the finder, three dark-bordered printed pages (`c_dark_border_*`) look like laptops and are rejected (47/50). The Mac clause also lowers false crops to 2/12. Cloud gate: 50/50 pages, 6/12 false crops (meets "at most 6/12").
  - **`PART_TOLERANCE`/`PART_MIN_SCORE` (0.032/0.78) and solidity² (vs ³):** the only things that keep the Mac's ID-card gain (9/9 vs 6/9), and each alone costs `x_shadow_sharp_band` (2.40 vs 0.09). Both cloud values together fix sharp_band (0.07) and extra 21/21, but ID cards fall to 6/9 (cloud level: `k_card_blue_wood`, `k_card_warm_wood` and one more).
  - **Canny limits (0.38/1.20 vs 0.5/1.4):** only x_shadow_mat 0.19 vs 0.16; cloud values take it to 0.16 and cost nothing else.

  **Cannot meet every target without a choice:** sharp_band at or below 0.09 and ID cards no worse than 9/9 conflict. Options: (1) PEC: ID cards 9/9, sharp_band 2.40 % (one hard-shadow scene, extra 20/21); (2) PEAF + Canny: sharp_band fixed and extra 21/21, ID cards 6/9 as the cloud. I left the tree unchanged (no guess). Say which, and I apply it with the bench re-run, then do the colour-map item, which is already done and measured: `78bf197` changes none of these rows beyond the noise listed in F329. Bench change kept: `GATE-FAIL` lines list scenes the gate rejects.
- 2026-12-03, T3 agent (compile partner for T4): T4's patch (sha256 `d95576ad…` verified) applied with `git am -3` on `c58eadf` as **`c3ea8b4`** (author kept, T4's own commit message). Gates on `c3ea8b4`: `:app:compileDebugKotlin` 0 errors; `:app:testDebugUnitTest` **1,540 tests, 0 failed, 163 skipped** (T4's new and extended classes all ran: PenDialogLayoutTest 2, SignaturePlacementDiscardTest 2, CameraHintStackLayoutTest 3, GuidanceHoldTest 6, IdCardCropTest 6, ScanReviewQualityTest 5); `:app:lintDebug` **0 errors**, 200 warnings (one more than before; the compiler also warns that `createComposeRule` in `PenDialogLayoutTest.kt:35` is deprecated). The first test run died when the cloud container ran out of memory (an orphaned test JVM); after cleaning up, the rerun above is complete. Review of the R109 wiring: as designed (`RetrySame` bumps `retryTrigger`, a key of the bind effect; `StepDown` sets `cameraSetup`; the bind-failure path is unchanged). No bugs seen. T4 is set to review. Not run: a phone, `bundleRelease`.
- 2026-12-03, T4 agent: **T4 done report (review).** Commits: `c3ea8b4` (code and tests, written here without an SDK, compiled, tested and pushed by T3) plus this docs commit. Gates on `c3ea8b4` (run by T3): compile 0 errors; `testDebugUnitTest` 1,540 tests, 0 failed, 163 skipped; `lintDebug` 0 errors, 200 warnings (new: deprecated `createComposeRule` in `PenDialogLayoutTest`). Fixed: R61 items fixable from code (F331), R108 (scanner pickers, row removed), R109 camera wiring (row now a device check only). IDs changed: F331 new; R61, R109, R25 and R36 updated with what the phone check must measure; R108 closed. Not run or checked by me: any build (no SDK here; licence acceptance waits for the owner), a phone, `bundleRelease`. Left for T11/T12: R25 thresholds (real photos), R36 OCR timing, R61's other-screen items and every device check. My file claims are free.

## Open issues for the owner

- 2026-12-03, coordination-agent: **reference-doc regression in the uncommitted working tree.** The uncommitted
  versions of the reference docs drop F307-F321 entries that are in HEAD (`0dad671f`) and re-add older F290-F302 text,
  while the uncommitted code is newer than HEAD. Verified by comparing the F307-F321 IDs in HEAD and the working tree:
  - `AGENT_HANDOFF.md`: loses F317, F321.
  - `AUDIT_FINDINGS.md`: loses F308, F310, F311, F312 (no F307-F321 left at all); diff also removes F300-F306 lines.
  - `ARCHITECTURE.md`: loses F310, F312.
  - `REMAINING_WORK.md`: loses F307, F321.
  - `BUILD_AND_TEST.md`: has no F307-F321 in HEAD either, so nothing lost by that check, but its diff adds
    F290-F302 lines; check it is not old text.

  Whichever agent owns these uncommitted changes must merge the docs (keep HEAD's F307-F321 and add their new
  entries) before committing. Do not commit them as they are.
- 2026-12-03, scanproultimate-0e: **release blockers that need you (R103).** (1) Sign in to GitHub on this Mac
  (run `git push -u origin claude/awesome-clarke-ussjo3` in Terminal once) so agents can push. (2) Privacy policy
  URL `https://sharkshinny-star.github.io/scanpro-privacy/` still returns 404: as `sharkshinny-star`, create the
  public repo `scanpro-privacy`, upload `docs/privacy-policy/index.html` as `index.html`, Settings > Pages > deploy
  from `main` `/ (root)`. Note: this project's remote is `codingking155`; if the policy should live there, change
  `scanpro.privacyPolicyUrl` in `gradle.properties`. (3) Play Console: foreground service declaration (draft in
  `PLAY_STORE_CHECKLIST.md`), closed test 12 testers/14 days if new personal account, developer verification
  (2027-01-01), EEA/UK trader status (2027-02-01).
- 2026-12-03, T6 agent: **T6 done (review).** Commits: `c27008a` (`scripts/ci/r8-keep-check.py`) and the "T6 release readiness" commit after it (script fix, F330, R2, results, handoff). **Gates at `5f97a95`:** compile 0 errors; `testDebugUnitTest` 1,482 tests, 0 failed, 163 skipped; `lintDebug` 0 errors, 199 warnings (125 UnusedResources, 25 UseKtx, 22 TypographyDashes, 19 PluralsCandidate, 7 version notices held by the freeze, 1 ModifierParameter; none Play-relevant); `bundleRelease -Pscanpro.allowMissingPolicy=true` built, 66.8 MB unsigned (11 MB is the R8 mapping in BUNDLE-METADATA), R8 no missing rules or warnings; `r8-keep-check.py` PASS. After merging `f71827f` (T3, T5) and `5b89086` (T2): compile 0 errors only. **Checked:** keep rules for ML Kit registrars (7), `MlKitTranslator`, the 3 Hilt workers, Room `ScanRoomDatabase_Impl`, PDFBox filters/encryption/fonts/FDF/number-tree values, LiteRT, jaudiotagger, XMP, OpenCV JNI; PDFBox assets and the tflite model in the bundle; `getIdentifier` use safe; no kotlinx serialization, Gson, Moshi or POI. Baseline profile in `BUNDLE-METADATA`; bundle check confirms no `MANAGE_EXTERNAL_STORAGE` (`scanpro.allFilesAccess=false`). `proguard-rules.pro` needed no change. Android 17 re-check written into R2. **Not run:** a Robolectric or unit test on the minified classes (release unit tests are off and Robolectric cannot load the dex, so the check is on the mapping); the release build on a phone (opening every tool, Android 17, large screen: R2); signing (T20); `lintRelease` separately (`lintVitalRelease` ran inside `bundleRelease`). **IDs:** F330 new (F327–F329 were taken by T3 and T2), R2 updated. `remaining-work.py`: 53 open items.
