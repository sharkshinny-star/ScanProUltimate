// Desktop benchmark for the page detector (see README.md). Not part of the app build.
plugins { kotlin("jvm") version "2.4.21"; application }
repositories { mavenCentral() }
// Desktop OpenCV with native libraries for Linux, macOS and Windows; same Java API as the app's trimmed 4.14 build.
dependencies { implementation("org.openpnp:opencv:4.9.0-0") }
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
val detector = rootDir.resolve("../../app/src/main/java/com/example/scanpro/scanner")
val imaging = rootDir.resolve("../../app/src/main/java/com/example/scanpro/imaging")
val synced = layout.buildDirectory.dir("synced")
// The app's own detector and filter sources, compiled unchanged against the stubs in stubs/.
val syncDetector = tasks.register<Copy>("syncDetector") {
    from(detector) { include("DocumentEdgeDetector.kt", "SmoothPaper.kt", "CardTint.kt", "QuadGeometry.kt", "PageQuality.kt", "ScanAlignment.kt", "LineQuadFinder.kt", "SheetFinder.kt", "PrintedBlockPage.kt", "PageFraming.kt", "PageLikeness.kt", "PageEvidence.kt", "OutlineTracker.kt", "Steadiness.kt", "AutoCountdown.kt", "GutterFinder.kt", "CornerClamp.kt", "MlPreprocess.kt", "DocumentMlScorer.kt", "PageNet.kt") }
    from(imaging) { include("MatFilters.kt", "AutoEnhance.kt", "CurvedPage.kt", "CurveDetector.kt", "WhiteboardLook.kt", "InkRemoval.kt", "PageCleanup.kt", "PageRegions.kt", "PaleFills.kt", "ToneCurve.kt", "FreedOnFailure.kt") }
    into(synced)
    // T95 experiment only: `-PexperimentFinder=pageonly` (or `rankbyfit`) compiles the bench's copy of DocumentMlScorer
    // with the learned finder switched on, so `model=<file>` is used by the detector. The app's source keeps
    // IS_TRAINED = false; nothing outside build/synced changes. Without the property the copy is unchanged.
    val experimentFinder = providers.gradleProperty("experimentFinder").orNull
    inputs.property("experimentFinder", experimentFinder ?: "off")
    if (experimentFinder != null) {
        require(experimentFinder == "pageonly" || experimentFinder == "rankbyfit") { "experimentFinder must be pageonly or rankbyfit" }
        filesMatching("DocumentMlScorer.kt") {
            filter { line ->
                when (line.trim()) {
                    "internal const val IS_TRAINED = false" -> line.replace("false", "true")
                    "private const val RANK_BY_FIT = true" -> line.replace("true", (experimentFinder == "rankbyfit").toString())
                    else -> line
                }
            }
        }
    }
}
sourceSets.main { kotlin.srcDirs("stubs", "src", synced) }
tasks.compileKotlin { dependsOn(syncDetector) }
application { mainClass.set("BenchKt"); applicationDefaultJvmArgs = listOf("-Djava.awt.headless=true", "-Xmx4g") }
