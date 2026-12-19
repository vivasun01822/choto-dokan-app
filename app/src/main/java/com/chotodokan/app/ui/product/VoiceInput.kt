package com.chotodokan.app.ui.product

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.result.contract.ActivityResultContract

/** What the system speech recogniser returned. */
sealed interface VoiceResult {
    /** Recognised text, best guess first. */
    data class Heard(val alternatives: List<String>) : VoiceResult

    /** The recogniser closed without text (the owner closed it, or Google could not listen). */
    data object Cancelled : VoiceResult

    /** Speech was heard but not understood. */
    data object NoMatch : VoiceResult

    /** The recogniser needs the internet (no Bengali offline pack on the phone, risk R1). */
    data object NeedsNetwork : VoiceResult

    /** Microphone or recogniser error. */
    data object Failed : VoiceResult
}

/**
 * Bengali speech input through the system recogniser (ADR-11): `RecognizerIntent` asks another
 * app (usually Google's) to listen, so this app needs no microphone permission. Google's app
 * uses the internet, or its Bengali offline pack when there is no connection.
 */
object VoiceInput {

    /** Bengali as spoken in Bangladesh. */
    const val LANGUAGE = "bn-BD"

    const val MAX_RESULTS = 5

    fun intent(prompt: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
            // No EXTRA_PREFER_OFFLINE: with it, Google's recogniser on a phone without the Bengali
            // offline pack shows "Voice search isn't available" instead of using the internet
            // (found on the owner's phone, 2026-12-19). Without it Google uses the internet when
            // there is a connection and the offline pack, if downloaded, when there is none.
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_RESULTS)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)

    /**
     * True when an app on the phone answers the request. On Android 11+ this relies on the
     * `<queries>` entry in the manifest; launching is still guarded against a missing app.
     */
    fun isAvailable(context: Context): Boolean =
        context.packageManager.resolveActivity(intent(""), 0) != null

    fun resultOf(resultCode: Int, data: Intent?): VoiceResult = when (resultCode) {
        Activity.RESULT_OK -> {
            val texts = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                .orEmpty()
                .filter { it.isNotBlank() }
            if (texts.isEmpty()) VoiceResult.NoMatch else VoiceResult.Heard(texts)
        }
        Activity.RESULT_CANCELED -> VoiceResult.Cancelled
        RecognizerIntent.RESULT_NO_MATCH -> VoiceResult.NoMatch
        RecognizerIntent.RESULT_NETWORK_ERROR, RecognizerIntent.RESULT_SERVER_ERROR -> VoiceResult.NeedsNetwork
        else -> VoiceResult.Failed
    }

    /** Launches the recogniser with a prompt and returns a [VoiceResult]. */
    class Contract : ActivityResultContract<String, VoiceResult>() {
        override fun createIntent(context: Context, input: String): Intent = intent(input)

        override fun parseResult(resultCode: Int, intent: Intent?): VoiceResult = resultOf(resultCode, intent)
    }
}
