# Phone pass: one ordered runbook for T10–T13

For the **Mac agent** with the OnePlus (`dc6b0551`, Android 15). Phone time is scarce, so this is one list in the order
that needs the fewest app restarts and the fewest rebuilds. Cloud agents cannot see a phone: everything here is
unverified until it runs on a device (`AGENTS.md`). Written 2026-12-03 for the board's tasks T10, T11, T12 and T13.

How to use it: work the steps in order, write each result in the table at the end (section 6), post the table on the
board, and paste one line per R row into `AUDIT_FINDINGS.md`. You record results; **only the coordinator closes an R row.**
A failed step is a new R row with the tool, the screen and the logcat lines, then carry on with the next step.

`D` below is the driver (section 2, step S03 sets it up for the release build): `$D help` lists every command.
Labels are the English UI text; if `tapt` says "no element", run `$D dump` and copy the exact label.

## 1. Stop rules (read first, they win over everything below)

1. **Claim the phone** in the board's *Active work* table before the first adb command. One agent at a time.
2. **If the foreground app is not ScanPro, stop.** The owner may be using the phone (`$D` refuses taps then; plain
   `adb shell input` does not, so never use it on ScanPro's screens). Wait, run `$D focus`, and continue only when
   ScanPro is in front.
3. **A crash or an ANR is reported at once**: post on the board and message the coordinator with the step, the time and
   the lines from `$D crashes` (and `grep -B2 -A14 "Process: com.scanpro.android" /tmp/scanpro-run/logcat.txt | head -60`).
   Then restart the app and go on with the next step; do not repeat the crashing step more than twice.
4. **Never run `connectedDebugAndroidTest`** (Gradle uninstalls the app and wipes its data). `$D bench` installs and runs
   the test APK safely.
5. **Never print, paste or commit signing values** (`SCANPRO_*`, keystore paths, passwords) or `local.properties`.
6. **Never use the owner's files.** Test files only, in `/sdcard/Documents/scanpro-test/` (made or pushed by you).
   The system picker and the share sheet show the owner's recent files and contacts: use `$D pick`, take no screenshot
   while a picker or share sheet shows their things, and `$D back` out of a share sheet. Do not photograph people.
7. **Never clear the app's data or uninstall it without the owner's yes on the board.** The release package
   `com.scanpro.android` may be the owner's daily app holding their real scans. Before S02, run
   `adb shell pm list packages | grep -x package:com.scanpro.android`: if it is installed, post on the board and ask whether it
   holds anything to keep. If the install stops with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (a different signing key), stop:
   do not uninstall. Steps that need a cleared app (S10, S66) are `BLOCKED (owner data)` until the owner says yes.
8. **Do not disable system apps, change system settings (other than those named here) or leave the phone changed.**
   Step S90 (section 3, H) undoes everything; run it even when the pass stops half way.
9. Port the runbook to what you see, not the other way round: if a label, a screen or a menu differs, record what is
   there and mark the step `FAIL (text differs)` or `BLOCKED (reason)`; never improvise a fix on the phone.

## 1a. Thresholds (set by the coordinator on 2026-12-03)

The OnePlus is a fast phone, so these are tighter than a mid-range target. A step that misses one is a **FAIL**, and a failure
is a **P1 R row with the numbers** (step, screen, the measured values, logcat or `gfxinfo` lines).

| What | Limit | How to measure |
|---|---|---|
| Janky frames, Home, Files and Organise scrolling | under **5 %** | `gfxinfo` (below) around a 10 s fling |
| Janky frames with the camera preview running | under **10 %** | `gfxinfo` while the camera shows a page |
| Frozen frames (over 700 ms) | **none**, except the first frame after launch | the `HISTOGRAM` buckets from `700ms=` upwards in `gfxinfo` |
| p99 frame time | under **32 ms** | the `99th percentile` line of `gfxinfo` |
| Cold start (release) | under **1.5 s** | `$D cold-start 5`, runs 2–5 |
| Total PSS, idle on Home | under **250 MB** | `meminfo` (below), 10 s after Home has settled |
| Total PSS at peak during a 10-page scan | under **400 MB** | `meminfo` polled during and right after the 10th capture |
| Camera leak check: open and close the camera 10 times | PSS grows by **at most 30 MB** | `meminfo` before and after (S21) |

```bash
adb shell dumpsys gfxinfo com.scanpro.android reset
adb shell dumpsys gfxinfo com.scanpro.android | grep -E "Total frames|Janky frames|50th|90th|95th|99th|HISTOGRAM"
adb shell dumpsys meminfo com.scanpro.android | grep -i -E "TOTAL PSS|^ *TOTAL"
```

(`reset` before the scenario, the second command right after it.) `docs/testing/SMOOTHNESS_CHECK.md` has the same measuring method and a
scenario table; its "under 16.6 ms is smooth" remark is the 60 Hz rule of thumb, the limits above are the ones that decide.

## 2. Setup (release build, logcat, cold start)

**S01. Claim the phone and check the link.** Board row, then:

```bash
.claude/skills/run-scanproultimate/driver.sh doctor
```

Pass: lists the phone (`dc6b0551`). Fail or "no devices": wait 15 s, retry; USB drops now and then.

**S01b. Record the baseline profile on the phone (coordinator, 2026-12-04).** It cannot be recorded in the cloud (no
KVM; Macrobenchmark's launch wait runs out on a software emulator). With the round 3 code merged, before S02:

```bash
./gradlew :app:generateReleaseBaselineProfile -Pscanpro.allowMissingPolicy=true
```

Pass: the task succeeds and `app/src/release/generated/baselineProfiles/baseline-prof.txt` (or the path the task prints)
changes; commit it alone with explicit pathspecs. Then build S02 from that commit. Fail: record the error and keep the
checked-in profile; the pass still continues.

**S02. Build and install the release build.** Release builds need the upload key from `bash scripts/setup-upload-key.sh`
(owner, once; it sets `SCANPRO_*` in `~/.gradle/gradle.properties`). Without it the APK is unsigned and Android refuses it:
then sign the universal APK with a throw-away key (`apksigner sign --ks <throw-away keystore> <apk>`, key kept outside the
repo), exactly as `docs/testing/SMOOTHNESS_CHECK.md` says. **Shortcut for every agent: `bash scripts/phone-release.sh --serial <serial>`**
builds the sideload release, signs it (upload key if configured, otherwise the one shared QA key in `~/ScanProQA`, so
later installs update in place), installs with `-r`, launches once, checks for a crash, and stops with exit 3 on a key
mismatch (stop rule 7). `:app:installRelease` does not exist without the upload key (Gradle reports `Ambiguous task name`).
Build the version that goes to Play (no All files access):

```bash
./gradlew -Pscanpro.sideload=true -Pscanpro.allFilesAccess=false :app:assembleRelease
```

```bash
adb install -r app/build/outputs/apk/release/app-universal-release.apk
```

If Gradle stops at a privacy-policy check, add `-Pscanpro.allowMissingPolicy=true` (a test build is never uploaded).
Pass: `Success`; `adb shell pm list packages | grep -x package:com.scanpro.android` prints the package. Note the commit
(`git rev-parse --short HEAD`) and the APK size in the results table. The release package is `com.scanpro.android`; the debug
package `com.scanpro.android.debug` is a separate app with separate data (used only by S92, driven without `PKG`).
Closes: nothing; every step below is judged on this build (a debug build is several times slower).

**S03. Point the driver at the release package.** `driver.sh` drives the package in `PKG` (default: the debug app). For this
pass:

```bash
D="env PKG=com.scanpro.android bash .claude/skills/run-scanproultimate/driver.sh"
```

Pass: `$D doctor` prints `com.scanpro.android installed`. Two limits of a release build: **`run-as` does not work** (the app is not
debuggable), so a tool's output file cannot be read from private storage: judge results on screen with `$D dump`, and for file
content use the app's Share / Save a copy into `Documents/scanpro-test` and `adb pull` it (or run that one step on the debug
package, `PKG=com.scanpro.android.debug`, after S92's install); and `$D bench` works only on the debug package (it refuses
otherwise). `$D crashes` counts the chosen package only.

**S04. Start logcat and the crash counter.**

```bash
$D log-start
```

Pass: `/tmp/scanpro-run/logcat.txt` grows. Run `$D log-stop && $D crashes` at the end of every section (A–H) and paste the
two numbers in the table: target `ScanPro crashes: 0, ANRs: 0`. Restart `$D log-start` after each check.

**S05. Cold start, 5 runs (T13).** The first run after an install is slower: note it, then take the next four.

```bash
$D cold-start 5
```

Pass: the `TotalTime` of runs 2–5 under **1500 ms** (section 1a; debug was 1.9–3.7 s).
Record all five. Closes: R88 (part), R24 (part); feeds R55, R89.

**S06. Test material.** Everything lives in `/sdcard/Documents/scanpro-test/`. Make it from the app where possible, so no
other tool is needed:

| File | How to get it | Used by |
|---|---|---|
| `scanpro-table.pdf` (1 page, text layer) | `$D make-test-pdf` then `$D push /tmp/scanpro-run/scanpro-table.pdf` | most tool steps |
| 3-page text PDF | on the Mac: write the text to `/tmp/scanpro-run/three.txt` (`printf 'Page one\n\fPage two\n\fPage three\n' > /tmp/scanpro-run/three.txt`), then `cupsfilter -m application/pdf /tmp/scanpro-run/three.txt > /tmp/scanpro-run/three.pdf 2>/dev/null`, check it has 3 pages, then `$D push` (any 3+ page text PDF works) | tools on 3+ pages (R104) |
| Long PDFs (50, 100, 150 pages) | in the app: Tools > Merge the 3-page PDF with itself until it is long, Save a copy into `Documents/scanpro-test` | R101, R110, T13 |
| Protected PDF | in the app: Tools > Protect PDF on the 3-page file, password `test1234`, save a copy | R68, R100/T5 (Compare), R96 |
| Two different protected PDFs | Protect the same file twice with `test1234` and `other5678` | Compare notice (T5b) |
| Scanned page and form | **photograph a printed page and a printed form** with the phone camera (the owner supplies the paper if there is none: mark the step `needs paper`) | Straighten, Fill scanned forms, filters |
| Real-photo scan set (T11) | about 40 pages, see step S20; stored outside the repo | R81, R56, R25, R84, R59 |

Pass: `adb shell ls /sdcard/Documents/scanpro-test` lists them. Never delete anything there that you did not make.

## 3. The checklist (in order)

Order: first-run flows (they need the cleared state), then camera and scanning, then Home / Files / Settings, then every
Tools group, then background work, then stress, then the debug-only and other-device steps. Start the reminder (S12)
early, because it needs hours to prove itself.

### A. First run and launch (fresh state)

**S10. Clear the app's data once and open it.** **Only after the owner's yes from stop rule 7.** Then
`adb shell pm clear com.scanpro.android` (release data only; the debug app is untouched) and `$D launch`. Without the yes: mark
`BLOCKED (owner data)` and run S11 onwards on the data that is there. Look for: launch animation, the single welcome page (since U1, F379: no permission page; the Home tour is back since F426, device check R193); app lock off.
Pass: the welcome can be dismissed ("Not now" or Back) and asks for nothing. For the **Play build there
must be no "All files access" question** (R70 (1) and R53 apply to a build made with `-Pscanpro.allFilesAccess=true`, which
is not the Play build: record "not asked, as intended"). Closes: R70 (1) as intended, R53 (part), R24 (cold start, launch
animation, tap to skip); R7 (part).

**S10a. Camera first (U1, F379).** After S10's clear, with the phone in English: no language picker; the welcome is one
page; tap "Scan your first page": the camera opens and shows its own camera-permission panel (one more tap: Allow), so the
viewfinder is live after **3 taps or fewer** from the launcher icon. Scan one page and save it; close the "Scan saved" sheet:
on Android 13+ Android asks for notifications once, and no rating sheet or "default PDF viewer" sheet follows in that
session. Then clear data again with the phone language set to French: the language picker shows first. Set the phone
language back. Pass: all of the above, and no Home tour on Home. Closes: R160.

**S11. Launch animation with app lock on and a rotation.** Settings > Security: switch app lock on, `$D stop`, `$D launch`,
authenticate; rotate the phone during the launch animation (first note the originals:
`adb shell settings get system accelerometer_rotation` and `... user_rotation`; then
`adb shell settings put system accelerometer_rotation 0` and `adb shell settings put system user_rotation 1`; S90 puts the
originals back). Pass: no crash, no stuck animation, lock screen shows before content. Closes: R24.

**S12. Start the drink-water reminder test (do this first, before section B if you can).** Settings > Notifications: set a
reminder two hours ahead. Check at the end of the pass (S80): it arrived at about the set time; *I drank* and *Skip* put the
notice away without opening the app; changing a timing moves the next one; the three rows hide when the switch is off; the
hour labels follow the 12/24-hour setting. Closes: R90 (the Play Console health declaration is the owner's).

### B. Camera and scanning (T10 item 1, T11, T12)

**S20. Real-photo scan set (about 40 pages).** Letter, receipt, book spread, ID card, glossy page, whiteboard, handwriting,
dark room, hard shadow across a page, white page on a white table, patterned table. For each page record: outline found
untouched (yes/no), crop correct (yes/no), best filter, quality warnings shown. Photos stay on the Mac outside the repo. What to photograph, how, naming and the commands: `docs/testing/REAL_PHOTO_SET.md`.
Run `$D bench` before any detector change (S92). Closes: R81, R56, R25, R84 (record the card-in-guide-on-wood case), R59
(record what happens with a screen showing a document; the owner decides).

**S21. Camera open and close.** From Home open the camera five times (cold, then warm); close by the X, by the Back button
and by the back gesture, with and without captured pages: `$D tapt "<camera tile>" 2`, `$D frames 6 cam-open` to catch
the open, `$D back`. Pass: no black gap, no freeze, no shrinking card, no hint-pill flicker. **Leak check (section 1a):** after one warm
open and close, read `adb shell dumpsys meminfo com.scanpro.android | grep -i -E "TOTAL PSS|^ *TOTAL"`; open and close the camera
**10 more times**, wait 10 s, read it again: total PSS grows by **at most 30 MB**. Record both numbers. Closes: R55, R60 (camera from
Home, no blank flash), R61 (record the guidance pill and corner-dot flicker as seen).

**S22. Shadow and clutter.** A page with a hand's shadow across it on a wooden desk; a patterned mat; a laptop and a
keyboard; a page with a printed dark border. Pass: the blue outline holds the whole shadowed page; auto-capture does not
fire over the patterned mat or on the laptop ("Point at a document"); the dark-border page still captures. **R106:** the
learned page finder is off for 1.0; `adb logcat -d | grep -c ScanProMlRuntime` must print `0` (no model initialised).
Record any outline error on the shadow pages (the cloud's shadow handling is being restored by T2). Closes: R56, R106 (finder
stays off), R64 (1).

**S23. ID card and book.** An ID card on wood, on a dark desk and in the hand, in Document mode and ID card mode (outline
on the whole card, not below its header band; the card alone is saved when outlined); an open book (one steady outline, no
flipping between page and spread; Book A | B order in saved pages); ID card Both sides with a quick Done. Closes: R81 (1)
(2), R53 (Book A | B, ID card art), R101 (ID card quick Done), R112 (ID card on wood and on a dark desk, 9 cards, 3 frames each: count
how many give the whole-card outline; the bench has 6 of 9 so 6 or more is a pass, fewer means a new R row with the photos).

**S24. Steadiness and speed of the live outline.** A page lying still for 20 s: no trembling, no blinking off on a blurred
frame, follows a moved phone without lag; the camera over one minute: frame rate and heat. Measure:
`adb shell dumpsys gfxinfo com.scanpro.android reset`, scan for 60 s, then
`adb shell dumpsys gfxinfo com.scanpro.android | grep -E "Total frames|Janky frames|50th|90th|95th|99th"`. Pass (section 1a, camera preview
running): janky under **10 %**, p99 under **32 ms**, no frozen frame; the phone is not hot. Closes: R81 (3)(4), R64 (5), R55.

**S25. Capture modes and QR.** Document, ID card, Book, Whiteboard if present; QR mode in portrait and landscape (outlines
on the codes; several codes in one frame; history; gallery save; CSV share; batch mode and beep; date picker). Closes:
R60 (QR in landscape), R52 (QR items), R44 (QR items), R101 (QR from a large photo).

**S25b. Book page-turn capture (R151 / F399, R178).** Book mode with Auto capture on, an open book on a desk. Turn 20 pages, some at normal speed and some slowly. Expect one capture per new page, none while a hand passes without turning, none after a small camera bump. Also pause for about a second with a page half turned, then let it land (F406): one capture, of the landed spread. Book mode may capture a page every 1.2 s (F409). Record missed pages, double captures and how long after the turn it fires; if wrong, tune `PageTurnDetector` constants.

**S25a. Auto-capture by default (U2, F395).** Fresh install (after S10's clear): the camera opens with the shutter-row
pill saying Auto; one tap makes it Manual and it stays so after closing the camera. The first time a page is held, the
guidance reads "Hold still: capturing automatically · tap the shutter any time" (wraps cleanly, also at the largest font);
after the first automatic capture it is the short "Hold… capturing". Ten pages on a desk: no capture before the page is
steady. On an updated install that never chose: Manual. Closes: R165.

**S25c. Front camera only (F408).** On a tablet or Chromebook with no back camera, open the camera over a page: the
blue outline sits on the page (not mirrored beside it). `adb logcat -s ScanProCamera` shows no "differ in shape" line.
Mark `BLOCKED (no device)` if none is available. Closes: R182.

**S26. After capture: save sheet and quality messages.** Scan a receipt, a business card and a letter: check the *Scan saved*
sheet and the page-quality messages (blur, glare, dark). Pass: the messages fit the page (a clear page is not flagged);
record any false flag on glossy covers or white-on-white pages. Closes: R36, R25.

**S26a. Scan saved and the asks (U4+U3, F391).** Play build, cleared data (after S10). Scan and save one page: one short
haptic as "Scan saved" opens; the tick pops in (with Developer options > Animator duration scale off it is simply there);
Share as PDF is the full-width first button; at the largest font size the actions and Done / Scan another are stacked and
nothing is cut off. Over three scans, count the sheets: no rating ask before the third scan nor on the install day (set
the date a day ahead for the check, then back); after that Google Play's own review card may appear on a main tab at least
a minute after "Scan saved" (Play may show nothing: its quota); never two asks in one session; the default-PDF-viewer
sheet only on Files in a later session. Note the haptic's strength. Closes: R162.

**S27a. Thumb reach (U6, F396).** One-handed on the largest phone: on the review screen Retake, Delete, Rotate and Save
are in the bottom row (the top bar has Back, Undo, More); on a saved document the bottom bar has Share, Page options and
Add page, clear of the gesture bar; with TalkBack the bar reads left to right. Largest font: nothing cut off except
Save's page count. Landscape still works. Closes: R179.

**S27. Review panels.** A 3-page scan: switch Crop, Filters, Adjust and Reorder in portrait and landscape (the page glides,
no jump); pick each filter (no cut border); drag the sliders on a 12 MP photo; delete a captured page then capture (no Undo
beside "captured"); rotate a page in a document (no Stop row). Measure slider smoothness with `gfxinfo` as in S24.
Closes: R88 (review), R60, R110 (sliders), R64 (3), R82 (crop and reorder controls 48 dp).

**S28. Filters and after scan (T12).** Every filter on five set pages (text page, a page with a logo or photo, a page under
a warm lamp): compare saved pages before and after (small print sharper; a page is about 2600–3300 px long). Crop, rotate,
reorder, delete, undo, save, export a PDF, share (back out of the share sheet). OCR on a printed and a handwritten page;
re-run OCR. Note: the filters are the cloud's benchmarked ones (the Mac's retune is reverted for 1.0, R105/T0b). Closes:
R64, R36, R24 (part).

**S28b. Enhance switch and review speed (R144, F361, F363).** In Settings > Scanning switch "Enhance photos automatically"
off. Scan a page and move a review slider: the Enhance switch under the filter strip stays off and the saved page is not
enhanced. Turn Enhance on for one page of a 3-page scan: only that page changes. Choose Original: the switch is greyed out
with "Original always shows the photo as taken"; another filter makes it work again with its setting kept. With the
phone's font size at its largest, that line sits inside the Enhance row (review and the Document screen's page sheet).
Document screen > page sheet: toggle Enhance (the page redraws); Clean-up > Apply keeps the switch. Swipe to the next
review page and back: the filter strip is there at once. If time allows, time the strip and the finished-page preview with
Perfetto against a build from before T52. On a phone without Google Play services (or with it disabled under Apps): no
Google ML Kit scanner button in the camera, its overflow menu or the camera permission screen, and a camera error says
"Try again, or import photos instead." without naming ML Kit. Switch Enhance photos automatically back on afterwards.
Closes: R144.

**S28c. Capture quality (T71, F370, R146; none of it measured on a phone).** Camera, document mode, release build.
(1) *Focus on the page:* put a page off-centre with something nearer the lens in the middle (a mug); press the shutter
with the outline on the page: the page, not the mug, is sharp, and the shutter takes at most about 0.7 s longer than
before. Take three pages in a row with auto-capture: no added wait after the first. Tap to focus elsewhere, then shoot
within 3 s: the tapped spot is kept. (2) *Hand shake:* with Flash off, shoot while moving the phone slightly: the pill says
"Taking a sharper photo…" for a moment (at most about 1.5 s; ScanPro makes no shutter sound, so there is no extra click),
and the saved page is the sharpest; a steady shot goes straight on. With Flash on or Auto, never more than one shot. On a
phone set up for Japan or Korea (where a shutter sound is required): one click per page and never a burst (F377).
(3) *Glare:* a glossy page (magazine, photo paper) under a ceiling light: the pill says "Glare on the page · tilt the phone
a little" while the reflection is on the page, also when the reflection is not pure white; a plain matt page under the
same light does not. (4) *Dark room:* lights off except a phone screen or a dim lamp: within about 2 s the preview gets
brighter on its own (exposure up to +2 EV; the exposure slider moves); "Too dark · tap for flash" still offers the torch;
turn the lights on: the preview steps back down. Move the exposure slider by hand first: then it stays where you put it.
Note the time from shutter to review for a normal and a blurred shot (threshold: under 2 s, F360). Closes: R146.

**S28d. Curved pages flattened automatically (T78, F380, R158; unmeasured on a phone).** Document mode: photograph
an open thick book page (one page, lines bending towards the spine) and a receipt bent across your hand. Review: the page
opens with Curve ✓ and its orange curve handles already bent; the finished page shows straight text lines (compare with
Curve off). Move a handle: it still bends by hand. Book mode, two pages: each half opens curved. A flat sheet, a flat
page at an angle, a page of photos and a form with boxes: Curve is off and the crop is exactly as before. A corner curled
up on its own is left straight (one bend per edge cannot follow it). Note how long the review takes to open after the
shutter (it reads the page's text lines in the background). Closes: R158.

**S28e. Memory on the largest pages (T87, F383, R159).** Release build, HD capture on if the phone offers it. Scan a
page in a dim room with Auto, then save the same page as B&W, Grey and Whiteboard, and export a 20-page PDF of HD pages.
While each save runs: `adb shell dumpsys meminfo com.scanpro.android | grep -E "TOTAL|Native Heap|Graphics"` (every 2 s).
Record the highest Native Heap and TOTAL. Pass: no out-of-memory, no "Unsaved scans" left behind, and the Native Heap
peak stays within about 150 MB above its level before the save (the filters were measured at under 64 MB above the page
on the desktop; the perspective warp and the export decode use Android bitmaps and were not measured). On a 3 GB or
32-bit phone if one is available. Closes: R159.

**S29. Recover missing documents.** After the tests so far, run *Recover missing documents* (Settings), without moving
anything aside. Pass: it finishes without a crash and reports. (The moved-aside database case needs a rooted or debug
build: record `not run`.) Closes: R43 (part).

### C. Home, Files, Settings

**S30. Home.** After a cold start: the hero does not shrink, the header-scene beam stops; open Home 10 times and watch the
header scenes. Pass: no stutter or distraction (record which scenes if any); **idle total PSS on Home under 250 MB** 10 s after
it settles (`meminfo`, section 1a). Closes: R60, R89 (ask the owner which scenes to
keep).

**S31. Tabs and tab highlight.** Switch Home / Files / Tools / Settings quickly (highlight moves), open Tools twice (Quick
access in place), Settings > a page > back keeps the scroll. Closes: R88 (tabs), R60.

**S32a. Empty results have a way out (U8, F393).** Files: search for "qqq" (no match), tap "Clear filters": the
library is back and the search, Favourites and tag are cleared; do the same with Favourites on and nothing starred, and
with a tag that has no documents. Tools: search "qqq", tap "Show all tools": the tools are back. Repeat at the largest
font size: the buttons are whole and on screen. Closes: R163.

**S31a. Motion (U7, F397; release build).** Open five documents from Files and two from Home: the title moves from the
card into the title bar, and back on Back and on the predictive back gesture, with no flash, double title or jump;
`adb shell dumpsys gfxinfo com.scanpro.android framestats` before and after shows no new janky frames. With Settings >
Accessibility > Remove animations on, screens change at once. Closes: R180.

**S32. Files tab.** Files on a big library (rename, move 50 documents, recycle bin); the storage overview, Folders in and out
(and Back), grid and list; the **search pill** beside "My files" keeps its size (not cramped at large font sizes), typing
filters and the cursor behaves, clear works, the pill hides while files are selected; Files › On this phone with real
phone-made files (use the test folder). Open from Google Drive with a PDF, a photo and a Word file (needs the owner's
account: `BLOCKED` if not signed in). Pass: no layout glitch; Files with 100+ documents scrolls with janky frames under **5 %** and no frozen frame
(`gfxinfo`, section 1a). Closes: R67, R91, R101 (Files), R87 (Files bar), R95 (7) device pass, R110 (Files › On this phone typing).

**S33b. One sheet style (U9, F398).** On a saved document open Share, then "Choose pages and quality…": both sheets
start with the same header (title, Close at the end); Close shuts each; with TalkBack the title is read as a heading,
then Close. Closes: R181.

**S33a. Share in 3 taps (U5, F394).** Open a saved document, tap the share icon, then Share PDF, then a messaging
app: the PDF arrives with the quality and page size shown under Share PDF. "Choose pages and quality…" opens the pages and
quality card. Closes: R164.

**S33. Settings and About, themes.** Settings main page, About, each colour theme in light and dark, one Indian language
(Settings > Language: record the language and set it back). Closes: R85, R19 (device pass; the native-speaker read is the
owner's), R72 (Tools in light and dark, large text with two wide cards per row, the other four languages).

**S34. Tools tab and the tool pages.** Each Tools panel shows two rows and Show all (n); a tool page reads file, main choice,
estimate, button, with More options and How it works folded (open the first time, folded the second); large text and dark
mode; the *review* menu holds whole-scan actions only. Closes: R82, R88 (How it works), R72.

**S35. Widget and shortcuts.** Add the widget, resize through 2 cells, one row, two rows; every button opens the right place;
colours follow the wallpaper (Android 12+) and read in dark mode; long-press the launcher icon: Scan now, Bugs or issues and
Don't remove work; pin a widget and a shortcut; Open by default; cards tilt towards the finger on Tools and Files without
stopping scrolling; tool demos play (animations off shows a still frame). Closes: R70 (3)(4)(5), R83 (2), R52.

### D. Tools (T10 items 2–5)

Run each tool on your own test files. After every tool: `$D dump | head -8` for the result line, and note the estimate
against the real result. Release builds cannot be read with `run-as`: open the result with the app's *Open* and, for a
content check, *Save a copy* to `Documents/scanpro-test` and read it on the Mac with `adb pull`.

**S40. One tool of each group, end to end.** Merge, Split, Organise pages, Compress, Protect then Unlock, Watermark, OCR,
PDF to Word, PDF to Excel (`$D tapt "PDF to Excel" 3`, `$D pick scanpro-table.pdf 3`, `$D tapt Start 6`), Office to PDF,
Images to PDF. Pass: each produces a result with the right page count and size; the estimate is within about 20 % of the
result; a protected result is protected again with the same password. Closes: R80 (first part), R52 (each new tool on a real
and a protected PDF), R44 (OCR / text conversion of a scanned PDF, insert pages with a protected second PDF), R104 (part).
Also open **every** tool once on this release build: none crashes or closes at once (the R8 keep rules were checked against
the mapping only, F330), including OCR, the QR scanner, Translate and one tool that writes text (Edit PDF text or Fill
forms). Closes (with S67): R2 (part).

**S41. Redact text on a file with comments and form fields.** Then search the output for the redacted words in a desktop
PDF reader (pull the saved copy). Pass: the words are gone from the text layer, not just covered. Closes: R80.

**S42. Progress card and cancel.** A quick tool on a small PDF (Rotate, Protect, Compress): the card stays about two seconds,
the ring closes to 100 % with the figure counting up, the tick, then the result; Merge several large files: real progress,
then the short finish; Cancel and Back still ask while the tool works; with animations off (Developer options) the card
neither arrives nor waits; the card is centred upright, shows the dial beside the text in landscape, largest font size
legible; a tool that never reports a count (Unlock): the card keeps its size when the % appears. Notification:
start a long Compress or Merge, pull down the notification, tap Cancel (stops with "cancelled", notification goes).
Closes: R86, R66, R83 (1), R87 (task banner: long task on Home, Files and the document screen, banner after 0.7 s with Stop).

**S43. Edit PDF text (item 3).** On a bill or letter made in Word (use your own 1-page text PDF): tap a line, change a word,
Apply (page redraws in the same font), change bold, size and colour, Add text on an upright and a turned page, Save, open
the result and search for the old word (not found). A scanner-app PDF (a picture): the editor says there is no text.
Replace one line of a paragraph with a long sentence with Text wrapping on Auto (lines below move down, stop at the next
gap; a table or picture under the paragraph does not move). Type a line in Hindi, Kannada, Malayalam, Tamil or Telugu
(joined letters, in the preview and the saved PDF in another viewer). Pinch zoom and drag, tap a small line, Find and replace
on several pages, Changes list, Undo and Redo, Move a line with the arrows, Save with your own file name. **Also:** Apply with
nothing changed then Undo; Replace all; a long receipt page (R104). **Save fails:** with storage nearly full (S65) the
editor keeps your edits and shows the reason (R107). Closes: R71, R73, R104 (Edit), R107.

**S44. Image tools.** With a 12 MP camera JPG, a transparent PNG and a screenshot: Compress (size presets, preview updates in
about half a second, a missed target says so), Convert (default format, "already a PNG" disables the button, transparency
notice, several pictures with the same name all in the zip), Resize (Fit by default, enlarging warning, PNG stays PNG), Crop
(corners, edges, move, each ratio, Rotate, Mirror, Reset; PNG keeps transparency). Pass: estimates marked "About" are close
to the real results. Closes: R69, R101 (Compress at Maximum on a photo PDF now shrinks; Rotate all with gallery picks).

**S45. The nine newest tools and Compare.** Compare (two files; **a protected file asks for its password**, original first
then changed; with two different passwords the result says it is locked with the changed file's password; the result opens
only with that password), Annotate, Batch (20 files), Straighten (a scanned page), Add image or stamp, Remove hidden data,
Bookmarks (a long report), PDF/A (a protected PDF, a filled form, a page with CMYK), Fill scanned forms (also in Hindi). Check
the layout with the keyboard up, the demo animation, and open each output in another PDF reader (annotations, stamps,
bookmarks); run a PDF/A output through veraPDF on the Mac. Cancel a Save in Annotate, Bookmarks and Fill scanned form: the
work comes back. Closes: R96, R99 (first and fourth parts), R100 (T5 on a device), R104 (Batch).

**S46. Multi-page and render-based tools.** On a PDF of **three or more pages**: Greyscale, Invert, Crop (auto), Redact text,
Redact areas, PDF/A export. Pass: each finishes on page 2 and 3 (before F323 each failed on page 2 where the platform
refuses a second open page). Closes: R104 (the PdfRenderer fix), R52 (blank pages and greyscale use PdfRenderer).

**S47. Merge, Split and the rest of R99.** Merge a front and a back scan with Alternate pages on and off; split a long report
by chapter and by 5 MB; Find personal details on a real invoice or ID scan with OCR text; Bates numbers on a 3-page PDF; Same
settings on another PDF after Compress and after Redact; Merge with bookmarks; Protect PDF on a file that needs a password
(the notice shows, no password fields; *Remove password first* switches to Unlock; a plain PDF shows the fields; one with only
editing restrictions shows the fields). Closes: R99, R68, R80.

**S48. File info and metadata.** Open a camera photo with location (see GPS, Remove location, check the copy in a map app
shows none and is not turned sideways), a DOCX (edit the title, open the copy in Word), an MP3 (edit artist; Android 7 is
read only), an MP4, a ZIP, a HEIC and a RAW; Export JSON and CSV; confirm the release build (R8) still reads audio tags and
XMP. Closes: R92 (device part; the LGPL question is the owner's).

**S49. Sign PDF and colours.** Sign PDF > Signature and > Text or date, tap the rainbow "+" swatch, drag over the hexagons, type
a hex code, *Use colour*; *Save for next time* reads on one line at 1.3x font size; sign with a dot; sign a rotated PDF; a
digitally signed PDF shows the notice; with TalkBack on, the colour grid says "Chosen colour #RRGGBB" and offers Next colour /
Previous colour. Closes: R65, R60 (sign with a dot), R83 (3), R44 (signing a rotated PDF).

**S50. Pickers and the share sheet.** The photo picker and file picker flows used by the tools (via `$D pick`); Translate into a
new language asks once before downloading (R83 (4)); a very large honest PDF (200+ MB) still runs through Compress and Merge
(R83 (5)). Closes: R83. **R108 (picker with no handler):** do not disable the system picker on the owner's phone. Run this on
an emulator image without a document-picker app if one exists; otherwise record `BLOCKED (needs an emulator)`.

### E. Background work and Android 15 (R109, R83)

**S51. Editors changed by the tools audit fixes (R113).** Redact areas: draw a box, Back asks "Discard your boxes?", Keep editing keeps it; pinch-zoom
about the fingers to 5x, pan with two fingers, draw a box at 3x over 8 pt text, check the saved copy covers it exactly. Straighten pages: change a
choice, Back asks; untouched Back closes. Add image or stamp and Annotate: place, drag and save once each. On a 360 dp-wide screen (Display size
largest) no button or field is cut off. Redact text: redact "Ann" in a file that also says "Annual": with Whole words on only "Ann" is blacked out,
with it off "Annual" is too; the row of matched pages scrolls and shows each page's boxes. Annotate: pinch at a corner of the page, the corner stays
under the fingers. Sign PDF: drag a signature to each edge and corner, it stays whole; save and check the copy cuts nothing off. Closes: R113.

**S60. Long export, then the app to the background.** Start a long Merge or Compress (the 150-page file), then
`adb shell input keyevent KEYCODE_HOME`, wait 60 s, reopen with `$D launch`. Check the foreground service while it runs:
`adb shell dumpsys activity services com.scanpro.android | grep -i -E "foreground|OperationForegroundService"`. Pass: the
operation finishes or reports a clear message; a long tool finished in the background takes the "Working…" notification
down; **no crash or ANR** (`$D crashes`). R109 asks for the Android 15 data-sync limit (about 6 hours of data-sync
foreground time per 24 h): the budget cannot be used up on demand, so run three long exports back to back while backgrounded
and watch `adb logcat -d | grep -i -E "ForegroundService|startForeground|OperationForegroundService|ScanProCamera"`: if
`startForeground` is refused the service must stop quietly (no crash, no ANR). Closes: R109 (device part), R83 (1).

**S61. Camera that refuses the full setup.** On this phone the camera steps down only if CameraX reports an error; if you
can force one (another app holding the camera), check logcat `ScanProCamera` shows the step-down and the preview returns.
Otherwise record `not reproducible`. Closes: R109 (part), R98 (CameraSetup).

### F. Speed and stress (T13)

**S62. Frames on Home, Files, Organise.** For each of Home, Files and Organise (a 100+ page PDF): fling-scroll for 10 s with
`gfxinfo` reset before and read after (as in S24). Pass (section 1a): janky under **5 %**, p99 under **32 ms**, no frozen frame (over 700 ms). Also scroll the
PDF viewer on a 100-page PDF (fling, then pinch zoom) and the Crop editor (drag a corner and an edge), and Files with 500+
files. Closes: R55 (F166), R88, R89; fills the SMOOTHNESS_CHECK table (`docs/testing/SMOOTHNESS_CHECK.md` scenarios 1–13).

**S63. A 50-page document.** Capture or merge 50 pages: scroll, export a PDF, Merge it with another. Peak memory:
`adb shell dumpsys meminfo com.scanpro.android | grep -E "TOTAL|Java Heap|Native Heap"` during the export; also capture 10 photos
in a row and record the peak. Pass: no crash, no out-of-memory message; **peak total PSS under 400 MB during a 10-page scan** (section 1a; for the 50-page
export only record the number). **Also record battery and heat** (R131): note `adb shell dumpsys battery | grep -E "level|temperature"` (temperature is in tenths of a degree) before the 50-page document and again at its end, plus the phone's own battery percentage. Pass: no thermal warning, temperature under 42.0 °C (420), and no more than about 10 percentage points of battery for the whole step; record the numbers, a miss becomes a new R row. Closes: R110 (memory), R101, R131.

**S93. Auto-capture steadiness (T73, F372).** Camera in Document mode with Auto-capture on, a page on a desk. (a) Hold the phone still over the page: the outline stops trembling and the shutter ring fills and fires after about a third of a second. (b) Slide the phone or the page very slowly sideways (a few millimetres a second) for 5 s: the ring must not complete and no photo is taken until you stop. (c) Move the page quickly, then stop: nothing fires while it moves, and one photo fires after it has been still. (d) Hand-held, normal tremor: it still fires. Pass: (a) and (d) fire, (b) and (c) never fire while moving. Record a fail with the speed of the drift. Closes: F372 device check.

**S64. Large files.** Open a 100 MB PDF from Downloads and from Drive (the app must not copy the whole file before showing it);
make an ID copy PDF and check its size and sharpness; outline a page and watch the strip thumbnail redraw; tap Done at once
after one-side ID shots; Back up all (time it) and restore with a password. Closes: R110, R101.

**S65. Rotate, kill, low storage, Don't keep activities.** Rotate during a scan and during a save (the `user_rotation` setting of S11); `$D stop`
(a force-stop) mid-export, then reopen (no corrupt document, a partial output is not listed); storage nearly full: read the free space with `adb shell df /sdcard`, then fill all but about 200 MB with a named file
(`adb shell "dd if=/dev/zero of=/sdcard/scanpro-fill.bin bs=1M count=<free MB minus 200>"`), run a Save and a tool, expect
the plain "Not enough free space" message and no crash, then **delete it at once** (`adb shell rm /sdcard/scanpro-fill.bin`);
Developer options > "Don't keep activities" on, go through scan, review, a tool and Settings, then switch it off. Pass: state
survives or is restored; no crash. Closes: R55, R88, R107 (Save fails with the reason).

### G. Backup, lock and compatibility

**S66. Backup, restore, app lock.** Back up everything with a password, restore it on a cleared app (S10 state; only with the owner's yes, stop rule 7, otherwise `BLOCKED (owner data)`): documents,
tags, favourites and created dates return; a wrong password says so; app lock and *lock on leaving* behave; a locked folder
re-locks after 30 s in the background (`FolderLock`) and the screen is not captured in the recents (`FLAG_SECURE`). Closes:
R44, R7, R101 (Back up all).

**S67. Android 17 and a tablet.** Needs an Android 17 device or emulator and a tablet or foldable: run S21, S27, S32, S40 and
the camera in landscape on it (camera and editors work in both orientations, nothing cut off or locked). Also: a long Merge
or Compress keeps its "Working…" notification and survives leaving the app; predictive back on every full-screen editor
shows its preview and goes to the right place; notifications arrive and their buttons work; app lock works on leaving and
returning. Mark `BLOCKED (no device)` if none is available. Closes: R2 (with S40).

**S68. Other phones (OEM).** One Xiaomi-family and one Samsung or OnePlus phone: S21, S27, S40, S60 and the landscape editors
(a side punch-hole camera must not cover the edge controls of crop, mark-up, page preview, Edit PDF text, Extract images
picker, camera). Mark `BLOCKED (no device)` if none is available. Closes: R98.

**S69. Accessibility pass.** One pass on the release build, TalkBack on, for these screens: Home, scanner, review, document, Files, Tools list, one tool result, Settings, the app lock screen. TalkBack: every control is announced with a name and a role, swipe order follows the screen, disabled controls say so (the move up and down buttons on a 1-page document, R132). Then Settings > Display > font size and display size at the largest: nothing is cut off or overlaps, every action is still reachable. Then contrast and targets by eye on light and dark themes, and with a dynamic-colour wallpaper: text and icons readable, no meaning carried by colour alone, touch targets at least 48 dp. Record each failure as an R row with the screen. Pass: no unlabelled control, no clipped text at the largest size. Closes: R132.

### H. The end of the pass

**S80. Reminder check (S12).** Closes R90 (see S12). Then `$D log-stop && $D crashes` for the whole pass.

**S90. Clean up and undo every change you made to the phone.**

```bash
$D cleanup
adb shell settings put system user_rotation <the value you noted in S11>
adb shell settings put system accelerometer_rotation <the value you noted in S11>
adb shell rm -f /sdcard/scanpro-fill.bin
```

Set Developer options > "Don't keep activities" back off; set the app language back; switch app lock and the test reminder
off; delete only the files you created from the app's storage, by name (`cache/exports` also holds the owner's results).
Pass: `git status --short` shows nothing new from this pass; the phone is as found.

### Debug build only (needs its own install; run after the release steps)

**S92. Detector benchmark on the phone.** The benchmark needs the debug app and its test APK; the release data is untouched.

```bash
.claude/skills/run-scanproultimate/driver.sh build-start :app:installDebug :app:installDebugAndroidTest   # no PKG: the debug app
.claude/skills/run-scanproultimate/driver.sh build-wait 75
.claude/skills/run-scanproultimate/driver.sh bench
```

Pass: the benchmark reports every scene (12 scenes, IoU and corner error); compare with the desktop `scripts/scan-bench`
numbers on the board (T2 changes the detector: record the numbers before and after). Closes: R56 (device benchmark), R81.

## 4. R rows without a device step here

R120 (page-number wording, kept for 1.0 by decision), R93, R97 (parked until after launch, then compare both detectors on the S20 set) and R103 (owner only: Play
Console declarations; the privacy-policy page is live since 2026-12-04, and only its link in Settings is still to be
opened once on a phone) are not phone checks. R50 was closed (dropped, not in the code), and R95 (1) was built in
F436 after the owner's decision; its phone check is R203. R59 and R84 are recorded in S20 for the
owner's decision. R61 is recorded as seen in S21; its fixes are separate tasks.

Checks that need another maker's phone (Samsung, Xiaomi, Pixel, Huawei, Oppo, Vivo, old or small devices) are grouped by maker in R401 of `AUDIT_FINDINGS.md`.

## 5. What a pass or a fail means

- **PASS**: you did the step as written and saw the "Pass" result; evidence is a number, a screenshot path or logcat lines.
- **FAIL**: you saw something else, or a number missed a limit in section 1a (**a P1 row**): add an R row (`R<next>` in `AUDIT_FINDINGS.md`, Open table) with the tool, the screen,
  the steps, and the logcat lines, and post it on the board. A cosmetic difference is `FAIL (look)`.
- **BLOCKED**: you could not do it (no device, no account, no paper): say why; the owner or the coordinator decides.
- **NOT RUN**: you skipped it: say why. Never write PASS for a step you did not run.

## 6. Results table (copy it, fill it, post it on the board, then one line per R row into `AUDIT_FINDINGS.md`)

Pass date: ____  Commit: ____  APK: ____ MB  Phone: ____ (Android __)  Agent: ____

| Step | R/F IDs | Result (PASS / FAIL / BLOCKED / NOT RUN) | Evidence (numbers, screenshot path, logcat lines) | Notes / new R row |
|---|---|---|---|---|
| S01–S04 setup | | | | |
| S05 cold start (5 runs, ms) | R88, R24 | | | |
| S06 test material | | | | |
| S10 first run | R70, R53, R24 | | | |
| S10a camera first | R160 | | | |
| S11 launch + app lock + rotation | R24 | | | |
| S12 / S80 reminder | R90 | | | |
| S20 real-photo scan set (40 pages) | R81, R56, R25, R84, R59 | | | |
| S21 camera open/close, leak check (PSS before / after 10 cycles, MB) | R55, R60, R61 | | | |
| S22 shadow, clutter, finder off | R56, R106, R64 | | | |
| S23 ID card and book | R81, R53, R101, R112 | | | |
| S24 live outline steadiness, gfxinfo | R81, R64, R55 | | | |
| S25 capture modes and QR | R60, R52, R44, R101 | | | |
| S25a auto-capture by default | R165 | | | |
| S25c front camera only | R182 | | | |
| S26 save sheet, quality messages | R36, R25 | | | |
| S26a scan saved and the asks | R162 | | | |
| S27a thumb reach | R179 | | | |
| S27 review panels | R88, R60, R110, R64, R82 | | | |
| S28 filters and after scan | R64, R36 | | | |
| S28b Enhance switch, large font, no Play services, review speed | R144 | | | |
| S28c capture quality | R146 | | | |
| S28d curved pages | R158 | | | |
| S28e memory on the largest pages | R159 | | | |
| S29 recover missing documents | R43 | | | |
| S30 Home, idle PSS (MB) | R60, R89 | | | |
| S31 tabs | R88, R60 | | | |
| S31a motion | R180 | | | |
| S32a empty results | R163 | | | |
| S32 Files | R67, R91, R101, R87, R95, R110 | | | |
| S33 Settings, themes, language | R85, R19, R72 | | | |
| S25b book page-turn capture (20 pages) | R178 | | | |
| S33a share in 3 taps | R164 | | | |
| S33b one sheet style | R181 | | | |
| S34 Tools tab, tool pages | R82, R88, R72 | | | |
| S35 widget and shortcuts | R70, R83, R52 | | | |
| S40 one tool per group, every tool on release | R80, R52, R44, R104, R2 | | | |
| S41 redact text | R80 | | | |
| S42 progress card, cancel | R86, R66, R83, R87 | | | |
| S43 Edit PDF text | R71, R73, R104, R107 | | | |
| S44 image tools | R69, R101 | | | |
| S45 nine newest tools + Compare | R96, R99, R100, R104 | | | |
| S46 multi-page render tools | R104, R52 | | | |
| S51 audit-fix editors | R113 | | | |
| S47 merge, split, R99, Protect | R99, R68, R80 | | | |
| S48 file info | R92 | | | |
| S49 sign PDF and colours | R65, R60, R83, R44 | | | |
| S50 pickers, translate, large PDF | R83, R108 | | | |
| S60 long export in background | R109, R83 | | | |
| S61 camera step-down | R109, R98 | | | |
| S62 frames Home/Files/Organise/viewer | R55, R88, R89 | | | |
| S63 10-page scan peak PSS (MB), 50-page document, battery and temperature | R110, R101, R131 | | | |
| S64 large files, backup timing | R110, R101 | | | |
| S65 rotate, kill, low storage, activities | R55, R88, R107 | | | |
| S66 backup, restore, app lock | R44, R7, R101 | | | |
| S67 Android 17 + tablet | R2 | | | |
| S68 other phones | R98 | | | |
| S69 accessibility: TalkBack, largest font, contrast | R132 | | | |
| S92 detector benchmark (debug) | R56, R81 | | | |
| Crashes / ANRs after each section A–H | all | | | |

How to paste into `AUDIT_FINDINGS.md`: for each R row you touched, add one sentence to its Problem cell, for example
`Phone pass 2026-12-05 (release, <commit>): S21 PASS (5 cold + 5 warm opens, no gap), S24 FAIL (janky 14 %, see R1xx).`
Do not move rows to *Fixed*; the coordinator does that after review.

## 7. T117 code-structure tidy-up: owner's manual device check (2026-12-05)

Not a runbook step and not part of the section 6 table: the owner ran this by hand after the package moves and file splits of T117 (`docs/CODE_STRUCTURE_AUDIT_2026-12-05.md`) were built and tested locally, tree `a1297e9` plus the docs commit `98e8c69`.

- **What was to be looked at:** camera (start, capture, flash, zoom, ID card mode, QR mode, import from the gallery), review with crop, and the tool, library and document screens.
- **Result as reported by the owner:** done; no failure or crash was reported to the agent.
- **Not recorded:** which phone and Android version, the release or debug build, the per-item results and any numbers, screenshots or logcat lines. The agent did not see the device and cannot add evidence; if a P1 limit from section 1a mattered, it was not measured here.
- **Rule:** the owner's report is recorded as stated. Add a line here, or an R row in `AUDIT_FINDINGS.md`, if any item is found to have failed.
