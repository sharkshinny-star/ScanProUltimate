plugins {
    id("com.android.test")
    id("androidx.baselineprofile")
}

// Measures the release app on a connected phone (T88): cold start, Files scroll and shutter to review. It cannot run
// in a cloud session (no device); it must compile there. Run on a phone:
//   ./gradlew :macrobenchmark:connectedReleaseAndroidTest   (see BUILD_AND_TEST.md, "Macrobenchmark")
android {
    namespace = "com.scanpro.macrobenchmark"
    compileSdk = 37

    defaultConfig {
        minSdk = 28
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Benchmarks over adb on a phone that is not rooted or an emulator, and the app is not debuggable.
        testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR,LOW-BATTERY"
    }

    targetProjectPath = ":app"
    // The test APK drives the app from outside, in its own process.
    experimentalProperties["android.experimental.self-instrumenting"] = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
