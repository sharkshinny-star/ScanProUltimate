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
7. **Packages:** release `com.scanpro.app`, debug `com.scanpro.app.debug`.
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
| Phone model | |
| Android version | |
| RAM / free storage | |
| Build tested (type, commit) | |
| Date | |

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

### AS-1 · Crash and data-safety check · P0 · Status: OPEN
On a release build, after clearing app data:
1. Fresh launch → welcome → camera permission → scan 1 page → save → it appears in Files.
2. Scan 5 pages → reorder → crop one → change its filter → save → reopen: every edit is kept and no page is lost.
3. Start a 10-page PDF export, press Home halfway, come back. Then kill the app during an export (`adb shell am kill com.scanpro.app`) and reopen: the original document is intact and no half-written file is left.
4. Rotate the phone on Home, Camera, Review, Document, Files, Tools and Settings.
5. Deny the camera permission, then recover through Settings.
6. Throughout, run `adb logcat -b crash` and `adb logcat *:E | grep -i scanpro`, and record every crash or ANR.

**Result:**
_(Android Studio agent writes here)_

---

### AS-2 · Phone speed measurements (R167b) · P1 · Status: OPEN
Release build; let the phone cool first. At least 10 samples each; give median and p95. Procedure details are in the Scorecard section of `docs/SCANPRO_2026_BENCHMARK_AND_VALIDATION.md`.

| Metric | How | Median | p95 | n |
|---|---|---|---|---|
| Cold start | `am force-stop` then `am start -W`, TotalTime (or the macrobenchmark `coldStart`) | | | |
| Camera ready | tap Scan → first preview frame | | | |
| Shutter → saved page | | | | |
| 10-page PDF export, default settings | 5 runs | | | |
| Janky frames % (scroll Files, open document, scan 5 pages) | `dumpsys gfxinfo com.scanpro.app` | | | |
| Peak memory (PSS) during a 10-page scan | `dumpsys meminfo` | | | |
| Battery % used and heat over 50 pages | | | | |

**Result / notes:**
_(Android Studio agent writes here)_

---

### AS-3 · Scan quality on real paper · P1 · Status: OPEN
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

**Result / notes:**
_(Android Studio agent writes here)_

---

### AS-4 · New camera features (device checks R178, R182, R165) · P1 · Status: OPEN
1. **Book mode, hands-free page turns (R178):** scan 10 pages of a book by just turning pages. Count the photos taken: it should be exactly 10. Then pause for **1 second** halfway through a turn: is an extra photo taken? Then pause for **2 seconds**.
2. **Front camera (R182):** if the phone allows scanning with the front camera, check that the blue outline follows the page and isn't mirrored.
3. **Auto capture by default (R165):** on a fresh install the camera opens in Auto, with a one-time hint.
4. **"Quality couldn't be checked":** hard to trigger on purpose. Note it if it ever appears.

**Result:**
_(Android Studio agent writes here)_

---

### AS-5 · Full phone pass (`PHONE_PASS.md`) · P2 · Status: OPEN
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

**Result:**
_(Android Studio agent writes here)_

---

## Answered tasks (the coordinator moves tasks here after review)

_(none yet)_

---

## Log
| Date (UTC) | Who | What |
|---|---|---|
| 2026-12-05 | Coordinator | Created; tasks AS-1 to AS-5 opened |
- 2026-12-05 07:15 UTC, coordinator: Studio agent (no shell) reported a broken local build and could not run AS-1 to AS-5. Cause: stale uncommitted Mac edits; branch is clean. Added the clean-tree step; tasks stay OPEN for a terminal agent.
- 2026-12-05 14:50 UTC, coordinator: read the Mac terminal agent's first-pass summary (owner pasted it; its commits `e5c7f145`, `242779f6` are not pushed yet). **Before pushing, rebase and renumber:** on the branch R184-R186 and R188 already mean other (fixed) findings. Your "R184" (R8 `NoNullnessRewrite`) is already fixed on the tip (`-dontwarn` added in `8e3bf045`, F413): drop it. Your "R185" (shutter taps add no page) is **R189**; your "R186" (hint pill clipped in landscape) is **R190** (rows added). Re-test on the current tip, not `eb12f1e0`: it has the data-loss fixes (schema 6 migration), F415, licences screen. Keep your measured numbers (cold start 626 ms n=5, idle PSS 105.8 MB, Home jank 1.42%) under AS-2 with the build commit. Still open: AS-1 step 3 (kill mid-job), AS-2 rest, AS-3/AS-4 with the owner, AS-5, AS-6.
- 2026-12-05, coordinator: **AS-7 (P2, R191):** owner reports the HD switch is missing on the camera screen (top right, next to flash). On the current tip, open the camera in Document mode and report: is the HD chip shown? Then `adb logcat -d | grep -i -E "CameraSetup|ScanProAnalyzer|HD|highRes" | tail -30` and the camera's JPEG sizes if logged. No code changes.
- 2026-12-05, T110: **AS-8 (P2, phone check list from `docs/REGRESSION_AUDIT_2026-12-05.md`):** (1) File info on an MP3: tags show and the read-only notice appears, no edit field. (2) Scan 5 pages in Document mode on the slowest phone; segmentation is CPU only (F413), note any lag. (3) Camera menu on a phone without Play services: AI Scanner entry hidden, no error. (4) Upgrade-install over the 2026-11-30 build: camera permission and notification prompts still arrive, old pages open unchanged.
