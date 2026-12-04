package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.location.Location;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** Side quests (Quests): this week's place, the way there, one reroll, and the map of places unlocked so far. */
public class QuestAct extends Activity {
    V v;
    volatile boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        setContentView(v);
        if (Quests.on(this) && Quests.current(this) == null && Quests.done(this).isEmpty()) find(false);   // the first one, now
    }

    @Override protected void onResume() { super.onResume(); v.invalidate(); }

    void find(final boolean reroll) {
        if (busy) return;
        if (Places.fix == null) { Metro.toast(this, "Waiting for a location fix"); return; }
        busy = true; v.invalidate();
        new Thread(new Runnable() { public void run() {
            boolean ok;
            if (reroll) ok = Quests.reroll(QuestAct.this);
            else { try { Quests.Q q = Quests.pick(QuestAct.this, Places.fix); ok = q != null; if (ok) Quests.give(QuestAct.this, q, false); } catch (Throwable t) { ok = false; } }
            final boolean got = ok;
            runOnUiThread(new Runnable() { public void run() {
                busy = false; v.invalidate();
                if (!got) Metro.toast(QuestAct.this, "No new place found nearby (or OpenStreetMap is busy)");
            } });
        } }).start();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        float chip(Canvas c, String s, float x, float y, boolean primary, String act) {
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 24 * dp, y + 34 * dp);
            q.setStyle(primary ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(primary ? Metro.ACCENT : 0x66FFFFFF); c.drawRect(r, q);
            text(c, s, x + 12 * dp, y + 22 * dp, 12, primary ? 0xFF000000 : 0xFFFFFFFF, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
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
            float w = getWidth(), h = getHeight(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT, dim = 0x99FFFFFF;
            text(c, "TN-HUD // SIDE QUESTS", m, y, 11, acc, Paint.Align.LEFT, true);
            Context cx = getContext();
            if (!Quests.on(cx)) { text(c, "Side quests are off (Settings › Places)", m, y + 40 * dp, 13, dim, Paint.Align.LEFT, true); return; }
            Quests.Q cur = Quests.current(cx);
            ArrayList<Quests.Q> done = Quests.done(cx);
            Location f = Places.fix;
            y += 44 * dp;
            if (busy) { text(c, "SCANNING THE GRID…", m, y, 14, dim, Paint.Align.LEFT, true); y += 30 * dp; }
            else if (cur == null) {
                text(c, "no active quest", m, y, 28, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 26 * dp;
                text(c, "THE NEXT ONE COMES ON SATURDAY", m, y, 11, dim, Paint.Align.LEFT, true); y += 22 * dp;
                chip(c, "FIND ONE NOW", m, y, true, "now"); y += 56 * dp;
            } else {
                for (String s : wrap(cur.name, w - 2 * m, 30)) { text(c, s, m, y, 30, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 34 * dp; }
                text(c, (cur.kind + " · " + Quests.far(cur, f)).toUpperCase(Locale.ROOT), m, y, 12, acc, Paint.Align.LEFT, true); y += 26 * dp;
                for (String s : wrap(cur.brief == null ? "" : cur.brief, w - 2 * m, 16)) { text(c, s, m, y, 16, 0xCCFFFFFF, Paint.Align.LEFT, false); y += 21 * dp; }
                y += 12 * dp;
                float bx = chip(c, "GO", m, y, true, "go");
                if (Quests.canReroll(cx)) chip(c, "REROLL", bx, y, false, "reroll");
                y += 56 * dp;
            }
            // the map: unlocked places (dots), the quest (ring), you (cross)
            text(c, "UNLOCKED · " + done.size(), m, y, 11, dim, Paint.Align.LEFT, true);
            y += 10 * dp;
            RectF box = new RectF(m, y, w - m, Math.min(h - 140 * dp, y + (w - 2 * m)));
            if (box.height() < 120 * dp) box.bottom = box.top + 120 * dp;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(0x33FFFFFF); c.drawRect(box, q);
            ArrayList<double[]> pts = new ArrayList<double[]>();
            for (Quests.Q d : done) pts.add(new double[]{d.lat, d.lon});
            if (cur != null) pts.add(new double[]{cur.lat, cur.lon});
            if (f != null) pts.add(new double[]{f.getLatitude(), f.getLongitude()});
            if (!pts.isEmpty()) {
                double la0 = 90, la1 = -90, lo0 = 180, lo1 = -180;
                for (double[] p : pts) { la0 = Math.min(la0, p[0]); la1 = Math.max(la1, p[0]); lo0 = Math.min(lo0, p[1]); lo1 = Math.max(lo1, p[1]); }
                double k = Math.cos(Math.toRadians((la0 + la1) / 2));
                double spanY = Math.max(la1 - la0, 0.004), spanX = Math.max((lo1 - lo0) * k, 0.004);
                float pad = 18 * dp;
                double sc = Math.min((box.width() - 2 * pad) / spanX, (box.height() - 2 * pad) / spanY);
                float cxm = box.centerX(), cym = box.centerY();
                double mla = (la0 + la1) / 2, mlo = (lo0 + lo1) / 2;
                q.setStyle(Paint.Style.FILL);
                for (Quests.Q d : done) {
                    float px = (float) (cxm + (d.lon - mlo) * k * sc), py = (float) (cym - (d.lat - mla) * sc);
                    q.setColor(acc); c.drawCircle(px, py, 4 * dp, q);
                }
                if (cur != null) {
                    float px = (float) (cxm + (cur.lon - mlo) * k * sc), py = (float) (cym - (cur.lat - mla) * sc);
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(acc); c.drawCircle(px, py, 9 * dp, q);
                    q.setStyle(Paint.Style.FILL);
                }
                if (f != null) {
                    float px = (float) (cxm + (f.getLongitude() - mlo) * k * sc), py = (float) (cym - (f.getLatitude() - mla) * sc);
                    q.setStrokeWidth(2 * dp); q.setColor(0xFFFFFFFF);
                    c.drawLine(px - 6 * dp, py, px + 6 * dp, py, q); c.drawLine(px, py - 6 * dp, px, py + 6 * dp, q);
                }
            }
            y = box.bottom + 24 * dp;
            for (int i = done.size() - 1; i >= 0 && y < h - 16 * dp; i--) {
                Quests.Q d = done.get(i);
                text(c, d.name, m, y, 13, 0xDDFFFFFF, Paint.Align.LEFT, false);
                text(c, (d.kind + " · " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(d.at))).toUpperCase(Locale.ROOT), w - m, y, 10, dim, Paint.Align.RIGHT, true);
                y += 20 * dp;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                String a = (String) h[1];
                if (a.equals("now")) find(false);
                else if (a.equals("reroll")) find(true);
                else if (a.equals("go")) {
                    Quests.Q cur = Quests.current(getContext());
                    if (cur != null) try {
                        startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f&mode=w", cur.lat, cur.lon))));
                    } catch (Throwable t) {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", cur.lat, cur.lon, cur.lat, cur.lon, android.net.Uri.encode(cur.name))))); }
                        catch (Throwable t2) { Metro.toast(getContext(), "No maps app"); }
                    }
                }
                MetroFx.haptic(this, 0);
                break;
            }
            return true;
        }
    }
}
