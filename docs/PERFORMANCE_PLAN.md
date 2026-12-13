# Making the app fast and smooth at 60 and 120 Hz

Last updated: 2026-12-06, by the coordinator session. Status: **plan; nothing here is built or measured yet** unless
it says "today". Cloud agents cannot see frames: every item below is proven only by numbers from a phone
(`docs/testing/SMOOTHNESS_CHECK.md` has the measuring method). Never tell the owner a stutter is fixed without those numbers.

## What "smooth" means in numbers

| Refresh rate | Time allowed per frame | Target |
|---|---|---|
| 60 Hz | 16.6 ms | Under 1% slow frames on every main screen |
| 90 Hz | 11.1 ms | Under 2% slow frames |
| 120 Hz | 8.3 ms | Under 3% slow frames; no frozen frame (over 700 ms) anywhere |

Other targets: cold start under 1 second on a mid-range phone; a tap always answers within 100 ms (even if only with
a progress state); no "app not responding" dialogs; the camera preview never stalls while a page is being processed.

## Where it stands today

- One measurement on an old build (`eb12f1e0`, OnePlus CPH2569, Android 15): cold start 626 ms, idle memory 105.8 MB,
  Home slow frames 1.42%, no crashes. **Nothing measured on the current build, on other screens, or at 120 Hz.**
- A baseline profile module exists (`baselineprofile/`, with `macrobenchmark/`), R8 is on for release.
- The app does **not** ask the system for a high refresh rate (no `preferredDisplayModeId` or frame-rate request in
  the code). On some phones (several OnePlus, Oppo, Xiaomi, Vivo models) an app that does not ask is held at 60 Hz
  even when the screen can do 120.
- Open performance rows: R167 (no measured baseline), R55 (camera open and close smoothness unverified).
- Known heavy spots from reading the code: `CameraScannerScreen.kt` is one 2,400-line composable (everything in it
  can recompose together); `DocumentScreen.kt` takes about 60 parameters; header animations are 7,600 lines of
  drawing code.

## Step 0: measure first (phone agent, about 1 hour, no code)

Do this before changing anything; otherwise there is no way to know what helped.

1. Release build only (`scripts/phone-release.sh`). Debug builds are several times slower and prove nothing.
2. Set the phone to its highest refresh rate. Note the phone, Android version, refresh rate and build hash.
3. For each scenario, reset and read frame stats (`adb shell dumpsys gfxinfo com.scanpro.android reset`, do the
   action for 10 seconds, then `adb shell dumpsys gfxinfo com.scanpro.android`): record total frames, janky frames %,
   90th/95th/99th percentile frame times.
4. Scenarios: cold start; scroll Home with 50+ documents; open and close the camera five times; camera preview with a
   page in view for 10 seconds; shutter to review; switch filters on the review screen; open a 20-page document and
   scroll the page grid; reorder pages by dragging; open the Tools page and switch tabs; scroll the PDF viewer on a
   100-page file; type in search; a merge running while you scroll; Settings.
5. Run it again at 60 Hz.
6. Write the table into `BUILD_AND_TEST.md` (performance section) and R167. The three worst scenarios are where work
   starts; ignore the rest until they are fixed.

## Step 1: cheap wins that are safe almost everywhere

| # | Change | Why it helps | Risk |
|---|---|---|---|
| 1 | **Ask for the highest refresh rate** on the main window (pick the display mode with the highest refresh rate at the current resolution via `window.attributes.preferredDisplayModeId`, API 23+). Keep the camera preview at the camera's own frame rate. | Unlocks 90/120 Hz on phones that hold apps at 60 | Slightly more battery. Add a Settings switch "Smooth scrolling (high refresh rate)", default on. Test on a 60 Hz phone: must be a no-op |
| 2 | **Regenerate and ship the baseline profile** for the current code, covering start, Home scroll, camera open, document open, Tools page | Removes first-run stutter (code is compiled ahead of time for these paths) | Low. Needs a phone or emulator to generate |
| 3 | **Stable keys and content types** in every `LazyColumn`/`LazyVerticalGrid` (`key = { it.id }`, `contentType`) | Scrolling reuses items instead of rebuilding them | Low |
| 4 | **Thumbnails at display size**, decoded off the main thread, cached (`imaging/ThumbnailStore`, `scanner/ThumbnailLookup`); never decode a full page for a small tile | The usual cause of scroll stutter in scanner apps | Low |
| 5 | **Nothing slow on the main thread**: file reads, database, bitmap work, PDF opening go to the project's background dispatchers (`core/concurrent/`). `DebugStrictMode` already exists: turn its violations into fixes | Removes freezes on tap | Low to medium |
| 6 | **Animations use the layer, not the layout**: move and fade with `graphicsLayer { }` / `Modifier.offset { }` (lambda form) so they do not relayout or recompose every frame | Keeps 120 Hz animations within 8 ms | Low |

## Step 2: Compose recomposition (the biggest structural gain)

| # | Change | Where first |
|---|---|---|
| 7 | Read fast-changing state as late as possible: pass lambdas (`{ progress }`) instead of values to children; use `derivedStateOf` for values computed from scroll or drag | Camera overlay, page grid drag, viewer scroll |
| 8 | Make state classes stable: immutable `data class`es with `List` replaced by immutable collections or wrapped; mark with `@Immutable`/`@Stable` only when true | `PdfToolsState`, document and library UI state |
| 9 | Split giant composables so a change redraws one part, not the screen | `CameraScannerScreen.kt` first (`docs/CODE_SPLIT_PLAN.md`): this is also a performance fix |
| 10 | Collect flows with lifecycle (`collectAsStateWithLifecycle`), and not at the top of a screen when only one child needs the value | Screens with many collectors |
| 11 | Turn on the Compose compiler reports once to list unstable parameters and non-skippable composables; fix the ones on hot paths only | Whole app, one pass |

## Step 3: the camera path

| # | Change | Why |
|---|---|---|
| 12 | Page finding on a background thread with "keep only the latest frame" back-pressure; analyse at a reduced size (already the design: confirm on the phone it never blocks preview) | Preview must stay at full frame rate while the finder works |
| 13 | Draw the page outline in a separate lightweight layer that reads its coordinates in the draw phase | Outline updates 30 times a second must not recompose the screen |
| 14 | Capture: show the review screen at once with a preview-sized image, finish the full-resolution warp and filter in the background | The shutter-to-review wait is what users feel most |
| 15 | Reuse OpenCV `Mat`s across frames and release every one | Fewer garbage-collection pauses, which show up as dropped frames |

## Step 4: lists, PDFs and long jobs

| # | Change | Why |
|---|---|---|
| 16 | Page the library and long page lists (Paging is already a dependency) | 500 documents must scroll like 10 |
| 17 | PDF viewer: render visible pages only, at screen resolution, cancel renders for pages scrolled past, cache a few neighbours | Smooth scrolling in 100-page files |
| 18 | Long tools run in the foreground service with progress updates throttled to a few per second | Progress that updates 100 times a second causes jank by itself |
| 19 | Memory: cap bitmap caches by device memory class (`core/memory/`); respond to trim-memory callbacks | Low-memory phones stutter when the system reclaims memory |

## Step 5: start-up

| # | Change |
|---|---|
| 20 | Initialise OpenCV, ML Kit and the PDF engine lazily, on first use, off the main thread; keep `Application.onCreate` nearly empty |
| 21 | First frame shows real content (cached list) without waiting for the database refresh |
| 22 | Keep the splash screen until the first frame is ready, not on a timer |

## How every performance change is accepted

1. A before number and an after number for the same scenario, same phone, release build, both refresh rates.
2. No correctness test weakened; full unit suite and lint pass.
3. Recorded in `BUILD_AND_TEST.md`; the R row updated with the numbers. "Should help, not measured" is the only
   honest wording until then.
4. One change at a time on hot paths, so a regression can be traced.

## Order and who

Step 0 (phone agent, Flash-tier model) → items 1 and 2 → the three worst scenarios from Step 0 with the matching
items → item 9 (split the camera screen) → the rest as numbers demand. Code items: mid or top model. Do not start
Steps 2 to 5 without Step 0's table.
