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

/** The week ahead (WeekAhead): one line on it, each day's events (JOIN for online meetings) and weather, then the rest. */
public class WeekAheadAct extends Activity {
    V v;
    org.json.JSONObject week;
    volatile boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(SubAppChrome.deckFrame(this, "WEEK AHEAD", Metro.ACCENT, sv));
        week = WeekAhead.kept(this);
        load();
    }

    void load() {
        busy = true; v.invalidate();
        Bg.thread(new Runnable() { public void run() {
            org.json.JSONObject w = null;
            try { w = WeekAhead.build(WeekAheadAct.this); Prefs.of(WeekAheadAct.this).edit().putString("waWeek", w.toString()).apply(); } catch (Throwable ignored) { }
            final org.json.JSONObject fw = w;
            runOnUiThread(new Runnable() { public void run() { busy = false; if (fw != null) week = fw; v.requestLayout(); v.invalidate(); } });
        } }).start();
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

        String fit(String s, float w, float sz, boolean mono) {
            q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp);
            if (q.measureText(s) <= w) return s;
            while (s.length() > 1 && q.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
            return s + "…";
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

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 18 * dp;
            int acc = Metro.ACCENT, dim = Metro.DIM;
            y = cards.next(c, y - 12 * dp, w, m, dp, q) - 16 * dp;
            y += 46 * dp;
            if (week == null) {
                DeckCards.state(c, q, dp, w, y - 30 * dp, busy ? "READING" : "NOTHING YET", busy ? "Reading the week\u2026" : "Nothing to read for the week yet.");
                y += 80 * dp;
                drawnH = y + 40 * dp;
                return;
            }
            for (String s : wrap(week.optString("line"), w - 2 * m, 24)) { text(c, s, m, y, 24, Metro.BRIGHT, Paint.Align.LEFT, false); y += 30 * dp; }
            y += 10 * dp;
            org.json.JSONArray days = week.optJSONArray("days");
            double most = 0.1;
            for (int i = 0; days != null && i < days.length(); i++) most = Math.max(most, days.optJSONObject(i).optDouble("hours") + days.optJSONObject(i).optJSONArray("events").length() * 0.5);
            for (int i = 0; days != null && i < days.length(); i++) {
                org.json.JSONObject d = days.optJSONObject(i);
                org.json.JSONArray ev = d.optJSONArray("events");
                double load = d.optDouble("hours") + ev.length() * 0.5;
                text(c, d.optString("label"), m, y, 13, acc, Paint.Align.LEFT, true);
                text(c, fit(d.optString("wx", "").toUpperCase(Locale.UK), w - 2 * m - 80 * dp, 10, true), w - m, y, 10, dim, Paint.Align.RIGHT, true);
                q.setStyle(Paint.Style.FILL); q.setColor(0x22FFFFFF); c.drawRect(m, y + 6 * dp, w - m, y + 9 * dp, q);
                q.setColor(acc); c.drawRect(m, y + 6 * dp, m + (float) ((w - 2 * m) * Math.min(1, load / most)), y + 9 * dp, q);   // how full the day is
                y += 28 * dp;
                if (ev.length() == 0) { text(c, "free", m, y, 13, Metro.SUB, Paint.Align.LEFT, false); y += 22 * dp; }
                for (int j = 0; j < ev.length() && j < 6; j++) {
                    org.json.JSONObject e = ev.optJSONObject(j);
                    float right = w - m;
                    if (e.has("join")) {
                        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(11 * dp);
                        RectF r = new RectF(w - m - q.measureText("JOIN") - 20 * dp, y - 16 * dp, w - m, y + 8 * dp);
                        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(acc); c.drawRect(r, q);
                        text(c, "JOIN", r.left + 10 * dp, y + 1 * dp, 11, acc, Paint.Align.LEFT, true);
                        hits.add(new Object[]{r, e.optString("join")});
                        right = r.left - 8 * dp;
                    }
                    String at = e.optString("at");
                    text(c, at, m, y, 12, dim, Paint.Align.LEFT, true);
                    text(c, fit(e.optString("t"), right - m - 64 * dp, 15, false), m + 64 * dp, y, 15, Metro.BRIGHT, Paint.Align.LEFT, false);
                    y += 26 * dp;
                }
                if (ev.length() > 6) { text(c, "+" + (ev.length() - 6) + " more", m + 64 * dp, y, 12, dim, Paint.Align.LEFT, true); y += 20 * dp; }
                y += 10 * dp;
            }
            org.json.JSONArray ex = week.optJSONArray("extras");
            if (ex != null && ex.length() > 0) {
                y += 6 * dp;
                for (int i = 0; i < ex.length(); i++) {
                    for (String s : wrap(ex.optString(i), w - 2 * m, 14)) { text(c, s, m, y, 14, Metro.TEXT, Paint.Align.LEFT, false); y += 20 * dp; }
                    y += 4 * dp;
                }
            }
            if (busy) { text(c, "UPDATING…", m, y + 10 * dp, 10, dim, Paint.Align.LEFT, true); y += 20 * dp; }
            cards.end(c, y, dp, q);
            drawnH = y + 30 * dp;
            if (Math.abs(getHeight() - Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp)) > dp) post(new Runnable() { public void run() { requestLayout(); } });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse((String) h[1]))); }   // Teams, Zoom or Meet takes its own link
                catch (Throwable t) { Metro.toast(getContext(), "No app for that link"); }
                MetroFx.haptic(this, 0);
                break;
            }
            return true;
        }
    }
}
