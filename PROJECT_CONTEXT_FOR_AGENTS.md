# ScanPro: full context for any AI agent (ChatGPT, Codex, Gemini, Claude, others)

Last updated: 2026-12-06, by the coordinator session, after several days of running tasks T95 to T126.

**Read this file before you change anything.** It tells you what the app is, what must not break, what breaks when you
touch each area, which targets are not met yet, and what was changed recently. The owner is not a developer: explain
things to them in plain British English, briefly.

If a number here disagrees with `AUDIT_FINDINGS.md`, `BUILD_AND_TEST.md` or `git log`, those win; then correct this file.

---

## 1. The project in one minute

- **What:** ScanPro, an offline Android document scanner with PDF tools. Kotlin, Jetpack Compose, CameraX, OpenCV
  (page finder), ML Kit (on-device text recognition and translation), PDFBox-Android, Room (schema 6), WorkManager.
- **Promise to users:** everything stays on the phone. No accounts, no analytics, no ads, no cloud.
- **App ID:** `com.scanpro.android` (debug: `com.scanpro.android.debug`). **Permanent once on Play: never change it.**
- **Code namespace:** `com.example.scanpro`. Users never see it. Do not rename it as a side effect of another task.
- **Version:** 4.2.0 (code 7), minSdk 24, targetSdk 37.
- **Branch:** `claude/awesome-clarke-ussjo3`. The only branch. No other branches, no pull requests unless the owner asks.
- **Play build:** commit `c8b595e6`. Everything after it on the branch is for the next build.
- **Plan:** release 1.0 as it is, then improve (1.1, 1.2, 2.0 in `docs/ROADMAP_2_0.md`). Bugs first; small tasks first.

## 2. Where to look (do not read everything)

| Need | File |
|---|---|
| Rules for every agent | `AGENTS.md`, `CLAUDE.md` |
| Which document is current and which is history | `DOCS_INDEX.md` |
| Security rules | `SECURITY.md`, `docs/security/THREAT_MODEL.md` |
| Current state, next steps | `AGENT_HANDOFF.md` (top section) |
| Every bug, fix and open item, with stable IDs (F = fixed, R = open, V = verified) | `AUDIT_FINDINGS.md` |
| Open items as a list | `REMAINING_WORK.md` (generated: `python3 -I scripts/remaining-work.py`) |
| Open items explained in plain words | `docs/OPEN_ISSUES_GUIDE.md` |
| Build and test commands, latest results | `BUILD_AND_TEST.md` |
| Packages and design decisions | `ARCHITECTURE.md`, `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md` |
| Who is doing what today | `AGENT_COORDINATION.md` |
| Phone tasks | `docs/agents/ANDROID_STUDIO_TASKS.md`, `docs/agents/GEMINI_TASKS.md`, `PHONE_PASS.md` |
| Roadmap | `docs/MASTER_ROADMAP.md`, `docs/ROADMAP_2_0.md` |
| Hard-bug method | `AGENT_DEBUGGING_LESSONS.md` |
| After-launch jobs | `docs/AFTER_LAUNCH_CHECKLIST.md` |
| Data and model licences | `docs/TRAINING_DATA_SOURCES.md`, `docs/UPSTREAM_PROVENANCE.md`, `THIRD_PARTY_NOTICES.md` |

Many older root files (`docs/planning/ROADMAP.md`, `docs/planning/NUMBER_ONE_PLAN.md`, `docs/planning/UX_PLAN.md`, `docs/planning/PENDING_TASKS.md` and similar) are history.
Do not treat them as current instructions.

## 3. Rules that must never be broken

1. **Offline-first.** No network calls, analytics, tracking, ads, accounts or cloud OCR. The INTERNET
   permission exists only so Google's on-device libraries can download their own parts (see `SECURITY.md`); never
   add network calls behind it. Do not upload scans, text or metadata anywhere.
2. **User data is sacred.** Never delete or migrate user data silently. No Room schema change without a tested
   migration and a note in `ARCHITECTURE.md` first. Saves are merge-on-commit with an image revision (T104): do not
   bypass that path.
3. **Secrets.** Never print or commit signing keys, keystores, `local.properties` or the local Gradle mirror script.
4. **Git.** `git pull --rebase` only. **Never merge, never force-push, never reset shared history.** A merge on
   2026-12-05 (`adf938a`) silently reverted about 149 files and took a repair task to undo.
5. **Do not edit** the generated OpenCV wrappers in `:opencv`, or Android Studio's automatic edits to
   `build.gradle.kts` and `gradle/wrapper/gradle-wrapper.properties`.
6. **No new dependency** without the owner's say-so and a licence check (must be usable commercially; add it to
   `THIRD_PARTY_NOTICES.md` and the in-app licences screen).
7. **Never report something as working unless you ran it.** No phone means "unverified on a device": add an R row.
   Cloud agents cannot measure smoothness; never promise a stutter is fixed.
8. **British English** in UI text, comments and docs. Never rename identifiers for spelling.
9. **Do not remove a feature** to make a task easier. If a feature must go, ask the owner first.
10. **GitHub Actions budget:** push in batches; docs-only commits end with `[skip ci]`; a push that contains code must
    not end with a `[skip ci]` commit.

## 4. Before you push: the gates

Run these yourself; print totals and failures only.

```
./gradlew -Xmx3g --no-build-cache --max-workers=2 :app:testDebugUnitTest     # all must pass (about 2,040 tests)
./gradlew -Xmx3g --no-build-cache --max-workers=2 :app:lintDebug             # 0 errors; run separately from tests
```

- Touching the page finder, crop, or filters: also run the desktop benchmark in `scripts/scan-bench` (see its
  `README.md`) and keep every gate in section 6.
- Touching Gradle, R8/ProGuard rules, dependencies or anything loaded by reflection: also
  `./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false` once, and the R8 keep check in `BUILD_AND_TEST.md`.
- Touching package layout: `ArchitectureRulesTest` must pass. Do not weaken it.
- Then update, in the same work: `AUDIT_FINDINGS.md` (reserve your F number by pushing the row first, so two agents
  never take the same number), `REMAINING_WORK.md` (run the script), the affected lines of `AGENT_HANDOFF.md`,
  `BUILD_AND_TEST.md`, `ARCHITECTURE.md`, and one row in `AGENT_COORDINATION.md` before `## Open issues for the owner`.

## 5. If you touch this, that can break

| Area (path under `app/src/main/java/com/example/scanpro/`) | What breaks if you are careless | Protect it with |
|---|---|---|
| `scanner/DocumentEdgeDetector.kt`, `GutterFinder`, candidate ranking | Real-photo accuracy drops; blank tables get cropped as pages; book gutter split fails. Small threshold changes move results by many photos. | scan-bench gates (section 6). Never tune on the held-out sets. |
| `scanner/AutoCaptureGate.kt` | The camera fires with no page in view, or never fires. Rule: capture only when a convincing page is found, not blurry, not dark (confidence at least 0.48). | Its unit tests; keep the rule. |
| `scanner/CropConfidence` and "Check the page edges" | Users lose the warning for doubtful crops. | Unit tests; do not lower thresholds to hide warnings. |
| `scanner/CameraSetup`, `CaptureSizes.hdOffer` | HD switch disappears (it did once, R191). On the owner's OnePlus only 4096x3072 is offered to CameraX, so the switch may be hidden by design; true 50 MP needs a separate Camera2 path (planned after launch). | `CaptureSizes` tests; device check. |
| `scanner/DocumentSegmenter` and `scanner/PageNet` (LiteRT) | CPU only, `PageNet.IS_ON=false` (and the old scorer's `IS_TRAINED=false`): the learned page finder is off in 1.0. `litert-gpu` was removed on purpose (R8 and size). Do not switch it on or re-add GPU without measured phone numbers and the owner's agreement. | R106; R8 rule `-dontwarn` for NoNullnessRewrite must stay. |
| `imaging/AutoEnhance.kt`, `MatFilters`, filters | Photos get flattened as if they were pages; colour error rises; text gets thinner. | `AutoEnhanceTest`, filter tests, EnhanceBench in scan-bench (0 photos worse than original). |
| `imaging/PdfExporter.kt`, `InvisiblePdfTextLayer.kt`, `PdfTextGeometry.kt` | Searchable PDFs lose their text layer or put it in the wrong place; export of large documents runs out of memory. | PDF text tests (F418). Release every `Mat`/bitmap you create. |
| PDF tools (merge, split, redact, protect, compress, Bates, compare, annotate) | Redaction that only hides text instead of removing it is a security bug. Password handling must never log the password. | Tool tests; `docs/security/THREAT_MODEL.md`. |
| `data/` (Room, schema 6), `backup/` | Lost or duplicated documents; backups that will not restore. | Migration tests; backup fixtures test (F421). |
| `data/FirstRunHints.kt`, `ui/HomeTour.kt`, `ui/ScanProApp.kt` | Tour shows to existing users after an update, overlaps the welcome sheet, or loops into the camera. | `FirstRunHintsTest`, `HomeTourLayoutTest`. |
| Compose screens, top bars, slots | A child with `fillMaxSize()` in a bar stretches over the whole screen (happened: F294). | Bounded sizes plus a Robolectric layout test rendering the real screen (pattern: `FilesTopBarLayoutTest`). |
| `licences/`, `THIRD_PARTY_NOTICES.md` | Legal: the app must credit every library it ships. | Update both when dependencies change. |
| `app/build.gradle.kts`, R8 rules | Release build crashes that debug builds and unit tests never show. `applicationId` change = a different app on Play. | `bundleRelease` plus the keep check. |
| Strings (`res/values*/`) | Missing translations, mixed spelling. | Add every new string to resources; British English. |
| `scripts/scan-bench/datasets/` | Licence breach or test leakage. DocScanner data is CC BY-NC: benchmark only, never ship or train a shipped model on it. UVDoc and DocQuadNet are blocked (research-only backgrounds). SmartDoc 2015 Ch.1 and CORD v2 (CC BY 4.0) and the owner's own photos are usable. | `docs/TRAINING_DATA_SOURCES.md`, `dataset_guard.py`. |

## 6. Benchmarks: where we stand and what is not met

Page finding (classical finder, desktop benchmark; a photo counts as right when the corners are within 2% of the truth):

| Set | Now | Gate (must not drop) | Target | Met? |
|---|---|---|---|---|
| DocScanner practice (val) | 93 / 112 (83%) | 93 | 90% (101) | **No** |
| DocScanner held-out (test) | 32 / 48 (67%) | report only, never tune on it | 90% | **No** |
| Owner's own photos (`owner-test`) | 5 / 14 | report only, never tune on it | 90% | **No** (weakest; 7 of 9 misses have no correct candidate at all) |
| Hard synthetic scenes | 12 / 12 | 12 | 12 | Yes |
| No-page scenes wrongly cropped | 0 / 12 | 0 | 0 | Yes |
| Small objects (cards, receipts far away) | 0 / 7 | | | **No** |

Why the misses happen: stacks of paper (the top sheet is not picked), curved or bent pages, low-contrast edges, and
pages that fill the frame. Learned-finder experiments so far (T95, T103, T106, T121) did not beat the classical finder
on all sets with data we are allowed to ship; none is in the app.

Filters (112 real photos): Auto/Colour colour error ΔE about 3.6 (was 23). After F425: paper unevenness 3.58 (was
5.94), text contrast 75.4 (was 68.5), 0 photos worse than the original. Not yet done: glare, show-through of the back
of thin paper (R150), faint ink in black and white.

Phone numbers (old build, OnePlus CPH2569, Android 15): cold start 626 ms median, idle memory 105.8 MB, Home jank
1.42%, 0 crashes. **Not measured on the current build.** Text-recognition accuracy (R168) and full speed numbers
(R167) are built as tests but not yet run on a phone.

Not verified on any phone: about 22 P1 checks (list: AS-9 in `docs/agents/ANDROID_STUDIO_TASKS.md`), plus R193 to R198, R200,
R203 and R204.

## 7. What changed recently (2026-12-04 to 2026-12-06)

| ID | Change | Risk to know about |
|---|---|---|
| F411, F414, F415 | Page finder: side-support ranking, far-page gate, Book-mode gutter cut | Gates in section 6 |
| F412 | Auto/Colour filters rebuilt for true colour | Filter bench |
| F413 | `litert-gpu` removed; segmenter CPU only | Do not re-add |
| T104 (R184 to R186, R188) | Saving: image revision, merge-on-commit, schema 6 | Data safety |
| F417 | Licences screen and notices; Jaudiotagger removed | Keep current |
| F418 | Searchable PDF: invisible positioned text layer | PDF text tests |
| F419 | HD capture offer logic | Unverified on device (R191) |
| F420 | Crop confidence and "Check the page edges" | |
| F421, F422 | Backup fixtures test; landscape hint pill | |
| T117 + T118 | Code moved into `core/`, `feature/` and other packages; architecture rules test added | Old paths in older docs may be stale |
| F424 | App ID set to `com.scanpro.android` | Permanent |
| F425 | Auto-enhance flattens large soft shadows | R195 device check |
| F426 | Home tour restored; scanner opens once after it | R193 device check |
| F427, F429 | UI fixes from `docs/UI_UX_TOOLS_AUDIT_2026-12-06.md` (dialogs, keyboards, slider names); the tooltips (F428) were withdrawn | R194, R196 device checks |

Removed on purpose (do not "restore" without asking): GPU delegate, 40 MB size limit (dropped by the owner),
PDF-to-PowerPoint export classes, Jaudiotagger.

## 8. Owner decisions already made (do not reopen)

- Release 1.0 as is, improve after. MakeACopy integration is parked until after 1.0 (ideas and correctly licensed data
  only; see `docs/MAKEACOPY_REUSE_GUIDE.md`).
- No 40 MB size limit. LiteRT stays, CPU only.
- Text recognition for 2.0: bundled detection plus Latin and Devanagari, optional language packs later. No PaddleOCR
  for Arabic, Persian, Russian, Thai or Greek.
- Saving: one copy only (never a file in the app and a second on the phone); iLovePDF-style listing and phone-folder
  results come with All files access after launch. See `docs/SAVING_BEHAVIOUR_PLAN.md`.
- "All files access" comes after launch. Build for Play with `-Pscanpro.allFilesAccess=false`.
- GPU for the AI page finder only if phone measurements show it is needed.
- The owner's own photos may be used for testing and training.
- Approved UI work: undo for destructive actions, landscape action bar, tablet two-pane layout. Phone portrait must
  stay as it is; no data or schema change for undo.
- Google's ML Kit document scanner stays (2026-12-10): as "Google AI Scanner", a Scanner engine choice in Settings, and
  the camera's fallbacks. An Android Studio session had removed it without the owner's word (F454). Home's "Scan with
  Google" button was removed on 2026-12-13 (`6d430438`); every plain Scan entry point follows the engine setting.

## 9. Still to do

- **Owner:** Play Console forms (R103, the only P0), screenshots, signing, upload; make the repository private; 30 to
  40 more own photos; CodeAnt dashboard settings (R93).
- **Needs a phone:** AS-1 to AS-9, R193 to R196 (`docs/agents/GEMINI_TASKS.md` has the order), then R197, R198, R200, R203 and
  R204 (each row says what to try).
- **Code, after launch:** page finder to 90% (stacks, curved pages, small objects), glare and show-through, true
  50 MP, capture guidance, offline OCR upgrade, OCR review screen, Office export (`docs/ROADMAP_2_0.md`).
- **Open counts:** take them from `REMAINING_WORK.md`, not from this file.

## 10. How to work here without breaking things

1. `git pull --rebase`. Read section 3 and the row of section 5 for the area you will touch.
2. Check `AGENT_COORDINATION.md`: if another agent owns that area today, pick something else.
3. Make the smallest change that does the job. One task, one area.
4. Add or update a test that would fail without your change.
5. Run the gates in section 4. If a gate drops, fix it or drop your change; never lower a gate or skip a test.
6. Update the docs (section 4, last point). Say plainly what you did not run.
7. `git pull --rebase`, push once. Tell the owner in a few plain lines: what changed, what was tested, what was not.

When unsure whether something is safe, stop and ask the owner. A question costs less than a repair.
