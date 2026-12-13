# UX plan: the core journey (T83)

Owner goal (ROADMAP §0, pillar 5): **3 taps or fewer from launch to a saved PDF**. Every screen passes TalkBack and 200%
font. 5 first-time users finish scan, edit and share without help.

This plan covers launch → scan → review → save/share → find it again. It was written on 2026-12-04 from the code at
`def2699` and later. Tap counts were traced in code (file:line in §2); none was measured on a phone. Nothing here is
implemented until the coordinator approves the order (§6).

Rules that apply throughout:
- Offline, private, no accounts.
- British English, in all 6 locales.
- Every composable in a slot has a bounded size, and every UI step has a Robolectric layout test that renders the real
  screen at 360 dp, 2× font and in dark mode.
- Every UI step has a PHONE_PASS step for feel, because motion and haptics can't be judged in the cloud.

## 1. Targets

| Journey | Today (defaults, after the first run) | Target |
|---|---|---|
| Launch → camera, **first run** | 8-10 taps: language, 3 welcome pages (or Skip), permission page + 2 system dialogs, home tour 1-3, Scan, a one-time mode explainer | **≤ 3**: language (only when the phone's language isn't one of ours), "Scan your first page", the camera permission |
| Launch → saved PDF, 1 page, good photo | **3**: Scan, shutter, Done. Manual is the default; auto would be 2 | **2**: Scan, Done (auto-capture), or 3 with the shutter |
| Same, a page that needs a look | 4 (+ Save in review) | 4, with the problem shown on the page (no change in count) |
| 3-page scan | 5 manual / 2 auto | 2 auto / 5 manual |
| Share right after the scan | +2 (Share as PDF, then the app) | +2, with Share as the first and largest action |
| Share later from the document screen | 5+ (share icon, sheet, PDF row, options sheet, Share, app) | **3** (share icon, Share, app); the options one tap away, not in the way |
| Share later from Files | 4 (card ⋮, Share PDF, app) | 4 (unchanged; already short) |
| Find it again | Search on Home and Files covers the OCR text (FTS) | Unchanged, plus a one-line "found in the text" snippet where missing |

## 2. Today's journey (traced in code)

**First run** (`MainActivity.kt:135`, `ui/ScanProApp.kt:152-165, 319-374`, `ui/WelcomeScreen.kt:107-385`, `ui/HomeTour.kt`,
`scanner/CameraScannerScreen.kt:374-400`):
1. The launch animation (about 1.65 s, a tap skips it) plays on a plain launcher start, never on shares, shortcuts or
   Recents.
2. Language picker → Continue.
3. Welcome: 3 pages (Next, Next, Get started) or Skip.
4. Permission page (Camera, Notifications on Android 13+, storage on Android 10 and lower) → Allow → 2 system dialogs.
   (Play builds have no "All files access" step: `scanpro.allFilesAccess=false`.)
5. Home tour dialog, 3 pages, 450 ms after Home appears.
6. Scan.
7. A one-time Document-mode explainer ("Try now" / Skip) on the first camera open.

**Scan** (`CameraScannerScreen.kt:306-322, 2309-2392`, `scanner/FastSave.kt`, `scanner/ScanReviewScreen.kt`):
- **Manual capture is the default** (`DetectMode.MANUAL`, "auto-capture surprised people"). The Auto/Manual pill sits
  beside the shutter until the first page exists.
- After the first page, the green "✓ N" counter is the Done button.
- Review appears only when a page needs a look (`ReviewMode.WHEN_NEEDED`).
- After Done: the camera closes, the save runs in WorkManager, the document opens, and the **"Scan saved" sheet** shows
  (Share as PDF, Copy text, Add pages, More, Scan another, Done). The sheet has no success haptic and no animation, only a
  static tick.

**After the first scans:** the rating sheet appears after the first and the second "Scan saved" sheet. The "open PDFs
with ScanPro" sheet appears on Home after the first scan. Three asks in the first minute of use.

**Reach:**
- The camera's controls are at the bottom.
- Review: Save is at the bottom; Retake, Delete and Undo are in the top bar.
- The document screen's Share and ⋮ are in the top bar.
- Files' search, sort and ⋮ are in the top bar.

**Motion and haptics:**
- 20 haptic calls (shutter, auto-capture, lock-on, bottom-bar Scan, filters, the tool-result tick).
- Navigation: fade between tabs, fade + scale into the camera, slide for pushed screens.
- No shared-element transitions.
- A capture already flies its thumbnail into the counter.

**Components:**
- Material Button / TextButton / AlertDialog in most places.
- Design-system pieces (GradientButton, IllustratedDialog, ConfirmDialog, TextInputDialog), plus a dark camera set
  (AccentButton, DarkTextButton) used in 3 editors.
- 22 raw `Dialog`s and 16 `ModalBottomSheet`s, with no shared sheet header or spacing.

**Empty states:**
- Files with no documents has Scan / Photos / PDF buttons.
- Files with a filter that matches nothing, Tools search with no hits, and Trash show text only, with no way out.

## 3. Friction points, ranked by effect on a first-time user

1. **Ten taps and four interruptions before the first photo.** Language, 3 welcome pages, permissions, a tour and an
   explainer all come before the user has seen the app do anything. The best scanners open the camera on the first
   launch and teach in context.
2. **Manual capture by default.** The fastest path (auto-capture) is hidden behind a pill the user must find. Today's
   reason ("it surprised people") is answered by a visible "Auto" state, the steady-ring countdown that already exists,
   and T73's steadiness fix (no capture on a drifting page).
3. **Three asks right after the first success.** The "Scan saved" sheet, the rating sheet and the default-viewer sheet
   arrive one after another, just as the user wants to share or look at the result.
4. **Sharing later takes 5+ taps** from the document screen, because the options sheet always comes before Share.
5. **No sense of success.** Saving ends with a static tick: no haptic, no motion from the page to its place in Files.
6. **Top-heavy actions.** Review's Retake/Delete and the document screen's Share are at the top of a 6-inch screen.
7. **Dead-end empty states** (a filtered Files list, Tools search, Trash).
8. **Mixed components.** Sheets and dialogs differ in header, padding and button order across screens.

## 4. Patterns from the leading scanners (described, not copied)

From their public store listings and help pages. No names, artwork or text go into the app.
- **Camera first.** First launch goes almost straight to the camera; permissions are asked when the camera opens, with
  one line of why.
- **Auto-capture on, shown clearly.** A visible auto/manual state on the shutter area, a progress cue while the page is
  held, and a tap on the shutter always wins.
- **Batch by default.** Pages pile up in a counter; "Done" is one tap; review only when something needs fixing.
- **The result screen is the share screen.** After saving, the next action (share, save to device, copy text) is the
  largest thing on screen, with the file's name editable in place.
- **Teach in context, once.** A one-line hint at the moment a feature is useful (e.g. "Hold still: capturing
  automatically") instead of tours.
- **Clear success feedback.** A short haptic and a motion from the captured page to its saved place.
- **One-handed.** Primary and destructive actions in the bottom third; the top bar for navigation only.

## 5. Proposed steps (each small, testable, and with its own F number)

Each step lists its files, tests and phone check. Steps touching a file another task holds wait for the coordinator.

| Step | Change | Taps saved | Files (owner check) | Tests | PHONE_PASS |
|---|---|---|---|---|---|
| **U1 First run: camera first** | Skip the language picker when the phone's language is one of the 6 (keep it in Settings). Replace the 3-page welcome + permission page with **one** screen: the value in one picture and one line, and "Scan your first page" (Skip to Home below). The camera permission is asked in the camera (the existing PermissionPanel), notifications after the first successful save. Drop the Home tour (its 3 tips become in-context hints in U2 and U5). Drop the Document-mode explainer (the mode tab's own hint covers it). | First run: 8-10 → **2-3** | `ui/ScanProApp.kt`, `ui/WelcomeScreen.kt`, `ui/HomeTour.kt`, `ui/LanguagePicker.kt`; one line in `CameraScannerScreen.kt` (the explainer flag; T71 owns the capture path) | Robolectric: first run → camera in ≤ 3 clicks; supported locale skips the picker; unsupported shows it; layout at 360 dp / 2× / dark | Fresh install: time and taps to the first photo; ≤ 20 s to the first saved PDF |
| **U2 Auto-capture by default, visibly** | New installs start in Auto; existing users keep their saved choice. The pill becomes a clear "Auto" / "Manual" toggle on the shutter row; the first time a page locks on, a one-line hint "Hold still: capturing automatically · tap the shutter any time". | Saved PDF: 3 → **2** | `CameraScannerScreen.kt` (pill and default line only; T71/T73 hold the capture and stability code: ask first) | Default is Auto only without a saved pref; hint shown once; layout at 360 dp / 2× | Ten pages on a desk: no surprise captures (T73's steadiness), the hint is understood |
| **U3 One ask at a time** | A prompt budget: at most one non-essential sheet per session, never in the same minute as "Scan saved". Rating ask after the 3rd successful scan and at least a day after install; the default-viewer ask on a later visit to Files. | −2 interruptions after the first scan | `ui/ScanProApp.kt`, `data/FeedbackSchedule.kt`, `data/FilesAccessPrompts.kt` | Scheduling unit tests (scan count, day, session) | First three scans: count the sheets |
| **U4 Success and share** | "Scan saved": a short success haptic and a tick that draws in; **Share as PDF** as the full-width first action; Copy text and Save to device beside it; the name stays editable in place. Respect "Remove animations". | Feel; share stays +2 | `feature/document/ScanSavedSheet.kt` | Layout at 360 dp / 2× / dark; haptic called once; no animation with animations off | Haptic strength and timing on the OnePlus |
| **U5 Share in 3 taps** | Document screen: the share icon opens a short sheet whose first row is "Share PDF" (shares at once with the last-used options), with "Options…" (pages, quality, size) below it. | 5+ → **3** | `feature/document/DocumentScreen.kt`, `feature/document/SharePdfSheet.kt` | Behaviour test: share icon → Share PDF → share intent in 2 clicks; layout tests | Share to a messaging app from a saved document |
| **U6 Thumb reach** | Review: Retake and Delete move from the top bar to the bottom row beside Save (Undo stays at the top). Document screen: a bottom action bar (Share, Edit, Add pages, More) replaces the top-bar Share. | Reach | `scanner/ScanReviewScreen.kt` (T52 area: ask), `DocumentScreen.kt` | Layout at 360 dp / 2× / dark; TalkBack order | One-handed use on a 6.7-inch phone |
| **U7 Motion language** | Tokens in the design system: 150 ms (small), 250 ms (screen parts), 350 ms (screens), one emphasised easing. A shared-element transition from a Files card to its document screen. Every new motion honours "Remove animations". | Feel | `core/designsystem/Motion.kt` (new), `navigation/ScanProNavHost.kt`, Files card and document header | Durations come from the tokens; animations off → no transition | Smoothness on a release build (gfxinfo) |
| **U8 Empty states with a way out** | Files with a filter that matches nothing: "Clear filters". Tools search with no hits: "Show all tools". Trash: stays text-only (nothing to do there). | — | `feature/library/LibraryScreen.kt`, `feature/tools/ToolsLanding.kt` | Each button clears the state | — |
| **U9 One sheet and dialog style** | A shared sheet header (title, optional subtitle, close) and dialog button order (dismiss left, confirm right) in the design system; migrate the core-journey sheets first (Scan saved, Share, Export), others later. | Consistency | `core/designsystem/Components.kt` and the sheets above | Screenshot renders at 360 dp / 2× / dark | — |

## 6. Proposed order

1. **U1** first run, then **U2** auto-capture: the biggest effect on the first minute and on the 3-tap target. U2 needs
   the coordinator's nod because T71 and T73 work in `CameraScannerScreen.kt`.
2. **U4** success and share, then **U5** share in 3 taps.
3. **U3** prompt budget.
4. **U8** empty states.
5. **U6** reach, **U7** motion, then **U9** consistency. These are larger and touch screens other tasks are editing, so
   they go one at a time after asking.

Each step:
- reserves its F number first;
- ships with tests and screenshot renders at 360 dp, 2× font and dark mode;
- passes the gates (compile, full unit tests, lint);
- adds a PHONE_PASS step;
- is sent to the coordinator before the next one starts.

## 7. How success is measured

- **Tap counts:** a Robolectric journey test per row of §1 counts the clicks from launch to the result and fails if a
  later change adds one.
- **Accessibility:** every new or changed screen is rendered at 200% font and checked with TalkBack in PHONE_PASS (T79's
  suite when it lands).
- **First-time users:** the closed test's 5-user task check (scan a letter, crop it, share it as PDF) from ROADMAP §0,
  timed and noted in PHONE_PASS.

## 8. Not in this plan

- Detection, filters and enhance quality (T70-T74).
- Tools screens beyond their empty state.
- Any new feature.
- Anything that needs the network or an account.
