# After-scan journey: every button from the last capture to a saved and shared file

Written 2026-12-16 from the code on `claude/awesome-clarke-ussjo3` (base `0092ec24` plus the after-scan commits of that
day). **Read from the code and from Robolectric tests; nothing here was checked on a phone.** Paths are relative to
`app/src/main/java/com/example/scanpro/`; line numbers are those of the day it was written and drift with later edits.

Two scanners feed one journey. The **ScanAnyTime Scanner** is the app's own camera. The **Google AI Scanner** is Google's
ML Kit document scanner: its capture and preview screens belong to Google, and the app only sees the pages it hands back.
Since F641 both end in the same review, the same saving work and the same "Scan saved" sheet.

"Check pages before saving" (Settings › Scanning) has three values, called here **Always**, **If needed** and **Never**.

## 1. Taps and waits at a glance

Taps are counted from the last capture. "Share" ends at Android's share sheet (choosing the app there is one more tap).

| Scanner | Setting | Steps to a saved document | Taps to saved | Taps to shared PDF | Waits, and what shows |
|---|---|---|---|---|---|
| ScanAnyTime | Always | Done → review → Save | 2 | 3 | Save button dots while outlines are confirmed; then the saving line (page n of m) on Home or Files |
| ScanAnyTime | If needed | Done → pages checked → saved (review only if a page is flagged: then Save) | 1 (2) | 2 (3) | "Checking pages…" in the camera; then the saving line |
| ScanAnyTime | Never | Done → pages checked for their outline → saved | 1 | 2 | as above |
| Google AI | Always | Google's Save → pages copied → review → Save | 2 | 3 | "Copying photos…"; Save button dots; then the saving line |
| Google AI | If needed | Google's Save → copied → checked → saved (review only if flagged: then Save) | 1 (2) | 2 (3) | "Copying photos…", then "Checking pages…" on the same progress screen; then the saving line |
| Google AI | Never | Google's Save → copied → saved | 1 | 2 | nothing while the pages are copied (short; see problem 12); then the saving line |

After the save both scanners behave the same: the document opens by itself if the person is on Home, Files, Tools or
Settings (`ui/ScanProApp.kt:327`), otherwise a "Scan saved · Open" message appears (`AppViewModel.kt:180`). The "Scan
saved" sheet is over the opened document, and its **Share as PDF** is the one remaining tap.

## 2. ScanAnyTime Scanner

### 2.1 Camera, with pages taken (`scanner/ui/CameraScannerScreen.kt`)

| Button or gesture | What it does | Where the person lands | Pages kept? |
|---|---|---|---|
| Shutter | Takes a page; it flies into the counter | Camera | Yes |
| Counter pill "Done" (`:2556`, `finishScan` `:976`) | ID card: both sides are put on one page first. Then `reviewOrSave` (`:902`): Always opens the review; the other settings check the pages and save unless a page needs a look | Review, or the screen the camera was opened from | Yes |
| Page thumbnail in the strip (`:2257`) | Opens the review on that page (not while a shot is in flight) | Review | Yes |
| ✕ on a strip thumbnail (`:2263`) | Removes the page; an Undo chip shows for 6 s (`:964`), then the file is deleted | Camera | Until Undo runs out |
| Close ✕ (`:2109`) and system Back (`:586`) | With pages: "Quit scanning?" with Discard and Cancel (`:1668`). With none: closes | Camera (Cancel) or the previous screen (Discard) | Asked first |
| Gallery button (`:643`) | Copies picked photos into the scan as pages | Camera | Yes |
| Google AI button (`:2148`) | Shown only for a new scan with no page taken yet (`scanner/CompatScanner.kt:192`): closes the camera and opens Google's scanner | Google's scanner | Nothing to lose |
| Rotating the phone | Pages, outlines, looks, name and folder are saved state; the session folder is not deleted on a turn (`:1594`) | Same place | Yes |
| Leaving the app and returning | Same screen. The session folder is deleted only on Discard or when the screen is really closed (`scanner/ui/CaptureSessionPolicy.kt:12`) | Same place, behind the app lock if it is on | Yes |
| The system closes the app in the background | Android restores the screen from saved state; pages reopen in the review | Review | Yes, if Android restores the task (see problem 8) |

### 2.2 Review, "Adjust page" (`scanner/ui/ScanReviewScreen.kt`)

| Button or gesture | What it does | Where the person lands | Pages kept? |
|---|---|---|---|
| Back arrow (`:594`) and system Back (`:327`) | Returns to the camera; the next Done comes back to the review. Without camera permission it asks "Quit scanning?" instead | Camera, or the question | Yes |
| Back while a turn or the save runs (`:326`) | Swallowed: leaving then would strand a half-written file | Review | Yes |
| Undo (`:601`) | Puts this page back to how it was when the review opened | Review | Yes |
| ⋮ › Move earlier / later, Rotate all, Add another page (`:607`–`:634`) | Reorders, turns every page, or returns to the camera for one more page | Review, or camera | Yes |
| Tabs Crop · Filters · Adjust · Reorder (`:887`–`:890`) | Switch the tool panel; Reorder only with two or more pages | Review | Yes |
| Crop: corner handles, Auto detect (`:930`), No crop (`:945`), Curve (`:982`) | Change this page's outline; nothing is cut out of the photo | Review | Yes |
| Filters: a tile (72 dp, name over its foot), the Enhance switch chip beside the tiles; "Use … on all pages" (`:1025`) | The look for this page, or for every page | Review | Yes |
| Brightness slider (left edge of the page) and Contrast slider (right edge), in Filters and Adjust only (2026-12-17) | Drag up or down for more or less, 0 in the middle; double-tap resets; the page follows live. The same values as the Adjust tab's rows, per page | Review | Yes |
| Adjust: Enhance, shadows, fingers, sliders, Reset, "Apply to all pages" (`:1077`) | Per-page adjustments | Review | Yes |
| Reorder: drag, or the arrow buttons (`:1109`) | Moves a page | Review | Yes |
| Page-note chip in the top bar ("Blurred", "Duplicate?", …; replaced the dark notice box above the page, 2026-12-17) | Opens a sheet with the details and Adjust crop, Retake, Keep and, for a repeat, Remove. Keep hides the chip; Remove takes the page out with Undo | Review | Undo, or asked first |
| Name cell (`:1135`, dialog `:543`) | Shows the typed name, else the **automatic name the scan will get**, else "Automatic". Opens "Name this scan" with that name to edit | Review | Yes |
| Folder cell (dialog `:557`) | Opens the folder picker ("No folder", an existing one, or a new name) | Review | Yes |
| Retake (camera icon) | Returns to the camera; the next shot replaces this page | Camera | Yes |
| Delete (`:283`) | With other pages left: removed at once with Undo in a message. Last page: "Delete page?" first (`:568`), and deleting it closes the review | Review, or the camera | Undo, or asked first |
| Rotate (`:1169`) | Tap turns right, long press left | Review | Yes |
| Save / Save all (n) (`:1200`) | `saveReviewed` (`scanner/ui/CameraScannerScreen.kt:867`): hands pages, outlines, looks, name and folder to the saving work and closes the camera | The screen the camera was opened from (Home, if that was Tools or Settings) | Yes: owned by the saving work from here |
| Rotating, leaving and returning | Tab, open dialog, name, folder and every page edit are saved state | Same place | Yes |

### 2.3 Saving (`work/ImportScanWorker.kt`)

| Event | What shows | What the person can do |
|---|---|---|
| Work starts | Top bar line on Home ("Finishing … scan", then "Saving scan: page n of m…", `:120`), the moving bar on Files and on an open document, and a notification | Keep using the app; Stop is not offered (the save cannot be stopped) |
| Finished | The document opens with the "Scan saved" sheet (`:163`–`:165`); from a document or the camera a "Scan saved · Open" message instead | Share, rename, move, sign, add pages |
| Failed, may pass (`:135`) | "Could not save the scan yet. Trying again…"; two more tries after 10 s and 20 s | Wait, or keep working |
| Failed for good, or the phone is full (`:143`) | "Could not save the scan: reason" with **Retry**, a notification, and the scan under **Unsaved scans** with the reason | Retry now, or later from Unsaved scans |
| App closed during the save | WorkManager runs the save again when the app next starts | Nothing needed |

### 2.4 "Scan saved" sheet (`feature/document/ScanSavedSheet.kt`, wired in `feature/document/DocumentScreen.kt:572`)

| Button or gesture | What it does | Sheet afterwards |
|---|---|---|
| Thumbnail (`:204`) | Keeps a typed name and shows the document underneath | Closed |
| Name field (`:238`) | Renames on Done on the keyboard, and whenever the sheet closes (`commitName`, `:170`) | Open |
| Folder row (`:252`) | Opens the folder picker over the sheet (`DocumentScreen.kt:614`); the row then shows the new folder | Open |
| Bill or business-card card | Copies the total, or opens the new-contact form | Open (copy) |
| **Share as PDF** (`:280`) | Renames if needed, then Android's share sheet with the PDF | Closed |
| Copy text · Save to device · Add pages (`:283`) | Copies the recognised text; opens the system "save as" picker; opens the ScanAnyTime camera to add pages | Open (copy), closed (others) |
| More options (`:316`) › Share as JPG, Share as Word, Save to Google Drive, Print, **Sign** (`:336`–`:353`) | Each renames first, then runs; Sign opens the signature pad for the page on screen | Closed |
| Scan another (`:365`) | Opens the scanner chosen in Settings | Closed |
| Done (`:363`), swipe down, tap outside, system Back (`:184`) | Keeps a typed name and closes | Closed; the document stays open |
| Rotating; leaving and returning | Name being typed, More options and an open folder picker are saved state | Open |

### 2.5 The opened document and its share sheet (`feature/document/DocumentScreen.kt`)

| Button or gesture | What it does |
|---|---|
| Share (bottom bar) | Opens the export sheet; its first row **Share PDF** (`:1247`) shares at once, "Pages and quality" (`:1252`) opens the options |
| ⋮ › Move to folder | A text box for the folder name (the sheet's picker is the richer of the two; see problem 17) |
| Sign chip | The same signature pad the sheet's Sign opens |
| Back arrow and system Back | Closes an open sheet or dialog first, then returns to the screen under the document |

### 2.6 Unsaved scans (`feature/kept/KeptScansScreen.kt`, list in `work/KeptScans.kt:84`)

Reached from the failure message's action, the failure notification (`MainActivity.kt:495`) and the banner on Home.

| Button or gesture | What it does | Pages kept? |
|---|---|---|
| Save again (`:246`) | Runs the save again with the outlines and looks that were confirmed | Yes |
| ⋮ › Share photos (`:219`) | Shares the photos as they were taken | Yes |
| ⋮ › Discard | "Discard this scan?" first (`:156`) | Asked first |
| Back (`:113`) and system Back | Returns to the previous screen | Yes, for 30 days ("Kept until …") |

## 3. Google AI Scanner

### 3.1 Google's own screens

| Button or gesture | What it does | Where the person lands | Pages kept? |
|---|---|---|---|
| Scan (bottom bar, a folder's Scan, shortcut, tile, widget, Scan another) | `startScan` (`scanner/CompatScanner.kt:208`) opens Google's scanner when it is the chosen engine and Play services can run it; otherwise the ScanAnyTime camera, with a note once | Google's scanner | n/a |
| Capture, crop, rotate, reorder, retake, delete, add from gallery | Google's screen; the app sees none of it | Google's scanner | Google's concern |
| Google's Save / Done | Pages come back (`MainActivity.kt:125`) and wait for the app lock if it is on, then follow "Check pages before saving" (`AppViewModel.kt:352`) | Review, progress, or the previous screen | Yes |
| Google's Back, ✕, or the scanner closing by itself | Any result but OK returns silently (`MainActivity.kt:129`) | The screen Scan was tapped on | Google's pages are gone (problem 11) |
| Scanner cannot start | A message with **Open ScanAnyTime Scanner** | Previous screen | n/a |
| No page came back | "Google AI Scanner did not return any pages" | Previous screen | n/a |

### 3.2 Hand-back, by setting

| Setting | What happens | What shows | Back |
|---|---|---|---|
| Always | The pages are copied into a scanner session of the app (`scanner/ui/CameraScannerScreen.kt:666`) and the review opens on page 1 | "Copying photos…", then the review | Held during the copy (`:660`); in the review it asks "Quit scanning?" |
| If needed | Copied, then checked for blur, glare and darkness (Google's crop counts as the outline). Clean pages are saved at once; otherwise the review opens on the first flagged page | "Copying photos…", then "Checking pages…" (`:1692`) | Held during the copy; during the check it asks "Quit scanning?" |
| Never | Copied into a session on a background thread and handed to the saving work (`AppViewModel.kt:370`) | Nothing until the saving line appears | The person is already on the previous screen |

### 3.3 Review of Google pages

The same screen as 2.2, with these differences:

| Button or gesture | Google pages | Why |
|---|---|---|
| Back arrow and system Back | Asks "Quit scanning?" (Discard / Cancel) while every page came from Google; the arrow reads "Back", not "Back to camera" (`scanner/ui/CameraScannerScreen.kt:1717`) | No ScanAnyTime camera was open; landing in one read as a different scanner taking over |
| Crop tab | Starts from Google's crop (the whole returned picture); Auto detect, No crop and Curve still work | Google already cut the page out |
| ⋮ › Add another page, and Retake | Open the ScanAnyTime camera; the new page joins the same scan. After that, Back returns to that camera as in 2.2 | Google's scanner cannot add to, or replace a page of, a scan the app holds (problem 9) |
| Name, Folder | Identical. The folder starts as the Files folder the scan was begun in | |
| Quality and duplicate notices, Undo, Delete, Reorder, filters, sliders | Identical | One code path |
| Save | Identical; the scan mode is always Document | Google's scanner has no ID card, Book or Text mode |

### 3.4 Saving, "Scan saved" sheet, document, Unsaved scans

Identical to 2.3–2.6: the same work, sheet, notices, messages and recovery. A failed copy of the returned pages
(`AppViewModel.kt:370`) says why and keeps the pages that came through under Unsaved scans.

## 4. Differences between the scanners that remain

| Difference | Kept because |
|---|---|
| Capture, live guidance and the first preview are Google's own screens | That is the engine the person chose |
| Modes (ID card, Book, Text, QR) exist only in the ScanAnyTime camera; the named shortcuts open it whatever the engine | Google's scanner has one mode (F641) |
| Add pages (sheet and document), Add another page and Retake (review) use the ScanAnyTime camera | Google's scanner cannot add to or replace pages in an existing scan (F641); see problem 9 |
| Back on the review: camera for ScanAnyTime pages, "Quit scanning?" for Google pages | There is no Google screen to return to with the same pages |
| The outline starts from Google's crop instead of the app's detector | Avoids cropping twice |
| Text mode ends with the text on the clipboard instead of the sheet | Only the ScanAnyTime camera has Text mode |
| Cancelling: the camera asks before discarding pages; Google's scanner decides for itself | Google's screen |
| "Never": the camera still looks for each page's outline before saving; Google pages need none | Google already cut them out |

## 5. Problems found

Fixed on 2026-12-16 (unit and Robolectric tests; device checks still owed):

1. **The name was not visible before saving.** The review said only "Automatic". It now shows the name the saving rule
   gives (`data/DocumentImporter.kt:115`, `:146`; ID documents by type only) and saves the name it showed.
   Tests `ScanNamePreviewTest`, `ScanReviewNamingTest`, `GoogleScanReviewTest`.
2. **No folder choice or Sign after saving.** The sheet has a Folder row (the existing picker) and Sign under More
   options. Tests `ScanSavedSheetTest`, `ShareInThreeTapsTest`.
3. **Google pages, "If needed": the ScanAnyTime camera showed while they were checked.** A progress screen now.
4. **Back on the review of Google pages opened the ScanAnyTime camera.** It now asks before discarding.
5. **Back while Google's pages were being copied dropped the scan without a word.** Back is held for that moment.
6. **Saving from Tools or Settings was silent** until the document opened. The shell moves to Home (`ui/ScanProApp.kt:318`).
7. **The saving line never changed, a failing save was silent for about 90 s, and a full phone was reported only after
   the retries.** Page n of m; "Trying again…"; 10 s and 20 s waits; no retry for a full phone. Test `ImportScanRetryTest`.

Left, with the reason:

8. **Pages of a scan never saved can disappear after a day.** If the app is removed from Recents or crashes with pages
   in the camera or review and Android does not restore the screen, the session is not listed under Unsaved scans
   (`work/KeptScans.kt:84` lists only scans handed to the saving work) and is deleted after 24 hours
   (`work/CacheCleaner.kt:73`). Listing such sessions needs a rule for telling an abandoned session from one a
   restored camera still holds, or the scan could be saved twice. **Owner decision.**
9. **Add another page and Retake on the review of Google pages open the ScanAnyTime camera.** Reopening Google's
   scanner and joining its pages to the open review needs a new hand-back path. **Owner decision** (changes the flow).
10. **Google's scanner opened from the camera's Google button: cancelling it lands on the screen under the camera**, not
    back in the camera (`navigation/ScanProNavHost.kt:384` closes the camera first). No page can be lost: the button is
    hidden once a page is taken.
11. **Cancelling Google's scanner is silent**, also when it closes because of an error of its own; the two cannot be
    told apart from the result.
12. **Google, "Never": nothing shows while the pages are copied** before the saving work starts. Short for a few pages.
13. **The Tools tab has its own message host** (`feature/tools/PdfToolsScreen.kt:187`), so app-wide messages (a failed
    save with Retry) may not show there. Not verified. Problem 6's move to Home means a scan no longer waits on Tools.
14. **Files shows the moving bar without the saving line** (`feature/library/LibraryScreen.kt:502`); that file was out of
    bounds for this change.
15. **The save cannot show the sheet before the text is read**: every page is drawn, read and put into the PDF before
    the document exists (`data/DocumentImporter.kt:374`–`:427`). Reading the text afterwards would bring the sheet
    forward but changes when the automatic name and the searchable PDF are ready. Proposal only.
16. **Handing a scan to the saving work writes two small files on the main thread** (`work/ImportScanWorker.kt:307`).
17. **Move to folder on the document's menu is a text box; the sheet uses the folder picker.** Same result, two dialogs.
18. **A test-order dependence seen once**: `ImportScanEarlyExitTest` read a Hindi message when the `*Locale*` tests ran in
    the same JVM. Not checked on the base commit.
