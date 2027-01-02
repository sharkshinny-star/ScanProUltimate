# ScanAnyTime — Google Play Submission Checklist

**The answers to enter in Play Console are in `docs/playstore-release/LAUNCH_GUIDE.md` section 5.** Where this file differs, that guide is right.

This is the top-level **Play Console submission & product checklist** (identity, privacy, declarations, functional QA, store listing). For the gated release-readiness tracker (Gates A–O and per-commit audit evidence), see [`docs/playstore-release/PLAYSTORE_RELEASE_CHECKLIST.md`](../playstore-release/PLAYSTORE_RELEASE_CHECKLIST.md).

Complete both against Play Console and a real signed release build before publishing.

## 1. Identity and signing

- [x] Replace `com.example.scanpro` with the final reverse-DNS application ID **before** first production upload. Done: `com.scanpro.android` (debug `com.scanpro.android.debug`), F424; the code namespace stays `com.example.scanpro`.
- [ ] Replace the temporary product name/branding where desired; do not use CamScanner trademarks, screenshots, icons, or copied store text.
- [ ] Create and protect the upload keystore (`bash scripts/setup-upload-key.sh` on your own computer, F220). Prefer Play App Signing for the production signing key.
- [ ] Set production `versionCode` / `versionName` and keep them monotonically increasing.
- [ ] Build an Android App Bundle (`.aab`) from the release variant.
- [ ] Verify R8/minification release build on physical devices.

## 2. SDK and device compatibility

- [ ] Install the Android SDK/API level required by `compileSdk` in `app/build.gradle.kts`.
- [ ] Verify the current Play target-API requirement again immediately before release. The project targets API 37 (`targetSdk = 37`, `compileSdk = 37`), above the API 36 minimum for new apps (checked in the build file 2026-11-19; not run on an Android 17 device, R2).
- [ ] Test minimum supported Android version (minSdk 24).
- [ ] Test Android 12, 13, 14, 15, and 16/API 36 where devices/emulators are available.
- [ ] Test at least one low/mid-range physical phone with 4–6 GB RAM and one recent flagship.
- [ ] Test tablets/foldables and both portrait/landscape where supported.

## 3. Permissions and privacy

Current intended permissions are deliberately narrow. Re-check the merged release manifest.

- [ ] Camera permission is asked for on the first-run permission page, which asks for nothing else (`firstRunPermissions()` in `ui/PermissionsIntroScreen.kt`); after "Not now" the camera screen explains and asks itself the first time it opens. Notifications are asked for once, after the first "Scan saved" sheet closes, on Android 13 and later (`ui/NotificationsAsk.kt`); location only when "Use my current location" is tapped in Create QR code. Nothing asks for access to all files in the Play build (`-Pscanpro.allFilesAccess=false`). Still to confirm on a phone (fresh install, then S21).
- [x] `MANAGE_EXTERNAL_STORAGE` stripped for Play (F225, F294): `gradle.properties` now defaults `scanpro.allFilesAccess=false`, merging `src/noAllFilesAccess/AndroidManifest.xml` so the Play bundle does not declare it. Full list in the merged release manifest built on 2026-12-24: from the app, `CAMERA`, `INTERNET`, `USE_BIOMETRIC`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS` and `READ_EXTERNAL_STORAGE` (maxSdkVersion 29); added by libraries, `USE_FINGERPRINT`, `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED` and the app's own `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- [ ] `docs/privacy-policy/index.html` completed: version 2.6, effective 1 January 2027, developer `SharkShinny`, contact `sharkshinny@gmail.com`. Three `[OWNER TO CONFIRM]` gaps are left for the owner: the publisher's legal name (and postal address, if shown) at the top, the legal name and postal address in the introduction, and the Grievance Officer or data protection contact near the end. It matches `scanpro.allFilesAccess=false` (`The Google Play version does not ask for access to all your files`).
- [ ] Gallery import uses Android Photo Picker/SAF instead of broad storage access.
- [ ] File sharing uses `FileProvider`/content URIs with temporary grants.
- [ ] App-private documents are not silently uploaded.
- [x] Translation model downloads and Google document-scanner fallback behaviour are accurately disclosed in the privacy policy (checked 2026-12-03, F322: `docs/privacy-policy/index.html` sections 4 and 5).
- [ ] **Foreground service declaration (Play Console > App content), R103.** The app targets API 37 and declares `FOREGROUND_SERVICE_DATA_SYNC` (`OperationForegroundService` and WorkManager's `SystemForegroundService`). Use the answers in `docs/playstore-release/LAUNCH_GUIDE.md` section 5, "Foreground service (data sync)"; they are the only text to paste. Attach a short video showing a long export continuing with the notice after switching apps. Google may question OCR runs under *Data sync*; if it does, answer with the import/export tasks.
- [x] Data Safety form submitted by the owner 2026-11-08 (F88); re-check when SDKs change (note the bundled page finder, `scanpro_page_net_v3.tflite`, runs strictly on-device through LiteRT, zero telemetry, and is switched off). Matches the exact production build and any analytics/crash SDKs you add later.
- [x] Data Safety form (submitted) covers ML Kit's API usage; the privacy policy must say the same once hosted. Covers ML Kit's API usage and performance metrics (see `AUDIT_FINDINGS.md` R13; check Google's current ML Kit data disclosure).
- [ ] **Hosted and verified from the cloud on 2026-12-04 (R103): HTTP 200, byte-identical to the repo copy at `0a4db48`; still to do: open it on-device from Settings, and re-upload after any change to the file.** Earlier: the URL returned HTTP 404 on 2026-12-03. Host the final `docs/privacy-policy/index.html` at `https://sharkshinny-star.github.io/scanpro-privacy/` (create public repo `scanpro-privacy` with GitHub Pages enabled) and verify `BuildConfig.PRIVACY_POLICY_URL` opens it on-device from Settings.
- [ ] Review encrypted `.scanpro` backup behaviour and warn users that losing the password means losing access to that backup.

### Data safety form: draft answers (2026-11-08, from Google's ML Kit data-disclosure page; re-check that page on the day)

ScanAnyTime itself sends nothing: no analytics, accounts or crash upload (crash reports stay on the phone; the issue report
is an email the user sends). What leaves the device comes from Google's SDKs in the build: ML Kit text recognition
(Latin, Devanagari, Chinese, Japanese, Korean), barcode scanning, language ID and translation (`com.google.mlkit:*`),
and the Play services document scanner and text recognition fallbacks (`com.google.android.gms:play-services-mlkit-*`).
Google says these collect, over HTTPS, for "diagnostics and usage analytics", and do not pass it to third parties:
device information (maker, model, OS version and build, ML hardware accelerators), application information (package
name, version), per-installation identifiers, performance metrics (latency), API configuration (image format and
resolution), input and output sizes, feature version, event type, error codes, and for translation the configured
source and destination languages. Play treats an SDK's collection as the app's.

| Form question | Answer | Why |
|---|---|---|
| Does the app collect or share any required data types? | Yes | ML Kit's collection above. |
| Is all collected data encrypted in transit? | Yes | Google states HTTPS. |
| Do you provide a way for users to request deletion? | No | ML Kit offers none; the app keeps no account or server data. |
| **App info and performance › Diagnostics** | Collected and shared (with Google, through ML Kit); required (cannot be turned off); purpose: Analytics | Performance metrics, event types, error codes, API configuration. |
| **App info and performance › Other app performance data** | Collected and shared (with Google, through ML Kit); same | Input/output sizes, feature version. |
| **Device or other IDs** | Collected and shared (with Google, through ML Kit); required; purpose: Analytics | Per-installation identifiers ML Kit lists. |
| **App activity › Other user-generated content** or **Personal info** | Not collected | Scans, text and photos are processed on the device and never sent. The translation request carries only the chosen language pair, not the text. |
| Photos and videos | Not collected | Processed on the device only. |
| Files and docs | Not collected | Same. |
| Location | Not collected | Asked for only when "Use my current location" is tapped (Create QR code, since 2026-12-22); used on the phone, never sent; kept only in the encrypted QR history on the phone if the user shares, saves or copies the code. |
| Contacts, Messages, Audio, Health, Financial | Not collected | Not requested. A business card's "Add to contacts" opens the Contacts app with prefilled fields; nothing is read. |

Decided 2026-12-11 (owner delegated the choice; the policy now says so): tick "shared" as well as "collected" for the three ML Kit rows above, and set Play Console > App content > Target audience to 18 and over; check both against Google's current Play guidance for its SDKs before submitting (not verified from here). Original question: (1) whether to tick "shared" as well as "collected", since Play's sharing rules treat a transfer
to an SDK provider as sharing unless the provider acts as your service provider; Google's own Play guidance for its SDKs
is the reference. (2) Add the same list to the privacy policy (`docs/release/PRIVACY_POLICY_TEMPLATE.md` already has the ML Kit
paragraph; keep the two consistent). (3) The `INTERNET` permission exists so Google's components can download ML Kit models, the document-scanner component and
translation language packs, for ML Kit's diagnostics, and for Google Play's in-app rating card and translation-module
delivery (not translation alone); say so if the form asks.

**Consistency with policy version 2.0 (F559, 2026-12-11), all from code:** Play build has no `MANAGE_EXTERNAL_STORAGE`
(`scanpro.allFilesAccess=false`); no ads, accounts, analytics or crash upload; cloud backup and Android 12+ cloud transfer
are excluded (`backup_rules.xml`, `data_extraction_rules.xml`); device-to-device transfer allowed except `scan_history.json`,
`pro_scanner_session/`, `edit_journal/`; `usesCleartextTraffic=false`. Extra form answers: "Account creation": none, so no account-deletion URL is needed; "Independent security review": No;
"Committed to Play Families policy": No, unless the owner declares a child audience (OWNER TO CONFIRM). Biometric data:
the app receives only a pass/fail from Android's BiometricPrompt and stores none, so "not collected".

### Health apps declaration (2026-11-19, F232)

The answer and its source are in `docs/playstore-release/PLAYSTORE_DECLARATIONS.md` section 8: "My app doesn't provide
any health features" (owner confirms). It rests on the drink-water reminder staying a plain reminder: a timed
notification with "I drank" and "Skip" buttons that both only dismiss it. Nothing is logged, no intake, goal or history
is kept, and Health Connect is not used. Do not add logging of the answers, daily totals or goals without revisiting
that answer: it would make the feature a hydration tracker, which Google's Nutrition and weight management category
("tools for tracking dietary intake") covers. Keep health claims out of the notice text and the store listing.

## 4. Scanner quality acceptance

- [ ] A4/Letter pages: straight-on, 15°, 30°, and strong perspective angles.
- [ ] Receipts: narrow, long, curled, faded thermal paper.
- [ ] Handwritten notes and lined notebooks.
- [ ] Whiteboard mode under reflections.
- [ ] ID front/back export using synthetic/test identification only.
- [ ] Book-spread splitting using non-copyright-sensitive test pages.
- [ ] Dark desk, light desk, patterned background, and low-contrast document edges.
- [ ] Hard shadows, uneven lighting, glare, and low-light capture.
- [ ] Motion blur and intentionally out-of-focus frames.
- [ ] 1, 10, 50, and 100-page sessions for memory pressure and crash behaviour.
- [ ] Manual crop remains usable when automatic edge confidence is weak.
- [ ] Auto-capture does not repeatedly fire while the page is moving.

See `docs/testing/SCAN_QUALITY_TEST_PLAN.md` for measurable acceptance criteria.

## 5. OCR, search, and intelligence

- [ ] Latin OCR tested on printed and mixed-case text.
- [ ] Devanagari, Chinese, Japanese, and Korean OCR tested on supported samples.
- [ ] OCR script switching and re-indexing works after edits.
- [ ] Search returns filename, tag/folder, and OCR-text matches as intended.
- [ ] Correct OCR text manually, save it, then confirm search uses the correction.
- [ ] Searchable PDF text is selectable/searchable in at least two external PDF viewers.
- [ ] Offline document insights never invent facts outside recognised OCR text.
- [ ] Translation clearly communicates that a model may need downloading and results may contain errors.

## 6. PDF/document workflows

- [ ] PDF/JPEG/TXT export.
- [ ] A4, Letter, and automatic page sizing.
- [ ] High/Balanced/Small compression presets.
- [ ] Merge, split/extract, reorder, duplicate, rotate, and delete pages.
- [ ] Watermark, text/highlight/redaction overlays, and signatures.
- [ ] Password-protected PDF opens with the correct password and fails with an incorrect one.
- [ ] Existing PDF import handles valid files and rejects malformed/unsupported input gracefully.
- [ ] Android print flow works with an installed print service or Save to PDF.
- [ ] SAF "Save a copy" survives app restarts and permission boundaries.
- [ ] Long-image and ID-copy exports have sane dimensions/file size.

## 7. Library lifecycle and resilience

- [ ] Create/rename folders; move documents between folders.
- [ ] Favourites, tags, sorting, grid/list, multi-select, bulk share/delete.
- [ ] Trash restore, permanent delete, empty trash, and 30-day cleanup.
- [ ] Kill/relaunch during OCR/export and confirm documents remain consistent.
- [ ] Simulate low storage; fail safely without corrupting the original scan.
- [ ] Import malicious/oversized/corrupt inputs and verify validation/errors.
- [ ] Confirm originals remain intact after repeated crop/filter/rotation changes.

## 8. Security

- [ ] Biometric lock tested with success, cancel, lockout, and unavailable biometrics.
- [ ] Confirm app-private files are not exported with world-readable paths.
- [ ] Verify Android backup configuration matches the intended threat model.
- [ ] Run static dependency/license/security review on every release.
- [ ] Do not put backend/API secrets, service-account keys, or private endpoints in the APK.
- [ ] If cloud sync/AI is later added, use authenticated HTTPS backend calls, explicit consent, server-side secret storage, deletion controls, and clear retention rules.

## 9. Performance/accessibility

- [ ] Measure cold start, camera start, capture-to-editor latency, PDF export time, and OCR time on representative devices.
- [ ] Profile CPU, memory, GPU, thermals, and battery during a 50+ page session.
- [ ] Inspect for bitmap/native-Mat leaks and OutOfMemory crashes.
- [ ] 60 Hz interaction remains smooth; verify 90/120 Hz devices where available.
- [ ] TalkBack traversal and labels make core actions understandable.
- [ ] Test font scales 1.0, 1.3, 1.5, and 2.0; no clipped critical controls.
- [ ] Verify touch targets, colour contrast, dark theme, and dynamic colour.

## 10. Automated/release checks

- [ ] `./gradlew test`
- [ ] `./gradlew lint`
- [ ] `./gradlew assembleDebug`
- [ ] `./gradlew connectedAndroidTest` on an emulator/device matrix.
- [ ] `./gradlew bundleRelease`
- [ ] Inspect release AAB/APK with APK Analyser for size, permissions, native ABIs, and unexpected SDKs.
- [ ] Run Play Console pre-launch report and address crashes/ANRs/accessibility findings.
- [ ] Review Play Integrity/abuse controls only if future server-backed paid features require them.

## 11. Store listing

- [ ] Original icon, screenshots, feature graphic, title, short description, and full description.
- [ ] Screenshots are produced from the actual shipping app, not CamScanner or mock competitor UI.
- [ ] Avoid claims such as "100% accurate OCR", "unbreakable encryption", or "better than every scanner" unless independently substantiated.
- [ ] Declare ads/subscriptions accurately. This source tree currently contains no ad SDK or Play Billing implementation.
- [ ] Provide support/contact URL and account-deletion flow only if you later introduce accounts.

## 12. Current limitation before store submission

No release signing keystore is stored in the repo (per security policy), and the F292–F294 builds have not yet been
smoke-tested on a physical device (`R95` item 7; `R94` was closed in F291 without a phone check, and the LGPL question once in `R92` was settled by F417). Before a production upload the owner
still needs to: run `bash scripts/setup-upload-key.sh` and build a signed `:app:bundleRelease`, smoke-test the release build
on a phone (including the security/TalkBack checks `R95`; LiteRT GPU is gone, F413, so no GPU/CPU check), confirm `https://sharkshinny-star.github.io/scanpro-privacy/`
is live, resolve `R92` (device checks of File info; the `jaudiotagger` LGPL item is gone, F417 / R187), record the `dataSync` foreground service video +
one camera screenshot, and complete Play Console submission forms/testing.
