#!/usr/bin/env python3
"""R8 keep check on a built release (T6). Reads R8's mapping.txt and fails when a class that is reached by name
(reflection, service loading, JNI, names stored on disk) was removed or renamed.

Usage: python3 -I scripts/ci/r8-keep-check.py [app/build/outputs/mapping/release/mapping.txt]

Each entry below must appear in mapping.txt as "name -> name:" (kept with its own name). Why each one matters:
  - ML Kit ComponentRegistrar: created through its no-argument constructor by name; without it OCR, QR and
    translation start with no components in release builds only.
  - MlKitTranslator: TranslationFeature loads it with Class.forName from the on-demand module.
  - Workers: WorkManager stores the worker class name in its database and recreates it by that name, also after an
    app update; a renamed class would strand queued imports and clean-ups.
  - Room's generated database: Room.databaseBuilder finds "<Database>_Impl" by name.
  - PDFBox: encryption handlers, FDF annotations, filters and fonts are looked up through registries of class names;
    PDPageLabelRange and PDParentTreeValue are created through their constructors by PDNumberTreeNode.
  - LiteRT: the native library throws and inspects these classes over JNI.
  - jaudiotagger and Adobe XMP: tag formats and the XMP reader are found by class name.
"""
import re
import sys

MUST_KEEP = [
    "com.example.scanpro.translate.MlKitTranslator",
    "com.example.scanpro.work.CleanupWorker",
    "com.example.scanpro.work.HydrationWorker",
    "com.example.scanpro.work.ImportScanWorker",
    "com.example.scanpro.data.ScanRoomDatabase_Impl",
    "com.tom_roush.pdfbox.filter.FlateFilter",
    "com.tom_roush.pdfbox.filter.DCTFilter",
    "com.tom_roush.pdfbox.filter.LZWFilter",
    "com.tom_roush.pdfbox.filter.CCITTFaxFilter",
    "com.tom_roush.pdfbox.filter.ASCII85Filter",
    "com.tom_roush.pdfbox.filter.ASCIIHexFilter",
    "com.tom_roush.pdfbox.filter.RunLengthDecodeFilter",
    "com.tom_roush.pdfbox.filter.JPXFilter",
    "com.tom_roush.pdfbox.pdmodel.encryption.StandardSecurityHandler",
    "com.tom_roush.pdfbox.pdmodel.encryption.PublicKeySecurityHandler",
    "com.tom_roush.pdfbox.pdmodel.font.PDType0Font",
    "com.tom_roush.pdfbox.pdmodel.font.PDType1Font",
    "com.tom_roush.pdfbox.pdmodel.font.PDTrueTypeFont",
    "com.tom_roush.pdfbox.pdmodel.fdf.FDFAnnotationText",
    "com.tom_roush.pdfbox.pdmodel.common.PDPageLabelRange",
    "com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue",
    "com.adobe.internal.xmp.impl.XMPMetaImpl",
]
# Packages kept whole: at least one class must be present and none renamed (R8's own $$ExternalSynthetic helpers aside).
KEEP_WHOLE = ["com.google.ai.edge.litert.", "org.jaudiotagger.", "com.adobe.internal.xmp."]
# ML Kit registrars, by class-name suffix: at least this many must be kept under their own names.
MIN_REGISTRARS = 3


def main() -> int:
    path = sys.argv[1] if len(sys.argv) > 1 else "app/build/outputs/mapping/release/mapping.txt"
    classes = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            m = re.match(r"^(\S+) -> (\S+):$", line.rstrip("\n"))
            if m:
                classes[m.group(1)] = m.group(2)
    failures = []
    for name in MUST_KEEP:
        if name not in classes:
            failures.append(f"removed: {name}")
        elif classes[name] != name:
            failures.append(f"renamed: {name} -> {classes[name]}")
    for prefix in KEEP_WHOLE:
        found = [c for c in classes if c.startswith(prefix)]
        renamed = [c for c in found if classes[c] != c and "$$ExternalSynthetic" not in c]
        if not found:
            failures.append(f"package missing: {prefix}*")
        for c in renamed[:5]:
            failures.append(f"renamed in kept package: {c} -> {classes[c]}")
    registrars = sorted(c for c in classes if c.endswith("Registrar") and classes[c] == c and ".mlkit" in c)
    if len(registrars) < MIN_REGISTRARS:
        failures.append(f"only {len(registrars)} ML Kit registrars kept by name (need {MIN_REGISTRARS})")
    print(f"R8 keep check: {len(classes)} classes in {path}; {len(MUST_KEEP)} named classes, "
          f"{len(KEEP_WHOLE)} packages, {len(registrars)} ML Kit registrars checked")
    for f in failures:
        print("FAIL", f)
    print("Result:", "PASS" if not failures else f"{len(failures)} failures")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
