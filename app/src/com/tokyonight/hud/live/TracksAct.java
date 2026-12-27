package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Paths: the week's walks, runs and rides drawn over each other on black, in the accent, adding up where they overlap
 * (where you go most glows brightest), the newest brightest with its start and end; the week's distance, climbing and
 * moving time; climbing per day as bars (the barometer all day, or Health Connect's when higher). Swipe sideways for
 * earlier weeks; back closes.
 */
public class TracksAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        setContentView(new V(this));
    }

    static final class V extends View {
        final float dp; int back; float x0, y0; boolean months, edgeDown;           // months: every path of the last 120 days, as one heat map
        final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        final android.graphics.Path path = new android.graphics.Path();
        final ArrayList<Object[]> toolHits = new ArrayList<Object[]>();
        static final String[] TOOL_LAB = {"QUESTS", "SUMMITS", "ISO", "SQUARE", "PACER", "SCAN"};
        static final Class<?>[] TOOL_CLS = {QuestAct.class, SummitAct.class, IsoAct.class, SquareAct.class, null, ScanAct.class};
        int pressedTool = -1;
        final RectF mapToggleRect = new RectF();
        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                x0 = e.getX(); y0 = e.getY(); pressedTool = -1;
                edgeDown = PageSwipe.isEdge(e.getRawX(), getResources().getDisplayMetrics().widthPixels, dp);
                for (int i = 0; i < toolHits.size(); i++) if (((RectF) toolHits.get(i)[0]).contains(e.getX(), e.getY())) { pressedTool = i; invalidate(); break; }
                return true;
            }
            if (a == MotionEvent.ACTION_CANCEL) { if (pressedTool >= 0) { pressedTool = -1; invalidate(); } edgeDown = false; return true; }
            if (a == MotionEvent.ACTION_UP) {
                pressedTool = -1;
                float dx = e.getX() - x0, dy = e.getY() - y0;
                float dist = (float) Math.hypot(dx, dy);
                if (dist < PageSwipe.TAP_SLOP_DP * dp && e.getY() < 56 * dp && e.getX() < 180 * dp) {
                    MetroFx.haptic(this, MetroFx.TICK); SubAppChrome.showHubSwitcher(getContext()); return true;
                }
                if (dist < PageSwipe.TAP_SLOP_DP * dp && !mapToggleRect.isEmpty() && mapToggleRect.contains(e.getX(), e.getY())) {
                    MetroFx.haptic(this, MetroFx.TICK);
                    boolean on = MapTiles.toggle(getContext());
                    Metro.toast(getContext(), on ? "Map: Dark OSM" : "Map: Topo lines");
                    invalidate();
                    return true;
                }
                if (dist < PageSwipe.TAP_SLOP_DP * dp) {
                    for (Object[] h : toolHits) {
                        if (((RectF) h[0]).contains(e.getX(), e.getY())) {
                            MetroFx.haptic(this, MetroFx.TICK);
                            if (h[1] == null) { Pacer.showSheet(getContext()); return true; }
                            try { getContext().startActivity(new android.content.Intent(getContext(), (Class<?>) h[1])); } catch (Throwable ignored) { }
                            return true;
                        }
                    }
                }
                if (dist < PageSwipe.TAP_SLOP_DP * dp && e.getY() < 60 * dp && e.getX() > getWidth() - 120 * dp) { MetroFx.haptic(this, MetroFx.TICK); gpx(); return true; }   // SHARE GPX, top right
                // the title: this week / the months
                if (dist < PageSwipe.TAP_SLOP_DP * dp && e.getY() > 50 * dp && e.getY() < 100 * dp) {
                    MetroFx.haptic(this, MetroFx.TICK);
                    months = !months;
                    invalidate();
                    return true;
                }
                if (!edgeDown && Math.abs(dx) > PageSwipe.SWIPE_DP * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                    if (dx > 0) { back++; MetroFx.haptic(this, MetroFx.TICK); }
                    else if (back > 0) { back--; MetroFx.haptic(this, MetroFx.TICK); }
                }
                invalidate();
            }
            return true;
        }

        /** share as GPX: the newest path, or the week shown */
        void gpx() {
            final Context cx = getContext();
            final ArrayList<Tracker.Track> L = Tracker.week(cx, back);
            if (L.isEmpty()) { Metro.toast(cx, "No paths this week"); return; }
            final java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            new Glass(cx, true, null).list("Share as GPX", "PATHS", new String[]{"Newest path (" + L.get(0).kind.toLowerCase(Locale.getDefault()) + ", " + String.format(Locale.US, "%.1f km", L.get(0).km) + ")",
                    "All " + L.size() + " of the week"}, -1, new Glass.Pick() { public void on(int w) {
                if (w == 0) {
                    ArrayList<Tracker.Track> one = new ArrayList<Tracker.Track>();
                    one.add(L.get(0));
                    Gpx.share(cx, one, "tn-hud-" + L.get(0).kind.toLowerCase(Locale.ROOT) + "-" + f.format(new java.util.Date(L.get(0).start)));
                }
                else Gpx.share(cx, L, "tn-hud-week-" + f.format(new java.util.Date(L.get(L.size() - 1).start)));
            } }).show();
        }

        void text(Canvas c, String s, float x, float y, float sz, android.graphics.Typeface tf, int col, Paint.Align al) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setXfermode(null); q.setStyle(Paint.Style.FILL); q.setTypeface(tf); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            q.setFontFeatureSettings("tnum");
            c.drawText(s, x, y, q);
        }

        @Override protected void onDraw(Canvas c) {
            Context cx = getContext();
            float w = getWidth(), h = getHeight(), m = 16 * dp;
            int acc = SubAppChrome.nightTint(cx, Metro.ACCENT);
            ArrayList<Tracker.Track> L = Tracker.week(cx, back);
            long t0 = Tracker.weekFrom(back);
            if (months) { L = new ArrayList<Tracker.Track>(); for (Tracker.Track t : Tracker.tracks(cx)) if (System.currentTimeMillis() - t.start < 120 * 86400000L) L.add(t); }
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM", Locale.getDefault());
            text(c, "SHARE GPX \u203a", w - m, 40 * dp, 11, MetroShade.mono(cx), L.isEmpty() ? Metro.LINE : acc, Paint.Align.RIGHT);
            if (months) text(c, "120 days", m, 86 * dp, Metro.TITLE, MetroShade.light, Metro.TEXT, Paint.Align.LEFT);
            else text(c, (back == 0 ? "this week" : back == 1 ? "last week" : df.format(new java.util.Date(t0)).toLowerCase(Locale.getDefault())), m, 86 * dp, Metro.TITLE, MetroShade.light, Metro.TEXT, Paint.Align.LEFT);   // the page title, as everywhere
            // ---- totals
            float km = 0, gain = 0; long mov = 0;
            for (Tracker.Track t : L) { km += t.km; mov += t.end - t.start; }
            float[] day = new float[7];
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(t0);
            for (int i = 0; i < 7; i++) { day[i] = Tracker.logged(cx, Moments.dayKey(k)); gain += day[i]; k.add(Calendar.DAY_OF_YEAR, 1); }
            String[] big = {String.format(Locale.US, "%.1f", km), String.valueOf(Math.round(gain)), (mov / 3600000) + ":" + String.format(Locale.US, "%02d", mov / 60000 % 60), String.valueOf(L.size())};
            String[] lab = {"KM", "M CLIMBED", "MOVING", L.size() == 1 ? "PATH" : "PATHS"};
            float cw = (w - 2 * m) / 4;
            for (int i = 0; i < 4; i++) {
                text(c, big[i], m + i * cw, 128 * dp, 26, MetroShade.light, Metro.TEXT, Paint.Align.LEFT);
                text(c, lab[i], m + i * cw, 146 * dp, 10, MetroShade.mono(cx), Metro.SUB, Paint.Align.LEFT);
            }
            // ---- the paths
            // the lines under the map, one per row (newest path, how it compares, gait, pace), then the climbing chart;
            // the map takes what is left
            ArrayList<String> info = new ArrayList<String>(); ArrayList<Integer> infoCol = new ArrayList<Integer>();
            if (!L.isEmpty()) {
                info.add(L.get(0).kind + " · " + String.format(Locale.US, "%.1f KM · ↑ %d M", L.get(0).km, Math.round(L.get(0).gain)) + " · " + df.format(new java.util.Date(L.get(0).start)).toUpperCase(Locale.getDefault()));
                infoCol.add(acc);
                String rl = back == 0 ? Trails.latestLine(cx) : null;   // a route you've done before: how this run compares
                if (rl != null) { info.add(rl); infoCol.add(Metro.GREEN); }
                else if (back == 0) postDelayed(new Runnable() { public void run() { invalidate(); } }, 1500);
            }
            // gait: cadence and how even the steps are this week, against the weeks before (more uneven steps: tired legs)
            float spm = 0, cv = 0, n0 = 0, cvB = 0, nB = 0;
            for (Tracker.Track t : L) if (t.spm > 0) { spm += t.spm; cv += t.cv; n0++; }
            for (int wk = 1; wk < 6; wk++) for (Tracker.Track t : Tracker.week(cx, back + wk)) if (t.spm > 0) { cvB += t.cv; nB++; }
            if (n0 > 0) {
                String g = String.format(Locale.US, "GAIT %.0f STEPS/MIN \u00b7 %.1f %% UNEVEN", spm / n0, cv / n0);
                boolean tired = nB > 0 && cv / n0 > cvB / nB * 1.4f;
                if (tired) g += " \u00b7 MORE THAN USUAL: REST?";
                info.add(g); infoCol.add(tired ? Metro.ORANGE : Metro.SUB);
            }
            // walking pace, week by week (the last 8): min per km of the walks, a trend as dots at the line's right end
            float[] pace = new float[8];
            for (int wk = 0; wk < 8; wk++) {
                float km0 = 0; long ms0 = 0;
                for (Tracker.Track t : Tracker.week(cx, back + wk)) if ("WALK".equals(t.kind)) { km0 += t.km; ms0 += t.end - t.start; }
                pace[wk] = km0 > 0.5f ? ms0 / 60000f / km0 : 0;
            }
            int paceLine = -1;
            if (pace[0] > 0) {
                float base = 0; int nb = 0; for (int wk = 1; wk < 8; wk++) if (pace[wk] > 0) { base += pace[wk]; nb++; }
                String tr = nb > 0 ? String.format(Locale.US, "  %s%.0f S/KM vs before", pace[0] <= base / nb ? "\u25bc " : "\u25b2 +", Math.abs(pace[0] - base / nb) * 60) : "";
                paceLine = info.size();
                info.add(String.format(Locale.US, "WALKING PACE %d:%02d /KM", (int) pace[0], Math.round((pace[0] % 1) * 60)) + tr); infoCol.add(acc);
            }
            float lineH = 17 * dp, climbTop = h - 172 * dp;
            float infoTop = climbTop - 30 * dp - info.size() * lineH;   // the first line's top
            RectF area = new RectF(m, 162 * dp, w - m, infoTop - 6 * dp);
            q.setXfermode(null); q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(Metro.LINE);
            c.drawRect(area, q);
            double[] box = Tracker.box(L);
            if (box == null) {                                        // the empty box: its message on two lines, inside it
                String[] ln = Tracker.on(cx) ? new String[]{"no paths yet", "walk, run or ride and they appear here"} : new String[]{"paths are off", "Settings \u203a Learning & model"};
                float sz = 13; q.setTypeface(MetroShade.light);
                while (sz > 8) { q.setTextSize(sz * dp); if (q.measureText(ln[1]) <= area.width() - 24 * dp) break; sz -= 0.5f; }
                text(c, ln[0], area.centerX(), area.centerY() - 4 * dp, sz, MetroShade.light, Metro.SUB, Paint.Align.CENTER);
                text(c, ln[1], area.centerX(), area.centerY() + (sz + 6) * dp, sz, MetroShade.light, Metro.SUB, Paint.Align.CENTER);
            }
            else {
                double[] ex = Tracker.extent(area, box);             // the map/terrain behind the paths
                boolean useMap = MapTiles.enabled(cx);
                boolean drewTiles = useMap && MapTiles.draw(cx, c, area, ex, new Runnable() { public void run() { postInvalidate(); } });
                if (!useMap || !drewTiles) {
                    Topo.Map0 tm = Topo.area(cx, ex[0], ex[1], ex[2], ex[3], (int) area.width(), (int) area.height(), acc, new Runnable() { public void run() { postInvalidate(); } });
                    if (tm != null) { bmpPaint.setAlpha(170); c.drawBitmap(tm.bmp, null, area, bmpPaint); }
                }
                int lay = c.saveLayer(area, null, Canvas.ALL_SAVE_FLAG);
                q.setStrokeCap(Paint.Cap.ROUND); q.setStrokeJoin(Paint.Join.ROUND);
                q.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));   // overlaps add up: the routes you take most glow
                q.setStrokeWidth(months ? 3f * dp : 2.2f * dp); q.setColor((acc & 0x00FFFFFF) | (months ? 0x30000000 : 0x70000000));   // months: fainter each, so only the routes you repeat glow
                Tracker.draw(c, area, L.subList(Math.min(1, L.size()), L.size()), q, box);
                q.setStrokeWidth(3f * dp); q.setColor(acc);
                Tracker.draw(c, area, L.subList(0, 1), q, box);
                c.restoreToCount(lay);
                q.setXfermode(null);
                // compact MAP / TOPO toggle pill in top-right of map area
                mapToggleRect.set(area.right - 56 * dp, area.top + 6 * dp, area.right - 6 * dp, area.top + 26 * dp);
                q.setStyle(Paint.Style.FILL); q.setColor(0xCC000000); c.drawRect(mapToggleRect, q);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(useMap ? acc : Metro.LINE); c.drawRect(mapToggleRect, q);
                text(c, useMap ? "MAP" : "TOPO", mapToggleRect.centerX(), mapToggleRect.centerY() + 3.5f * dp, 10f, MetroShade.mono(cx), useMap ? acc : Metro.SUB, Paint.Align.CENTER);
            }
            q.setTypeface(MetroShade.mono(cx)); q.setTextSize(10 * dp);
            for (int i = 0; i < info.size(); i++) {                   // each line fitted to the width (the pace line leaves room for its dots)
                float room = w - 2 * m - (i == paceLine ? 90 * dp : 0);
                String ln = info.get(i);
                if (q.measureText(ln) > room) { while (ln.length() > 1 && q.measureText(ln + "\u2026") > room) ln = ln.substring(0, ln.length() - 1); ln += "\u2026"; }
                float y = infoTop + (i + 1) * lineH - 5 * dp;
                text(c, ln, m, y, 10, MetroShade.mono(cx), infoCol.get(i), Paint.Align.LEFT);
                if (i == paceLine) for (int wk = 0; wk < 8; wk++) if (pace[wk] > 0) {
                    float px0 = w - m - 3 * dp - wk * 10 * dp, py = y - 4 * dp - Math.max(0, Math.min(6, (16 - pace[wk]) * 0.5f)) * dp;   // faster: higher
                    q.setStyle(Paint.Style.FILL); q.setColor(wk == 0 ? acc : Metro.SUB); c.drawCircle(px0, py, 2 * dp, q);
                }
            }
            // ---- climbing per day
            float top = climbTop, bh = 80 * dp, bw = (w - 2 * m) / 7;
            text(c, "CLIMBING PER DAY", m, top - 8 * dp, 10, MetroShade.mono(cx), Metro.SUB, Paint.Align.LEFT);
            float mx = 30; for (float v : day) mx = Math.max(mx, v);
            String[] dn = new String[7];
            k.setTimeInMillis(t0);
            for (int i = 0; i < 7; i++) { dn[i] = k.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()).toUpperCase(Locale.getDefault()); k.add(Calendar.DAY_OF_YEAR, 1); }
            for (int i = 0; i < 7; i++) {
                float bx = m + i * bw + 4 * dp, hh = (bh - 16 * dp) * day[i] / mx;   // room above the tallest bar for its number
                q.setStyle(Paint.Style.FILL); q.setColor(day[i] > 0 ? acc : Metro.LINE);
                c.drawRect(bx, top + bh - Math.max(1.5f * dp, hh), bx + bw - 8 * dp, top + bh, q);
                if (day[i] > 0) text(c, String.valueOf(Math.round(day[i])), bx, top + bh - hh - 4 * dp, 10, MetroShade.mono(cx), Metro.TEXT, Paint.Align.LEFT);
                text(c, dn[i], bx, top + bh + 14 * dp, 10, MetroShade.mono(cx), Metro.SUB, Paint.Align.LEFT);
            }
            // ---- outdoor & map sibling tools strip (chamfered plates, gesture-pill safe)
            toolHits.clear();
            float barY = h - 72 * dp, barH = 28 * dp, gap = 4 * dp;
            float cellW = (w - 2 * m - (TOOL_LAB.length - 1) * gap) / TOOL_LAB.length;
            for (int i = 0; i < TOOL_LAB.length; i++) {
                RectF r = new RectF(m + i * (cellW + gap), barY, m + i * (cellW + gap) + cellW, barY + barH);
                boolean down = i == pressedTool;
                Metro.under(path, r.left, r.right, r.bottom);
                if (down) { q.setStyle(Paint.Style.FILL); q.setColor((acc & 0x00FFFFFF) | 0x33000000); c.drawPath(path, q); }
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, (down ? 1.5f : 1f) * dp)); q.setColor(down ? acc : Metro.LINE);
                c.drawPath(path, q);
                text(c, TOOL_LAB[i], r.centerX(), r.centerY() + 3.5f * dp, 10f, MetroShade.mono(cx), down ? Metro.TEXT : Metro.SUB, Paint.Align.CENTER);
                toolHits.add(new Object[]{r, TOOL_CLS[i]});
            }
            text(c, months ? "tap the title for this week" : "\u2190 swipe for earlier weeks · tap the title for 120 days", w - m, h - 28 * dp, 10, MetroShade.mono(cx), Metro.DIM, Paint.Align.RIGHT);
        }
    }
}
