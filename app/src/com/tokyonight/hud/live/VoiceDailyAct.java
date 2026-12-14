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
        SubAppChrome.pad(root, 24, 24, 24, 24);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);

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
            public void onEndOfSpeech() { status.setText("Processing…"); }
            public void onError(int error) { Metro.toast(VoiceDailyAct.this, "No speech heard"); finish(); }
            public void onResults(Bundle results) {
                ArrayList<String> list = results == null ? null : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String text = list != null && !list.isEmpty() ? list.get(0).trim() : "";
                if (text.isEmpty()) { finish(); return; }
                final android.widget.EditText et = new android.widget.EditText(VoiceDailyAct.this);
                et.setText(text); et.setSelection(text.length());
                et.setTextColor(Metro.TEXT); et.setTypeface(MetroShade.mono(VoiceDailyAct.this)); et.setTextSize(15);
                et.setBackground(null);
                int ep = Math.round(14 * getResources().getDisplayMetrics().density);
                et.setPadding(ep, ep / 2, ep, ep / 2);
                android.app.Dialog dg = new Glass(VoiceDailyAct.this, true, null).sheet("Review daily note", et, new String[]{"Cancel", "Save"}, new Glass.Pick() {
                    public void on(int w) {
                        String fin = et.getText().toString().trim();
                        if (w == 1 && !fin.isEmpty()) Metro.toast(VoiceDailyAct.this, Integrations.appendDaily(VoiceDailyAct.this, fin));
                        finish();
                    }
                });
                dg.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() { public void onCancel(android.content.DialogInterface d) { finish(); } });
                dg.show();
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
