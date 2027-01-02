# Owner decision log

Binding product and architecture decisions already settled by the owner. Do not reopen these without asking the owner.

| Date | Decision | Reference |
|---|---|---|
| 2026-11-11 | **Offline-first & no telemetry:** zero accounts, analytics, ads, or uploads; `INTERNET` only for ML Kit on-device downloads. | `SECURITY.md`, `PROJECT_CONTEXT_FOR_AGENTS.md` §3 |
| 2026-11-19 | **No `MANAGE_EXTERNAL_STORAGE` in 1.0:** Play bundle ships with `scanpro.allFilesAccess=false`; revisit after launch. | `docs/release/PLAY_ALL_FILES_ACCESS.md`, `F225` |
| 2026-12-05 | **Permanent Play app ID:** `com.scanpro.android` (namespace stays `com.example.scanpro`). | `F424`, `PROJECT_CONTEXT_FOR_AGENTS.md` §1 |
| 2026-12-05 | **Drop 40 MB sideload budget; LiteRT CPU only:** `litert-gpu` stays removed; learned page finder stays off (`IS_TRAINED = false`) until proven on real photos. | `F413`, `R106` |
| 2026-12-05 | **External PDF open behaviour:** `ACTION_VIEW` opens `PdfViewerScreen` with an explicit "Add to library" action rather than auto-importing. | `R95 (1)`, `F434` |
| 2026-12-05 | **Saving model (one copy only):** never keep the same document both in the app and on phone storage silently; full iLovePDF-style folder saving follows device comparison. | `docs/SAVING_BEHAVIOUR_PLAN.md` |
| 2026-12-05 | **2.0 OCR & MakeACopy scope:** bundle Latin + Devanagari when upgrading OCR (no PaddleOCR Arabic/Persian/Russian/Thai/Greek); MakeACopy parked until after 1.0 (`DocQuadNet` model stays excluded). | `docs/MAKEACOPY_REUSE_GUIDE.md`, `docs/ROADMAP_2_0.md` |
| 2026-12-10 | **Keep Google's ML Kit document scanner** (`CompatScanner`): "Scan with Google" on Home, the Scanner engine choice in Settings and the camera fallbacks stay. An earlier row here said it was removed on `50b48e2ed`; that commit only changed the theme default, and the owner chose on 2026-12-10 to keep the scanner. | `F454`, `F436`, `PROJECT_CONTEXT_FOR_AGENTS.md` §8 |
| 2026-12-06 | **Default theme & approved UI work:** Light theme default (`F435`); add destructive undo, landscape action bar, and tablet two-pane layout while keeping phone portrait unchanged. | `docs/PENDING_ACTIONS.md`, `F435` |
| 2026-12-10 | **No CodeAnt bot, and no agent decides when the repo goes private:** the owner does not want the CodeAnt bot and alone decides when the repository becomes private. P1-6 is dropped; agents do not raise either again. | `docs/PENDING_ACTIONS.md` P1-6, `R93` |
| 2026-12-24 | **The app's own scanner is the default:** a plain Scan opens the app's own camera; Google's scanner stays a choice in Settings. | `F819` |
| 2026-12-24 | **Android's phone-to-phone transfer stays off for Android 9 to 11:** the app's own backup is the way to move to a new phone. | `F823`, `docs/privacy-policy/index.html` |
| 2026-12-24 | **Filters for poor light:** the owner saw before and after pictures and approved them. | `F822`, `R389` |
| 2027-01-01 | **Camera-first new look, switched off:** chosen from tappable pictures (six directions shown); built as debug-only code out of the release build, with no change to the shipped app. Step 2 and switching it on need a new yes. | `F1060`, `docs/NEW_LOOK.md` |
| 2027-01-02 | **The new look stays in its archive until asked for:** finish all of it there; do not touch the release build for it. Of three small pieces offered for the shipped app, two were taken: the wavy shutter ring, and paper colours on cards made to fit today's look (in dark only a hint, as full colours looked out of place). The compare handle was not taken. | `F1061`, `F1062`, `docs/NEW_LOOK.md` |
