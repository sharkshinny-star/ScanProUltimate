# Unfinished work saved as patches (2026-11-30)

Three helper agents were stopped by the owner part-way through the TOOLS_IMPROVEMENTS P2 items. Their uncommitted
changes are saved here so nothing is lost. **None of this has been compiled, tested or reviewed**, and each patch stops
mid-task. Do not apply a patch to the branch as it is: apply it, finish the item, compile, run the tests, then commit.

All three apply cleanly to `85e7261` (`git apply --check` passed).

| Patch | Items | What it holds | Where it stopped |
|---|---|---|---|
| `E1-E3-watermark-edit-text.patch` | E1, E3 | `PdfStampTools.kt` (watermark in a longer footer, vector-path watermarks), `WatermarkEditor.kt` (per-page review), view model and screen wiring, two strings in six languages, `PdfStampToolsWatermarkMoreTest` and a `StampToolScreensTest` addition | in the Watermark editor; E3 (Edit PDF text) not started |
| `E4-E5-office-pdf-to-word.patch` | E4, E5 | new `OfficeCharts.kt` (charts as SVG), `OfficeFonts.kt` (embedded fonts), `OfficeSmartArt.kt`, `PdfHeaderFooter.kt`; `OfficeToHtml.kt` changes | E4 written, no tests yet; E5 (PDF to Word) not started |
| `E8-E11-ocr-review-tool-history.patch` | E8, E11 | new `intelligence/OcrReadingOrder.kt`; changes to `PdfTextLayer.kt`, `OcrEngine.kt`, `PdfExporter.kt`, `Models.kt`, `JsonCodec.kt` | mid-rewrite of `PdfTextLayer.kt`; no tests; E11 (tool history, run again) not started |

To continue one:

```bash
git apply docs/wip-patches/E4-E5-office-pdf-to-word.patch
```

Then finish it, compile (`./gradlew -q :app:compileDebugKotlin`), test, and delete the patch file in the same commit.
