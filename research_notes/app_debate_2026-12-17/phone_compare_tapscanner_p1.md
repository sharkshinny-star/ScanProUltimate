# Real-phone comparison, ScanAnyTime vs TapScanner — page 1 (2026-12-18)

Run by the owner's on-device agent on a OnePlus CPH2569 (Android 15), ScanAnyTime debug build `55c0834f` (2 days and 143
commits behind `021747b9`), TapScanner 3.1.29. Page 1 was a private certificate; no images or texts from it are kept here.
No quality ranking yet (pages 2-5, measurements and side-by-side judging not done).

## Journey (shutter to shared PDF)
| | ScanAnyTime native | ScanAnyTime + Google | TapScanner |
|---|---|---|---|
| Taps to saved | 4 (2 without renaming) | 4 (2) | 4 (3 after first-run prompts) |
| Taps to the PDF share sheet | 5 (3) | 5 (3) | 8 (5) |
| Ads / watermark | none | none | watermark on exports; paywall, rating prompt, tips |

TapScanner: 3-screen onboarding into a paywall, consent prompt, four overlays, "default PDF app" card; own share list;
PDF or image only, max quality and no watermark need Pro, 5 pages a day free. Filters: Original (default), Auto, Perfect
(Pro), Lighten, Spark, Polish, Gray, B&W (Pro), B&W2, Invert.

## ScanAnyTime problems found
1. False "This page looks blurred" on both scans (fine background pattern likely).
2. Wrong "Business card · Add to contacts" suggestion on a certificate (garbled text).
3. Camera outline jumped to cover the preview after the first capture; "Point the camera at a document" stayed; auto
   capture did not fire within ~6 s.
4. Google engine source image 0.92 MB against 6.2 MB from the native camera.
5. Good: no black side bars, no false "image is blurry" while scanning, 0 crashes, 0 ANRs, cold start ~2.5 s (debug).

Fixes in progress after this report: findings 1-4 (blur check robust to fine patterns and skipped for Google pages,
business-card evidence rules, tracker reset after capture, Google resolution note).
