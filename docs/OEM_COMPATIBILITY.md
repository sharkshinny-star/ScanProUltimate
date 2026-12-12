# Does the app work on every phone brand? (OEM compatibility)

Last updated: 2026-12-06, by the coordinator session.

## Honest answer

**Not proven.** The app is written to standard Android (minSdk 24 = Android 7.0, targetSdk 37) and should run on any
brand, but it has been run on exactly **one phone**: OnePlus CPH2569, Android 15, on an older build. "Compatible with
all brands" cannot be claimed until the matrix below is filled in. Nothing here is a known bug; these are the places
where brands differ and scanner apps usually break.

## Where brands differ, and what to do

| # | Area | What differs | Risk for ScanPro | State today | What to do |
|---|---|---|---|---|---|
| 1 | **Google Play services missing** (Huawei since 2019, many China-market phones, some custom ROMs) | No ML Kit downloads, no Google scanner | The Play build uses Play-services text recognition, so **text recognition and translation may not work**; the Google scanner is hidden (code checks `googlePlayServicesAvailable`) | Sideload build bundles the recognition models; Play build does not | Test on one such phone. Text recognition must fail with a clear message, never crash or hang. Decide with the owner whether to ship the bundled build to stores those phones use |
| 2 | **Camera** | Supported sizes, focus and flash behaviour, sensor rotation, slow or missing features; CameraX has per-device fixes but not for everything | Wrong orientation, stretched preview, HD switch missing (expected on many), slow capture, torch not working | CameraX 1.7; one phone seen | On each test phone: preview shape, saved page the right way up in all four rotations, focus on a close page, torch, capture time |
| 3 | **Background limits** (Xiaomi/MIUI and HyperOS, Oppo/ColorOS, Vivo, OnePlus, Huawei, Samsung "sleeping apps") | The system kills apps doing long work, ignores schedules | A long merge or OCR stops when the screen locks; scheduled backup never runs | Long jobs use a foreground service; backups use WorkManager | Test: start a long job, lock the screen for 5 minutes. If killed: keep the foreground notification visible and, only when a job was killed, show a short help card pointing to the phone's battery setting. Never ask to ignore battery optimisation up front |
| 4 | **File picking and folders** | Each brand ships a different Files app; some hide Downloads or Documents, some return odd file addresses | "Save to device" or picking a PDF fails or returns no name | Uses the standard picker | Test pick, save, and re-open on each brand. Handle every picker result defensively (missing name, no size, read-only) |
| 5 | **High refresh rate** | Some brands hold apps at 60 Hz unless the app asks | The app feels less smooth than it could | **Done** (`df64270`, PLAN-perf-4): MainActivity asks for the highest refresh rate at the current resolution. Not yet seen on a 90/120 Hz phone | `docs/PERFORMANCE_PLAN.md` item 1 |
| 6 | **Screen shapes** | Punch-holes, notches, curved edges, foldables, tablets, gesture bars | Buttons under the camera hole or the gesture bar; wasted space on tablets | Edge-to-edge is on; tablet and landscape layouts are pending | Test insets on a notch phone and a gesture-navigation phone. Tablet and landscape work is in `docs/PENDING_ACTIONS.md` (P2-3) |
| 7 | **Text size and display size** | Users set large fonts; some brands default larger | Clipped text, overlapping buttons | **Checked in code (F545):** at 200% text on a 360 dp phone no text is cut on the 12 main screens or 5 tool screens, and the check now fails the build if one is. Still to see on a phone at the largest font and display size (PHONE_PASS S69) | Test at the largest font and display size |
| 8 | **Old and low-memory phones** (2 to 3 GB, Android 7 to 9) | Little memory, slow storage | Out-of-memory on large pages, slow filters | **Image limits by device memory done (F532):** on phones with 3 GB or less (or Android 7 with a small heap) HD pages keep the standard size and two tool jobs run at once. Not yet run on such a phone (R254) | Test one such phone: 10-page scan, export, a 50-page merge. Cap image sizes by device memory |
| 9 | **New Android versions** | Android 15 and later: 16 KB memory pages on some devices, stricter foreground-service and background rules, forced edge-to-edge, predictive back | Native libraries (OpenCV, LiteRT) must be 16 KB-aligned or the app will not start on those devices | Predictive back is enabled; 16 KB alignment of the 64-bit libraries **checked in the debug APK, 2026-12-09 (F453, `scripts/ci/check-16kb-alignment.sh`): 16 libraries, 0 misaligned**; **release checked 2026-12-10 on `cf3a380` (F483): the Play bundle split as Play installs it (`scripts/ci/check-16kb-bundle.sh`: 12 64-bit split APKs incl. the `translate` module, 60 libraries, 0 misaligned, `zipalign -P 16` OK on each) and the sideload APKs (universal 20, arm64 10, x86_64 10 libraries, 0 misaligned, zipalign OK)**; not run on a 16 KB device or emulator | Check the release bundle's native libraries for 16 KB alignment (Android's `check_elf_alignment` script, or Play Console's pre-launch report). Run on an Android 15 or 16 emulator set to 16 KB pages. R2 covers the Android 17 target |
| 10 | **Biometrics** | Fingerprint, face, or only PIN; quality classes differ | App lock fails to open or never offers the device PIN | Uses the standard biometric library | Test lock and unlock with fingerprint, with face only, and with no biometrics enrolled (must fall back to device PIN) |
| 11 | **Notifications** | Android 13+ asks permission; some brands block by default | Long-job progress and "done" notices never appear | Permission is declared. Code checked 2026-12-10: without it, long jobs still run and the notice is skipped (`OperationForegroundService.show`); not yet run on a phone | Test with notifications refused: jobs must still work and show progress in the app |
| 12 | **Share targets and default apps** | Different PDF viewers and share sheets | "Open with" finds nothing; share to some apps fails | Not tested widely | Share a PDF to WhatsApp, Gmail and the brand's own file app; open a PDF from another app into ScanPro |
| 13 | **Languages and scripts, right-to-left** | Brand fonts differ | Clipped or mis-shaped text | Translations reviewed on paper only | Spot-check Hindi and one right-to-left language on a device |
| 14 | **ChromeOS and x86 devices** | Different processor type, keyboard and mouse | Rare | An x86_64 build slice exists | Low priority; emulator check only |

## The test matrix to fill in

Minimum for "works on the main brands": one phone from each row. Borrowed phones and cloud device farms count;
Play Console's **pre-launch report** runs the app on several real devices for free on every upload to a testing track
and is the cheapest first step.

| Brand / skin | Example | Android | Smoke test (`docs/PHONE_SMOKE_TEST.md`) | Camera (row 2) | Background (row 3) | Files (row 4) | Notes |
|---|---|---|---|---|---|---|---|
| OnePlus / OxygenOS | CPH2569 | 15 | old build only | | | | The owner's phone |
| Samsung / One UI | | | | | | | Largest share worldwide |
| Xiaomi, Redmi, Poco / HyperOS or MIUI | | | | | | | Strictest background limits; large share in India |
| Oppo, Realme / ColorOS | | | | | | | |
| Vivo, iQOO / Funtouch | | | | | | | |
| Google Pixel | | | | | | | Reference Android; newest version first |
| Motorola | | | | | | | Near-stock |
| A phone with no Google services | | | | | | | Row 1 |
| A low-memory phone (3 GB or less) | | | | | | | Row 8 |
| A tablet or foldable | | | | | | | Row 6 |

Record PASS, FAIL or NOT RUN with the build hash. A FAIL becomes an R row in `AUDIT_FINDINGS.md`.

## Order of work

1. Upload to a Play testing track and read the pre-launch report (owner; free; covers several brands at once).
2. Row 9: re-check 16 KB alignment on the release bundle you upload (cloud agent, small). **Done for `cf3a380` (F483): all pass.** Repeat with `scripts/ci/check-16kb-bundle.sh` whenever a native library or its version changes.
3. Smoke test on a Samsung and a Xiaomi/Redmi phone (the two largest groups after the owner's own). **Kit ready (F492), not yet run on a phone (R238):** `bash scripts/oem-smoke.sh --serial <serial> --install` does the adb-only steps and writes `build/oem-smoke/<model>-<serial>/result.md`; then do the manual steps it lists.
4. Row 1 on a phone without Google services, if those markets matter to the owner. **Code side done (F523):** text recognition and QR now say Play services are missing instead of "still downloading" or waiting; device check R251 (a Huawei, or any phone with Play services disabled). Still the owner's decision: ship the bundled-models build (`-Pscanpro.bundledMl=true`) to stores those phones use.
5. Fix what fails, one row at a time; each fix behind the standard gates. **2026-12-10: nothing to fix yet.** No row has a reported failure: steps 1, 3 and 4 still need their phone runs (owner's pre-launch report, R238, R251). Rows 5 and 11 were checked in code (above); row 8: image limits by device memory added in F532 (only HD pages and parallel tool jobs are reduced, so standard scans keep their quality); still to be run on a low-memory phone (R254).

## Rules for fixes

- Fix for the behaviour, not the brand name: no `if (manufacturer == "xiaomi")` unless there is no other way, and
  then with a comment naming the device and the evidence.
- Never request broad permissions or battery-optimisation exemptions to work around a brand.
- Every brand-specific fix gets the device, Android version and build recorded in its F row.
