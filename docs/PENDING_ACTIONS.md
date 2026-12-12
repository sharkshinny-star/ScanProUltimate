# Pending actions

Last updated: 2026-12-10 (F454: Google's scanner kept by the owner, so P2-4 stays done and P2-5 stays open; the Mac's duplicate P2-3 layouts dropped for the cloud's F451); earlier 2026-12-09 (P1-1 done, R210–R216; status notes on P1-1, P2-1, P2-2, P2-3, P2-4, P2-7, P2-8, P2-9, P2-11; P1-1 and P2-2 corrected to open by F441). Work that was planned or started and is **not done**. Each item
says what to do and how, so another agent can pick it up. Read `AGENT_PRIORITY_RULES.md` first (rule 1: save tokens),
then `PROJECT_CONTEXT_FOR_AGENTS.md`. Open bugs and phone checks are not repeated here: they live in
`AUDIT_FINDINGS.md` and `docs/OPEN_ISSUES_GUIDE.md`.

## How to use this file (any agent: Claude, Gemini, ChatGPT, Codex, others)

1. Read `AGENT_PRIORITY_RULES.md` (one screen; rule 1 is save tokens), then only sections 3 to 5 of
   `PROJECT_CONTEXT_FOR_AGENTS.md`.
2. Pick **one** action below, highest priority first, that fits what you can do: cloud agents cannot see a phone;
   the agent on the owner's Mac can.
3. Check `AGENT_COORDINATION.md`: if another agent has that area today, pick another action.
4. Do it as "How" says. It is finished only when "Done when" is true.
5. Before pushing code: full unit suite, then lint (commands in `PROJECT_CONTEXT_FOR_AGENTS.md` section 4). Record
   the result in `AUDIT_FINDINGS.md`. Tick the action off here in the same push.

**Project in five lines:** ScanPro is an offline Android scanner with PDF tools (Kotlin, Compose). Branch
`claude/awesome-clarke-ussjo3` only; `git pull --rebase`, never merge. Play build is commit `c8b595e6`; everything
after it on the branch is tested by unit tests but **not seen on a phone and not independently reviewed**. The owner is
not a developer: report in plain British English, briefly. Never claim something works unless you ran it.

**Priority meanings:** P0 blocks release. P1 must be done before the app goes to production. P2 should be done in the
next build or two. P3 is worthwhile but can wait.

**Who:** *Owner* = only the owner can. *Phone* = agent on the Mac with the phone (see `docs/agents/GEMINI_TASKS.md`).
*Cloud* = any coding agent. Model sizes: light (docs), mid (app code, reviews), top (hard design, security).

## P0: blocks the release

| ID | Action | Who | Context | How | Done when |
|---|---|---|---|---|---|
| P0-1 | Play Console forms and upload (R103) | Owner | The app cannot be published until Play's declarations are filled in and a signed build is uploaded | Follow `docs/playstore-release/PLAYSTORE_RELEASE_RUNBOOK.md` and `PLAYSTORE_MANUAL_ACTIONS.md`. Build: `git checkout c8b595e6`, then `./gradlew :app:bundleRelease -Pscanpro.allFilesAccess=false`; sign with `scripts/setup-upload-key.sh`. Drafts for the listing and declarations are in the same folder. | The build is on a Play testing track |
| P0-2 | **Live** since 2026-12-04 at `https://sharkshinny-star.github.io/scanpro-privacy/` (`docs/privacy-policy/index.html`; checked 2026-12-10, HTTP 200). 2026-12-10: wording changed in this repo so Google's scanner is described as a choice, not only a fallback (P2-4); the owner copies the file to the `scanpro-privacy` repository to publish it. Final privacy policy at a public web address | Owner + cloud (light) | Play requires it; only `docs/release/PRIVACY_POLICY_TEMPLATE.md` exists. The app has internet permission only so Google's on-device libraries can download their parts; say that, not "no internet" (`SECURITY.md`). | Owner gives: name to publish under, contact email, where to host (a free GitHub Pages or Google Sites page is enough). Agent fills the template; owner publishes it and pastes the address into Play Console. | The address opens in a browser and is entered in Play Console |

## P1: before production

| ID | Action | Who | Context | How | Done when |
|---|---|---|---|---|---|
| P1-1 | **Done** 2026-12-09 (R210–R216). Earlier note: F441 set it back to open because the 2026-12-06 "done" had no evidence. Independent review of the code pushed on 2026-12-06 | Cloud (mid) | Today's changes were tested by their authors but not reviewed by a second agent: F423 (stack rule), F425 (shadow removal), F426 (Home tour), F427, F429, F430 (Tools page), F431, F433 (undo) | `git log --oneline c8b595e6..HEAD -- app scripts` to list the commits. Read each diff for: behaviour changed beyond the F row's description, data or security touched, missing tests, a feature removed. Change no code; write findings as R rows. | Done: findings R210 (summary) to R216 in `AUDIT_FINDINGS.md`. F425–F427 were reviewed from the current code because they sit inside the root import commit `391c4be`. Findings fixed in F443 (`f7ff3e2`); phone check R220. |
| P1-2 | Phone smoke test of the branch tip | Phone | Nothing since `c8b595e6` has run on a device | `docs/PHONE_SMOKE_TEST.md` (14 steps, 10 minutes) on the release build installed with `scripts/phone-release.sh` | PARTLY DONE (2026-12-06, build a17b6ccb, OnePlus CPH2569): Steps 1-4 PASS, 14 PASS (0 crashes); Steps 5-13 NOT RUN (phone disconnected from ADB USB mid-session). Recorded in `docs/agents/ANDROID_STUDIO_TASKS.md`. |
| P1-3 | Phone checks of today's work: R193 to R198, R200 | Phone | Each row in `AUDIT_FINDINGS.md` says exactly what to try: Home tour, password boxes, shadow removal, slider names, Tools page, search keys, undo | Do each row's steps on the release build; write the result into the row | Each row has a dated PASS or FAIL |
| P1-4 | The 22 P1 phone checks (AS-9) and AS-1 to AS-8 | Phone | Features that pass unit tests but were never tried on a device; speed and text-recognition measurements | `docs/agents/ANDROID_STUDIO_TASKS.md`, tasks in order; order of work in `docs/agents/GEMINI_TASKS.md` | Each task has a status and per-step results; failures are listed as new problems for the coordinator to number |
| P1-5 | Choose the next build commit | Coordinator or cloud (mid) | After P1-1 to P1-3 pass, the owner needs one commit to build for the next upload | Confirm the full suite and lint on the tip; `bundleRelease` once plus the R8 keep check (`BUILD_AND_TEST.md`); measure the Play download size per phone type if bundletool is available; write the change log since 2026-10-30 | Commit hash, test totals, size and change log are in `BUILD_AND_TEST.md` and told to the owner |
| P1-6 | **Dropped by the owner (2026-12-10):** no CodeAnt bot is wanted and the owner decides alone when the repository becomes private. Nothing for any agent to do; do not raise it again. | Owner | - | - | - |
| P1-7 | **Done** (2026-12-10, F454, `804e6989`, on the branch): the useful Mac changes were kept, the clashing IDs renumbered. The Mac agent's two unpushed commits | Phone | Its first phone pass results sit only on the Mac and use clashing R numbers | Renumber as `docs/agents/ANDROID_STUDIO_TASKS.md` says, `git pull --rebase`, push | The results are on the branch |

## P2: next build or two

| ID | Action | Who | Context | How | Done when |
|---|---|---|---|---|---|
| P2-1 | **Steps 1 and 3 done (2026-12-09):** F450 (`c88b15e`, `fd1807a`), phone check R201. Step 2 built 2026-12-10 on the owner's go (owner asked that day for Edit PDF to save to the same PDF): "Save to the original" next to Save a copy (`3867945`, F485, F486; R218 fixed; phone check R235). Edit PDF: one editor, direct save, shared undo | Cloud (mid; top-model review of the save step) | Four separate editors today; owner wants one easy editor with Save. Started and dropped on 2026-12-06; nothing built. | Section 1 below, three steps, one push each | Section 1's tests pass; phone check listed there is recorded |
| P2-2 | **Open** (F441, 2026-12-09): F436 (`c4008d9`) rebuilt only the R95 (1) and P2-4 parts of the Gemini session's F434; rows 21, 24 and 10 have no code (`DocumentScreen` still uses `GridCells.Fixed`). Remaining UI audit rows: 21 (viewer menu order), 24 ("More tools" from a document), 10 (adaptive page grid) | Cloud (mid) | Small usability fixes left over from T128 | `docs/UI_UX_TOOLS_AUDIT_2026-12-06.md`, the rows' "fix" column. Row 10 needs a test that renders `DocumentScreen` first (about 60 parameters): build that harness, or leave row 10 as a proposal and say why | Not done: F434 was recorded but never pushed (see the F434 row). |
| P2-3 | **Code done (2026-12-09):** F451 (`be3eb11`, `a5e812d`, `6017114`): row 15 needed no layout change (a test pins it); row 16 shows the list and the document (Files) or the PDF (On this phone) side by side at 840 dp and wider. Phone check R202. Landscape action bar (row 15) and tablet two-pane layout (row 16) | Cloud (mid, top review) | Owner approved. Phone portrait must stay exactly as it is. | New layouts chosen by window size or orientation only. Layout tests at phone portrait, phone landscape and tablet widths. One item per push. | Tests pass at all three sizes; device-check row added |
| P2-4 | **Done:** F436 (`c4008d9`), Home button shown when Play services are present and Native camera is chosen; phone check in R203. "Scan with Google" visible button | Cloud (mid) | Google's scanner is already built in (`scanner/CompatScanner.kt`) but only offered when our camera fails. It gives better page detection today with almost no work. | `docs/SCANNER_OPTIONS_MAKEACOPY_VS_GOOGLE.md`, option B2, nine listed changes | DONE (2026-12-06): Implemented in `LibraryScreen`, `LibraryScreenParts`, `ScanProNavHost`, verified in `HomeGoogleScanLayoutTest`. |
| P2-5 | Compare our scanner with Google's on 20 real pages | Phone | Decides whether a trained page model is worth building. Our finder: 93/112 practice, 5/14 owner photos. | Same file, section "Using B to decide" | The table is in `AUDIT_FINDINGS.md` |
| P2-6 | Saving behaviour: one copy only, iLovePDF model | Phone first, then cloud (mid) | Owner rule: a file is never both in the app and on the phone. "Save to device" breaks that today. | `docs/SAVING_BEHAVIOUR_PLAN.md`. **The 13-check comparison with the iLovePDF app must be recorded first.** "All files access" only after 1.0 is live and the owner says go. | Comparison recorded; then the plan's "Must hold" list is tested |
| P2-7 | **Half done:** `scripts/check-before-push.sh` exists (hardened in F441: refuses uncommitted code; scan-bench floors for the filters done 2026-12-10 with `scripts/scan-bench/check-floors.sh`; page-finder floors still missing); splitting: first step done 2026-12-09 (F452, `02d3158`: results, options and stamp geometry out of `PdfToolsEngine.kt`); the next file waits for the plan's phone smoke test and second review (R219). Safety net: `scripts/check-before-push.sh`; split the large screen files | Cloud (mid) | Agents run gates by hand and have skipped re-running after a rebase. `CameraScannerScreen.kt` is one 2,500-line function. | `docs/CODE_SPLIT_PLAN.md`: script first, then one file per task, moves only | Script: made 2026-12-06 (`7e316f4`), hardened 2026-12-09 (F441). Scan-bench floors and the file splits still to do. |
| P2-8 | **Step 2 done (2026-12-09):** F445 (`2fec14c`): conservative glare and show-through steps in Auto-enhance, off by default since R221 (narrowed as F461, not yet measured on real photos), desktop-measured; phone look R217. Step 3 tried and dropped (F446, `c10d5f6`: the grain floor lost weak ink). Step 1 blocked: needs the owner's hard-case photos (glare, thin paper, coloured paper). Step 4 done (2026-12-10): F463, deep and hard-edged shadows; phone look R227; open follow-ups R225, R226. Filters stage 2: glare, show-through of thin paper, faint ink in black and white | Cloud (mid) | Stage 1 (shadows) shipped as F425 | `docs/IMAGE_QUALITY_NEXT.md`, steps in order, each with its acceptance test | Each step meets its test with 0 photos made worse |
| P2-10 | Smoothness at 60 and 120 Hz | Phone first (Flash), then cloud (mid/top) | No frame numbers exist for the current build; the app does not ask for a high refresh rate | `docs/PERFORMANCE_PLAN.md`: Step 0 measurement on the phone, then items 1 and 2, then the three worst scenarios | Before and after numbers recorded for each change |
| P2-11 | **Row 9 desktop part done:** F453 (`befa296`) debug APK; F483 (`cf3a380`) release APKs and the Play bundle, 0 misaligned. A 16 KB device or emulator run and the other rows need phones. Phone-brand compatibility | Owner + phone, small cloud task for row 9 | Run on one phone only so far; 16 KB alignment of native libraries not verified | `docs/OEM_COMPATIBILITY.md`: Play pre-launch report, 16 KB check, then Samsung and Xiaomi smoke tests | Matrix rows filled in; failures recorded as R rows |
| P2-9 | **Done:** `AGENT_HANDOFF.md` is now about 4.5 KB; the full pre-trim text is in the archive (F441). Trim `AGENT_HANDOFF.md` (67 KB) | Cloud (light) | Every agent is told to start there, so its length costs tokens in every session | Move older "Completed work" entries and the long opening block to `docs/archive/handoff-history-…md`; keep current state, last week's work, open issues, next steps | DONE (2026-12-06, `7e316f4`): trimmed from 68 KB to 4 KB. The trim archived only 3 KB; on 2026-12-09 (F441) the complete old file was added to `docs/archive/handoff-history-2026-12-05-to-2026-12-06.md`. |

## P3: worthwhile, can wait

| ID | Action | Who | Context | How | Done when |
|---|---|---|---|---|---|
| P3-1 | New tools: Enhance photo, Rotate and flip, Remove shadow, Image to text, Delete pages, Add scan to PDF, Translate PDF, ID card scan | Cloud (mid) | Ideas agreed with the owner; mostly reuse existing code | Section 2 below. First check none already exists inside another screen. | Each tool has a tile, tests and a device-check row |
| P3-2 | Later tool merges (Convert to PDF; page actions inside Organise) | Cloud (mid) | These change flows, not only tiles | Section 2 below | Old names still found by search; tests per flow. **Built 2026-12-10 (F468):** Convert to PDF `a46cbe6`, Remove blank pages and Crop pages from the Organise menu `f78e4ee` (Rotate and Extract were already Organise modes); nothing skipped; phone check R225, leftovers R226 |
| P3-3 | Page detection to 90% with a ready-made model | Cloud (mid to measure, top to integrate) | Only if P2-5 shows a large gap. Training our own failed four times for lack of licensed real photos. | `docs/TECH_UPGRADE_PLAN.md`, Upgrade 1, Stage A then B | Stage A table recorded; a model ships only if it meets every acceptance line |
| P3-4 | Verify PDF digital signature (Aadhaar and other signed PDFs) | Cloud (mid, top review) | A feature for the Indian market; no new library needed | Section 3 below | As section 3 says; `SECURITY.md` updated first |
| P3-5 | True 50 MP capture; offline text recognition; PDF engine review | Cloud + phone | After-launch upgrades | `docs/TECH_UPGRADE_PLAN.md`, Upgrades 2 to 4 | Each upgrade's acceptance list |
| P3-6 | Small documents: glossary, one-page status, owner's decision log, a testing guide; fix 21 old broken references; settle the two Play checklists | Cloud (light) | Make the records easier and cheaper to read. Keep each file under one screen; do not merge documents. | `DOCS_INDEX.md`, "Still missing" | DONE (2026-12-08): Added `docs/GLOSSARY.md`, `docs/PROJECT_STATUS.md`, `docs/OWNER_DECISIONS.md`, `docs/TESTING_GUIDE.md`; settled `docs/release/PLAY_STORE_CHECKLIST.md` vs `PLAYSTORE_RELEASE_CHECKLIST.md`; fixed stale doc/path refs in active docs; updated `DOCS_INDEX.md`. |
| P3-7 | More of the owner's own photos (30 to 40) | Owner | Real photos are what page detection lacks most | Add to `scripts/scan-bench/datasets/owner/` as `docs/testing/REAL_PHOTO_SET.md` says; no private documents | Photos and their manifest are committed |
| P3-8 | App size | Cloud (mid) | Play download was about 17 MB on an older build; not re-measured | Measure in P1-5 first. If needed: compress pictures, leave LiteRT out until the AI finder is switched on | Size recorded per phone type |

## Which model for which action (Gemini, or any other family)

Model names change often: use the newest of each tier that your tool offers. "Top" means the strongest reasoning
model (Gemini **Pro**), "mid/fast" the quick everyday one (Gemini **Flash**), "light" the cheapest (Gemini
**Flash-Lite**). Other families map the same way (for example a top, a standard and a mini model).

| Kind of action | Actions | Tier | Why |
|---|---|---|---|
| Running the phone, following checklists, recording PASS or FAIL | P1-2, P1-3, P1-4, P1-7, P2-5, the comparison in P2-6 | Mid/fast (Flash) | Step-following, lots of tool calls; speed matters more than depth |
| Documents and tidy-ups | P0-2 draft, P2-9, P3-6 | Mid/fast (Flash); light only for pure formatting | A light model misread this repo once (issue E2 in `docs/ISSUES_AND_LESSONS_LOG.md`) |
| Ordinary app code with tests | P2-2, P2-4, P2-7, P2-8, P3-1, P3-2, P3-8 | Top (Pro) | Code that must pass 2,000 tests and not break neighbours |
| Code review | P1-1, P1-5 | Top (Pro) | Needs judgement about what is missing |
| Hard design, saving, security | P2-1 (the save step), P2-3, P2-6 build, P3-3, P3-4, P3-5 | Top (Pro), and have a second strong model or Claude review it before it ships | A mistake can lose a user's file or give a wrong "valid" |

If a tool offers a "thinking" or "deep" setting: on for code and reviews, off for phone checklists.
Whatever the model: one action at a time, and its "Done when" decides when it is finished, not the model's confidence.

## Start here with Gemini (costs no Claude tokens)

Paste this, changing the action ID each time:

```
Read AGENT_PRIORITY_RULES.md first. Then open docs/PENDING_ACTIONS.md and do action P1-2 only.
Follow its "How", stop when its "Done when" is true, record the result where it says,
commit, git pull --rebase, push, and tell me the result in a few lines.
```

| Order | Action | Model | Setting |
|---|---|---|---|
| 1 | P1-2: phone smoke test of the branch tip | Flash | thinking off |
| 2 | P1-3: phone checks of the 2026-12-06 work | Flash | thinking off |
| 3 | P1-1: independent review of the 2026-12-06 code | Pro | thinking on |
| 4 | P1-4: the older phone checks (AS-1 to AS-9) | Flash | thinking off |
| 5 | P2-5 and the comparison in P2-6 | Flash | thinking off |

For phone actions the agent must run on the owner's Mac with the phone connected (`docs/agents/GEMINI_TASKS.md`). It observes and
records; it does not change app code. For P1-1 it reads diffs and writes findings; it changes no code either.

## Suggested order

P0-1 and P0-2 (owner) → P1-1 → P1-2 and P1-3 → P1-5 → P2-4 → P2-1 → P2-2 → P2-7 → the rest. P1-4 runs alongside
whenever the phone agent is free. One coding task at a time while the owner's token limit is tight.

---

## 1. Edit PDF: what to improve and how

### Goal (owner's words)

"Improve the Edit PDF tool to the best, like Microsoft Word editing; the user should be able to save the edited PDF
directly; make it user friendly." Later: "better than Adobe's own editor".

### What that can honestly mean

A PDF is not a Word file. Each line of text is fixed in place; text does not flow from line to line or page to page.
No phone editor, Adobe's included, changes that fully. **Never promise the owner or users Word-like reflow.**
Where ScanPro can be better than Adobe's phone app: free, no account, offline, one simple screen, fewer taps, a clear
Save. That is the target.

### How it is today (read from code by T128 on 2026-12-06; nothing seen on a phone)

There are **four separate editors**. Each has its own screen, its own undo and its own save, and each save writes a
**new file** into Tools › Your results. The original is never changed.

| Editor | Files (under `app/src/main/java/com/example/scanpro/feature/tools/edit/`) | Engine |
|---|---|---|
| Edit PDF text | `EditPdfTextEditor.kt`, `EditPdfTextViewModel.kt`, `EditPdfPanels.kt`, `PdfTextInsertDialogs.kt` | `PdfTextEditor` |
| Annotate | `AnnotatePdfEditor.kt`, `AnnotatePdfViewModel.kt` | `PdfAnnotateTools` |
| Add image or stamp | pages in `EditToolPages.kt` | `PdfAddImageTools` |
| Watermark | `WatermarkEditor.kt` | watermark code in the tools engine |

Shared pieces: `feature/tools/SavingEditor.kt` (save outcome), `feature/tools/ToolCatalogue.kt` (tiles and ids),
`data/ToolResultsStore.kt` (where results are kept). Find engine classes with `grep -rn "object PdfTextEditor\|class PdfTextEditor" app/src/main/java`.

What already works:

| Ability | State |
|---|---|
| Tap a line and edit it in place, keeping font, size and colour (own font if it has the letters, else the nearest) | Works |
| Add new text anywhere: font, size, colour, bold, italic, alignment, lists | Works |
| Find and replace across the document | Works |
| Drag text to move it; delete text; resize by font size | Works |
| Highlight, underline, strike, pen, rectangle, arrow, note | Works, but only in the separate Annotate editor |
| Undo and redo | Works per editor (text: 50 steps, survives the app being killed) |
| Offline, no account | Yes |

What is missing or weak (this is the work):

| # | Problem for the user | Why it happens |
|---|---|---|
| P1 | To fix a word and add a highlight, the user must use two tools and save twice, getting two files | Four editors, four sessions |
| P2 | No "Save". Every save makes another copy in Your results; the user's own file never changes | Save path always writes a new file |
| P3 | Undo does not cross editors | Each editor keeps its own history |
| P4 | Adding many words to a line only wraps that line and pushes the lines below down; it is not paragraph reflow | PDF text is line by line |
| P5 | A new stamp or image is placed by presets, not by dragging; no alignment guides | Not built |
| P6 | Pictures already inside the PDF cannot be moved, resized or deleted | Engine cannot do it: **leave out**, do not show a dead button |
| P7 | Large files: one page is drawn at a time, preview capped at 10 megapixels; never measured on a phone | Unmeasured |
| P8 | Known limit: in some PDFs (letters inside nested drawings) old words are covered by a white box, not removed. The editor already tells the user | Engine limit (S6 in `docs/security/THREAT_MODEL.md`): **the message must stay visible** |

### The changes, in three steps (each step is its own push)

**Step 1: one Edit PDF screen with a mode bar** (fixes P1)

- A single screen: the page in the middle; a page strip and zoom; one toolbar with modes
  **Edit text · Add text · Mark up · Image or stamp · Watermark** (drop Watermark from the bar if it does not fit;
  it can stay its own tool).
- The screen is a *shell*: each mode hosts the existing editor's UI and logic. Do not rewrite the engines or the
  editors' internals in this step.
- One open document for the whole session. Switching mode must not lose changes made in another mode: either apply
  each mode's changes to a working copy in the app's private storage when leaving the mode, or keep each mode's
  pending changes and apply them all at save. Choose the one the existing save paths make simplest and say which in
  `ARCHITECTURE.md`.
- The active mode is clearly marked. Touch targets at least 48 dp. Bounded sizes for everything in the bar
  (project rule; pattern `FilesTopBarLayoutTest`).
- Old tiles keep working: "Annotate PDF" and "Add image or stamp" open this screen in their mode; search still finds
  the old names; tool ids unchanged.
- Leaving with unsaved changes asks: Save, Discard, Keep editing.
- Tests: layout test of the real screen in portrait and landscape; unit tests for mode switching without losing
  changes, for old tiles opening the right mode, and for the unsaved-changes question.

**Step 2: Save and Save a copy** (fixes P2)

- Two actions: **Save** and **Save a copy**.
- **Save a copy** is the safe default and always available: writes a new file, original untouched.
- **Save** (replace the original) only when the file's provider allows writing. The first time, ask once:
  "Replace the original, or save a copy?" Remember the answer; let the user change it in Settings.
- Replace safely: write the new file to a temporary place, check it opens and has the same page count, only then
  swap it in; keep the previous version recoverable (the app's bin, or a `.bak` beside it that the next successful
  save replaces). Never delete the original first. Never fail silently: on any error say so and offer Save a copy.
- After saving: show where the file is, with Open and Share.
- **Obey `docs/SAVING_BEHAVIOUR_PLAN.md`:** one copy only (owner rule). A "Save" that replaces the original must not
  also leave a copy in Your results. Wider saving changes (phone folder, iLovePDF model) wait for the phone
  comparison in that file: do not build them here.
- Password-protected PDFs: keep the protection on save; never log or store the password.
- Tests: replace keeps a recoverable original; failure in the middle leaves the original intact; read-only provider
  offers only Save a copy; protected file stays protected; no duplicate is left behind.

**Step 3: one undo history across modes** (fixes P3)

- A single ordered list of changes for the session, whatever mode made them. Undo and Redo buttons always visible.
- Keep the text editor's strength: history survives the app being killed (it does today for text; extend the same
  mechanism rather than inventing a second one).
- Tests: undo order across modes; redo cleared by a new change; history restored after process death.

**After the three steps, if the owner wants more (each is separate, moderate work):**

- P5: drag to place and resize a new stamp or image, with simple alignment guides (page centre, margins).
- P4: re-wrap within a text block made of several original lines. Say plainly in the UI and to the owner that it
  cannot be perfect.
- P7: measure a 100-page file on a phone before promising anything about large files.

### Do not

- Do not promise or imitate Word-like reflow across a page.
- Do not show controls for things the engine cannot do (P6).
- Do not hide the S6 message.
- Do not touch redaction or password engine code, add a dependency, or change saved data or the database.
- Do not change how the four engines write PDF content in step 1.

### Checks before each push

Affected tests while working; then the full unit suite and lint, separately
(`./gradlew -Xmx3g --no-build-cache --max-workers=2 :app:testDebugUnitTest`, then `:app:lintDebug`). An F row in
`AUDIT_FINDINGS.md` (reserve the number first), a device-check R row (nothing here has been seen on a phone), docs as
`AGENT_PRIORITY_RULES.md` priority 6 lists. Model: mid model for steps 1 and 3; have a top model review step 2,
because a wrong "replace" can lose a user's file.

### Phone check when built

Edit a word, add a highlight and a stamp in one session; undo across them; Save a copy; Save (replace) on a file in
Downloads and on a file from a read-only source; kill the app mid-edit and return; a protected PDF; a 100-page PDF;
rotate the phone while editing. Record PASS, FAIL or NOT RUN in `AUDIT_FINDINGS.md`.

---

## 2. New tools and later merges (notes)

First check each does not already exist inside another screen (`grep` the tool catalogue and the document screen
menus), so nothing is built twice.

- **Images tab:** Enhance photo (reuse the scanner's Auto, Colour, B&W filters on any picture), Rotate and flip,
  Remove shadow (reuse `imaging/AutoEnhance.kt`, F425), Image to text (reuse the OCR entry point on one picture).
- **PDF tab:** Delete pages (may exist inside Organise PDF: if so, a tile that opens Organise in delete mode), Add
  scan to PDF (camera capture appended through the existing merge path), Translate PDF (reuse the existing
  translation).
- **ID card scan:** front and back on one page; medium; do last.
- **Delete pages: done 2026-12-10 (F534, `411e769`).** Add scan to PDF: done 2026-12-10 (F535, `0f1548e`; review fix F536, `7e46309`).
- **Translate PDF: skipped 2026-12-10 (NEXT2-translate-pdf, R257).** Not fully offline: `:translate` (ML Kit Translate and
  Language ID) downloads a language pack per pair on first use, and Play delivers the module itself. Design if the owner
  accepts that download (as the scan Translate already does): a Translate PDF tile takes the text page by page with
  `PdfToTextEngine` (a PDF with no text gets "use Make searchable first"), passes it to `TranslationFeature`/`Translator`
  (`TranslationEngine.chunkAtBoundaries` splits long text), saves like PDF to text, tested with a fake `Translator`. No new dependency.
- **ID card on one page: skipped 2026-12-10 (NEXT2-idcard-onepage, R257): already built.** Both sides (default) is composed
  by `IdCardComposer.compose` on one A4-shaped page, tested by `IdCardComposerTest`. Open owner question: the card prints about
  2.1 times its real 85.6 x 54 mm size. True size at 2000 px per card would be a 4900 x 6940 px page (about 136 MB bitmap);
  capped at A4 300 dpi (2480 x 3508) each card is about 1010 px. Design: an Actual size / Fill page choice in `arrange()`, card
  width pageWidth * 85.6/210 at about 300 dpi, pair in the top half with 10 mm margins, unit-test the positions; export keeps A4 at 300 dpi.
- **Add scan to PDF: skipped 2026-12-10 (new tools run, R240).** The camera can only start a new scan or append to a
  library document (`CAMERA_APPEND_ARG`, `AppViewModel.appendPagesFromCamera`); `PdfToolsEngine.mergePdfs` takes PDFs
  only. Split it in two: (a) an engine step `appendImagesToPdf(context, pdfUri, images, outputFile, password)` (one A4
  page per image with PDFBox; unit test: 2-page PDF plus 1 image gives 3 pages); (b) a camera result target that hands
  URIs, crops, filters and adjustments back to `PdfToolsViewModel` (for example `CAMERA_TOOL_ARG`), page rendering with
  the existing crop/filter renderer without a database write, the unsaved-scan safety net and session clean-up of
  `appendPagesFromCamera`, and the native camera forced (the ML Kit path has no append target), plus a Robolectric
  layout test. Rejected: import into the library then append (leaves a library copy, id unknown when the camera opens).
- **Later merges:** Images to PDF + Office to PDF as one "Convert to PDF" that detects the file type; Rotate,
  Extract, Remove blank pages and Crop pages as actions inside Organise PDF. These change flows, not only tiles:
  each needs its own tests. **Done 2026-12-10 (F468, `a46cbe6`, `f78e4ee`).** Design notes: Convert to PDF routes by MIME
  type (all pictures to Images to PDF, one other file to Office to PDF, any other mix refused with a snackbar); the old tools
  stay search-only; two Office files still get the mixed-files message (R226).

## 3. Verify PDF digital signature (Aadhaar and other signed PDFs)

**Status 2026-12-10:** integrity part built (F537, File info); password prompt, signer trust and the second review are open (R258).

- A general "Verify signature" tool: after the user opens a signed PDF (entering its password if it has one), check
  on the phone that the document is unchanged since signing and that the signer's certificate chains to a trusted
  root; show valid, altered or signer not recognised, with signer name and date.
- Uses PDFBox-Android and BouncyCastle, both already in the app. No new dependency.
- Revocation needs the internet: show "not checked" unless the user allows a one-off lookup.
- Before building, confirm from official sources which certificates UIDAI signs with and where India's root
  certificates are published; record them in `docs/UPSTREAM_PROVENANCE.md`.
- Must say it is not affiliated with UIDAI or any government; no official logos. Never store or log the Aadhaar
  number or the password. **No real Aadhaar file in the repository or in tests**: tests use sample PDFs signed with a
  test key.
- A wrong "valid" is a security bug: top-model review required. Update `SECURITY.md` and `docs/security/THREAT_MODEL.md` first.

## T128 hand-over (2026-12-06)

- Shipped and fully tested: F430 (Tools page tabs and chooser tiles), F431 (audit rows 8, 20 part, 23), F433 (Undo for folder removal, QR clear-all, tool result delete; Edit PDF steppers). No untested patch is left over.
- Not started: landscape action bar for the full-screen tool editors (audit row 15), tablet list-detail (row 16), audit rows 10 (needs a DocumentScreen test harness), 21 and 24. Rows 7 and 17 need a phone; row 18 is an owner question.
- Fresh cloud container build fix: install cmdline-tools 13114758 into `~/android-sdk` and `sdkmanager "platforms;android-37.1" "build-tools;36.0.0" platform-tools`, export `ANDROID_HOME`, and add a `~/.gradle/init.d/` script that REPLACES `repo.maven.apache.org` with `maven-central.storage-download.googleapis.com/maven2/` (adding it as an extra repository still gets 429). Never commit it.
- If the full suite's test worker is killed for memory right after a targeted run, rerun it (or use `--max-workers=1`); it is not a test failure.
