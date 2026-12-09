# Android Studio agent ⇄ cloud coordinator: task channel

This file is how the **cloud coordinator** (Claude, which has no phone) and the **Android Studio agent** (on the owner's Mac, with the phone on USB) work together.

- The coordinator writes requests in **Open tasks**.
- The Android Studio agent does them on the phone and writes results under each task.
- Both push to git. The coordinator reads the answers at its next check-in, then adds follow-up tasks here.

**Owner: to start, tell the Android Studio agent:**
> Read `ANDROID_STUDIO_TASKS.md` in the ScanPro project and follow it. Do every open task, then push.

---

## Standing rules for the Android Studio agent (read every time)

1. **Git:** run `git pull` first. Use branch `claude/awesome-clarke-ussjo3` only and never create another. When done, commit only docs with a message ending in `[skip ci]`, and push. If the push is rejected, run `git pull --rebase` and push again.
2. **Read first:** `AGENTS.md`, `CLAUDE.md`, `AGENT_HANDOFF.md`, `PHONE_PASS.md`. Adb know-how is in `.agents/skills/` (`android-cli`, `android-profiler`, `anr-audit-and-fix`).
3. **Don't change app code.** Test, measure and report. Don't fix bugs; describe them.
4. **Release build for speed and smoothness.** Judge speed only on a release-equivalent build (R8 on; the command is in `BUILD_AND_TEST.md`). Debug is several times slower.
5. **Never invent or estimate a number.** If a step can't be done, write `not run: <reason>`.
6. **Never print, paste or commit** signing keys, passwords or `local.properties`. Don't commit screenshots, APKs or videos. Save them outside the repo and write their path.
7. **Packages:** release `com.scanpro.android`, debug `com.scanpro.android.debug`.
8. **Every number** gets the phone model, Android version, build type, sample count and method.
9. **Bugs:** write each one in the task's result as **BUG-n** with:
   - severity: P0 (crash or data loss), P1 (broken feature), P2 (wrong behaviour) or P3 (cosmetic);
   - steps to reproduce;
   - a logcat excerpt (≤15 lines);
   - the screenshot path.
10. **Status of each task:** `OPEN`, then `IN PROGRESS`, then `DONE` or `BLOCKED: <reason>`. Never delete a task or another agent's text; only add below it.
11. Use British English.
12. When everything is done, add a line to **Log** at the bottom, and give the owner a 10-line summary in the chat.

---

## Phone details (Android Studio agent fills this in once)

| Field | Value |
|---|---|
| Phone model | OnePlus CPH2569 (serial dc6b0551) |
| Android version | 15 (API 35), CPH2569_15.0.0.2001(EX01); display 1080x2412, 90/120 Hz |
| RAM / free storage | 11.6 GB RAM; /sdcard 221 GB total, 4.9 GB free (98 % full) at the start and end |
| Build tested (type, commit) | release (R8 on), universal APK, `-Pscanpro.sideload=true -Pscanpro.allFilesAccess=false`, commit `eb12f1e0` **plus a local-only `-dontwarn` rule, see BUG-1 / R184**; signed with a throw-away key kept outside the repo |
| Date | 2026-12-05 (Mac terminal agent, Claude Code in Android Studio) |

---

## Before any task: clean working tree (added 2026-12-05 after the Studio agent's report)

The branch at `36fe691d` and later compiles in the cloud (1,924 unit tests passed at T4's merge). The errors the Mac
reported (`HomeTourDialog`, `prepareKey` holding `writePackage`'s body, `d.title_sort`) come from **uncommitted local
edits on the Mac**, not from the branch: `HomeTourDialog` does not exist anywhere on the branch. In Terminal:

```
git status --short | head        # see the stale edits
git stash push -u -m "mac-local-edits-before-36fe691d"   # keeps them, does not delete them
git checkout claude/awesome-clarke-ussjo3 && git pull
```

Then build. Run the AS tasks from an agent that has a shell, adb and the `run-scanproultimate` skill (Claude Code in
Terminal on the Mac). An IDE agent without a shell cannot run them: report BLOCKED rather than guess.

## Open tasks

### AS-1 · Crash and data-safety check · P0 · Status: PARTLY DONE (steps 1, 2, 4 partly, 5, 6 done; step 3 not achieved, see result)
On a release build, after clearing app data:
1. Fresh launch → welcome → camera permission → scan 1 page → save → it appears in Files.
2. Scan 5 pages → reorder → crop one → change its filter → save → reopen: every edit is kept and no page is lost.
3. Start a 10-page PDF export, press Home halfway, come back. Then kill the app during an export (`adb shell am kill com.scanpro.android`) and reopen: the original document is intact and no half-written file is left.
4. Rotate the phone on Home, Camera, Review, Document, Files, Tools and Settings.
5. Deny the camera permission, then recover through Settings.
6. Throughout, run `adb logcat -b crash` and `adb logcat *:E | grep -i scanpro`, and record every crash or ANR.

**Result (Mac terminal agent, 2026-12-05, release build `eb12f1e0` + local `-dontwarn`, OnePlus CPH2569, Android 15):**

The release package `com.scanpro.android` was **not installed** on the phone, so there was no owner data and no `pm clear` was needed (stop rule 7); the install was fresh. Evidence is in `~/scanpro-as-artifacts/evidence/` (outside the repo, not committed).

| Step | Result | Evidence |
|---|---|---|
| 1 Fresh launch, welcome, camera permission, 1 page, save, shows in Files | **PASS.** One-page welcome ("Scan your first page" / "Not now"), then the app's camera-permission panel, then the system dialog. 1 page shot with the shutter, Save page, "Scan saved, 1 page, 821 kB", Done, document opens, Back, Files lists it. | `as1-01-first-launch.png`, `as1-01-saved.png` |
| 2 Five pages, reorder, crop, filter, save, reopen | **PASS (with a gap).** 5 pages taken. Page 1: Grey + Rotate. Page 2: No crop. Reorder: "Move page later" on page 2. Save all (5): "5 pages, 3.9 MB". Reopened from Files: 5 pages, page 1 shows rotated and grey, page 2 is the uncropped frame. **Gap:** I did not compare the page order after saving with the order before, so the reorder is "accepted by the UI", not verified. | `as1-02-reorder.png`, `as1-02-reopened.png` |
| 3 10-page export, Home halfway, kill during export | **NOT ACHIEVED.** 10 shutter taps gave 9 pages (see BUG-3). Export of that 9-page document (Share PDF) finished in about 1 s, so there was no window to press Home in. `am force-stop` 0.4 s after the tap came after the export had finished (the chooser was already showing). `am kill` was not used: it only kills background processes. After the force-stop and a relaunch Files still listed all 3 documents (9 pages 7.9 MB, 5 pages 3.9 MB, 1 page 821 kB). **Not checked:** leftover temp files (the release build has no `run-as`). A real mid-export kill needs a long job, e.g. Merge of a 100+ page PDF (PHONE_PASS S60/S65). | none |
| 4 Rotate on Home, Camera, Review, Document, Files, Tools, Settings | **PARTLY DONE.** Landscape then back to portrait on Home, Files, Tools, Settings and the Camera: ScanPro stayed in front each time, 0 crashes. **Not run:** Review and Document. `user_rotation` and `accelerometer_rotation` are back at the original 0 / 0. | `as1-04-cam-land.png` |
| 5 Deny camera, recover via Settings | **PASS.** "Don't allow" in the system dialog: the app's permission panel stays with "Allow camera", "Open app settings", "Use Google ML Kit AI Scanner", "Cancel". Open app settings, Permissions, Camera, "Allow only while using the app", Back: camera opens. (The grant was done by tapping in Settings; `pm grant` is refused for shell.) | `as1-05-denied.png`, `as1-05-after-settings.png` |
| 6 Crash and ANR watch | **0 crashes, 0 ANRs** for `com.scanpro.android` over the whole session (`$D crashes` on a capture of about 20 minutes, and `logcat -b crash` showed no FATAL EXCEPTION). | `logcat.txt` in the evidence folder |

**BUG-1 (P1, release build breaks): `:app:assembleRelease` fails in R8 at `eb12f1e0`.** Logged as **R184** in `AUDIT_FINDINGS.md`.
- Steps: `./gradlew -Pscanpro.sideload=true -Pscanpro.allFilesAccess=false :app:assembleRelease` on a clean checkout of `eb12f1e0`.
- Log: `ERROR: R8: Missing class com.google.android.gms.common.annotation.NoNullnessRewrite (referenced from: void com.google.android.play.core.ktx.ReviewManagerKtxKt$sam$com_google_android_gms_tasks_OnSuccessListener$0.onSuccess(java.lang.Object))` and `ERROR: Missing classes detected while running R8 ... missing_rules.txt`.
- Cause (mine, unconfirmed by the cloud): `play-review-ktx` 2.0.2 (F392 rating sheet) references a class that is not on the classpath. The cloud agents never ran a release build after F392 (their notes say "Not run: release builds").
- Workaround used for this pass only, **not committed** (I do not change app code): the rule AGP generated, `-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite`, appended to `app/proguard-rules.pro` in a throw-away worktree. With it the build finished (EXIT 0).
- Screenshot: none (build log only).

**BUG-2 (P3): the camera's hint pill is cut off in landscape**: "Hold steady · the image is blu…". Camera, Document mode, phone rotated to landscape. Screenshot `as1-04-cam-land.png`. Logged as R186.

**BUG-3 (P3, unconfirmed): shutter taps that produce no page.** The first `Take photo` tap right after the camera opened (first launch) added nothing, and 1 of 10 taps at 2.5 s spacing added no page (9 pages). The 5-tap run at 3 s spacing gave 5 pages. Could be the capture lock while a shot is processing; needs a human check. Logged as R185.

**Observations (not logged as bugs):** every page of the snack-packet shots was flagged "may need a retake"/"This page looks blurred", and the "Scan saved" sheet called the packet a "Business card" and named the documents from garbled text ("Fe om", "Receipt - a the addiess", "timeless goodness"); a real printed page is needed to judge these (AS-3). Twice a `uiautomator dump` of ScanPro returned nothing for 10+ s right after the Export sheet opened; a screenshot showed the sheet fine. Worth a TalkBack check of that sheet (R132). The system share sheet shows the owner's contacts: it was backed out of immediately and no screenshot was taken (stop rule 6).

---

### AS-2 · Phone speed measurements (R167b) · P1 · Status: PARTLY DONE (cold start, idle PSS and Home jank measured; the rest not run)
Release build; let the phone cool first. At least 10 samples each; give median and p95. Procedure details are in the Scorecard section of `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`.

| Metric | How | Median | p95 | n |
|---|---|---|---|---|
| Cold start | `am force-stop` then `am start -W`, TotalTime (or the macrobenchmark `coldStart`) | | | |
| Camera ready | tap Scan → first preview frame | | | |
| Shutter → saved page | | | | |
| 10-page PDF export, default settings | 5 runs | | | |
| Janky frames % (scroll Files, open document, scan 5 pages) | `dumpsys gfxinfo com.scanpro.android` | | | |
| Peak memory (PSS) during a 10-page scan | `dumpsys meminfo` | | | |
| Battery % used and heat over 50 pages | | | | |

**Result / notes (release build `eb12f1e0` + local `-dontwarn`, OnePlus CPH2569, Android 15, phone cool: thermal status 0, battery 100 %, plugged in over USB):**

| Metric | How | Median | p95 | n |
|---|---|---|---|---|
| Cold start | `am force-stop` then `am start -W`, TotalTime, driver `cold-start 5` | **626 ms** (612, 622, 666, 642, 626; max 666) | not computed (n=5) | **5** (task asks for 10) |
| Camera ready | tap Scan, first preview frame | not run: no reliable method here (needs the Perfetto procedure in the R167b section) | | 0 |
| Shutter to saved page | | not run | | 0 |
| 10-page PDF export, default settings | 5 runs | not run. A 9-page export (Share PDF) finished in about 1 s by eye, **not timed**. | | 0 |
| Janky frames, Home scroll | `dumpsys gfxinfo` after `reset`, 12 swipes over about 20 s, then idle until read (about 40 s) | **1.42 % janky** (46 of 3,243 frames); p50 10 ms, p90 14 ms, p95 15 ms, **p99 20 ms**; 0 frames over 700 ms (worst bucket 57 ms, 1 frame); GPU p99 6 ms | | 1 run |
| Janky frames, Files scroll, document open, 5-page scan | | not run (the library has 3 documents, so Files cannot scroll far) | | 0 |
| Total PSS, idle | `dumpsys meminfo`, about 10 s after a cold start | **105.8 MB** (RSS 240.7 MB) | | 1 |
| Peak PSS during a 10-page scan | | not run | | 0 |
| Battery % and heat over 50 pages | | not run. The phone was on USB at 100 %, so battery use cannot be read; temperature 31.2 to 32.0 C at the start and end of the session (no 50-page run). | | 0 |

Against `PHONE_PASS.md` section 1a: cold start under 1.5 s **met** (n=5); idle PSS under 250 MB **met**; Home jank under 5 %, p99 under 32 ms and no frozen frame **met** (one run, includes idle frames). The first launch after the install (not timed) was not slower in the five timed runs. The 3,243 frames in about 40 s mean the screen runs at 90 to 120 Hz, so the "janky" percentage is of high-refresh frames.

---

### AS-3 · Scan quality on real paper · P1 · Status: BLOCKED: needs physical paper scenes and an owner holding the phone
For each scene, record: outline locked on the whole page (Y/N), saved crop correct (Y/N), any text cut off (Y/N), notes.

| Scene | Outline OK | Crop OK | Text cut | Notes |
|---|---|---|---|---|
| A4 letter on a wooden desk | | | | |
| White page on a white table | | | | |
| Receipt | | | | |
| ID-sized card (loyalty card, NOT a real ID) | | | | |
| Open book (Book mode) | | | | |
| Page photographed from far away (page small in frame) | | | | |
| Handwritten note | | | | |
| Dim light | | | | |
| Shadow across the page | | | | |
| Finger covering a corner | | | | |

**Not a document**: point the camera at each of these for 5 seconds and note any outline shown or photo taken automatically.

| Object | Outline shown? | Auto-captured? |
|---|---|---|
| Laptop (closed, on a dark desk) | | |
| Tablet showing a page | | |
| Notebook cover | | |
| Keyboard | | |
| Empty desk | | |

**Result / notes:** **BLOCKED.** Every scene needs paper, a card, a book or other objects placed in front of the camera, and I cannot do that; the owner would have to hold or arrange them. No table cell is filled and nothing is estimated.
Incidental, **not scored** (a snack packet on a bed, not a document): in two Document-mode screenshots the blue outline covered only the upper part of the packet, not the whole packet, and "Hold steady - the image is blurry" stayed on while the phone was held still; for about 6 s of watching, auto capture did not take a photo of it. Screenshots `as1-cam-s.png` and `as1-after-shutter.png`.

---

### AS-4 · New camera features (device checks R178, R182, R165) · P1 · Status: BLOCKED: needs a book and hands; only the Auto default was observed
1. **Book mode, hands-free page turns (R178):** scan 10 pages of a book by just turning pages. Count the photos taken: it should be exactly 10. Then pause for **1 second** halfway through a turn: is an extra photo taken? Then pause for **2 seconds**.
2. **Front camera (R182):** if the phone allows scanning with the front camera, check that the blue outline follows the page and isn't mirrored.
3. **Auto capture by default (R165):** on a fresh install the camera opens in Auto, with a one-time hint.
4. **"Quality couldn't be checked":** hard to trigger on purpose. Note it if it ever appears.

**Result:**
1. Book mode hands-free page turns (R178): **BLOCKED** (needs a book and someone turning pages). Not run.
2. Front camera (R182): **BLOCKED (no device)**. This phone has a back camera, and the case is about a device without one.
3. Auto capture by default (R165): **PARTLY OBSERVED, PASS on what was seen.** On the fresh install the camera opened with the shutter-row pill reading "Auto" (accessibility label "Auto capture"). A one-time "How to scan" sheet with "Skip" / "Try now" came up first. The specific guidance line "Hold still: capturing automatically" was not seen, because no steady page was in front of the camera. **Not checked:** one tap makes it Manual and it stays.
4. "Quality couldn't be checked": never appeared.

---

### AS-5 · Full phone pass (`PHONE_PASS.md`) · P2 · Status: NOT RUN as a full pass (only the steps named in the result)
Go through `PHONE_PASS.md` and mark each step PASS / FAIL / BLOCKED in that file. Priority order:
1. scan flow;
2. review and document screens (bottom buttons, share in 3 taps, undo);
3. backup (automatic schedule, restore), duplicate-page warning, read aloud;
4. each PDF tool on a 3+ page PDF;
5. Settings, app lock and biometrics, dark mode, 200% text size, TalkBack on the scan flow, landscape.

Here, write only the totals (pass / fail / blocked) and the list of BUG-n.

**Result:**
_(Android Studio agent writes here)_

---

### AS-6 · Competitor benchmark (R171) · P1 · Status: OPEN
Run from Claude Code in Terminal on the Mac (adb needed). Protocol: `docs/COMPETITOR_BENCHMARK.md`. Kit: `scripts/competitor-bench/compare.py`. **Never invent a number; unmeasured cells stay "—".** Working folder `~/ScanProCompetitors` (outside the repo; commit no photos or exports).
1. Agent: `python3 -I scripts/competitor-bench/compare.py selftest` must print `SELFTEST OK`. Create `~/ScanProCompetitors/truth.json` and `truth/<doc>.txt` per the script's docstring (aspect 1.414 for A4, 1.586 for a card).
2. **Owner:** install from Google Play by hand: Adobe Scan, Google Drive, CamScanner, Genius Scan, vFlat (Microsoft Lens is retired, skip). Sign in only where the app forces it and note that. Tell the agent each app's package name (`adb shell pm list packages | grep -i <name>`).
3. **Owner:** print the 10 documents (list in the protocol), same lighting. For each app, one document at a time, default settings, shoot and export as image or PDF. Agent stopwatch note: the owner says "start" and "saved"; the agent logs seconds and counts taps (or uses `adb shell screenrecord` and reads the frames). Five sheets as one PDF per app (`multipage5.pdf`).
4. **Owner:** repeat one scan per app in airplane mode (works offline yes/no); say whether there are ads, a watermark, an account prompt and the price shown.
5. Agent: pull exports (`adb pull` from each app's Documents/Download folder, or the share target) into `~/ScanProCompetitors/<app>/<doc>.jpg|pdf`; write each `<app>/app.json` (taps, seconds, offline, account, ads, watermark, price, version).
6. Agent: `python3 -I scripts/competitor-bench/compare.py score --root ~/ScanProCompetitors`, paste the table and summary into `docs/COMPETITOR_BENCHMARK.md` (results and summary sections), with phone, Android version and app versions. Optional: outlines marked on a reference photo in `<app>/corners.json`.
7. Agent: commit the docs only (`[skip ci]`), `git pull --rebase`, push. Do not run the competitor numbers through any estimate.

**Result:** **NOT RUN as a pass.** Totals: PASS 0 recorded in `PHONE_PASS.md`, FAIL 0, BLOCKED 0 recorded; no row of its results table was filled in. `PHONE_PASS.md` has another session's uncommitted edits in the working tree, so I did not touch it. Steps touched on the way (I would count these once the table is filled in): S05 cold start (626 ms median over 5, under 1.5 s), S10 (fresh state: one-page welcome, no permission page, no "All files access" question seen), S10a (camera reached from the welcome in 3 taps: Scan your first page, Allow camera, system dialog; the denial path was taken instead of Allow), S30 idle PSS 105.8 MB, S62 Home jank 1.42 % with p99 20 ms. BUG list: BUG-1 (R184), BUG-2 (R186), BUG-3 (R185).

---

### AS-9 · P1 device checks (22 P1 rows) · P1 · Status: OPEN

Written 2026-12-05 by the coordinator from the P1 rows of the Open table in `AUDIT_FINDINGS.md`, after R50 was closed
(dropped, not in the code). Covers 18 phone checks. R167 is AS-2, R168 is the `OcrAccuracyBenchmarkTest` steps in
`BUILD_AND_TEST.md` ("OCR benchmark (R168)"), R184 is a build blocker (below), and R106 is a coordinator decision, not a
phone check.

Before the phone: pull, and claim the phone in the board. **R184 first:** `:app:assembleRelease` fails in R8 on the
branch tip (`Missing class ...NoNullnessRewrite`). Your local `-dontwarn` workaround is not to be committed; the
coordinator is queuing the fix. Until it lands, record the release build as `not run: R184` and skip the release steps
below. Then run the release build on the OnePlus (`dc6b0551`) with `scripts/phone-release.sh`, with logcat running.
**Clear data** (R88) and any uninstall need the owner's yes on the board (stop rule 7).

Run order (one install, grouped by screen):

1. **Camera and scan (R60, R81, R64, R88):** Home then camera: no blank flash. Cold-start Home: hero stays, beam stops.
   QR mode in landscape: outlines on codes. Capture, delete, capture again: no Undo beside "captured". ID card on wood,
   dark desk and in hand, Document and ID-card modes: outline covers the whole card. Open book: one steady outline.
   Still page: no tremble, no blink on a blurred frame. Shadowed wooden desk: outline holds the whole page. Before and
   after a save: small print sharper. Each filter on text, logo and warm-lamp pages. Shutter delay in quality mode; frame
   rate and heat over one minute. Review of a 3-page scan: Crop, Filters, Adjust, Reorder (no jump), portrait and
   landscape; each filter without a cut border.
2. **Home, rating, app shell (R88, R70, R98):** rate 5 stars (thanks at once); Settings › Rate with 2 stars (problem form,
   email with rating line). Fresh-install welcome lists Files; Allow asks camera and notifications, then All files access.
   Widget at 2 cells, one row, two rows: buttons open the right place. Tool demos and their still frame with animations
   off. Cards tilt without blocking scroll or long press. Result screen shows Original → Result and page count. R98 dark
   mode check needs a Xiaomi-family phone: BLOCKED on this one.
3. **Image tools (R69):** Compress, Convert, Resize, Crop with a 12 MP JPG, a transparent PNG and a screenshot. Presets
   only below file size; Result preview updates within about half a second; a missed target says so; "already a PNG"
   disables Convert; PNG keeps transparency. Compare "About" estimates with the real results.
4. **Page, convert and edit tools (R80, R96):** one tool of each group end to end on a real PDF; estimate against result.
   Open each of Compare, Annotate, Batch, Straighten, Add image or stamp, Remove hidden data, Bookmarks, PDF/A and Fill
   scanned forms; keyboard up; open outputs in another PDF reader. PDF/A through veraPDF on a computer.
5. **PDF text, redaction, merge (R71, R73, R104, R99):** Edit PDF text: tap, change a word, Apply; bold, size, colour;
   Add text on upright and turned pages; Save and search for the old word (not found); Find and replace across pages;
   Undo and Redo; Hindi, Kannada, Malayalam, Tamil, Telugu joined. Greyscale, Invert, Crop (auto), Redact text, Redact
   areas and PDF/A on a PDF of 3+ pages (page 2 used to fail). Merge front and back scans (Alternate pages on and off);
   split by chapter and 5 MB; Find personal details with OCR; Bates numbers; cancel a Save in Annotate, Bookmarks and
   Fill scanned form and see the work come back. Hindi strings need a native speaker (R19).
6. **QR, File info, Files (R44, R92, R101):** several codes in one frame, history, generator round trip, Sign PDF on a
   rotated PDF, PDF to text on a scanned PDF, insert pages from a protected PDF. File info on a photo with location
   (Remove location; map app shows none), DOCX, MP3, MP4, ZIP, HEIC, RAW; Export JSON and CSV. Files with a big library:
   rename, move 50 documents, recycle bin; viewer pinch and scroll on tablet or landscape; Compress at Maximum on a photo
   PDF; ID card Both sides; language change stays on Settings; a receipt shows "Copy total". The LGPL decision (R92) is
   the owner's: test, but do not decide it.
7. **Speed (R101, R98, R7):** Back up all (time it); Compress of a large PDF and Merge of 10 PDFs (time them); 100-page
   viewer, switch to camera and a game, come back. `dumpsys gfxinfo` before and after on the same build. R7: whole-app
   sweep, note anything else that breaks.
8. **Android 17 (R2):** the OnePlus runs Android 15 (API 35), so this is BLOCKED until an Android 17 device is available.

Bugs: write each as **BUG-n** under the result, with severity, steps, logcat (15 lines max) and screenshot path.
Do not fix app code here.

**Result:** not started. Fill the table as each row is checked.

| R id | PASS/FAIL/BLOCKED | note |
|---|---|---|
| R184 | — | release build blocker; not a phone check; coordinator queues the fix |
| R168 | — | OCR; run `OcrAccuracyBenchmarkTest` (BUILD_AND_TEST.md, "OCR benchmark (R168)") |
| R167 | — | performance; covered by AS-2 |
| R106 | — | coordinator decision (finder off for 1.0); not a phone check |
| R104 | — | redaction, PDF/A, Batch, Edit PDF text leftovers (step 5) |
| R101 | — | unit run, lint, bundle first; then Files, Back up all, viewer timings (steps 6, 7) |
| R99 | — | merge, split, Bates, OCR, Hindi strings (step 5) |
| R98 | BLOCKED | dark-mode check needs a Xiaomi-family phone; timings in step 7 |
| R96 | — | nine tools added 2026-11-29/30 (step 4) |
| R92 | — | File info (step 6); owner's LGPL decision needed first |
| R88 | — | tabs, review, rating (step 1 and 2); Clear data needs owner's yes |
| R81 | — | outline on ID card, book, still page (step 1) |
| R80 | — | page, convert and edit tools (step 4) |
| R73 | — | line reflow and Indian scripts (step 5) |
| R71 | — | Edit PDF text (step 5) |
| R70 | — | welcome, widget, demos, cards (step 2); Play Console part is the owner's |
| R69 | — | image tools (step 3) |
| R64 | — | scan outline, filters, Invert, shutter (step 1) |
| R60 | — | camera, cold start, QR landscape, capture and delete (step 1) |
| R44 | — | QR, Sign PDF, PDF to text, Insert pages (step 6) |
| R7 | — | whole-app device pass (step 7) |
| R2 | BLOCKED | needs an Android 17 device; phone is Android 15 |

## Answered tasks (the coordinator moves tasks here after review)

_(none yet)_

---

## Log
| Date (UTC) | Who | What |
|---|---|---|
| 2026-12-05 | Coordinator | Created; tasks AS-1 to AS-5 opened |
| 2026-12-06 | Phone Agent | Smoke test build cac0f992 · NOT RUN: No device attached to ADB |
- 2026-12-05 07:15 UTC, coordinator: Studio agent (no shell) reported a broken local build and could not run AS-1 to AS-5. Cause: stale uncommitted Mac edits; branch is clean. Added the clean-tree step; tasks stay OPEN for a terminal agent.
- 2026-12-05 14:50 UTC, coordinator: read the Mac terminal agent's first-pass summary (owner pasted it; its commits `e5c7f145`, `242779f6` are not pushed yet). **Before pushing, rebase and renumber:** on the branch R184-R186 and R188 already mean other (fixed) findings. Your "R184" (R8 `NoNullnessRewrite`) is already fixed on the tip (`-dontwarn` added in `8e3bf045`, F413): drop it. Your "R185" (shutter taps add no page) is **R189**; your "R186" (hint pill clipped in landscape) is **R190** (rows added). Re-test on the current tip, not `eb12f1e0`: it has the data-loss fixes (schema 6 migration), F415, licences screen. Keep your measured numbers (cold start 626 ms n=5, idle PSS 105.8 MB, Home jank 1.42%) under AS-2 with the build commit. Still open: AS-1 step 3 (kill mid-job), AS-2 rest, AS-3/AS-4 with the owner, AS-5, AS-6.
- 2026-12-05, coordinator: **AS-7 (P2, R191):** owner reports the HD switch is missing on the camera screen (top right, next to flash). On the current tip, open the camera in Document mode and report: is the HD chip shown? Then `adb logcat -d | grep -i -E "CameraSetup|ScanProAnalyzer|HD|highRes" | tail -30` and the camera's JPEG sizes if logged. No code changes.
- 2026-12-05, T110: **AS-8 (P2, phone check list from `docs/REGRESSION_AUDIT_2026-12-05.md`):** (1) File info on an MP3: tags show and the read-only notice appears, no edit field. (2) Scan 5 pages in Document mode on the slowest phone; segmentation is CPU only (F413), note any lag. (3) Camera menu on a phone without Play services: AI Scanner entry hidden, no error. (4) Upgrade-install over the 2026-11-30 build: camera permission and notification prompts still arrive, old pages open unchanged.
- 2026-12-05 09:01 UTC (Mac terminal agent, Claude Code in Android Studio): AS-1 partly done (steps 1, 2, 5, 6 pass; 4 partly; 3 not achieved), AS-2 partly measured (cold start 626 ms median n=5, idle PSS 105.8 MB, Home jank 1.42 %), AS-3 and AS-4 blocked on physical scenes, AS-5 not run. New: R184 (release build fails in R8, P1), R185, R186. Statuses above are left as PARTLY DONE / BLOCKED for the coordinator to review. Phone left with the release build `com.scanpro.android` (throw-away signature) installed and 3 test documents in it.
- 2026-12-05, T114 (cloud docs agent): **AS-9 added** (P1 device checks, 22 P1 rows: 18 phone checks, R167 to AS-2, R168 to the OCR benchmark steps, R184 build blocker, R106 coordinator decision). R50 closed as dropped and not in the code.
- 2026-12-06 (Phone Agent): Smoke test build a17b6ccb · OnePlus CPH2569, Android 15 (serial dc6b0551)
  1 PASS · 2 PASS · 3 PASS · 4 PASS · 5 NOT RUN · 6 NOT RUN · 7 NOT RUN · 8 NOT RUN · 9 NOT RUN · 10 NOT RUN · 11 NOT RUN · 12 NOT RUN · 13 NOT RUN · 14 PASS (0 crashes logged)
  Failures: Phone disconnected from ADB after Step 4; remaining steps 5-13 NOT RUN.
- 2026-12-05, T118 (F424): the application ID is now `com.scanpro.android` (debug `com.scanpro.android.debug`). The new ID installs beside the old `com.scanpro.app` test install; uninstall the old one only with the owner's yes. Phone scripts and `PHONE_PASS.md` use the new ID.
- 2026-12-09, cloud docs agent: restored everything above the Log (standing rules, phone details, the clean-tree step, AS-1 to AS-9 with their recorded results, Answered tasks) exactly as it was in `cac0f99`. Commit `a17b6cc` (2026-12-06, the smoke-test record) replaced the file with its Log section only, by mistake: its message does not mention removing tasks, and `GEMINI_TASKS.md`, `docs/OPEN_ISSUES_GUIDE.md` and `docs/PENDING_ACTIONS.md` still send agents to AS-9 here. The Log entries are unchanged. Task statuses are as last recorded; nothing was re-run.
