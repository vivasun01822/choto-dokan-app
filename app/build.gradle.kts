import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}

/*
 * Release signing (M11, docs/08-release-checklist.md). The key never goes into git: it is read
 * from keystore.properties in the project root (ignored by git) or, on CI, from environment
 * variables. Without either, assembleRelease still builds, unsigned (app-release-unsigned.apk).
 */
val releaseSigning: Map<String, String>? = run {
    val file = rootProject.file("keystore.properties")
    val fromFile = Properties().apply { if (file.isFile) file.inputStream().use { load(it) } }
    fun value(property: String, env: String): String? =
        fromFile.getProperty(property)?.takeIf { it.isNotBlank() }
            ?: providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() }
    val values = mapOf(
        "storeFile" to value("storeFile", "CHOTO_DOKAN_KEYSTORE"),
        "storePassword" to value("storePassword", "CHOTO_DOKAN_KEYSTORE_PASSWORD"),
        "keyAlias" to value("keyAlias", "CHOTO_DOKAN_KEY_ALIAS"),
        "keyPassword" to value("keyPassword", "CHOTO_DOKAN_KEY_PASSWORD"),
    )
    if (values.values.all { it != null }) values.mapValues { it.value!! } else null
}

android {
    namespace = "com.chotodokan.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chotodokan.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        // The UI is Bengali only; keep only Bengali (and default) resources from libraries.
        resourceConfigurations += listOf("bn")
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = rootProject.file(releaseSigning.getValue("storeFile"))
                storePassword = releaseSigning.getValue("storePassword")
                keyAlias = releaseSigning.getValue("keyAlias")
                keyPassword = releaseSigning.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (releaseSigning != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
    }

    testOptions {
        unitTests {
            // Robolectric needs merged resources and the merged manifest.
            isIncludeAndroidResources = true
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        // Plain-text report (build/reports/lint-results-debug.txt), printed by CI.
        textReport = true
    }
}

// Room writes the schema of every database version here (ADR-05). The JSON files are committed
// and are the reference for migrations and their tests.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

// List every test result in the build log (useful on CI).
tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.exifinterface)
    implementation(libs.material)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}
