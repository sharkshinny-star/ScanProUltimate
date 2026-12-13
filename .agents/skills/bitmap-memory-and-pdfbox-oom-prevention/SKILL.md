---
name: bitmap-memory-and-pdfbox-oom-prevention
description: Audits Android JVM heap and native bitmap memory allocation, PDFBox-Android streaming buffers, image downsampling pipelines, garbage collection churn, and Out-Of-Memory (OOM) prevention during large document scanning and PDF export. Use when handling multi-page document conversions, high-resolution camera images, or long-running PDF compilation.
metadata:
  author: ScanPro Team
  keywords:
  - memory-management
  - oom-prevention
  - bitmap-recycling
  - pdfbox-android
  - heap-optimization
  - large-batch-scanning
  - stream-buffering
---

# Bitmap Memory & PDFBox OOM Prevention Audit Skill

This skill provides protocols for auditing high-resolution image processing, large batch scans (30–100+ pages), native memory usage, and PDFBox rendering pipelines to prevent `OutOfMemoryError` and Low Memory Kills (LMK).

---

## 1. Bitmap Lifecycle & Decoding Optimization

### The Invariant
Full-resolution camera bitmaps (~4000x3000 ARGB_8888 = ~48 MB per image) must NEVER be accumulated simultaneously in the JVM heap or native memory.

### Audit Rules
- [ ] **Sequential Streaming**: Process multi-page documents strictly **one page at a time**. Load page bitmap $\rightarrow$ process/compress to disk $\rightarrow$ explicitly recycle $\rightarrow$ proceed to next page.
- [ ] **Explicit Recycling**: Call `bitmap.recycle()` as soon as the rendered page is saved to disk or encoded into PDF, rather than waiting for GC finalization.
- [ ] **Sample Size & Bounds Decoding**: Always use `BitmapFactory.Options.inJustDecodeBounds = true` before loading images into memory to calculate appropriate `inSampleSize`.
- [ ] **Prefer 565 or Hardware Bitmaps where Applicable**:
  - Use `Bitmap.Config.RGB_565` for grayscale / document images when alpha is unnecessary (cuts memory by 50%).
  - For UI display/thumbnails, use downsampled thumbnails (`1000px` / `THUMBNAIL_SMALL`), never the original 12MP-48MP raw capture.
- [ ] **`inBitmap` Reuse**: For tight processing loops (e.g. video/preview frame analysis), reuse existing allocated bitmaps using `inBitmap` to eliminate GC allocation churn.

---

## 2. PDFBox-Android Memory Management

### Audit Rules
- [ ] **Scratch File Memory Buffering**:
  - Configure PDFBox to use temporary disk scratch files rather than storing document page structures entirely in JVM heap:
    ```kotlin
    MemoryUsageSetting.setupTempFileOnly() // or setupMixed(maxMainMemoryBytes)
    ```
- [ ] **Resource Release in Finally**:
  - `PDDocument` instances must ALWAYS be opened inside `.use { doc -> ... }` blocks to ensure internal raster streams and native font descriptors are closed immediately.
- [ ] **Stream-to-Stream Writing**:
  - Write PDF output directly to file output streams (`doc.save(fos)`) without buffering entire PDF byte arrays into `ByteArrayOutputStream` in memory.
- [ ] **Page Limit Preflights**:
  - Check maximum page bounds before PDF compilation (e.g. max 300 pages). Alert user or suggest splitting if bounds exceed device limits.

---

## 3. Background Processing & Low Memory Kill (LMK) Resilience

### Audit Rules
- [ ] **Foreground Service Promotion**:
  - Long batch operations taking >10 seconds (e.g. converting 80 images to PDF) must promote to a Foreground Service with notification (`OperationForegroundService`) so Android does not kill the process in the background.
- [ ] **`onTrimMemory` & `onLowMemory`**:
  - In `Application` and UI viewmodels, listen to `onTrimMemory(level)`.
  - At `TRIM_MEMORY_RUNNING_CRITICAL` or `TRIM_MEMORY_BACKGROUND`, immediately evict in-memory image caches and thumbnail pools.
- [ ] **Large Heap Flag**:
  - Verify `android:largeHeap="true"` in `AndroidManifest.xml` as a defensive measure for heavy multi-page image manipulation.
