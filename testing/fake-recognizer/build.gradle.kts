// A stand-in speech recogniser for the CI emulator check of "বলে লিখুন" (Milestone 7).
// Never shipped: it is built only to be installed on the test emulators next to the app.
// Plain Java, no libraries, so it adds no dependency to the project (CLAUDE.md, ADR-11).
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.chotodokan.fakerecognizer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chotodokan.fakerecognizer"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        textReport = true
    }
}
