package com.tokyonight.hud.live;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.inputmethod.InputConnection;

import java.util.ArrayList;
import java.util.Locale;

/**
 * On-device voice dictation for TnKeyboard (Android 12+ createOnDeviceSpeechRecognizer only, never cloud fallback),
 * plus a toggleable macro-replay strip mode so recorded Shizuku macros can be fired inside any app.
 */
final class KbVoice {
    SpeechRecognizer sr;
    boolean listening;
    boolean macroMode;
    String partial = "";

    static boolean supported(Context c) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false;
            return SpeechRecognizer.isOnDeviceRecognitionAvailable(c);
        } catch (Throwable t) { return false; }
    }

    void toggle(final TnKeyboard kb) {
        if (listening) { stop(kb); return; }
        if (!supported(kb)) { Metro.toast(kb, "On-device speech needs microphone permission (Android 12+)"); return; }
        macroMode = false;
        try {
            sr = SpeechRecognizer.createOnDeviceSpeechRecognizer(kb);
            sr.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle p) { listening = true; partial = ""; kb.refreshStrip(); }
                public void onBeginningOfSpeech() { }
                public void onRmsChanged(float r) { }
                public void onBufferReceived(byte[] b) { }
                public void onEndOfSpeech() { }
                public void onError(int err) { stop(kb); }
                public void onResults(Bundle res) {
                    ArrayList<String> L = res == null ? null : res.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (L != null && !L.isEmpty()) commit(kb, L.get(0));
                    stop(kb);
                }
                public void onPartialResults(Bundle res) {
                    ArrayList<String> L = res == null ? null : res.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (L != null && !L.isEmpty()) { partial = L.get(0); kb.refreshStrip(); }
                }
                public void onEvent(int t, Bundle p) { }
            });
            Intent in = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
            listening = true; partial = "";
            sr.startListening(in);
            kb.refreshStrip();
        } catch (Throwable t) {
            stop(kb);
            Metro.toast(kb, "Voice unavailable");
        }
    }

    void commit(TnKeyboard kb, String text) {
        if (text == null || text.trim().isEmpty()) return;
        InputConnection ic = kb.getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(text.trim() + " ", 1);
        kb.afterText();
    }

    void stop(TnKeyboard kb) {
        listening = false; partial = "";
        if (sr != null) {
            try { sr.stopListening(); } catch (Throwable ignored) { }
            try { sr.destroy(); } catch (Throwable ignored) { }
            sr = null;
        }
        if (kb != null) kb.refreshStrip();
    }
}
