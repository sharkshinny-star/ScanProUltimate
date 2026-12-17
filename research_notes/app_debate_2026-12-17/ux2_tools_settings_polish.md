# UX round 2: tools, settings and visual polish (2026-12-17, read-only, HEAD `0edd5f31`)

Method: Robolectric renders in `app/build/screenshots/` plus targeted code reads. **Nothing was run on a phone; no Gradle.**
Render dates matter: the `settings_*` renders are from 2026-12-17 13:24 (after the polish commit `dd2975f5`); the tools,
organiser, progress card and Edit PDF renders are from **2026-12-16** and predate `dd2975f5` (short names, Translate/QR
tiles, result dialog). Where a render is stale I checked the code and say so. `13e-settings-text200` and
`13f-tools-text200` are stale too: the stacked library figures and the hidden tile descriptions at 150 %+ are already in
code (`SettingsMainPage.kt` `STACKED_STATS_FONT_SCALE`, `ToolsLandingCards.kt:297`), so they are not listed.

Not repeated (already found or in progress): everything in `r1_ux.md`, `r1_tools.md`, `r2_final_report.md` O1-O16,
`app_review_tools.md`, `app_review_settings_motion_ux.md`; Tools tab losing its file lists, the library figures being
centred (uncommitted change in `SettingsMainPage.kt`), result dialog Open/Share/More, Translate and QR tiles,
"Organise pages", the pending Edit PDF merge, Most used, Text mode and water reminder questions. No colour, theme or
launch animation changes (owner rule).

Positions are given in the render's displayed coordinates from the top (renders are 822 x 4000 px for settings, shown at
529 px wide; 1080 px wide for the rest).

## (a) Visual defects: quick wins (24)

| # | Render | Where | What is wrong | Fix |
|---|---|---|---|---|
| D1 | `settings_light_main.png` | "Your library" card, figures row (y≈270-370) | The three figure cards are padded 12 dp from the card edge, the row above 16 dp: the left card starts about 4 dp left of the library icon and the right card ends 4 dp past the chevron. This is the second half of the misalignment the owner saw (centring is in progress; the horizontal offset is not). | `SettingsMainPage.kt:193,203`: `start = 16.dp, end = 16.dp`. |
| D2 | `settings_light_main.png` | Scanning row (y≈485-515) | Summary still ends in "Latin" after the row inside was renamed to "Text recognition script"; "Latin" means nothing to most users. | Summary "Document · Balanced quality"; add the script only when it is not the default. |
| D3 | `settings_light_main.png` | Appearance, Privacy, Shortcuts, Feedback rows (y≈570-1300) | Summaries list the names of the settings inside ("Theme · Colour theme · App language", "App lock · Privacy"), not their state. Two wrap to a second line with one orphan word ("Scan / shortcut", "Give / feedback"), so the rows have different heights. At 200 % (`13e`) "App lan…" is cut. | State in one line: "Light · Indigo · English", "App lock off", "ScanAnyTime opens PDFs", "Version 4.2.0 · Send feedback". Android's settings pattern: supporting text should show the current state, not describe the setting. |
| D4 | `settings_light_main.png` | About row and footer (y≈1345-1550) | Version shown twice (About row and footer); the footer line has wider letter-spacing than every other body line; the footer badge reads "PDF SCANNER", not the app's name. | Keep the version in one place (footer); About row summary "Licences and privacy policy"; footer in `bodySmall` default tracking. The badge text is an owner/brand choice. |
| D5 | `settings_light_scanning.png` | Note under "Text recognition script" (y≈1000-1055) | The note starts at the card edge (16 dp, x≈41) while every row's text starts at 56 dp (x≈98); smaller, greyer type that reads as a stray caption. | `SettingsScanningPage.kt:146`: `start = 56.dp`, or make it the row's own supporting text. |
| D6 | `settings_light_notifications.png`, `settings_light_backup.png` | "Notifications are off" banner (y≈120-180; Backup y≈520-580) | The banner uses the main page's 40 dp tinted tile, so its text starts at x≈113 while the rows below start at x≈98: two text columns on one page, and in Backup inside one card. | On sub-pages draw the banner as its own full-width status card (error container) with a plain 24 dp icon and a trailing "Allow" text button; never inside a row group. |
| D7 | `settings_light_notifications.png` | Four switches (y≈300-690) | While notifications are blocked the switches render in the normal enabled style; the page says "off" and the controls say "you can change me". | Show them disabled under the banner, or let a tap on a switch start the permission request. |
| D8 | `settings_light_notifications.png` | "System notification settings" (y≈775-840) | Leaves the app but has no trailing icon; every navigating row on the main page has a chevron. | Trailing open-in-new icon (`Icons.AutoMirrored.Filled.OpenInNew`). |
| D9 | `settings_light_backup.png` | Whole page | First three cards have no heading, the last has "Advanced"; Restore (history arrow, y≈230) and Recover (restore arrow, y≈835) icons look nearly the same; "Automatic backup" puts its state in a sentence ("Off. Saves an encrypted copy…"). | Headings "Back up and restore", "Automatic", "Reminder"; Recover gets a search/find icon; Automatic backup as a row with "Off" / "Weekly to Documents/Backups" as its state and the explanation on its page. |
| D10 | `settings_light_backup.png` | Restore row (y≈205-270) | ".scanpro backup file" (file extension in UI text) and an orphan "file" on line 2. | "Bring back documents from a ScanAnyTime backup". |
| D11 | `settings_light_appearance.png` | Theme and Colour theme (y≈120-420) | The headings sit on the 56 dp text column but the segmented control and swatches start at the card edge (x≈41); "Tips on Home" shares a card with App language. | Drop the leading icon on those two headings so heading and control share the 16 dp edge, or indent the controls to 56 dp; move "Tips on Home" to its own "Home" group. |
| D12 | `tools-landing-tall-light.png` (stale; checked in `ToolCatalogue.kt`) | "Show all (7)" and "Show all (8)" (y≈1083, 1538) | Organise folds 1 tile (Crop pages) and Edit and sign folds 2 (Page numbers/Header, Redact). A tap to reveal one tool; Redact, a headline tool, is hidden. | Fold only when 3 or more tiles would be hidden; with Most used gone (O12) show every group whole. |
| D13 | `tools-landing-tall-light.png` | Optimise group (y≈1600-1960); Convert now 5 tiles in code | Four tiles in a 3-column grid leave "Change colours" alone on a second row with two empty cells; Convert now ends 3 + 2. Unbalanced panels read as unfinished. | Group sizes in multiples of three (owner order): e.g. Change colours to Edit and sign, Straighten pages to Organise; or a 4-column grid at ≥ 400 dp. |
| D14 | `tools-landing-tall-light.png`, `tools-landing-tall-hi-light.png` | Tile labels throughout | The "PDF" suffix ("Merge PDF", "Sign PDF", "Annotate PDF", "Watermark PDF", "Edit PDF text") wraps half the labels to two lines on a tab already titled "PDF tools" with "PDF" selected; rows in one card get different heights. | Short labels on tiles (Merge, Split, Sign, Annotate, Watermark, Edit text); keep "PDF" in search keywords and in each tool's title bar; reserve two label lines so rows align. |
| D15 | `tools-landing-tall-light.png` | Icons | One icon for two tools: `PictureAsPdf` for Convert to PDF and PDF to images (y≈2090, both coral), `EditNote` for Edit PDF text and Fill scanned form, `AddPhotoAlternate` for Add scan to PDF and Add image or stamp, `Article` for Office to PDF and PDF to text (`ToolCatalogue.kt:206-260`). | Distinct glyphs: `Image` for PDF to images, `DocumentScanner` for Add scan, `Approval`/stamp for Add image or stamp, `TextSnippet` for PDF to text. |
| D16 | `tools-landing-tall-light.png`, `13f` | Screen title | One string `tools_screen_title` = "PDF tools" stays when the "Images" segment is selected; the nav tab says "Tools". | Title "Tools". |
| D17 | `tools-landing-tall-hi-light.png` | Chips and group headings (y≈260, 1160, 2000) | Hindi uses "बदलें" for Convert and inside "बदलें और साइन करें" (Edit and sign) and "रंग बदलें"; Telugu (మార్చండి) and Malayalam (മാറ്റുക) collide the same way (checked in `values-hi/te/ml`). Two groups read as the same verb. Tamil and Kannada are fine. | Edit = "संपादित करें" (hi), "సవరించండి" (te), "തിരുത്തുക" (ml); Convert unchanged. Translations are my suggestion: a native check is needed. |
| D18 | `progress_card_phone-light.png` (stale but code unchanged) | Card text (y≈790-1000) | One card says the same thing four times: "18%", "Merging 11 PDFs…", "Merging file 2 of 11…", "2 / 11". | Percentage plus one line "File 2 of 11"; drop the counter line (`ProcessingOverlay.kt:240`). |
| D19 | `20-organiser-light.png` | Page grid | Two columns on a 360 dp phone (`PageGrid.kt:75`, `Adaptive(150.dp)`): four pages per screen; under each thumbnail a ≈ 30 dp band holds only the number and ⋮. | `Adaptive(104.dp)` (three columns), page number as a small badge on the thumbnail's corner, band removed. |
| D20 | `20-organiser-light.png` | "Save (7)" (top right) | The count is unexplained (pages kept? changes?). | "Save" with a subtitle under the title "7 of 8 pages kept". |
| D21 | `edit-pdf-01-main-light.png` (stale) | Top bar | "Quarterly Report.…": the extension is cut into a double ellipsis, and a 56 dp PDF icon tile beside the title takes the width the name needs. | Show the name without ".pdf"; drop the icon tile. |
| D22 | `edit-pdf-01-main-light.png` | Formatting sheet (y≈2060-2340) | Two colour buttons in one sheet ("A" with red bar, palette icon) plus "Colour" in the floating toolbar; B/I/U/S buttons are outlined boxes, the alignment buttons are bare except the selected one. | One colour entry; alignment as a connected segmented button matching B/I/U/S. |
| D23 | `edit-pdf-01-main-light.png` | Sheet tabs (y≈1805) | Word's ribbon names "Home · Insert · Layout · Review"; "Home" is also the app's first tab. | "Text · Insert · Page · Changes". |
| D24 | none (code, `ToolResultDialog.kt:609-611`) | Result dialog buttons | After the Open/Share change, "Done" is still the full-width filled button at the bottom: the strongest button is the one that does nothing. | Open filled, Share tonal, Done as a text button (or close icon). |

## (b) Ranked proposals

| Rank | Screen | What a user feels today | Evidence | Change | Market example | Impact | Effort | Risk | Owner? |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Every tool's start | "I tapped Redact and got three pop-ups before seeing my file." A chooser tile opens a dialog (`ToolFlowParts.kt:233`), then a first-use intro dialog (`ToolIntroDialog.kt`), then the system picker, then the options page. | Code paths above; chooser tiles: Redact, Fill, PDF to images, Page numbers/Header, Change colours, File info, Image size (`ToolCatalogue.kt:170-190`). | One full-screen tool page per tool: one-line description in the header (replaces the intro dialog), mode toggle for paired tools (Redact: Text / Areas), file step (the recent-files work slots in here), options inline, one sticky action button naming the job ("Merge 3 files"). | iLovePDF and Smallpdf web: one page per tool with file, options and a single action (general knowledge, not re-fetched). | H | M-L | Medium: touches every tool entry; do it tool by tool behind the same scaffold | Yes |
| 2 | Tools landing | Long scroll of coloured squares, labels wrapping, a "Show all" for one tile, look-alike icons; hard to scan. | D12-D16; `tools-landing-tall-light.png` | One pass: no folding, short labels, two-line label slot, distinct icons, balanced groups, title "Tools"; replace the static Most used row with a personal "Recent tools" row (last 3 used + pins, already tracked in `ToolsLanding.kt:172`), hidden until a tool has been used. | Adobe Acrobat lists its tools as one "More tools" list with plain verbs (Adobe help, organise pages path); Smallpdf lists short verbs (App Store listing). | H | S-M | Low | Yes (Most used) |
| 3 | Organise pages | Fiddly: 4 pages a screen, one ⋮ menu per page, no way to turn or delete five pages at once. | `20-organiser-light.png`; `PageGrid.kt:75`; per-page actions `PageOrganizer.kt:538` | Three columns, tap to select (long-press drag stays), a bottom bar on selection: Rotate, Delete, Extract, Duplicate, Move to start/end; "Select all" in the bar. | Adobe Acrobat Android: tap one or more pages, then rotate or delete applies to all of them (Adobe help). Xodo and PDFelement work the same way (general knowledge). | H | M | Medium: drag and select gestures must not clash | No |
| 4 | Tool result | "Did it work, and where is it?" The main button is Done; the location is not shown. | D24; `ToolResultDialog.kt:316-611` | Open filled, Share tonal, Done as text; one line "Saved in Your results" with a tap to show it; keep the existing "Continue with" row (`NextToolsRow`) right under the actions. | iLovePDF's result page offers next tools ("Continue to…") (general knowledge). | M-H | S | Low | No |
| 5 | Settings main page | Summaries read like a table of contents; two rows wrap; version twice; the figures sit off the grid. | D1-D4 | State-based one-line summaries, single version line, aligned library card. | Android Developers settings pattern: supporting text shows the current state. | M | S | Low | No |
| 6 | Settings sub-pages | Pages look assembled from different kits: two text columns, a caption at the edge, banners inside cards, unlabelled cards. | D5-D11 | One row anatomy for sub-pages: 24 dp icon, text at 56 dp, notes on the text column, status banners as separate cards with an action, a heading on every card. Add a Robolectric test asserting the text column x across all settings pages (CLAUDE.md layout-test rule). | Android settings pattern (same source). | M | S | Low | No |
| 7 | Tool progress | Locked out: the progress card covers the app with only Cancel, even for a 50-page text recognition. | `ProcessingOverlay.kt:200-264` (Cancel only); D18 | "Keep using the app" button: the job shrinks to the existing `TaskBanner` (`Components.kt:425`) on the current tab; a finished job shows a snackbar "Merged PDF ready · Open". The "finished tasks" notification already covers the app being left. | Google Drive uploads and Files copy jobs run in the background with a banner (general knowledge). | M | M | Medium: one job at a time must still hold | No |
| 8 | Edit PDF | Busy: a third of the screen is a formatting sheet, colours in three places, Word tab names. | D21-D23; `edit-pdf-01-main-light.png` | Sheet collapsed to one toolbar row (font, size, B I U, colour, align) that expands on demand; floating toolbar Edit / Format / Delete; tab names from D23. Fits the pending "Edit PDF" merge as top tabs Text / Draw / Image. | Acrobat's mobile edit uses a compact bottom toolbar (general knowledge). | M | M | Medium (editor is large) | Yes (with the merge) |
| 9 | Indian languages | Hindi, Telugu, Malayalam users see "Convert" and "Edit" as the same verb; long labels wrap to two lines more often. | D17; `tools-landing-tall-hi-light.png` | Fix the three verbs; a native-speaker pass over the 40 tool names; render the Tools tab in all five Indian languages in the layout test. | None found. | M | S | Low | Native check |
| 10 | Spacing system | Misalignments keep reappearing (12, 14, 10 dp paddings in one card). | `SettingsMainPage.kt:193-237` mixes 12/14/10/4 dp | Spacing tokens (4/8/12/16/24) and a shared `Inset.content = 16.dp`, `Inset.text = 56.dp`; use them in Settings and Tools first. | Material 3 layout grid (general knowledge). | M | S-M | Low | No |
| 11 | Motion | Tiles open tools with the generic push; no link between the tile and the page. | `ScanProNavHost.kt:526-554` | Container transform from tile icon into the tool page header, 300 ms, gated by the existing motion setting. | Material container transform (general knowledge). | L | M | Low | No |
| 12 | Empty and error states in tools | Not reviewed in renders (no render of a failed tool run). | `ToolFailureText.kt` exists | Render each failure and empty state once and check cause plus next step (r1_ux item 7 covers strings; this is the layout). | | L-M | S | Low | No |

Not covered: Settings dark renders were not opened (only the Tools dark empty state, `u8_tools_show_all_dark_2x.png`, which is fine apart from an 8 dp gap missing between heading and hint at y≈1160-1210); touch targets were checked in code for tool tiles and settings rows (≥ 48 dp), not on a device.

## Sketches for the top 3

**1. Tool page (example: Redact)**
```
←  Redact                                   
   Hide text or areas for good before sharing
   [ Text | Areas ]                          <- was the chooser dialog
   File
   (●) Lease agreement.pdf · 4 pages · today
   ( ) Bank statement.pdf · 2 pages · Mon
   Browse phone…
   Options (Text mode)
   Words to hide  [ ____________ ]  + Add
   [x] Match whole words
 ───────────────────────────────────────────
   [        Redact 1 file        ]           <- sticky, disabled until a file is chosen
```

**2. Tools landing**
```
Tools                              [PDF | Images]
[ Search tools ]
Recent: (Compress) (Sign) (Merge)              <- only after first use
Organise
 Merge   Split   Organise
 Crop    Add scan  Remove blank
Edit and sign
 Edit text  Sign  Annotate
 Fill form  Redact  Watermark
 ...every group whole, rows of three, two-line label slot
Advanced ▸
```

**3. Organise pages with selection**
```
←  Organise pages            ↶   Save
   7 of 8 pages kept
 [1]  [2]  [3]
 [4✓] [5✓] [6]
 [7]  [8]
 ───────────────────────────────────────────
 2 selected   ⟳ Rotate  🗑 Delete  ⇪ Extract  ⋯
```

## Sources (read 2026-12-17)

- Android Developers, Settings pattern: supporting text should show the state of a setting. https://developer.android.com/design/ui/mobile/guides/patterns/settings
- Adobe Acrobat mobile help, rotate pages and delete pages (More tools > Organize pages, tap one or more pages, rotate/delete apply to all; paid). https://helpx.adobe.com/acrobat/mobile/organize-pdfs/rotate-pages.html , https://helpx.adobe.com/acrobat/mobile/organize-pdfs/delete-pages.html
- Smallpdf App Store listing (tool set: compress, convert, edit, sign, scan, OCR). https://apps.apple.com/app/id1485259500
- Not found: TapScanner's tools layout (Play and App Store snippets only describe features); iLovePDF app result screen (only web blog posts). Claims marked "general knowledge" were not re-fetched.
