package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;

/**
 * Year in pixels: the last twelve months, a row a month and a square a day, coloured by one layer at a time:
 * people (how many you called or who wrote), time with people (Social), photos taken, events, km walked, steps and
 * screen time (these two only for the 60 days Body keeps). Five shades from the layer's own quantiles; a day with
 * nothing is an empty outline, a day without data is not drawn. A tap on a day opens it in the chronicle. Opened
 * from the chronicle's header and from search ("year").
 */
public class YearAct extends Activity {
    static final String[] LAYERS = {"PEOPLE", "SOCIAL", "PHOTOS", "EVENTS", "WALKED", "STEPS", "SCREEN", "FOCUS"};
    static final String[] UNITS = {"people", "min with people", "photos", "events", "km", "steps", "min on screen", "min focused"};
    V v;
    int layer;
    volatile float[] vals;                                         // index i: day (today - 364 + i); NaN: no data
    int today;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(getSharedPreferences("hud", MODE_PRIVATE));
        today = People.day(System.currentTimeMillis());
        layer = Math.max(0, Math.min(LAYERS.length - 1, getSharedPreferences("hud", MODE_PRIVATE).getInt("yrLayer", 0)));
        v = new V(this); v.setBackgroundColor(0xFF000000);
        setContentView(v);
        load();
    }

    void load() {
        final int want = layer;
        vals = null; v.invalidate();
        final Context c = this;
        new Thread(new Runnable() { public void run() {
            float[] x;
            try { x = compute(c, want, today); } catch (Throwable t) { x = new float[365]; Arrays.fill(x, Float.NaN); }
            final float[] fx = x;
            v.post(new Runnable() { public void run() { if (layer == want) { vals = fx; v.invalidate(); } } });
        } }).start();
    }

    static float[] compute(Context c, int layer, int today) {
        float[] x = new float[365];
        int first = today - 364;
        long a = Chronicle.start(first), b = Chronicle.start(today + 1);
        switch (layer) {
            case 0: {                                                  // people: distinct numbers called or calling, and who wrote
                @SuppressWarnings("unchecked") HashSet<String>[] S = new HashSet[365];
                for (int i = 0; i < 365; i++) S[i] = new HashSet<String>();
                if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) {
                    Cursor q = null;
                    try {
                        q = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI, new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE,
                                android.provider.CallLog.Calls.DURATION, android.provider.CallLog.Calls.TYPE}, android.provider.CallLog.Calls.DATE + ">=?", new String[]{String.valueOf(a)}, null);
                        while (q != null && q.moveToNext()) {
                            if (q.getLong(2) <= 0 && q.getInt(3) != android.provider.CallLog.Calls.OUTGOING_TYPE) continue;
                            int i = People.day(q.getLong(1)) - first;
                            if (i >= 0 && i < 365) S[i].add("#" + People.numKey(q.getString(0)));
                        }
                    } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
                }
                synchronized (People.class) {
                    for (java.util.Map.Entry<String, People.Seen> e : People.msgs(c).entrySet()) {
                        String n = e.getKey().split("\u0001", 2)[0];
                        for (int d : e.getValue().days) { int i = d - first; if (i >= 0 && i < 365) S[i].add(n); }
                    }
                }
                for (int i = 0; i < 365; i++) x[i] = S[i].size();
                break;
            }
            case 1: { long[] m = Social.minutes(c, 365); for (int i = 0; i < 365; i++) x[i] = m[i]; break; }
            case 2: {
                String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
                if (c.checkSelfPermission(perm) != 0) { Arrays.fill(x, Float.NaN); break; }
                Cursor q = null;
                try {
                    q = c.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{android.provider.MediaStore.Images.Media.DATE_TAKEN},
                            android.provider.MediaStore.Images.Media.DATE_TAKEN + ">=? AND " + android.provider.MediaStore.Images.Media.DATE_TAKEN + "<?", new String[]{String.valueOf(a), String.valueOf(b)}, null);
                    while (q != null && q.moveToNext()) { int i = People.day(q.getLong(0)) - first; if (i >= 0 && i < 365) x[i]++; }
                } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
                break;
            }
            case 3: {
                if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) { Arrays.fill(x, Float.NaN); break; }
                Cursor q = null;
                try {
                    android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                    android.content.ContentUris.appendId(u, a); android.content.ContentUris.appendId(u, b);
                    q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, null);
                    while (q != null && q.moveToNext()) { if (q.getInt(1) != 0) continue; int i = People.day(q.getLong(0)) - first; if (i >= 0 && i < 365) x[i]++; }
                } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
                break;
            }
            case 4: {
                int oldest = Integer.MAX_VALUE;
                for (Tracker.Track t : Tracker.tracks(c)) {
                    int d = People.day(t.start); oldest = Math.min(oldest, d);
                    int i = d - first;
                    if (i >= 0 && i < 365 && !"RIDE".equals(t.kind)) x[i] += t.km;
                }
                for (int i = 0; i < 365 && first + i < oldest; i++) x[i] = Float.NaN;   // before the first path: no data
                break;
            }
            case 7: {                                                  // focus: the focus timer's log
                java.util.HashMap<Integer, Long> m = FocusTimer.perDay(FocusTimer.sessions(c));
                for (java.util.Map.Entry<Integer, Long> e : m.entrySet()) { int i = e.getKey() - first; if (i >= 0 && i < 365) x[i] = e.getValue(); }
                break;
            }
            default: {                                                 // steps or screen time: Body's 60-day history
                Arrays.fill(x, Float.NaN);
                int col = layer == 5 ? 3 : 4;
                for (String row : c.getSharedPreferences("hud", Context.MODE_PRIVATE).getString("bdHist", "").split(";")) {
                    String[] f = row.split(":");
                    if (f.length < 6) continue;
                    try {
                        int key = Integer.parseInt(f[0]);
                        Calendar k = Calendar.getInstance(); k.set(Calendar.YEAR, key / 1000); k.set(Calendar.DAY_OF_YEAR, key % 1000); k.set(Calendar.HOUR_OF_DAY, 12);
                        int i = Chronicle.dayOf(k) - first;
                        float val = Float.parseFloat(f[col]);
                        if (i >= 0 && i < 365 && val >= 0) x[i] = val;
                    } catch (Throwable ignored) { }
                }
            }
        }
        return x;
    }

    /** the cut points between the five shades: the quantiles of the days above 0 */
    static float[] cuts(float[] x) {
        ArrayList<Float> L = new ArrayList<Float>();
        for (float f : x) if (!Float.isNaN(f) && f > 0) L.add(f);
        if (L.isEmpty()) return new float[]{1, 1, 1, 1};
        java.util.Collections.sort(L);
        float[] q = new float[4];
        for (int i = 0; i < 4; i++) q[i] = L.get(Math.min(L.size() - 1, (int) ((i + 1) / 5f * L.size())));
        return q;
    }

    static int shade(float v, float[] q) { int s = 1; for (float c : q) if (v > c) s++; return s; }   // 1..5

    final class V extends View {
        final float dp; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); final Path path = new Path();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float downX, downY;
        int sel = -1;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al) {
            p.setStyle(Paint.Style.FILL); p.setColor(col); p.setTextAlign(al); p.setTextSize(sz * dp);
            p.setTypeface(MetroShade.mono(getContext())); p.setLetterSpacing(0.1f);
            c.drawText(s, x, y, p); p.setLetterSpacing(0);
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT;
            hits.clear();
            text(c, "TN-HUD // YEAR IN PIXELS", m, y, 11, acc, Paint.Align.LEFT);
            y += 22 * dp;
            // the layers as chips
            float cx = m;
            p.setTextSize(11 * dp);
            for (int i = 0; i < LAYERS.length; i++) {
                float w = p.measureText(LAYERS[i]) + 26 * dp;
                if (cx + w > W - m) { cx = m; y += 40 * dp; }
                RectF r = new RectF(cx, y, cx + w, y + 32 * dp);
                Metro.ncShape(path, r.left, r.top, r.right, r.bottom, r.height() * 0.3f, 2 * dp, r.width() * 0.3f);
                p.setStyle(Paint.Style.FILL); p.setColor(i == layer ? acc : 0xFF000000); c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(i == layer ? acc : Metro.LINE); c.drawPath(path, p);
                text(c, LAYERS[i], r.centerX(), r.centerY() + 4 * dp, 11, i == layer ? MetroIcons.on(acc) : Metro.SUB, Paint.Align.CENTER);
                final int li = i;
                hits.add(new Object[]{r, new Runnable() { public void run() { layer = li; sel = -1; getSharedPreferences("hud", MODE_PRIVATE).edit().putInt("yrLayer", li).apply(); load(); } }});
                cx += w + 8 * dp;
            }
            y += 60 * dp;
            float[] x = vals;
            if (x == null) { text(c, "READING…", m, y, 12, Metro.SUB, Paint.Align.LEFT); return; }
            float[] q = cuts(x);
            // a row a month, a square a day
            float lab = 34 * dp, gap = Math.max(1, 1.5f * dp), cell = (W - 2 * m - lab - 30 * gap) / 31;
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(Chronicle.start(today - 364) + 3600000L);
            k.set(Calendar.DAY_OF_MONTH, 1);
            int first = today - 364;
            float total = 0; int days = 0, best = -1;
            for (int row = 0; row < 13; row++) {
                int month = k.get(Calendar.MONTH), len = k.getActualMaximum(Calendar.DAY_OF_MONTH);
                boolean any = false;
                for (int dd = 0; dd < len; dd++) {
                    Calendar kd = (Calendar) k.clone(); kd.set(Calendar.DAY_OF_MONTH, dd + 1); kd.set(Calendar.HOUR_OF_DAY, 12);
                    final int day = Chronicle.dayOf(kd), i = day - first;
                    if (i < 0 || i >= 365) continue;
                    any = true;
                    float v0 = x[i];
                    RectF r = new RectF(m + lab + dd * (cell + gap), y, m + lab + dd * (cell + gap) + cell, y + cell);
                    if (Float.isNaN(v0)) continue;
                    total += v0; days++;
                    if (best < 0 || v0 > x[best]) best = i;
                    if (v0 <= 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, 0.7f * dp)); p.setColor(Metro.RULE); c.drawRect(r, p); }
                    else { p.setStyle(Paint.Style.FILL); p.setColor((acc & 0xFFFFFF) | (new int[]{0x33, 0x55, 0x88, 0xBB, 0xFF}[shade(v0, q) - 1] << 24)); c.drawRect(r, p); }
                    if (i == sel) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, 1.5f * dp)); p.setColor(Metro.TEXT); c.drawRect(r, p); }
                    if (day == today) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(acc); c.drawRect(r.left - 2 * dp, r.top - 2 * dp, r.right + 2 * dp, r.bottom + 2 * dp, p); }
                    RectF hit = new RectF(r); hit.inset(-gap, -gap);
                    hits.add(new Object[]{hit, new Runnable() { public void run() {
                        if (sel == day - (today - 364)) startActivity(new Intent(YearAct.this, ChronicleAct.class).putExtra("day", day));   // the second tap opens it
                        else { sel = day - (today - 364); invalidate(); }
                    } }});
                }
                if (any) {
                    text(c, new java.text.DateFormatSymbols(Locale.UK).getShortMonths()[month].toUpperCase(Locale.UK), m, y + cell - 1 * dp, 9, Metro.DIM, Paint.Align.LEFT);
                    y += cell + 4 * gap;
                }
                k.add(Calendar.MONTH, 1);
                if (Chronicle.dayOf(k) > today) break;
            }
            // the legend, the selected day and the sums
            y += 18 * dp;
            text(c, "LESS", m, y + 9 * dp, 9, Metro.DIM, Paint.Align.LEFT);
            for (int s = 0; s < 5; s++) { p.setStyle(Paint.Style.FILL); p.setColor((acc & 0xFFFFFF) | (new int[]{0x33, 0x55, 0x88, 0xBB, 0xFF}[s] << 24)); c.drawRect(m + 40 * dp + s * 16 * dp, y, m + 52 * dp + s * 16 * dp, y + 12 * dp, p); }
            text(c, "MORE", m + 40 * dp + 5 * 16 * dp + 4 * dp, y + 9 * dp, 9, Metro.DIM, Paint.Align.LEFT);
            y += 40 * dp;
            if (sel >= 0 && sel < 365 && !Float.isNaN(x[sel])) {
                String d = new java.text.SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(new java.util.Date(Chronicle.start(today - 364 + sel) + 3600000L)).toUpperCase(Locale.UK);
                text(c, d, m, y, 11, Metro.TEXT, Paint.Align.LEFT);
                text(c, fmt(x[sel]) + " " + UNITS[layer].toUpperCase(Locale.UK) + " · TAP AGAIN TO OPEN", m, y + 20 * dp, 10, Metro.SUB, Paint.Align.LEFT);
                y += 48 * dp;
            }
            if (days > 0) {
                text(c, "AVERAGE " + fmt(total / days) + " " + UNITS[layer].toUpperCase(Locale.UK) + " A DAY", m, y, 10, Metro.SUB, Paint.Align.LEFT);
                if (best >= 0 && x[best] > 0) text(c, "PEAK " + fmt(x[best]) + " · " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(Chronicle.start(today - 364 + best) + 3600000L)).toUpperCase(Locale.UK), m, y + 20 * dp, 10, Metro.SUB, Paint.Align.LEFT);
                if (layer == 5 || layer == 6) text(c, "ONLY THE LAST 60 DAYS ARE KEPT FOR THIS LAYER", m, y + 40 * dp, 9, Metro.DIM, Paint.Align.LEFT);
                if (layer == 0) text(c, "MESSAGES COUNT FROM WHEN TN-HUD STARTED KEEPING THEM", m, y + 40 * dp, 9, Metro.DIM, Paint.Align.LEFT);
            } else text(c, "NO DATA FOR THIS LAYER YET", m, y, 10, Metro.DIM, Paint.Align.LEFT);
        }

        String fmt(float f) { return f >= 100 || f == Math.round(f) ? String.format(Locale.UK, "%,d", Math.round(f)) : String.format(Locale.UK, "%.1f", f); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); return true; }
            if (e.getAction() == MotionEvent.ACTION_UP && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * dp)
                for (Object[] h : hits) if (((RectF) h[0]).contains(e.getX(), e.getY())) { MetroFx.haptic(this, MetroFx.TICK); ((Runnable) h[1]).run(); return true; }
            return true;
        }
    }
}
