# Plan: split the few very large files (after 1.0)

Last updated: 2026-12-06, by the coordinator session. Status: **plan only, not started. Do not do this before the 1.0
upload** (Play build `c8b595e6`). Read `PROJECT_CONTEXT_FOR_AGENTS.md` first; its rules and gates apply.

## Why

The codebase is medium-sized: about 109,000 lines in 362 Kotlin files, about 300 lines per file on average. The
packages were tidied on 2026-12-05 (T117/T118) and `ArchitectureRulesTest` guards the layering. What is left is a
handful of very large files. They make every change in those screens slower, riskier and more expensive, and two
agents cannot safely work in the same screen.

**What splitting gives:** faster and safer edits, fewer tokens per task, parallel work.
**What it does not give:** the app does not run faster and no bug is fixed. This is not a user-visible change, so it
must be a change with **zero behaviour difference**.

## The files (measured 2026-12-06)

| # | File (under `app/src/main/java/com/example/scanpro/`) | Lines | Shape today | Split? |
|---|---|---|---|---|
| 1 | `scanner/ui/CameraScannerScreen.kt` | 2,507 | **One composable function, `CameraScannerScreen`, holds almost all of it** (5 top-level declarations) | **Yes, first** |
| 2 | `feature/document/DocumentScreen.kt` | 1,668 | Two big composables (`DocumentRoute`, `DocumentDetailScreen`) | Yes |
| 3 | `feature/tools/PdfToolsScreen.kt` | 1,653 | Two overloads of `PdfToolsScreen` plus helpers and previews | Yes |
| 4 | `feature/tools/PdfToolsViewModel.kt` | 1,358 | One class | Yes |
| 5 | `imaging/PdfToolsEngine.kt` | 1,491 | 17 top-level declarations, many tools in one file | Yes |
| 6 | `scanner/DocumentEdgeDetector.kt` | 1,402 | The page finder | Only with the benchmark proving identical results |
| 7 | `feature/tools/pages/PageToolPages.kt` | 1,344 | Tool pages | Optional, after 3 |
| 8 | `imaging/OfficeToHtml.kt` | 1,396 | One converter | No need unless it is being changed |
| 9 | `core/designsystem/scenes/header/ScanProBoatChariotAnimations.kt`, `scenes/HeaderScenes.kt` | 5,765 and 1,899 | Drawing code, rarely touched | **No** |

Do not split the app into more Gradle modules: at this size it adds build complexity for no gain.

## Rules for every split

1. **One file per task, one task at a time.** Check `AGENT_COORDINATION.md`; nobody else may be editing that screen.
2. **Move, do not rewrite.** Cut and paste code into new files in the same package. No renames of public names, no
   logic changes, no "while I am here" fixes, no string changes. A bug you notice goes into `AUDIT_FINDINGS.md` as an
   R row, not into this commit.
3. **Keep visibility tight.** Things that were `private` in the big file become `internal` only when another new file
   needs them; never `public`.
4. **Same package unless there is a reason.** A new sub-package needs `ArchitectureRulesTest` to still pass, and a
   line in `ARCHITECTURE.md`.
5. **Order of state in a composable must not change.** `remember`, `LaunchedEffect`, `DisposableEffect` and
   `rememberSaveable` calls must stay in the same order and under the same conditions, or state is lost on rotation
   and process death.
6. **Commit in small steps** (one extraction per commit) so a problem can be traced to one move.

## How to split each file

### 1. `CameraScannerScreen.kt` (the hard one)

It is a single function of about 2,400 lines, so this is not "move functions to files". It is extraction from one
function. Parts already live beside it (`CameraScannerParts.kt`, `ScannerQualityIndicators.kt`, `BookSplitOverlay.kt`,
`QrOverlay.kt`, `ScanReviewParts.kt`): follow that pattern.

Steps, each its own commit, tests after each:

1. **Map it first (no code change).** List, with line ranges: state declarations; camera binding and lifecycle
   effects; analysis and auto-capture wiring; capture and save; error handling and the Google-scanner fallback
   (`showCompatScanner`, `onFallback`); permission handling; each visible block (top bar, mode row, shutter row,
   overlays, hints, dialogs, sheets). Put the map at the top of the task's board note.
2. **Extract pure UI blocks first** (lowest risk): each visible block becomes a `@Composable internal fun` in a new
   file such as `CameraTopBar.kt`, `CameraModeRow.kt`, `CameraShutterRow.kt`, `CameraHints.kt`, `CameraDialogs.kt`.
   They take values and callbacks as parameters; they hold no camera state.
3. **Extract the state into a holder:** a `CameraScannerState` class created by `rememberCameraScannerState(...)`,
   holding the flags and values the blocks read. Keep `rememberSaveable` keys and types exactly as they are.
4. **Extract effects last** (highest risk): camera binding, analysis and capture each into a small composable or
   function that takes the state holder. Do not change keys of `LaunchedEffect`/`DisposableEffect`.
5. **Target:** `CameraScannerScreen` itself under about 400 lines, reading as a list of the blocks.

Tests to add before step 2 if missing: a Robolectric test that renders the real camera screen with a fake camera and
asserts the top bar, mode row, shutter and fallback action exist and have bounded sizes (pattern
`FilesTopBarLayoutTest`). Run it after every extraction.

### 2. `DocumentScreen.kt`

Keep `DocumentRoute` (state and navigation) in the file. Move out of `DocumentDetailScreen`: the page grid/list, the
top bar and menus, the bottom actions, each dialog and sheet, and selection-mode UI, each to its own file in
`feature/document/`. Same order: pure UI first, state holder second, effects last.

### 3. `PdfToolsScreen.kt` and 4. `PdfToolsViewModel.kt`

- Screen: one file for the tool grid, one for search/filter, one for the progress and result dialogs, one for the
  file pickers (`PickedFileNames` and friends); previews move with what they preview.
- ViewModel: do not split the class into several ViewModels (that changes behaviour and state survival). Instead move
  each tool's request-building and result-handling into `internal` helper classes or functions grouped by tool family
  (organise pages, security, convert, optimise), called from the one ViewModel. Public API of the ViewModel unchanged.

### 5. `PdfToolsEngine.kt`

Group the 17 declarations by tool family into files in `imaging/` (for example merge/split, page operations,
security, compress, stamps/numbers). Keep one thin `PdfToolsEngine` entry point with the same function names so
callers do not change. Security-sensitive code (redaction, passwords) moves **unchanged, byte for byte**, and its
tests must pass untouched.

### 6. `DocumentEdgeDetector.kt` (only if needed)

Split by stage (edge maps, candidate generation, scoring/ranking, gates) into files in `scanner/`. Accept only if
`scripts/scan-bench` gives **identical** numbers on every set before and after (not "about the same"). Constants move
with their stage and keep their values.

## Checks after each file (all must pass before the next file starts)

1. Affected tests while working; then the full unit suite and lint, separately:
   `./gradlew -Xmx3g --no-build-cache --max-workers=2 :app:testDebugUnitTest`, then `:app:lintDebug`.
2. `ArchitectureRulesTest` green without loosening it.
3. `./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false` and the R8 keep check (moved code can lose keep
   rules or reflection names).
4. For files 1 and 6: scan-bench, identical numbers.
5. `git diff --stat` shows only moves: lines added and removed are close to equal, no changes in `res/`.
6. Phone smoke test by the Mac agent on the release build: open the screen, use each control once, rotate the phone,
   send the app to the background and return, check nothing reset. Record PASS or FAIL in `AUDIT_FINDINGS.md`.
7. A different session reviews the diff for hidden behaviour changes.

## What can break, and how it shows

| Risk | How it shows | Guard |
|---|---|---|
| State order changed in a composable | Settings or mode reset on rotation or after returning to the app | Rule 5; rotation and background step in the smoke test |
| Effect keys changed | Camera does not restart, or restarts in a loop; auto-capture stops | Extract effects last, unchanged; camera screen test |
| Visibility widened or names clash | Compile errors, or the wrong function called | `internal` only; full compile and tests |
| R8 removes or renames moved code | Crash in the release build only | `bundleRelease` + keep check |
| Page-finder constants moved wrongly | Detection numbers shift | Identical scan-bench results |
| Two agents edit the same screen | Rebase conflicts, lost changes | One file per task; board row; rebase only, never merge |

## Order, effort, model

| Order | File | Estimate | Model |
|---|---|---|---|
| 1 | `CameraScannerScreen.kt` | 2 to 3 hours | Sonnet, reviewed by Fable or Opus (camera lifecycle is delicate) |
| 2 | `DocumentScreen.kt` | 1 to 1.5 hours | Sonnet |
| 3 | `PdfToolsScreen.kt` | 1 hour | Sonnet |
| 4 | `PdfToolsViewModel.kt` | 1 hour | Sonnet |
| 5 | `PdfToolsEngine.kt` | 1 hour | Sonnet |
| 6 | `DocumentEdgeDetector.kt` | only when the finder is next worked on | Opus or Fable |

Do file 1 before the Google-scanner button, the 50 MP camera path and capture guidance, since all three land in that
screen (`docs/SCANNER_OPTIONS_MAKEACOPY_VS_GOOGLE.md`, `docs/TECH_UPGRADE_PLAN.md`).

## Two safeguards to build first (they make this and every later change safer)

1. `scripts/check-before-push.sh`: one command that runs the unit suite, lint, scan-bench gates and (with a flag) the
   release build, in order, and exits non-zero on any failure. Every brief then says: no push without it.
2. A 10-minute phone smoke test for the Mac agent (install, open, scan one page, save, export a PDF, open each tool
   once, look for crashes), built on `scripts/phone-release.sh` and the `run-scanproultimate` skill.

## Done means

Each split file's screen behaves exactly as before on a phone, all gates are green, the diff is moves only, a second
session has reviewed it, and `ARCHITECTURE.md` lists the new files.
