# ScanPro roadmap: becoming the best scanning and PDF app

Last updated: 2026-12-06 (T126: APK size target, the 40 MB budget was dropped). Earlier: 2026-11-29. Written after the F290–F293 reviews. Open defects and device checks stay in
`AUDIT_FINDINGS.md` / `REMAINING_WORK.md`; this file holds the plan, practices, benchmarks and enhancements.
When an item here is built, record it in `AUDIT_FINDINGS.md` with its F id and mark it done here.

Ground rules that every item must keep: offline-first (no servers, accounts, analytics or tracking), user data never
silently deleted, British English in the UI, every new string in all six languages.

---


## 0. North star (owner, 2026-12-04): the best scanner on Google Play

The owner's goal is not a launch date: it is **the best scanning and PDF app on Google Play**, with the best features, technology, speed, UI and UX. Being "number 1" is decided by users (ratings, retention, downloads), so the app wins on what can be measured and is built to keep winning. The project rules stay: offline-first, private by design, no accounts, no ads, no tracking. **Privacy is a competitive advantage, not a limit.**

### Pillars and measurable targets (the coordinator tracks these; each needs evidence, not claims)

| Pillar | Target to beat the leading scanners | Measured by |
|---|---|---|
| 1. Capture and page detection | Page found ≥ 98%, corners under 2% error on ≥ 95% of real photos (owner set plus tester photos, 100 or more); ID cards ≥ 98%; auto-capture fires within 1 s of a steady page and never on a moving one | `scripts/scan-bench` on the real set (T76), PHONE_PASS |
| 2. Image quality | Readable, clean pages in dark rooms, under shadows, on glossy paper and with curved book pages; owner and testers prefer ScanPro's default to a leading competitor's in a blind A/B on the same photos, 7 times out of 10 | Bench measures plus a blind preference sheet |
| 3. On-device intelligence | OCR for all 6 app languages (ML Kit has no Kannada, Malayalam, Tamil or Telugu: an offline engine for those is a unique edge); smart titles, search inside every scan, receipts, IDs and forms filled automatically | Character error rate on a text set per script |
| 4. Speed | Cold start under 1.0 s, shutter to review under 1.0 s, 60 fps scrolling (under 3% janky frames), download under 20 MB | Macrobenchmark and gfxinfo on the OnePlus and a 3-4 GB phone |
| 5. UI and UX | 3 taps or fewer from launch to a saved PDF; every screen passes TalkBack and 200% font; 5 first-time users finish scan, edit, share without help | Task tests with real users; the accessibility test suite (T79) |
| 6. Reliability and trust | Crash-free users ≥ 99.9%, ANR under 0.1%; zero data loss; privacy policy and Data safety exactly true | Play vitals, PHONE_PASS, audits |
| 7. Store presence | Rating ≥ 4.7; listing, screenshots and video show the real advantages (offline, private, Indian languages, 45+ PDF tools) | Play Console |

### End goal (owner, 2026-12-04)
**The number 1 scanner on Google Play, with every benchmark met.** "Every benchmark" means all three of these:
1. every pillar target in the table above is met and recorded with evidence;
2. every row of the competitive benchmark in `docs/planning/FEATURE_MATRIX.md` reads **lead** or **equal** against Adobe Scan, Genius Scan, vFlat, CamScanner and Google's scanner;
3. the RELEASE_PLAN "Definition of ready" holds for each release.
The coordinator reports progress against all three after each round.

### The plan of action
`docs/planning/NUMBER_ONE_PLAN.md` (independent Fable review, 2026-12-04, adopted by the coordinator) is the working plan: three phases (prove it, lead on quality, stay ahead), 13 areas each with value, size, dependency and target, and the first 10 tasks.

### How work is chosen
1. **Real-data first:** the owner's real-photo set (T75) and the bench (T76) decide detection and quality work; synthetic scenes only guard against regressions.
2. **Benchmark against the leaders:** `docs/planning/FEATURE_MATRIX.md` is refreshed against Adobe Scan, Microsoft Lens, Genius Scan, vFlat, CamScanner and Google's scanner (T80). Every gap becomes an R row with a size and a value.
3. **Highest value per risk:** each round takes the biggest measured gap, ships it behind the gates in RELEASE_PLAN, and is checked on a phone.

## 1. Where the app stands (honest baseline)

| Area | State |
|---|---|
| Feature breadth | Very wide: camera scanning (document, book, ID card, receipt, whiteboard, text, QR), 35+ PDF tools, image tools, Office to PDF, Edit PDF text, OCR, encrypted backup, app and folder lock |
| Automated tests | 1,258 JVM/Robolectric unit tests, lint clean; no UI tests on an emulator; screenshots rendered but not compared |
| CI | Switched off for the repository (no run since 2026-11-20) |
| Device testing | Most work since F179 never run on a phone (about 40 device checks queued) |
| Release | Not on Play yet; privacy-policy link missing; translations machine-written (R19) |

The gap to "world's best" is **reliability and proof**, then **scan quality**, then **features**.

---

## 2. Industry practices to adopt

### 2.1 Quality gates (every push)
- [ ] CI back on: build, unit tests, lint, Room schema check, `bundleRelease`, size report (`.github/workflows/android.yml`).
- [ ] Emulator UI tests (Compose test + Espresso) for the golden paths: scan → review → save → share; import PDF;
      Merge; Compress; Edit PDF text; Sign PDF; backup → restore; app lock.
- [ ] Screenshot regression: compare `ScreenScreenshotTest` renders with approved images (Roborazzi or Paparazzi);
      fail on unreviewed changes.
- [ ] Database migration test for every schema version (pattern in `PageFtsMigrationTest`).
- [ ] Fuzz and corpus tests: a folder of hostile files (damaged, encrypted, 1,000-page, 0-byte, zip bombs, huge
      images, malformed DOCX/XLSX/PPTX) run through every importer and tool; nothing may crash or hang.

### 2.2 Scan-quality measurement
- [ ] Real-photo benchmark set: 100+ owner photos (shadows, wood desks, books, ID cards, receipts, glossy, low
      light), labelled corners, in `scripts/scan-bench`; run on every detector or filter change.
- [ ] Metrics tracked per release: corner error, IoU, detection time, OCR character error rate on a fixed set,
      output size per page, time from shutter to saved.
- [ ] On-device benchmark (`ScanDetectionBenchmarkTest`) run on a low-end and a high-end phone each release.

### 2.3 Performance budgets (release build, mid-range phone)
| Measure | Target |
|---|---|
| Cold start to Home | < 1.0 s |
| Home → camera preview | < 500 ms |
| Shutter → page in review | < 800 ms |
| 10-page scan saved with OCR | < 8 s |
| Frames dropped in camera, lists, Organise | < 1% (no jank > 32 ms) |
| Peak memory on a 200-page PDF / 48 MP photo | no OOM; < 300 MB |
| APK download size | no limit (the 40 MB budget was dropped, R161 closed 2026-12-05) |
- [ ] Macrobenchmark + baseline profile refreshed each release; Perfetto traces for camera open and Merge.
- [ ] StrictMode in debug builds (disk/network on main thread fails the build in CI tests).

### 2.4 Stability
- [ ] Crash-free sessions ≥ 99.8%, ANR rate < 0.2% (Play vitals); local opt-in crash reports kept (already present).
- [ ] Every file write atomic (temp + rename), every long job cancellable and resumable, every import journaled.
- [ ] Process-death testing ("Don't keep activities" and `adb shell am kill`) on every screen with user input.

### 2.5 Release discipline
- [ ] Tracks: internal → closed beta (12 testers minimum for 14 days, aim for about 20; owner decision 2026-12-04) → staged 10% → 50% → 100%; halt on vitals regression.
- [ ] Semantic versions, changelog per release, signed only by CI with keys outside the repo.
- [ ] Release checklist (`docs/release/PLAY_STORE_CHECKLIST.md`) gated on: green CI, device pass, translations reviewed.

### 2.6 Security and privacy
- [ ] Threat model kept in the repo; security review of every change touching files, intents, crypto or lock.
- [ ] Data safety form generated from the code's real behaviour; `INTERNET` is the only network permission, declared for ML Kit's one-off language-pack downloads (asked before each download, disclosed in the privacy policy); the app has no network code of its own.
- [ ] Penetration checklist each release: exported components, intents, FileProvider paths, backup files,
      lock bypasses (widgets, shortcuts, notifications, share sheet, recents thumbnail).
- [ ] Encrypted backup format versioned and documented; restore tested against every older format.

### 2.7 Accessibility and localisation
- [ ] TalkBack pass on every screen; 200% font; contrast AA; 48 dp targets; no information by colour alone.
- [x] Native-speaker review for hi, kn, ml, ta, te (done, owner confirmed 2026-12-04; R19); add more languages only with a reviewer.
- [ ] Right-to-left layout check (Arabic, Hebrew) before adding those languages.

---

## 3. Roadmap

### Phase 1: Ship stable (2–4 weeks)
1. Turn CI back on and keep it green.
2. Device pass on a release build: every check in `REMAINING_WORK.md` (R7, R60–R95); fix what breaks.
3. Owner decisions: R92 (LGPL), R93 (CodeAnt bot), R95 (1) ("Open with" view vs import), privacy-policy link.
4. Native-speaker translation review (R19): done, owner confirmed 2026-12-04.
5. Closed beta, then staged Play release.

### Phase 2: Best-in-class scanning (1–3 months)
See section 4.1.

### Phase 3: Power PDF and productivity (3–6 months)
See sections 4.2 and 4.3.

### Phase 4: Platform and growth (6+ months)
See sections 4.4 and 4.5.

---

## 4. Enhancements (benchmark against the leading apps)

Priority: **P1** = needed to be best-in-class, **P2** = strong differentiator, **P3** = polish.

### 4.1 Scanning and image quality
| # | Enhancement | Priority | Notes |
|---|---|---|---|
| S1 | Trained on-device page/book/card detector | P1 | `docs/ml/ML_DETECTION_PLAN.md`; needs owner photos and a GPU; measured on the real-photo set |
| S2 | Curved page and book flattening that follows text lines | P1 | current curve uses the outline; add text-line dewarping |
| S3 | Finger and thumb removal on book scans | P2 | inpaint skin-coloured regions at the page edges |
| S4 | Shadow and glare removal, multi-frame for glossy pages | P1 | take 2–3 frames, merge the glare-free parts |
| S5 | Automatic best-frame capture (sharpness, stillness, exposure) | P1 | extend auto-capture with a quality score |
| S6 | Super-resolution for small print and distant pages | P2 | on-device model, opt-in |
| S7 | Auto-split a batch into documents (blank pages, type changes) | P2 | |
| S8 | Auto-orientation from text direction for every page | P1 | OCR orientation already partly present |
| S9 | Colour-accurate filters with a white-balance target | P3 | |
| S10 | Multi-page continuous scanning with page-turn detection for books | P2 | |
| S11 | Import clean-up: straighten, crop and filter photos picked from the gallery | P1 | same pipeline as camera |
| S12 | Barcode/QR: batch history export, Wi-Fi/contacts/events already done; add GS1 and PDF417 parsing for IDs and tickets | P3 | |

### 4.2 Text recognition and understanding
| # | Enhancement | Priority | Notes |
|---|---|---|---|
| T1 | Uncertain-word review: low-confidence words highlighted to confirm or correct | P1 | |
| T2 | Re-read low-confidence regions at higher resolution | P1 | |
| T3 | Layout-aware searchable PDF: reading order, columns, tables, word spacing | P1 | copy-paste from the PDF reads cleanly |
| T4 | Handwriting recognition (on-device) | P2 | |
| T5 | Table recognition to Excel/CSV from scans | P2 | PDF to Excel exists for text PDFs |
| T6 | Smart document types: receipts, invoices, IDs, business cards, with fields (date, total, vendor, ID number) | P1 | searchable, sortable, CSV export; assistant already finds totals and dates |
| T7 | Automatic titles and folders from content ("Invoice – ACME – Nov 2026") | P2 | `ScanTitle` patterns exist |
| T8 | Full-text search across all documents with filters by type, date, amount | P1 | FTS with unicode61 in place since F293 |
| T9 | Redaction suggestions: find card numbers, IDs, phone numbers, addresses | P2 | review before applying |
| T10 | Translate a scanned page keeping its layout | P3 | on-device translation exists for text |
| T11 | More OCR scripts with native-speaker-checked models (Arabic, Hebrew, Bengali, Gujarati, Marathi, Urdu) | P2 | RTL handling added in F291 |

### 4.3 PDF tools
| # | Enhancement | Priority | Notes |
|---|---|---|---|
| P1 | Compare two PDFs (text and visual diff) | P1 | the main missing tool against competitors |
| P2 | Batch processing and saved tool chains (compress → watermark → protect) | P1 | |
| P3 | Fill and sign forms, including flat scanned forms (detect boxes and lines) | P1 | AcroForm fill exists |
| P4 | Edit PDF text: paragraph reflow, form XObject text, image replace | P2 | Edit text exists (F194–F207) |
| P5 | Annotate PDFs: highlight, underline, strike, comments, shapes, sticky notes; saved as real annotations | P1 | |
| P6 | PDF/A export for archiving | P2 | |
| P7 | Bookmarks editor and table of contents from headings | P2 | bookmarks kept by Merge since F291 |
| P8 | Optimise for web (linearise), remove hidden data, metadata editor | P2 | File info edits metadata (F243) |
| P9 | Digital signatures (PAdES) with a user certificate, and signature validation | P2 | needs care; offline only |
| P10 | Compress with a target size for every tool output and a before/after preview | P2 | Compress has targets |
| P11 | Office to PDF fidelity: fonts, charts, SmartArt, footnotes | P2 | text boxes and tables added in F291 |
| P12 | PDF to Word with layout (columns, tables, images) | P2 | basic export exists |
| P13 | Page labels, Bates numbering for legal use | P3 | |
| P14 | Crop that removes cut content (true crop, not only hidden) | P3 | Redact is the current answer |

### 4.4 Organisation, sync and platform
| # | Enhancement | Priority | Notes |
|---|---|---|---|
| O1 | Backup and sync to the user's own cloud through the system file picker (no ScanPro servers) | P1 | encrypted packages exist |
| O2 | Scheduled automatic encrypted backup to a chosen folder | P1 | |
| O3 | Smart folders (saved searches) and nested folders | P2 | |
| O4 | Reminders on documents (bill due dates found by T6) | P2 | notifications exist |
| O5 | Tablet, foldable and Chromebook layouts; keyboard and mouse; drag and drop between apps | P1 | targetSdk 37 ignores orientation locks on large screens (R2) |
| O6 | Widgets: recent documents, quick scan modes (exists), search | P3 | |
| O7 | Wear OS / Quick Settings tile scan shortcut (tile exists) | P3 | |
| O8 | Share targets: "Scan into this app", print to PDF from any app | P2 | |
| O9 | Desktop companion via local network only, opt-in | P3 | must stay offline-first; owner decision |

### 4.5 Experience, trust and growth
| # | Enhancement | Priority | Notes |
|---|---|---|---|
| X1 | First-run in under 30 seconds: permission, first scan, saved | P1 | |
| X2 | Consistent design system, motion checked on device (R60, R61, R86–R89) | P1 | |
| X3 | Undo everywhere with clear history; nothing deleted without a way back | P1 | recycle bin exists |
| X4 | In-app help for every tool (How it works exists), searchable | P3 | |
| X5 | Privacy dashboard: what is stored, where, and one-tap export/delete of everything | P2 | |
| X6 | Pro tier for power features (owner decision), no ads, no tracking | P2 | idea only, not now (owner, 2026-12-22): `docs/planning/FUTURE_PREMIUM_EDIT_PDF.md`, which also lists the watermark and Edit PDF code to keep |
| X7 | Play listing: screenshots per language, short videos, rating prompt after successful scans (exists) | P1 | |

---

## 5. Benchmark checklist against leading scanner and PDF apps

| Capability | ScanPro now | Target |
|---|---|---|
| Edge detection on hard backgrounds | desktop benchmark only | trained model, real-photo set ≥ 95% within 2% corner error |
| Book flattening | outline curve | text-line dewarp + finger removal |
| OCR quality on poor scans | ML Kit, one pass | multi-pass + uncertain-word review |
| Searchable PDF | hidden text layer | layout-aware, clean copy-paste |
| Document understanding | assistant (regex) | typed fields + CSV + reminders |
| PDF tools | 35+ | + compare, batch chains, annotations, PDF/A |
| Forms | AcroForm fill | + flat scanned forms |
| Signatures | image stamp | + certificate signatures (PAdES) |
| Office to PDF | DOCX/XLSX/PPTX text, tables, images | + fonts, charts, footnotes |
| Backup | encrypted package per document, Back up all | + scheduled, user cloud via file picker |
| Privacy | offline, no account | + privacy dashboard, documented threat model |
| Quality proof | unit tests | + CI, emulator UI tests, screenshot diffs, device pass per release |

---

## 6. How to work this list
1. Phase 1 first: nothing in sections 4.1–4.5 should start while CI is red or device checks are open for the
   code it touches.
2. One item per change, with a test and a benchmark number where one applies.
3. Record each finished item in `AUDIT_FINDINGS.md` (F id) and tick it here.
