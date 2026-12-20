// A stand-in WhatsApp for the CI emulator check of "কাস্টমারের নম্বরে পাঠান" (ADR-20).
// Never shipped: it is built only to be installed on the test emulators next to the app.
// Plain Java, no libraries, so it adds no dependency to the project (CLAUDE.md, ADR-20).
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.chotodokan.fakewhatsapp"
    compileSdk = 35

    defaultConfig {
        // WhatsApp's own package name, so the app finds it exactly as it finds the real one. Never
        // install this on a phone that has the real WhatsApp: the emulator check installs it on a
        // clean emulator and uninstalls it afterwards.
        applicationId = "com.whatsapp"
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
