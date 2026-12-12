# ScanPro master roadmap (CTO, 2026-12-05)

The single plan for the owner's "Global #1" brief. Open items live in `AUDIT_FINDINGS.md` and are listed in `REMAINING_WORK.md`; daily coordination happens in `AGENT_COORDINATION.md`. `docs/planning/NUMBER_ONE_PLAN.md` and `docs/planning/ROADMAP.md` are background; where they differ, this file wins.

Statuses (from the brief): NOT STARTED, IN PROGRESS, IMPLEMENTED — UNVERIFIED, VERIFIED, BLOCKED, DEFERRED.

## Where we are

- **Strong:** feature breadth, including a large PDF toolset (now frozen); offline-first design; encryption, the threat model and secure redaction; about 1,900 unit tests with lint clean; 16 KB pages; R8; a classical OpenCV page detector with a desktop bench (pages 50/50, extra 21/21, ID 9/9).
- **Weak:**
  1. Almost nothing has been measured or tried on a real phone.
  2. The learned page finder is off: it failed its quality check because there are no real photos.
  3. No OCR accuracy numbers.
  4. No competitor comparison.
  5. No curved-page straightening.
- **Honest position:** a feature-complete, well-tested app whose quality on a phone has not been proven. Becoming #1 now depends on **measurement and scan quality**, not more features.

## Principles

1. Measure, then change, then measure again. A number gets reported only with its device, sample count and method.
2. Scan quality first, then speed, then polish, then intelligence.
3. No new PDF tools, no cloud, accounts, ads or analytics.
4. At most 5 sessions at once. Each batch is reviewed by a session other than its author.

## Wave 1: Measure everything (now to about 1 week)

| ID | Work | Owner | Status |
|---|---|---|---|
| R167a | Desktop timing harness: frame analysis, page enhancement, 10-page export, on fixed fixtures (labelled as desktop) | T94 (Opus) | IN PROGRESS |
| R166 | Scorecard section in `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`, filled only from measured runs | T94 | IN PROGRESS |
| R169 | Dataset manifest (licence, consent, device, condition, polygon, split) plus a bench guard against train/test leaks; DocScanner `dev` split added to the bench | T94 | IN PROGRESS |
| R168 | OCR benchmark: CER, WER and latency per script (instrumented, ML Kit); language tiers in Settings | T96 (Opus), F410; run: owner + Mac agent | IMPLEMENTED — UNVERIFIED; numbers BLOCKED (phone) |
| R167b | On the phone: cold start, camera ready, macrobenchmark, frame timing (release build) | owner + Mac agent | BLOCKED (phone) |
| R171 | Competitor protocol written; then run on the phone | Sonnet, then the owner | NOT STARTED |

**Gate:** the scorecard has a baseline for every brief metric that can be measured in the cloud, and the phone metrics have a ready-to-run procedure.

## Wave 2: Scan quality and reliability (weeks 1-3)

| ID | Work | Owner | Status |
|---|---|---|---|
| F399 | Review of hands-free page turns | T4 | IN PROGRESS |
| R177 | A failed quality check becomes an explicit "unknown" state, shown in review | T4 after F399 | NOT STARTED |
| R176 | Front-camera mirroring and an aspect-ratio check on the outline | T4 | NOT STARTED |
| R174 | Per-mode capture cooldown (Book faster) | T4 | NOT STARTED |
| R170 | Low-storage checks before save, import and export; 100- and 500-page stress tests; disk-full mid-export test | T93 (Sonnet) | DONE (F401) |
| R152-R154 | Backup schedule, duplicate pages, read-aloud: finish tests and the privacy policy update | T90 | IN PROGRESS |
| R175 | Never silently drop searchable text; split instead of capping | T93 (F402) | DONE |
| R150, R106 | Learned page finder v3, trained on the owner's real photos (plus DocScanner once written permission arrives); ship only if it beats the classical detector on the bench and no category regresses | Opus | BLOCKED (photos) |

**Gate:** the bench shows no regression, the difficult-scene category improves, and no known data-loss or security defect remains open.

## Wave 3: Restoration and OCR (weeks 3-6)

- R172: curved-page and book-gutter straightening. Classical method first; bench on synthetic curved pages and real book photos. Never invents content.
- T86: Indic OCR, released only for scripts whose R168 numbers meet the bar.
- Calibrated quality thresholds (blur, glare, darkness) from the real photos, replacing fixed values.

## Wave 4: Phone certification and release (in parallel; owner-driven)

1. Phone pass (`PHONE_PASS.md`) on a release build: about 1 hour, done with the Mac agent.
2. Owner decisions: R161 app size, R50, R59, R92, R93, R95. Native-speaker read of the Indian-language text.
3. Signing key, Play Console forms, closed test (12 testers, 14 days), then a Fable go/no-go.
4. Staged rollout, with Android vitals watched for crashes and ANRs.

## Wave 5: Document intelligence (after the Wave 2 gate)

On-device only, in order of value:
1. Automatic document naming.
2. Receipt and invoice fields.
3. Table to CSV.
4. Smart collections.
5. Grounded "ask your documents" with page references.

Each item needs a measured accuracy before it ships. Deferred until scan quality is proven.

## What only the owner can unblock

1. About 40 real photos (`docs/testing/REAL_PHOTO_SET.md`): this unblocks the learned page finder and calibrated thresholds.
2. One hour with the phone and the Mac agent: this unblocks every phone metric and the device checks.
3. The R161 app-size choice.
4. The author's written permission for DocScanner training.
5. The signing key and Play Console steps.

## Execution order agreed with the owner (2026-12-05 07:50 UTC)

Start each item when a session slot frees (at most about 5 to 6 sessions); every batch is reviewed by another session.

1. Scan quality round 2: receipts, textbook pages, no-page false crops (T97; review T96).
2. Filters: R183 bench fix, ΔE and text contrast, then improve B&W and Whiteboard if they miss (T98).
3. App size R161: drop LiteRT GPU (T99); if still over 40 MB, cut the next biggest part (OpenCV modules, OCR language packs on demand), not raise the budget. (Superseded 2026-12-05: the 40 MB budget was dropped and R161 closed; see the owner decisions below.)
4. Learned page finder: decide ship as a fallback, collect data, or remove (T95 result).
5. Curved pages R172: start on DocScanner textbook photos (text-line straightness), confirm on owner's book photos.
6. Speed from code reading: main-thread start-up work, full-size decodes, baseline profile for camera and Home; unverified until AS-2.
7. Reliability: 100/500-page stress and kill-mid-save checks in the cloud; AS-1 on the phone.
8. Engineering quality R173: lint, dead code, file splits, camera and save test gaps.
9. Competitor benchmark R171 (T100): kit now, numbers from AS-6.
10. Phone-only rows (speed, OCR CER, memory, battery, R157-R182 device checks): AS-1 to AS-6 from the owner's Mac agent.
11. UI/UX audit (owner asked 2026-12-05): Robolectric renders of every screen at phone and small-phone sizes, dark mode, 200% font, RTL; 48 dp targets, contrast, TalkBack labels; heuristic review against the leading apps; fixes ship with layout tests (FilesTopBarLayoutTest pattern) and a device-check row. U1-U9 device checks (R160, R162-R165, R179-R181) run in AS-5.
12. Tools reliability: every PDF and image tool end to end with large, encrypted, corrupt and 500-page inputs; time per tool; clear errors, no half-written files.
13. Tool gaps: R150 glare and bleed-through, R156 Office export check, R155 more OCR scripts (owner decision: bundled packs cost app size; downloads would break offline-first).


**Bugs first (owner, 2026-12-05):** any P0/P1 bug (phone results BUG-n, reviews, crashes) jumps ahead of items 1-13; P2/P3 bugs are fixed in the batch that owns those files.

## Model policy (owner: optimise tokens, 2026-12-05)

At most 3 sessions at once. Pick the cheapest model that can do the job:
- **Opus:** computer vision and ML (page finder, filters, dewarp, training), hard bugs with no error message, final review of those.
- **Sonnet:** ordinary app code (UI/UX, tools, reliability, size, OCR plumbing), code reviews of Sonnet work, the code-quality pass.
- **Haiku:** docs-only edits, board notes, reference-file sync, running a known test command and reporting totals.
Upcoming: curved pages R172 Opus; UI/UX audit Sonnet; tools reliability Sonnet; speed from code reading Sonnet; R173 Sonnet; LiteRT removal (if chosen) Sonnet; reviews of Opus work Opus only for the detector, otherwise Sonnet.

**Small tasks first (owner, 2026-12-05):** within each priority, start the smallest items first (size S before M before L), e.g. R156 Office export check, LiteRT removal once T95 reports, docs sync; large items (R172 dewarp, UI/UX audit, R173) after.

14. MakeACopy master task (owner, 2026-12-05): spec `docs/MASTER_TASK_MAKEACOPY.md`, 12 phases. Phase 1 audit T102 (Sonnet). Then Phase 2 data-correctness and redaction security (P0, jumps the queue as bugs-first), Phase 3 OCR abstraction, Phase 7 DocQuadNet bench, Phases 4-5 NCNN/PaddleOCR after the owner decides the model-size strategy (Paddle assets 94 MB vs 40 MB sideload budget).

**Owner decisions (2026-12-05, MakeACopy):** 40 MB sideload limit dropped (R161 closed; LiteRT stays). Arabic, Persian, Russian, Thai and Greek PaddleOCR out of scope. Text recognition = A + B: PaddleOCR detection + Latin + Devanagari models bundled in the app (fully offline), ML Kit kept as Fast mode (CJK); further languages may later be optional Play asset packs (explicit, checksum-verified, no user data).

**Owner decision (2026-12-05, later):** stick to the old plan. MakeACopy integration (item 14, `docs/MASTER_TASK_MAKEACOPY.md`) is parked for after 1.0; only ideas and licensed data (UVDoc) are used now. Order: R185/R184/R186 fixes (T104) and reviews, release 1.0 to Play internal/closed testing, then page detection (own UVDoc-trained finder, T103) and the rest of items 1-13.

## Plan for the benchmarks still below target (2026-12-05, after the 1.0 freeze)

1. **Real-photo corners (84% val, 67% test, owner 5/14; target 90%).** Owner-test analysis (T97): 7 of 9 misses have no correct candidate, so tuning the classical finder will not fix them.
   a. Learned finder trained on UVDoc + synthetic + owner photos (T103), used as a hybrid: the model proposes, the classical finder snaps to edges and stays the fallback; ship only if DocScanner test and owner-test both improve with no synthetic regression.
   b. Scoring rules: a stack counts the top sheet; curved or hand-bent pages are scored against the curved boundary (a straight quad cannot reach 2% there) and routed to the curved-page tool.
   c. Data: owner adds about 30 photos (receipts, books, hand-held, no-document scenes); all go to owner-test until 40+, then a train/test split by sheet.
   d. Safety net in the UI: when confidence is low, open the crop screen with handles and magnifier instead of a silent wrong crop (Sonnet, layout test).
2. **Phone speed (never measured).** AS-2 on the owner's phone; then fix the worst number (baseline profile for camera and Home, main-thread start-up work, full-size decodes), re-measure.
3. **OCR accuracy (test built, not run).** Run F410 on the phone; label language tiers from the numbers; then adaptive OCR resolution in place of the fixed limit and deskew before recognition, worst script first.
4. **Curved pages.** Existing `CurvedPage.kt` plus the acceptance tests from `docs/external/ScanPro_WorldClass.py`; measure on book photos (owner's and UVDoc).
5. **Competitors.** AS-6 with the ready kit.
6. **Crash and freeze rates.** AS-1 before upload; Play vitals during the closed test; any crash is P0.
Order: 1a (running), AS-1/AS-2/F410 phone runs (owner), 1d, 1b, 3, 4, 2 fixes, 5. Sonnet except 1a and 4 (Opus). Max 3 sessions.

**T103 result (2026-12-05):** UVDoc-trained finder: owner-test 9/14 (classical 5), DocScanner val 85/112 (classical 93); either one right on 101/112 (90%), so the gated hybrid (item 1a) is the route. Not shipped: UVDoc photos use DTD backgrounds (research-use terms). Next for 1a: retrain on licence-clean data only (synthetic with CC0 backgrounds + the owner's photos), then the gated hybrid tuned on val. T103 archived.

**Owner decision (2026-12-05):** All files access stays off for 1.0 (`-Pscanpro.allFilesAccess=false`); enable it in the first update after launch with the Play declaration and video (`docs/release/PLAY_ALL_FILES_ACCESS.md`), and switch it off again if Google rejects it.

**GPU for the learned finder (owner, 2026-12-05):** restore `litert-gpu` only when the finder ships and a phone measurement shows CPU inference is too slow for the live frame budget (p95 over about 30 ms); keep the CPU fallback and a crash guard, and measure both on the phone before enabling it by default.
