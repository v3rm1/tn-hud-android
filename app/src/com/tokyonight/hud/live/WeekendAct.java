package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** The weekend plan (Weekend): each part with ADD (to the calendar), SWAP, GO and, for dinner, INVITE; REPLAN for a new one. */
public class WeekendAct extends Activity {
    V v;
    volatile boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(SubAppChrome.deckFrame(this, "WEEKEND", Metro.ACCENT, sv));
        if (Weekend.plan(this) == null) replan();
    }

    void replan() {
        if (busy) return;
        if (Places.fix == null) { Metro.toast(this, "Waiting for a location fix"); return; }
        busy = true; v.invalidate();
        Bg.thread(new Runnable() { public void run() {
            final org.json.JSONObject p = Weekend.make(WeekendAct.this);
            runOnUiThread(new Runnable() { public void run() {
                busy = false; v.requestLayout(); v.invalidate();
                if (p == null) Metro.toast(WeekendAct.this, "Couldn't plan it (no forecast or places right now)");
            } });
        } }).start();
    }

    void act(String a, int i) {
        org.json.JSONObject pl = Weekend.plan(this);
        if (pl == null) return;
        org.json.JSONObject it = pl.optJSONArray("items") == null ? null : pl.optJSONArray("items").optJSONObject(i);
        org.json.JSONObject o = Weekend.cur(it);
        if (o == null) return;
        try {
            if (a.equals("swap")) { it.put("sel", it.optInt("sel") + 1); Weekend.save(this, pl); }
            else if (a.equals("komoot")) { Intent ki = Assist.komoot(this, o.optDouble("lat"), o.optDouble("lon"), o.optString("name")); if (ki != null) startActivity(ki); }
            else if (a.equals("go")) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", o.optDouble("lat"), o.optDouble("lon"), o.optDouble("lat"), o.optDouble("lon"), android.net.Uri.encode(o.optString("name"))))));
                }
                catch (Throwable t) { Metro.toast(this, "No maps app"); }
            } else if (a.equals("add")) {
                long at = it.optLong("at");
                startActivity(new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, at).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, at + it.optInt("min", 120) * 60000L)
                        .putExtra(android.provider.CalendarContract.Events.TITLE, (it.optString("what").equals("walk") ? "Walk: " : "Dinner: ") + o.optString("name"))
                        .putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, o.optString("name")));
            } else if (a.equals("invite")) {
                String who = it.optString("who"), key = it.optString("whoKey");
                String text = "Dinner at " + o.optString("name") + ", " + new java.text.SimpleDateFormat("EEEE HH:mm", Locale.UK).format(new java.util.Date(it.optLong("at"))) + "?";
                Intent i2 = Plan.compose(this, who, Plan.number(this, key), text);
                try { startActivity(i2); } catch (Throwable t) { if (i2.getPackage() != null) startActivity(i2.setPackage(null)); }
            }
        } catch (Throwable t) { Metro.toast(this, "No app for that"); }
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final DeckCards cards = new DeckCards();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float drawnH;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), (int) Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        ArrayList<String> wrap(String s, float w, float sz) {
            q.setTypeface(MetroShade.light); q.setTextSize(sz * dp);
            ArrayList<String> L = new ArrayList<String>(); StringBuilder cur = new StringBuilder();
            for (String word : s.split(" ")) {
                String t = cur.length() == 0 ? word : cur + " " + word;
                if (q.measureText(t) > w && cur.length() > 0) { L.add(cur.toString()); cur = new StringBuilder(word); } else { cur = new StringBuilder(t); }
            }
            if (cur.length() > 0) L.add(cur.toString());
            return L;
        }

        float chip(Canvas c, String s, float x, float y, boolean primary, Object act) { s = Calm.say(s);
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 24 * dp, y + 34 * dp);
            q.setStyle(primary ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(primary ? Metro.ACCENT : Metro.SUB); Metro.chip(c, q, r, dp);
            text(c, s, x + 12 * dp, y + 22 * dp, 12, primary ? Metro.ACCENT : Metro.BRIGHT, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 18 * dp;
            int acc = Metro.ACCENT, dim = Metro.DIM;
            y = cards.next(c, y - 12 * dp, w, m, dp, q) - 16 * dp;
            org.json.JSONObject pl = Weekend.plan(getContext());
            y += 46 * dp;
            if (pl == null) {
                text(c, busy ? "planning…" : "no plan yet", m, y, 24, Metro.BRIGHT, Paint.Align.LEFT, false); y += 30 * dp;
                if (!busy) chip(c, "PLAN MY WEEKEND", m, y, true, "replan");
                cards.end(c, y + (busy ? 0 : 34 * dp), dp, q); drawnH = y + 80 * dp;       // the card ends below the button, not at its top edge
                return;
            }
            for (String s : wrap(pl.optString("headline"), w - 2 * m, 24)) { text(c, s, m, y, 24, Metro.BRIGHT, Paint.Align.LEFT, false); y += 30 * dp; }
            org.json.JSONArray wx = pl.optJSONArray("wx");
            for (int i = 0; wx != null && i < wx.length(); i++) { text(c, wx.optString(i).toUpperCase(Locale.UK), m, y, 11, dim, Paint.Align.LEFT, true); y += 17 * dp; }
            y += 16 * dp;
            org.json.JSONArray it = pl.optJSONArray("items");
            if (it == null || it.length() == 0) { text(c, "Your weekend is full, or nothing fits the weather.", m, y, 14, dim, Paint.Align.LEFT, false); y += 30 * dp; }
            for (int i = 0; it != null && i < it.length(); i++) {
                org.json.JSONObject x = it.optJSONObject(i), o = Weekend.cur(x);
                if (o == null) continue;
                text(c, (Weekend.when(x.optLong("at")) + " · " + x.optString("what")).toUpperCase(Locale.UK), m, y, 12, acc, Paint.Align.LEFT, true); y += 30 * dp;
                for (String s : wrap(o.optString("name"), w - 2 * m, 24)) { text(c, s, m, y, 24, Metro.BRIGHT, Paint.Align.LEFT, false); y += 28 * dp; }
                text(c, o.optString("sub").toUpperCase(Locale.ROOT), m, y, 10, dim, Paint.Align.LEFT, true); y += 16 * dp;
                if (x.has("note")) { text(c, x.optString("note").toUpperCase(Locale.ROOT), m, y, 10, dim, Paint.Align.LEFT, true); y += 16 * dp; }
                if (x.has("who")) { text(c, ("ASK " + x.optString("who") + "?").toUpperCase(Locale.getDefault()), m, y, 11, Metro.BRIGHT, Paint.Align.LEFT, true); y += 16 * dp; }
                y += 6 * dp;
                float bx = chip(c, "ADD", m, y, true, new Object[]{"add", i});
                int n = x.optJSONArray("opts") == null ? 0 : x.optJSONArray("opts").length();
                if (n > 1) bx = chip(c, "SWAP " + (x.optInt("sel") % n + 1) + "/" + n, bx, y, false, new Object[]{"swap", i});
                bx = chip(c, "GO", bx, y, false, new Object[]{"go", i});
                if ("walk".equals(x.optString("what")) && Assist.installed(getContext(), "de.komoot.android")) bx = chip(c, "KOMOOT", bx, y, false, new Object[]{"komoot", i});
                if (x.has("who")) chip(c, "INVITE", bx, y, false, new Object[]{"invite", i});
                y += 62 * dp;
            }
            chip(c, busy ? "PLANNING…" : "REPLAN", m, y, false, "replan");
            cards.end(c, y + 34 * dp, dp, q); drawnH = y + 60 * dp;
            if (Math.abs(getHeight() - Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp)) > dp) post(new Runnable() { public void run() { requestLayout(); } });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                if (h[1] instanceof Object[]) { Object[] a = (Object[]) h[1]; act((String) a[0], (Integer) a[1]); }
                else if ("replan".equals(h[1])) replan();
                MetroFx.haptic(this, 0);
                requestLayout(); invalidate();
                break;
            }
            return true;
        }
    }
}
