package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The morning boot: on the first unlock of the day (from 04:00) start opens behind a second and a half of terminal
 * boot lines carrying the day's real numbers: last night's sleep, the next alarm, the battery, the weather link,
 * the messages queued overnight and the first event, each with OK or a warning, then ALL SYSTEMS NOMINAL (or how
 * many warnings) and start decodes in. A tap skips it. Never with reduce motion; Settings › Look › Morning boot
 * turns it off (pref msBoot).
 */
final class Boot extends View {
    static final int OK = 0xFF9ECE6A, WARN = 0xFFE0AF68, BAD = 0xFFF7768E;

    /** from the unlock (Day.unlocked): the next time start shows, it boots */
    static void arm(Context c) { if (c.getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("msBoot", true)) c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putString("btDay", Day.today()).apply(); }

    /** start is showing: boot when armed for today and not booted yet */
    static void maybe(HudLauncher l, FrameLayout root) {
        SharedPreferences p = l.getSharedPreferences("hud", Context.MODE_PRIVATE);
        String t = Day.today();
        if (!t.equals(p.getString("btDay", "")) || t.equals(p.getString("btShown", ""))) return;
        p.edit().putString("btShown", t).apply();
        if (!p.getBoolean("msBoot", true) || Metro.calm(l)) return;
        Boot b = new Boot(l, lines(l));
        root.addView(b, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** {label, value, status, colour} */
    static ArrayList<Object[]> lines(Context c) {
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        HudRenderer.Data d = HudBus.data;
        float sleep = p.getFloat("bdSleepLast", -1);
        if (sleep > 0) L.add(row("SLEEP", Math.round(sleep) / 60 + "H" + String.format(Locale.ROOT, "%02d", Math.round(sleep) % 60), sleep >= 7 * 60 ? "OK" : sleep >= 6 * 60 ? "LOW" : "DEBT", sleep >= 7 * 60 ? OK : sleep >= 6 * 60 ? WARN : BAD));
        long al = Moments.nextAlarm(c);
        L.add(al > 0 ? row("ALARM", "NEXT " + Day.hm(al), "ARMED", OK) : row("ALARM", "NONE SET", "--", WARN));
        if (d != null && d.battery >= 0) L.add(row("POWER", d.battery + " %" + (d.charging ? " CHG" : ""), d.battery >= 40 || d.charging ? "OK" : "LOW", d.battery >= 40 || d.charging ? OK : d.battery >= 20 ? WARN : BAD));
        if (d != null && !Float.isNaN(d.wxTemp)) L.add(row("WEATHER LINK", Math.round(d.wxTemp) + "°" + (!Float.isNaN(d.wxLo) && !Float.isNaN(d.wxHi) ? " · " + Math.round(d.wxLo) + "–" + Math.round(d.wxHi) + "°" : ""), "OK", OK));
        else L.add(row("WEATHER LINK", "NO SIGNAL", "RETRY", WARN));
        String ov = Day.overnight(c);
        L.add(row("MSG QUEUE", ov.startsWith("NO ") ? "EMPTY" : ov, ov.startsWith("NO ") ? "OK" : "QUEUED", ov.startsWith("NO ") ? OK : Metro.ACCENT));
        String ev = d == null ? null : Day.firstEvent(d, 0);
        L.add(row("CALENDAR", ev == null ? "CLEAR" : ev, "OK", OK));
        int warn = 0; for (Object[] o : L) if ((Integer) o[3] == WARN || (Integer) o[3] == BAD) warn++;
        L.add(row(warn == 0 ? "ALL SYSTEMS NOMINAL" : warn + (warn == 1 ? " WARNING" : " WARNINGS") + " · BOOTING ANYWAY", "", "", warn == 0 ? OK : WARN));
        return L;
    }

    static Object[] row(String a, String b, String s, int col) { return new Object[]{a, b, s, col}; }

    final ArrayList<Object[]> L;
    final long t0 = SystemClock.uptimeMillis();
    final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
    long endAt = -1;
    static final long LINE = 150, HOLD = 350, FADE = 260;

    Boot(Context c, ArrayList<Object[]> L) {
        super(c); this.L = L; dp = c.getResources().getDisplayMetrics().density;
        q.setTypeface(MetroShade.mono(c));
        setClickable(true);
    }

    @Override public boolean onTouchEvent(MotionEvent e) { if (e.getAction() == MotionEvent.ACTION_DOWN && endAt < 0) endAt = SystemClock.uptimeMillis(); return true; }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis(), t = now - t0;
        long total = L.size() * LINE + HOLD;
        if (endAt < 0 && t >= total) endAt = now;
        float fade = endAt < 0 ? 1 : 1 - Math.min(1, (now - endAt) / (float) FADE);
        if (fade <= 0) { post(new Runnable() { public void run() { if (getParent() != null) ((FrameLayout) getParent()).removeView(Boot.this); } }); return; }
        int a = Math.round(fade * 255);
        c.drawColor((Math.round(fade * 0xF2) << 24));
        float m = 18 * dp, y = getHeight() * 0.28f, W = getWidth();
        q.setTextAlign(Paint.Align.LEFT); q.setLetterSpacing(0.08f);
        q.setTextSize(11 * dp); q.setColor(alpha(Metro.ACCENT, a));
        Calendar k = Calendar.getInstance();
        c.drawText("TN-HUD // COLD BOOT · " + new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(k.getTime()).toUpperCase(Locale.UK), m, y, q);
        y += 30 * dp;
        q.setTextSize(12 * dp);
        int shown = (int) Math.min(L.size(), t / LINE + 1);
        for (int i = 0; i < shown; i++) {
            Object[] o = L.get(i);
            String lab = (String) o[0], val = (String) o[1], st = (String) o[2];
            float part = i == shown - 1 && t < L.size() * LINE ? Math.min(1, (t - i * LINE) / (float) (LINE * 0.8f)) : 1;
            boolean last = i == L.size() - 1;
            if (last) {
                q.setColor(alpha((Integer) o[3], a));
                c.drawText(lab.substring(0, Math.round(lab.length() * part)), m, y + 8 * dp, q);
                break;
            }
            String head = lab + " ";
            float dots = W * 0.42f;
            StringBuilder b = new StringBuilder(head);
            while (q.measureText(b.toString()) < dots) b.append('.');
            String full = b + " " + val;
            String vis = full.substring(0, Math.max(0, Math.min(full.length(), Math.round(full.length() * part))));
            float maxW = W - 2 * m - q.measureText("  [ QUEUED ]");
            while (vis.length() > 1 && q.measureText(vis) > maxW) vis = vis.substring(0, vis.length() - 2) + "…";
            q.setColor(alpha(Metro.SUB, a));
            c.drawText(vis, m, y, q);
            if (part >= 1 && !st.isEmpty()) {
                q.setTextAlign(Paint.Align.RIGHT); q.setColor(alpha((Integer) o[3], a));
                c.drawText("[ " + st + " ]", W - m, y, q);
                q.setTextAlign(Paint.Align.LEFT);
            }
            y += 22 * dp;
        }
        if ((t / 400) % 2 == 0 && endAt < 0) { q.setColor(alpha(Metro.ACCENT, a)); c.drawRect(m, y + 14 * dp, m + 8 * dp, y + 16 * dp, q); }   // the cursor
        postInvalidateOnAnimation();
    }

    static int alpha(int col, int a) { return (col & 0xFFFFFF) | (a << 24); }
}
