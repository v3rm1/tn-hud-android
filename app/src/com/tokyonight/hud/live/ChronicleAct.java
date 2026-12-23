package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * The chronicle: any day you lived with the phone, as one readout (Chronicle has the data). The weather, the day's
 * numbers, the paths on a small map, the events, who you talked to (a tap opens their dossier) and the photos (a tap
 * opens one). Swipe sideways or tap the arrows for the day before or after; never past today. PLAY THE DAY plays it
 * back in 20 seconds: the clock runs from the first thing to the last, the paths draw themselves on the map and the
 * events, calls, photos and walks appear as their time comes. Opened from search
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
        Metro.loadAccent(Prefs.of(this));
        int today = Days.day(System.currentTimeMillis());
        day = Math.min(today, getIntent().getIntExtra("day", today));
        v = new V(this);
        sv = new ScrollView(this); sv.setBackgroundColor(0xFF000000); sv.addView(v);
        setContentView(SubAppChrome.deckFrame(this, "CHRONICLE", Metro.ACCENT, sv));
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
        if (checkSelfPermission(perm) != 0) requestPermissions(new String[]{perm}, 1);
        load();
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { load(); }

    long playAt = -1;                                              // when playing back started (uptime); -1 not playing
    static final long PLAY_MS = 20000;

    void go(int delta) {
        playAt = -1;
        int today = Days.day(System.currentTimeMillis());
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

    final class V extends HudView {
        final GestureDetector gd;

        V(Context c) {
            super(c);
            gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (a == null || PageSwipe.isEdge(a.getRawX(), getResources().getDisplayMetrics().widthPixels, dp)) return false;
                    if (Math.abs(vx) < 550 || Math.abs(b.getX() - a.getX()) < PageSwipe.SWIPE_DP * dp || Math.abs(vx) < 1.5f * Math.abs(vy)) return false;
                    MetroFx.haptic(V.this, MetroFx.TICK);
                    go(vx > 0 ? -1 : 1);                                     // right: the day before
                    return true;
                }
                @Override public boolean onSingleTapUp(MotionEvent e) { return tap(e.getX(), e.getY()); }
            });
        }

        @Override public boolean onTouchEvent(MotionEvent e) { return gd.onTouchEvent(e) || true; }

        /** the play-back: a plate to start it, and while playing (and after) the map with the paths so far, the clock and
         *  the latest moments; returns the y under it */
        float play(Canvas c, Chronicle.Day x, float y, float W, float m) {
            y += 16 * dp;
            float gap = 6 * dp;
            float thirdW = (W - 2 * m - 2 * gap) / 3f;
            RectF pr = new RectF(m, y, m + thirdW, y + 40 * dp);
            RectF br = new RectF(pr.right + gap, y, pr.right + gap + thirdW, y + 40 * dp);
            RectF exr = new RectF(br.right + gap, y, W - m, y + 40 * dp);
            long now = android.os.SystemClock.uptimeMillis();
            boolean playing = playAt >= 0 && now - playAt < PLAY_MS, played = playAt >= 0;
            plateLine(c, pr, playing ? "\u25A0 STOP" : played ? "\u25B6 AGAIN" : "\u25B6 PLAY", true);
            plateLine(c, br, "DAILY BRIEF", false);
            plateLine(c, exr, "\u203a OBSIDIAN", false);
            hits.add(new Object[]{pr, new Runnable() { public void run() {
                long n2 = android.os.SystemClock.uptimeMillis();
                playAt = playAt >= 0 && n2 - playAt < PLAY_MS ? -1 : n2; invalidate();
            } }});
            hits.add(new Object[]{br, new Runnable() { public void run() {
                startActivity(new Intent(ChronicleAct.this, BriefAct.class));
            } }});
            hits.add(new Object[]{exr, new Runnable() { public void run() {
                StringBuilder sb = new StringBuilder("Chronicle (").append(x.moments.size()).append(" moments, ").append(x.tracks.size()).append(" walks");
                if (x.wx != null && !x.wx.isEmpty()) sb.append(", ").append(x.wx);
                sb.append(")");
                Metro.toast(ChronicleAct.this, Integrations.appendDaily(ChronicleAct.this, sb.toString()));
            } }});
            y += 46 * dp;
            float qW = (W - 2 * m - 3 * gap) / 4f;
            String[] qLab = {"WEEK", "WEEKEND", "YEAR", "TRIP"};
            final Class<?>[] qCls = {WeekAheadAct.class, WeekendAct.class, YearAct.class, TripAct.class};
            for (int i = 0; i < 4; i++) {
                RectF qr = new RectF(m + i * (qW + gap), y, m + i * (qW + gap) + qW, y + 32 * dp);
                plateLine(c, qr, qLab[i], false);
                final Class<?> cls = qCls[i];
                hits.add(new Object[]{qr, new Runnable() { public void run() { startActivity(new Intent(ChronicleAct.this, cls)); } }});
            }
            y += 34 * dp;
            if (!played) return y;
            long a = Long.MAX_VALUE, b = 0;
            for (Object[] o : x.moments) { long t = (Long) o[0]; a = Math.min(a, t); b = Math.max(b, t); }
            for (Tracker.Track t : x.tracks) { a = Math.min(a, t.start); b = Math.max(b, t.end); }
            long d0 = Days.start(x.day), d1 = Days.start(x.day + 1) - 60000;
            a = Math.max(d0, a - 20 * 60000L); b = Math.min(d1, b + 20 * 60000L);
            if (b - a < 2 * 3600000L) { long mid = (a + b) / 2; a = Math.max(d0, mid - 3600000L); b = Math.min(d1, mid + 3600000L); }
            float p = playing ? (now - playAt) / (float) PLAY_MS : 1f;
            long t = a + (long) ((b - a) * p);
            // the map: the paths up to t
            RectF r = new RectF(m, y + 12 * dp, W - m, y + 12 * dp + (W - 2 * m) * 0.62f);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(Metro.LINE); c.drawRect(r, q);
            if (!x.tracks.isEmpty()) {
                double[] box = Tracker.box(x.tracks);
                java.util.ArrayList<Tracker.Track> sofar = new java.util.ArrayList<Tracker.Track>();
                for (Tracker.Track tr : x.tracks) {
                    if (tr.start > t) continue;
                    Tracker.Track part = new Tracker.Track();
                    for (double[] pt : tr.pts) { if (pt[0] > t) break; part.pts.add(pt); }
                    if (part.pts.size() > 1) sofar.add(part);
                }
                if (box != null) {
                    RectF in = new RectF(r); in.inset(12 * dp, 12 * dp);
                    boolean useMap = MapTiles.enabled(ChronicleAct.this);
                    if (useMap) {
                        double[] ex = Tracker.extent(in, box);
                        MapTiles.draw(ChronicleAct.this, c, r, ex, new Runnable() { public void run() { postInvalidate(); } });
                    }
                    q.setStyle(Paint.Style.STROKE);
                    q.setColor((Metro.ACCENT & 0xFFFFFF) | 0x44000000); q.setStrokeWidth(2 * dp); q.setStrokeCap(Paint.Cap.ROUND); q.setStrokeJoin(Paint.Join.ROUND);
                    Tracker.draw(c, in, x.tracks, q, box);                  // the whole day faint
                    q.setColor(Metro.ACCENT); q.setStrokeWidth(3 * dp);
                    if (!sofar.isEmpty()) Tracker.draw(c, in, sofar, q, box);   // up to now bright
                    RectF mt = new RectF(r.right - 56 * dp, r.top + 6 * dp, r.right - 6 * dp, r.top + 26 * dp);
                    q.setStyle(Paint.Style.FILL); q.setColor(0xCC000000); c.drawRect(mt, q);
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(useMap ? Metro.ACCENT : Metro.LINE); c.drawRect(mt, q);
                    text(c, useMap ? "MAP" : "TOPO", mt.centerX(), mt.centerY() + 3.6f * dp, 10f, useMap ? Metro.ACCENT : Metro.SUB, Paint.Align.CENTER, 0);
                    hits.add(new Object[]{mt, new Runnable() { public void run() {
                        boolean on = MapTiles.toggle(ChronicleAct.this);
                        Metro.toast(ChronicleAct.this, on ? "Map: Dark OSM" : "Map: Topo lines");
                        invalidate();
                    } }});
                }
            }
            String clock = Days.hm(t);
            text(c, clock, r.left + 12 * dp, r.top + 40 * dp, 30, Metro.TEXT, Paint.Align.LEFT, 1);
            q.setStyle(Paint.Style.FILL); q.setColor(Metro.RULE); c.drawRect(r.left, r.bottom - 3 * dp, r.right, r.bottom, q);
            q.setColor(Metro.ACCENT); c.drawRect(r.left, r.bottom - 3 * dp, r.left + r.width() * p, r.bottom, q);
            y = r.bottom + 24 * dp;
            int shown = 0;                                              // the latest moments, newest first
            for (int i = x.moments.size() - 1; i >= 0 && shown < 4; i--) {
                Object[] o = x.moments.get(i);
                long mt = (Long) o[0];
                if (mt > t) continue;
                boolean fresh = t - mt < (b - a) / 12;
                String hm = Days.hm(mt);
                text(c, hm + "  " + o[1], m, y, 10, fresh ? Metro.ACCENT : Metro.DIM, Paint.Align.LEFT, 0);
                q.setTypeface(MetroShade.semi); q.setTextSize(14 * dp);
                text(c, fit((String) o[2], W - 2 * m - 130 * dp), m + 130 * dp, y, 14, fresh ? Metro.TEXT : Metro.SUB, Paint.Align.LEFT, 2);
                y += 24 * dp; shown++;
            }
            if (shown == 0) { text(c, "THE DAY BEGINS\u2026", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 24 * dp; }
            if (playing) postInvalidateOnAnimation();
            return y;
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT, today = Days.day(System.currentTimeMillis());
            hits.clear();
            int ago = today - day;
            text(c, "\u25A6 YEAR", W - m, y, 11, acc, Paint.Align.RIGHT, 0);
            hits.add(new Object[]{new RectF(W - m - 90 * dp, y - 24 * dp, W, y + 12 * dp), new Runnable() { public void run() { start(new Intent(ChronicleAct.this, YearAct.class)); } }});
            text(c, ago == 0 ? "TODAY" : ago == 1 ? "YESTERDAY" : ago < 365 ? ago + " DAYS AGO" : (ago / 365) + (ago / 365 == 1 ? " YEAR AGO" : " YEARS AGO"), W - m, y + 20 * dp, 10, Metro.DIM, Paint.Align.RIGHT, 0);
            y += 46 * dp;
            String title = d != null ? d.title : new java.text.SimpleDateFormat("EEEE d MMMM yyyy", Locale.UK).format(new java.util.Date(Days.start(day) + 3600000L));
            float tsz = 28;                                                              // a long date steps down in size before it is cut
            q.setTypeface(MetroShade.light);
            while (tsz > 20) { q.setTextSize(tsz * dp); if (q.measureText(title) <= W - 2 * m) break; tsz -= 1; }
            q.setTextSize(tsz * dp);
            text(c, fit(title, W - 2 * m), m, y, tsz, Metro.TEXT, Paint.Align.LEFT, 1);
            y += 20 * dp;
            float bw = (W - 2 * m - 10 * dp) / 2;
            RectF prev = new RectF(m, y, m + bw, y + 40 * dp), next = new RectF(W - m - bw, y, W - m, y + 40 * dp);
            plateLine(c, prev, "◀ DAY BEFORE", true);
            plateLine(c, next, "DAY AFTER ▶", day < today);
            hits.add(new Object[]{prev, new Runnable() { public void run() { go(-1); } }});
            if (day < today) hits.add(new Object[]{next, new Runnable() { public void run() { go(1); } }});
            y += 40 * dp;
            Chronicle.Day x = d;
            if (x == null) { text(c, "READING…", m, y + 40 * dp, 12, Metro.SUB, Paint.Align.LEFT, 0); return; }
            boolean any = false;
            if (!x.tracks.isEmpty() || x.moments.size() >= 2) y = play(c, x, y, W, m);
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
                    text(c, t.kind + " · " + Days.hm(t.start), m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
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
                        start(Postcard.view(ChronicleAct.this, android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)));   // Samsung Gallery
                    } }});
                }
                y += ((x.photos.size() + 3) / 4) * (cell + gap);
                if (x.photoCount > x.photos.size()) { y += 10 * dp; text(c, "+" + (x.photoCount - x.photos.size()) + " MORE IN THE GALLERY", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 6 * dp; }
                any = true;
            }
            if (!any) {
                y += 28 * dp;
                text(c, "NOTHING RECORDED THIS DAY", m, y, 11, Metro.DIM, Paint.Align.LEFT, 0);
                y += 16 * dp;
                RectF yr = new RectF(m, y, m + 168 * dp, y + 36 * dp);
                plateLine(c, yr, "\u2190 VIEW YESTERDAY", true);
                hits.add(new Object[]{yr, new Runnable() { public void run() { go(-1); } }});
                y += 40 * dp;
            }
            y += 48 * dp;
            fitHeight(foldEnd(y));
        }
    }
}
