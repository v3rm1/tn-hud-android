package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/**
 * Morning radio (pref radOn; search "radio" to hear it now). The first time Bluetooth headphones connect between
 * 05:00 and 11:00, the phone reads a one-minute briefing aloud on them with Android's own voice (TextToSpeech): the
 * weather and what to wear, the first event, bins tonight, bills due, a trip coming up, this week's side quest.
 * The script is written ahead (AlertJob, from 05:00, again when an hour old) by the on-device model in a radio
 * host's voice, from those facts only; without Ask, the facts are read as they are. Music pauses while it speaks
 * (audio focus) and resumes after; a press on the headphones (play/pause or next) stops it.
 */
final class Radio {
    private Radio() { }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("radOn", true); }
    static boolean morning() { int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); return h >= 5 && h < 11; }

    /** the facts, as plain sentences */
    static String facts(Context c) {
        StringBuilder b = new StringBuilder();
        HudRenderer.Data d = HudBus.data;
        Calendar now = Calendar.getInstance();
        b.append("It is ").append(new java.text.SimpleDateFormat("EEEE d MMMM, HH:mm", Locale.UK).format(now.getTime())).append(". ");
        if (d != null && !Float.isNaN(d.wxTemp)) {
            b.append(String.format(Locale.US, "%.0f degrees, %s", d.wxTemp, MetroStart.wmo(d.wxCode)));
            if (!Float.isNaN(d.wxHi)) b.append(String.format(Locale.US, ", up to %.0f today", d.wxHi));
            b.append(". ");
            if (d.lkRain != null && !d.lkRain.isEmpty()) b.append("Rain: ").append(d.lkRain).append(". ");
            String w = Wear.line(d);
            if (w != null) b.append("Wear: ").append(w.replace(" · ", ", ")).append(". ");
        }
        if (d != null) {
            long wall = System.currentTimeMillis();
            for (int e = 0; e < d.calN; e++) {
                if (d.calT[e] == null || d.calB[e] < wall - 3600000L) continue;
                if (Days.day(d.calB[e]) != Days.day(wall)) break;
                b.append("First on the calendar: ").append(d.calT[e]).append(d.calAll[e] ? " (all day)" : " at " + Days.hm(d.calB[e])).append(". ");
                break;
            }
        }
        String bins = Bins.on(c, Bins.day(1));
        if (bins != null) b.append("Bins go out tonight: ").append(bins).append(". ");
        String bl = Bills.line(c);
        if (bl != null) b.append("A bill: ").append(bl).append(". ");
        Trips.Trip t = Trips.next(c);
        if (t != null && t.start - Days.day(System.currentTimeMillis()) <= 7) b.append("Trip to ").append(t.dest).append(" in ").append(t.start - Days.day(System.currentTimeMillis())).append(" days. ");
        Quests.Q q = Quests.current(c);
        if (q != null) b.append("This week's side quest: ").append(q.name).append(", a ").append(q.kind).append(". ");
        if (now.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) b.append("It's Friday: a weekend plan comes this afternoon. ");
        return b.toString();
    }

    /** AlertJob: from 05:00 to 11:00, the script for this morning, refreshed when an hour old */
    static void prepare(Context c) {
        if (!on(c) || !morning()) return;
        SharedPreferences p = sp(c);
        if (p.getInt("radPlayed", -1) == Days.day(System.currentTimeMillis())) return;
        if (System.currentTimeMillis() - p.getLong("radAt", 0) < 3600000L) return;
        String s = write(c);
        p.edit().putString("radScript", s).putLong("radAt", System.currentTimeMillis()).apply();
    }

    static String write(Context c) {
        String f = facts(c);
        if (!Ask.on(c)) return f;
        try {
            if (!Mind.ready(c)) return f;
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                    .put("script", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("script"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", (Ask.voice(c).isEmpty() ? "You are the host of TN-HUD FM, a warm, witty morning radio show with a light cyberpunk flavour, " : Ask.voice(c) + "You host TN-HUD FM, a short morning show, ")
                            + "speaking to one listener. Turn these facts into a spoken script of 80 to 130 words: a greeting, then the facts in a natural order, then a short sign-off. "
                            + "Use only these facts; no invented news, songs or numbers. Plain words for speech: no lists, no symbols, no emojis. Output JSON only: script."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", f));
            String s = new org.json.JSONObject(Ask.complete(c, m, schema, 260)).optString("script", "").trim();
            return s.length() < 40 ? f : s;
        } catch (Throwable t) { return f; }
    }

    // ---------------------------------------------------------------- speaking
    static android.speech.tts.TextToSpeech tts;
    static android.media.session.MediaSession session;
    static android.media.AudioManager.OnAudioFocusChangeListener focusL;

    /** Devices: headphones connected; speaks once a morning */
    static void connected(final Context c) {
        if (!on(c) || !morning()) return;
        final SharedPreferences p = sp(c);
        if (p.getInt("radPlayed", -1) == Days.day(System.currentTimeMillis())) return;
        p.edit().putInt("radPlayed", Days.day(System.currentTimeMillis())).apply();
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() {   // the audio route settles first
            String s = p.getString("radScript", "");
            if (s.isEmpty() || System.currentTimeMillis() - p.getLong("radAt", 0) > 2 * 3600000L) s = facts(c);
            play(c, s);
        } }, 4000);
    }

    /** read a script aloud now (main thread) */
    static void play(Context c0, final String text) { play(c0, text, false); }

    /** duck: music keeps playing, quieter, under it (messages in your ears); else it pauses (the briefing) */
    @SuppressWarnings("deprecation")
    static void play(Context c0, final String text, final boolean duck) {
        final Context c = c0.getApplicationContext();
        if (duck && tts != null) return;                              // the briefing is on: a message waits for the pull-down
        stop(c);
        final android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        focusL = new android.media.AudioManager.OnAudioFocusChangeListener() { public void onAudioFocusChange(int f) { if (f == android.media.AudioManager.AUDIOFOCUS_LOSS) stop(c); } };
        tts = new android.speech.tts.TextToSpeech(c, new android.speech.tts.TextToSpeech.OnInitListener() { public void onInit(int st) {
            if (st != android.speech.tts.TextToSpeech.SUCCESS || tts == null) { stop(c); return; }
            try { tts.setLanguage(Locale.UK); } catch (Throwable ignored) { }
            tts.setSpeechRate(0.9f); tts.setPitch(1f);                 // its own pace: unset, the engine takes the phone's default rate (here 1.86x, a rap)
            tts.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                public void onStart(String id) { }
                public void onDone(String id) { new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { stop(c); } }); }
                public void onError(String id) { new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { stop(c); } }); }
            });
            if (am != null) am.requestAudioFocus(focusL, android.media.AudioManager.STREAM_MUSIC,
                    duck ? android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK : android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            // headphone presses come here while it speaks: any of them stops it
            try {
                session = new android.media.session.MediaSession(c, "tnhud-radio");
                session.setCallback(new android.media.session.MediaSession.Callback() {
                    @Override public boolean onMediaButtonEvent(android.content.Intent i) { stop(c); return true; }
                });
                session.setFlags(android.media.session.MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | android.media.session.MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
                session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                        .setActions(android.media.session.PlaybackState.ACTION_PLAY_PAUSE | android.media.session.PlaybackState.ACTION_PAUSE | android.media.session.PlaybackState.ACTION_STOP
                                | android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT)
                        .setState(android.media.session.PlaybackState.STATE_PLAYING, 0, 1f).build());
                session.setActive(true);
            } catch (Throwable ignored) { }
            tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "tnhud-radio");
        } });
    }

    @SuppressWarnings("deprecation")
    static void stop(Context c) {
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Throwable ignored) { } tts = null; }
        if (session != null) { try { session.setActive(false); session.release(); } catch (Throwable ignored) { } session = null; }
        if (focusL != null) {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(focusL);
            focusL = null;
        }
    }

    /** search "radio": write it now (worker) and play */
    static void now(final Context c) {
        new Thread(new Runnable() { public void run() {
            final String s = write(c);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { play(c, s); } });
        } }).start();
    }
}
