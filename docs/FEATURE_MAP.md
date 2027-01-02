# Feature map: read only what your task needs

Last updated: 2026-12-06, by the coordinator session (file names listed from the tree that day).
Purpose: **save tokens and avoid collateral damage.** For a change to one feature, this tells you which few files to
open, which tests to run, and what you must not touch. Do not read other features' code "to understand the app".

Paths are under `app/src/main/java/com/example/scanpro/` unless they start with `res/`, `docs/` or `scripts/`.
Tests mirror the same path under `app/src/test/java/com/example/scanpro/`.

## How to use it

1. Find your feature in the table. Open **only** its "Screen" and "Logic" files, and only the parts `grep` points to.
2. Need something from below (engine, data)? Open that one file, not the folder.
3. Change it. Run the feature's tests while working (`--tests "com.example.scanpro.<package>.*"`).
4. Check "Shared with" for the feature: those are the only other places your change can reach. Run their tests too.
5. Full unit suite and lint once before pushing.

Still lost after two `grep`s? Read the feature's row again, then ask; do not start reading whole folders.

## The map

| Feature | Screen (UI) | Logic and engine | Strings | Shared with (your change can reach these) |
|---|---|---|---|---|
| **Scanner camera** | `scanner/ui/CameraScannerScreen.kt` (2,507 lines: `grep` for the control, never read it whole), `CameraScannerParts`, `BookSplitOverlay` | `scanner/CameraSetup`, `CaptureSizes`, `AutoCaptureGate`, `CaptureAssist`, `GuidanceHold`, `HardwareShutter`, `FastSave` | `strings_scanner.xml` | Page finding; scan review; Settings › Scanning |
| **Page finding** | none | `scanner/DocumentEdgeDetector`, `LineQuadFinder`, `GutterFinder`, `PageLikeness`, `PageQuality`, `CropConfidence`, `OutlineTracker`, `DocumentSegmenter` (AI finder, off) | none | Camera, review, Book mode. **Benchmark gates apply** (`scripts/scan-bench`) |
| **Scan review and crop** | `scanner/ui/ScanReviewScreen`, `ScanReviewParts` | `scanner/ReviewAdjustments`, `CornerClamp`, `QuadGeometry`, `OpenCvScanProcessor` | `strings_scanner.xml` | Filters; document saving |
| **Filters and image quality** | `feature/document/AdjustmentsDialog` | `imaging/AutoEnhance`, `MatFilters`, `ImageProcessor`, `PaperColors` | `strings_edits.xml` | Review, document pages, image tools. **EnhanceBench applies** |
| **Document (one scan)** | `feature/document/DocumentScreen` (1,668 lines), `DocumentScreenParts`, its dialogs and sheets | `feature/document/DocumentViewModel`, `DocumentEdit`, `DocumentEditor`; `data/PageEditor`, `PageOrganiser`, `EditHistory` | `strings_document.xml` | Library, export, OCR |
| **Home / library / files** | `feature/library/LibraryScreen`, `LibraryScreenParts`, `DocumentCards`, `LibraryFilters`, `HomeTips` | `feature/library/LibraryViewModel`; `data/DocumentRepository`, `DocumentLibrary`, `DocumentCatalog` | `strings_library.xml` | Document, trash, search |
| **Export and share** | `feature/document/SharePdfSheet` | `imaging/PdfExporter`, `InvisiblePdfTextLayer`, `PdfTextGeometry`, `PdfShare`, `SpecialExporters`; `data/DocumentExporter` | `strings_document.xml` | OCR, saving rules (`docs/SAVING_BEHAVIOUR_PLAN.md`) |
| **Text recognition (OCR)** | `feature/document/EditTextDialog` | `imaging/OcrEngine`, `PdfOcrEngine`; `ocr/` | `strings_document.xml` | Searchable PDF, search, Make searchable tool |
| **Tools page (tiles, tabs, search)** | `feature/tools/ToolsLanding`, `ToolCatalogue` | `feature/tools/PdfToolsViewModel` (1,358 lines), `PdfToolsState`, `ToolChoices` | `strings_tools*.xml` | Every tool's entry. Keep tool ids stable |
| **A tool's shared flow** (pick file, progress, result) | `feature/tools/ToolPage`, `ToolFlowParts`, `ToolFileRows`, `ProcessingOverlay`, `ToolResultDialog`, `PdfToolDialogs` | `PdfToolsViewModel`; `data/ToolResultsStore` | `strings_tools.xml` | **All tools.** A change here is a change to 40 tools: test widely |
| **Edit PDF text** | `feature/tools/edit/EditPdfTextEditor`, `EditPdfPanels`, `PdfTextInsertDialogs` | `feature/tools/edit/EditPdfTextViewModel`; `imaging/PdfTextEditor`, `PdfTextEditTool`, `PdfTextImage` | `strings_tools_edit.xml`, `strings_pdf_text_insert.xml` | `feature/tools/SavingEditor`. Plan: `docs/PENDING_ACTIONS.md` section 1 |
| **Annotate** | `feature/tools/edit/AnnotatePdfEditor` | `AnnotatePdfViewModel`; `imaging/PdfAnnotateTools` | `strings_tools_edit.xml` | `SavingEditor` |
| **Watermark, header/footer, page numbers, add image** | `feature/tools/edit/WatermarkEditor`, `HeaderFooterPage`, `EditToolPages`; `feature/tools/image/AddImagePage` | `imaging/PdfStampTools`, `PdfAddImageTools`, `PdfLayoutTools` | `strings_tools_edit.xml` | |
| **Fill form / fill scanned form** | `feature/tools/edit/FormFillDialog`, `FillScanEditor` | `FillScanViewModel`; `imaging/PdfFormEngine`, `PdfFillScanTools` | `strings_tools_edit.xml` | |
| **Sign PDF** | `feature/tools/sign/SignPdfScreen` | `SignPdfViewModel`; `imaging/SignPdfEngine`; `data/SignatureLibrary` | `strings_sign_pdf.xml` | Document signature placement |
| **Redact, crop pages** | `feature/tools/redact/RedactBoxesEditor`, `CropPdfEditor`, `CropRedactDialogs` | `imaging/PdfCropRedactTools`, `PdfCropPlan`, `SensitiveDataFinder` | `strings_tools_advanced.xml` | **Security-sensitive**: `SECURITY.md` rule 5 first |
| **Organise: merge, split, reorder, bookmarks** | `feature/tools/pages/MergeEditor`, `PageOrganizer`, `PageToolPages`, `BookmarksEditorPage` | `imaging/PdfToolsEngine` (1,491 lines), `PdfSplitPlans`, `InsertPagesEngine`, `PdfBookmarkTools`, `PageRanges` | `strings_tools_pages.xml` | |
| **Compress, convert, PDF/A, compare, file info, clean-up** | `feature/tools/convert/*` | `imaging/CompressPdfEngine`, `PdfToTextEngine`, `DocxExporter`, `XlsxExporter`, `OfficeToHtml`, `HtmlToPdf`, `PdfAExportTools`, `PdfCompareTools`, `PdfMetadataEngine`, `PdfSanitiseTools`, `PdfCleanupTools`, `PdfRepairEngine` | `strings_tools_convert.xml`, `strings_tools_cleanup.xml` | |
| **Protect / unlock** | dialogs in `feature/tools/PdfToolDialogs` | `imaging/PdfSecurity` | `strings_tools.xml`, `strings_reprotect.xml` | **Security-sensitive.** Never log passwords |
| **Image tools** | `feature/tools/image/ImageCropEditor`, `ImageToolDialogs`, `ImagesToPdfEditor`, `StraightenPagesEditor` | `imaging/ImageToolsEngine`, `PdfStraightenTools` | `strings_image_tools.xml` | |
| **PDF viewer** | `feature/viewer/` (one file, 1,135 lines) | `imaging/PdfPreviewSession` | `strings_document.xml` | Tools' previews |
| **QR and barcodes** | `feature/qr/*`; `scanner/ui/QrOverlay`, `QrBatch`, `BarcodeResultSheet` | `scanner/BarcodeFrameAnalyzer`, `ScannedCode`, `LinkSafety`; `data/ScanHistoryStore` | `strings_qr*.xml` | Camera |
| **Settings** | `feature/settings/Settings*Page`, `SettingsScreen`, `SettingsSearch`, `SettingsComponents` | `feature/settings/SettingsViewModel`; **`data/SettingsStore`** | `strings_settings_new.xml` | **Every feature reads settings**: see "Changing a setting" below |
| **Backup and restore** | `feature/settings/SettingsBackupPage`, `ScheduledBackupSection` | `backup/*`; `work/` | `strings_scheduled_backup.xml` | Data. **User data at risk**: tests with the backup fixtures (F421) |
| **App lock, locked folders** | `feature/lock/` | `core/security/`; `data/ScanHistoryProtection` | | **Security-sensitive** |
| **Bin** | `feature/trash/` | `data/DocumentTrash` | `strings_library.xml` | Library, undo |
| **Phone's PDFs list** | `feature/phonepdfs/*` | `PhonePdfSource`; `data/RecentPdfStore` | `strings_files_access.xml` | All files access (off in Play build) |
| **Home tour, first run, hints** | `ui/HomeTour`, `ui/ScanProApp` | `data/FirstRunHints` | `strings_hints.xml`, `strings_intros_new.xml` | Camera (opens once after the tour) |
| **Navigation and app shell** | `navigation/*`, `ui/ScanProApp`, `MainActivity` | | | **Everything.** Change only when the task is navigation |
| **Look and feel** | `core/designsystem/*`, `core/ui/*` | | `themes.xml` | **Every screen.** A change here needs a wide look |
| **New look, switched off** | `app/src/newlook/**` (`CameraFirstHome`, `PaperFan`, `PullDrawer`, `NewLookParts`, `NewLookHomeRoute`) | `PaperTone`; preview: `NewLookPreviewActivity`; switch-on: `switch-on.patch`, `scripts/newlook-switch-on.sh` | `app/src/newlook/res/values*/strings_newlook.xml` | Nothing shipped: debug source set only. Read `docs/NEW_LOOK.md` first |
| **Database and files** | none | `data/DocumentDatabase`, `DocumentStore`, `DocumentImporter`, `LibraryRecovery` | | **Everything that saves.** Schema 6: no change without a tested migration |

## Changing one feature without breaking another

The rule in one line: **change inside your feature's folder; if you must touch something another feature also uses,
treat it as a shared contract and prove the others still work.**

1. **Stay in your row.** Files outside your feature's row are off limits unless the task names them.
2. **Shared files are contracts.** These are used by many features: `data/SettingsStore`, `data/DocumentRepository`,
   `data/DocumentStore`, `data/PageEditor`, `feature/tools/PdfToolsViewModel`, `feature/tools/ToolPage`/`ToolFlowParts`,
   `feature/tools/ToolCatalogue`, `core/ui/*`, `core/designsystem/*`, `navigation/*`, `MainActivity`, `ui/ScanProApp`.
   In them: **add, do not alter.** A new function or parameter with a default value is safe; changing what an
   existing one does or returns is not. If you must alter one, `grep` every caller, list them in your report, and run
   their tests.
3. **Features never import each other** (`feature/a` must not import `feature/b`). Shared pieces move down to
   `core/`, `imaging/` or `data/`. `ArchitectureRulesTest` guards the layers.
4. **New behaviour behind a default that keeps the old behaviour.** A new setting defaults to what the app did before.
5. **Tests are the fence.** Before changing a shared file, check that the *other* features using it have a test that
   would fail if you broke them. If not, add that test first.
6. **Report the blast radius:** every push says which shared files changed and which features' tests were run.

### Changing a setting (the owner's example: Settings must not break scanning)

Settings are stored in `data/SettingsStore` and read by the features that use them. So a Settings change can reach
the scanner in exactly three ways. Check each:

| You changed | Could break | Do |
|---|---|---|
| Only a Settings *page* (layout, wording, order) in `feature/settings/` | Nothing outside Settings | Settings tests + a layout test |
| A setting's **key, type or default** in `data/SettingsStore` | Every reader of that setting, and every existing user's saved value | Do not rename keys or change types. A new default applies only to new installs unless migrated. `grep -rn "<settingName>" app/src/main/java` to list readers; run their tests |
| A **new** setting the scanner should obey | Scanner only where you wire it | Default = today's behaviour. Read it in one place in the scanner; add a scanner test for both values |

Never import scanner code into `feature/settings/` to "preview" something; pass plain values.

## What not to read (unless your task is exactly this)

- `core/designsystem/scenes/` (7,600 lines of header drawings).
- `opencv/` (generated wrappers; never edit).
- `docs/archive/`, files marked history in `DOCS_INDEX.md`.
- `imaging/` as a whole (65 files, 21,600 lines): open the one engine your row names.
- Whole giant files: `CameraScannerScreen.kt`, `DocumentScreen.kt`, `PdfToolsScreen.kt`, `PdfToolsViewModel.kt`,
  `PdfToolsEngine.kt`. `grep -n` for the function, read 60 lines around it.

## Prompt pattern for the owner

```
Read AGENT_PRIORITY_RULES.md first. Task: <what to change> in <feature>.
Use docs/FEATURE_MAP.md: open only that feature's row files. Do not read other tools' code.
Before pushing: that feature's tests, the tests of anything in its "Shared with" column, then the full suite and lint.
Report: files changed, shared files touched, tests run, not run, unsure.
```

Keep this map true: when you add, move or rename a file in a row, fix the row in the same push.
