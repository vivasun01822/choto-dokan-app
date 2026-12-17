package com.chotodokan.fakerecognizer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.util.Log;

import java.util.ArrayList;

/**
 * Pretends to have heard the owner say a product and its price. Logs what the app asked for
 * (language, offline preference, number of results, prompt) so the CI log shows the real request.
 */
public class ListenActivity extends Activity {

    static final String TAG = "FakeRecognizer";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent request = getIntent();
        Log.i(TAG, "request language=" + request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
                + " preferOffline=" + request.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                + " maxResults=" + request.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0)
                + " model=" + request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL)
                + " prompt=" + request.getStringExtra(RecognizerIntent.EXTRA_PROMPT));

        ArrayList<String> heard = new ArrayList<>();
        heard.add("লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি ডজন");
        heard.add("লাল বালতি ১২০ টাকা কেনা ৯০ টাকা প্রতি ডজন");
        Intent answer = new Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, heard);
        setResult(RESULT_OK, answer);
        finish();
    }
}
