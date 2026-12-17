# R1 UX: end-to-end journey vs the leaders (2026-12-17, read-only, commit befe8602)

Method: code and string reading, the research notes in `research_notes/Scan quality and after scan experience/`, `docs/AFTER_SCAN_JOURNEY.md`, Robolectric renders in `app/build/screenshots/`, and a few web searches. **Nothing was run on a phone.** Effort: S under a day, M a few days, L a week or more. "Owner" = needs the owner's decision.

Render dates: `02-home`, `03b-files-list`, `05-home-empty`, `06-document`, `07-scan-review`, `13a-home-text200`, `02d-home-small` are from **2026-12-16 01:28**, so they predate today's review, filter and sheet changes. `scan_saved_card.png`, `settings_light_main.png` and `tools-landing-tall-*` are from 2026-12-17 (the settings and tools ones from 03:29). Renders use fixture data (a "Last backup: Oct 9, 2025" row, a red unsaved banner, blank filter tiles), so fixture artefacts are flagged as such, not as bugs.

Not re-proposed (already in progress): bigger review preview with brightness/contrast side sliders, passport guide and ID animations, tools and settings fixes from the three reviews (water reminders, store defaults, output names, duplicate "Most used" tiles, OCR script label, merge Edit/Annotate), slim Scan saved sheet, review every time, Google full mode.

## What is already at or above the leaders (keep, say so in the store listing)

- Offline, no account, no ads, no watermark, no page cap at share: the clearest edge over TapScanner (free share capped at 5 of 12 pages, Play reply 2026-11-24) and CamScanner (watermark). Source: `market_after_scan_ux.md` 1.6, 1.5.
- Recycle bin with 30 days plus "Unsaved scans" recovery for 30 days: Genius Scan has no Trash (its help) and Adobe users ask for one (Play review 2026-12-15).
- Share sheet with PDF quality and the resulting size (Tiny Scanner, Clear Scan, vFlat do it; Drive, Notes and Adobe do not).
- Search covers titles, tags, folders and recognised text, with recent searches (`strings_library.xml`).
- The rating prompt does not gate happy users to Play (F392), which Play policy forbids. Good trust practice.
- Review: press or tap to compare Original, pinch and double-tap zoom, an "automatic name shown before saving" cell, Name and Folder in the review. No leader shows the name before saving except Adobe's pencil.
- Six languages (English, Hindi, Tamil, Telugu, Kannada, Malayalam): 3,219 English strings, 11 not translated in Tamil, all of them units or aspect-ratio labels. No leader covers four Dravidian languages in its UI.
- Camera permission refusal, camera-in-use, Do Not Disturb and no-Play-services errors each have their own plain message and an exit (`strings_scanner.xml`).

## Findings, ranked

### 1. On a small phone, Home shows no documents without scrolling; the hero sells instead of serving the daily user
- **What:** Home stacks search, an (alarming) unsaved banner, a tall gradient hero with a slogan and four buttons, then three tiles, and only then "Recent". On a 360 x 640 dp render nothing from the library is visible; at 200 % text (`13a-home-text200-light.png`) the "QR code" chip is clipped at the card edge, the search hint is cut to "Search titles, tags…", and the FAB covers the first Recent titles (already noted in the settings review). Three entry points to the same camera sit on one screen (hero button, FAB, Scan tab/centre button).
- **Where:** `feature/library/LibraryScreen.kt`, `LibraryScreenParts.kt`, `HomeTips.kt`; renders `02d-home-small-light.png`, `13a-home-text200-light.png` (both 2026-12-16).
- **Market:** Genius Scan, Drive and Files open on the document list with one scan button; Adobe Scan opens on the camera (long-standing behaviour, not re-checked today). Neither spends a quarter of the screen on a slogan once there are documents.
- **Fix:** hero in full only for an empty library or the first 3 scans; afterwards a compact "Scan" row with the mode chips, Recent directly under search, the unsaved banner in amber and below Recent's header or as a slim bar. Add a setting "Open on the camera" (off by default). Remove the hero's own "Start scanning" once the FAB is present, or drop the FAB on Home.
- **Effort:** M. **Owner:** yes (the hero and the slogan are brand choices).

### 2. First run is about nine screens, and asks for notifications before showing any value
- **What:** language picker, three intro pages, "Allow access" (camera and notifications together, `PermissionsIntroScreen.kt:79`), "You're ready to scan", then a three-step Home tour, then the camera. Notifications are asked again after the first saved scan (`FirstRunHints.NOTIFICATIONS_AFTER_FIRST_SAVE`, `ScanProApp.kt:430`). Two asks for one permission, the first one with no context. The settings review also found no verified "Skip all". The handoff notes a pending owner request to bring back the pre-U1 welcome pages before the language picker, which pulls the other way.
- **Where:** `ui/ScanProApp.kt:221-240, 523-545`, `ui/PermissionsIntroScreen.kt`, `ui/HomeTour.kt`.
- **Market:** Drive and Files have no intro; Genius Scan and Adobe go to the camera quickly; Android's permission guidance is to ask in context (general guidance, not re-fetched).
- **Fix:** ask only for the camera on the permissions screen (and not at all until "Scan your first page" is tapped); keep the notification ask after the first save only; one "Skip" on intro pages that also skips the Home tour; make the tour a Home card that can be dismissed instead of a modal walk.
- **Effort:** S to M. **Owner:** yes (U1 removed the welcome pages on purpose; the pending request contradicts this).

### 3. The scan's own organisation help is hidden: "Insights" tab, no suggested folder or tag at save
- **What:** `DocumentIntelligenceEngine` already finds suggested tags, bills and business cards, but tag suggestions live only on the Insights tab (`DocumentScreen.kt:1214`), a label nobody will guess. The slim Scan saved sheet has a Folder row but offers no suggestion, so a month later the library is a flat list. Files has no grouping by date (no sticky headers found in `feature/library`), no filter by document type.
- **Where:** `feature/document/ScanSavedSheet.kt`, `DocumentScreen.kt:1200-1230`, `feature/library/LibraryScreen.kt`, `intelligence/DocumentIntelligenceEngine.kt`.
- **Market:** Scanner Pro "Smart Categories" (Receipt, Invoice, Form, Book, ID Card, Business Card, Passport, ..., free on the App Store; Readdle post last updated 2021-11-09, so old but it is the model); Zoho Scanner auto-tagging and categorisation (NewsBytes snippet, search 2026-12-17, not opened); CamScanner promotes AI naming, tags and folders (Play event page, not clearly attributed, treat as weak). Genius Scan, Adobe and Drive offer a name suggestion but no auto-folder.
- **Fix:** (a) one tappable chip row "Add to: Receipts · Tax" in the Scan saved sheet from the on-device classifier (a suggested folder that already exists, never a new one without a tap); (b) rename the Insights tab to "Details" and move tags to the document header; (c) Files list: Today / Yesterday / This month headers when sorted by date; type filter chips (Receipts, IDs, Forms) from the same classifier.
- **Effort:** M. **Owner:** no for (b) and (c); yes for (a) (a new prompt in the slim sheet).

### 4. The phone holds the only copy and backup is invisible until the user digs
- **What:** Automatic backup is off, with no nudge in the first-run flow, on Home or in the saved sheet. The only reminder is a notification switch (off by default, in a notifications page that says "Notifications are off", `strings_scheduled_backup.xml`, `SettingsStore.kt:339`). The Settings main row shows "Last backup: <date>" with no warning when it is old.
- **Where:** `feature/settings/SettingsBackupPage.kt`, `ScheduledBackupSection.kt`, `SettingsMainPage.kt`, Home.
- **Market:** Adobe, Drive, Genius and Notes all put a second copy somewhere automatically (cloud). For an offline-only app a lost phone is the one unrecoverable failure and the clearest trust risk.
- **Fix:** after the 5th saved document (once, dismissible, "Not now" backs off 30 days) a Home card: "Your scans live only on this phone. Set up a backup in a minute." Staleness colour on the Backup row (amber after 30 days, no backup ever = amber). No new permission; the encrypted folder backup already exists.
- **Effort:** S to M. **Owner:** yes (a new prompt; counts as "no new permission", so the hard limits hold).

### 5. Camera: ID card and laminated cards get less help than documents
- **What:** auto-capture is off in ID mode and the glare hint is hidden there (`CameraScannerScreen.kt:801-805, 2178`), although glare on laminated cards is the common failure. Mode hint says "Front and back on one page" even for Front only or Passport (`strings_scanner.xml:294`), and the intro says "Scan the front, then the back".
- **Where:** `scanner/ui/CameraScannerScreen.kt`, `strings_scanner.xml`, `strings_intros_new.xml`.
- **Market:** Adobe Scan auto-capture default (official help, 2026-05-25); Onfido and BlinkID glare detection; iScanner ID modes. (Camera review items 3, 4, 5; not in the work-in-progress list.)
- **Fix:** show glare and too-dark hints in ID mode; enable auto-capture once the card outline has held steady, with the same "tap any time" line; make the mode hint follow the chosen ID kind in all six languages.
- **Effort:** S. **Owner:** no.

### 6. Where did my scan go? The document page opens as small thumbnails and the title is not tappable
- **What:** a saved scan opens on a Pages tab of 150 dp thumbnails with arrow buttons for order (`06-document-light.png`, 2026-12-16). A page opens in a preview on tap. The title in the top bar is truncated ("Acme Supplies invoice 4…") and rename is only in ⋮. Genius Scan, TapScanner and Tiny Scanner use a tappable underlined title. The "Page options" label sits in the bottom bar next to Share and Add page, so Crop, Adjust, Rotate appear twice (chips and bar).
- **Where:** `feature/document/DocumentScreen.kt:728-790, 1415`, `DocumentScreenParts.kt:190-340`.
- **Market:** Drive 2025 redesign: full-screen page previews, a thumbnail strip, tools carousel under the preview (9to5Google 2025-09-01); Genius Scan 8 puts the name under the thumb (2025-05-12).
- **Fix:** open on the first page large with the strip below (same layout as the review), title tappable to rename, one place for page tools.
- **Effort:** M to L. **Owner:** yes (changes the screen the owner already knows).

### 7. Errors read like logs: no next step
- **What:** examples in `strings_errors.xml`: "This page was changed by another edit. Your change was not saved; try again." ("another edit" is meaningless to a user), "The page's original image couldn't be read", "The PDF couldn't be saved", "The image %1$s couldn't be saved". Only some carry an action (Retry on a failed scan save). The Files render with "6 documents" shows an empty list with no skeleton (`03b-files-list-light.png`; likely a fixture or loading state, check on device).
- **Where:** `res/values/strings_errors.xml`, `strings_messages.xml`; snackbar host in `ScanProApp.kt`.
- **Market:** Adobe and Drive give a single cause and action ("Free up space", "Try again"). No source on their exact wording; this is a judgment on plain language.
- **Fix:** audit each error for cause plus next step (full phone: "Open Storage"; unreadable page: "Keep the other pages / Retake"); add a loading skeleton to Files and Home lists.
- **Effort:** S to M (strings in six languages). **Owner:** no.

### 8. App lock: one switch, a fixed 30 s timeout, no "lock on leaving the app" choice
- **What:** `LOCK_TIMEOUT_MS = 30_000L` (`MainActivity.kt:788`) with no setting. The lock screen copy is good ("Your documents stay private on this device"). Locked folders hide documents but say plainly they are not encrypted (good honesty, `lib_lock_folder_message`).
- **Market:** most banking and password apps offer immediate / 1 / 5 minutes (general practice, no document-scanner source found; Genius Scan and Adobe lock details not verified).
- **Fix:** a "Lock after" row (Immediately, 30 s, 5 min, 15 min). Share-sheet round trips already need the grace period.
- **Effort:** S. **Owner:** no (hard limit "weaken security" is not touched; "Immediately" strengthens).

### 9. Review polish gaps that read as "unfinished"
- **What:** (a) in `07-scan-review-light.png` (2026-12-16) the filter tiles are blank grey boxes; the later commit 66779fb5 says previews now match the saved page, so confirm on a phone that tiles show a loading shimmer, not blank, when the list opens; (b) the Enhance row shows a greyed switch beside "Original always shows the photo as taken": it reads as broken, not as "not available on Original"; (c) three round buttons (Retake, Delete, Rotate) have no labels, beside the Save button (`u6_review_bottom_row_dark_2x.png`, 2026-12-17: check TalkBack and labels); (d) Name cell says "Automatic" in the 2026-12-16 render, the text the owner asked to replace with the real name (today's sheet should show it).
- **Where:** `scanner/ui/ScanReviewScreen.kt` (filters ~`:1025`, Enhance row, bottom row `:1169-1200`), `ScanReviewParts.kt`.
- **Market:** Clear Scan and Genius iOS use thumbnail filters; Adobe's filters are a labelled menu. Neither shows a disabled control with an explanation sentence.
- **Fix:** shimmer placeholder; replace the greyed switch with a hint line "Switch to a filter to use Enhance"; text labels or long-press tooltips on the three buttons at large text.
- **Effort:** S. **Owner:** no.

### 10. No shutter or auto-capture haptic; success has no moment
- **What:** the camera has a shutter sound (`RegionalShutterSound`) but no haptic tick on capture, on auto-capture lock or on the page flying into the counter. Haptics exist in the bottom bar, Library, Scan saved sheet, tools and page grid, but not in the camera. There is no small success moment other than the sheet's check.
- **Where:** `scanner/ui/CameraScannerScreen.kt`.
- **Market:** not verified for the Android leaders; Apple Notes' scanner gives haptic and a shutter flash (my recollection, not re-fetched).
- **Fix:** `HapticFeedbackType.LongPress` or `Confirm` on capture and on auto-capture lock, gated by the system touch-feedback setting and by the user's silent mode for sound; no animation cost.
- **Effort:** S. **Owner:** no. Unmeasured and unverified on a device.

## Further findings (lower rank)

11. **Tools landing repeats tools in "Most used" and in their groups** (`tools-landing-tall-light.png`, 2026-12-17: Merge, Split, Compress, Sign, Make searchable twice) and the Optimise group is mostly repeats too. Covered by the tools review item 2; the point here is the *first impression*: the first screen of Tools shows 6 duplicates before anything new. S, owner yes.
12. **Back-to-camera and "Quit scanning?" asymmetry** (journey problems 8-11): pages can vanish after a day if Android kills the app; Adobe shows "Scan in progress: Continue / Save now" on return. Already an owner decision in `AFTER_SCAN_JOURNEY.md` problem 8. I support it: list abandoned sessions under Unsaved scans, "Continue" on Home. M, owner yes.
13. **Google AI scanner Cancel is silent and pages from it vanish** (problems 10, 11). A "Discard scans" confirm is Google's own; nothing to do except a one-line snackbar "No pages kept". S.
14. **"Notifications are off" on the Settings row but five switches are on inside**; documented in the settings review (item 3 of section 1). Mentioned because it is the first trust signal a cautious user reads. S.
15. **Share target speed:** Scan saved sheet's "Share as PDF" is one tap, 2 taps from last capture with Never/If needed (journey table): ahead of Drive (5+) and Adobe (5). No change; keep the count in the store listing (as an inference, not measured).
16. **Text recognition language row says "Latin"** for users whose UI is Tamil, Telugu, Kannada, Malayalam or Hindi, so OCR of their own script is not offered (Dravidian OCR is not shipped). This is the biggest regional gap against the app's own marketing across six languages: Google ML Kit has no Dravidian on-device text recogniser in the bundled models (the app lists Latin, Devanagari, Chinese, Japanese, Korean). Tell users plainly where they scan, via a hint. M (a text hint is S), owner yes for the claim. Adobe Scan release notes list "additional languages for on-device OCR" in 2026 (regional mirror, not confirmed for Indian scripts).
17. **Large text:** Home clipping (finding 1), the camera bar and Settings looked acceptable in the 200 % renders I opened (`13a-home`, `tools-landing`); I did not open `13d-scan-review-text200`, `13e-settings`, `13f-tools` so I cannot vouch for those.
18. **Delight inside reason:** header weather scenes ("Good night" with a moon) are charming, but a document tool gains more from "Good evening, 3 documents waiting to be backed up" style useful text; low priority, owner taste. Header scenes are already gated by reduced motion and Battery Saver per the motion review.

## Market facts used (searched 2026-12-17 unless stated)

- Adobe Scan Android release notes 2026: Book mode capture (Jan), OCR limited to 5 pages for free users (Jan), more on-device OCR languages, AI summary, multipage rotate/delete (Feb to Apr, Japanese mirror of the release notes). https://www.adobe.com/go/scan-android-release-notes
- CamScanner 2025 and 2026: Auto Page-Turn Capture, AI Image Detector (Feb 2026), AI tax-document workflow; nothing confirmed on AI naming or smart folders in 2026. https://blog.camscanner.com/2025/12/19/camscanner-releases-2025-annual-summary-highlighting-breakthrough-innovation-and-a-global-user-base-exceeding-300-million/
- iLovePDF app: scan, OCR, sign, cloud links; Android build 4.1.0 uploaded 2026-09-21 (APKMirror); premium about $5.49 a month on Apple's store; release notes not visible. https://www.apkmirror.com/apk/ilovepdf/ilovepdf-pdf-editor-scanner
- Readdle Scanner Pro Smart Categories, page "last updated Nov 9, 2021": categories listed above, free on the App Store; OCR and full-text search need Plus at $19.99 a year. https://readdle.com/blog/scanner-pro-smart-categories
- From the existing notes (dated there): Drive scanner redesign 2025-09-01 and Smart Batch 2026-05-29; Genius Scan 8 naming 2025-05-12; TapScanner free share cap 2026-11-24; Microsoft Lens retired 2026-01-09 to 2026-03-09; Apple Notes scan help 2026-02-13.
- Not found: official help for TapScanner, Apple Notes settings, Genius Scan settings; app-lock delay options of any scanner app; haptic behaviour of Android scanners.

## Decisions that need the owner

1. Compact Home once the library has documents; "Open on the camera" setting (finding 1).
2. First run: drop the up-front notification ask and add one Skip, versus the pending request to restore welcome pages (finding 2).
3. A suggested-folder chip and a type filter from the on-device classifier (finding 3a).
4. A one-time backup card (finding 4).
5. Document page redesign to a large preview (finding 6).
6. The Tools "Most used" group and the OCR language wording (11, 16).
