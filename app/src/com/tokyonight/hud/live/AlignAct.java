package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Sun and moon lines (Align): a dial of where the Sun and the Moon rise and set from where you stand (or a shared
 * place, FROM THERE) on a day, with the skyline; pick a peak in view, or share a place from a maps app (Share › Sun &
 * moon line-ups), and the next days the Sun and the full Moon rise or set right behind it are worked out.
 */
public class AlignAct extends Activity {
    double hereLat = Double.NaN, hereLon, spotLat = Double.NaN, spotLon;
    String spotName;
    boolean fromThere;
    int dayOff;
    // the target: a peak in view (index into the peaks) or the shared place (-2), none (-1)
    int target = -1;
    volatile ArrayList<double[]> sunUps, moonUps; volatile boolean busy;
    V v;

    @Override public void onBackPressed() { if (!Deck.back(this)) super.onBackPressed(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        android.location.Location f = Places.fix;
        if (f != null) { hereLat = f.getLatitude(); hereLon = f.getLongitude(); }
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(SubAppChrome.withCameraTabs(this, sv, 3));
        Terrain.peaks(this);
        shared(getIntent());
    }

    void shared(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        final CharSequence cs = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if (cs == null) return;
        final String text = cs.toString();
        String first = text.split("\n")[0].trim();
        final String name = first.isEmpty() || first.startsWith("http") ? "the place" : first.length() > 30 ? first.substring(0, 30) : first;
        double[] p = Buzz.coords(text.replace("%2C", ","));
        if (p != null) { setSpot(p, name); return; }
        final java.util.regex.Matcher m = BuzzAct.URL.matcher(text);
        if (!m.find()) { Metro.toast(this, "No place in what was shared"); return; }
        final String link = m.group();
        new Thread(new Runnable() { public void run() {
            final double[] q = BuzzAct.follow(link);
            runOnUiThread(new Runnable() { public void run() { if (q == null) Metro.toast(AlignAct.this, "Couldn't find where that link points"); else setSpot(q, name); } });
        } }).start();
    }

    void setSpot(double[] p, String name) { spotLat = p[0]; spotLon = p[1]; spotName = name; target = -2; fromThere = false; recompute(); }

    double lat() { return fromThere && !Double.isNaN(spotLat) ? spotLat : hereLat; }
    double lon() { return fromThere && !Double.isNaN(spotLat) ? spotLon : hereLon; }

    long day0() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        k.add(Calendar.DAY_OF_YEAR, dayOff);
        return k.getTimeInMillis();
    }

    ArrayList<Terrain.Peak> visible() {
        ArrayList<Terrain.Peak> L = new ArrayList<Terrain.Peak>(), P = Terrain.peaks;
        if (P != null) for (Terrain.Peak p : P) if (p.visible && L.size() < 8) L.add(p);
        return L;
    }

    /** the target seen from the spot: {azimuth, angular height, km, name}; null without one */
    Object[] targetNow() {
        if (fromThere || Double.isNaN(hereLat)) return null;
        if (target == -2 && !Double.isNaN(spotLat)) {
            double az = Below.bearing(hereLat, hereLon, spotLat, spotLon);
            Terrain.Horizon h = Terrain.hz;
            double ang = h == null ? 0 : Terrain.at(h, az);
            return new Object[]{az, ang, Below.km(hereLat, hereLon, spotLat, spotLon), spotName};
        }
        ArrayList<Terrain.Peak> L = visible();
        if (target < 0 || target >= L.size()) return null;
        Terrain.Peak p = L.get(target);
        return new Object[]{(double) p.az, (double) p.ang, p.dist / 1000.0, p.name};
    }

    void recompute() {
        sunUps = moonUps = null;
        final Object[] t = targetNow();
        v.requestLayout(); v.invalidate();
        if (t == null) return;
        busy = true;
        final double la = hereLat, lo = hereLon;
        final long d0; { Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); d0 = k.getTimeInMillis(); }
        new Thread(new Runnable() { public void run() {
            final ArrayList<double[]> s = Align.lineUps(Astro.SUN, la, lo, (Double) t[0], (Double) t[1], d0, 366);
            final ArrayList<double[]> m = Align.lineUps(Astro.MOON, la, lo, (Double) t[0], (Double) t[1], d0, 366);
            runOnUiThread(new Runnable() { public void run() { sunUps = s; moonUps = m; busy = false; v.requestLayout(); v.invalidate(); } });
        } }).start();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final DeckCards cards = new DeckCards();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float bottom;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        float chip(Canvas c, String s, float x, float y, boolean on, Object act) {
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 20 * dp, y + 34 * dp);
            if (r.right > getWidth() - 16 * dp && x > 16 * dp) return chip(c, s, 16 * dp, y + 40 * dp, on, act);
            q.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(on ? Metro.ACCENT : Metro.SUB); Metro.chip(c, q, r, dp);
            text(c, s, x + 10 * dp, y + 22 * dp, 12, on ? 0xFF000000 : Metro.BRIGHT, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            lastY = r.top;
            return r.right + 6 * dp;
        }
        float lastY;

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), (int) Math.max(MeasureSpec.getSize(h), bottom > 0 ? bottom : 1400 * dp)); }

        void ray(Canvas c, float cx, float cy, float r, double az, int col, boolean dash) {
            if (Double.isNaN(az)) return;
            double a = Math.toRadians(az);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(col);
            q.setPathEffect(dash ? new DashPathEffect(new float[]{6 * dp, 5 * dp}, 0) : null);
            c.drawLine(cx, cy, cx + (float) (Math.sin(a) * r), cy - (float) (Math.cos(a) * r), q);
            q.setPathEffect(null);
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 18 * dp;
            int acc = Metro.ACCENT, dim = Metro.DIM, SUN = 0xFFE0AF68, MOON = 0xFFC0CAF5;
            y += 22 * dp;
            if (Double.isNaN(lat())) { DeckCards.state(c, q, dp, w, y + 6 * dp, "WAITING", "Waiting for a location fix"); bottom = y + 60 * dp; return; }
            text(c, (fromThere ? "FROM " + spotName.toUpperCase(Locale.getDefault()) : "FROM WHERE YOU ARE") + String.format(Locale.ROOT, " · %.4f, %.4f", lat(), lon()), m, y, 10, dim, Paint.Align.LEFT, true);
            y += 14 * dp;
            long d0 = day0();
            double[] sun = Align.riseSet(Astro.SUN, d0, lat(), lon()), moon = Align.riseSet(Astro.MOON, d0, lat(), lon());
            // the dial
            y = cards.next(c, y, w, m, dp, q);
            float cx = w / 2, R = Math.min(w / 2 - 50 * dp, 150 * dp), cy = y + R + 30 * dp;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(0x44FFFFFF); c.drawCircle(cx, cy, R, q);
            if (Terrain.peaks == null || Terrain.hz == null) { Terrain.peaks(getContext()); postInvalidateDelayed(1500); }   // the skyline and peaks arrive later
            Terrain.Horizon hz = Terrain.hz;
            if (!fromThere && hz != null) {                           // the skyline: raised ground drawn inwards from the rim
                android.graphics.Path sk = new android.graphics.Path();
                for (int i = 0; i <= 360; i += 2) {
                    double a = Math.toRadians(i); float rr = R - Math.max(0, Math.min(10, Terrain.at(hz, i))) * 4 * dp;
                    float x = cx + (float) (Math.sin(a) * rr), yy = cy - (float) (Math.cos(a) * rr);
                    if (i == 0) sk.moveTo(x, yy); else sk.lineTo(x, yy);
                }
                q.setColor(0x887DCFFF); c.drawPath(sk, q);
            }
            for (int i = 0; i < 4; i++) {
                double a = Math.toRadians(i * 90);
                text(c, "NESW".substring(i, i + 1), cx + (float) (Math.sin(a) * (R + 16 * dp)), cy - (float) (Math.cos(a) * (R + 16 * dp)) + 4 * dp, 11, i == 0 ? acc : dim, Paint.Align.CENTER, true);
            }
            ray(c, cx, cy, R, sun[1], SUN, false); ray(c, cx, cy, R, sun[3], 0xFFFF9E64, false);
            ray(c, cx, cy, R * 0.85f, moon[1], MOON, true); ray(c, cx, cy, R * 0.85f, moon[3], MOON, true);
            Object[] t = targetNow();
            if (t != null) {
                ray(c, cx, cy, R, (Double) t[0], acc, false);
                double a = Math.toRadians((Double) t[0]);
                q.setStyle(Paint.Style.FILL); q.setColor(acc); c.drawCircle(cx + (float) (Math.sin(a) * R), cy - (float) (Math.cos(a) * R), 4 * dp, q);
            }
            y = cy + R + 40 * dp;
            // the day
            y = cards.next(c, y, w, m, dp, q);
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK);
            float x = chip(c, "◀", m, y, false, "prev");
            x = chip(c, dayOff == 0 ? "TODAY" : df.format(new java.util.Date(d0)).toUpperCase(Locale.UK), x, y, dayOff == 0, "today");
            chip(c, "▶", x, y, false, "next");
            y += 60 * dp;
            double lit = Astro.moonPhase(d0 + 12 * 3600000L)[0];
            y = line(c, "SUNRISE", sun[0], sun[1], SUN, m, y);
            y = line(c, "SUNSET", sun[2], sun[3], 0xFFFF9E64, m, y);
            y = line(c, "MOONRISE", moon[0], moon[1], MOON, m, y);
            y = line(c, "MOONSET", moon[2], moon[3], MOON, m, y);
            text(c, "MOON " + Math.round(lit * 100) + " % LIT", m, y, 11, dim, Paint.Align.LEFT, true);
            y += 36 * dp;
            // the target
            y = cards.next(c, y, w, m, dp, q);
            text(c, "LINE UP BEHIND", m, y, 11, acc, Paint.Align.LEFT, true);
            y += 10 * dp;
            if (!Double.isNaN(spotLat)) {
                x = chip(c, spotName.toUpperCase(Locale.getDefault()), m, y, target == -2 && !fromThere, "spot");
                x = chip(c, "FROM THERE", x, y, fromThere, "there");
                y = lastY + 44 * dp;
            }
            ArrayList<Terrain.Peak> P = fromThere ? new ArrayList<Terrain.Peak>() : visible();
            x = m;
            for (int i = 0; i < P.size(); i++) x = chip(c, P.get(i).name.toUpperCase(Locale.getDefault()), x, y, target == i, new Object[]{"peak", i});
            if (!P.isEmpty()) y = lastY + 44 * dp;
            if (P.isEmpty() && Double.isNaN(spotLat)) { text(c, "No peaks in view here; share a place from a maps app", m, y + 14 * dp, 14, dim, Paint.Align.LEFT, false); y += 30 * dp; }
            if (t != null) {
                y += 10 * dp;
                text(c, String.format(Locale.ROOT, "%s · %.1f° · %.1f° UP · %.1f KM", ((String) t[3]).toUpperCase(Locale.getDefault()), (Double) t[0], (Double) t[1], (Double) t[2]), m, y, 10, dim, Paint.Align.LEFT, true);
                y += 26 * dp;
                if (busy || sunUps == null) { text(c, "working out the next year…", m, y, 14, dim, Paint.Align.LEFT, false); y += 26 * dp; }
                else {
                    y = ups(c, "SUN", sunUps, SUN, m, y);
                    y = ups(c, "FULL MOON", moonUps, MOON, m, y);
                }
            }
            cards.end(c, y, dp, q);
            if (Math.abs(bottom - (y + 40 * dp)) > 2 * dp) { bottom = y + 40 * dp; post(new Runnable() { public void run() { requestLayout(); } }); }
        }

        float line(Canvas c, String what, double t, double az, int col, float m, float y) {
            text(c, what, m, y, 11, col, Paint.Align.LEFT, true);
            text(c, t == 0 ? "—" : Days.hm((long) t) + String.format(Locale.ROOT, "  %.0f° %s", az, compass(az)), getWidth() - m, y, 14, Metro.BRIGHT, Paint.Align.RIGHT, true);
            return y + 26 * dp;
        }

        float ups(Canvas c, String what, ArrayList<double[]> L, int col, float m, float y) {
            if (L == null || L.isEmpty()) { text(c, what + ": NOT IN THE NEXT YEAR", m, y, 11, Metro.DIM, Paint.Align.LEFT, true); return y + 26 * dp; }
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE d MMM yyyy HH:mm", Locale.UK);
            for (int i = 0; i < Math.min(4, L.size()); i++) {
                double[] u = L.get(i);
                text(c, what + (u[1] == 1 ? " RISES" : " SETS"), m, y, 11, col, Paint.Align.LEFT, true);
                text(c, df.format(new java.util.Date((long) u[0])) + String.format(Locale.ROOT, "  %.1f° OFF", Math.abs(u[2])), getWidth() - m, y, 12, Metro.BRIGHT, Paint.Align.RIGHT, true);
                y += 24 * dp;
            }
            return y + 8 * dp;
        }

        String compass(double az) { String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"}; return d[(int) Math.round(((az % 360) + 360) % 360 / 45) % 8]; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                Object a = h[1];
                if ("prev".equals(a)) dayOff--; else if ("next".equals(a)) dayOff++; else if ("today".equals(a)) dayOff = 0;
                else if ("spot".equals(a)) { fromThere = false; target = -2; recompute(); }
                else if ("there".equals(a)) { fromThere = !fromThere; if (fromThere) target = -1; recompute(); }
                else if (a instanceof Object[]) { int i = (Integer) ((Object[]) a)[1]; target = target == i ? -1 : i; recompute(); }
                MetroFx.haptic(this, 0);
                invalidate();
                break;
            }
            return true;
        }
    }
}
