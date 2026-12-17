# ScanAnyTime: Settings, motion and UX review (2026-12-17, read-only, code and renders only)

Not measured on a device: frame times, TalkBack and 200 % text on hardware are judged from code and Robolectric renders.

## 1. Settings
Problems
- SettingsViewModel.kt:181-182,187 start values differ from the store: notifyTrash starts false (store default true, SettingsStore.kt:338), notifyWater starts true (store false, :346). Switches flash the wrong state on open. SettingsNotificationsPage.kt:42 also defaults water = true; the notifications render shows it on.
- "Drink water reminders" + 3 timing rows (NotificationsPage.kt:~130, 170-200) in a document scanner: off-topic, a whole sub-group, adds a recurring notification. Adobe, Genius, Drive have none.
- Notifications page opens with "Notifications are off" yet five switches show on; summary on main page (SettingsMainPage.kt:67-68) is a fixed list, not the real state.
- "Text recognition language: Latin" (SettingsScanningPage.kt:~125, Models.kt:118) is a script list (Latin, Devanagari, Chinese, Japanese, Korean). The app ships Tamil, Telugu, Kannada, Malayalam and Hindi UI, but no Dravidian OCR. Users cannot tell why.
- Scanning page mixes four jobs: engine, camera defaults, saving, naming. Name pattern sits under "Advanced" alone (:~140); Review mode explanation is a long dialog text.
- Duplicates: Library card figures (Documents, Storage, Recycle bin) plus Recycle bin row on the same page (SettingsMainPage.kt:169-190, 71); Backup reminder (Notifications) and Automatic backups (Backup page); "Turn off automatic backups" row doubles as status (ScheduledBackupSection.kt:100).
- Missing against market: OCR on/off (Adobe "Run text recognition on saved PDF"), save originals to Gallery (Adobe), page size A4/Letter default, default save folder, clear cache. Auto-capture and review-after-capture exist but only as "Check pages before saving".
- Honoured: scan mode, filter, review mode, enhance, name pattern, auto title, OCR script, PDF quality, trash retention, hydration, notify toggles all have consumers (grep). No dead setting found.
Proposed structure: Scanning (Camera / Saving / Naming), Text recognition (OCR on/off, language), Appearance, Notifications (4 switches), Privacy and security, Backup and storage (backup, auto backup, recycle bin, clear cache, library figures), Help and about.

## 2. Animations
| Animation | Purpose | Duration | Easing | Reduced motion | Blocks user | Verdict |
|---|---|---|---|---|---|---|
| Launch (LaunchIntro.kt:85-90) | brand | 1.65 s | per-key | skipped (MainActivity.kt:195,464) | taps absorbed, tap skips (:189) | keep (owner) |
| Home scenes (HeaderScenes.kt:192-290) | delight | 2.4-11 s, max 5/visit | custom | motion + Battery Saver gated | no | good; 30 fps rest |
| Screen push (ScanProNavHost.kt:526-554) | navigation | 350 ms | emphasised decel | None when off | no | decelerate used for exits too |
| Tab fade / camera | continuity | 150 ms | linear-out-slow-in | gated | no | good |
| ID guide morph (CameraOverlays.kt:254-265) | shape change | spring | spring | snap when off | no | good |
| Theme crossfade (ThemeTransition.kt:55) | smooth switch | 350 ms | FastOutSlowIn | not gated | no | records a layer every frame |
| Bottom pill (ScanProBottomBar.kt:184) | selection | spring | spring | n/a | no | animates width: layout pass |
| Loaders, intro art, hints | feedback | loops | - | gated (rememberMotionEnabled) | no | good |
Tokens 150/250/350 ms (Motion.kt) sit inside Material 3 ranges (short 50-200, medium 250-400, long 450-600; Material 3 motion docs, read 2026-12-17, page text not retrievable; values from memory). Exits should use emphasised accelerate (0.3, 0, 0.8, 0.15), not decelerate. Android: "Remove animations" sets animator scale 0, which the app reads (Brand.kt:316).

## 3. UI/UX problems not in F637
- Camera button covers Recent card titles on Home (02-home-light.png); bar content needs more bottom padding.
- Passport guide ratio 0.704 vs card 0.63 (CameraOverlays.kt:200-203): barely different; an open passport is a two-page spread. Owner decision.
- Nine first-run screens (language, permissions, welcome, 3 intros, 3 tour); no single Skip all verified.
- Header scenes unrelated to documents; a zombie scene (11 s) is brand risk.
- Home shows a red unsaved banner above the hero; two competing top cards.

## 4. Ranked changes
1. Fix ViewModel start values to store defaults. SettingsViewModel.kt:181-187. S, low, no.
2. Remove or move Drink water reminders (default off, hidden). Notifications page. S, low, yes.
3. Rename OCR row "Text recognition script" with a hint that Tamil etc. are not supported. S, low, no.
4. Add OCR on/off and Save originals to Gallery. Scanning page. M, medium, yes.
5. Merge Backup reminder into Backup page. M, low, no.
6. Passport guide: open-book spread or remove; sample outline. M, medium, yes.
7. Gate ThemeTransition by motion and record layer only while fading. S, low, no (device check).
8. Exits use accelerate curve. S, low, no.
9. Skip all on first-run intros. S, low, yes.
10. Home bottom padding above camera button. S, low, no.

Sources: Adobe Scan Android settings, adobe.com/devnet-docs/adobescan/android/en/settings.html (read 2026-12-17); Android reduced-motion write-ups, dev.to Eevis Panula and Inclusive Android Apps #8 (2026-12-17). Genius Scan, CamScanner, Apple Notes settings: not retrievable.
