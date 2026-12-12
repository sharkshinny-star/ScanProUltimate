# Competitor benchmark protocol (R171)

Status: **kit IMPLEMENTED — UNVERIFIED** (self-test only); **numbers BLOCKED (phone)**. Every result cell below is "—" until measured on the phone. No competitor number is ever estimated, copied from reviews or taken from the feature matrix (`docs/COMPETITOR_FEATURE_MATRIX.md`, published claims, not measured).

## Apps

ScanPro (release build), Adobe Scan, Google Drive scan, Google Pixel / ML Kit document scanner (the Pixel's own scanner if it exists on the OnePlus; otherwise Drive only, noted), CamScanner, Genius Scan, vFlat. **Microsoft Lens is retired** (scanning stopped 9 March 2026, no longer on Google Play; see the matrix), so it is not measured. Install each from Google Play by hand and record the version.

## Fixed conditions

Same phone (OnePlus CPH2569), same ten documents, same lighting for each document across all apps, **default settings**, no filters or tweaks, no paid trial. Screen brightness fixed, battery above 50 %, phone cool. Shoot each document once per app, from the same spot, tripod or a fixed stack of books.

| Id | Document | Truth needed |
|---|---|---|
| `a4` | A4 printed page of known text | aspect 1.414, text |
| `receipt` | till receipt, long and narrow | aspect (measure it), text |
| `handwritten` | handwritten note | aspect |
| `book` | textbook open at a spread | text of one page |
| `id_card` | ID-1 sized card (a loyalty card, not a real ID) | aspect 1.586 |
| `low_light` | A4 in dim light | aspect 1.414 |
| `cluttered` | A4 on a cluttered table | aspect 1.414 |
| `glare` | glossy page under a lamp | aspect |
| `far` | A4 small in the frame (far shot) | aspect 1.414 |
| `multipage5` | five A4 sheets as one document | 5 pages |

Metrics per app (everything else is a dash):

1. **Page found:** an export exists and its aspect ratio is within 15 % of the physical page.
2. **Crop quality** from the exported image: aspect error %, desk visible % (border unlike the paper), ink at the edge % (possible cut-off text).
3. **Corner error %** (optional, strict): the app's outline marked on the reference photo against the hand-marked truth outline (the labeller in `scripts/scan-bench/labeller.html`, or ScanPro's ground-truth tool); largest corner distance as % of the photo's longer side.
4. **Taps** from launch to saved PDF (count by hand, screen recording on a second device or `adb shell getevent`, owner decides) and **seconds** (stopwatch or `adb shell screenrecord`, median of 3).
5. **PDF size of the 5-sheet export**, KB, at default quality.
6. **OCR CER %** on three pages with known text (`a4`, `receipt`, `book`): the exported PDF's text layer (`pdftotext`) against the printed text; image-only exports give "—", not a guess.
7. **Manual flags:** works offline (airplane mode, full scan and save), needs an account, ads, watermark on the free export, price (as shown in the app, with date).

## Kit

`scripts/competitor-bench/compare.py` (Pillow, numpy; poppler optional). `python3 -I scripts/competitor-bench/compare.py selftest` checks it on synthetic inputs. `score --root <folder>` prints the table and the summary; the folder layout is in the script's docstring. Exports, photos and results stay outside git (`~/ScanProCompetitors`). Owner steps are in `docs/agents/ANDROID_STUDIO_TASKS.md` AS-6.

## Results table (measured on the phone)

| App | Page found | Aspect err % | Desk visible % | Ink at edge % | Corner err % | OCR CER % | Taps | Seconds | PDF 5 pages KB | Offline | Account | Ads | Watermark | Price |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| ScanPro | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Adobe Scan | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Google Drive scan / Pixel | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| CamScanner | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Genius Scan | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| vFlat | — | — | — | — | — | — | — | — | — | — | — | — | — | — |

Record per run: phone, Android version, each app's version and date, ScanPro commit.

## Summary (filled only from measured data)

_(none measured yet; paste the `compare.py` summary here after AS-6)_
