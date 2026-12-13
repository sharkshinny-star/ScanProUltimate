# Master task: MakeACopy integration (owner brief, 2026-12-05)

Condensed from the owner's "MASTER TASK: Upgrade ScanPro Ultimate into a production-grade, offline-first intelligent
document scanner". Every agent working on any phase reads this file, CLAUDE.md and AGENT_HANDOFF.md first.

## Upstream (pin, never track main)

- MakeACopy, Apache 2.0: https://github.com/egdels/makeacopy, pinned at `76fb11245b4ae985cad762e285de0934eb2269b8`
  (checked 2026-12-05). Submodule `external/ncnn` (Tencent NCNN, BSD-3): record its revision in Phase 1.
- Others only when needed and licence-checked: PaddleOCR (Apache 2.0, check each model and dictionary), Tesseract and
  tessdata, Tesseract4Android, OpenCV, UVDoc (dataset CC BY 4.0).
- Facts measured 2026-12-05: MakeACopy assets `paddleocr/` 94 MB, `docquad/` 13 MB; MakeACopy minSdk 29, ScanPro 24.
  ScanPro sideload budget was 40 MB (R161, dropped 2026-12-05), Play per-ABI 25 MB. **Do not raise minSdk.** Size strategy is an owner
  decision recorded in `docs/MASTER_ROADMAP.md` before Phase 5 ships models.

## Non-negotiables

- Keep: Kotlin + Compose, package names, application IDs, Room data and migrations (no destructive migrations), signing
  config, every existing feature (camera flow, non-destructive edits, organise, library, FTS, PDF tools, signatures,
  annotations, redaction, translation, document intelligence, encrypted backups, app lock, accessibility, import/export).
- Offline: no INTERNET use for OCR, no analytics, no cloud OCR. Optional model downloads only if explicit, verified by
  checksum, carry no user data, and the owner approved the delivery method.
- Real implementations only: no fake results, simulated confidence, placeholder models or hard-coded benchmarks.
  Confidence is nullable and never invented per word from a line score.
- Licence: keep upstream headers, add NOTICE entries, mark modified files, `THIRD_PARTY_NOTICES.md`,
  `docs/UPSTREAM_PROVENANCE.md` (repo, commit, source path, destination path, copyright, licence, model version,
  SHA-256, our modifications). Anything with unclear commercial redistribution rights stays out of release builds.
- Do not import the whole MakeACopy app, its UI, branding or assets. Reuse Java utilities through Kotlin adapters
  where sensible; no translation for style.
- Project rules apply (branch `claude/awesome-clarke-ussjo3`, British English, push once per batch, code pushes not
  ending in `[skip ci]`, no secrets, reference files updated, review by another session, never record untested passes).

## Phases (each ends compilable with tests run)

1. **Audit and baseline (docs only):** pin upstream and NCNN revisions, `git ls-files` inventory, locate the real
   paths (NcnnNet.java, ncnn_jni.cpp, CMake, PaddleOCR classes, DocQuadNet inference, PdfWriter, GlyphlessFont, dewarp,
   OCR review), licence audit of every model, dictionary and dataset (DocQuadNet training data provenance), model
   SHA-256s, size per model/script, minSdk and API needs. Check which ScanPro P0 bugs below really exist today (some may
   be fixed, e.g. R175 text caps by T93) and file real ones as R rows. Output `docs/MAKEACOPY_INTEGRATION_REPORT.md`,
   `docs/UPSTREAM_PROVENANCE.md` draft, `docs/OCR_MODEL_MANIFEST.md` draft.
2. **Data correctness (security first):** page revision tracking for OCR (page ID + image revision + request ID; stale
   async results never commit); OCR, FTS, summaries, thumbnails and cached PDFs invalidated on crop, rotate, perspective,
   dewarp, replace, redaction; OCR and every export path (PDF, TXT, clipboard, search, print, share, intelligence,
   temp files, previews) use the flattened redacted image; regression tests that redacted text cannot be recovered;
   structured token corrections that keep geometry (unpositioned when unknown); no silent truncation (report pages and
   reason); bitmap lifecycle, cancellation propagation, resource closing.
3. **OCR abstraction:** engine-independent provider interface and structured result model (token ID, original and
   corrected text, normalised polygon, bbox, baseline, block/line IDs, reading order, script, engine, model version,
   nullable confidence with its level, geometry provenance, page revision, timestamp, correction state); coordinate
   conversion between image, corrected image, tiles, preview, canvas and PDF. ML Kit stays as a provider.
4. **Native runtime:** NCNN built from the pinned source (reduced operator set), JNI adapted to ScanPro packages, CMake,
   ABIs (arm64-v8a first), 16 KB page size, R8 rules, handle lifecycle, thread safety, CPU only.
5. **PaddleOCR:** PP-OCRv5 detection + recognition per script with the matching dictionaries, PP-OCRv6 small retry for
   uncertain lines, model registry with checksums, OCR modes (Fast = ML Kit, Balanced, Best quality, Automatic, Fully
   offline), clear failure kinds (no text, model unavailable, unsupported script, inference failure, cancelled, poor
   image).
6. **OCR review screen (Compose):** polygons on the zoomable image, tap word/line, confidence highlight and filter,
   word and line edits keeping geometry, region re-recognition, next/previous uncertain, undo/redo, copy, search,
   reading order, accessibility text list; saving updates tokens, text, FTS, PDF stale marker, intelligence.
7. **Scanner:** DocQuadNet-256 neural detector + existing OpenCV detector in a hybrid with upstream validation logic,
   invalid-quad rejection, full-resolution corner refinement, receipts kept, temporal smoothing (One-Euro) with resets;
   capture quality guidance (blur, motion, glare, shadow, exposure, visibility), optional spoken/haptic guidance.
   Measured on scan-bench (DocScanner, owner-test, synthetic) before shipping; must not regress the gates.
8. **Image processing:** OCR-only preprocessing separate from visible filters, adaptive resolution instead of the fixed
   2,400 px limit, overlapping tiles with reprojection and de-duplication, long receipts, curved pages (manual mesh
   first; automatic only with a licensed model and measured performance).
9. **PDF:** invisible text (render mode 3) positioned from tokens, ToUnicode CMaps for Latin, Indic, Arabic, CJK,
   combining marks, bidi, surrogate pairs; page sizes and rotation; streaming, direct JPEG embedding (never the
   unredacted original), presets, atomic writes, existing encryption/merge/split/print kept; verified with several
   readers and extractors. No PDF/A claim without a validator.
10. **Advanced:** script-aware languages (Indic via legitimately licensed models or optional Tesseract), document
    intelligence on tokens with evidence links and validation, batch OCR via WorkManager with recovery and revision
    checks, automatic export to a SAF folder (off by default).
11. **Hardening:** migrations, backup old/new format, security audit list (logging, temp files, providers, URIs,
    malformed inputs, ZIP traversal, untrusted models, JNI bounds), stress and benchmark harness (ML Kit vs MakeACopy
    vs new Paddle vs automatic: CER, WER, detection, corner error, latency, memory, PDF time and size, app size).
12. **Final verification and report:** build, tests, sizes, per-requirement status (implemented and tested /
    implemented not device-tested / partial / blocked / not implemented). Docs: AGENT_HANDOFF, ARCHITECTURE,
    AUDIT_FINDINGS, BUILD_AND_TEST, `docs/OCR_ARCHITECTURE.md`, `docs/SEARCHABLE_PDF_IMPLEMENTATION.md`,
    `docs/OCR_BENCHMARK_RESULTS.md`.

## Engineering targets (targets, not achievements)

Clean Latin WER ≤ 5%; clean-document detection ≥ 95%; median corner error ≤ 1.5%; page OCR ≈ 2.5 s; live detection
p95 ≈ 100 ms; 10-page export ≈ 10 s on the reference phone; zero silent truncation; zero redaction leakage; zero
crashes/ANRs in 100-page stress.

## Owner decisions

See the last paragraph of `docs/MASTER_ROADMAP.md` (2026-12-05): 40 MB limit dropped; no Arabic, Persian, Russian, Thai or Greek PaddleOCR; Latin + Devanagari bundled, optional Play packs later.
