# ML Kit and AndroidX libraries ship consumer rules. Keep the app's model names for safer
# crash reports and database migrations while still shrinking release builds.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# PDFBox-Android optionally references a JPEG2000 decoder that is not bundled; without these R8
# fails the release build with "Missing class com.gemalto.jp2...".
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
-dontwarn org.bouncycastle.**

# OpenCV's own rules ship with the :opencv module (opencv/consumer-rules.pro).
-dontwarn org.opencv.**

# PDFBox-Android reaches a few classes by name; the rest is referenced statically and can be shrunk:
#  - SecurityHandlerFactory instantiates the encryption handlers through their constructors
#  - FDFAnnotation builds its subclasses from the annotation subtype name
#  - filters and font loading are looked up through registries of class names
#  - JPXFilter loads an optional JPEG 2000 decoder (absent here, hence the dontwarn above)
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.fdf.** { *; }
-keep class com.tom_roush.pdfbox.filter.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.font.** { *; }
#  - PDNumberTreeNode creates its value objects through their constructors: page labels (PDPageLabelRange)
#    and the tagged-PDF parent tree (PDParentTreeValue). Only reached when a PDF carries those structures.
-keep class com.tom_roush.pdfbox.pdmodel.common.PDPageLabelRange { <init>(...); }
-keep class com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDParentTreeValue { <init>(...); }
-dontwarn com.tom_roush.pdfbox.**

# ML Kit creates its components (text recognition, barcode, translate, language ID, common) by reflection
# through each registrar's no-argument constructor. R8 removes those constructors, ML Kit then starts with
# no components and every OCR, translation and QR call fails in release builds while debug builds work.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# The on-demand translate module's entry point is created by name from TranslationFeature.
-keep class com.example.scanpro.translate.MlKitTranslator { <init>(); }

# Composition tracing: strip trace strings from release builds to minimize APK size overhead.
-assumenosideeffects public class androidx.compose.runtime.ComposerKt {
   boolean isTraceInProgress();
   void traceEventStart(int,int,int,java.lang.String);
   void traceEventStart(int,java.lang.String);
   void traceEventEnd();
}


# Release builds drop verbose, debug and info logs (F210): they can carry file names, OCR text or QR contents, and
# logcat is readable over adb. Warnings and errors stay for crash diagnosis.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# File info and metadata (F243). jaudiotagger refers to desktop Java (AWT pictures for cover art, Swing in its demo
# classes) that Android does not have; those paths are never used here, as cover art is only read as bytes.
# Its tag formats are found by reflection, so they are kept whole.
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn javax.sound.**
-dontwarn org.jaudiotagger.**
-keep class org.jaudiotagger.** { *; }
# metadata-extractor: its XMP reader (Adobe xmpcore) is found by class name.
-dontwarn com.adobe.internal.xmp.**
-keep class com.adobe.internal.xmp.** { *; }

# LiteRT 2.3.0 (F292): upstream consumer rules only preserve @UsedByReflection.
# Native liblitert_jni.so / libLiteRt.so throw LiteRtException and inspect enums, tensor descriptors and
# accelerator options over JNI, so keep the runtime wrapper classes unobfuscated in release builds.
-keep class com.google.ai.edge.litert.* { *; }
-keep class com.google.ai.edge.litert.impl.** { *; }
-dontwarn com.google.ai.edge.litert.deployment.**
-dontwarn com.google.android.play.core.ai.**

# Play In-App Review ktx references a gms compile-time annotation that is not on the classpath (R8 reports it missing).
-dontwarn com.google.android.gms.common.annotation.NoNullnessRewrite
