package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** The next trip (Trips): the brief, holidays there, your travel apps, and the packing list (tap to tick, hold to delete, + ADD). */
public class TripAct extends Activity {
    V v;
    volatile boolean loading;
    String brief; ArrayList<String> hols = new ArrayList<String>(); ArrayList<String[]> apps = new ArrayList<String[]>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(SubAppChrome.deckFrame(this, "TRIP", Metro.ACCENT, sv));
        load(false);
    }

    void load(final boolean look) {
        if (loading) return;
        loading = true; v.invalidate();
        Bg.thread(new Runnable() { public void run() {
            if (look || Trips.next(TripAct.this) == null) { Prefs.of(TripAct.this).edit().remove("trDay").apply(); Trips.daily(TripAct.this); }
            Trips.Trip t = Trips.next(TripAct.this);
            String b = null; ArrayList<String> h = new ArrayList<String>(); ArrayList<String[]> a = new ArrayList<String[]>();
            if (t != null) {
                if (Trips.wx(TripAct.this) == null) Trips.weather(TripAct.this, t);
                Trips.packing(TripAct.this, t);
                a = Trips.apps(TripAct.this);
                h = Trips.holidays(TripAct.this, t);
                final ArrayList<String> fh = h; final ArrayList<String[]> fa = a;
                runOnUiThread(new Runnable() { public void run() { hols = fh; apps = fa; v.requestLayout(); v.invalidate(); } });
                b = Trips.brief(TripAct.this, t);                       // the slow part: the guide and the model
            }
            final String fb = b;
            runOnUiThread(new Runnable() { public void run() { loading = false; brief = fb; v.requestLayout(); v.invalidate(); } });
        } }).start();
    }

    void add() {
        final Trips.Trip t = Trips.next(this);
        if (t == null) return;
        Glass gl = new Glass(this, true, null);
        final android.widget.EditText e = gl.field("");
        e.setSingleLine(true); Metro.shrinkable(e); e.setHint("camera, book\u2026");
        gl.sheet("Add (and bring it next time too)", "PACKING", gl.padded(e), new String[]{"Cancel", "Add"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 1) {
                    for (String s : e.getText().toString().split(",")) Trips.addMine(TripAct.this, t, s);
                    v.requestLayout(); v.invalidate();
                }
            }
        }).show();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final DeckCards cards = new DeckCards();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float drawnH; long downAt; float dx, dy;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), (int) Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        ArrayList<String> wrap(String s, float w, float sz, boolean mono) {
            q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp);
            ArrayList<String> L = new ArrayList<String>(); StringBuilder cur = new StringBuilder();
            for (String word : s.split(" ")) {
                String t = cur.length() == 0 ? word : cur + " " + word;
                if (q.measureText(t) > w && cur.length() > 0) { L.add(cur.toString()); cur = new StringBuilder(word); } else { cur = new StringBuilder(t); }
            }
            if (cur.length() > 0) L.add(cur.toString());
            return L;
        }

        final android.graphics.Path cp = new android.graphics.Path();
        float chip(Canvas c, String s, float x, float y, boolean primary, Object act) { s = Calm.say(s);
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 24 * dp, y + 34 * dp);
            Metro.under(cp, r.left, r.right, r.bottom);                 // the chamfered button every other page uses
            q.setStyle(primary ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(primary ? Metro.ACCENT : Metro.SUB); c.drawPath(cp, q);
            text(c, s, x + 12 * dp, y + 22 * dp, 12, primary ? Metro.ACCENT : Metro.BRIGHT, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 18 * dp;
            int acc = Metro.ACCENT, dim = Metro.DIM;
            long trSaved = Prefs.lng(getContext(), "trSavedAt", 0);
            if (trSaved > 0 && !loading) {
                text(c, "CACHED " + Ops.dur(Math.max(60000L, System.currentTimeMillis() - trSaved)).toUpperCase(Locale.ROOT) + " AGO", w - m, y, 10, dim, Paint.Align.RIGHT, true);
            }
            if (brief != null && !brief.isEmpty() && !loading && trSaved == 0) Prefs.of(getContext()).edit().putLong("trSavedAt", System.currentTimeMillis()).apply();
            Context cx = getContext();
            Trips.Trip t = Trips.next(cx);
            y += 48 * dp;
            if (t == null) {
                text(c, loading ? "reading your calendar…" : "no trip in the next 3 weeks", m, y, 24, Metro.BRIGHT, Paint.Align.LEFT, false); y += 26 * dp;
                for (String s : wrap("A trip is a multi-day all-day event, or one that looks like travel: a flight, a train, a hotel, “to Oslo”.", w - 2 * m, 13, false)) {
                    text(c, s, m, y, 13, dim, Paint.Align.LEFT, false);
                    y += 18 * dp;
                }
                y += 10 * dp;
                if (!loading) chip(c, "LOOK AGAIN", m, y, false, "look");
                drawnH = y + 60 * dp;
                return;
            }
            for (String s : wrap(t.dest, w - 2 * m, 34, false)) { text(c, s, m, y, 34, Metro.BRIGHT, Paint.Align.LEFT, false); y += 38 * dp; }
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK);
            int in = t.start - Days.day(System.currentTimeMillis());
            String when = f.format(new java.util.Date(t.start * 86400000L + 43200000L)) + " – " + f.format(new java.util.Date(t.end * 86400000L + 43200000L))
                    + " · " + Trips.nights(t) + " nights" + (in > 1 ? " · in " + in + " days" : in == 1 ? " · tomorrow" : in <= 0 ? " · now" : "");
            text(c, when.toUpperCase(Locale.UK), m, y, 11, acc, Paint.Align.LEFT, true); y += 18 * dp;
            String wl = Trips.wxLine(cx), pl = Trips.plug(t.cc);
            String facts = (wl == null ? "forecast 16 days ahead" : wl) + (t.cc == null ? "" : " · " + new Locale("", t.cc).getDisplayCountry(Locale.UK))
                    + (pl != null && !pl.equals(Trips.plug(Holidays.home(cx))) ? " · plug " + pl : "") + (t.work ? " · work" : "");
            text(c, facts.toUpperCase(Locale.UK), m, y, 11, dim, Paint.Align.LEFT, true); y += 28 * dp;

            // ---- the brief
            y = cards.next(c, y, w, m, dp, q);
            if (brief != null && !brief.isEmpty()) {
                for (String ln : brief.split("\n")) {
                    for (String s : wrap(ln, w - 2 * m, 15, false)) { text(c, s, m, y, 15, Metro.TEXT, Paint.Align.LEFT, false); y += 20 * dp; }
                    y += 4 * dp;
                }
                text(c, Ask.on(cx) ? "FROM WIKIVOYAGE, TOLD BY THE ON-DEVICE MODEL" : "FROM WIKIVOYAGE", m, y, 10, Metro.SUB, Paint.Align.LEFT, true); y += 22 * dp;
            } else if (loading) { text(c, "READING THE GUIDE…", m, y, 11, dim, Paint.Align.LEFT, true); y += 24 * dp; }
            for (String h : hols) { text(c, ("HOLIDAY THERE · " + h).toUpperCase(Locale.UK), m, y, 11, 0xFFF7768E, Paint.Align.LEFT, true); y += 18 * dp; }
            if (!hols.isEmpty()) y += 8 * dp;

            // ---- travel apps
            y = cards.next(c, y, w, m, dp, q);
            if (!apps.isEmpty()) {
                float px = m;
                for (int i = 0; i < apps.size() && i < 8; i++) {
                    String s = apps.get(i)[1].toUpperCase(Locale.getDefault());
                    q.setTypeface(MetroShade.mono(cx)); q.setTextSize(12 * dp);
                    if (px + q.measureText(s) + 24 * dp > w - m) { px = m; y += 42 * dp; }
                    px = chip(c, s, px, y, false, apps.get(i));
                }
                y += 56 * dp;
            }

            // ---- packing
            y = cards.next(c, y, w, m, dp, q);
            ArrayList<String[]> L = Trips.packing(cx, t);
            int left = 0; for (String[] i : L) if (!"1".equals(i[1])) left++;
            text(c, "PACKING · " + (left == 0 ? "ALL PACKED" : left + " TO GO") + " · HOLD TO DROP", m, y, 11, left == 0 ? acc : dim, Paint.Align.LEFT, true); y += 10 * dp;
            for (String[] i : L) {
                boolean done = "1".equals(i[1]);
                RectF r = new RectF(0, y, w, y + 40 * dp);
                q.setStyle(done ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(1.5f * dp); q.setColor(done ? acc : Metro.DIM);
                c.drawRect(m, y + 12 * dp, m + 16 * dp, y + 28 * dp, q);
                text(c, i[0], m + 28 * dp, y + 26 * dp, 16, done ? Metro.SUB : Metro.BRIGHT, Paint.Align.LEFT, false);
                if (done) {
                    q.setColor(Metro.SUB);
                    q.setStrokeWidth(dp);
                    q.setTextSize(16 * dp);
                    q.setTypeface(MetroShade.light);
                    c.drawLine(m + 28 * dp, y + 21 * dp, m + 28 * dp + q.measureText(i[0]), y + 21 * dp, q);
                }
                hits.add(new Object[]{r, i[0]});
                y += 40 * dp;
            }
            y += 12 * dp;
            chip(c, "+ ADD", m, y, false, "add");
            cards.end(c, y + 34 * dp, dp, q);
            drawnH = y + 60 * dp;
            if (Math.abs(getHeight() - Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp)) > dp) post(new Runnable() { public void run() { requestLayout(); } });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { downAt = e.getEventTime(); dx = e.getX(); dy = e.getY(); return true; }
            if (e.getActionMasked() != MotionEvent.ACTION_UP || Math.hypot(e.getX() - dx, e.getY() - dy) > 12 * dp) return true;
            boolean hold = e.getEventTime() - downAt > 500;
            Context cx = getContext();
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                Object a = h[1];
                Trips.Trip t = Trips.next(cx);
                if (a instanceof String[]) {
                    android.content.Intent i = cx.getPackageManager().getLaunchIntentForPackage(((String[]) a)[0]);
                    if (i != null) startActivity(i);
                } else if (a.equals("look")) load(true);
                else if (a.equals("add")) add();
                else if (t != null) {
                    if (hold) Trips.never(cx, t, (String) a);
                    else Trips.tick(cx, t, (String) a);
                }
                MetroFx.haptic(this, 0);
                requestLayout(); invalidate();
                break;
            }
            return true;
        }
    }
}
