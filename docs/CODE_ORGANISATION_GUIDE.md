# How to keep the code neat (for every agent that writes code)

Last updated: 2026-12-06, by the coordinator session. Read before adding or moving code. The aim: any agent can find
where something lives in one `grep`, change it without reading 2,000 lines, and not break a neighbour.
Background: `ARCHITECTURE.md`, `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md`. Splitting today's oversized files:
`docs/CODE_SPLIT_PLAN.md`.

## 1. The shape of the code

All under `app/src/main/java/com/example/scanpro/`. Think of four layers; code may use what is **below** it, never
what is above.

```
4  Screens          feature/<name>/   scanner/ui/   ui/   navigation/   widget/
3  Shared UI        core/ui/   core/designsystem/
2  Engines          imaging/   scanner/ (not scanner/ui)   ocr/   intelligence/   backup/   work/
1  Data and basics  data/   model/   core/ (text, operations, security, concurrent, util, di, ...)
```

- **Screens** show things and react to taps. No image processing, PDF writing or database queries in a composable.
- **Engines** do the work. No Compose imports; they can be tested without Android UI.
- **Data** stores and loads. No Compose, no screens.
- `ArchitectureRulesTest` enforces this from import lines. Existing exceptions are listed in
  `app/src/test/.../architecture/baseline.txt`; that list may only shrink. **Never add a line to the baseline to make
  your change pass; move the code instead.**

## 2. Where does my new code go?

| I am adding... | Put it in | Not in |
|---|---|---|
| A new screen or a part of one feature's screen | `feature/<that feature>/` | `ui/`, `core/ui/` |
| A UI piece used by two or more features | `core/ui/` | a feature folder that others then import |
| Colours, shapes, icons, illustrations | `core/designsystem/` | screens |
| A PDF or image operation | `imaging/` (one file per tool family) | a ViewModel or a screen |
| Page finding, auto-capture, camera logic | `scanner/` | `scanner/ui/` |
| Camera screen UI | `scanner/ui/` | `scanner/` |
| Text recognition | `ocr/` (and its entry point in `imaging/` as today) | screens |
| Stored settings, database, files on disk | `data/` | ViewModels |
| A plain data type shared across layers | `model/` | `data/` if screens need it |
| Background jobs | `work/` | ViewModels |
| A helper used everywhere | `core/util/` or the specific `core/<topic>/` | a new top-level package |
| A new tool tile | `feature/tools/ToolCatalogue.kt` (keep ids stable) | hard-coded in a screen |
| User-visible text | `res/values/strings_<area>.xml`, British English | string literals in code |

Do not create a new top-level package or Gradle module without writing the reason in `ARCHITECTURE.md` first.

## 3. One screen, four kinds of file

For a feature screen, keep this split (names are the pattern, not a rename order for old code):

| File | Holds | Must not hold |
|---|---|---|
| `XxxRoute.kt` | Gets the ViewModel, collects state, handles navigation | Layout details |
| `XxxScreen.kt` | The layout: takes state and callbacks as parameters | ViewModel access, file or database work |
| `XxxParts.kt`, `XxxDialogs.kt` | Smaller composables of that screen | Other screens' parts |
| `XxxViewModel.kt` + `XxxState.kt` | State and what happens on each action; calls engines and data | Compose UI, Android `Context` kept in fields |

Rules of thumb:
- A composable takes **values and callbacks**, not a ViewModel. Then it can be previewed and tested alone.
- State that must survive rotation or the app being killed uses `rememberSaveable` or the ViewModel's saved state;
  say which in a comment when it is not obvious.
- Long work never runs in a composable or on the main thread: ViewModel scope with the project's dispatchers
  (`core/concurrent/`), cancellable, with progress.

## 4. Size limits (soft, but explain yourself if you pass them)

| Thing | Aim | Stop and split at |
|---|---|---|
| A file | under 400 lines | 800 lines |
| A function or composable | under 60 lines | 150 lines |
| Parameters of a composable | under 10 | 15: group them into a state class and an actions class |
| A ViewModel | one screen's concerns | when it serves two screens |

The existing giants (`CameraScannerScreen.kt` 2,507 lines in one function, `DocumentScreen.kt`, `PdfToolsScreen.kt`,
`PdfToolsViewModel.kt`, `PdfToolsEngine.kt`) are **not** the pattern to copy. **Do not add to them:** put new code in
a new file beside them and call it. Splitting them is its own task (`docs/CODE_SPLIT_PLAN.md`).

## 5. Naming

- Files are named for what they contain: `MergeEditor.kt` holds `MergeEditor`. No `Utils2.kt`, `Helpers.kt`, `New*.kt`,
  `*Temp.kt`.
- One main public thing per file; small private helpers may sit with it.
- Composables are nouns (`PageGrid`), actions are verbs (`mergePdfs`), booleans read as questions (`isReady`).
- Tests mirror the source path and name: `imaging/AutoEnhance.kt` → `imaging/AutoEnhanceTest.kt`.
- Layout tests end in `LayoutTest`; they render the real screen.
- Never rename identifiers for British spelling; spelling rules apply to text and comments only.

## 6. Keeping things untangled

- **One way to do each thing.** Before writing a helper, `grep` for an existing one (file saving, bitmap decoding,
  PDF opening, dispatchers, dialogs, result screens). Two ways to save a file is how bugs like the stale-save races
  started.
- **Shared code moves down, not sideways.** If feature A needs something from feature B, move that thing to
  `core/ui/`, `imaging/` or `data/`; features do not import each other.
- **No hidden global state.** Dependencies come through Hilt (`core/di/`); no new singletons holding mutable state.
- **Resources are released where they are made:** every `Mat`, bitmap, PDF document and stream in `try/finally` or
  `use`.
- **Constants live with their meaning,** next to the code that uses them, with a comment saying where the value came
  from (for example a benchmark result). No shared `Constants.kt`.
- **Delete, do not comment out.** But never delete a feature or a screen to tidy up: check
  `docs/REGRESSION_AUDIT_2026-12-05.md` and ask.
- **Comments say why,** not what; reference the F or R number for a fix.

## 7. When you move or split code

- Move only; no behaviour change in the same commit. One move per commit.
- Keep `remember`, `LaunchedEffect` and `rememberSaveable` calls in the same order and under the same conditions.
- Tighten visibility: `private` stays `private` where possible, otherwise `internal`; not `public`.
- Then: full unit suite, lint, `ArchitectureRulesTest`, and for anything loaded by name or reflection a
  `bundleRelease` plus the R8 keep check. Update `ARCHITECTURE.md`.

## 8. Checklist before you push code

1. Is each new file in the folder section 2 says, and under the size limits?
2. Does any screen file now do engine or data work? Move it down.
3. Did you add a second way to do something that already existed?
4. Does a feature import another feature? Move the shared part to `core/`.
5. `ArchitectureRulesTest` passes with no new baseline line.
6. New text is in resources; new sizes in slots are bounded; a layout test covers a changed screen.
7. Tests sit beside what they test and would fail without your change.
8. `ARCHITECTURE.md` mentions any new file family or package.

## 9. Ideas for later (not rules yet; propose before doing)

- A lint or test that fails when a file passes 800 lines or a new composable passes 150, with today's giants in a
  shrinking baseline, like the architecture test.
- Extend `ArchitectureRulesTest` to forbid feature-to-feature imports.
- A short `README.md` in each top-level package: what belongs there, in three lines.
- A screen template (the four files of section 3) to copy when adding a feature.
