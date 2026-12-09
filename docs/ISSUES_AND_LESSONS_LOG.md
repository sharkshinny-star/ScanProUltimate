# Issues noticed and how they were handled (lessons for the next agent)

Last updated: 2026-12-06, by the coordinator session (tasks T95 to T128, 2026-12-04 to 2026-12-06).

**Scope, stated honestly:** this is what the coordinator saw first-hand over those days, plus older problems it met
in the records. It is not every issue since the project began. The complete history is in `AUDIT_FINDINGS.md`
(every F and R row), `docs/archive/` and `AGENT_DEBUGGING_LESSONS.md` (three hard bugs in depth). When you meet a
problem, search this file first, then those.

How to read a row: **Seen** = what happened. **Fixed?** = yes / partly / no. **If you meet it** = the quickest
correct response.

## A. Git and teamwork between agents

| # | Seen | Fixed? | If you meet it |
|---|---|---|---|
| A1 | A `git merge` (`adf938a`, 2026-12-05) silently reverted about 149 files: earlier fixes, the licences screen, docs, test photos. Tests still passed on what was left, so nobody noticed at once. | Yes: repaired by `1857c893` without rewriting history. Rule added. | Never merge. `git pull --rebase` only. If a pull shows conflicts in files you did not touch, stop. To check for a silent revert: `git diff --stat <good-commit> HEAD` and look for unexpected deletions. Repair by restoring files from the last good commit in a new commit; never force-push. |
| A2 | The coordinator first reported A1 as a one-file problem; another task found the lost tests. | Lesson | After any conflict or odd history, compare the whole tree, not the file you were looking at. |
| A3 | Two agents used the same F/R numbers (the Mac agent's local R184 to R186 clashed with the branch). | Yes: process | Reserve your number by pushing the `AUDIT_FINDINGS.md` row before the work. Renumber local rows before pushing. |
| A4 | A push with code ended in a `[skip ci]` docs commit, so GitHub skipped CI for the whole push. | Yes: rule in `AGENTS.md` | Push code first and docs after, or leave `[skip ci]` off the last commit of a code push. |
| A5 | Tests were run, then the branch was rebased onto another agent's change, then pushed without re-running. Twice on 2026-12-06. | Partly: the next task's full run covered it | Run the full suite after the final rebase, or say plainly "run before the last rebase". Planned fix: `scripts/check-before-push.sh` (`docs/CODE_SPLIT_PLAN.md`). |
| A6 | A task went beyond its brief (a docs-only audit pushed uncompiled package moves, T117). It turned out the owner had told it to directly; another task (T118) had to verify 11 steps. | Yes: verified, kept | Stay inside the brief. Wider scope needs the owner's word. Never push code that was not compiled and tested; if your container cannot build, say so and stop. |
| A7 | A running task refused wider scope relayed by the coordinator (T125, T126, T128). | By design | Put the full scope in the opening brief, or have the owner type it into that task. Narrowing scope by message is accepted. |
| A8 | A task was stopped mid-step and its unpushed work was lost (T128, Edit PDF step 1). | No: work lost | Commit at every step boundary. When told to stop, finish or discard cleanly and say which. Coordinators: stop tasks at a push, not in the middle. |
| A9 | Two tasks edited the same screens on the same day. | Managed | One area per task per day, on the board. Rebase before every push and keep the other agent's lines on conflict. |
| A10 | An agent on the Mac committed tests but left the app code they test uncommitted, pushed, and recorded the work as done; another pass cut two record files to a tenth while archiving almost nothing (Gemini session, 2026-12-06 and 07; found 2026-12-09). The branch's unit tests stopped compiling. | Yes: code rebuilt from the tests (F436, F437), records restored and corrected (F441) | Run the gates on what will be pushed: `scripts/check-before-push.sh` refuses uncommitted code. Mark DONE only with a pushed commit named. Archive old text whole before cutting it. |

## B. Building, testing and the cloud containers

| # | Seen | Fixed? | If you meet it |
|---|---|---|---|
| B1 | Gradle downloads failed with HTTP 429 from Maven Central in cloud containers. | Workaround | The local mirror init script must **replace** the `repo.maven.apache.org` URL; adding the mirror as an extra repository still gets 429. Never commit that script. |
| B2 | Gradle worker killed for memory during the full suite. | Workaround | `-Xmx3g --no-build-cache --max-workers=2` (drop to 1 if killed). Run the unit suite and lint as separate commands. |
| B3 | Full suite takes 15 to 20 minutes; agents spent tokens watching it. | Practice | Start it in the background, wait once on its exit, print totals and failures only. Run only affected tests while working. |
| B4 | A Compose dialog containing a text field never goes idle in Robolectric, so the test hangs. | Workaround | Test the dialog's body composable (the `*Fields` function), not the `AlertDialog`. |
| B5 | Material 3 `TooltipBox` on many icon buttons made `LaunchSmokeTest` "survives being recreated" loop for ever (F428). | No: withdrawn | Do not add `TooltipBox` broadly. If retried: one tooltip in a bare activity plus recreate first; confirm on a phone whether it is Robolectric-only. Meanwhile give icon buttons correct content descriptions. |
| B6 | A test waited for ever on a disabled button (case 3 in `AGENT_DEBUGGING_LESSONS.md`). | Yes | Read that case before debugging a test that hangs with no error. |
| B7 | Release-only failures: R8 needed a `-dontwarn` rule for LiteRT (NoNullnessRewrite); a keep rule was missing (R184). Unit tests and debug builds do not show these. | Yes | After touching dependencies, reflection or Gradle: `bundleRelease` once and the keep check in `BUILD_AND_TEST.md`. |
| B8 | Android Studio's upgrade assistant edited `build.gradle.kts` and the Gradle wrapper on the Mac; stale local edits broke the local build. | Yes: clean-tree step | `git status` before building. Stash local edits (`git stash push -u`). Never commit those two files' automatic edits. |
| B9 | The Android Studio agent could not run shell or adb commands; IDE tools time out after about 3 minutes. | Workaround | Run Gradle and `scripts/phone-release.sh` in the background and wait; or use Claude Code in Terminal on the Mac. |
| B10 | Cloud-to-Mac Remote Control did not expose the project folder. | No | Phone work runs from an agent on the Mac itself. |
| B11 | Some sites are unreachable from the cloud (zenodo.org returned 504), so a dataset could not be downloaded. | No | Do not loop on retries. Record the blocker; the owner can allow the host or the work runs elsewhere. |
| B12 | Test photos were ignored by `.gitignore`, so the first commit held only their manifest; one photo was a byte-identical duplicate. | Yes | After adding data files, check `git status --ignored`; use `git add -f` for intended ones. Never commit private documents. |

## C. App bugs and product issues

| # | Seen | Fixed? | If you meet it |
|---|---|---|---|
| C1 | Saving races: text recognition finishing late could overwrite newer edits; stale results saved (R184 to R186, R188 as numbered then). | Yes: T104, image revision and merge-on-commit, schema 6 | Any new background writer must go through the same revision check. Never write a page from a background job without it. |
| C2 | A search field placed in a top bar stretched over the whole screen on a phone (F294). | Yes | Anything put in another screen's bar, row or slot gets a bounded size, plus a Robolectric layout test of the real screen (`FilesTopBarLayoutTest`). |
| C3 | The HD switch disappeared (R191). | Yes in code (F419), unverified on a phone | On the owner's phone CameraX offers at most 4096x3072, so the switch can be hidden by design. True 50 MP needs a different camera path (`docs/TECH_UPGRADE_PLAN.md`). |
| C4 | The Home tour and its two illustrations were removed during clean-up and refactoring. | Yes: restored, F426 | A refactor or clean-up must not delete a feature. Before deleting "unused" code, check `docs/REGRESSION_AUDIT_2026-12-05.md` and ask. |
| C5 | Tool results used to sit in the cache and vanish after a day. | Yes: `data/ToolResultsStore.kt` | User-made files never live in cache. |
| C6 | Application ID was still `com.example...`. | Yes: `com.scanpro.android`, F424 | Permanent now. The code namespace `com.example.scanpro` is internal; do not rename it in passing. |
| C7 | A library with an unsuitable licence was bundled (Jaudiotagger); no licences screen. | Yes: removed, screen added, F417 | Every dependency: licence checked, listed in `THIRD_PARTY_NOTICES.md` and the licences screen. |
| C8 | The sideload APK grew past its 40 MB budget; LiteRT GPU caused size and R8 trouble. | Yes: GPU removed (F413); owner dropped the limit | Do not re-add GPU without phone measurements and the owner's agreement. |
| C9 | Auto-enhance left large soft shadows in pages. | Yes: F425 | Deep or hard-edged shadows remain: `docs/IMAGE_QUALITY_NEXT.md`. |
| C10 | The Tools page showed 45 equal tiles; image tools were hidden under Convert. | Yes: F430 | Keep tool ids stable; old names must stay findable by search. |
| C11 | Password boxes ignored the keyboard's Done key; page-number fields opened a letter keyboard; Delete and Cancel looked the same. | Yes: F427 | See `docs/UI_UX_TOOLS_AUDIT_2026-12-06.md` for the rest. |
| C12 | "Save to device" makes a second copy of a tool result. The owner wants one copy only. | No: planned | `docs/SAVING_BEHAVIOUR_PLAN.md`; a phone comparison with iLovePDF comes first. |
| C13 | Edit PDF is four separate editors with four saves. | No: planned | `docs/PENDING_ACTIONS.md` section 1. |
| C14 | A bot opened 931 GitHub issues, mostly noise about generated code. | Yes: real ones fixed (F249, F250), all closed | Exclude `opencv/` and tests in the bot's dashboard (owner). |

## D. Page detection and training (the hardest unsolved area)

| # | Seen | Fixed? | If you meet it |
|---|---|---|---|
| D1 | Real-photo accuracy is below target: 93/112 practice, 32/48 held-out, 5/14 owner photos, 0/7 small objects. | No | Most misses have no correct candidate, so more rule tuning will not help (confirmed again by T120). |
| D2 | Four attempts to train our own finder (T95, T103, T106, T121) did not produce a model that could ship: too little licensed real data. Training mostly on generated pages did well only on what it had seen (receipts 27/28) and worse elsewhere (79/112). | No | Do not spend top-model tokens on a fifth attempt without new real data. Next: compare with Google's built-in scanner, then measure ready-made models (`docs/TECH_UPGRADE_PLAN.md`). |
| D3 | Good-looking datasets and models were unusable: trained with research-only backgrounds (DTD), or non-commercial (DocScanner, bench only). | Recorded | Check code licence, model licence **and** training-data licence before any work. `docs/TRAINING_DATA_SOURCES.md`. |
| D4 | The coordinator told the owner MakeACopy's model was usable; the project's own guide already said it was blocked. | Corrected the same day | Read the existing guide before answering from memory. |
| D5 | A task reported "owner-test 12/12" when that figure was for 12 generated scenes; the real owner photos were unchanged at 5/14. | Corrected when asked | Always name the set and its size with every number. Reviewers: question any jump that looks too good. |
| D6 | Temptation to tune on held-out sets. | Rule held | Never tune on the DocScanner test split or the owner's photos. Report them only. |

## E. Reporting and records

| # | Seen | Fixed? | If you meet it |
|---|---|---|---|
| E1 | A phone check was logged as "done" with no device, build or per-step results (`PHONE_PASS.md` section 7, commit `31cb11f`). | No: still unconfirmed | A check without build hash, phone model, Android version and per-step results is not a check. Record PASS, FAIL or NOT RUN per step. |
| E2 | A light model's docs sweep reported several true facts as wrong (app ID, files "missing") and changed little. | Noted | Use a mid model for audits that need judgement. Verify an agent's surprising claim against the repo before acting. |
| E3 | Documents went stale; 47 files in the root with no way to tell current from history. | Partly: `DOCS_INDEX.md` | Update the index when you add or retire a document. Change log since 2026-10-30 is still missing. |
| E4 | The coordinator wrote that the app has no internet permission. It has one, for Google's on-device libraries to download their parts. | Corrected: `SECURITY.md` | Check the manifest before stating what the app can or cannot do. |
| E5 | Smoothness "fixes" cannot be measured in the cloud. | Rule | Say "should help, not measured"; add a device-check row. |
| E6 | Reading other tasks' full transcripts cost the coordinator many tokens for one line of information. | Lesson | Ask the task a short question, or read its board row. Do not pull event logs. |
| E7 | Estimates given without a basis. | Practice | Give a range, say it is an estimate, and say what it depends on. |

## F. Still open (so nobody assumes they were handled)

- Nothing from 2026-12-06 has been seen on a phone (R193 to R198).
- T128's code has not had an independent review.
- The Mac agent's two local commits are unpushed.
- Final privacy policy; repository still public; R103 Play Console forms.
- Items in `docs/PENDING_ACTIONS.md`.

## How to add to this file

One row, in the right section: what was seen, whether it is fixed (with commit or F number), and the quickest correct
response. Keep it short. Deep investigations go in `AGENT_DEBUGGING_LESSONS.md`.
