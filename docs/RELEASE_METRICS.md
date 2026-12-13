# Release metrics (R139)

One row per build that goes to testers or to Play, filled at Gate 2. Sources: corner error, IoU and shutter to saved from the
real-photo set (`docs/testing/SCAN_QUALITY_TEST_PLAN.md`); cold start from `$D cold-start 5` on the release build; peak PSS and battery
from the S62/S63 device checks; size from `scripts/ci/size-report.sh`; OCR error from the S28 pages. A cell says
"not measured" until someone measured it; never copy a number from another build or estimate one.

## Per-release table (template)

| Build (version, commit) | Date | Desktop bench (below) | Corner error (px, median) | IoU (median) | Shutter to saved (s) | OCR error (CER, printed) | Cold start (s) | Peak PSS 10-page scan (MB) | Battery and heat, 50 pages | Size (MB) |
|---|---|---|---|---|---|---|---|---|---|---|
| 4.2.0 (7), `75584a0` (unsigned) | 2026-12-04 | not recorded | not measured | not measured | not measured | not measured | not measured | not measured | not measured | AAB 66.9 |
| Next release build | | fill at Gate 2 | not measured | not measured | not measured | not measured | not measured | not measured | not measured | |

Phone-only columns (shutter to saved, cold start, peak PSS, battery and heat) need the phone and stay "not measured" until a
device run; the cloud container has none.

## Latest known desktop numbers (2026-12-11, F558, commit `b6016f2a`)

Desktop bench of the page detector on real photos (not a phone run). Taken from `BUILD_AND_TEST.md`, "Latest results (2026-12-11, F558)".

| Set | Page found within 2 % of the true outline | Notes |
|---|---|---|
| SmartDoc 2015 dev | 477/639 (was 467) | found 527, IoU 0.761, background 05 8/72 |
| SmartDoc 2015 held-out | 321/430 (was 315) | |
| DocScanner val (dev) | 100/112 | unchanged |
| DocScanner held-out | 37/48 | unchanged; found 47 to 46 |
| Synthetic (`extra noml smallobj`) | unchanged | no change from the previous run |

Size: the latest unsigned release APK was 61.3 MB (`BUILD_AND_TEST.md`, `assembleRelease` passed); the last AAB recorded is 66.9 MB (4.2.0 (7)).
Not measured: corner error and IoU on a phone, shutter to saved, cold start, peak PSS, battery and heat, OCR error on the S28 pages.
