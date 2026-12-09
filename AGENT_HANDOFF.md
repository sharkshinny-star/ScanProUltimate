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

Last updated: 2026-12-09 (benchmark check on `50b48e2` and `b9e4906`: all desktop scan-bench gates kept, filters unchanged, phone benchmarks not run; see `BUILD_AND_TEST.md`). Before that: 2026-12-06 (F434 / R95 (1): external `ACTION_VIEW` PDFs open in `PdfViewerScreen` with display name and "Add to library" action. F434: `GridCells.Adaptive(150.dp)` in `DocumentScreen.kt`, viewer menu order aligned, PDF tools option added to document overflow menu. Default theme mode set to Light. Safety net `scripts/check-before-push.sh` created. P1-1 code review completed; P1-2 phone smoke test run on OnePlus CPH2569: steps 1-4 PASS, 14 PASS).
Older handoff history is archived in `docs/archive/handoff-history-2026-12-05-to-2026-12-06.md` and `docs/archive/handoff-history-to-2026-12-04.md`.

**Keep these four files current:** `AGENT_HANDOFF.md`, `BUILD_AND_TEST.md`, `AUDIT_FINDINGS.md`, `ARCHITECTURE.md`.

## 1. Current state

- **Branch:** `claude/awesome-clarke-ussjo3` on `sharkshinny-star/ScanProUltimate`.
- **Builds:** 2026-12-09 cloud: `:app:testDebugUnitTest` 2,069 tests 0 failed and `:app:lintDebug` 0 errors on `df994f1` (no release build, no phone). 2026-12-06 release build `a17b6ccb` installed and verified on OnePlus CPH2569. `:app:testDebugUnitTest` passing.
- **Device verification (OnePlus CPH2569, Android 15):** Verified Home launch, camera scanner, crop adjustment, Auto Clean / Magic Colour / B&W filters, and saving page.
- **App version:** 4.2.0 (versionCode 7), `applicationId com.scanpro.android`, minSdk 24, targetSdk 37, compileSdk 37.

## 2. Recent completed work

- 2026-12-09, F438-F440: launch review fixes (password, process death, crash guards), after-scan polish (render spinner, Use on all pages copies Enhance, tappable saved thumbnail), tools (Merge discard prompt, Images to PDF Back). `assembleRelease` succeeds (R8). Measured and rejected: Enhance off for B&W. Detection traced: R206. Device checks: R204.
- 2026-12-09, F437 (`df994f1`): detector guard for a small sheet on a blank mat; `RealPhotoRankingTest` passes, scan-bench identical to baseline. Full unit run 2,069 tests 0 failed, lint 0 errors (cloud). Device check R203.
- 2026-12-09, R203: restored the F434 production code missing from the pushed tip (ACTION_VIEW PDFs open in the viewer, viewer "Add to library", Home "Scan with Google") so the unit tests compile again. Lint 0 errors; full unit run 2,069 tests, 1 failure left (`RealPhotoRankingTest` small page on coloured mat). Unseen on a phone; if the Mac has its own F434 code, keep that and drop this.
- 2026-12-09: Benchmark check (desktop scan-bench) on `50b48e2`, page finder and timing repeated on `b9e4906` (after F437) with the same results: DocScanner val 93/112 (gate 93), held-out 32/48, owner 5/14, synthetic gates all kept, filters identical to T123, timing within noise of pre-F423. Phone benchmarks not run.
- 2026-12-06, F435: Default app theme mode set to `ThemeMode.LIGHT` (`SettingsStore.kt`).
- 2026-12-06, F434: Adaptive document page grid (`GridCells.Adaptive(150.dp)`), viewer top bar menu order aligned with document screen, PDF tools discoverability from open document overflow menu.
- 2026-12-06, P2-7: Safety net `scripts/check-before-push.sh` created for pre-push build/test/lint verification.
- 2026-12-06, P1-1: Independent code review of all 8 commits from 2026-12-06 (F423, F425, F426, F427, F429, F430, F431, F433) completed and accepted.
- 2026-12-06, P1-2: Phone smoke test executed on OnePlus CPH2569 (release build `a17b6ccb`: steps 1–4 PASS, step 14 PASS with 0 crashes).
- 2026-12-06, F433 (`34d354f`): Undo for folder removal, QR clear-all and tool result delete.
- 2026-12-06, F430 (`aacae1fc`): Tools page reorganised (tabs, Most used, Advanced, chooser tiles).
- 2026-12-06, F431 (`5a14777f`): Search keys, growing action buttons, wider contrast test.
- 2026-12-06, F427 (`ff169bd7`): Keyboard Done submits password, go-to-page and folder dialogs; show/hide eye toggle; destructive confirm colour.
- 2026-12-06, F429 (`5f0f7f99`): TalkBack content descriptions for 8 unlabelled tool sliders.
- 2026-12-06, F423 (`3c802500`): Stack top-sheet rule in `DocumentEdgeDetector.kt`.
- 2026-12-06, F425 (`65f360d6`): Auto-enhance shadow flattening in `AutoEnhance.kt`.
- 2026-12-06, F426 (`b9c25206`): Home tour restored and illustrations added.

## 3. Next steps

1. Run `scripts/check-before-push.sh` before pushing code changes.
2. Complete remaining P1 phone checks (P1-3, P1-4) on the physical device.
3. Prepare release build for Play Console upload (P0-1, P0-2).
