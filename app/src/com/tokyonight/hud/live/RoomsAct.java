package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Room sense (search "rooms"; Rooms): teach a room where you stand, see which room it thinks you are in now and how
 *  often it is right (leave-one-out), and what each room does. */
public class RoomsAct extends Activity {
    V v;
    String status;
    Object[] now;
    final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
        poll();
    }

    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy(); }

    void poll() {
        HashMap<String, Integer> s = Rooms.scan(this, true);
        ArrayList<Rooms.Sample> S = Rooms.samples(this);
        now = s == null || S.isEmpty() ? null : Rooms.classify(S, s, -1);
        v.invalidate();
        h.postDelayed(new Runnable() { public void run() { poll(); } }, 10000);
    }

    void teach() {
        final ArrayList<String> R = Rooms.rooms(Rooms.samples(this));
        final String[] names = new String[R.size() + 1];
        for (int i = 0; i < R.size(); i++) names[i] = Rooms.pretty(R.get(i));
        names[R.size()] = "A new room…";
        PageView.pick(this, "I'm in", names, new Glass.Pick() { public void on(int w) {
            if (w < R.size()) { sample(R.get(w), 0); return; }
            PageView.ask(RoomsAct.this, "Room", "kitchen, desk, bedroom…", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String s) {
                if (!s.trim().isEmpty()) sample(s.trim().toLowerCase(Locale.getDefault()), 0);
            } });
        } });
    }

    void sample(final String room, final int tries) {
        HashMap<String, Integer> s = Rooms.scan(this, tries == 0);
        if (s == null) {
            if (tries >= 6) { status = "No Wi-Fi scan came (Wi-Fi on? Android allows 4 scans in 2 minutes)"; v.invalidate(); return; }
            status = "Listening to the Wi-Fi…"; v.invalidate();
            h.postDelayed(new Runnable() { public void run() { sample(room, tries + 1); } }, 2500);
            return;
        }
        Rooms.learn(this, room, s);
        status = Rooms.pretty(room) + ": learnt from " + s.size() + " access points";
        v.invalidate();
    }

    void roomMenu(final String room) {
        final android.content.SharedPreferences p = Prefs.of(this);
        boolean focus = p.getBoolean("rmFocus_" + room, false);
        String app = p.getString("rmApp_" + room, "");
        PageView.pick(this, Rooms.pretty(room), new String[]{
                app.isEmpty() ? "Open an app when I unlock here…" : "Unlock opens: " + label(app) + " (change)",
                focus ? "Focus when I come in: on (turn off)" : "Focus when I come in (50 min)",
                "Forget this room"}, new Glass.Pick() { public void on(int w) {
            if (w == 0) pickApp(room);
            else if (w == 1) { p.edit().putBoolean("rmFocus_" + room, !p.getBoolean("rmFocus_" + room, false)).apply(); v.invalidate(); }
            else {
                ArrayList<Rooms.Sample> S = Rooms.samples(RoomsAct.this);
                for (int i = S.size() - 1; i >= 0; i--) if (S.get(i).room.equals(room)) S.remove(i);
                Rooms.save(RoomsAct.this, S);
                p.edit().remove("rmApp_" + room).remove("rmFocus_" + room).apply();
                v.invalidate();
            }
        } });
    }

    String label(String pkg) {
        if (pkg.equals("kitchen")) return "Kitchen";
        try { return String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0))); } catch (Throwable e) { return pkg; }
    }

    void pickApp(final String room) {
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> L = getPackageManager().queryIntentActivities(q, 0);
        final ArrayList<String[]> apps = new ArrayList<String[]>();
        apps.add(new String[]{"None", ""}); apps.add(new String[]{"Kitchen", "kitchen"});
        java.util.TreeMap<String, String> sorted = new java.util.TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        for (android.content.pm.ResolveInfo r : L) sorted.put(String.valueOf(r.loadLabel(getPackageManager())), r.activityInfo.packageName);
        for (Map.Entry<String, String> e : sorted.entrySet()) apps.add(new String[]{e.getKey(), e.getValue()});
        String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i)[0];
        PageView.pick(this, "Unlocking in the " + room + " opens", names, new Glass.Pick() { public void on(int w) {
            Prefs.of(RoomsAct.this).edit().putString("rmApp_" + room, apps.get(w)[1]).apply();
            v.invalidate();
        } });
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Places & outdoors"; }

        @Override float draw(Canvas c, float w) {
            Context x = getContext();
            float m = 16 * dp, y = header(c, "ROOM SENSE");
            ArrayList<Rooms.Sample> S = Rooms.samples(x);
            ArrayList<String> R = Rooms.rooms(S);
            y += 54 * dp;
            text(c, now == null ? "—" : Rooms.pretty((String) now[0]), m, y, 40, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, now == null ? (R.size() < 2 ? "TEACH TWO ROOMS OR MORE" : "NO SCAN YET") : "NOW · " + now[1] + " OF " + Math.min(Rooms.K, S.size()) + " NEIGHBOURS AGREE", m, y + 22 * dp, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
            y += 40 * dp;
            if (status != null) { y += 20 * dp; y = wrap(c, status, m, y, w - 2 * m, 14, Metro.ACCENT, false) - 14 * 1.3f * dp; }
            y += 20 * dp;
            solid(c, "I'M IN …", m, y, new Runnable() { public void run() { teach(); } });
            y += 60 * dp;
            if (S.size() >= 4) {
                Object[] cc = Rooms.crossCheck(S);
                int right = (Integer) cc[0], total = (Integer) cc[1];
                text(c, "LEAVE-ONE-OUT ACCURACY", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
                y += 30 * dp;
                text(c, total == 0 ? "—" : Math.round(100f * right / total) + " %", m, y, 28, 0xFFFFFFFF, Paint.Align.LEFT, false);
                text(c, right + " OF " + total + " SAMPLES TOLD RIGHT BY THE OTHERS", m + 90 * dp, y, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
                @SuppressWarnings("unchecked") HashMap<String, Integer> conf = (HashMap<String, Integer>) cc[2];
                for (Map.Entry<String, Integer> e : conf.entrySet()) {
                    String[] tf = e.getKey().split(">");
                    y += 20 * dp;
                    text(c, Rooms.pretty(tf[0]).toUpperCase(Locale.getDefault()) + " TAKEN FOR " + tf[1].toUpperCase(Locale.getDefault()) + " × " + e.getValue(), m, y, 10, 0xFFFF9E64, Paint.Align.LEFT, true);
                }
                y += 40 * dp;
            }
            text(c, "ROOMS · TAP FOR WHAT EACH DOES", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            android.content.SharedPreferences p = Prefs.of(x);
            for (final String r : R) {
                int n = 0; for (Rooms.Sample s : S) if (s.room.equals(r)) n++;
                y += 34 * dp;
                text(c, Rooms.pretty(r), m, y, 18, 0xFFFFFFFF, Paint.Align.LEFT, false);
                String app = p.getString("rmApp_" + r, "");
                String sub = n + (n == 1 ? " SAMPLE" : " SAMPLES") + (app.isEmpty() ? "" : " · OPENS " + label(app).toUpperCase(Locale.getDefault())) + (p.getBoolean("rmFocus_" + r, false) ? " · FOCUS" : "");
                text(c, sub, m, y + 16 * dp, 10, 0x77FFFFFF, Paint.Align.LEFT, true);
                tap(0, y - 24 * dp, w, y + 22 * dp, new Runnable() { public void run() { roomMenu(r); } });
                y += 10 * dp;
            }
            y += 30 * dp;
            y = wrap(c, "Teach each room 3 to 5 times, from different spots in it. Only at home; the samples stay on this phone.", m, y, w - 2 * m, 13, 0x77FFFFFF, false);
            return y;
        }
    }
}
