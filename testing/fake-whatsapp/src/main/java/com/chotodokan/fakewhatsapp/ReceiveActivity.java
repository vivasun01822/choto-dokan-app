package com.chotodokan.fakewhatsapp;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Pretends to be WhatsApp receiving a document. Reads the shared file through the app's
 * FileProvider (so the read permission really was granted) and logs the chat id, type, caption,
 * size and whether the file starts like a PDF, then closes.
 */
public class ReceiveActivity extends Activity {

    static final String TAG = "FakeWhatsApp";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        @SuppressWarnings("deprecation")
        Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        long bytes = -1;
        boolean pdf = false;
        String error = "none";
        if (stream != null) {
            try (InputStream in = getContentResolver().openInputStream(stream)) {
                byte[] buffer = new byte[8192];
                bytes = 0;
                int n;
                while (in != null && (n = in.read(buffer)) > 0) {
                    if (bytes == 0) pdf = n >= 5 && new String(buffer, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-");
                    bytes += n;
                }
            } catch (Exception e) {
                error = e.getClass().getSimpleName();
            }
        }
        Log.i(TAG, "received action=" + intent.getAction()
                + " type=" + intent.getType()
                + " jid=" + intent.getStringExtra("jid")
                + " caption=" + intent.getStringExtra(Intent.EXTRA_TEXT)
                + " uri=" + stream
                + " bytes=" + bytes
                + " pdf=" + pdf
                + " error=" + error);
        finish();
    }
}
