# Release plan: from broken branch to Play launch

Coordinator's plan, 2026-12-03. `docs/planning/PENDING_TASKS.md` lists the work items; this file sets the **order, who does each
step, and the gate that must pass before the next phase starts**. No phase starts until the gate before it passes.

No plan guarantees "no bugs". This one turns "we hope" into measured gates: 0 crashes and 0 ANRs in every pass,
real-device evidence for each area, and a staged rollout that stops early if vitals go bad.

## Who can do what

| Who | Can | Cannot |
|---|---|---|
| Cloud agents | Compile, unit and Robolectric tests, lint, code review, fixes, release bundle (unsigned) | See a phone, measure frames, use the camera |
| Mac agent + OnePlus `dc6b0551` | `run-scanproultimate` skill: install, drive, screenshots, logcat crashes, `cold-start`, `bench`, `gfxinfo` | Other phone makers |
| Owner | Signing key, privacy policy hosting, Play Console, testers with other phones | — |

## Phase 0: green branch (now; repair session)

- R105 repaired on the tip, including the silent-loss audit and the lost F/R rows restored.
- **Gate 0:** `:app:compileDebugKotlin` 0 errors; `testDebugUnitTest` at least 1,379 tests, 0 failed; lint 0 errors.

## Phase 1: feature freeze and code fixes (cloud, after gate 0)

From here on there are **no new tools or features** until launch. Only fixes, and performance work with a test.

1. **Data-loss bugs first (R104):** Annotate, Fill scanned forms and Bookmarks close the editor before saving, so a
   failed save loses the edits. Keep the editor open until the save succeeds. Also: Edit PDF loses typed text and
   undo history when the system ends the process (save it in `SavedStateHandle`), and Split with overlapping
   ranges loses links.
2. **Scan path performance (R102):** detector colour maps at full size, preview re-decoded, PDF copied before
   preview. Each fix ships with a unit test or a benchmark number.
3. **Crash hardening review, one pass over the whole app:** every `Bitmap` decode is bounded (`inSampleSize`, a
   pixel cap), every PdfBox load is wrapped for `OutOfMemoryError` with a clean message, every `PdfRenderer` page is
   closed before the next one opens (the F323 bug class), nothing heavy runs on the main thread (`StrictMode` in
   debug builds), and every `Intent` result or `Uri` from another app is treated as possibly missing.
4. Small leftovers: R100 (Compare asks for a password), R95 (owner decides first).
- **Gate 1:** gate 0 again, plus `bundleRelease` builds with R8, and the baseline profile is still included.

## Phase 2: device pass on the OnePlus, release build (Mac agent)

Record the build's numbers in `docs/RELEASE_METRICS.md` (R139); phone-only cells stay "not measured" until measured.

Use a **release** build: a debug build of a Compose app is several times slower and would give false stutter.

1. `docs/planning/PENDING_TASKS.md` section 2, items 1–7, in order. Run logcat throughout. Any crash, ANR or stuck spinner is a
   P0 for a cloud agent, reported with the tool name, the screen and the logcat lines.
2. **Scanning quality on real photos (R81, R56, R25, R64; guide: `docs/testing/REAL_PHOTO_SET.md`):** photograph a fixed set of about 40 pages and keep it as
   the test set: A4 letter, receipt, book spread, ID card, glossy magazine, whiteboard, handwritten note, dark room,
   hard shadow, page on a white table, page on a patterned table. For each one, record whether edges were found
   without touching them, whether the crop was right, which filter looked best, and the blur, glare and darkness
   warnings. Run `$D bench` before and after every detector change.
3. **After scan and filters:** every filter on 5 pages from the set (colour, greyscale, B&W, magic or auto), then
   crop, rotate, reorder, delete a page, undo, save, PDF export, share, and OCR on a printed and a handwritten page.
4. **Speed:** `$D cold-start 5` (release; target under 1.5 s), camera opened 10 times in a row (no slowdown, no
   leak), a 50-page document through scrolling, PDF export and Merge, then `dumpsys gfxinfo` frame stats on Home,
   Files and Organise pages.
5. **Stress:** rotate the phone during a scan and during a save; send the app to the background mid-export, then
   kill it (`adb shell am kill`) and reopen; storage nearly full; Developer options "Don't keep activities".
- **Gate 2:** 0 crashes, 0 ANRs, every item has a result recorded in `AUDIT_FINDINGS.md`, and every scan or filter
  failure is fixed or accepted by the owner in writing.

## Phase 3: other phone makers (owner + Play; we have one phone)

1. Upload the signed bundle to **internal testing**. Play's free **pre-launch report** then runs it on real
   phones from several makers. Open the report: crashes, ANRs, accessibility and screenshots per device.
2. **Closed test** (required anyway for a new personal account: 12 testers, 14 days). Recruit testers so that these
   makers are covered: **Samsung (A-series), Xiaomi/Redmi/POCO, Realme/OPPO, Vivo, Motorola, Pixel**, at least one
   phone with 3–4 GB of RAM, one Android 10 or 11 phone, one Android 16+ phone, and one tablet or foldable (R2).
   Ask each tester to do the Phase 2 item 1 scan flow and one tool, and to say which phone and what went wrong.
3. Watch for the usual maker problems: the camera preview stretched or black (CameraX resolution quirks), auto-focus
   not locking, the app killed in the background during a long export (Xiaomi, OPPO/Realme/Vivo battery savers;
   the F308 work), out of memory on low-RAM phones, and the share sheet or file picker behaving differently.
- **Gate 3:** pre-launch report with 0 crashes; closed-test Android vitals below Play's bad-behaviour limits
  (user-perceived crash rate under 1.09%, ANR rate under 0.47%), with the goal of well under both; no open P0/P1 from
  testers.

## Phase 4: production, staged

Roll out to 10%, then 25%, 50% and 100%, with at least 2 days at each step. Halt the rollout (Play Console) if the
crash or ANR rate rises, or if any new crash cluster appears in vitals. Fixes go out as a new staged release, not as
a direct 100% release.

## After launch (not before)

R97 ML page detector, new tools (`docs/archive/TOOLS_IMPROVEMENTS.md`), more languages, undo across sessions. Each of these is
a big change that would reset the device checks above.

## Launch postponed until the app is fully ready (owner, 2026-12-04)

The owner postponed the public launch, by a month or more if needed, until the app is ready end to end. There is no fixed date: **production starts only when every gate below is met and recorded**. Internal testing and the closed test may still start early. They are not public, they give real phone-maker data, and Play's 14-day closed-test clock runs while work continues.

### Definition of ready (all measured and recorded; no item is "ready" on a cloud agent's word alone)

| Area | Gate |
|---|---|
| Stability | 0 crashes and 0 ANRs in the phone pass and in Play's pre-launch report; closed-test vitals under 0.5% crash and 0.2% ANR (well under Play's 1.09% / 0.47%) |
| Page detection, real photos | On the owner's set (40 or more, growing to 100 or more with tester photos): page found ≥ 95%, corner error under 2% on ≥ 90%, ID cards ≥ 95%, no-page false crops ≤ 10% |
| Scan quality, real photos | For each scene type, the default look is judged good by the owner, or the best filter is one tap away; no filter makes text harder to read than the photo |
| Speed (OnePlus, release build) | Cold start under 1.5 s; shutter to review under 1.5 s (under 2 s in a dark room); janky frames under 5% on Home, Files and Organise; no frozen frames |
| Memory | Idle under 250 MB; 10-page scan peak under 400 MB; no leak over 10 camera cycles; a 3-4 GB phone completes a 20-page scan and export |
| Tools | Every tool passes S40 on the release build; every R row at P0 or P1 is closed; every P2 is closed or accepted in writing by the owner |
| Phone makers and versions | Pass on Samsung A, Xiaomi/Redmi, Realme/OPPO, Vivo, Motorola, Pixel, one 3-4 GB phone, Android 10/11, and Android 16 or later (closed-test testers or Play's pre-launch devices) |
| Accessibility | TalkBack and 200% font pass on scan, review, Files, Settings and the 10 most-used tools (S69) |
| Play and privacy | Policy live and in sync; Data safety, FGS declaration and content rating filed; signed bundle; translations read by a native speaker |
| Process | **Clean-room check** on the exact release commit (owner decision 2026-12-04, replacing CI for now): a fresh session that has not worked on the code, or the Mac agent, clones the commit, builds it with no caches (`--no-build-cache`, a fresh Gradle home), and runs compile, the full `testDebugUnitTest`, `lintDebug`, the quality audit, `bundleRelease`, the R8 keep check, the 16 KB check and the size report, with every result recorded with the commit hash; a fresh independent review (Fable) gives GO with no BLOCKER or MAJOR open |
