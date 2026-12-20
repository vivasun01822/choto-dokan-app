pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ChotoDokan"
include(":app")

// Test tool for the emulator check of voice entry (M7); never shipped. See its build file.
include(":fake-recognizer")
project(":fake-recognizer").projectDir = file("testing/fake-recognizer")

// Test tool for the emulator check of sending an invoice to the customer (ADR-20); never shipped.
include(":fake-whatsapp")
project(":fake-whatsapp").projectDir = file("testing/fake-whatsapp")
