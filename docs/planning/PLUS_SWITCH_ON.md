# Switching on ScanAnyTime Plus (paid tools)

Status: **switched off.** Everything in the app is free. This file says what is already in place and what to do on the
day the owner decides to sell Plus. Owner's request of 2026-12-24 (finding F807). The thinking behind it (what stays
free, the watermark question, ways to charge) is in `docs/planning/FUTURE_PREMIUM_EDIT_PDF.md`.

Honest size of the job: about a day, not a minute. The app side is ready; payments also need a product in Play Console,
a test purchase on a real phone, and a new store listing and privacy page.

## What is already in the app (compiled, tested, does nothing today)

| Piece | Where | Today |
|---|---|---|
| The plan: "may this tool be opened?" | `app/src/main/java/com/example/scanpro/core/plan/Plan.kt` (`Plan`, `FreePlan`, `LocalPlan`) | `FreePlan` allows every tool |
| The one gate | `feature/tools/PdfToolsScreen.kt`: `launchTool` (tiles, choosers) and `openOrAskFor` (a file handed over from the viewer or a file's menu) | Never blocks |
| The Plus sheet | `feature/tools/PlusSheet.kt`, words in `res/values*/strings_plus.xml` (six languages) | Never shown |
| Tests | `core/plan/PlanTest`, `feature/tools/PlusSheetTest` | Run with a paid plan made for the test |

## What is kept outside the app (not compiled, not tested)

`docs/planning/plus/PlayBillingPlan.kt.txt`: the paid plan, with Google Play Billing, the list of paid tools, three free
uses a month and the rule that a purchase is remembered offline. It was written from memory of Billing Library 7 and has
never been built: check each call against the current library.

## Steps to switch on

1. **Decide** the price, the paid tools (`PAID_TOOLS` in the file above) and the number of free uses. Keep privacy and
   safety tools free.
2. **Play Console:** Monetise > Products > In-app products > create `scananytime_plus` (one-time), set the price, activate.
   Add a licence tester (Settings > Licence testing) so test purchases cost nothing.
3. **Library:** in `gradle/libs.versions.toml` and `app/build.gradle.kts` add `com.android.billingclient:billing-ktx`
   (the newest version; keep the checksum rules of this repo). It adds the `com.android.vending.BILLING` permission:
   write that into `SECURITY.md` and `docs/playstore-release/PLAYSTORE_PERMISSIONS_AUDIT.md` first (rule 2 there).
4. **Code:** copy `docs/planning/plus/PlayBillingPlan.kt.txt` to
   `app/src/main/java/com/example/scanpro/plus/PlayBillingPlan.kt`, make it compile, and provide it at the app's root, in
   `MainActivity` around the app's content:
   `CompositionLocalProvider(LocalPlan provides plan) { ... }`, with `plan` made once (a Hilt `@Singleton`).
5. **Count free uses:** call `plan.used(toolId)` where a tool's result is shown (`lastResult` in `PdfToolsScreen.kt`), and
   say "2 free uses left this month" on the Plus sheet (`PlusSheet.kt` has room in its header).
6. **Keep-all cases:** unsaved work is never held back (if the free uses run out part-way, that file still saves);
   nothing is asked at start-up; a file made before Plus existed is never marked.
7. **Tests to add:** offline after purchase (still Plus), refund (Plus goes at the next clear answer from the store), a
   new phone (Restore purchase), the month turning over, an update from a version without plans, the sheet at 200 % text.
8. **Promises to change in the same release:** `store/LISTING_KIT.md` says "No watermark, no page limit, no
   subscription" and "Free PDF tools, no limits"; the privacy page (payments are handled by Google Play; the app stores
   only "Plus owned: yes/no" on the phone); the Data safety form (purchase history is handled by Google, not collected by
   the app); `SECURITY.md`.
9. **Try it** on a phone with the licence tester account: buy, close the app, open offline, use a paid tool; refund from
   Play Console and see Plus go; reinstall and Restore.

## Which tools could be paid (owner's list, 2026-12-24)

| Keep free for good | Good paid candidates |
|---|---|
| Scanning, filters, page finding | Edit PDF like a document (text, scanned pages, tables, pictures) beyond a few uses a month |
| Saving and sharing, text recognition, search | PDF to Excel beyond a few a month |
| Sign, fill a form, mark up | Translate a PDF |
| Merge, split, rotate, compress | Tools on many files at once (Batch) |
| Protect, unlock, redact, remove hidden data | Compare two PDFs |
| ID card page, backup, app lock | Later: extra fonts, own watermark presets |

Suggested: one payment ("ScanAnyTime Plus"), no subscription, no forced watermark, three free uses a month.
