# Review, UX round 4 (unpushed `8df44792..HEAD`, 9 commits)

Reviewer: independent read-only review, 2026-12-18. No Gradle run, no edits to code. Findings come from reading the code;
"plausible" marks one not traced end to end. Strings were checked with a script (placeholders and plural quantities of
every `strings_r4_*` file in en, hi, kn, ml, ta, te): no mismatches, no missing or extra names.

**Verdict: GO.** No blockers. Fix M1 before release (small, and the expense sheet promises "never an invented figure");
the rest can follow.

## Major

**M1. Expense total read from a payment-terms or due-date line.** `intelligence/ReceiptFields.kt:131-160`
(`findTotal` / `amountIn`). The grand-total tier (`amount due`, `balance due`, `total due`, ...) is read with
`bareInteger = true`, and the last matching line wins. The numbers on the line are not checked against dates or day counts.
- "Balance due within 30 days" printed under the real "Grand Total ₹1,180.00" gives total **30**.
- "Amount due by 15-01-2027" with the amount on another line gives **2027**. "Total due date 12.01.2027" gives **12.01**
  (the `12.01` token has a dot, so it is taken as the decimal amount).

The wrong figure goes into the XLSX and into the per-currency sum, and the name suggestion "Receipt · Shop · 30" uses it too.
Minimal fix: in `amountIn`, blank out the `TextDates.find(line)` spans before tokenising. Skip a bare integer followed by
`day(s)`/`month(s)`, or accept bare integers only when the line has a currency sign. Add tests for the three lines above.

## Minor

**m1. One search can show a closed locked folder's hits for a moment (plausible).** `LibraryViewModel.kt` `oneSearch`
uses `stateIn(WhileSubscribed(5_000))`, and its default `replayExpirationMillis` keeps the last value forever. Scenario:
1. Unlock folder X and search "bank": X's titles, snippets and thumbnails are in the cached state.
2. Leave the app for more than 5 s: folders re-lock and the upstream stops.
3. Come back to Search: `collectAsStateWithLifecycle` first shows the cached results, which include X, until
   `mapLatest` re-runs `library.search`.

While the upstream is still live, the relock also needs one async recompute. App lock, if it is on, probably covers the
flash. Fix: filter in the composable with the `hiddenFolders` it already has
(`results.scans.filterNot { FolderLock.hides(hiddenFolders, it.folderName) }`), or use
`WhileSubscribed(5_000, replayExpirationMillis = 0)`.

**m2. Export expenses does not re-check folder locks at run time.** `ExpenseExport.kt` `ExpenseExporter.start` /
`LibraryViewModel.loadForExport`. `combinePdfs` and `setFavorite` drop documents in hidden folders when the job runs.
The expense export reads whatever ids it gets. The selection is cleared on relock (`LibraryScreen.kt:527`), so the risk
is low. Fix: skip documents with `folderLock.isHidden(doc.folderName)` in `loadForExport`, as combinePdfs does.

**m3. "Scans still being read" counts every document in the OCR queue.** `LibraryViewModel.kt` `oneSearch`,
`scansStillReading = reading.size`. The count includes documents in closed locked folders and documents unrelated to the
query. It is a tiny leak (a count, no names). Fix: count only ids that are not in hidden folders.

**m4. Refunds and negative totals export as positive expenses.** `ReceiptFields.kt` `number` regex and
`signum() > 0`. "TOTAL -500.00" or "(500.00)" on a refund slip is summed as +500. Fix: keep a leading `-` or brackets
as negative and let the sum include them, or leave the total empty.

**m5. European thousands are misread.** `ReceiptFields.kt` `number` + `decimalComma`. "TOTAL € 1.234,56" gives
234.56: the tokens are "1" and "234,56". Low priority given the market. Fix: handle `\d{1,3}(\.\d{3})+,\d{2}` before
the general token.

**m6. A Qty and a Total on one line drop the total.** `ReceiptFields.kt` `notTheTotal` rejects the whole line.
"Total Qty: 5   Total Amt: 1,180.00", common on Indian POS slips, gives no total ("Total Amt" is not in the grand tier).
Fix: apply `notTheTotal` to the text before the chosen amount, or split the line at the second "total".

**m7. Day-first dates even on USD receipts.** `TextDates.kt` numeric branch. "03/04/2026" on a USD receipt is read as
3 April. This is by design for IN/UK. Optional: when `currency == USD`, read ambiguous dates month first.

**m8. Reminders are not cancelled when a document is deleted for ever.** `DateReminders.kt` `cancelAll` has no caller
outside the document menu. The worker handles it: a missing or binned document posts nothing. The leftover is a queued
WorkManager entry until it fires. The KDoc says `cancelAll` "belongs wherever a document is deleted for good". Either
wire it into permanent delete and empty-bin, or change the KDoc.

**m9. A reminder can be "set" with its channel switched off.** `ScanSavedSuggestions.kt` `canNotify()` checks the app
permission and `areNotificationsEnabled()`, not the `document_reminders` channel. If the user turned that channel off,
the chip says "Reminder set" and nothing ever shows. Fix: also check
`getNotificationChannelCompat(CHANNEL_DOC_REMINDERS)?.importance != IMPORTANCE_NONE`.

**m10. The reminder notification ID uses a 16-bit hash.** `AppNotifications.kt` `documentDateReminder`. The ID and the
PendingIntent request code are `hashCode & 0xFFFF`. Two documents with reminders on the same day collide 1 in 65 536:
one notice replaces the other, and the tap opens the second document. Acceptable; could use the full hash with a lead bit.

**m11. Empty listed folders are not in the app's own backup.** `SettingsStore.listedFolders`; the
`EncryptedDocumentPackage` manifest holds only each document's `folder`. After a restore, empty folders are gone, and the
folder lock set is not in the package either (that part predates this change). Device-to-device transfer keeps both
(DataStore is in the file domain). Nothing is lost except empty names. Record it in AUDIT_FINDINGS.

**m12. Name suggestions and reminder dates are computed in composition, on the main thread.** `ScanSavedSheet.kt`
`remember(text, today) { nameSuggestions(...) }` and `ReminderDates.soonest(...)`. They run `analyze()`, `ReceiptParser`
and `TextDates` over up to 20k and 30k characters. This is fine for one page; a long multi-page scan may drop frames when
the text arrives (plausible, not measured). Fix: `produceState` with `Dispatchers.Default`.

**m13. One search re-runs the whole search on every reading change.** `LibraryViewModel.kt` `oneSearch` combines
`operations.textReading`. During a bulk import, every page finished re-runs `library.search`. For a non-ASCII query
(Hindi, Tamil) that loads every active document (`DocumentDatabase.search` path), then re-filters the phone list.
`mapLatest` cancels the coroutine but not the blocking Room call. Fix: map `textReading` to its size and use
`distinctUntilChanged`, or debounce it (around 500 ms).

**m14. The folders block needs at least one document.** `LibraryScreen.kt` `folderTilesShown` requires
`overview.documentCount > 0`. On a new library, "New folder" cannot be reached and listed empty folders are not shown.
A listed folder is also missing from the save-folder pickers: `AppViewModel.saveFolders` and
`DocumentViewModel.saveFolders` use `overview.folders` only, so a scan from Home cannot be saved into a new empty folder.
"Scan into" from inside the folder does work (`cameraInFolder`).

**m15. "Move documents here" quietly takes documents out of open locked folders.** `LibraryViewModel.documentsToMove`
lists documents of locked folders opened this session, with no lock mark. Moving one into an unlocked folder removes its
protection without a word. Fix: leave out locked-folder documents, or show a lock icon on the row.

**m16. The page strip decodes thumbnails larger than shown.** `DocumentPagesPane.kt` `PageStrip` uses `THUMBNAIL_GRID`
(420 px) for a 56×80 dp cell (about 170×240 px at 3x). Memory and decode time are wasted on long documents. The large
page at 1600 px is a single bitmap: OK.

**m17. "On this phone (300)" is capped silently.** `OneSearch.build` takes `PHONE_CAP` after the sort, and the section
title shows `hits.size`. Optional: "300+" when capped.

## Checked and fine

- Folder tiles hide the count of a closed locked folder. Opening one, New folder on an existing locked name, and the
  Search folder chip all go through `deviceUnlock`.
- One search returns nothing for a hidden folder filter and filters scans by `inHidden`. Snippets come only from those
  rows, and the phone section is name-only.
- Folder delete only clears the folder field. Undo restores the documents, the listed name and the lock. Rename moves the
  lock before the documents (F293 order kept) and keeps the listed name. Rename, unlock and remove of a locked folder need
  the device unlock.
- Reminder notification: names no document and uses `VISIBILITY_PRIVATE` with a neutral public version. With app lock on,
  the body goes through `noticeBody`. A tap opens the document through the normal intent.
- The worker posts nothing for a missing or binned document or a past day. The Hilt worker factory is present, unique
  names (`scanpro-date-reminder-<id>-<lead>`) cannot collide with other work, and the POST_NOTIFICATIONS request runs only
  on API 33+.
- GSTIN check character matches the official mod-36 algorithm (checked in Python against known numbers). The format
  regex and the repair positions are right, and repair is only accepted when the checksum then passes.
- Indian grouping (1,23,456.00) is parsed correctly. The XLSX writes totals as numbers. Every text cell is an inline
  string, XML-escaped (& < > " and control characters), so formulas in merchant names or titles are never evaluated: no
  formula injection in XLSX.
- Table preview: the same `OcrLayout.table` rows as `DocumentExporter`, detected off the main thread. With no table,
  `exportExcelDirect()` runs as before. A false positive costs one extra sheet, not a different file.
- Document page: every `R.string` the old DocumentScreen and DocumentScreenParts used is still referenced. Mark-up
  chips, Add page (wide), Split and Merge (⋮), the duplicates banner, page options (long press, as before) and move
  earlier/later on the current page are all present. The selection follows the page id after a move.
- The standalone `PhonePdfsRoute` lost its search pill but has no caller (dead code).
