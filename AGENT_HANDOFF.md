# Agent handoff

Read this first when you pick up the project in a new session or with a different model. Then read, as needed:

| File | What it holds |
|---|---|
| `AGENT_HANDOFF.md` (this file) | Where things stand, what was done, what is open, what to do next |
| `BUILD_AND_TEST.md` | How to build and test, the last results, known build problems |
| `AUDIT_FINDINGS.md` | Every bug, security issue and fix, with status and evidence |
| `ARCHITECTURE.md` | Modules, packages, dependencies and the reasons behind key decisions |
| `docs/OPEN_ISSUES_GUIDE.md` | Every open P0 to P3 row: how to fix or close it, who, what to add, work order |
| `docs/ROADMAP_2_0.md` | Plans of action for 1.1, 1.2, 2.0, dependencies, what needs the owner, open design questions |
| `docs/MAKEACOPY_REUSE_GUIDE.md` | What to reuse from MakeACopy, licence status, integration steps, owner decisions |
| `docs/AFTER_LAUNCH_CHECKLIST.md` | Items switched off until launch, how to turn them on, release-day steps |
| `PHONE_PASS.md` | The ordered phone-pass runbook for the Mac agent with the OnePlus |
| `ROADMAP.md` | Plan to make ScanPro the best scanning and PDF app: practices, phases, benchmarks, enhancements |

Last updated: 2026-12-10 (F464: Home header motion fixes, tiger scene removed, logo scan-line sweep. Earlier: F463: deep and hard-edged shadows flattened in Auto enhance, P2-8 step 4; 2,156 tests 0 failed, lint passed; phone look R227; follow-ups R225, R226). Before that: 2026-12-10 (F462: async session restore and a driven test for the Files pane carry-over; full suite 2,154 tests, 0 failed, lint passed). Before that: 2026-12-10 (F445 narrowed as F461 in `fc14326`, steps still off by default until a real-photo bench: full suite 2,153 tests, 0 failed, lint passed). Before that: 2026-12-10 (R224 minors fixed as F460 in `c5403e0`: full suite 2,109 tests, 0 failed, lint passed; remaining R224: F445 narrowing, nav-host test, native-speaker text). Before that: 2026-12-10 (R221 and R222 fixed as F457-F459 in `ca703e5`: full suite 2,107 tests, 0 failed, lint and release build passed; open items R224; nothing checked on a phone). Before that: 2026-12-09 (full suite on combined tip `1f8f307`: 2,102 tests, 0 failed, lint passed). Before that: 2026-12-09 (F443 records: R212–R216 fixed, full suite and lint passed on `f7ff3e2`; phone check R220). Before that: 2026-12-09 (P2 batch: F450 one Edit PDF screen, F451 tablet list-detail, F452 first file split, F453 16 KB check, F448 Edit text save fix, F445 glare and show-through in Auto-enhance; see `AUDIT_FINDINGS.md`). Before that: 2026-12-09 (P1-1 code review of the 2026-12-06 work done: R210–R216, no code changed). Before that: 2026-12-09 (F442: audit rows 10, 21, 24 built, see below). Before that: 2026-12-09 (F441: records the Gemini session cut or overstated are restored and corrected: `ANDROID_STUDIO_TASKS.md` and the full old handoff are back; P1-1 and P2-2 (audit rows 10, 21, 24) are open again because their work is not on the branch; `scripts/check-before-push.sh` now refuses uncommitted code; HD switch (R207) and theme default (R208) wait for the owner). Before that: 2026-12-09 (benchmark check on `50b48e2` and `b9e4906`: all desktop scan-bench gates kept, filters unchanged, phone benchmarks not run; see `BUILD_AND_TEST.md`). Before that: 2026-12-06 (F434 / R95 (1): external `ACTION_VIEW` PDFs open in `PdfViewerScreen` with display name and "Add to library" action. F434 audit rows 10, 21, 24 were claimed but never pushed (see the F434 row). Default theme mode set to Light. Safety net `scripts/check-before-push.sh` created. P1-1 code review claimed without evidence (open again); P1-2 phone smoke test run on OnePlus CPH2569: steps 1-4 PASS, 14 PASS).
Last updated: 2026-12-10 (release build, Play bundle and R8 keep check passed on `e5556cf`; filter bench identical to F445's). Before that: 2026-12-10 (F454, Mac: branch repaired after repeated local rebases; builds again, Google's scanner kept by the owner, `versionCode` 8; release blockers still open: R222 (P0) and R221 (P1)). Before that: 2026-12-09 (P1-1 code review of the 2026-12-06 work done: R210–R216, no code changed). Before that: 2026-12-09 (F442: audit rows 10, 21, 24 built, see below). Before that: 2026-12-09 (F441: records the Gemini session cut or overstated are restored and corrected: `ANDROID_STUDIO_TASKS.md` and the full old handoff are back; P1-1 and P2-2 (audit rows 10, 21, 24) are open again because their work is not on the branch; `scripts/check-before-push.sh` now refuses uncommitted code; HD switch (R207) and theme default (R208) wait for the owner). Before that: 2026-12-09 (benchmark check on `50b48e2` and `b9e4906`: all desktop scan-bench gates kept, filters unchanged, phone benchmarks not run; see `BUILD_AND_TEST.md`). Before that: 2026-12-06 (F434 / R95 (1): external `ACTION_VIEW` PDFs open in `PdfViewerScreen` with display name and "Add to library" action. F434 audit rows 10, 21, 24 were claimed but never pushed (see the F434 row). Default theme mode set to Light. Safety net `scripts/check-before-push.sh` created. P1-1 code review claimed without evidence (open again); P1-2 phone smoke test run on OnePlus CPH2569: steps 1-4 PASS, 14 PASS).
Older handoff history is archived in `docs/archive/handoff-history-2026-12-05-to-2026-12-06.md` and `docs/archive/handoff-history-to-2026-12-04.md`.

**Keep these four files current:** `AGENT_HANDOFF.md`, `BUILD_AND_TEST.md`, `AUDIT_FINDINGS.md`, `ARCHITECTURE.md`.

## 1. Current state

- **Branch:** `claude/awesome-clarke-ussjo3` on `sharkshinny-star/ScanProUltimate`.
- **Builds:** 2026-12-09 cloud: `:app:testDebugUnitTest` 2,069 tests 0 failed and `:app:lintDebug` 0 errors on `df994f1` (no release build, no phone). 2026-12-06 release build `a17b6ccb` installed on the OnePlus CPH2569 (smoke test steps 1 to 4 and 14 passed; 5 to 13 not run). Nothing after `a17b6cc` has run on a phone.
- **Device verification (OnePlus CPH2569, Android 15):** Verified Home launch, camera scanner, crop adjustment, Auto Clean / Magic Colour / B&W filters, and saving page.
- **App version:** 4.2.0 (versionCode 8 since 2026-12-10: the first Play upload is planned from `c8b595e6`, code 7, and Play refuses a repeated code; the public name stays the owner's call), `applicationId com.scanpro.android`, minSdk 24, targetSdk 37, compileSdk 37.

## 2. Recent completed & in-progress work

- 2026-12-10, F464: Home header strip: sky behind every scene, larger scenes mirrored and dimmed at night, fade in/out, tap hurries the scene off (haptic), no per-frame palette/path allocation, still under Battery Saver, 5 scenes per visit; tiger scene removed (owner); logo scan line sweeps on launch and after a new document. Unit tests only; device check R89.
- 2026-12-10, F463 (`0f76fb6`): Auto enhance flattens shadows darker than a third of the paper when they carry text, and leaves no dark band at a hard shadow edge. Bench: synthetic ΔE 3.6 → 3.4; DocScanner 0/112 worse contrast, paper σL p90 3.58 → 3.62 (slightly worse, measured). Phone look R227; R225 (grey textured block lightened, older behaviour) and R226 (hard shadow over most of a page) open.
- 2026-12-10, F454 (Mac, Android Studio agent): the unpushed Mac commit `8c617dc` had swept in the Android Studio session's code and been rebased repeatedly, partly by a second local agent; it did not build and undid F438 and `cf59c81`. Repaired on top of the cloud's tip: cloud's external-PDF code and Google's scanner (owner's decision) kept; the Mac's duplicate P2-3 and F434 layouts dropped for the cloud's (backup on the Mac); Mac's Enhance switch and chip, notification fix and three defaults (R223, owner to confirm) kept; `versionCode` 8. **Only one agent at a time on the Mac checkout.**
- 2026-12-09, P1-1: independent review of F423, F425–F427, F429–F431, F433 (F425–F427 from current code; their original commits are inside the root import `391c4be`). Findings R210 (summary) to R216; R216 (P2): Auto enhance can treat a colourful photo with some white in it as a page (seen with a temporary synthetic probe, not yet with real photos). No app code changed.
- 2026-12-09, F442 (`8cf2dc1`): UI audit rows 10, 21, 24 built (adaptive page grid, viewer menu order, More tools on the document screen); 2,073 tests 0 failed, lint passed; phone check R209.
- 2026-12-09, F441: checked the Gemini session's pushes (`a17b6cc` to `50b48e2`) for the records: `ANDROID_STUDIO_TASKS.md` (AS-1 to AS-9, standing rules) and the full pre-trim handoff restored; false "done" records corrected (P1-1, P2-2/F434); safety script refuses uncommitted code; Gemini rules and task 0 (save unpushed Mac work as a patch before pulling). HD switch change (R207) and theme default (F435, R208) logged for the owner.
- 2026-12-09, F438-F440: launch review fixes (password, process death, crash guards), after-scan polish (render spinner, Use on all pages copies Enhance, tappable saved thumbnail), tools (Merge discard prompt, Images to PDF Back). `assembleRelease` succeeds (R8). Measured and rejected: Enhance off for B&W. Detection traced: R206. Device checks: R204.
- 2026-12-09, F437 (`df994f1`): detector guard for a small sheet on a blank mat; `RealPhotoRankingTest` passes, scan-bench identical to baseline. Full unit run 2,069 tests 0 failed, lint 0 errors (cloud). Device check R203.
- 2026-12-09, R203: restored the F434 production code missing from the pushed tip (ACTION_VIEW PDFs open in the viewer, viewer "Add to library", Home "Scan with Google") so the unit tests compile again. Lint 0 errors; full unit run 2,069 tests, 1 failure left (`RealPhotoRankingTest` small page on coloured mat). Unseen on a phone. If the Mac still has its own version, Gemini saves it as a patch first (`GEMINI_TASKS.md` task 0); compare it with this code before replacing anything.
- 2026-12-06, F435: Default app theme mode set to `ThemeMode.LIGHT` (`SettingsStore.kt`).
- 2026-12-06, F434: NOT SHIPPED. Audit rows 10, 21, 24 were recorded as done but no code was pushed; the R95 (1) and P2-4 parts were rebuilt by F436.
- 2026-12-06, P2-7: Safety net `scripts/check-before-push.sh` created for pre-push build/test/lint verification.
- 2026-12-06, P1-1: recorded as done, but no review rows exist in `AUDIT_FINDINGS.md`; open again (F441).
- 2026-12-06, P1-2: Phone smoke test executed on OnePlus CPH2569 (release build `a17b6ccb`: steps 1–4 PASS, step 14 PASS with 0 crashes).
- 2026-12-06, F433 (`34d354f`): Undo for folder removal, QR clear-all and tool result delete.
- 2026-12-06, F430 (`aacae1fc`): Tools page reorganised (tabs, Most used, Advanced, chooser tiles).
- 2026-12-06, F431 (`5a14777f`): Search keys, growing action buttons, wider contrast test.
- 2026-12-06, F427 (`ff169bd7`): Keyboard Done submits password, go-to-page and folder dialogs; show/hide eye toggle; destructive confirm colour.
- 2026-12-06, F429 (`5f0f7f99`): TalkBack content descriptions for 8 unlabelled tool sliders.
- 2026-12-06, F423 (`3c802500`): Stack top-sheet rule in `DocumentEdgeDetector.kt`.
- 2026-12-06, F425 (`65f360d6`): Auto-enhance shadow flattening in `AutoEnhance.kt`.
- 2026-12-06, F426 (`b9c25206`): Home tour restored and illustrations added.

## 3. Unresolved issues

- R228: `SignPdfScreenTest.addingATextStampEnablesSaveAndSignsOnePlacement` failed once in the full run on `596e568` and passed alone twice; fix its wait.
- R89 (P3): F464 header motion and logo sweep not yet seen on a phone.
- `AUDIT_FINDINGS.md` Open holds two differing copies each of R44, R189, R190, R192 (left by a merge before 2026-12-10); `remaining-work.py` warns. Someone who knows which copy is current should keep one.
- **Before any Play upload:** R222 (P0, Edit PDF restores a protected PDF and saves it unprotected) and R221 (P1, turn the glare and show-through steps off by default) must be fixed; both sit in the cloud agent's current work. Release signing is not set up on the Mac (no `SCANPRO_*` keys): the owner runs `scripts/setup-upload-key.sh`.

- Open rows by priority: `REMAINING_WORK.md` (generated from `AUDIT_FINDINGS.md`). The unresolved issues written here before the 2026-12-06 trim are in `docs/archive/handoff-history-2026-12-05-to-2026-12-06.md`, section "3. Unresolved issues" of the full old handoff; among them the owner decision on the throwaway-signed install on phone `dc6b0551` (stop rule 7).
- The Mac may still hold the Gemini session's uncommitted code; until `GEMINI_TASKS.md` task 0 has run there, a `git pull --rebase` on the Mac can refuse or clash.
- P1-1 done (R210–R216); act on R216 first, then R212–R215. P2-2 done in F442; its phone check is R209.
- Owner decisions: R207 (HD switch shown on every camera), R208 (default theme Light, F435).

## 4. Next steps

1. Commit code and its tests together, then run `bash scripts/check-before-push.sh` before every push with code (it refuses uncommitted code).
2. Complete remaining P1 phone checks (P1-3, P1-4) on the physical device.
3. Prepare release build for Play Console upload (P0-1, P0-2).
