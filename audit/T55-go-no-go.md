# T55: independent go/no-go review of `f0bb700..074849f`

**Verdict: GO WITH CONDITIONS.** No BLOCKER found. Four MAJOR findings: two are text-only (T55-03, T55-04) and are best
fixed before the upload because they cost no risk; two are code (T55-01, T55-02) and must be fixed before the staged
rollout passes 10%.

Date: 2026-12-04. Reviewed by reading the diff (244 files) and the code around it, plus one desktop measurement
(T55-01) and one calculation (T55-06). The final gate on `074849f` (1,704 tests, lint, `bundleRelease`, R8, 16 KB) was
not repeated. No app code was changed. Nothing here was checked on a phone.

## Findings

| ID | Severity | Where | Scenario | Why it is a release risk |
|----|----------|-------|----------|--------------------------|
| T55-01 | MAJOR | `imaging/AutoEnhance.kt:206-226` (`smoothFlatAreas`), reached from `enhancePage` l.116 on every saved page with Enhance on (the default, `Models.kt:191`, `SettingsStore.kt:94`) | A page photographed in a dim room (noise above `NOISE_LIMIT`) is saved. The blend is done on whole-page copies: `smooth` (8-bit), `big3` (8-bit) and three 16-bit 3-channel copies `a`, `b`, `w`, all alive together. **Measured** with the app's unchanged `AutoEnhance.kt` on desktop OpenCV: a 4600 × 3450 page (the HD render limit, `ImageProcessor.renderLimit`) peaks **about 400 MB above the page itself**; a 3400 × 2550 page (standard) about **230 MB**. A clean page needs 64 MB and 44 MB. | Native memory, on top of the decoded bitmap and the Java heap, in the save worker. On 2 to 3 GB phones and in 32-bit processes (`armeabi-v7a` is shipped) this is where the low-memory killer or an OpenCV allocation failure is likely. `ImportScanWorker.kt:91-96` retries twice and then keeps the photos under "Unsaved scans", so no data is lost, but the scan cannot be saved and nothing tells the user that turning Enhance off would help. Dim rooms are an ordinary case. Fix idea: blend in horizontal strips (or 8-bit `addWeighted`/masked copy), which bounds the extra memory to a few MB. Not verified on a phone. |
| T55-02 | MAJOR | `AppViewModel.kt:223-229` (`beginProgressNotice`), `core/operations/OperationRunner.kt:138,233-245` (one mutex for all operations), `scanner/CompatScanner.kt:76-97` (no time limit), `MainActivity.kt:553-571` | Scanner engine set to Google ML Kit, scanner component not yet on the phone (it is not in `com.google.mlkit.vision.DEPENDENCIES`, so the first use always downloads), phone offline or on a network Play services waits for. `installModules` reports pending/paused indefinitely; the flow maps that to `DOWNLOADING` and waits. The notice is an ordinary queued operation that holds the operations mutex until the download ends or the user presses Stop. | While it waits, every queued operation waits behind it: document edits, Undo, gallery imports, and the save of a scan taken with ScanPro Native Camera (`ImportScanWorker` → `operations.perform`, same mutex). The message itself sends the user to the Native Camera, whose scan then sits unsaved until Stop is pressed. An offline-first app must not block saving on a download. Fix idea: show the notice with `keepAlive` (no mutex) and end the wait after a time limit. Whether Play services really stays pending when offline needs a phone; the queue blocking does not (it follows from the code). |
| T55-03 | MAJOR (text only) | `res/values/strings_library.xml:247,249` and the five translations | The Privacy dialog says "ScanPro needs no account and **sends nothing to a server**" and that translation language packs "are **the one thing that uses the network**". The footer two lines above it (changed in this diff, l.245) and the privacy policy §4 and §5 say Google's ML Kit sends diagnostics and that Play services downloads recognition models; this diff adds an explicit download of the scanner component (`ModuleInstall`). | The in-app privacy statement contradicts the published policy and the Data safety form on the same screen. Google Play's user-data policy requires in-app disclosures to be accurate, and this is the sentence a reviewer or a user would quote. A string change, no logic. |
| T55-04 | MAJOR (docs only) | `docs/privacy-policy/index.html` §9 ("7 days unless you change it to 14 or 30") against `data/SettingsStore.kt:353` (`DEFAULT_TRASH_RETENTION_DAYS = 30`, changed in this diff, E03) | A new user deletes a document; the policy says it is removed for good after 7 days, the app keeps it 30. | The policy misstates how long deleted documents are kept. No build needed: correct the page (and its effective date) before the upload. |
| T55-05 | MINOR | `AppViewModel.kt:254` (`importImages`, also share-in and widget import via `MainActivity.kt:108,464,482,492`), `data/DocumentImporter.kt:313`, `data/PageOrganiser.kt:229` (replace page), `data/PageEditor.kt:105` (reset page) | Settings › Scanning › "Enhance photos automatically" is **off**. Pages from the gallery, from Share, a replaced page and a reset page still get `PageAdjustments.DEFAULT`, whose `enhance` is `true`. They start on Original, so nothing shows; when the user later picks Colour, Grey or Black and white, the page is enhanced too. Only camera pages and ML Kit pages read the setting. Reset page also turns Enhance on for a page saved before this release (stored as off, `JsonCodec.kt:91`). | The result differs from what the user chose in Settings. The Document screen shows the switch as On, so it is visible and reversible; hence MINOR. |
| T55-06 | MINOR | `imaging/PdfExporter.kt:248-250`, `imaging/ImageProcessor.kt:516-521` (`longestSideAllowed`, C02) | Images to PDF with an ordinary 4:3 photo. The pixel budget (1.5 × cap²) applies to every shape, not only tall or wide pictures as the comment says. Calculated from the function: a 4000 × 3000 photo at Small (1400) is now 1979 × 1484 instead of 1400 × 1050, at Balanced 3959 × 2969 instead of 2800 × 2100; a 50 MP photo at High is 4808 × 3606 instead of 3400 × 2550. | Twice the pixels per picture: "Small" PDFs are about twice as large as before and the decode needs up to twice the memory (about 69 MB per bitmap at High). Not a crash by itself. Limit the budget to pictures whose aspect is beyond, say, 2:1. |
| T55-07 | MINOR | `feature/tools/CropRedactDialogs.kt:269`, `imaging/PdfCropRedactTools.kt:677-692,929-951` | Redact by search now defaults to "Whole words only". Typing part of a number or name ("1234" inside "12345678", "Ann" in "Anne") no longer blacks it out, and the fail-closed check of the written file (`verifyRedacted`) uses the same rule, so it no longer refuses a file that still holds the typed text inside a longer word. | Under-redaction is the dangerous direction for this tool. The switch, the match count and the page preview are on screen, so the user can see it; consider saying "0 whole-word matches, N inside longer words" when that is the case. |
| T55-08 | MINOR (older code, not changed in this diff) | `MainActivity.kt:89-101` | Pages returned by the ML Kit scanner go straight to `viewModel.importScan`; every other outside import goes through `submitExternalImport` so that nothing is added while the app lock is on (F293, comment at l.106). | The import runs while the lock screen may be showing after the return from Google's scanner. The user started the scan, so the exposure is small; noted for consistency. |
| T55-09 | MINOR, suspected | `core/ui/FilterStrip.kt:204-218`, `scanner/ScanReviewScreen.kt:264,307` | The preview cache key is (page, `rotationTick`, outline, adjustments). `rotationTick` starts at 0 each time the review opens, and a rotation is written into the file's EXIF. A page whose outline is the full frame (unchanged by a quarter turn), rotated, review closed and reopened, can get the filter-strip thumbnails made before the turn. | Wrong thumbnails only; the saved page is right. Not proven by a test. |
| T55-10 | MINOR, suspected | `feature/tools/BookmarksEditorViewModel.kt` (`spillFile`, `writeSpill`) | Outlines over 32,000 characters are saved to one fixed file, `cache/bookmarks-edit/outline.bin`, written asynchronously after its path is put in the saved state. If the process dies before the write ends and a file from an earlier killed session is still there, the restore reads the other PDF's outline as this one's edits. | Very narrow (large outline, two process deaths). A name per PDF would close it. |
| T55-11 | MINOR | `AndroidManifest.xml:10-12` (comment: INTERNET "only for ML Kit Translate"), policy §5 | The policy lists Play services downloading "text-recognition and barcode models" but not the document-scanner component this diff now requests explicitly. | Wording only; the "In short" paragraph covers it loosely. Tidy with T55-04. |
| T55-12 | MINOR | `MainActivity.kt:541` (`compatibilityFlow by lazy`, per activity) | The activity is recreated while the component downloads (font or display size change, "Don't keep activities"). The new flow does not know a download is running: a second tap starts a second request and a second queued notice. The old listener still holds the old activity until it ends. | Untidy, not harmful; made worse by T55-02. |

## Checked and found sound (by reading)

- Pages saved before this release decode with Enhance off (`JsonCodec.kt:78-91`), so existing libraries keep their look;
  backups restore through the same decoder. Review saved state from before the switch is still read (`decodeReviewAdjustments`).
- Original never gets auto-enhance (`MatFilters.kt:50`, `ImageProcessor.eachLook`), and ML Kit pages are stored as the
  raw source with the look as an instruction, so Original and Undo bring the delivered picture back.
- "All files access" is removed from the upload bundle and the build refuses to make one without saying which it is
  (`app/build.gradle.kts:328-366`); the policy's statement about it matches.
- No Play services: Scan goes to the Native Camera and the ML Kit entry points are hidden (`CompatScanner.kt`,
  `CameraScannerScreen.kt` `showCompatScanner`); every ML Kit call is wrapped, so a failure is a message.
- The foreground service handles `onTimeout` (Android 15 data-sync limit) and start refusals; manifest components,
  FileProvider and backup rules are unchanged in this range.
- Bouncy Castle: all three artefacts constrained to 1.87 together; PDF password protection uses the platform ciphers.
- The embedded-JPEG metadata stripper copies picture data byte for byte and stops at the first scan segment.
- Batch tools: a full phone now skips the remaining files instead of throwing; outputs already written are kept and listed.

## What I could not check (needs a phone or a store account)

- Any real memory limit: T55-01 was measured on desktop OpenCV (x86-64, glibc). The sizes of the copies are the same on
  Android; when the system kills or refuses is device-dependent. Try a dim, noisy HD capture on a 2 to 3 GB phone and on
  a 32-bit one.
- How `ModuleInstall` behaves offline, on metered data and on a phone with outdated Play services (T55-02), and the
  whole ML Kit scanner path on a real device, including the return after the app's process was killed.
- Huawei and other phones without Play services; CameraX behaviour on any OEM; Android 7 to 16 differences.
- Frames, jank, ANRs and cold start: nothing can be measured in the cloud (AGENTS.md); no smoothness claim is made.
- TalkBack, layout on small or folded screens, the new Enhance row and end-fade on a device.
- The Data safety form and the store listing as entered in Play Console, and the live privacy page (only
  `docs/privacy-policy/index.html` in the repository was read).
- R8 behaviour at run time for the ML Kit and Bouncy Castle paths (the gate built the bundle; nobody ran it).
- The five translations of the changed strings (only English was read).

## Evidence for T55-01

A throwaway program (kept outside the repository) compiled `AutoEnhance.kt` and `MatFilters.kt` unchanged against
`org.openpnp:opencv:4.9.0-0`, as `scripts/scan-bench` does, built a grey page with text lines, added Gaussian noise
and read the process's peak resident memory (`VmHWM`) around one `AutoEnhance.apply` call:

| Page | Paper level, noise σ | Memory before (page included) | Peak | Extra |
|------|----------------------|-------------------------------|------|-------|
| 4600 × 3450 | 110, 9 (dim, noisy) | 101 MB | 502 MB | 401 MB |
| 4600 × 3450 | 235, 0 (clean) | 101 MB | 165 MB | 64 MB |
| 3400 × 2550 | 110, 9 | 81 MB | 310 MB | 229 MB |
| 3400 × 2550 | 235, 0 | 80 MB | 124 MB | 44 MB |
