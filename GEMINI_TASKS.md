# Tasks for Gemini (Android Studio on the owner's Mac, phone connected)

Last updated: 2026-12-06. Written by the coordinator session. Paste the prompt at the bottom into Gemini.

## What this is for

Cloud sessions cannot see a phone. You can. Your job is the work that needs the device: run the phone checks, record
what happened, and report failures. You do not design features or change app code unless a task here says so.

## Read first (short)

1. `AGENTS.md` and `CLAUDE.md`: project rules. They apply to you.
2. `ANDROID_STUDIO_TASKS.md`: "Standing rules", "Before any task: clean working tree", then the open tasks.
3. `AGENT_HANDOFF.md`: current state (first section only).

## Rules (the ones that matter most)

- Branch `claude/awesome-clarke-ussjo3` only. `git pull --rebase` before work and before every push. Never merge,
  never force-push, never create branches or pull requests.
- Before building: `git status`. Never commit Android Studio's own edits to `build.gradle.kts` or
  `gradle/wrapper/gradle-wrapper.properties`. Never print or commit signing keys or `local.properties`.
- Install the app only with `bash scripts/phone-release.sh --serial <serial>` (add `--debug-too` for the debug app).
  Start it and any Gradle command in the background and wait for it; the IDE tools time out after about 3 minutes.
- App IDs: release `com.scanpro.android`, debug `com.scanpro.android.debug`.
- Never record a check as passed unless you ran it and saw the result. If you could not run a step, write
  "NOT RUN" and why. Judge smoothness on the release build, not the debug build.
- Never uninstall the app or clear its data unless the task says so (it deletes the owner's scans).
- British English in anything you write. Docs-only commits end with `[skip ci]`.
- If something fails, do not fix the code. Record it (steps, expected, actual, screenshot or logcat lines) and go on.

## What to do, in this order

| # | Task | Where the steps are | Needs |
|---|---|---|---|
| 1 | Build and install the current branch tip | `scripts/phone-release.sh` | phone |
| 2 | Home tour and first run (R193) | `AUDIT_FINDINGS.md` row R193 | phone, cleared debug app only |
| 3 | UI fixes: password boxes, Go to page, folder box, delete buttons (R194); slider names read by TalkBack (R196; the tooltips were withdrawn, F428) | rows R194, R196 | phone |
| 4 | Shadow removal in Auto and Colour filters (R195) | row R195 | phone, a sheet of paper |
| 5 | AS-9: the 22 P1 device checks | `ANDROID_STUDIO_TASKS.md`, AS-9 | phone |
| 6 | AS-1 step 3 and AS-2 (what is still open) | same file | phone |
| 7 | AS-5 full phone pass | `PHONE_PASS.md` | phone |
| 8 | AS-3, AS-4, AS-6 | same file | phone plus the owner (paper, a book, other scanner apps) |

For task 2 use the debug app (`com.scanpro.android.debug`) so the owner's real scans are untouched.
Tasks 8 need the owner's hands; ask the owner before starting them and skip them if they are not available.

## Extra task when the owner asks: iLovePDF saving comparison

Follow "Required first: compare with the iLovePDF app on a phone" in `docs/SAVING_BEHAVIOUR_PLAN.md`: 13 observation
checks on iLovePDF, the same on ScanPro, results written into that file. Observe only; do not change ScanPro code.

## How to record results

- In `ANDROID_STUDIO_TASKS.md`: under the task, set its status and add one line per step: `PASS`, `FAIL` or `NOT RUN`,
  with the build commit (short hash), the phone model and Android version.
- In `AUDIT_FINDINGS.md`: for each R row checked, add the result to the row (date, commit, PASS or FAIL and what was
  seen). Do not move rows or renumber them. If you find a new problem, do not invent an R number: describe it under
  "Log" in `ANDROID_STUDIO_TASKS.md` and the coordinator will number it.
- Commit the docs (`[skip ci]`), `git pull --rebase`, push.

## Prompt to paste into Gemini

```
You are working on the ScanPro Android project on this Mac with a phone connected over adb.
Read GEMINI_TASKS.md in the project root and follow it exactly: read the files it lists, obey its rules,
then do its tasks in order starting from task 1. Run shell and Gradle commands in the background and wait
for them. Do not change app code. After each task, record the results as GEMINI_TASKS.md describes,
commit, pull with rebase and push. Stop and tell me if a build fails, if adb shows no phone, or if a task
needs me to hold the phone or paper. At the end give me a short table: task, PASS/FAIL/NOT RUN, notes.
```
