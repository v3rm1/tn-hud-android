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

/** Camera (its own app in the list): the film recipe for the light outside now (Fuji), NEXT for the others; the light
 *  meter; postcards; the week's photo assignment; firmware. */
public class FujiAct extends Activity {
    V v;
    String light;
    ArrayList<String[]> list;
    int idx;
    volatile boolean checking;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        light = Fuji.lightNow(this);
        list = Fuji.recipes(light);
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(sv);
    }

    void check() {
        if (checking) return;
        checking = true; v.invalidate();
        new Thread(new Runnable() { public void run() {
            String[] f = null;
            try { f = Fuji.parseFirmware(Bins.get(Fuji.url(FujiAct.this))); } catch (Throwable ignored) { }
            if (f != null) Prefs.of(FujiAct.this).edit().putString("fjFwLatest", f[0] + "\t" + f[1] + "\t" + Fuji.summary(FujiAct.this, f[2], true)).putLong("fjFwAt", System.currentTimeMillis()).apply();
            final boolean ok = f != null;
            runOnUiThread(new Runnable() { public void run() { checking = false; if (!ok) Metro.toast(FujiAct.this, "Couldn't reach Fujifilm's page"); v.requestLayout(); v.invalidate(); } });
        } }).start();
    }

    void act(String a) {
        if (a.equals("next")) idx = (idx + 1) % list.size();
        else if (a.equals("meter")) startActivity(new Intent(this, MeterAct.class));
        else if (a.equals("postcard")) startActivity(new Intent(this, PostcardAct.class));
        else if (a.equals("deck")) startActivity(new Intent(this, PhotoDeckAct.class));
        else if (a.equals("align")) startActivity(new Intent(this, AlignAct.class));
        else if (a.equals("peak")) startActivity(new Intent(this, PeakAct.class));
        else if (a.equals("summits")) startActivity(new Intent(this, SummitAct.class));
        else if (a.equals("check")) check();
        else if (a.equals("brief")) startActivity(AskAct.open(this, "text", "shoot brief"));
        else if (a.equals("page")) { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Fuji.url(this)))); } catch (Throwable t) { Metro.toast(this, "No browser"); } }
        else if (a.equals("quest")) startActivity(new Intent(this, QuestAct.class));
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path path = new android.graphics.Path();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float drawnH;
        String pressedAct;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); q.setFontFeatureSettings("tnum"); }

        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), (int) Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        ArrayList<String> wrap(String s, float w, float sz) {
            q.setTypeface(MetroShade.light); q.setTextSize(sz * dp);
            return Postcard.wrap(q, s, w);
        }

        float chip(Canvas c, String s, float x, float y, boolean primary, String act) {
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 24 * dp, y + 34 * dp);
            int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
            boolean down = act.equals(pressedAct);
            Metro.ncShape(path, r.left, r.top, r.right, r.bottom, 7 * dp, 2 * dp, r.width() * 0.3f);
            if (primary || down) {
                q.setStyle(Paint.Style.FILL);
                q.setColor(primary ? acc : ((acc & 0x00FFFFFF) | 0x33000000));
                c.drawPath(path, q);
            }
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth((down ? 1.6f : 1f) * dp);
            q.setColor(primary || down ? acc : Metro.LINE);
            c.drawPath(path, q);
            text(c, s, x + 12 * dp, y + 22 * dp, 12, primary ? 0xFF000000 : 0xFFFFFFFF, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT), dim = 0x99FFFFFF;
            Context k = getContext();
            text(c, "TN-HUD // CAMERA \u25be · " + Fuji.modelName(k), m, y, 11, acc, Paint.Align.LEFT, true);
            hits.add(new Object[]{new RectF(m - 4 * dp, y - 16 * dp, m + 180 * dp, y + 10 * dp), "hubs"});
            y += 22 * dp;
            HudRenderer.Data d = HudBus.data;
            String now = light.toUpperCase(Locale.UK) + (d != null && !Float.isNaN(d.wxTemp) ? String.format(Locale.US, " · %.0f°", d.wxTemp) : "");
            text(c, "THE LIGHT NOW: " + now, m, y, 11, dim, Paint.Align.LEFT, true);
            y += 44 * dp;
            String[] r = list.get(idx);
            for (String s : wrap(r[0], w - 2 * m, 30)) { text(c, s, m, y, 30, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 34 * dp; }
            text(c, ("FOR " + r[1] + (r[1].equals(light) ? " · TODAY'S" : "")).toUpperCase(Locale.UK), m, y, 10, acc, Paint.Align.LEFT, true); y += 22 * dp;
            for (String s : wrap(r[2], w - 2 * m, 15)) { text(c, s, m, y, 15, dim, Paint.Align.LEFT, false); y += 20 * dp; }
            y += 14 * dp;
            for (int i = 3; i + 1 < r.length; i += 2) {
                q.setStyle(Paint.Style.FILL); q.setColor(Metro.RULE); c.drawRect(m, y - 18 * dp, w - m, y - 18 * dp + Math.max(1, dp / 2), q);
                text(c, r[i].toUpperCase(Locale.UK), m, y, 10, dim, Paint.Align.LEFT, true);
                text(c, r[i + 1], w - m, y, 15, 0xFFFFFFFF, Paint.Align.RIGHT, false);
                y += 30 * dp;
            }
            y += 6 * dp;
            float bx = chip(c, "NEXT RECIPE " + (idx + 1) + "/" + list.size(), m, y, true, "next");
            bx = chip(c, "GHOST BRIEF", bx, y, false, "brief");
            if (bx + 115 * dp > w) { bx = m; y += 42 * dp; }
            bx = chip(c, "X-T50 DECK", bx, y, false, "deck");
            if (bx + 115 * dp > w) { bx = m; y += 42 * dp; }
            bx = chip(c, "LIGHT METER", bx, y, false, "meter");
            if (bx + 110 * dp > w) { bx = m; y += 42 * dp; }
            bx = chip(c, "SUN & MOON", bx, y, false, "align");
            if (bx + 115 * dp > w) { bx = m; y += 42 * dp; }
            bx = chip(c, "PEAK FINDER", bx, y, false, "peak");
            if (bx + 100 * dp > w) { bx = m; y += 42 * dp; }
            bx = chip(c, "SUMMITS", bx, y, false, "summits");
            if (bx + 105 * dp > w) { bx = m; y += 42 * dp; }
            chip(c, "POSTCARD", bx, y, false, "postcard");
            y += 70 * dp;
            // the week's assignment
            text(c, "THIS WEEK'S ASSIGNMENT", m, y, 11, acc, Paint.Align.LEFT, true); y += 34 * dp;
            for (String s : wrap(Fuji.theme(), w - 2 * m, 24)) { text(c, s, m, y, 24, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 28 * dp; }
            Quests.Q qu = Quests.current(k);
            if (qu != null) {
                text(c, ("SHOOT IT AT THE SIDE QUEST: " + qu.name).toUpperCase(Locale.getDefault()), m, y, 10, dim, Paint.Align.LEFT, true); y += 12 * dp;
                hits.add(new Object[]{new RectF(m, y - 24 * dp, w - m, y + 4 * dp), "quest"});
            }
            y += 44 * dp;
            // the astro window
            String[] st = Prefs.of(k).getBoolean("fjAstro", true) ? Fuji.astroLines(System.currentTimeMillis()) : null;
            if (st != null) {
                text(c, "STARS TONIGHT", m, y, 11, acc, Paint.Align.LEFT, true); y += 34 * dp;
                for (String s : wrap(st[0], w - 2 * m, 24)) { text(c, s, m, y, 24, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 28 * dp; }
                for (int i = 1; i < 4; i++) {
                    if (st[i].isEmpty()) continue;
                    for (String s : wrap(st[i], w - 2 * m, 14)) { text(c, s, m, y, 14, dim, Paint.Align.LEFT, false); y += 19 * dp; }
                    y += 4 * dp;
                }
                y += 40 * dp;
            }
            // firmware
            text(c, "FIRMWARE", m, y, 11, acc, Paint.Align.LEFT, true); y += 30 * dp;
            String[] f = Prefs.of(k).getString("fjFwLatest", "").split("\t", 3);
            if (f.length >= 1 && !f[0].isEmpty()) {
                text(c, "Latest: Ver." + f[0] + (f.length > 1 && !f[1].isEmpty() ? "  (" + f[1] + ")" : ""), m, y, 20, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 24 * dp;
                if (f.length > 2) for (String s : wrap(f[2], w - 2 * m, 14)) { text(c, s, m, y, 14, dim, Paint.Align.LEFT, false); y += 19 * dp; }
                text(c, "YOUR CAMERA'S: HOLD DISP/BACK WHILE SWITCHING IT ON", m, y + 4 * dp, 10, dim, Paint.Align.LEFT, true); y += 20 * dp;
            } else { text(c, checking ? "checking…" : "not checked yet", m, y, 18, dim, Paint.Align.LEFT, false); y += 24 * dp; }
            y += 8 * dp;
            bx = chip(c, checking ? "CHECKING…" : "CHECK NOW", m, y, false, "check");
            chip(c, "FUJIFILM'S PAGE", bx, y, false, "page");
            drawnH = y + 60 * dp;
            if (Math.abs(getHeight() - Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp)) > dp) post(new Runnable() { public void run() { requestLayout(); } });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                pressedAct = null;
                for (Object[] h : hits) if (((RectF) h[0]).contains(e.getX(), e.getY())) { pressedAct = (String) h[1]; break; }
                if (pressedAct != null) invalidate();
                return true;
            }
            if (a == MotionEvent.ACTION_CANCEL) { if (pressedAct != null) { pressedAct = null; invalidate(); } return true; }
            if (a != MotionEvent.ACTION_UP) return true;
            pressedAct = null;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                String cmd = (String) h[1];
                if ("hubs".equals(cmd)) SubAppChrome.showHubSwitcher(FujiAct.this);
                else act(cmd);
                MetroFx.haptic(this, MetroFx.TICK);
                requestLayout(); invalidate();
                break;
            }
            invalidate();
            return true;
        }
    }
}
