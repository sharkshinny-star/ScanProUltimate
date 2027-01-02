# Scan detection benchmark (desktop)

Measures `DocumentEdgeDetector` on generated scenes without a phone or the Android SDK: the app's detector sources are
compiled unchanged against small stubs (`stubs/`) and desktop OpenCV (`org.openpnp:opencv`). Use it in cloud sessions;
the device benchmark (`ScanDetectionBenchmarkTest`, see `BUILD_AND_TEST.md`) remains the reference.

```bash
cd scripts/scan-bench && gradle -q run --args="extra"
```

`extra` also adds colour cases (`c_`: coloured paper, a colour photo on the page, a warm lamp, coloured desks) and desk clutter with no page (`n_`: laptop, keyboard, phone, mug, notebook cover, silver laptop on a dark desk, tablet showing a page), and pages with a printed dark frame (`c_dark_border_*`). Every row also prints `framed`, the outline's framed sides (`PageFraming`, F177). `gradle -q run --args="extra colour"` also runs every scene with its colour map, the way the app does for a captured photo (the live camera has none), and prints that result on a second line with its own summary.

`extra` also adds ID cards (`k_`, 2026-11-19): a tinted card with rounded corners, a coloured header band, a portrait and a chip, on four desks, far away, tilted, filling ID card mode's guide, under a shadow and a warm lamp; with `colour` the detector also gets the Cb and Cr planes (colour edges, F213), as the app passes them.

`gradle -q run --args="extra jitter"` measures frame-to-frame steadiness instead (F213): 24 noisy frames of each scene, counting missing outlines, jumps and trembling for the detector's own outlines and for what `OutlineTracker` draws from them.

`gradle -q run --args="images=/some/folder out=classical.jsonl"` runs the detector on every photo of a folder the way the app treats a captured photo (grey plus colour maps, the post-capture outline gate) and writes the outlines in the format of `scripts/ml-detector` (photos listed from the folder's `labels.jsonl` when there is one), so `scripts/ml-detector/score.py` can compare it with the trained model (F307).

Other arguments: `live` (with `colour`: the colour map at a quarter size, as the live camera makes it), `only=shadow`, `dump=/some/dir` (images with true and found outlines), `time` (median detection time).

`net=<file>` with any mode shows the photos to the learned page finder as well (`PageNet.kt`; the app's own is `app/src/main/assets/scanpro_page_net_v3.tflite`, which is switched off in the app). `gradle -q run --args="folder csv=<corners> dir=<photos> out=<csv> [live]"` scores photos with four known corners each as the app treats a captured photo, or a live frame with `live` (`src/FolderBench.kt`, F1082).

`gradle -q run --args="extra noml hard"` also runs the T72 hard scenes (`r_`, `src/HardScenes.kt`): a finger over a corner or
an edge, a page cut off by the frame (truth clamped to the frame), a white page on a white desk under uneven light, a glare
band, a page on newsprint and coloured blocks, and low light with strong noise. They are summarised on their own line
("hard cases") so the standard numbers stay comparable; baseline in `results/t72-baseline.txt`.

`fold` (F818) adds the book-fold scenes (`f_`, `src/FoldScenes.kt`) for the cut Document mode makes at an open book's fold
(`scanner/GutterFinder.kt`, `BookFoldCut`): 13 flat pages that must stay whole (a full-height rule, two columns, a ruled table, two
sheets side by side, a crease, sidebars, shadow bands) and 4 open books that must be cut. One summary line gives both counts and
the fold finder's own verdict on each scene; `check-floors.sh` holds it at 13/13 and 4/4.

`gradle -q run --args="enhance"` scores the page filters (`MatFilters.kt`, compiled unchanged) instead: a known page
is degraded (the T50 scenes: clean, warm cast, ramp, corner shadow, dim noise, glare, dark room, hard shadow, colour
cast, low contrast) and each filter's default look is measured for text contrast against the unfiltered page (target:
never lower), colour fidelity (CIE76 ΔE of five known patches; target under 6 for Auto and Colour), clip% of tones that
should survive and faint content (a pencil line and a highlighter bar). Then, when the DocScanner photos are fetched,
the same filters on the dev split (never test): local text contrast and an approximate ΔE (T98, R183: the old
blown/crushed columns measured the filters' purpose, paper 255 and ink 0). `dump=` writes each synthetic output image.
OCR word accuracy needs the phone and is not covered here.
`gradle -q run --args="livegate"` (2026-12-22, `src/LiveGateBench.kt`) runs the live camera's path on real pages (DocScanner val,
SmartDoc dev, each also cut close round the page), the drawn scenes and 216 drawn things that are no page (`src/NonPageScenes.kt`:
panelled and plain doors, cupboards, drawers, windows, tiles, curtains, pictures, bedding, brick, stone, carpet, weave, a
keyboard) and counts how many are outlined and how many Auto would take, without and with the page evidence
(`PageEvidence`), for the half the thresholds were set on (0) and the half they were checked on (1). Options are in the file's
header; `extra=<file,file>` adds your own pictures, `dump=<folder>` draws the outlines.

## Real photos (T76)

`gradle -q run --args="real photos=/path/to/folder"` runs the detector (document and ID-card modes, no learned finder, as the app) and every page filter on photos you have labelled, and prints the same kind of table as `extra noml`: per photo `scene | found | err% | IoU | ms | conf | mlPage` (the scene's own mode, then the other mode on the next line), then `real <scene> (… mode): found n/N, under 2% err: n/N, mean IoU`, `no-page photos cropped: …` and, per scene, the filters' blind measures (paper σL*, contrast, clip%, cast, noise, sharp, as in `t50`) on the labelled page cut out flat, with and without Enhance. Arguments: `labels=<file>` (default `<folder>/labels.json`), `out=<file>`, `perphoto` (a filter table for every photo), `nofilters`. `gradle -q run --args="real selftest"` checks the metrics, the EXIF handling and the whole path on a synthetic photo (it is the test for this code; run it after changing `RealBench.kt`).

**Label the photos (offline).** Open `labeller.html` in a browser (double-click it; it works from disk, has no network access and uploads nothing), choose the photos, click the four corners of each page (top left, top right, bottom right, bottom left; drag a dot to adjust), set the scene tag (`document`, `receipt`, `book`, `whiteboard`, `id_card`, `nopage`; `nopage` for a photo with no page in it), and press **Save labels.json**. Move the file into the photo folder. "Existing labels.json" reloads a saved file to carry on or correct it. The photos are shown the way a phone gallery shows them (EXIF rotation applied), which is also how the bench reads them; corners are stored as shares of the width and height, so they do not depend on the photo's size.

`labels.json` is `{"photos":[{"file":"IMG_1.jpg","scene":"document","corners":[[x,y],[x,y],[x,y],[x,y]]},{"file":"IMG_2.jpg","scene":"nopage","corners":null}]}`. Scenes starting with `id` are judged in ID-card mode, everything else in document mode (the other mode is still printed).

**Photos are never committed.** Put them in `scripts/scan-bench/photos/` (git-ignored, labels included) or anywhere outside the repository. Output names are anonymous (`document_01`, `id_card_03`), so a results file made with `out=` holds only numbers and can be committed (for example `results/real-<date>.txt`). Look at the numbers, not the photos, when you report.

Reading the filter table: lower paperσL, cast and noise are better, higher contrast is better, clip% (mid tones pushed to pure white or black) should stay low. There is no ground-truth page, so these are blind measures; judge a filter change by the change against the `input` row and the other filters on the same photos, and always look at a few outputs by eye.

Needs a JDK 17+ and Gradle 8; the first run downloads about 100 MB of OpenCV.

`gradle -q run --args="natural"` scores how natural the default looks are on real photos (`src/NaturalBench.kt`): Auto and
Colour with Enhance off and on, per photo group, means of the darkest 1 % of tones (0 is ink crushed to black), stroke
weight (share of dark pixels), grain on bright paper, pixels at pure white or black, edge hardness and the saturation
coloured ink keeps. The `enhance` mode scores contrast, which rewards harsher output; this mode shows what that costs.
Photos: `datasets/docscanner/dev` and `datasets/owner` when present (`photos=`, `n=`). Baseline in
`results/floors-natural.txt`, compared by `check-floors.sh` where the photos exist.

`gradle -q run --args="fidelity"` (2026-12-17, `src/FidelityBench.kt`) measures what each named filter keeps of the photo
against Original, Enhance on (`plain`: off), on the DocScanner dev and owner photos (`n=` per folder, default 40): fine
detail in text areas and its correlation (after the photo's tones are mapped onto the filter's by one fitted curve, so
cleaning is not counted as loss), colour error and chroma of clearly coloured pixels against the photo white-balanced onto
the filter's paper, how far coloured marks stand from the paper, grey levels and clipping in smooth photo areas, overshoot
(halo) beside strong edges, grain on paper, paper and ink L*. `preview` adds the preview check (each page enlarged to
3,400 px and filtered there and at 1,280 px as a preview; mean grey difference after both are softened by σ 1 px), `jpeg`
the storage check (B&W at 2,200 and 3,400 px as JPEG 96 and PNG; Colour JPEG 4:2:0 against 4:4:4), `pn=` pages for both,
`dump=<dir>` the images. Results of 2026-12-17 before and after the filter-fidelity change: `results/fidelity-2026-12-17.txt`.

`gradle -q run --args="t74 time"` measures the T74 filter work on the page filters: black and white on weak ink (normal, pencil, a very light pencil, a nearly empty toner cartridge, the same blurred) in six lighting scenes and with the enhance step on and off (ink kept, black specks on paper, fragmentation); text-edge sharpening candidates on a copy with headroom (overshoot, gain, noise); coloured paper (yellow, pink, blue) under Auto, Colour, Grey and Whiteboard (share of the paper's chroma kept, hue shift, paper lightness); and the time per 12 MP page. `only=` filters scenes by name (`only=none` runs just the timing). Results before and after T74 are in `results/t74-baseline.txt` and `results/t74-after.txt`; the T50 table before and after is in `results/t74-t50-baseline.txt` and `results/t74-t50-after.txt`.

`gradle -q run --args="look photos=<folder> dir=<out>"` writes ScanPro's default look of every labelled photo (detector outline, perspective cut, the scene's default filter, Enhance on) as `<out>/<name>.jpg` plus `look.json`; `scripts/ab-kit/ab_kit.py` uses it for the blind A/B sheet (T88). `look selftest` checks it.

## How the live camera feels (`livevideo`)

`gradle -q run --args="livevideo record"` sends SmartDoc's dev films (`fetch-smartdoc.py` first) through the live finder, about 4
minutes, and keeps its answers in `datasets/smartdoc2015/live/` (git-ignored). `livevideo` alone replays them in a second through
the app's outline and steadiness rules: how often the right outline is shown, blinks, and whether the 3-2-1 completes. The `hand`
lines carry the finder's real misses and errors onto a page held with a made-up sway. Run `record` again after changing the finder.

## Photographed pages (`quality`)

`gradle run --args="quality"` draws A4 pages at 2,480 x 3,508 px, photographs them (light, noise, blur) and filters them as the
app saves them, **with Enhance off** (`PageAdjustments` in `stubs/` has it on, so `enhance` measures another path): faint
pencil, coloured pens and stamps, coloured paper, photos over 25 to 65 % of the page, hard shadows, pale table
headers and drawings (`only=fills`), and preview against saved copy. `quality pages=<folder>` measures cut-out photos of real pages without a truth image (columns explained in
`QualityBench.kt`; `list` prints each page), `quality agree pages=<folder>` compares previews with saved copies, `quality speed`
times the filters, and `dump=<folder>` writes the pictures. Name the folder yourself, and never commit it.

## Timing harness (R167a, T94)

`gradle -q run --args="timing out=results/<name>.txt"` times, on fixed fixtures, (1) frame analysis: `DocumentEdgeDetector.detect`
as the live analyser calls it (1280 × 960 grey, quarter-size colour maps, no learned finder) on the 12 standard scenes,
p50/p95; (2) page enhancement: `MatFilters.look` per filter, enhance on and off, on one fixed 3000 × 4000 page, p50/p95.
Defaults: 5 warm-up and 30 samples per item (`samples=`, `warmup=`; at least 30). It prints the machine. The 10-page
export is timed in the app module, because it needs Android graphics: `SCANPRO_TIMING=1 ./gradlew :app:testDebugUnitTest
--tests '*ExportTimingTest*'` (skipped without the variable; result in `app/build/reports/timing/export-timing.txt`).
**Every number is "desktop JVM, not a device claim".** Run on an idle machine; expect 5-20% between runs. The phone
procedure (R167b) and the scorecard are in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`.

## Datasets: manifest and leak guard (R169, T94)

`datasets/manifest.csv` lists every real photo the bench or training may use: `id, source, licence, consent_permission,
device, capture_condition, category, ground_truth_polygon` (TL;TR;BR;BL as shares of width and height, or `NOPAGE`),
`split` (train/val/test), `group` (photos of one sheet; a group never spans splits), `training_allowed`, `file`, `sha256`.
Only the manifest is committed; images live in ignored folders under `datasets/`.

- `gradle -q run --args="dataset check"` refuses a row with no polygon or split, a duplicate image, a sheet split across
  sets, or a no-training row in `train`; `dataset check train=<folder>` also fails if the folder holds a val or test
  image or one whose licence forbids training (matched by SHA-256, so renamed copies are caught). `dataset selftest`
  tests the guard. `python3 -I dataset_guard.py <folder>` is the same training check; `scripts/ml-detector/train_seg.py
  finetune` runs it before loading photos.
- **DocScanner** (`Prj2-DocScanner/DocScanner`, 160 phone photos of 40 sheets, hand-labelled corners, categories
  handwritten / receipts / textbook pages / printed A4, levels S1 near, S2 tilt, S3 far, S4 poor conditions). Licence:
  CC BY-NC 4.0; private permission per owner 2026-12-05; training pending written permission. **Bench only:** never
  commit the images, never put them in the APK, never train on them (every row is `training_allowed=no`).
  `python3 -I fetch-docscanner.py` downloads the pinned revision into `datasets/docscanner/` and checks each SHA-256.
  SmartDoc 2015 Challenge 1 (F549; ICDAR 2015, CC BY 4.0, Zenodo 1230218; credit Burie et al., ICDAR 2015 SmartDoc): hand-held
  video of 30 printed A4 sheets on 5 desks, 4 labelled corners per frame. `python3 -I fetch-smartdoc.py [stride=25]` downloads it
  (about 1.5 GB, MD5 checked), needs ffmpeg, and writes frames and `truth.csv` into `datasets/smartdoc2015/` (git-ignored; bench
  only, never committed). `gradle -q run --args="smartdoc split=dev"` (documents 001 to 003: develop and tune here) and
  `smartdoc split=test heldout` (documents 004 and 005: run once per release, never tune on it). Prints the same table as
  `docscanner`, plus per type and background, and what became of each frame (no outline; refused though right; refused and
  wrong; usable but wrong; right). `dump=<dir>` and `only=` are for dev only.
  `gradle -q run --args="docscanner split=val"` scores the classical detector on the dataset's dev split (develop and
  tune here); `docscanner split=test heldout` is the held-out score: run it once per detector release and never tune on it.
  Diagnosis (T97): `dump=<dir>` writes each photo with the true outline (green) and the found one (red; orange when the
  post-capture gate refuses it) to a folder of your choice outside the repository (never commit it); `diag` adds a
  `DIAG` line per photo (winner score, number of candidates, the closest candidate's error, score and rank) and a line
  with the winner's and the closest candidate's area and per-side edge support (`B` = a side on the frame border), which
  tells a missing outline from a wrongly ranked one; after the table it counts, per category and level, the photos whose true page was missing from the candidates (none
  within 2 %), ranked wrong, or lost after ranking, and lists each photo's verdict and the closest candidate's rank
  (R206; result `results/plan-scan-1-docscanner-val-candidates.txt`); `only=D01-S3,D05` limits the run to matching ids. All three are
  refused with `split=test`. `extra noml smallobj` adds six no-page scenes with a small light object at 5 to 12% of the
  frame (`s_`: sticky note, blank and printed business cards, envelope, switch plate), counted on their own line, for
  the far-page crop gate (F411). T97's cause table
  and per-step results are in `results/t97-steps.txt`.
