# Pending actions

Last updated: 2026-12-06, by the coordinator session. Work that was planned or started and is **not done**. Each item
says what to do and how, so another agent can pick it up. Read `AGENT_PRIORITY_RULES.md` first (rule 1: save tokens),
then `PROJECT_CONTEXT_FOR_AGENTS.md`. Open bugs and phone checks are not repeated here: they live in
`AUDIT_FINDINGS.md` and `docs/OPEN_ISSUES_GUIDE.md`.

## Summary

| # | Action | State | Size | Detail |
|---|---|---|---|---|
| 1 | **Edit PDF: one editor, direct save, shared undo** | Dropped from T128 on 2026-12-06 (owner's token limit). Nothing built. | 3 to 5 h | Section 1 below |
| 2 | Remaining UI audit rows (about eight small ones) | Not started | 1 to 2 h | `docs/UI_UX_TOOLS_AUDIT_2026-12-06.md`, status column |
| 3 | Undo after delete, landscape action bar, tablet two-pane layout (owner approved) | Not started | 4 to 5 h | Same audit file, rows 19, 15, 16; `UNDO_PERSISTENCE_DESIGN.md` |
| 4 | Saving behaviour: one copy only, iLovePDF model | Waiting: phone comparison first, and after launch | about 1 day | `docs/SAVING_BEHAVIOUR_PLAN.md` |
| 5 | "Scan with Google" visible button | Not started | 2 to 3 h | `docs/SCANNER_OPTIONS_MAKEACOPY_VS_GOOGLE.md`, option B2 |
| 6 | New tools: Enhance photo, Rotate and flip, Remove shadow, Image to text, Delete pages, Add scan to PDF, Translate PDF, ID card scan | Not started; check first that none already exists inside another screen | small each; ID card medium | Section 2 below |
| 7 | Later tool merges (Images to PDF + Office to PDF; Rotate/Extract/Blank pages/Crop inside Organise) | Not started | medium | Section 2 below |
| 8 | Safety net: `scripts/check-before-push.sh`; split the large screen files | Not started | half a day | `docs/CODE_SPLIT_PLAN.md` |
| 9 | Filters stage 2: glare, show-through, faint ink | Not started | see file | `docs/IMAGE_QUALITY_NEXT.md` |
| 10 | Page detection on real photos (Google comparison, then a ready-made model if needed) | Own-model training tried three times, not shipped | see file | `docs/TECH_UPGRADE_PLAN.md`, Upgrade 1 |
| 11 | Verify PDF digital signature (Aadhaar and other signed PDFs) | Idea agreed in principle, not planned in detail | 1 to 2 days | Section 3 below |
| 12 | Docs: final privacy policy; change log since 2026-10-30; redo the docs sweep on a mid model | Waiting on owner details for the policy | small | `DOCS_INDEX.md`, "Still missing" |
| 13 | App size: re-measure the Play download per phone type | Not done | 15 min at the next release build | `BUILD_AND_TEST.md` |

Suggested order when work resumes: 1, 2, 5, 8, then 3, then the rest. One task at a time; mid model unless stated.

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
| P8 | Known limit: in some PDFs (letters inside nested drawings) old words are covered by a white box, not removed. The editor already tells the user | Engine limit (S6 in `THREAT_MODEL.md`): **the message must stay visible** |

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
- **Later merges:** Images to PDF + Office to PDF as one "Convert to PDF" that detects the file type; Rotate,
  Extract, Remove blank pages and Crop pages as actions inside Organise PDF. These change flows, not only tiles:
  each needs its own tests.

## 3. Verify PDF digital signature (Aadhaar and other signed PDFs)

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
- A wrong "valid" is a security bug: top-model review required. Update `SECURITY.md` and `THREAT_MODEL.md` first.

## T128 hand-over (2026-12-06)

- Shipped and fully tested: F430 (Tools page tabs and chooser tiles), F431 (audit rows 8, 20 part, 23), F433 (Undo for folder removal, QR clear-all, tool result delete; Edit PDF steppers). No untested patch is left over.
- Not started: landscape action bar for the full-screen tool editors (audit row 15), tablet list-detail (row 16), audit rows 10 (needs a DocumentScreen test harness), 21 and 24. Rows 7 and 17 need a phone; row 18 is an owner question.
- Fresh cloud container build fix: install cmdline-tools 13114758 into `~/android-sdk` and `sdkmanager "platforms;android-37.1" "build-tools;36.0.0" platform-tools`, export `ANDROID_HOME`, and add a `~/.gradle/init.d/` script that REPLACES `repo.maven.apache.org` with `maven-central.storage-download.googleapis.com/maven2/` (adding it as an extra repository still gets 429). Never commit it.
- If the full suite's test worker is killed for memory right after a targeted run, rerun it (or use `--max-workers=1`); it is not a test failure.
