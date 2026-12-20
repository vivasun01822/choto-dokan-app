package com.chotodokan.app.ui.product

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.speech.RecognizerIntent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The request to the system speech recogniser and how its answers are read (ADR-11). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class VoiceInputTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun request_asksForBengali_withSeveralGuesses_withoutForcingOffline() {
        val intent = VoiceInput.intent("পণ্যের নাম আর দাম বলুন")

        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, intent.action)
        assertEquals("bn-BD", intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
        // Preferring offline made Google refuse on a phone without the Bengali pack (2026-12-19).
        assertFalse(intent.hasExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE))
        assertEquals(5, intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0))
        assertEquals("পণ্যের নাম আর দাম বলুন", intent.getStringExtra(RecognizerIntent.EXTRA_PROMPT))
    }

    @Test
    fun available_onlyWhenAnAppAnswers() {
        assertFalse(VoiceInput.isAvailable(context))

        installRecognizer(context)

        assertTrue(VoiceInput.isAvailable(context))
    }

    @Test
    fun answers() {
        val heard = Intent().putStringArrayListExtra(
            RecognizerIntent.EXTRA_RESULTS,
            arrayListOf("লাল বালতি একশো বিশ টাকা", " ", "লাল বালতি ১২০"),
        )
        assertEquals(
            VoiceResult.Heard(listOf("লাল বালতি একশো বিশ টাকা", "লাল বালতি ১২০")),
            VoiceInput.resultOf(Activity.RESULT_OK, heard),
        )
        assertEquals(VoiceResult.NoMatch, VoiceInput.resultOf(Activity.RESULT_OK, Intent()))
        assertEquals(VoiceResult.NoMatch, VoiceInput.resultOf(Activity.RESULT_OK, null))
        assertEquals(VoiceResult.Cancelled, VoiceInput.resultOf(Activity.RESULT_CANCELED, null))
        assertEquals(VoiceResult.NoMatch, VoiceInput.resultOf(RecognizerIntent.RESULT_NO_MATCH, null))
        assertEquals(VoiceResult.NeedsNetwork, VoiceInput.resultOf(RecognizerIntent.RESULT_NETWORK_ERROR, null))
        assertEquals(VoiceResult.NeedsNetwork, VoiceInput.resultOf(RecognizerIntent.RESULT_SERVER_ERROR, null))
        assertEquals(VoiceResult.Failed, VoiceInput.resultOf(RecognizerIntent.RESULT_AUDIO_ERROR, null))
        assertEquals(VoiceResult.Failed, VoiceInput.resultOf(RecognizerIntent.RESULT_CLIENT_ERROR, null))
    }

    companion object {
        /** Makes Robolectric's package manager answer the recogniser request, like Google's app does. */
        fun installRecognizer(context: Context) {
            val info = ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = "com.example.recognizer"
                    name = "com.example.recognizer.ListenActivity"
                }
            }
            shadowOf(context.packageManager).addResolveInfoForIntent(VoiceInput.intent(""), info)
        }
    }
}
