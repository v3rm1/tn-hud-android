package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Voice -> Obsidian Daily Note: 1-tap on-device SpeechRecognizer that appends the spoken transcript
 * straight into Daily/YYYY-MM-DD.md via Termux, shows confirmation, and closes.
 */
public class VoiceDailyAct extends Activity {
    private SpeechRecognizer sr;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        MetroShade.fonts(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF000000);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView hdr = new TextView(this);
        hdr.setText("TN-HUD // VOICE TO DAILY");
        hdr.setTypeface(MetroShade.mono(this));
        hdr.setTextSize(11);
        hdr.setTextColor(Metro.ACCENT);
        hdr.setGravity(Gravity.CENTER);
        root.addView(hdr);

        status = new TextView(this);
        status.setText("Listening…");
        status.setTypeface(MetroShade.mono(this));
        status.setTextSize(18);
        status.setTextColor(Metro.TEXT);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, pad / 2, 0, 0);
        root.addView(status);
        setContentView(root);

        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
            Metro.toast(this, "Grant microphone permission first");
            finish();
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Metro.toast(this, "On-device speech recognition unavailable");
            finish();
            return;
        }
        sr = SpeechRecognizer.createSpeechRecognizer(this);
        sr.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle params) { status.setText("Speak your daily note…"); }
            public void onBeginningOfSpeech() { }
            public void onRmsChanged(float rmsdB) { }
            public void onBufferReceived(byte[] buffer) { }
            public void onEndOfSpeech() { status.setText("Saving…"); }
            public void onError(int error) { Metro.toast(VoiceDailyAct.this, "No speech heard"); finish(); }
            public void onResults(Bundle results) {
                ArrayList<String> list = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String text = list != null && !list.isEmpty() ? list.get(0) : "";
                if (!text.trim().isEmpty()) {
                    Metro.toast(VoiceDailyAct.this, Integrations.appendDaily(VoiceDailyAct.this, text));
                }
                finish();
            }
            public void onPartialResults(Bundle partialResults) {
                ArrayList<String> list = partialResults == null ? null : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (list != null && !list.isEmpty()) status.setText(list.get(0));
            }
            public void onEvent(int eventType, Bundle params) { }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        sr.startListening(i);
    }

    @Override protected void onDestroy() {
        if (sr != null) { try { sr.destroy(); } catch (Throwable ignored) { } sr = null; }
        super.onDestroy();
    }
}
