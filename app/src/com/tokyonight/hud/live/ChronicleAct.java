package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * The chronicle: any day you lived with the phone, as one readout (Chronicle has the data). The weather, the day's
 * numbers, the paths on a small map, the events, who you talked to (a tap opens their dossier) and the photos (a tap
 * opens one). Swipe sideways or tap the arrows for the day before or after; never past today. Opened from search
 * ("chronicle", "chronicle yesterday", "chronicle 3 dec") and from the "a year ago" tile.
 */
public class ChronicleAct extends Activity {
    V v; ScrollView sv;
    volatile Chronicle.Day d;
    int day;
    final HashMap<Long, Bitmap> thumbs = new HashMap<Long, Bitmap>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(getSharedPreferences("hud", MODE_PRIVATE));
        int today = People.day(System.currentTimeMillis());
        day = Math.min(today, getIntent().getIntExtra("day", today));
        v = new V(this);
        sv = new ScrollView(this); sv.setBackgroundColor(0xFF000000); sv.addView(v);
        setContentView(sv);
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
        if (checkSelfPermission(perm) != 0) requestPermissions(new String[]{perm}, 1);
        load();
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { load(); }

    void go(int delta) {
        int today = People.day(System.currentTimeMillis());
        int nd = Math.min(today, day + delta);
        if (nd == day) return;
        day = nd; d = null; thumbs.clear();
        sv.scrollTo(0, 0);
        v.invalidate();
        load();
    }

    void load() {
        final int want = day;
        final Context c = this;
        new Thread(new Runnable() { public void run() {
            final Chronicle.Day x = Chronicle.load(c, want);
            v.post(new Runnable() { public void run() { if (day == want) { d = x; v.requestLayout(); v.invalidate(); } } });
            if (x.wx == null) {
                final String w = Chronicle.weather(c, want);
                if (w != null) v.post(new Runnable() { public void run() { if (d == x) { x.wx = w; v.invalidate(); } } });
            }
            int px = Math.round(120 * getResources().getDisplayMetrics().density);
            for (final long id : x.photos) {
                final Bitmap bm = Chronicle.thumb(c, id, px);
                if (bm == null) continue;
                v.post(new Runnable() { public void run() { if (d == x) { thumbs.put(id, bm); v.invalidate(); } } });
            }
        } }).start();
    }

    void start(Intent i) { try { startActivity(i); } catch (Throwable t) { Metro.toast(this, "No app for that"); } }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final Path path = new Path();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float contentH;
        final GestureDetector gd;

        V(Context c) {
            super(c); dp = c.getResources().getDisplayMetrics().density; MetroShade.fonts(c);
            gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (a == null || Math.abs(vx) < 600 || Math.abs(b.getX() - a.getX()) < 80 * dp || Math.abs(vx) < 1.5f * Math.abs(vy)) return false;
                    go(vx > 0 ? -1 : 1);                                     // right: the day before
                    return true;
                }
                @Override public boolean onSingleTapUp(MotionEvent e) {
                    for (Object[] h : hits) if (((RectF) h[0]).contains(e.getX(), e.getY())) { MetroFx.haptic(V.this, MetroFx.TICK); ((Runnable) h[1]).run(); return true; }
                    return false;
                }
            });
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), Math.round(Math.max(contentH, getResources().getDisplayMetrics().heightPixels)));
        }

        @Override public boolean onTouchEvent(MotionEvent e) { return gd.onTouchEvent(e) || true; }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, int face) {
            q.setStyle(Paint.Style.FILL); q.setColor(col); q.setTextAlign(al); q.setTextSize(sz * dp);
            q.setTypeface(face == 0 ? MetroShade.mono(getContext()) : face == 1 ? MetroShade.light : MetroShade.semi);
            q.setLetterSpacing(face == 0 ? 0.12f : 0);
            c.drawText(s, x, y, q); q.setLetterSpacing(0);
        }

        String fit(String s, float w) {
            if (q.measureText(s) <= w) return s;
            int n = q.breakText(s, true, w - q.measureText("…"), null);
            return s.substring(0, Math.max(0, n)).trim() + "…";
        }

        float section(Canvas c, String s, float y, float W, float m) {
            y += 14 * dp;
            q.setStyle(Paint.Style.FILL); q.setColor(Metro.LINE); c.drawRect(m, y, W - m, y + Math.max(1, dp), q);
            y += 26 * dp;
            text(c, s, m, y, 10, Metro.ACCENT, Paint.Align.LEFT, 0);
            return y + 24 * dp;
        }

        void plate(Canvas c, RectF r, String label, boolean on) {
            Metro.ncShape(path, r.left, r.top, r.right, r.bottom, r.height() * 0.3f, 2 * dp, r.width() * 0.3f);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(on ? Metro.ACCENT : Metro.LINE); c.drawPath(path, q);
            text(c, label, r.centerX(), r.centerY() + 4 * dp, 11, on ? Metro.TEXT : Metro.DIM, Paint.Align.CENTER, 0);
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT, today = People.day(System.currentTimeMillis());
            hits.clear();
            text(c, "TN-HUD // CHRONICLE", m, y, 11, acc, Paint.Align.LEFT, 0);
            int ago = today - day;
            text(c, "\u25A6 YEAR", W - m, y, 11, acc, Paint.Align.RIGHT, 0);
            hits.add(new Object[]{new RectF(W - m - 90 * dp, y - 24 * dp, W, y + 12 * dp), new Runnable() { public void run() { start(new Intent(ChronicleAct.this, YearAct.class)); } }});
            text(c, ago == 0 ? "TODAY" : ago == 1 ? "YESTERDAY" : ago < 365 ? ago + " DAYS AGO" : (ago / 365) + (ago / 365 == 1 ? " YEAR AGO" : " YEARS AGO"), W - m, y + 20 * dp, 10, Metro.DIM, Paint.Align.RIGHT, 0);
            y += 46 * dp;
            String title = d != null ? d.title : new java.text.SimpleDateFormat("EEEE d MMMM yyyy", Locale.UK).format(new java.util.Date(Chronicle.start(day) + 3600000L));
            q.setTypeface(MetroShade.light); q.setTextSize(28 * dp);
            text(c, fit(title, W - 2 * m), m, y, 28, Metro.TEXT, Paint.Align.LEFT, 1);
            y += 20 * dp;
            float bw = (W - 2 * m - 10 * dp) / 2;
            RectF prev = new RectF(m, y, m + bw, y + 40 * dp), next = new RectF(W - m - bw, y, W - m, y + 40 * dp);
            plate(c, prev, "◀ DAY BEFORE", true);
            plate(c, next, "DAY AFTER ▶", day < today);
            hits.add(new Object[]{prev, new Runnable() { public void run() { go(-1); } }});
            if (day < today) hits.add(new Object[]{next, new Runnable() { public void run() { go(1); } }});
            y += 40 * dp;
            Chronicle.Day x = d;
            if (x == null) { text(c, "READING…", m, y + 40 * dp, 12, Metro.SUB, Paint.Align.LEFT, 0); return; }
            boolean any = false;
            if (x.wx != null) { y = section(c, "WEATHER", y, W, m); text(c, x.wx, m, y, 17, Metro.TEXT, Paint.Align.LEFT, 2); y += 10 * dp; any = true; }
            if (!x.numbers.isEmpty()) {
                y = section(c, "THE DAY", y, W, m);
                float cw = (W - 2 * m) / 2;
                for (int i = 0; i < x.numbers.size(); i++) {
                    float cx = m + (i % 2) * cw, cy = y + (i / 2) * 50 * dp;
                    text(c, x.numbers.get(i)[0], cx, cy, 10, Metro.DIM, Paint.Align.LEFT, 0);
                    text(c, x.numbers.get(i)[1], cx, cy + 24 * dp, 20, Metro.TEXT, Paint.Align.LEFT, 1);
                }
                y += ((x.numbers.size() + 1) / 2) * 50 * dp;
                any = true;
            }
            if (!x.tracks.isEmpty()) {
                y = section(c, "PATHS", y, W, m);
                double[] box = Tracker.box(x.tracks);
                RectF r = new RectF(m, y - 8 * dp, W - m, y - 8 * dp + (W - 2 * m) * 0.6f);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(Metro.LINE); c.drawRect(r, q);
                if (box != null) {
                    RectF in = new RectF(r); in.inset(12 * dp, 12 * dp);
                    q.setColor(acc); q.setStrokeWidth(2.5f * dp); q.setStrokeJoin(Paint.Join.ROUND); q.setStrokeCap(Paint.Cap.ROUND);
                    Tracker.draw(c, in, x.tracks, q, box);
                }
                y = r.bottom + 26 * dp;
                for (Tracker.Track t : x.tracks) {
                    long min = (t.end - t.start) / 60000;
                    text(c, t.kind + " · " + new java.text.SimpleDateFormat("HH:mm", Locale.UK).format(new java.util.Date(t.start)), m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
                    text(c, String.format(Locale.UK, "%.1f km · %s%s", t.km, min >= 60 ? min / 60 + " h " + min % 60 + " min" : min + " min", t.gain > 5 ? " · " + Math.round(t.gain) + " m up" : ""),
                            W - m, y, 13, Metro.TEXT, Paint.Align.RIGHT, 2);
                    y += 24 * dp;
                }
                any = true;
            }
            if (!x.events.isEmpty()) {
                y = section(c, "EVENTS", y, W, m);
                for (String[] e : x.events) {
                    text(c, e[0], m, y, 11, Metro.DIM, Paint.Align.LEFT, 0);
                    q.setTypeface(MetroShade.semi); q.setTextSize(15 * dp);
                    text(c, fit(e[1], W - 2 * m - 80 * dp), m + 80 * dp, y, 15, Metro.TEXT, Paint.Align.LEFT, 2);
                    y += 26 * dp;
                }
                any = true;
            }
            if (!x.people.isEmpty()) {
                y = section(c, "PEOPLE", y, W, m);
                for (final String[] p : x.people) {
                    float y0 = y - 18 * dp;
                    q.setTypeface(MetroShade.semi); q.setTextSize(16 * dp);
                    text(c, fit(p[0], W * 0.45f), m, y, 16, Metro.TEXT, Paint.Align.LEFT, 2);
                    q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(11 * dp);
                    text(c, fit(p[1].toUpperCase(Locale.getDefault()), W * 0.5f - m), W - m, y, 11, Metro.SUB, Paint.Align.RIGHT, 0);
                    hits.add(new Object[]{new RectF(0, y0, W, y + 8 * dp), new Runnable() { public void run() {
                        android.net.Uri u = People.byName(ChronicleAct.this, p[0]);
                        if (u == null) u = People.byNumber(ChronicleAct.this, p[0]);
                        if (u != null) People.open(ChronicleAct.this, u); else Metro.toast(ChronicleAct.this, p[0] + " isn't in your contacts");
                    } }});
                    y += 30 * dp;
                }
                any = true;
            }
            if (x.photoCount > 0) {
                y = section(c, "PHOTOS · " + x.photoCount, y, W, m);
                float gap = 6 * dp, cell = (W - 2 * m - 3 * gap) / 4;
                for (int i = 0; i < x.photos.size(); i++) {
                    final long id = x.photos.get(i);
                    RectF r = new RectF(m + (i % 4) * (cell + gap), y - 10 * dp + (i / 4) * (cell + gap), 0, 0);
                    r.right = r.left + cell; r.bottom = r.top + cell;
                    Bitmap bm = thumbs.get(id);
                    if (bm != null) {
                        float s = Math.max(cell / bm.getWidth(), cell / bm.getHeight());
                        float sw = cell / s, sh = cell / s;
                        android.graphics.Rect src = new android.graphics.Rect(Math.round((bm.getWidth() - sw) / 2), Math.round((bm.getHeight() - sh) / 2), Math.round((bm.getWidth() + sw) / 2), Math.round((bm.getHeight() + sh) / 2));
                        c.drawBitmap(bm, src, r, null);
                    } else { q.setStyle(Paint.Style.FILL); q.setColor(Metro.RULE); c.drawRect(r, q); }
                    hits.add(new Object[]{r, new Runnable() { public void run() {
                        start(new Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } }});
                }
                y += ((x.photos.size() + 3) / 4) * (cell + gap);
                if (x.photoCount > x.photos.size()) { y += 10 * dp; text(c, "+" + (x.photoCount - x.photos.size()) + " MORE IN THE GALLERY", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 6 * dp; }
                any = true;
            }
            if (!any) { y += 40 * dp; text(c, "NOTHING RECORDED THIS DAY", m, y, 12, Metro.DIM, Paint.Align.LEFT, 0); }
            y += 48 * dp;
            if (Math.abs(y - contentH) > dp) { contentH = y; requestLayout(); }
        }
    }
}
