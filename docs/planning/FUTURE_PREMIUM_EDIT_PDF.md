# Future plan: watermark and premium features for Edit PDF

Status: **switched off** (owner, 2026-12-24: the plan switch and the Plus sheet are in the app, doing nothing; the paid plan is
kept outside the build: `docs/planning/PLUS_SWITCH_ON.md`). Before that: idea only (owner, 2026-12-22). Nothing here is in the app: there is no billing code, no paid
tier and no forced watermark. Do not build any of it unless the owner asks. Roadmap item X6 (`docs/planning/ROADMAP.md`).

## Keep this code (a future version builds on it)

Do not delete or merge these away in a clean-up, even if a screen stops using one for a while.

| Code | Why it matters later |
|---|---|
| `imaging/PdfToolsEngine.kt` `watermarkPdf`, `imaging/PdfStampTools.kt` | Draws a watermark on each page and labels it, so the app can find it again |
| `imaging/PdfStampTools.kt` `removeLabelledWatermarks`, `removeWatermarks` | Would take a free-version mark off cleanly after someone upgrades |
| `imaging/IdShare.kt` `drawWatermark` | The watermark for pictures and ID copies |
| `feature/tools/edit/WatermarkEditor.kt`, `feature/tools/StampModeSwitch.kt` | The user's own watermark tool; stays a normal tool whatever happens |
| `feature/tools/edit/EditPdfSession*.kt`, `feature/tools/edit/EditPdfShell.kt` | One Edit PDF session for every mode, so there is one place to decide what a plan includes |
| `feature/tools/PdfToolsViewModel.kt` `saveEditSession` | The one save step all Edit PDF modes go through: the only place a mark or a limit would need to be added |
| `imaging/doc/**`, `feature/tools/edit/doc/**` | The Word-like editor, the strongest candidate for a paid feature |

The old line editor ("Move or resize line") is still planned for removal after the phone check. If it goes, name the
commit here so it can be brought back from git history.

## Decide first

1. **Today's promise.** `store/LISTING_KIT.md` says "No watermark, no page limit, no subscription" and "Free PDF tools, no
   limits". Those lines, the screenshots and the feature matrix must change before any version that breaks them.
2. **People who already have the app.** Recommended: everything free on the day they installed stays free for them.
3. **Offline.** Buying needs Google Play for a moment. After that the app must keep working offline with no account and no
   server, so the purchase is remembered on the phone and checked again only when Play is reachable. Never lock someone out
   because they are offline.

## The watermark on free saves: how it could work

- A small line at the foot of the page ("Edited with ScanAnyTime"), never across the content, never on scans, and never on
  ID cards, signed or protected PDFs.
- Shown in the preview before saving, with a plain choice: save with the line, or upgrade.
- Only for results of a paid feature used on the free plan, for example the third Word-like edit in a month.
- Never added to files made before it existed, and never to a file saved without edits.
- Known gap: the app's own Remove watermark tool would take this line off for nothing. Decide whether that is fine.
- Own view: **a few free uses are kinder than a watermark.** People edit contracts, forms and applications, and a mark makes
  the file unusable for them; reviews of other scanner apps complain about exactly this.

## What could be paid, what should stay free

| Stay free for good | Good paid candidates | Later, if they are built |
|---|---|---|
| Scanning, filters, page finding | Word-like editing beyond a few free uses a month | Batch editing (find and replace in many PDFs) |
| Saving and sharing PDF and JPG | Editing words on scanned pages | Saved templates and letterheads |
| Text recognition and search | Editing tables | Compare two versions of a PDF |
| Sign, fill a form, mark up | PDF to Word and Excel beyond a few a month | Comments with replies kept in the file |
| Merge, split, rotate, compress | Batch tools on many files | Custom stamps and brand kit |
| Protect, unlock with the password, redact | Extra fonts and own font files | Certificate signatures |
| ID card page, backups, app lock | Own watermark presets | Bates numbering for legal files |

Safety and privacy tools (protect, redact, sanitise, app lock, backup) should never be paid: nobody should lose privacy or
their documents for not paying.

## Ways to charge

| Way | For | Against |
|---|---|---|
| One payment, yours for good | Fits an offline app with no account; easy to trust | Income stops after the sale |
| Yearly plan | Steady income for updates | People dislike subscriptions for an offline tool |
| Both, with the yearly one cheap | People choose | More to explain and support |
| A tip or "support the app" | No limits needed, keeps every promise | Earns least |

Suggested start: everything stays free, plus one single payment for "Edit PDF Plus" with a few free uses each month and no
watermark. Ads stay out: the app promises none.

## If it is built one day

1. One small `Plan` interface (free or Plus) that every check goes through, with a fake for tests. No checks spread around
   the screens.
2. Google Play Billing in one module of its own, so the rest of the app never touches it.
3. One honest sheet: what you get, the price, "Restore purchase", and Close where people expect it. Shown when a paid feature
   is used, never at start-up and never in the middle of unsaved work.
4. Unsaved work is never held back: if the free uses run out part-way, that file can still be saved.
5. Tests: offline after purchase, refund, new phone, clock changed, and an update from a version without plans.
6. Update the privacy policy, Data safety form and listing in the same release.
