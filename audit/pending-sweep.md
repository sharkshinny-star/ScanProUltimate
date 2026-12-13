# Pending sweep across the project docs (T56, 2026-12-04)

Checked read-only by three helper passes (grep and file reads; nothing built or run). "done" rests on code or an F row, not on a doc's own claim, except where a row says it comes from `BUILD_AND_TEST.md`. Statuses: done · tracked R* · owner · after launch · phone · NEW (every NEW item became an R row below).

> **2026-12-09:** this is a dated record; its statuses are as of 2026-12-04 and are not kept up to date. Of the 76 R numbers it names, 25 are no longer in the "Open" section of `AUDIT_FINDINGS.md` (for example R8, R50, R94, R135; R1 to R99 rows closed before 2026-12-04 are in `docs/archive/audit-findings-fixed-to-F339.md`); read those files for the current status.

## Counts (table rows; ranges of identical lines are grouped)

| Part | Files | done | tracked | owner | after launch | phone | NEW rows |
|---|---|---|---|---|---|---|---|
| A | `docs/release/PLAY_STORE_CHECKLIST.md`, `LAUNCH_GUIDE.md`, `PLAYSTORE_*.md` | 16 | 17 | 20 | 2 | 27 | 12 |
| B | `docs/planning/ROADMAP.md`, `docs/planning/PENDING_TASKS.md`, `docs/ml/ML_PENDING.md`, `docs/archive/TOOLS_IMPROVEMENTS.md`, `docs/archive/UX_REVIEW.md`, `docs/testing/SMOOTHNESS_CHECK.md`, `docs/testing/SCAN_QUALITY_TEST_PLAN.md`, `docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md` | 9 | 13 | 15 | 19 | 51 | 18 |
| C | `docs/reviews/TRANSLATION_REVIEW.md`, `docs/archive/FULL_AUDIT_REPORT.md`, `docs/reviews/REVIEW_REPORT.md`, `docs/SCANNER_QUALITY_UPGRADE.md`, `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md` | 7 | 12 | 3 | 6 | 5 | 8 (+3 stale) |

Many NEW rows are the same gap seen in several files, so they collapse into 12 R rows.

## NEW items → R rows

| R row | Covers |
|---|---|
| R131 | device matrix (Android 12–16, minSdk 24, low-RAM phone); thermals and battery |
| R132 | accessibility pass (TalkBack, 200% font, contrast, targets); `MoveButton` state description |
| R133 | security S-rows reconciliation; threat model; penetration checklist |
| R134 | "Nothing leaves your phone" copy; camera-permission wording; INTERNET and translate download |
| R135 | 16 KB page-size check on the signed AAB |
| R136 | missing PHONE_PASS step for the R94 LiteRT check |
| R137 | migration chain test; hostile-file corpus; StrictMode in CI |
| R138 | atomic-write and journal audit; staging sweep; backup format doc |
| R139 | release metrics table |
| R140 | Images to PDF single pick (REVIEW_REPORT "R43") |
| R141 | ML kit leftovers (`docs/ml/ML_PENDING.md`) |
| R142 | after-launch ideas missing from the Parked list; closed-test 12 or 20 |

## Notes for the owner

- Owner confirmed 2026-12-04: the native-speaker read is done (`docs/planning/PENDING_TASKS.md` and `docs/planning/ROADMAP.md` updated) and the closed test uses 12 testers (`docs/planning/ROADMAP.md:64` updated).
- UX_REVIEW R12–R17 are in the Fixed section of `AUDIT_FINDINGS.md`. "Delete-page undo" (`docs/archive/UX_REVIEW.md:14`) could not be confirmed in code and is under `phone`.
- REVIEW_REPORT's finding IDs R43–R46 are not the current R43–R46 rows.
- "Done" for build, test and lint (`docs/release/PLAY_STORE_CHECKLIST.md:152-154`) comes from `BUILD_AND_TEST.md` dated 2026-11-27, not re-run.

## Part A: Play Store checklist, launch guide, PLAYSTORE_* reports

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| PC:7 | Replace `com.example.scanpro` application ID | done | `app/build.gradle.kts:31` `applicationId = "com.scanpro.android"` (debug suffix `.debug`, l.72). Kotlin package/namespace is still `com.example.scanpro` (source dirs); harmless for Play. |
| PC:8 | Final product name/branding, no CamScanner assets | owner | Branding decision; the original icon and graphics are in LG:28. |
| PC:9 | Create and protect upload keystore | owner | Script exists (`scripts/setup-upload-key.sh`, F220); only the owner can run it on their computer. Same as LG:23. |
| PC:10 | Production versionCode/versionName, monotonic | done (set) / owner (check) | `app/build.gradle.kts:35-36` versionCode 7, versionName 4.2.0. That 7 exceeds every earlier upload needs the Console: see LG:29. |
| PC:11 | Build AAB from release variant | owner | Release builds happen once, before push; `bundleRelease` has a gate at `app/build.gradle.kts:316`. Same as LG:23. |
| PC:12 | Verify R8 release build on physical devices | phone | `isMinifyEnabled = true` (`app/build.gradle.kts:80`). PHONE_PASS section 2 (release build) plus S40 and R92's R8 check. |
| PC:16 | Install Android SDK for compileSdk | done | `compileSdk = 37` (`app/build.gradle.kts:27`). `BUILD_AND_TEST.md:3` records compile runs on the owner's machine. The cloud has no SDK. |
| PC:17 | Re-verify Play target-API rule before release; Android 17 device | tracked R2 | R2 (targetSdk 37, re-check). PHONE_PASS S67 closes R2. The Play requirement check is owner, at release time. |
| PC:18-20 | Test minSdk 24; Android 12, 13, 14, 15, 16; low/mid 4-6 GB phone and a flagship | NEW | See NEW-1. PHONE_PASS has S48 (Android 7 mention, l.311), S67 (Android 17 and tablet) and S68 (two OEM phones) only. |
| PC:21 | Tablets/foldables, portrait and landscape | phone | PHONE_PASS S67 (tablet or foldable), S65 (rotation). |
| PC:27 | Camera permission only asked when entering the custom scanner | NEW | See NEW-2 (doc contradicts the welcome page). Phone: S10. |
| PC:30 | Gallery import uses Photo Picker/SAF | done | `PickVisualMedia` in `MainActivity.kt`, `DocumentScreen.kt`, `FeedbackFormSheet.kt`. `scanpro.allFilesAccess=false` in `gradle.properties:14` (F294, F225). Phone: S50. |
| PC:31 | File sharing via FileProvider with temporary grants | done | `AndroidManifest.xml:161` FileProvider. Share/print grants run through it (PLAYSTORE_PRIVACY_AUDIT.md:62). Phone: S40/S50. |
| PC:32 | App-private documents not silently uploaded | phone | `INTERNET` is declared (`AndroidManifest.xml:12`) for translation model download (`strings_document.xml:43-46`). Confirm no other traffic: S50 (Translate), LG:153 (aeroplane mode). |
| PC:34 | Foreground service declaration (Play Console) | tracked R103 | R103 item (2). Owner files the declaration; the draft is in PC:34. |
| PC:37 | Host privacy policy at the GitHub Pages URL (404 on 2026-12-03) | tracked R103 | R103 item (1), owner. Same as LG:21 and LG:155. |
| PC:38 | Backup behaviour reviewed; warn that a lost password means a lost backup | done | `strings_library.xml:305` ("It cannot be recovered, so keep it safe."). Phone: S66. |
| PC:82-93 | Scan-quality test matrix (12 lines: angles, receipts, notes, whiteboard, ID, book, backgrounds, lighting, blur, 1/10/50/100-page sessions, manual crop, auto-capture) | phone | PHONE_PASS S20-S25 (real-photo set, shadow, ID/book, steadiness, modes), S63 (50-page), S21 (memory). R81, R56, R64 cover scan accuracy. A 100-page capture session is not an explicit step (S63 stops at 50). |
| PC:99-101 | OCR: Latin; Devanagari/CJK; script switching and re-indexing | phone | PHONE_PASS S28/S40 (OCR) and the Hindi steps at l.280/295. Chinese, Japanese and Korean samples are not named in PHONE_PASS (minor gap). |
| PC:102-103 | Search matches names, tags, OCR text; search after manual OCR correction | phone | LG:130 (search for a word on the page), PHONE_PASS S32. |
| PC:104 | Searchable PDF selectable in two external viewers | phone | PHONE_PASS S41 uses one desktop viewer and LG:136 one other app. Two viewers are not asked for. |
| PC:105 | Insights never invent facts | phone | No step; add to S40/S28 if wanted (low risk, P3). |
| PC:106 | Translation says a model may download and may err | phone | Download notice at `strings_document.xml:43,46`; an error caveat was not found by grep. PHONE_PASS S50 (Translate). |
| PC:110-119 | Export and PDF tool checks (10 lines: PDF/JPEG/TXT, page sizes, compression, page tools, watermark/redact/sign, password PDF, import, print, SAF save, long image/ID copy) | phone | PHONE_PASS S40-S50; R80, R96, R99, R104, R113. Print after a turn of the phone: F300 (code), device check S65. |
| PC:123-129 | Library checks (7 lines: folders, favourites, trash, kill/relaunch, low storage, malicious input, original intact) | phone | PHONE_PASS S32, S65 (rotate, kill, low storage, Don't keep activities), S29, S66. R43 (database recovery). |
| PC:133 | Biometric lock: success, cancel, lockout, unavailable | phone | PHONE_PASS S11/S66; R95 (TalkBack/security checks, as LG:25 names them). |
| PC:134 | App-private files not world-readable | NEW | See NEW-3 (S17 hardening: `documents/` root in `file_paths.xml`). |
| PC:135 | Backup config matches threat model | NEW | See NEW-3. `AndroidManifest.xml:37-44` (`allowBackup=true` plus data extraction rules); PLAYSTORE_SECURITY_REPORT S5 "Open (by design)". Owner sign-off needed. |
| PC:136 | Dependency/licence/security review each release | owner | Release routine. R92 (jaudiotagger LGPL) is the open licence item (LG:22). |
| PC:137 | No secrets/keys/private endpoints in the APK | done | Grep of `app/src/main` finds only crypto identifiers (`ChunkedAead.kt`, `ScanHistoryProtection.kt`, `QrGeneratorScreen.kt`); no hard-coded key found. Not a full secret scan. |
| PC:138 | Future cloud sync/AI rules | after launch | Conditional on a feature that does not exist; no ads, billing or Firebase dependency (grep of `app/build.gradle.kts`, `libs.versions.toml`). |
| PC:142 | Measure cold start, camera start, latency, export, OCR time | phone | PHONE_PASS section 1a thresholds, S21, S24, S60-S64; R110, R101. |
| PC:143 | CPU/memory/GPU/thermals/battery during a 50+ page session | NEW | See NEW-4. S63 measures memory only. |
| PC:144 | Bitmap/native-Mat leaks and OOM | phone | PHONE_PASS S21 (PSS growth limit), S63 (peak memory). |
| PC:145 | 60 Hz smooth; 90/120 Hz | phone | PHONE_PASS l.35/57/158 (frame thresholds), S62. R55, R110. |
| PC:146, 148 | TalkBack traversal; touch targets, contrast, dark theme, dynamic colour | NEW | See NEW-5. PHONE_PASS names TalkBack only for the colour grid (l.317). Dynamic colour is not mentioned. |
| PC:147 | Font scales 1.0 / 1.3 / 1.5 / 2.0 | phone | PHONE_PASS l.234, 271, 316 (font-scale steps in S32/S43/S49). Confirm that 2.0 is included. |
| PC:152-154 | `./gradlew test`, `lint`, `assembleDebug` | done (stale) | `BUILD_AND_TEST.md:3,56`: tests and `lintDebug` ran 2026-11-27 (0 errors). Re-run once before the release push, as the rules say. |
| PC:155 | `connectedAndroidTest` on a device matrix | NEW | See NEW-1. PHONE_PASS rule 4 forbids it on the owner's phone (it wipes data). |
| PC:156 | `./gradlew bundleRelease` | owner | Once, before push. Same as LG:23. |
| PC:157 | Inspect AAB/APK (size, permissions, ABIs, SDKs) | owner | V3 in AUDIT_FINDINGS (arm64/x86_64 `.so` 16 KB aligned); size report in `android.yml`. The final signed AAB inspection is done by the owner at release. |
| PC:158 | Play pre-launch report | owner | Play Console, after the first internal upload (LG:24). |
| PC:159 | Play Integrity only if server paid features | after launch | Conditional; no server features. |
| PC:163-164 | Original icon, screenshots, feature graphic, listing text from the shipping app | owner | LG:11-12 says the text, icon, graphic and seven screenshots exist. LG:26 and LG:28 are owner tasks (real camera screenshot, upload). |
| PC:165 | No unsubstantiated claims | owner | Owner approval of listing text (`PLAYSTORE_RELEASE_CHECKLIST.md:112`). Copy-check for the strings is NEW-6. |
| PC:166 | Ads/subscriptions declared accurately | done | No ad, billing or Firebase dependency in `app/build.gradle.kts` / `libs.versions.toml` (grep). Owner still ticks the Console declaration (LG:27). |
| PC:167 | Support URL; account deletion only if accounts | done | No accounts. Contact `sharkshinny@gmail.com` (`docs/privacy-policy/index.html:37`). Support URL field is the owner's (LG:27). |
| LG:21 | Host privacy policy on GitHub Pages | tracked R103 | Owner. |
| LG:22 | Decide R92 (jaudiotagger LGPL notice or drop) | tracked R92 | Owner decision. |
| LG:23 | Run `setup-upload-key.sh`; build signed bundle | owner | F220 script. |
| LG:24 | Upload to internal testing; install | owner | Play Console. |
| LG:25 | Phone pass incl. R94 and R95 | phone / NEW | R95 is open and tracked. R94 is not in the Open table (only F290/F291 leftovers) and no PHONE_PASS step names the LiteRT GPU/CPU scanner check: NEW-7. |
| LG:26 | Foreground service video; one real camera screenshot | tracked R103 | Owner (FGS declaration). |
| LG:27 | Fill in Play Console forms | tracked R103 | Owner. |
| LG:28 | Enter listing text; upload graphics | owner | Play Console. |
| LG:29 | Confirm versionCode 7 is above earlier uploads | owner | `app/build.gradle.kts:35`; needs the Console (PS-10). |
| LG:30 | Closed test: 12 testers, 14 days (new personal account) | tracked R103 | R103 item (3). Owner. |
| LG:31 | Submit for production | owner | Play Console. |
| LG:121-123 | Test steps 1-3: welcome, permission page, "Not now" | phone | PHONE_PASS S10. |
| LG:127-130 | Steps 4-7: scan, three pages, filters, search | phone | PHONE_PASS S20, S25-S28, S32. |
| LG:134-138 | Steps 8-12: merge, compress, protect, redact + search, sign | phone | PHONE_PASS S40, S41, S49. |
| LG:142-143 | Steps 13-14: storage overview, import via picker | phone | PHONE_PASS S32, S50. |
| LG:147-149 | Steps 15-17: app lock, backup/restore, recycle bin | phone | PHONE_PASS S66, S32. |
| LG:153 | Step 18: aeroplane mode scanning and OCR | phone | No PHONE_PASS step names aeroplane mode (grep); add to S20/S40 (P3). |
| LG:154 | Step 19: rotation loses nothing | phone | PHONE_PASS S65. |
| LG:155 | Step 20: Settings privacy link opens hosted page | tracked R103 | Needs the page hosted first. |
| PS COMPAT:54 | `libc++_shared.so` `pickFirsts` and third-party `.so` alignment NOT VERIFIED | NEW | See NEW-8. |
| PS COMPLIANCE:58 | Release gate in `bundleRelease` not yet run in CI | owner | Gate at `app/build.gradle.kts:316`; runs with LG:23. CI is switched off (R95 item 7). |
| PS COMPLIANCE:51 (PS-01) | Privacy policy unfilled and not hosted | tracked R103 | Filled (F264 per LG:14); hosting is R103 (1). |
| PS COMPLIANCE:60 (PS-02) | All files access asked at start; declaration | done F225 | `gradle.properties:14` `scanpro.allFilesAccess=false`; F225 and F294 in AUDIT_FINDINGS. |
| PS COMPLIANCE:67 (PS-03) | No upload key / Play App Signing | owner | PC:9. |
| PS COMPLIANCE:73 (PS-04) | HEAD build and release checks not proven | owner | Gates run once before push; `BUILD_AND_TEST.md` records results. |
| PS COMPLIANCE:79 (PS-05) | No device test of a release build | phone | PHONE_PASS (whole); R7, R2, R44, R55, R60, R64, R69, R70, R71. |
| PS COMPLIANCE:83 (PS-06) | Play Console declarations not filed | tracked R103 | Owner. |
| PS COMPLIANCE:88 (PS-07) | "Nothing uploaded" strings vs ML Kit diagnostics | NEW | Partly changed: `strings_library.xml:53,234,247`, `strings_scanner.xml:19` now say "documents stay on your phone". Other strings still claim "Nothing leaves your phone": NEW-6. |
| PS COMPLIANCE:93 (PS-08) | Support contact mismatch | done | Policy contact is `sharkshinny@gmail.com` (`index.html:37`); no `support@scanpro.app` in `docs/release/PLAY_ALL_FILES_ACCESS.md`, `app/src/main/java`, `app/build.gradle.kts` or `gradle.properties` (grep). |
| PS COMPLIANCE:97 (PS-09) | 16 KB packaging / libc++ choice unverified | NEW | See NEW-8. |
| PS COMPLIANCE:103 (PS-10) | versionCode 7 must exceed uploads | owner | LG:29. |
| PS COMPLIANCE:109 (PS-12) | `docs/release/PLAY_ALL_FILES_ACCESS.md` stale lines | done | Neither stale phrase is in the file (grep "no network code" / "nothing is uploaded" returned nothing). |
| PS COMPLIANCE:113 (PS-13) | Redaction fix not yet run (S1-S4) | phone | Code is F212. Tests: BUILD_AND_TEST 2026-11-27. PHONE_PASS S41; R99, R104, R113. Residual: the read-back check matches only ASCII terms of 3+ characters (l.115). |
| PS COMPLIANCE:118 (PS-14) | Translations unreviewed | tracked R95 | R53: native review done 2026-11-21. New strings are still machine-written (R95 item 6, R19). |
| PS FINAL_READINESS:9-10, 27, 43-46 | Readiness verdict: policy, All files, upload key, CI B4, "done but unproven" | tracked R103 | Stale narrative (dated 2026-11). Open parts are R103, R95 (7: CI off), PC:9 and the phone pass. |
| PS FIXES:5, 46 | "Pending CI" results (F193 re-run, others) | tracked R101 | R69 (F193 device check) and R101 (nothing from the 2026-12-02 review tried on a phone). Not re-run by CI (switched off). |
| PS RELEASE_CHECKLIST:14-15 | HEAD compile and unit tests pending CI | done (stale) | See PC:152-154. CI is off (R95 item 7). |
| PS RELEASE_CHECKLIST:112, 145 | Listing text and vitals thresholds: owner approval pending | owner | Owner sign-off. |
| PS SECURITY_REPORT:17-22 | Redaction S1-S4, S8 fixed in code, tests pending CI | done F212 | F212 (AUDIT_FINDINGS l.200); device check under PS-13 above. |
| PS SECURITY_REPORT:23-38 | Open S-rows: S5, S6, S9, S10, S14, S17, S18, S20, S21, S22, S23 | NEW | See NEW-3. |
| PS TEST_REPORT:33, 37, 39 | CI runs failed/cancelled; 219 last green; tests pending | tracked R95 | R95 item 7: CI switched off. Local runs are in `BUILD_AND_TEST.md`. |
| PS TEST_REPORT:73-85 | Manual device checks (redact, sign, protect, All files grant/revoke) | phone | PHONE_PASS S41, S49, S40. Line 85 (All files access) is moot for the Play build (`allFilesAccess=false`); sideload only. |
| PS TEST_REPORT:117 | P4 frame timing (R55) | tracked R55 | PHONE_PASS S62. |
| PS STORE_LISTING:37 | "FILES ON YOUR PHONE" paragraph held back | owner | Add only if All files access is ever declared; F225 shipped without it. Owner decision. |
| PS PERMISSIONS_AUDIT:23, 83 | `MANAGE_EXTERNAL_STORAGE` strip; gate settings links | done F225 | `gradle.properties:14`; PS-11 gate by `PhonePdfSource.available`; F225. |
| PS DECLARATIONS:67, 86-97 | FGS demo video script; All files declaration text | tracked R103 | Owner files; the All files text is unused with the Play build. |
| PS POLICY_CHANGELOG:32 | 16 KB page size blocks updates from 1 Feb 2027 | NEW | See NEW-8. |

## NEW items

| ID | Severity | Area | Files | Problem | Recommendation |
|---|---|---|---|---|---|
| NEW-1 | P2 | Test coverage | `PHONE_PASS.md` (S67, S68), `docs/release/PLAY_STORE_CHECKLIST.md:18-20,155` | Android 12-16 and minSdk 24 devices, a 4-6 GB phone, and an emulator `connectedAndroidTest` run have no owner or step; PHONE_PASS rule 4 bans the latter on the phone. | Owner to pick a matrix (Play pre-launch report, a few emulators, borrowed phones); add the steps to PHONE_PASS section 3. Alternatively accept the risk and tick the lines. |
| NEW-2 | P3 | Docs / permissions | `docs/release/PLAY_STORE_CHECKLIST.md:27`, `LAUNCH_GUIDE.md:122` | PC:27 says the camera permission is only requested when entering the scanner; the welcome permission page asks for camera and notifications (LG:122, R70). | Reword PC:27 to match the intended behaviour, or move the camera request. Owner decision. Check in S10. |
| NEW-3 | P2 | Security | `PLAYSTORE_SECURITY_REPORT.md:23-38`, `res/xml/file_paths.xml`, `AndroidManifest.xml:37-44`, `crash reporting` code | No Open R row covers S5, S6, S10, S14, S17, S21, S22 (and the table is stale: S9, S18 and S20 were fixed in F215). | Reconcile the report with F215; create R rows for the genuinely open S-items or record "accepted for 1.0". Owner sign-off on the backup threat model (PC:135) and the `documents/` FileProvider root (PC:134). |
| NEW-4 | P3 | Performance | `PHONE_PASS.md` S63 | Thermals and battery drain over a 50+ page session are not measured by any step (memory only). | Add a battery and temperature reading (`dumpsys battery`, `thermalservice`) to S63. |
| NEW-5 | P2 | Accessibility | `PHONE_PASS.md` (l.317), `docs/release/PLAY_STORE_CHECKLIST.md:146,148` | No TalkBack pass of the core flows, no contrast or touch-target check and no dynamic-colour check; only the colour grid is covered. | Add an accessibility step (TalkBack through scan, save, merge; Accessibility Scanner; Material You wallpaper on Android 12+). |
| NEW-6 | P2 | Privacy copy | `res/values/strings_files_access.xml:6,12`, `strings_intros_new.xml:12` (plus translations) | These still say "Nothing leaves your phone", while ML Kit sends diagnostics to Google (audit PS-07/S23). The four strings fixed in PS-07 now say "documents stay on your phone". | Change them to "Your documents stay on your phone" in all languages, or confirm ML Kit diagnostics are off and note it in the policy. |
| NEW-7 | P2 | Phone pass | `PHONE_PASS.md`, `LAUNCH_GUIDE.md:25` | LG:25 asks for an "R94 LiteRT GPU/CPU scanner check", but R94 is not in the Open table and no PHONE_PASS step covers it. | Add a step (scan with LiteRT on GPU and with the CPU fallback) and a tracking R row, or remove the item from LG:25. |
| NEW-8 | P2 | Build / Play | `app/build.gradle.kts` (`pickFirsts`), `.github/workflows/release-check.yml`, `docs/playstore-release/PLAYSTORE_COMPATIBILITY_REPORT.md:54` | Play blocks updates without 16 KB support from 1 Feb 2027. V3 says arm64/x86_64 `.so` are aligned, but the packaged-bundle check (`release-check.yml`) never ran and the `libc++_shared.so` choice is unverified. CI is switched off. | Run the release-check steps locally on the signed AAB before the first upload and record the result in `BUILD_AND_TEST.md`. |

## Part B: roadmap and planning files

## 1. docs/planning/ROADMAP.md (23 unchecked)

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/planning/ROADMAP.md:29 | CI back on: build, tests, lint, Room schema check, bundleRelease, size report | done (no F row; code) | `.github/workflows/android.yml:61-80` has the schema check, `testDebugUnitTest lintDebug` (l.66), `bundleRelease` (l.69) and `size-report.sh` (l.80). Triggers: push to main and the working branch, PR to main, manual. Not run in this sweep; tick can be set. |
| docs/planning/ROADMAP.md:30-31 | Emulator UI tests (Compose test + Espresso) for golden paths | tracked R7 | R7 recommendation names "Compose UI tests in CI on an emulator". `app/src/androidTest/` holds only AppSmokeTest, LaunchDeviceTest, LanguageChangeDeviceTest, LeakDumpReaderTest; none of the golden paths; CI does not run connected tests. |
| docs/planning/ROADMAP.md:32-33 | Screenshot regression against approved images | tracked R7 | R7: "golden comparison for the screenshots". Goldens exist only for imaging filters (`app/src/test/resources/golden`, `MatFiltersGoldenTest`), not screens. No Roborazzi or Paparazzi in the build files. |
| docs/planning/ROADMAP.md:34 | Database migration test for every schema version | NEW | P2 / testing / `data/DocumentDatabase.kt:297,313,440` (MIGRATION_3_4, MIGRATION_4_5, AutoMigration 1-2, 2-3), `app/src/test/.../data/PageFtsMigrationTest.kt`, `TitleSortMigrationTest.kt` / schemas 1 to 5 exist but only the two newest hops have named tests; 1→2 and 2→3 auto-migrations and a chained 1→5 upgrade are untested (data loss risk on old installs) / add a `MigrationTestHelper` test walking every `app/schemas` version to the current one with sample rows. |
| docs/planning/ROADMAP.md:35-36 | Fuzz and corpus tests (hostile files through every importer and tool) | NEW | P2 / testing + robustness / `app/src/test/.../backup/ChunkedAeadFuzzTest.kt` is the only fuzz test / no hostile-file corpus (0-byte, damaged, encrypted, 1,000-page, zip bomb, malformed DOCX/XLSX/PPTX) run through importers and tools; Office to PDF and Repair/Compare take untrusted input / add a small generated corpus test (JVM, generated in code so no binaries are committed) asserting no crash or hang and a bounded time. |
| docs/planning/ROADMAP.md:39-40 | Real-photo benchmark set, 100+ owner photos, labelled corners in `scripts/scan-bench` | owner | Only the owner can photograph and label. Same data feeds R97 (2,000 scenes) and PHONE_PASS S20 (40 pages); R81 and R56 wait on it. `scripts/scan-bench/src` has only generated-scene code. |
| docs/planning/ROADMAP.md:41-42 | Metrics tracked per release (corner error, IoU, time, OCR CER, size, shutter to saved) | NEW | P3 / release process / `docs/release/RELEASE_PLAN.md`, `BUILD_AND_TEST.md` / no per-release metrics record exists; SCAN_QUALITY_TEST_PLAN "Regression record" describes it but nothing owns it / add a one-table "Release metrics" section to BUILD_AND_TEST.md and name it a Gate 2 deliverable (docs only). |
| docs/planning/ROADMAP.md:43 | On-device benchmark `ScanDetectionBenchmarkTest` on a low-end and a high-end phone each release | phone | PHONE_PASS S92 (detector benchmark, debug build); tracked R56 and R81. Only one phone is owned (RELEASE_PLAN Phase 3), so a low-end run depends on testers. |
| docs/planning/ROADMAP.md:55 | Macrobenchmark + baseline profile refreshed each release; Perfetto traces for camera open and Merge | phone | `baselineprofile/` module exists (`BaselineProfileGenerator.kt`, `StartupBenchmark.kt`); refresh needs a device. Perfetto commands are in docs/testing/SMOOTHNESS_CHECK.md; PHONE_PASS S62. Tracked R55. |
| docs/planning/ROADMAP.md:56 | StrictMode in debug builds, fails CI tests | NEW | P3 / testing / `ScanProApplication.kt:49,92` (`enableStrictMode()`, "Nothing is thrown, so a violation never stops a debug session") / StrictMode only logs; the roadmap wants violations to fail CI tests, which nothing does / add a Robolectric test that installs the penalty-death policy around the main launch paths, or reword the item to "logged". |
| docs/planning/ROADMAP.md:59 | Crash-free sessions >= 99.8%, ANR < 0.2% (Play vitals) | after launch | Needs live Play vitals. RELEASE_PLAN Gate 3 uses Play's own limits (1.09% crash, 0.47% ANR), so ROADMAP's stricter goal is a target, not a gate. |
| docs/planning/ROADMAP.md:60 | Every file write atomic, every long job cancellable and resumable, every import journaled | NEW | P2 / reliability / `data/DocumentRepository.kt`, `imaging/PdfExporter.kt`, `backup/*`, `work/ImportScanWorker.kt`, `data/LibraryRecovery.kt` / pieces exist (`renameTo` used in many files, F328 foreground stop, F323/R104 fixes, Batch cancel in T42b) but there is no audit that lists every writer and no R row; "resumable" and "journaled" are not met by design / run a one-off audit of all `FileOutputStream`/`writeBytes` sites for temp+rename and record gaps as R rows. |
| docs/planning/ROADMAP.md:61 | Process-death testing on every screen with user input | phone | PHONE_PASS S65 ("Don't keep activities", force-stop mid-export); tracked R55, R88, R107. Rotation state loss was fixed in F38 and R38. |
| docs/planning/ROADMAP.md:64 | Tracks: internal, closed beta (20+), staged 10/50/100% | owner | RELEASE_PLAN Phases 3 and 4 (Play Console). Note: ROADMAP says 20+ testers, RELEASE_PLAN says Play's 12 testers for 14 days; pick one. |
| docs/planning/ROADMAP.md:65 | Semantic versions, changelog per release, signed only by CI | owner | `app/build.gradle.kts:35-36` versionName 4.2.0, `docs/archive/CHANGELOG_4.0.1.md`, `docs/releases/CHANGELOG_4.2.0.md` exist. Signing is by the owner's local upload key (`scripts/setup-upload-key.sh`, PENDING_TASKS section 1), not CI; CI signing would put the key in GitHub secrets, an owner decision. Never validated (REMAINING_WORK 1.7). |
| docs/planning/ROADMAP.md:66 | Release checklist gated on green CI, device pass, translations reviewed | owner | `docs/release/PLAY_STORE_CHECKLIST.md` exists; gating is a release decision (RELEASE_PLAN Gates 0 to 3). |
| docs/planning/ROADMAP.md:69 | Threat model kept in the repo; security review of every sensitive change | NEW | P2 / security docs / repo root, `docs/release/PLAY_STORE_CHECKLIST.md:135` / no threat model file exists (grep finds the word only in the Play checklist and ROADMAP); R20, R21, R22 decisions live in AUDIT_FINDINGS "Deliberately not changed" / write `docs/security/THREAT_MODEL.md` (assets, entry points: exported activity, FileProvider, backups, share intents; decisions R20-R22) and link it from ARCHITECTURE.md. |
| docs/planning/ROADMAP.md:70 | Data safety form from the code's real behaviour; no network permission in the manifest | NEW | P3 / policy docs / `app/src/main/AndroidManifest.xml:12` declares `INTERNET` (ML Kit Translate model download); `docs/release/PLAY_STORE_CHECKLIST.md:35,68`, F88 (Data Safety submitted 2026-11-08) / the roadmap wording is false for the shipped manifest and conflicts with the offline-first rule unless read as "only for translation packs" / reword the item to "INTERNET only for translation model download, stated in the policy and form" or decide to drop it; R103 does not cover this. |
| docs/planning/ROADMAP.md:71-72 | Penetration checklist each release (exported components, intents, FileProvider paths, backups, lock bypasses) | NEW | P3 / security process / none / no checklist file; the PHONE_PASS lock steps (S66) cover only part / add a short checklist section to the threat model (above) and run it at Gate 2. |
| docs/planning/ROADMAP.md:73 | Encrypted backup format versioned and documented; restore tested against older formats | NEW | P3 / backup docs / `backup/EncryptedDocumentPackage.kt:138-151,215`, `app/src/test/.../backup/EncryptedDocumentPackageTest.kt` / versioned (v1 single stream, v2 chunked) and tests mention legacy packages, but the format is documented nowhere (no hit in ARCHITECTURE.md) and no fixture from a released 4.x build is kept / document the format in ARCHITECTURE.md and commit one v1 and one v2 sample backup as test fixtures. |
| docs/planning/ROADMAP.md:76 | TalkBack pass on every screen; 200% font; contrast AA; 48 dp targets; no colour-only information | NEW | P2 / accessibility / PHONE_PASS.md, docs/archive/UX_REVIEW.md D7 / code work was done (F40 touch targets, F72 contrast) but no PHONE_PASS step is a screen-by-screen TalkBack and 200% font pass (only S49 colour grid and S33 large font mentions); ARTEMIS prompt 16 is unrun / add a PHONE_PASS step (TalkBack on Home, camera, review, Files, Tools, Settings; font and display size at maximum) and an R row for the result. |
| docs/planning/ROADMAP.md:77 | Native-speaker review for hi, kn, ml, ta, te | owner | R52 and R53 and REMAINING_WORK 1.6 say the review was completed 2026-11-21; PENDING_TASKS section 3 and ROADMAP still list it open. Cannot be verified from code; owner to confirm so the three docs agree (`docs/reviews/TRANSLATION_REVIEW.md`). |
| docs/planning/ROADMAP.md:78 | Right-to-left layout check before adding Arabic or Hebrew | after launch | "More languages" is in the Parked list (AGENT_COORDINATION.md:116) and RELEASE_PLAN "After launch". `supportsRtl="true"` is set (AndroidManifest.xml:48). |

## 2. docs/planning/PENDING_TASKS.md

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/planning/PENDING_TASKS.md:8-9, 11-13 | "The branch does not compile (R105)"; section 0 "make the branch compile" | done | R105 is in the Fixed section (AUDIT_FINDINGS.md:100); coordinator accepted T0 (compile 0 errors, AGENT_COORDINATION.md:218). The file is stale; its header and section 0 should say the build is repaired (R106 and F341 onward changed the tip since). |
| docs/planning/PENDING_TASKS.md:17-19 | 1.1 Upload key and signing | owner | REMAINING_WORK 1.7; `scripts/setup-upload-key.sh`. |
| docs/planning/PENDING_TASKS.md:20-22 | 1.2 Privacy policy link | tracked R103 | R103 (P0): the page returned 404; owner hosts it. |
| docs/planning/PENDING_TASKS.md:23-29 | 1.3 Build the bundle that is uploaded | owner | Depends on 1.1 and 1.2; R103. Also in Gate 0/RELEASE_PLAN. |
| docs/planning/PENDING_TASKS.md:30-31 | 1.4 Release-build pass on a phone | phone | PHONE_PASS S01-S92 as a whole; R7. |
| docs/planning/PENDING_TASKS.md:32-33 | 1.5 Play Console: listing, Data safety, content rating, screenshots | owner | `docs/release/PLAY_STORE_CHECKLIST.md`, `docs/playstore-release/`; R103, R90 (Health declaration). |
| docs/planning/PENDING_TASKS.md:42 | 2.1 Scan, crop, filter, save, export, share | phone | S20-S28; R60, R64, R81, R88. |
| docs/planning/PENDING_TASKS.md:43 | 2.2 One tool per group | phone | S40-S42; R80, R82, R86. |
| docs/planning/PENDING_TASKS.md:44 | 2.3 Edit PDF text | phone | S43; R71, R73. |
| docs/planning/PENDING_TASKS.md:45 | 2.4 Nine newest tools and render tools | phone | S45-S46; R96, R104. |
| docs/planning/PENDING_TASKS.md:46 | 2.5 Files search pill, image tools | phone | S32, S44; R91, R69. |
| docs/planning/PENDING_TASKS.md:47 | 2.6 Android 17 device and tablet or foldable | phone | S67; R2. |
| docs/planning/PENDING_TASKS.md:48 | 2.7 QR, backup and restore, app lock | phone | S25, S66; R44, R7. |
| docs/planning/PENDING_TASKS.md:54 | 3. R92 LGPL audio tag library | tracked R92 | Owner decision. |
| docs/planning/PENDING_TASKS.md:55 | 3. R95 Open with ScanPro | tracked R95 | Owner decision (R95 (1)). |
| docs/planning/PENDING_TASKS.md:56 | 3. R59 auto-capture of a screen | tracked R59 | Owner decision; PHONE_PASS S20 records it. |
| docs/planning/PENDING_TASKS.md:57 | 3. R50 held-back permissions stash | tracked R50 | Owner, on the Mac. |
| docs/planning/PENDING_TASKS.md:58 | 3. R93 CodeAnt bot | tracked R93 | Owner. (File says 893 open; R93 row says 893 open of 931 raised; fine.) |
| docs/planning/PENDING_TASKS.md:59 | 3. Native-speaker read of hi, kn, ml, ta, te | owner | R19 and R52/R53 say completed 2026-11-21; this line is stale or the completion is unconfirmed; owner to say which. |
| docs/planning/PENDING_TASKS.md:63-64 | 4. `docs/wip-patches/` (E1, E4, E8): three untested patches | after launch | Parked list (AGENT_COORDINATION.md:116-117) names `docs/wip-patches/` (E1, E4, E8). Not an R row; see TOOLS_IMPROVEMENTS E1, E4, E8 below. |
| docs/planning/PENDING_TASKS.md:65 | 4. `docs/archive/TOOLS_IMPROVEMENTS.md` N10-N13 and E1-E11 | after launch | Parked list. Stale: N10 done (F310), N11 partly done (F310), E9 done (F310), E11 partly (F312), N4-N9 built (F301-F306). |
| docs/planning/PENDING_TASKS.md:66 | 4. Undo history across sessions | after launch | Parked; `docs/design/UNDO_PERSISTENCE_DESIGN.md`; REMAINING_WORK 1.8. |
| docs/planning/PENDING_TASKS.md:67 | 4. More languages (Marathi, Gujarati, Bengali, Punjabi) | after launch | Parked; REMAINING_WORK:219 "deliberately not added". |
| docs/planning/PENDING_TASKS.md:68 | 4. Compose UI tests on an emulator in CI; golden comparison for screenshots (R7) | tracked R7 | Same as ROADMAP:30-33. |

## 3. docs/ml/ML_PENDING.md

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/ml/ML_PENDING.md:7-8 | Owner 1: photograph about 2,000 scenes on two phones | owner | R97 (recommendation: 1,500 to 3,000 scenes, at least two phones). Parked after launch; the 450 "no document" photos match R97's "empty desks". |
| docs/ml/ML_PENDING.md:9 | Owner 2: label in Label Studio, run `import_labelstudio.py` | owner | R97. |
| docs/ml/ML_PENDING.md:10 | Owner 3: copy to Drive, run `train_colab.ipynb` on a T4 | owner | R97 ("run `train_colab.ipynb`"). |
| docs/ml/ML_PENDING.md:11 | Owner 4: bring back `page_detector_int8.tflite`, `page_detector.json`, score table | owner | R97 ("share the score table"). |
| docs/ml/ML_PENDING.md:14-15 | Re-run the review of `scripts/ml-detector/` (workflow `review-ml-detector-kit` stopped unfinished) and fix confirmed findings | NEW | P3 / ML kit / `scripts/ml-detector/` / an unfinished review means unknown defects in the training kit; no R row; parked / add to R97 or a new R row as an after-launch item. |
| docs/ml/ML_PENDING.md:16-18 | `import_labelstudio.py`: `--draw` previews, `--split` by EXIF time, URL-decode file names | NEW | P3 / ML kit / `scripts/ml-detector/import_labelstudio.py` / not in any R row; `--split` leaking near-identical shots across train/val/test would inflate scores / track under R97. |
| docs/ml/ML_PENDING.md:19-20 | Correct `docs/ml/ML_DETECTION_PLAN.md` ("photos never leave the owner's computer" vs Colab to the owner's Drive) | NEW | P3 / privacy wording / `docs/ml/ML_DETECTION_PLAN.md` / a privacy statement that is wrong for the planned workflow; docs-only fix, could be done now / reword (British English) to say photos go to the owner's own Google Drive for training. |
| docs/ml/ML_PENDING.md:21-22 | Known gaps: no label for pages cut by the frame edge; int8 corner drift 0.57% | NEW | P3 / ML kit / `scripts/ml-detector/` / not in any R row; relevant to R97 acceptance / add both to R97's acceptance list (re-measure int8 on the trained model). |
| docs/ml/ML_PENDING.md:23-24 | Phase 2: LiteRT dependency and `NeuralPageFinder` behind a setting, measure on two phones | tracked R97 | R97 recommendation ends with exactly this; R106 holds the launch decision (`IS_TRAINED = false`); parked after launch. |

## 4. docs/archive/TOOLS_IMPROVEMENTS.md (N and E items, open checks)

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/archive/TOOLS_IMPROVEMENTS.md:19 | N11b Page labels; Bates across several files | after launch | Parked ("docs/archive/TOOLS_IMPROVEMENTS.md N and E items"); Bates in one file done (F310). |
| docs/archive/TOOLS_IMPROVEMENTS.md:20 | N12 Certificate signatures (PAdES) and check | after launch | Parked; needs a security review first. |
| docs/archive/TOOLS_IMPROVEMENTS.md:21 | N13 PDF to PowerPoint | after launch | Parked. |
| docs/archive/TOOLS_IMPROVEMENTS.md:27 | E1 Watermark remove: footers, vector paths, per-page review | after launch | Parked; unfinished patch `docs/wip-patches/E1-E3-watermark-edit-text.patch`. |
| docs/archive/TOOLS_IMPROVEMENTS.md:28 | E3 Edit PDF text: reflow, form XObjects, replace images | after launch | Parked; same patch file name (E1-E3). |
| docs/archive/TOOLS_IMPROVEMENTS.md:29 | E4 Office to PDF: fonts, charts, SmartArt, footnotes, headers | after launch | Parked; `docs/wip-patches/E4-E5-office-pdf-to-word.patch`. |
| docs/archive/TOOLS_IMPROVEMENTS.md:30 | E5 PDF to Word keeping layout | after launch | Parked; same patch file. |
| docs/archive/TOOLS_IMPROVEMENTS.md:31 | E6 Crop PDF: remove cut-away content | after launch | Parked. Hidden content today is noted in the tool. |
| docs/archive/TOOLS_IMPROVEMENTS.md:32 | E7 Compress PDF: before/after preview; target size for every tool | after launch | Parked. Share-PDF size estimate and target exist (F73). |
| docs/archive/TOOLS_IMPROVEMENTS.md:33 | E8 OCR: low-confidence review, reading order, more scripts | after launch | Parked; `docs/wip-patches/E8-E11-ocr-review-tool-history.patch`. |
| docs/archive/TOOLS_IMPROVEMENTS.md:34 | E9 Split keeps the form | after launch | Parked. Rest of E9 done (F291 bookmarks, F310 chapter and size). |
| docs/archive/TOOLS_IMPROVEMENTS.md:35 | E10b Redact: postal addresses and names | after launch | Parked; ROADMAP T9. Emails, phones, cards, Aadhaar, PAN, SSN, IBAN done (F310). |
| docs/archive/TOOLS_IMPROVEMENTS.md:36 | E11 Open results and history per tool | after launch | Parked; "Same settings on another PDF" done (F312, memory only), history part unfinished (same patch as E8). |
| docs/archive/TOOLS_IMPROVEMENTS.md:46 | Open check R28: no file-size estimate per quality when exporting | done F73 | F73 (AUDIT_FINDINGS.md:331): Share PDF card with High/Balanced/Small estimates, page ticks and size target. The line is stale. |
| docs/archive/TOOLS_IMPROVEMENTS.md:47 | Open check R7: PDF tools never checked on a device; ScreenScreenshotTest lacks Tools screen | tracked R7 | R7; ToolsLanding screenshot test exists (`ToolsLandingScreenshotTest` per R82). |
| docs/archive/TOOLS_IMPROVEMENTS.md:52-53 | F48 device check: transparent PNG, rotated photo, Cancel | phone | PHONE_PASS S44 (image tools) and S40-S42; no own R row, covered by R7. |
| docs/archive/TOOLS_IMPROVEMENTS.md:54-55 | F49 device check: Merge with protected PDFs, background notice | phone | PHONE_PASS S47 (merge, split, Protect), S60; R99, R68. |
| docs/archive/TOOLS_IMPROVEMENTS.md:56-57 | F50 device check: fresh install, launch, language, welcome, permissions | phone | PHONE_PASS S10; R70, R53, R24. |

## 5. docs/archive/UX_REVIEW.md

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/archive/UX_REVIEW.md:7, 20-31 | R12 editors lose work | done F38 | F38 (AUDIT_FINDINGS.md:366): mark-up, eraser, crop state, DiscardEditsDialog; R38 (Fixed) covers recreation. |
| docs/archive/UX_REVIEW.md:12, 32-38 | R13 English in a localised app | done F39 | F39 (AUDIT_FINDINGS.md:365). |
| docs/archive/UX_REVIEW.md:11, 39-61 | R14 scan flow | done F40 | F40 (AUDIT_FINDINGS.md:364) plus F38 and F63; F331 (T4) for later camera items. |
| docs/archive/UX_REVIEW.md:12, 62-67 | R15 camera controls and landscape | done F39 | F39. Zoom and exposure item: pinch zoom and slider in F38. |
| docs/archive/UX_REVIEW.md:11, 68-80 | R16 touch targets, screen readers, dialogs | done F40 | F40; contrast and drag leftovers in F72 and F44 (R17 leftovers). |
| docs/archive/UX_REVIEW.md:11, 14 | R17 drag-to-reorder, contrast measurements | done F44, F72 | F44 (long-press drag in the review strip, AUDIT_FINDINGS.md:360); F72 (contrast by WCAG formula, AUDIT_FINDINGS.md:332). Contrast "on a device" is not done (see ROADMAP:76 NEW row). |
| docs/archive/UX_REVIEW.md:14 | Delete page asks for confirmation instead of offering undo | phone | Not verified in code (grep of `ScanReviewScreen.kt` finds only crop/filter Undo, not page-delete undo). PHONE_PASS S27 (review panels) is the nearest step; also section D item 2 below. |
| docs/archive/UX_REVIEW.md:101 | D1: five pages, back to page 1, "Save page": save or advance? | phone | S27 (review panels), S26 (save sheet); R60, R64. |
| docs/archive/UX_REVIEW.md:102 | D2: delete a page, can it be recovered? | phone | S27; see the Delete-page row above. |
| docs/archive/UX_REVIEW.md:103 | D3: mark-up, rotate the phone, is the work kept? | phone | S65 (rotate) and S11; R55, R88. |
| docs/archive/UX_REVIEW.md:104 | D4: pinch zoom, camera rotation, retake overlap | phone | S21, S25; R60, R61. |
| docs/archive/UX_REVIEW.md:105 | D5: save a scan, start a search: does the document open over it? | phone | S26; R36. |
| docs/archive/UX_REVIEW.md:106 | D6: Hindi, Tamil, Telugu fallback titles and file sizes | phone | S33 (language) and S10; R19, R52. |
| docs/archive/UX_REVIEW.md:107 | D7: TalkBack and 200% font on dialogs | NEW | Same gap as ROADMAP:76 (one NEW item, see summary). |

## 6. docs/testing/SMOOTHNESS_CHECK.md

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/testing/SMOOTHNESS_CHECK.md:3-4 | Whole check "not done"; F165 and F166 unverified | tracked R55 | R55 (F165, F166, docs/testing/SMOOTHNESS_CHECK.md); PHONE_PASS S62 fills this table. |
| docs/testing/SMOOTHNESS_CHECK.md:41-43 | Scenarios 1-4: camera open and close five times each | phone | PHONE_PASS S21 (camera open/close), R55, R60. |
| docs/testing/SMOOTHNESS_CHECK.md:44 | Scenario 5: hint pill flicker | phone | S24; R61 (F331 added a 300 ms release; device check owed), R64. |
| docs/testing/SMOOTHNESS_CHECK.md:45-46 | Scenarios 6-7: Merge and Compress progress dialogs | phone | S42 (progress card, cancel); R86, R87, R66. |
| docs/testing/SMOOTHNESS_CHECK.md:47-48 | Scenarios 8-9: Organise 100+ pages, preview open and close | phone | S62; R55 (F166). |
| docs/testing/SMOOTHNESS_CHECK.md:49-50 | Scenarios 10-11: Files 100+ docs; On this phone 500+ files | phone | S62, S32; R55, R67. |
| docs/testing/SMOOTHNESS_CHECK.md:51 | Scenario 12: PDF viewer, 100 pages | phone | S62. |
| docs/testing/SMOOTHNESS_CHECK.md:52 | Scenario 13: Crop editor drag | phone | S62. |

## 7. docs/testing/SCAN_QUALITY_TEST_PLAN.md (gates, none ticked; "do not mark passed until measured")

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:5-17 | Device matrix (low/mid, mainstream, flagship, tablet) | owner | One phone owned; other makers via Play pre-launch report and closed test (RELEASE_PLAN Phase 3); R98, R2. |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:19-36 | Private corpus of 100+ captures across 13 kinds | owner | Same as ROADMAP:39-40; R81, R97; PHONE_PASS S20 (40 pages). |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:38-55 | Edge detection metrics and targets (>= 95% detection, median corner error <= 1.5%, < 2% false auto-captures) | phone | S20, S22, S92; R81, R56, R106. Needs the labelled corpus above. |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:57-66 | Auto-capture behaviour, 20 attempts per device | phone | S24, S25; R81, R60. |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:68-80 | Final image quality across seven filters | phone | S28; R64. |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:82-96 | OCR accuracy: CER or WER by script, rotate/crop re-recognition, searchable copy | phone | S28 (OCR on printed and handwritten page); no R row measures WER; folded into the NEW "release metrics" row (ROADMAP:41-42). |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:98-111 | Performance gates (preview <= 1.5 s, p95 <= 100 ms, crop <= 1.5 s, OCR <= 2.5 s, export <= 10 s, no ANR in a 100-page stress) | phone | S05, S21, S24, S62-S64 use the coordinator's thresholds (PHONE_PASS section 1a); R110, R101, R55. |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:113-130 | Memory and stability run (100 pages, filters, OCR all, export, background, rotate) | phone | S63, S64, S65; R110, R101. |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:132-139 | Accessibility and editor precision (handles at large font, loupe, TalkBack, contrast, 200% font) | NEW | Same gap as ROADMAP:76 (no PHONE_PASS step). |
| docs/testing/SCAN_QUALITY_TEST_PLAN.md:141-153 | Regression record kept per release | NEW | Same as ROADMAP:41-42. |

## 8. docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md (nothing run; closes R7, R19, R24, R25, R36)

| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:3-4 | Whole plan "not run yet" (needs the `artemis` tool and a device) | tracked R7 | R7 and R19, R24, R25, R36 are all open. PHONE_PASS.md does not mention Artemis, so the two runbooks overlap without a link. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:33 | Prompt 1: launch, Welcome | phone | S10, S11; R24, R70. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:34 | Prompt 2: Home | phone | S30; R60. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:35 | Prompt 3: Camera modes, flash, landscape | phone | S21, S25; R60, R52. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:36 | Prompt 4: Review panels, blur and glare flags | phone | S27; R25. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:37 | Prompt 5: Scan saved sheet, receipt total, business card | phone | S26; R36. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:38 | Prompt 6: Files | phone | S32; R67, R91. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:39 | Prompt 7: Document editors, rotate inside each | phone | S65, S27; R88. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:40 | Prompt 8: PDF viewer | phone | S62 (viewer), S34. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:41 | Prompt 9: Tools, short Protect password refused | phone | S40-S42, S47; R80. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:42 | Prompt 10: Form fill | phone | S40; R80. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:43 | Prompt 11: QR (URL, Wi-Fi, UPI) | phone | S25; R44. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:44 | Prompt 12: Recycle bin, Kept scans | phone | S29, S31; R43. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:45 | Prompt 13: Settings, themes, languages | phone | S33; R19, R85. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:46 | Prompt 14: App lock | phone | S11, S66; R44. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:47 | Prompt 15: Backup, short password refused, restore | phone | S66; R44, R7. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:48 | Prompt 16: Accessibility, largest font and display size | NEW | Same gap as ROADMAP:76. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:49 | Prompt 17: Hindi and Tamil, leftover English | phone | S33, S10; R19, R52. |
| docs/archive/ARTEMIS_SCREEN_TEST_PLAN.md:50 | Prompt 18: Stress, 10 pages quickly | phone | S63, S65; R110. |

## 9. PENDING_TASKS and ML_PENDING coverage by R row or REMAINING_WORK item

| File item | Covered by | Covered? |
|---|---|---|
| PENDING_TASKS section 0 (R105) | R105 (Fixed) | stale, not open |
| 1.1 upload key | REMAINING_WORK 1.7 | yes |
| 1.2 privacy policy | R103 (P0) | yes |
| 1.3 bundle | R103, REMAINING_WORK 1.3 | yes |
| 1.4 phone pass | R7, PHONE_PASS | yes |
| 1.5 Play Console | R103, R90, REMAINING_WORK 1.3 | yes |
| 2.1 to 2.7 | R60, R64, R81, R88; R80, R82, R86; R71, R73; R96, R104; R91, R69; R2; R44, R7 | yes |
| 3: R92, R95, R59, R50, R93 | same-named R rows | yes |
| 3: native-speaker read | R19, R52, R53 say done 2026-11-21; REMAINING_WORK 1.6 "COMPLETED" | contradiction, owner to confirm |
| 4: wip-patches | Parked list only; no R row (REMAINING_WORK has no mention) | partly (board only) |
| 4: TOOLS_IMPROVEMENTS items | Parked list only | partly (board only) |
| 4: undo across sessions | REMAINING_WORK 1.8, Parked | yes |
| 4: more languages | REMAINING_WORK:219, Parked | yes |
| 4: emulator UI tests, goldens | R7 | yes |
| ML Owner 1 to 4 | R97 | yes |
| ML next session: kit review | none | NOT COVERED |
| ML next session: `--draw`, `--split` by EXIF, URL-decode | none | NOT COVERED |
| ML next session: fix `docs/ml/ML_DETECTION_PLAN.md` privacy wording | none | NOT COVERED |
| ML known gaps (edge-cut pages, int8 drift) | none | NOT COVERED |
| ML Phase 2 (LiteRT, NeuralPageFinder) | R97, R106 | yes |

## Part C: older reports
| Source file:line | Item | Status | Evidence / notes |
|---|---|---|---|
| docs/reviews/TRANSLATION_REVIEW.md:26-40 | Native speaker to decide tone/idiom: greetings (ml, kn), exposure (ta), widget_import wording, What's new literal copy, Hindi "kripaya", string length | tracked R19 | R19 says strings_themes_tips.xml was reviewed 2026-11-21; machine-written F310-F312 strings (strings_tools_advanced.xml) and T-series new strings still await a native read. The older tone points are not named in R19 but fall under the same native-speaker review; no R row lists them individually |
| docs/reviews/TRANSLATION_REVIEW.md:41 | Length: `settings_review_mode_subtitle`, `doc_share_pdf_will_shrink`, `scan_quality_blurry` may wrap to 3 lines at 360 dp, large font | phone | PHONE_PASS.md has large-font passes; REVIEW_REPORT F89 shows 2.0 font scale on device for Settings (RAN-PASS) |
| docs/reviews/TRANSLATION_REVIEW.md:42 | Document tab labels truncating in Hindi, Tamil, Telugu (R41 leftover) | done F89 (Tamil) / phone (hi, te) | docs/reviews/REVIEW_REPORT.md F89: Tamil tabs fit on device with `FitText`. Hindi and Telugu not stated as device-checked; covered by the phone pass |
| docs/reviews/TRANSLATION_REVIEW.md:44-48 | "How to run the next pass" for strings added later | tracked R19 | Process note; the unreviewed later strings are R19 |
| docs/archive/FULL_AUDIT_REPORT.md:109-110 (sec 4.2) | Play Console foreground-service declaration (`dataSync`) with demo video | tracked R103 | R103 (2): no record the FOREGROUND_SERVICE_DATA_SYNC declaration was filed. Owner action |
| docs/archive/FULL_AUDIT_REPORT.md (sec 4.3, 6.2) | Data Safety form: disclose ML Kit diagnostics per docs/release/PLAY_STORE_CHECKLIST.md | owner | Play Console task; R103 item (3) covers account/store items; docs/release/RELEASE_PLAN.md lists Play Console as Owner |
| docs/archive/FULL_AUDIT_REPORT.md (sec 6.3) | Release signing keystore via -Pscanpro.keystore | owner | docs/release/RELEASE_PLAN.md: Owner owns signing key |
| docs/archive/FULL_AUDIT_REPORT.md (sec 6.4) | Physical device passes: Android 17, tablet rotation, hardware camera | phone | PHONE_PASS.md S67 (Android 17 and a tablet, closes R2); R7 covers "nothing verified on a device" |
| docs/archive/FULL_AUDIT_REPORT.md:1-12 | Verdict "Production Ready", 444 tests | n/a (stale) | Superseded: current gate 1,622 tests; R103 is a P0 Play blocker. Not an open item but the verdict is out of date |
| docs/reviews/REVIEW_REPORT.md:1.3 | Physical tablet NOT-RUN | phone | PHONE_PASS.md S67 |
| docs/reviews/REVIEW_REPORT.md:1.3 | Android 17 emulator NOT-RUN | phone | PHONE_PASS.md S67; R2 |
| docs/reviews/REVIEW_REPORT.md:1.3 | Book double-page auto-split only PARTIAL | phone | R7/R64 device checks; no separate row. Curved-book de-warping is not implemented (see benchmark rows) |
| docs/reviews/REVIEW_REPORT.md:60 (finding R43, P2) | Images to PDF: single PhotoPicker URI may not open the order dialog | NEW | P3 | Images to PDF | `feature/tools/PdfToolsScreen.kt`, `ImagesToPdfEditor.kt` | Report's cause (GetMultipleContents with a single pick) not re-verified; F90 changed the dialog but not the picker. Recommend a Robolectric or phone check that one picked photo opens the editor. Note the report's "R43" is not the current R43 (data recovery) |
| docs/reviews/REVIEW_REPORT.md:61 (finding R44, P3) | Settings storage card shows 43 MB for 2 PDFs because of staging cache | NEW | P3 | Settings / storage | `PdfToolsViewModel.kt` ~894 (cleanup), `ImagesToPdfEditor.kt:158` | The Images to PDF staging dirs (`img2pdf_order_*`) are now deleted in a `finally` (done), but the storage card still has not been checked for cache bloat from abandoned dialogs. Recommend a stale-staging sweep at start-up (24 h) and a phone check of the card. Old R44 id differs from current R44 (QR/Sign) |
| docs/reviews/REVIEW_REPORT.md:62 (finding R45) | Tip card "Next tip" touches right edge at font 1.3, 360 dp | done F93 | F93: `HomeTips.kt` Row replaced by `FlowRow`. Not device-rechecked (phone pass) |
| docs/reviews/REVIEW_REPORT.md:63 (finding R46, P2) | Disabled Move earlier/later on 1-page doc gives no explanation to screen readers | NEW | P3 | Accessibility | `feature/document/DocumentScreen.kt` (`MoveButton` ~l.1782) | F94 raised the target to 48 dp, but the button is still plain `enabled = false` with no state description. Recommend `stateDescription` ("only one page") or hide the buttons when pages <= 1 |
| docs/reviews/REVIEW_REPORT.md:5 row 1 | Auto-capture countdown / haptic ring | NEW | P3 | Scan flow | `scanner/CameraScannerScreen.kt` | Auto-capture exists (~l.560); no stability ring or shutter haptic found (haptics only in bottom bar, library, review). Feature suggestion; recommend after launch |
| docs/reviews/REVIEW_REPORT.md:5 row 2 | Drag-to-reorder in Images to PDF | done | `ImagesToPdfEditor.kt:518` uses `ReorderablePageGrid` (`PageGrid.kt`, long-press drag) |
| docs/reviews/REVIEW_REPORT.md:5 row 3 | Full-screen zoomable page lightbox | done | `feature/document/PagePreviewDialog.kt` uses `detectTransformGestures` |
| docs/reviews/REVIEW_REPORT.md:5 row 4 | Home quick filter chips (Favourites, types) | done (partly) | `LibraryScreen.kt`: `favoritesOnly` filter and tag `FilterChip`s exist; "PDFs / ID cards / Receipts" type chips not found. Treat as done enough; remainder is a feature idea, after launch |
| docs/reviews/REVIEW_REPORT.md:5 row 5 / top-10 #2 | Cache eviction worker / prune staging | NEW | P3 | Storage | `PdfToolsViewModel.kt`, `ImagesToPdfEditor.kt:158` | Deleted on finish/cancel, but a killed process leaves `img2pdf_order_*`. See finding R44 row; one recommendation |
| docs/reviews/REVIEW_REPORT.md:5 row 6 / top-10 #4 | Level bubble in camera | done | `CameraScannerScreen.kt` ~l.1275: accelerometer level bubble (`showLevel`) |
| docs/reviews/REVIEW_REPORT.md:5 row 7 | Remember last export format | after launch | No code found (no preference); feature idea, not a defect. Not in the Parked list by name |
| docs/reviews/REVIEW_REPORT.md:5 row 8 / top-10 #8 | Configurable app-lock timeout | after launch | Fixed `LOCK_TIMEOUT_MS = 30_000L` in `MainActivity.kt:611`; no setting. Feature idea; not in the Parked list by name |
| docs/reviews/REVIEW_REPORT.md:6 #1 | Verify PhotoPicker persistence (R43) | NEW | see finding R43 row | |
| docs/reviews/REVIEW_REPORT.md:6 #3 | Accessible explanation for disabled Move/Split on single page | NEW | see finding R46 row | |
| docs/reviews/REVIEW_REPORT.md:6 #5 | Haptic and audio feedback toggle for shutter and edge lock | after launch | No shutter haptic in `scanner/`; feature idea |
| docs/reviews/REVIEW_REPORT.md:6 #6, #7 | Favourites chip; page lightbox | done | See rows above |
| docs/reviews/REVIEW_REPORT.md:6 #9 | ML Kit translate model download shows MB progress and notification | NEW | P3 | Translate | `feature/document/DocumentScreen.kt` ~l.527 | Not verified in code (only a boolean `translating` seen). Recommend checking whether the first-time model download shows progress and works offline-first; policy-wise it is a network download, so also record it in the privacy note |
| docs/reviews/REVIEW_REPORT.md:6 #10 | Roborazzi/Paparazzi landscape screenshot tests in CI | after launch | Not in `build.gradle.kts`/catalog. Robolectric layout tests exist instead (CLAUDE.md pattern); R7 asks for goldens |
| docs/SCANNER_QUALITY_UPGRADE.md:19-25 | Real-hardware checklist (indicators, glare on desk, blur at zoom levels, auto-capture at an angle, rotation/EXIF, portrait/landscape/200% font/TalkBack, no accelerometer) | tracked R25 | R25 (limits unverified on real photos) plus R7/R64. Phone pass S21/S27 cover camera |
| docs/SCANNER_QUALITY_UPGRADE.md:6 | "Run testDebugUnitTest and compileDebugKotlin; ideally camera instrumentation and real-photo golden fixtures" | tracked R7, R25 | Unit tests run in the final gate (1,622 pass); instrumentation and fixtures not done |
| docs/SCANNER_QUALITY_UPGRADE.md:26 | Tune thresholds with labelled images across phones before claiming accuracy | tracked R25 | R25 gives the exact procedure |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (sec 5 "Missing") | Validated shadow/glare calibration | tracked R25 / R56 | R25, R56 |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (sec 5 "Missing") | True dewarping for curved books | after launch | No code or R row; not in the Parked list by name. Recommend adding to the Parked list so it is not forgotten |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (sec 5 "Missing") | Exact OCR word coordinates for searchable PDF overlays | after launch | Same: no R row. Recommend adding to the Parked list |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (sec 5 "Missing") | Complete Android-device test coverage | tracked R7 | R7 |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md:benchmark protocol (Adobe, iLovePDF, ScanPro, 11 scenes, metrics, budgets) | "Not performed yet" | owner | Needs the owner's phone and competitor apps. Partly overlaps R25, R97 (real-photo set) and R101/R110 (measure). Budgets (ready < 1.2 s, P95 < 1.5 s, detect P95 < 40 ms) are unmeasured; R55/R110 record that frames were never measured |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (patch scope) | "Not completed: build, instrumentation, camera frame rate, OCR CER, screenshots, a11y sweep, release signing" | tracked R7, R101, R110 / owner (signing) | Build and unit tests since done in the final gate; the rest is device work |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (gate item 1) | `git apply` this patch on the branch | n/a | Obsolete: the patch's content is in the tree |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (gate item 5) | QR history on Android 7/12/15/17, migration and key-loss warning | tracked R44 | R44 lists QR items for a device |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (gate item 6) | Light/dark screenshots at 320/360/600 dp, RTL, TalkBack | tracked R7 | R7 (and R87/R88 look checks) |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (gate item 7) | Native speakers review new translations | tracked R19 | R19 |
| docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md (sec 1-4) | Competitor comparison, workflow design, scanner strategy | n/a | Design notes, not defects. "Optional GPU paths after profiling" is after launch (compare R97 ML finder parked) |

## Per-report historical verdict

- docs/reviews/TRANSLATION_REVIEW.md: all items done or tracked (R19, phone pass). Safe to mark historical.
- docs/archive/FULL_AUDIT_REPORT.md: all items tracked (R103, R7, S67) or owner actions; its "Production Ready" verdict is stale. Safe to mark historical, with a note that R103 supersedes it.
- docs/reviews/REVIEW_REPORT.md: NOT yet fully covered. Items still needing a row: finding R43 (single PhotoPicker), R44 (cache bloat), R46 (disabled move buttons, screen readers), translate model download progress. Several improvement ideas are feature backlog (after launch). Mark historical only after those NEW rows are added, or after the owner accepts them as dropped. Note its IDs R43-R46 collide with the current AUDIT_FINDINGS.md R43-R46.
- docs/SCANNER_QUALITY_UPGRADE.md: all items tracked (R25, R7, R64). Safe to mark historical.
- docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md: all items tracked (R25, R7, R19, R44, R97) or owner/after launch, but dewarping and OCR word boxes are untracked ideas; add them to the Parked list, then mark historical.
