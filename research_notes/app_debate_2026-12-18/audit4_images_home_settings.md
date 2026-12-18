# Audit 4: image tools, Home, document actions, Settings, onboarding, widget, search (Sonnet, read-only, 2026-12-18)
Paths under app/src/main/java/com/example/scanpro/. Image tools already show live previews with size estimates (P1 mostly met).

- H1 (M; P3,P9) Segmented buttons draw the Material tick app-wide: feature/tools/ToolPage.kt:257-266 SegmentedChoice and feature/settings/SettingsComponents.kt:380-395 SettingsSegmentedChoice (~30 call sites). Fix: one shared ChoiceCards/pill component, fill only, 2-line label + caption, vertical cards at 4+ options or fontScale > 1.15.
- H2 (M; P2) Settings choice dialogs are radio lists with a lonely Cancel (SettingsComponents.kt:316-353; used SettingsScanningPage.kt:66,99,110, SettingsPrivacyPage.kt:68, SettingsNotificationsPage.kt:210-226). Fix: option cards with title + example (e.g. "About 1.2 MB per page"), tap selects and closes, close X.
- H3 (M; P5) No undo/redo in ImageCropEditor.kt:164 and AddImagePage.kt:262 (EditorUndo.None). Fix: snapshot stack behind EditorUndo.
- H4 (M; P1,P2,P6) Enhance image (EnhanceImagePage.kt:111-153): text chips, 260 dp preview, no compare. Fix: look thumbnails, hold to compare, 40 % height preview with pinch, brightness/contrast, Reset.
- H5 (M; P5,P8) Compress/Resize image one at a time (PdfToolsScreen.kt:644-645, IMAGE_INPUT_TOOLS ~1563). Fix: multi-pick, "10 photos, 14 MB → 3 MB", batch save.
- H6 (M; P1,P4,P6) Kept scans (feature/kept/KeptScansScreen.kt:183-201) tiny 50×66 thumbnail, 1-line title, no preview before Save/Discard. Fix: full-screen pager, 2-line title, page strip, Discard confirm with page count.
- H7 (S; P9) Home "wasn't saved" banner in error red (LibraryScreenParts.kt:535-560). Fix: tertiary/amber container, thumbnail, "Review N pages".
- H8 (S; P1,P4) Trash rows 1-line (TrashScreen.kt:326), no preview before Restore/Delete forever. Fix: 2 lines, tap to view, tooltip, dialog shows thumbnail and destination folder.
- H9 (M; P7,P9) Document ⋮ menu plain text (DocumentCards.kt:366-379), no Tags/Duplicate/Save to device/Details. Fix: bottom sheet with thumbnail + full name, grouped icon rows, "30 days to undo".
- H10 (S; P4) No TooltipBox anywhere; 2-line titles DocumentCards.kt:276-283,454-460, FolderTiles.kt:148,199,250. Fix: shared FullNameTooltip on every maxLines title; keep extensions on file rows.
- H11 (S; P4) Rename field single line (core/designsystem/Components.kt:185-225; LibraryScreen.kt:1133). Fix: 2-3 lines, select all, "Saved as: Invoice.pdf".
- H12 (M; P1,P10) Restore/backup without a summary (SettingsBackupPage.kt:62-110). Fix: read header first, "Restore 42 documents (180 MB)", skip duplicates/replace; backup size line.
- H13 (M; P6) Result dialog thumbnail 118×156 dp with tick badge and particles over it (ToolResultDialog.kt:337-370). Fix: larger preview, tap to open, tick beside the title.
- H14 (M; P7) Up to five first-run modals (ui/ScanProApp.kt:233-235, 456, 516, 534, 561) plus daily launch animation. Fix: intro + camera permission only; notifications after first saved scan; files access on first Phone tab; What's new/tour later; launch animation choice (owner earlier chose once per install/update and once per day: keep unless owner says otherwise).
- H15 (S; P9) Drink-water reminders in a scanner (SettingsNotificationsPage.kt:158-165). Fix: remove or move to opt-in Extras (owner decision; it was added at the owner's request earlier, so keep unless asked).
- H16 (M; P5,P9) No tag management (rename/merge/delete). Fix: Manage tags sheet with counts and undo.
- H17 (S; P1) Theme/palette without live preview (SettingsAppearancePage.kt:36-60). Fix: mini Home mock updating live; theme cards.
- H18 (M; P1,P7) SharePdfSheet.kt:96-215 no final-file preview, no Save to device beside Share. Fix: page-stack preview, "Share as: Invoice.pdf (1.2 MB)", join the first-time tips.
- H19 (S; P2) Dead MoveToFolderDialog (LibraryScreenParts.kt:931-973, no callers). Fix: delete; review FolderPickerDialog (LibraryScreen.kt:1194-1215) Cancel.
- H20 (S; P3) Page size segmented with 4+ options (ImagesToPdfDialog.kt:193-198, Page numbers, Crop, Header/footer). Fix: mini page-shaped cards with sizes (uses H1).
- H21 (M; P7) Widgets static only. Fix: Recent scans widget (3 thumbnails), pending-scan indicator.
- H22 (S; P7) Intro explains in text only (IntroPagerScreen.kt, WelcomeScreen.kt, HomeTour.kt). Fix: end with "Scan your first page" try-it.
- H23 (S; P10) Permission explainers lack "Stays on your phone" (PermissionsIntroScreen.kt:92-144, NotificationsAsk.kt); privacy dialog is a text wall (SettingsPrivacyPage.kt:108). Fix: badges, 4 icon rows, label translation if it uses the network.
- H24 (S; P10) Recent searches stored with no off switch (LibraryScreen.kt:857-866, LibraryViewModel.kt:168). Fix: Privacy toggle "Remember searches".
- H25 (S; P1,P10) Output file name not shown or editable before saving (ToolOutputNames.kt). Fix: "Will be saved as photo_compressed.jpg" with tap to edit, in every tool.
Delight: smart Home shelf (This week / Receipts / IDs, Needs attention); page-quality coach; on-device natural-language search; receipt and ID vault with expiry reminders; share cards with size guard and auto-shrink.
