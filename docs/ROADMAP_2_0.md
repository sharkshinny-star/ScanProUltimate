# ScanPro roadmap after launch: 1.1, 1.2, 2.0 (coordinator, 2026-12-05)

Open items today (`REMAINING_WORK.md`): P0 1 (R103, owner's Play Console forms), P1 22 (nearly all phone checks of
work verified only by unit tests), P2 42, P3 33. Bugs first: any P0/P1 found on the phone or in Play vitals jumps the queue.

## 1.1 (weeks 1-2 after launch): prove it on phones, close the backlog
1. Phone pass on the release build (AS-1 to AS-8); every BUG-n fixed by priority; burn down the 22 P1 device checks.
2. Already built today, ships in 1.1 after device checks: invisible positioned PDF text (F418), HD switch rule (F419),
   low-confidence "Check the page edges" (F420), R189 shutter taps, R190 landscape hint.
3. All files access update with the Play declaration and video (owner decision); off again if rejected.
4. Phone numbers into the scorecard: speed (AS-2), OCR CER per script (F410), competitors (AS-6); fix the worst speed number.
5. Native read of non-English strings, or ship English only until read.

## 1.2 (weeks 3-4): scan quality to target
1. Gated hybrid page finder (classical + licence-clean learned finder, T106); target 90% under 2% on real photos;
   GPU only if the phone measurement needs it. Needs about 30 more owner photos.
2. Curved pages: improve `CurvedPage.kt` (manual first, automatic if measured), scoring for bent pages.
3. Capture guidance: glare, shadow, blur, exposure, "move closer"; steadier outline; optional spoken/haptic mode and
   volume-key shutter.
4. UI/UX audit (all screens: small phones, dark, 200% font, RTL, TalkBack, 48 dp) and tools reliability pass
   (large, encrypted, corrupt, 500-page inputs).
5. True high-resolution capture on phones whose 50 MP mode is maximum-resolution only (Camera2 path), if the owner wants it.

## 2.0 (weeks 5-8): the differentiators
1. Fully offline text recognition without Google services: PaddleOCR detection + Latin + Devanagari bundled (owner
   decision A), ML Kit kept as Fast mode; optional language packs later (decision B). Engine-independent OCR model.
2. OCR review screen: word boxes on the page, confidence highlight, word-level correction keeping geometry, region re-read.
3. Glare and bleed-through removal (R150); adaptive OCR resolution and deskew.
4. Exports: Office formats where useful (R156), streaming export for very large documents, automatic export to a chosen folder.
5. Document intelligence on structured text (invoices, receipts, dates, totals) with evidence links; batch OCR in the background.
6. Engineering quality (R173), licence inventory kept current, performance budget checks in CI when CI is back on.
   Code layout audit and tidy-up plan for after 1.0: `docs/CODE_STRUCTURE_AUDIT_2026-12-05.md`.

Gates for every release: full unit suite and lint green, scan-bench no regression, independent review, phone smoke test,
scorecard updated with measured numbers only.
