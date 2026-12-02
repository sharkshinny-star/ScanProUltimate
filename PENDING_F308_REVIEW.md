# Pending: F308 review (paused 2026-12-02)

F308 (phone-maker compatibility and smoothness) is pushed and passed locally: 1,375 unit tests 0 failed, lint 0 errors,
release bundle built. A multi-agent review of it was started and then **stopped by the owner before any finding came back**
(token budget). Nothing from it was fixed. To pick it up in a new session:

1. Review F308 (`git show dfffd6b`), especially:
   - `scanner/CameraSetup.kt` + `scanner/CameraScannerScreen.kt` bind effect: LaunchedEffect keys, `bindGeneration` races,
     QR mode at `TWO_STREAMS`, HD switch, Retry, a transient `ERROR_STREAM_CONFIG` degrading the camera for the whole process.
   - `core/memory/MemoryTrim.kt` and its seven call sites: missed bitmap caches, trim levels.
   - `core/concurrent/BackgroundWork.kt` nice 9: jank risk while thumbnails decode during a fling on low-end phones.
   - `core/designsystem/HeaderScenes.kt` rest-time `delay(24)`.
   - `scan_guidance_no_live_outline` in hi, kn, ml, ta, te (machine-written, R19).
2. Sweep for more phone-maker / speed / UX issues: camera and scanning, Home/Library/Files lists, PDF tools and viewer,
   app shell (startup, insets, biometrics, notifications, foreground services).
3. Known follow-up (R98): full-screen editors (crop, mark-up, page preview, image crop, Edit PDF text, Extract images
   picker, camera) pad only for status and navigation bars; a side punch-hole camera can cover edge controls in landscape.
4. Device checks for F308 are listed in `AUDIT_FINDINGS.md` R98.

Delete this file once the review is done and its fixes are recorded in `AUDIT_FINDINGS.md`.
