package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Voice for Ask, on the phone only:
 *   listening  Android's on-device speech recognizer (SpeechRecognizer.createOnDeviceSpeechRecognizer, Android 12+):
 *              the audio never leaves the phone. When it isn't there (or the language isn't downloaded), it says so
 *              instead of falling back to a recognizer that may send audio to a server.
 *   speaking   Android's text-to-speech, a little slower than its default (0.85).
 * Language: the phone's, or the one picked under On-device model (askVoice: English, German, Norwegian).
 */
final class Voice {
    private Voice() { }

    interface Heard { void partial(String s); void done(String s); void failed(String why); }

    static final String[] LANG = {"", "en-GB", "de-DE", "nb-NO"};

    static String lang(Context c) { int i = Prefs.of(c).getInt("askVoice", 0); return i > 0 && i < LANG.length ? LANG[i] : Locale.getDefault().toLanguageTag(); }

    /** the on-device recognizer, or null when this phone has none */
    static SpeechRecognizer recognizer(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 31) return null;
        try {
            if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(c)) return null;
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(c);
        } catch (Throwable t) { return null; }
    }

    static Intent intent(Context c) {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang(c))
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
    }

    /** listen once; the recognizer is returned so it can be stopped and destroyed */
    static SpeechRecognizer listen(final Context c, final Heard h) { return listen(c, h, false); }

    /** long: dictation (brain dump), waiting through pauses of up to 3 s before it counts as finished */
    static SpeechRecognizer listen(final Context c, final Heard h, boolean long0) {
        final SpeechRecognizer r = recognizer(c);
        if (r == null) { h.failed("This phone has no on-device speech recognizer (Android 12+, Google's or Samsung's speech services)."); return null; }
        r.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) { }
            public void onBeginningOfSpeech() { }
            public void onRmsChanged(float v) { }
            public void onBufferReceived(byte[] b) { }
            public void onEndOfSpeech() { }
            public void onEvent(int t, Bundle b) { }
            public void onPartialResults(Bundle b) { String s = first(b); if (s != null) h.partial(s); }
            public void onResults(Bundle b) { String s = first(b); if (s == null || s.trim().isEmpty()) h.failed("Nothing heard."); else h.done(s.trim()); r.destroy(); }
            public void onError(int e) {
                r.destroy();
                if (e == 12 || e == 13) {                                // the language isn't on the phone: ask Android to fetch it
                    try { if (android.os.Build.VERSION.SDK_INT >= 33) recognizer(c).triggerModelDownload(intent(c)); } catch (Throwable ignored) { }
                    h.failed("The speech model for " + lang(c) + " isn't on the phone yet; Android was asked to download it. Try again in a few minutes.");
                } else if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) h.failed("Nothing heard.");
                else if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) h.failed("TN-HUD needs the microphone permission.");
                else h.failed("Speech recognition stopped (error " + e + ").");
            }
        });
        Intent in = intent(c);
        if (long0) in.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L);
        r.startListening(in);
        return r;
    }

    static String first(Bundle b) {
        ArrayList<String> L = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return L == null || L.isEmpty() ? null : L.get(0);
    }

    // ---------------------------------------------------------------- speaking

    static android.speech.tts.TextToSpeech tts;
    static boolean ttsReady;

    static void speak(Context c, String text) { speak(c, text, null); }

    /** whisper mode: the switch is on, or the phone is on vibrate or silent and nothing is plugged in or paired for audio (ringer: 0 silent, 1 vibrate, 2 normal) */
    static boolean whisper(boolean pref, int ringer, boolean headphones) { return pref || (ringer != 2 && !headphones); }

    /** the first sentence of an answer, at most 90 characters */
    static String glance(String s) {
        String t = s == null ? "" : s.replace('\n', ' ').trim();
        int e = t.indexOf(". ");
        if (e > 0) t = t.substring(0, e + 1);
        return t.length() > 90 ? t.substring(0, 90) : t;
    }

    static boolean whispering(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            boolean hp = false;
            if (am != null) for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                int ty = d.getType();
                if (ty == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || ty == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || ty == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || ty == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO || ty == android.media.AudioDeviceInfo.TYPE_USB_HEADSET) hp = true;
            }
            return whisper(Prefs.of(c).getBoolean("askWhisper", false), am == null ? 2 : am.getRingerMode(), hp);
        } catch (Throwable e) { return false; }
    }

    static void speak(Context c, String text, final Runnable onDone) {
        if (whispering(c)) {                                          // no sound: three faint taps and the first line on screen
            MetroFx.pattern(c, MetroFx.ANSWER);
            Metro.toast(c, glance(text.replaceAll("[*_`#>]", "")));
            if (onDone != null) onDone.run();
            return;
        }
        final String s = text.replaceAll("[*_`#>]", "").replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) { if (onDone != null) onDone.run(); return; }
        final float rate = 0.85f;                                     // a little slower than the engine's default
        if (tts == null) {
            tts = new android.speech.tts.TextToSpeech(c.getApplicationContext(), new android.speech.tts.TextToSpeech.OnInitListener() {
                public void onInit(int st) { ttsReady = st == android.speech.tts.TextToSpeech.SUCCESS; if (ttsReady) { ownVolume(); say(s, rate, onDone); } else if (onDone != null) onDone.run(); }
            });
            return;
        }
        if (ttsReady) say(s, rate, onDone);
        else if (onDone != null) onDone.run();
    }

    /** Ask speaks as an assistant: Android 17 gives that its own volume, before that it goes with the media's */
    private static void ownVolume() {
        tts.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
    }

    static boolean speaking() { try { return tts != null && tts.isSpeaking(); } catch (Throwable gone) { return false; } }

    static void say(String s, float rate, final Runnable onDone) {
        if (onDone != null) {
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                public void onStart(String id) { }
                public void onDone(String id) { new android.os.Handler(android.os.Looper.getMainLooper()).post(onDone); }
                public void onError(String id) { new android.os.Handler(android.os.Looper.getMainLooper()).post(onDone); }
            });
        } else {
            tts.setOnUtteranceProgressListener(null);
        }
        tts.setSpeechRate(rate);
        tts.speak(s, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "tnhud-ask");
    }

    static void hush() { if (tts != null) { tts.setOnUtteranceProgressListener(null); tts.stop(); } }
}
