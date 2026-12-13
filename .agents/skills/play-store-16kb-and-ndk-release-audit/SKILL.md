---
name: play-store-16kb-and-ndk-release-audit
description: Audits native C++ NDK libraries, 16 KB memory page size alignment for Android 15+, ProGuard/R8 JNI keep rules, APK/AAB alignment, and Google Play Store release criteria. Use when updating OpenCV native binaries, upgrading AGP/NDK, building release bundles, or validating Play Store submission gates.
metadata:
  author: ScanPro Team
  keywords:
  - 16kb-pagesize
  - ndk
  - opencv-native
  - jni-safety
  - play-store-release
  - r8-keep-rules
  - aab-packaging
---

# Play Store 16 KB & NDK Release Audit Skill

This skill provides protocols for validating native C/C++ code, 16 KB page-size compliance for Android 15+ (API 35+), JNI boundary safety, and Google Play release requirements.

---

## 1. 16 KB Page-Size Memory Alignment (Mandatory for Android 15+)

### The Invariant
Google Play requires all apps targeting Android 15 (API 35) or higher containing native code (`.so` libraries) to be compatible with 64-bit 16 KB page-size devices. An unaligned `.so` library causes immediate native process crashes on 16 KB kernel devices.

### Audit Rules
- [ ] **ELF Segment Alignment Check**: Every 64-bit shared library (`arm64-v8a` and `x86_64`) must have its `LOAD` segments aligned to `0x4000` (16,384 bytes = 16 KB):
  ```bash
  # Check alignment using readelf
  readelf -lW path/to/libopencv_java4.so | grep LOAD
  # Verify Align field is 0x4000 (or higher, e.g. 0x10000), NOT 0x1000 (4 KB)
  ```
- [ ] **Tooling Prerequisites**: NDK r28+ or r27 with `-Wl,-z,max-page-size=16384` linker flag.
- [ ] **Packaging Zip Alignment**: Uncompressed native libraries in APK/AAB must be 16 KB page-aligned within the zip container:
  ```bash
  zipalign -c -P 16 -v 4 release.apk
  ```
- [ ] **Dependencies Audit**: Audit all bundled libraries (`libc++_shared.so`, OpenCV, PDFBox native helpers) to ensure third-party prebuilt binaries are 16 KB aligned.

---

## 2. JNI Boundaries & R8 / ProGuard Keep Rules

### Audit Rules
- [ ] **Method Signature Retention**: R8 full-mode minimization must never strip, rename, or alter parameter types of Java/Kotlin native methods called by C++ JNI:
  ```proguard
  -keepclasseswithmembernames class * {
      native <methods>;
  }
  ```
- [ ] **OpenCV JNI Class Protection**: Ensure OpenCV Mat and core wrapper classes referenced across the JNI boundary are retained:
  ```proguard
  -keep class org.opencv.** { *; }
  -keepclassmembers class org.opencv.** { *; }
  ```
- [ ] **Native Pointer Nullability & Lifecycles**: Validate that native pointers (`nativeObj: Long`) are checked for `0L` before JNI invocation, and explicit release methods (`mat.release()`) are executed inside `finally` blocks to prevent native memory leaks outside JVM GC control.

---

## 3. Google Play Release Gate Verification

### Audit Rules
- [ ] **Target SDK**: Target SDK must match current Google Play policy requirements (API 35+).
- [ ] **64-bit Architecture Parity**: Must include 64-bit architectures (`arm64-v8a`, `x86_64`).
- [ ] **Release Bundle Size**: Verify App Bundle size and resource optimization (ensure unused debug assets, native test symbols, and uncompressed test data are stripped).
- [ ] **Licensing Disclosures**: Third-party native libraries with LGPL or Apache licenses (OpenCV, PDFBox) must have their open-source attribution and license texts bundled in the app settings/about page.
