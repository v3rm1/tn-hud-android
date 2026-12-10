package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * NFC scenes: a sticker TN-HUD wrote (Settings › Start & now › Gestures) runs a scene when the phone touches it; the
 * same from search ("scene bed"). Bedside and desk are switches: the first tap turns the scene on, the next off.
 *   bed    Do Not Disturb (priority) until the alarm, night mode on, and the alarm with the sleep you'd get (or
 *          NO ALARM SET, with the clock's alarms opened); off: Do Not Disturb off, night mode as it was
 *   door   one card: Bluetooth things you usually carry that aren't with you, when to leave for the next event, and
 *          the to-dos still open
 *   desk   focus for 90 minutes (Do Not Disturb, feeds hidden on now) and the home's FOCUS view; off: focus off and
 *          the NOW view
 * A tag can also hold any page or action of the registry (Actions) as tnhud://act/ID.
 * The tag holds tnhud://scene/NAME and an Android Application Record, so touching it opens TN-HUD even when another
 * app has NFC tags. Only a real tag runs a scene from outside TN-HUD (the NFC intent carries the tag).
 */
final class Scenes {
    private Scenes() { }

    static final String[] NAMES = {"bed", "door", "desk"};
    static final String[] TITLES = {"Bedside", "Front door", "Desk"};

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c, String name) { return sp(c).getBoolean("scOn_" + name, false); }

    static String title(String name) { for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return TITLES[i]; return null; }

    /** runs a scene; returns what it did, one line, for a toast */
    static String run(Context c, String name) {
        if ("bed".equals(name)) return bed(c, !on(c, name));
        if ("door".equals(name)) return door(c);
        if ("desk".equals(name)) return desk(c, !on(c, name));
        return null;
    }

    static String bed(Context c, boolean turnOn) {
        SharedPreferences p = sp(c);
        if (turnOn) {
            long al = Moments.nextAlarm(c), now = System.currentTimeMillis();
            boolean alarm = al > now && al - now < 16 * 3600000L;
            Moments.focus(c, alarm ? al : now + 10 * 3600000L);
            p.edit().putBoolean("scOn_bed", true).putInt("scRedWas", p.getInt("redMode", 0)).putInt("redMode", 3).apply();
            if (!alarm) {
                try { c.startActivity(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                return "Night: NO ALARM SET · Do Not Disturb on";
            }
            long m = (al - now) / 60000;
            return "Night: alarm " + Day.hm(al) + " · " + m / 60 + " h " + m % 60 + " min of sleep · Do Not Disturb on";
        }
        Moments.focus(c, 0);
        p.edit().putBoolean("scOn_bed", false).putInt("redMode", p.getInt("scRedWas", 0)).apply();
        return "Morning: Do Not Disturb off";
    }

    static String door(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        try {
            if (Devices.list().isEmpty()) Devices.load(c);
            ArrayList<String> miss = new ArrayList<String>();
            for (Devices.D d : Devices.list()) {
                boolean usual = d.carry || (d.leaves >= 4 && d.with >= 0.6f * d.leaves);
                if (usual && !d.connected) miss.add(d.name);
            }
            if (!miss.isEmpty()) L.add("Not with you: " + android.text.TextUtils.join(", ", miss));
        } catch (Throwable ignored) { }
        try {
            Moments.Leave lv = Moments.leave(c, HudBus.data, false);
            if (lv != null && lv.by > 0) L.add("Leave " + Day.hm(lv.by) + " for " + lv.title);
        } catch (Throwable ignored) { }
        ArrayList<String> todo = Tasks.open(c);
        if (!todo.isEmpty()) L.add(todo.size() + (todo.size() == 1 ? " to-do: " : " to-dos: ") + android.text.TextUtils.join(", ", todo.subList(0, Math.min(3, todo.size()))));
        String body = L.isEmpty() ? "All clear: nothing missing, nothing due" : android.text.TextUtils.join(" · ", L);
        Alerts.notify(c, 7900, "At the door", body);
        return body;
    }

    static String desk(Context c, boolean turnOn) {
        final MetroStart ms = MetroStart.self;
        if (turnOn) {
            Moments.focus(c, System.currentTimeMillis() + 90 * 60000L);
            sp(c).edit().putBoolean("scOn_desk", true).apply();
            if (ms != null) ms.view.post(new Runnable() { public void run() { ms.setHomeView(HomeViews.FOCUS); } });   // the home shows the day's focus
            return "Desk: focus for 90 minutes";
        }
        Moments.focus(c, 0);
        sp(c).edit().putBoolean("scOn_desk", false).apply();
        if (ms != null) ms.view.post(new Runnable() { public void run() { ms.setHomeView(HomeViews.NOW); } });
        return "Desk: focus off";
    }

    /** the scene a tnhud://scene/NAME URI names; null otherwise */
    static String fromUri(android.net.Uri u) {
        if (u == null || !"tnhud".equals(u.getScheme()) || !"scene".equals(u.getHost())) return null;
        String n = u.getLastPathSegment();
        return title(n) != null ? n : null;
    }

    // ---------------------------------------------------------------- a tag was touched
    public static class Run extends Activity {
        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            Intent i = getIntent();
            if (android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED.equals(i.getAction()) && i.getParcelableExtra(android.nfc.NfcAdapter.EXTRA_TAG) != null) {
                String n = fromUri(i.getData());
                if (n != null) {
                    String did = run(this, n);
                    if (did != null) Metro.toast(this, did);
                }
                android.net.Uri u = i.getData();
                if (n == null && u != null && "tnhud".equals(u.getScheme()) && "act".equals(u.getHost())) {
                    String id = u.getLastPathSegment(), did = Actions.run(this, id);
                    if (did != null && Actions.get(id) != null && Actions.intent(this, Actions.get(id)) == null) Metro.toast(this, did);
                }
            }
            finish();
        }
    }

    // ---------------------------------------------------------------- writing a tag
    public static class Write extends Activity {
        String name, act, state = "HOLD A TAG TO THE BACK OF THE PHONE";
        android.nfc.NfcAdapter nfc;
        View v;

        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
            name = getIntent().getStringExtra("scene");
            act = getIntent().getStringExtra("act");                     // or a registry entry (Actions)
            nfc = android.nfc.NfcAdapter.getDefaultAdapter(this);
            if (nfc == null) state = "THIS PHONE HAS NO NFC";
            else if (!nfc.isEnabled()) state = "NFC IS OFF · SWITCH IT ON IN THE PANEL";
            final float dp = getResources().getDisplayMetrics().density;
            MetroShade.fonts(this);
            v = new View(this) {
                final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c) {
                    float W = getWidth(), H = getHeight(), m = 16 * dp;
                    q.setTextAlign(Paint.Align.LEFT); q.setTypeface(MetroShade.mono(getContext())); q.setLetterSpacing(0.12f);
                    q.setTextSize(11 * dp); q.setColor(Metro.ACCENT); c.drawText("TN-HUD // WRITE TAG", m, 40 * dp, q);
                    q.setLetterSpacing(0); q.setTypeface(MetroShade.light); q.setTextSize(40 * dp); q.setColor(Metro.TEXT);
                    String head = act != null && Actions.get(act) != null ? Actions.get(act).title : String.valueOf(title(name));
                    c.drawText(head.toUpperCase(Locale.getDefault()), m, H * 0.35f, q);
                    q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp); q.setColor(Metro.SUB); q.setLetterSpacing(0.1f);
                    c.drawText(state, m, H * 0.35f + 40 * dp, q);
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor((Metro.ACCENT & 0xFFFFFF) | 0x66000000);
                    float r = 50 * dp * (1 + 0.06f * (float) Math.sin(android.os.SystemClock.uptimeMillis() / 220.0));
                    c.drawCircle(W / 2, H * 0.65f, r, q); c.drawCircle(W / 2, H * 0.65f, r * 1.4f, q);
                    q.setStyle(Paint.Style.FILL);
                    if (!Metro.calm) postInvalidateOnAnimation();
                }
            };
            v.setBackgroundColor(0xFF000000);
            setContentView(v);
        }

        @Override protected void onResume() {
            super.onResume();
            if (nfc == null) return;
            PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, getClass()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), 0x02000000 /* FLAG_MUTABLE: the tag goes in */);
            try { nfc.enableForegroundDispatch(this, pi, null, null); } catch (Throwable ignored) { }
        }

        @Override protected void onPause() {
            super.onPause();
            try { if (nfc != null) nfc.disableForegroundDispatch(this); } catch (Throwable ignored) { }
        }

        @Override protected void onNewIntent(Intent i) {
            super.onNewIntent(i);
            android.nfc.Tag tag = i.getParcelableExtra(android.nfc.NfcAdapter.EXTRA_TAG);
            if (tag == null) return;
            state = write(tag, act != null ? "tnhud://act/" + act : "tnhud://scene/" + name);
            v.invalidate();
            if (state.startsWith("WRITTEN")) { MetroFx.pattern(this, MetroFx.SENT); v.postDelayed(new Runnable() { public void run() { finish(); } }, 1500); }
        }

        static String write(android.nfc.Tag tag, String uri) {
            android.nfc.NdefMessage msg = new android.nfc.NdefMessage(new android.nfc.NdefRecord[]{
                    android.nfc.NdefRecord.createUri(uri), android.nfc.NdefRecord.createApplicationRecord("com.tokyonight.hud.live")});
            try {
                android.nfc.tech.Ndef nd = android.nfc.tech.Ndef.get(tag);
                if (nd != null) {
                    nd.connect();
                    try {
                        if (!nd.isWritable()) return "THIS TAG IS READ-ONLY";
                        if (nd.getMaxSize() < msg.toByteArray().length) return "THIS TAG IS TOO SMALL";
                        nd.writeNdefMessage(msg);
                    } finally { nd.close(); }
                    return "WRITTEN · TOUCH IT TO RUN THE SCENE";
                }
                android.nfc.tech.NdefFormatable f = android.nfc.tech.NdefFormatable.get(tag);
                if (f != null) { f.connect(); try { f.format(msg); } finally { f.close(); } return "WRITTEN · TOUCH IT TO RUN THE SCENE"; }
                return "THIS TAG CAN'T HOLD A SCENE";
            } catch (Throwable t) { return "COULDN'T WRITE · HOLD IT STILL AND TRY AGAIN"; }
        }
    }
}
