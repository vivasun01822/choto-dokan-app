package com.chotodokan.app

/**
 * The app for JVM tests (see robolectric.properties): the same app, with the step-by-step tips
 * (A20) off, so a tip never covers the screen a test is checking. Tests of the tips turn them on.
 */
class TestChotoDokanApp : ChotoDokanApp() {
    override fun onCreate() {
        super.onCreate()
        container.guideStore.setEnabled(false)
    }
}
