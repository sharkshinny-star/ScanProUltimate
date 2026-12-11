# Technology upgrade plan (after 1.0)

Last updated: 2026-12-06, by the coordinator session. Status: **plan only, nothing here is started.**
All of it belongs in builds after 1.0 (Play build `c8b595e6`). Read `PROJECT_CONTEXT_FOR_AGENTS.md` first: its rules
and gates apply to every item here. Time figures are estimates, not promises.

## Summary

The libraries are current (checked `gradle/libs.versions.toml` on 2026-12-06); no library upgrade is needed for launch.
The gains come from adding capability in four places.

| # | Upgrade | Today | Gain | Target build | Cloud time | Suggested model |
|---|---|---|---|---|---|---|
| 1 | Page detection: trained model as a second opinion | Classical OpenCV rules only | Main route to 90% on real photos | 1.2 | 6 to 10 h | Sonnet to measure, Fable or Opus to integrate |
| 2 | Camera: full-resolution (50 MP) path | CameraX, 4096x3072 on the owner's phone | Sharper small print | 1.2 | 6 to 8 h | Fable or Opus |
| 3 | Text recognition: offline engine | Google ML Kit | Accuracy, languages, no Play Services | 2.0 | 10 to 16 h | Sonnet, reviewed by Fable or Opus |
| 4 | PDF engine review | PDFBox-Android 2.0.27 | Possibly faster large PDFs | only if measured slow | 2 to 3 h to measure | Sonnet |

Order: 1, 2, 3, then 4 only if phone numbers call for it. One at a time while the owner's token limit is tight.

## 1. Page detection: add a trained model beside the classical finder

**Why:** current scores are 93/112 practice, 32/48 held-out, 5/14 owner photos, 0/7 small objects. Most misses (stacks,
curved pages, low-contrast edges) have no correct candidate at all, so more rule tuning will not fix them.

**Step A, measure (no app code changes):** confirm each licence from the repository's own LICENSE file and the model's
training-data terms, then score each candidate with `scripts/scan-bench` on practice, held-out, owner photos and
no-page scenes.

| Candidate | Technology | Licence as reported (unconfirmed) | Note |
|---|---|---|---|
| OSS Document Scanner (Akylas) | Classical OpenCV | MIT | Same approach as ours; ideas port without a model |
| MakeACopy (DocQuadNet) | 12.7 MiB corner model + OpenCV | Code Apache 2.0; **model BLOCKED for release** (trained with research-only DTD backgrounds, see `docs/MAKEACOPY_REUSE_GUIDE.md` section 2) | Bench only unless the author gives written permission or it is retrained without DTD. Corner smoothing and edge-snap ideas are usable. |
| scanic-ml (DocCornerNet LEAN) | 1.8 MB corner model | not shown | Smallest; licence must be found first |
| DocAligner | ONNX corner model | Apache 2.0 code; data unconfirmed | |
| FairScan | TFLite segmentation model | **GPL-3.0 app: code cannot be used** in a closed-source app | Model lives in a separate repo; check its own licence |

**Step B, integrate the winner only if it wins:** as a second opinion. The classical finder stays; the model supplies
extra candidates or a mask, and the existing ranking and `CropConfidence` decide.

**Accept only if all hold:** practice at least 101/112 (90%) and never below 93; held-out and owner photos both
improve; hard scenes 12/12; no-page false crops 0/12; licence confirmed for commercial use and added to
`THIRD_PARTY_NOTICES.md` and the licences screen; on the phone, the after-capture crop stays under about 1 second and
live preview is not slowed.

**Risks:** model format (ONNX would need a new runtime, a new dependency the owner must approve; converting to TFLite
keeps the existing LiteRT runtime); app size; a model that scores well elsewhere and poorly on our photos.
Do not re-add `litert-gpu` unless phone measurements show CPU is too slow and the owner agrees.

## 2. Camera: full-resolution capture

**Why:** on the owner's OnePlus CPH2569, CameraX is offered at most 4096x3072; the 50 MP mode is a
"maximum resolution" stream that needs Camera2 settings. The HD switch can therefore be hidden by design (R191).

**Plan:** try CameraX's Camera2 interop for the maximum-resolution stream first; a separate Camera2 capture path only
if interop cannot do it. Normal capture stays as it is. HD is opt-in per capture, with downscaling before page finding
so memory stays bounded.

**Accept only if:** normal capture is unchanged; HD capture does not run out of memory on a mid-range phone; shot time
is shown honestly (it will be slower); `CaptureSizes` tests cover the new offer logic.

**Risks:** cannot be tested in the cloud at all. Expect one or two fix rounds after the first phone check. Behaviour
differs by phone brand.

## 3. Text recognition: offline engine (owner decision: "A and B")

**Decided:** bundle detection plus Latin and Devanagari recognition; optional language packs later. No PaddleOCR for
Arabic, Persian, Russian, Thai or Greek. See `docs/OCR_MODEL_MANIFEST.md` and `docs/ROADMAP_2_0.md`.

**Plan:** put the engine behind the existing OCR interface so ML Kit remains as fallback; ship with a switch in
Settings until phone numbers show the new engine is better; then make it the default.

**Accept only if:** character accuracy on the R168 test set beats ML Kit for Latin and Devanagari; speed per page on
the phone is acceptable; searchable-PDF text placement (F418) still passes; model licences confirmed.

**Risks:** app size; phone speed; text-box geometry differs between engines and can misplace the invisible PDF text.

## 4. PDF engine review

**Why:** PDFBox-Android 2.0.27 is an old line and can be slow or memory-hungry on large files.

**Plan:** first measure (R167 timings per tool on the phone: merge, split, compress, protect, export). Change nothing
unless a tool is measurably slow. If one is, fix that tool's hot path (streaming, incremental save) before considering
another library.

**Risks:** replacing the engine touches every PDF tool and the redaction and password code; that is a security-sensitive
change and needs its own plan and the owner's agreement.

## What needs a phone or the owner

- Speed and memory numbers for items 1 to 4 (cloud sessions cannot measure them).
- 30 to 40 more of the owner's own photos for item 1.
- Approval for any new dependency (for example an ONNX runtime).

## How each item is run

Reserve an F number, add a row to `AGENT_COORDINATION.md`, keep the gates in section 4 of
`PROJECT_CONTEXT_FOR_AGENTS.md`, have a different session review it, and add a device-check R row for anything not
seen on a phone.

---

# Detailed steps: what to do and how

Written so that any agent (or a developer) can pick up one item and do it without asking. File paths are under
`app/src/main/java/com/example/scanpro/` unless they start with `scripts/` or `docs/`. Before each item: `git pull
--rebase`, read section 3 to 5 of `PROJECT_CONTEXT_FOR_AGENTS.md`, reserve an F number.

## Upgrade 1 in detail: trained page model as a second opinion

### Stage A: measure the candidates (desktop only, no app code)

1. **Licences first.** For each candidate open the repository's own `LICENSE` file and the page that describes the
   model's training data. Write one row per candidate in `docs/UPSTREAM_PROVENANCE.md`: repository, commit hash you
   looked at, code licence, model licence, training data and its licence, verdict (usable commercially: yes, no,
   unclear). Stop work on any candidate that is "no". "Unclear" may be measured but not shipped.
2. **Download safely.** Put each download in its own new folder outside the repository (models are untrusted files).
   Do not run a candidate's own scripts; load only the model file. Record the SHA-256 of every model file.
3. **Add a runner to the benchmark.** In `scripts/scan-bench/src/` add one small class per candidate that takes an
   image and returns four corners (or a mask turned into four corners with the existing quad fitting). Follow the
   pattern of the existing learned-finder runners from T95/T106 (see `scripts/scan-bench/README.md` and the result
   files in `scripts/scan-bench/results/`). ONNX models can be run on the desktop with OpenCV's DNN module, which the
   benchmark already has; that avoids adding a runtime just to measure.
4. **Run every set, once each:** practice (112), held-out DocScanner test (48), owner photos (14), hard scenes (12),
   no-page scenes (12), small objects (7). Never change a setting after looking at the held-out or owner results.
5. **Also run the hybrid:** classical finder first; use the model only when the classical finder has low confidence
   or no candidate. This is how it would ship, and it is usually better than either alone.
6. **Write the result table** in `scripts/scan-bench/results/<task>-summary.txt` and one paragraph in
   `docs/TECH_UPGRADE_PLAN.md`: for each candidate, alone and hybrid, the six scores, model size, desktop time per
   image, licence verdict. Commit with `[skip ci]`.
7. **Decide.** A candidate goes to stage B only if the hybrid meets every line of "Accept only if" in section 1 above
   on the desktop sets and its licence verdict is "yes". If none does, stop here and report; do not ship a model
   because the work was done.

For the classical candidate (OSS Document Scanner): read its detection code, list the techniques ours lacks (for
example a different edge map, line grouping or scoring), and try each as a new *candidate source* in
`scanner/DocumentEdgeDetector.kt`, one at a time, keeping it only if the gates hold and the practice set improves.

### Stage B: put the winner in the app

1. **Model format.** If the model is TFLite, use the existing LiteRT runtime. If it is ONNX, convert it to TFLite and
   re-run stage A step 4 on the converted file (conversion can change results). Only if conversion fails, ask the
   owner to approve an ONNX runtime dependency.
2. **Where it plugs in.** `scanner/DocumentSegmenter` already loads a model on CPU with `IS_TRAINED=false`. Replace
   the placeholder model asset, keep CPU only, and set `IS_TRAINED=true` only in the same commit that passes all gates.
   Add the model file's SHA-256 check at load, and fall back to classical-only if loading fails.
3. **How it is used.** In the capture path (after the photo is taken, not on every preview frame): run the classical
   finder; if its confidence is below the hybrid threshold chosen in stage A, run the model and add its quad as one
   more candidate; let the existing ranking and `scanner/CropConfidence` choose. Live preview and
   `scanner/AutoCaptureGate.kt` stay classical so the camera stays fast.
4. **Tests.** Unit tests for: model missing or corrupt gives classical result; model quad is rejected when it fails
   the same sanity checks as classical candidates (area, convexity, aspect); threshold routing. Add the model to
   `ArchitectureRulesTest` expectations if it introduces a package.
5. **Gates.** Full unit suite, lint, scan-bench gates, then `bundleRelease` and the R8 keep check (model loading uses
   native code).
6. **Docs.** `THIRD_PARTY_NOTICES.md`, the licences screen, `docs/UPSTREAM_PROVENANCE.md`, `ARCHITECTURE.md`,
   `AUDIT_FINDINGS.md` (F row; update R106; new device-check R row), app size before and after.
7. **Phone check (Gemini or Claude Code on the Mac):** crop time after capture on the release build, memory during
   capture, 20 real pages including stacks and curved pages, and that preview smoothness is unchanged.

## Upgrade 2 in detail: full-resolution (50 MP) capture

1. **Find out what the phone offers (needs the phone).** Add a debug-only log in `scanner/CameraSetup` that prints,
   for the back camera, the normal output sizes and the maximum-resolution sizes from the camera characteristics
   (`SCALER_STREAM_CONFIGURATION_MAP` and `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION`) and whether the
   `ULTRA_HIGH_RESOLUTION_SENSOR` capability is present. Run it once and paste the output into R191.
2. **Try the cheap route first.** CameraX can be asked for the highest size with a `ResolutionSelector` whose allowed
   mode includes high-resolution sizes; test whether the 50 MP size then appears in `CaptureSizes.hdOffer`. If it
   does, the work is only: offer it in the HD switch, and handle the larger image (step 4).
3. **If CameraX will not give it:** use CameraX's Camera2 interop to set the sensor pixel mode to maximum resolution
   for the still capture. A separate Camera2 capture screen is the last resort, because it duplicates focus, flash
   and rotation handling.
4. **Handle the big image safely.** A 50 MP photo is about 200 MB uncompressed. Decode it once; run page finding on a
   downscaled copy (the finder already works on a small image); warp from the full image in tiles or at a capped
   output size (for example 4,000 px on the long edge unless the user chose "original"); release each bitmap and `Mat`
   as soon as it is used. Never hold two full-size copies at once.
5. **User interface.** HD stays an opt-in switch, hidden when the phone offers nothing larger. Show "HD takes
   longer" once. Keep the bounded-size rule for the switch and add a layout test.
6. **Tests.** Extend the `CaptureSizes` tests with the size lists logged in step 1 (owner's phone, and at least one
   list with no high-resolution mode). Unit test the downscale-then-warp path with a synthetic large image.
7. **Phone check:** normal capture unchanged; HD capture time and peak memory; ten HD captures in a row without a
   crash; result sharper on small print than the normal capture (compare the same page).

## Upgrade 3 in detail: offline text recognition

1. **Fix the scope:** detection model plus Latin and Devanagari recognition models, as listed in
   `docs/OCR_MODEL_MANIFEST.md` (models, sizes, licences, hashes). Confirm each licence as in upgrade 1, stage A,
   step 1.
2. **Measure before wiring.** On the desktop, run the candidate engine and ML Kit's results (already recorded for
   R168, or run on the phone) over the same test pages; compare character and word accuracy for English, Hindi and a
   mixed page. Continue only if the new engine is better on both scripts.
3. **Keep one interface.** Find the existing OCR entry point in `ocr/` (the class the PDF export and the text screen
   call). Put the new engine behind the same interface as a second implementation; do not change the callers.
   The result must carry text plus a box for every line and word in image pixels, because
   `imaging/InvisiblePdfTextLayer.kt` and `imaging/PdfTextGeometry.kt` place the invisible PDF text from those boxes.
4. **Runtime.** Convert the models to TFLite and use the existing LiteRT runtime if possible (no new dependency).
   Run on a background dispatcher with a bounded thread count; process page by page so memory stays flat; make it
   cancellable.
5. **Ship behind a switch.** Settings: "Text recognition engine: Standard / New (beta)". Default stays ML Kit until
   the phone numbers are in. If the new engine fails on a page, fall back to ML Kit for that page and say nothing
   alarming to the user.
6. **Language packs later.** Bundle only the decided scripts now. Optional packs come through Play feature delivery
   (the `featureDelivery` library is already in the project); design the model lookup so a pack can add a script
   without an app update.
7. **Tests.** Engine choice and fallback; box geometry on rotated and scaled pages (reuse the F418 tests with the new
   engine's output); cancel in the middle of a document; model missing.
8. **Phone check:** seconds per page, peak memory, battery heat on a 20-page document, accuracy on ten real pages per
   script, searchable PDF text selects correctly in another PDF reader.

## Upgrade 4 in detail: PDF engine review

1. **Measure on the phone (R167):** for 10-page, 100-page and 500-page files, time and peak memory of merge, split,
   compress, protect, unlock, export and page reorder, on the release build. Record the table in `BUILD_AND_TEST.md`.
2. **Set a bar:** anything over about 10 seconds for 100 pages, or any out-of-memory, is "slow".
3. **Fix the slow tool only.** Usual causes: loading the whole document into memory (use temp-file streaming and
   scratch-file memory settings), re-encoding images that did not change, saving the whole file when an incremental
   save would do, doing work on the main thread. Fix, re-measure, keep the tool's tests green.
4. **Only if a tool cannot be fixed** within PDFBox-Android: write a short proposal (which tool, which library, its
   licence, what moves, how redaction and passwords stay safe) and get the owner's agreement before any code.
   Rendering pages for viewing can use Android's own PDF renderer without touching the editing tools.

## Who does what

| Work | Who |
|---|---|
| Licence checks, benchmark runs, wiring behind existing interfaces | Sonnet session |
| Page-finder integration, camera path, final review of each upgrade | Fable or Opus session |
| Every "phone check" step | Gemini or Claude Code on the Mac (`docs/agents/GEMINI_TASKS.md`) |
| New dependency, model shipped, engine made default | Owner says yes first |

## Done means

For each upgrade: gates green, a different session has reviewed it, the phone check is recorded with real numbers,
docs updated, and the owner has been told in plain words what improved, by how much, and what did not.

---

# What can break, and the pros and cons of each upgrade

Read this before starting an upgrade. "Breaks" means what goes wrong if the work is done carelessly; the guard is the
thing that stops it.

| Upgrade | Pros | Cons | What can break | Guard |
|---|---|---|---|---|
| 1. Trained page model | Biggest visible gain: fixes stacks, curved pages, low-contrast edges that rules cannot. Classical finder stays, so today's good cases stay. | App grows by the model's size (about 2 to 40 MB by candidate). Slower crop after capture. A licence mistake is a legal problem. May not win on our photos, so the hours can end in "not yet". | Good crops become worse where the model overrides a correct classical result. Blank tables cropped as pages again. Release build crashes from native model loading (R8). Capture slows or runs out of memory on cheap phones. | Model only used when classical confidence is low. Gates: 93/112 floor, 12/12 hard, 0/12 no-page. `bundleRelease` + R8 keep check. Fallback to classical if the model fails to load. Phone timing before it is switched on. |
| 2. 50 MP capture | Sharper small print and better zoom on capable phones. A selling point against other scanner apps. | Only some phones have it. Each shot is slower and files are larger. Cannot be tested in the cloud; expect fix rounds. Often no visible gain on ordinary A4 pages. | Out-of-memory crashes on capture. Normal capture changed by accident (focus, flash, rotation). HD switch showing on phones that cannot do it. Different behaviour per brand. | HD is opt-in and hidden when not offered. Normal path untouched. Downscale before page finding, one full-size copy at a time. `CaptureSizes` tests with real size lists. Ten-shots-in-a-row phone test. |
| 3. Offline text recognition | Works without Play Services. Better Hindi and mixed-script accuracy if the measurement confirms it. Opens the way to language packs. | Largest piece of work. App size grows by the models. Likely slower per page than ML Kit. Two engines to maintain while both exist. | Searchable PDFs with text in the wrong place (box geometry differs by engine). Search inside the app returning less. Long documents heating the phone or being killed in the background. | Same interface, ML Kit kept as fallback and default until phone numbers are in. F418 geometry tests run on the new engine's output. Page-by-page processing, cancellable. |
| 4. PDF engine review | Costs almost nothing to measure. Fixes only what is proven slow. | Possibly no gain at all if nothing is slow. Replacing the engine would be a large, risky job. | If the engine were replaced: redaction that hides instead of removes, password handling, every PDF tool at once, files other readers cannot open. | Measure first. Fix one tool at a time. No engine replacement without a written proposal and the owner's agreement. |

## Doing all of this versus not doing it

**Pros of doing it (after 1.0):** page detection on real photos is the app's weakest number, and upgrade 1 is the most
likely way to close it; upgrades 2 and 3 add features users can see and that competitors advertise.

**Cons:** every upgrade adds size, some add time per scan, and three of four cannot be proven without phone tests.
Each one also adds code that later agents must not break.

**Cost of not doing it:** nothing breaks. The app ships as it is, with real-photo detection at about 83% on the
practice set and lower on harder photos; users correct more crops by hand.

**Rule:** one upgrade at a time, each behind a switch or a fallback, each accepted only on measured numbers. Never
before the 1.0 upload.
