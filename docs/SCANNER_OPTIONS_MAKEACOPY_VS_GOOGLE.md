# Two ways to improve scanning: MakeACopy parts, or Google's scanner

Last updated: 2026-12-06, by the coordinator session. Status: **comparison and instructions only; nothing here is
started.** Read `PROJECT_CONTEXT_FOR_AGENTS.md` first; its rules and gates apply. Details of each MakeACopy feature are
in `docs/MAKEACOPY_REUSE_GUIDE.md`; do not repeat that work, follow it.

## The problem both options address

ScanPro's own page finder (`scanner/DocumentEdgeDetector.kt`, classical OpenCV) is right on about 83% of practice
photos, 67% of held-out photos and 5 of 14 of the owner's photos. Stacks of paper, curved pages and faint edges are the
misses. The owner asked what changes if we lean on (A) MakeACopy or (B) Google's ML Kit document scanner.

## Short answer

| | A. MakeACopy parts | B. Google ML Kit scanner |
|---|---|---|
| What it is | An open-source scanner app (Apache 2.0) with a neural corner model, offline OCR and other features | Google's ready-made scanner screen, run by Google Play services |
| Already in ScanPro? | No. Only studied (pinned commit `76fb1124`). | **Yes.** `scanner/CompatScanner.kt`, started from `MainActivity.kt`; today offered only as a fallback from the camera screen when the camera or detector fails. |
| Page-detection gain | **None that can ship today:** its corner model (DocQuadNet) is **blocked** (trained with research-only DTD backgrounds). Only ideas (corner smoothing, edge snapping) are usable now. | Likely large: Google's finder is trained on far more photos. Not measured by us. |
| Other gains | Offline OCR without Google (PaddleOCR + NCNN), OCR review ideas, batch OCR ideas | Built-in crop, rotate, reorder, gallery import |
| Work | Large: days to weeks per feature, native code, new models | Small: 2 to 3 hours to add a visible button |
| Works with no Google services | Yes | **No** (not on Huawei, many China-market phones) |
| Fully offline | Yes | Processing is on the phone, but the scanner part is **downloaded once** by Play services |
| Our features inside it (auto-capture, Book mode, HD, edge warning) | Kept, it is our screen | **Not available**, it is Google's screen |
| Can we measure and tune it | Yes | No; Google can change it at any time |
| App size | Grows (OCR models about 20 MB, NCNN 2 to 4 MB per ABI estimated; corner model 12.7 MB if ever cleared) | No change |
| Legal risk | Per-file licence checklist; model and data licences must be confirmed | None beyond Google's terms; store listing must describe the one-time download |

**Coordinator's recommendation:** do B now as a visible second button (option B2 below), keep our scanner as the
default, and use B as the yardstick to decide how much of A's direction (a trained model) is worth building.
A stays parked until after 1.0, as the owner decided.

---

## A. If we use MakeACopy

### What can be used and what cannot

| MakeACopy part | Usable? | Why |
|---|---|---|
| DocQuadNet corner model (weights) | **No** | Trained on UVDoc, SmartDoc and **DTD backgrounds (research use only)**. Unblock only by written permission from the author, or by retraining without DTD. |
| Corner smoothing (One-Euro) and edge-snap refinement | Yes, as ideas or Apache 2.0 code | No weights involved |
| PaddleOCR + NCNN offline OCR code | Yes (Apache 2.0, NCNN BSD-3) | Model licences are upstream's claim: confirm each before release |
| Invisible PDF text | Not needed | ScanPro has its own (F418) |
| OCR review screen | Ideas only | Upstream is View-based; ScanPro is Compose: rewrite, do not copy |
| Curved-page tools | Ideas only | Upstream has a manual mesh only, no automatic model |

### Changes needed, by feature

1. **Page detection (blocked today).** Nothing to integrate until the licence is cleared. Allowed now: port corner
   smoothing and edge-snap into `scanner/` as post-processing of our own quads; measure with `scripts/scan-bench`;
   keep the gates. If the licence is cleared later: add the model as a second opinion exactly as
   `docs/TECH_UPGRADE_PLAN.md` "Upgrade 1, Stage B" describes (model used only when our finder's confidence is low).
2. **Offline OCR.** Follow `docs/MAKEACOPY_REUSE_GUIDE.md` section 1 and `docs/TECH_UPGRADE_PLAN.md` "Upgrade 3":
   - add a provider interface in front of `imaging/OcrEngine.kt` and `imaging/PdfOcrEngine.kt`, ML Kit as one provider;
   - add native code under `app/src/main/cpp/` (NCNN JNI, CMake), build arm64-v8a first, check 16 KB page alignment,
     add R8 rules;
   - bundle detection + Latin + Devanagari models (about 19.6 MiB, `docs/OCR_MODEL_MANIFEST.md`);
   - keep word boxes in image pixels so `imaging/InvisiblePdfTextLayer.kt` still places text correctly;
   - Settings switch, ML Kit stays default until phone numbers are in.
3. **Every copied file:** follow the licence checklist in `docs/MAKEACOPY_REUSE_GUIDE.md` (keep the header, note the
   source commit, add a row to `docs/UPSTREAM_PROVENANCE.md`, update `THIRD_PARTY_NOTICES.md` and the licences screen).
   Never run upstream build scripts unread; never copy model files without a confirmed licence.

### What can break (A)

- Release-only crashes from native libraries (R8, ABI, 16 KB pages): always run `bundleRelease` and the keep check.
- Searchable PDFs with text in the wrong place if the new OCR's boxes differ: run the F418 tests on its output.
- App size and memory on cheap phones; phone heat on long documents.
- A licence mistake. This is the one that cannot be undone after release.

### Pros and cons (A)

**Pros:** stays fully offline and independent of Google; we control and can measure everything; real OCR gain for
Hindi and mixed pages if measurements confirm it.
**Cons:** the part we need most (the corner model) cannot ship; large effort; bigger app; native code to maintain;
nothing here can be proven without phone tests.

---

## B. If we use Google's ML Kit scanner

### What exists today (verified in code, 2026-12-06)

- Dependency: `play-services-mlkit-document-scanner` 16.0.0 (`gradle/libs.versions.toml`).
- `scanner/CompatScanner.kt`: `CompatScannerBackend`, `CompatScannerFlow`, module download states, a persistent
  download notice with a Stop button, `compatScannerOptions()` (base mode, JPEG results, gallery import, 100-page
  limit), and `googlePlayServicesAvailable()`.
- `MainActivity.kt` (around lines 88 and 558 to 593): creates the client and starts the scan.
- `scanner/ui/CameraScannerScreen.kt`: `showCompatScanner` and `onFallback`: the Google scanner is offered **only as
  a fallback** when the camera or detector reports an error.
- Returned pages are unfiltered JPEGs and go through ScanPro's own filters, clean-up, OCR and PDF tools.

### Three ways to use it

| Option | Change | Work |
|---|---|---|
| B1. Leave as is | None | 0 |
| **B2. Visible second button (recommended)** | "Scan with Google" beside our scanner | 2 to 3 hours, Sonnet |
| B3. Google scanner as default | Our scanner becomes the alternative | Similar, but changes the product |

### Changes needed for B2

1. **Entry points.** Add a "Scan with Google" action in two places: the Home scan entry (long-press or a small
   secondary button; do not replace the main Scan button) and the camera screen's overflow or mode row. Both call the
   existing `CompatScannerFlow` start path; write no new scanner code.
2. **Show only when usable.** Reuse `showCompatScanner` / `googlePlayServicesAvailable()`; hide the action when Play
   services are missing. No error dialogs on phones that cannot use it.
3. **First-use download.** The existing flow already handles "downloading", Stop and timeout. Add one line of text
   before the first download: it needs a one-time download from Google Play services; scanning then works offline.
4. **After a doubtful crop.** On the review screen, where `CropConfidence` shows "Check the page edges", add a text
   action "Try Google's scanner" that reopens capture through the compat flow. Optional; do it second.
5. **Settings.** Add "Default scanner: ScanPro / Google" only if the owner asks for B3. For B2 no setting is needed.
6. **Layout rule.** New buttons get bounded sizes and a Robolectric layout test of the real screen (pattern
   `FilesTopBarLayoutTest`), at phone portrait and landscape.
7. **Strings.** British English, in resources, for every locale file as the project does today.
8. **Tests.** Unit tests with a fake `CompatScannerBackend`: action hidden without Play services; tap starts the flow;
   download states shown; cancel returns to our scanner; pages returned are saved through the normal path.
9. **Docs and store.** `AUDIT_FINDINGS.md` (F row, device-check R row), `ARCHITECTURE.md` (scanner section),
   `docs/playstore-release/` drafts: say that an optional Google scanner mode uses Google Play services and a one-time
   component download; the privacy answers stay "data processed on device". Do not add the INTERNET permission to the
   app for this: Play services does the download.

### Extra changes only for B3 (default)

- First-run and Home tour (F426) currently open **our** camera after the tour: route through the chosen default.
- Automatic fallback to our scanner when Play services are missing or the download fails or is stopped.
- Store listing can no longer say "fully offline scanner" without qualification.
- Auto-capture, Book mode, HD and capture guidance would not be reachable from the default path: say so to the owner
  before doing it.

### What can break (B)

- Phones without Play services: the action must be hidden, never a dead button.
- Download stuck or stopped: user must land back in our scanner, not on a blank screen (the flow has states for this;
  test them).
- Memory: up to 100 full-size JPEGs come back at once; they must go through the existing page-by-page save path.
- Process death while Google's screen is open: the result must still be delivered or the scan cleanly cancelled
  (phone check).
- Nothing in our own scanner changes, so the scan-bench gates are not affected.

### Pros and cons (B)

**Pros:** almost no work; likely the best page detection available today; no model to train, license or maintain;
no app size change.
**Cons:** needs Google Play services and a one-time download; Google's screen, not ours, so our scanner features and
look are absent there; cannot be measured or tuned by us; less to set ScanPro apart if it becomes the default.

---

## Using B to decide about a trained model

After B2 ships, the phone agent scans the same 20 real pages (include stacks, curved pages, a receipt, an ID card, a
book) with both scanners and records for each page: crop correct without hand adjustment, yes or no. Record the table
in `AUDIT_FINDINGS.md`. If our finder is within about 2 pages of Google's, skip the trained model. If the gap is
larger, do `docs/TECH_UPGRADE_PLAN.md` Upgrade 1.

## Decisions that belong to the owner

- B1, B2 or B3.
- Whether to ask the MakeACopy author in writing about the DocQuadNet weights.
- Any new native dependency (NCNN) and any shipped model.
