package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/** Rewind (search "rewind"; Plays): what you played over a week, a month, this year or ever: hours, top artists,
 *  albums and tracks, the hours of the day you listen, new names and risers; then albums to rediscover (tap to play). */
public class RewindAct extends Activity {
    static final String[] RANGES = {"7 DAYS", "30 DAYS", "THIS YEAR", "ALL"};
    V v;
    int range = 1;
    ArrayList<String[]> plays;
    ArrayList<Object[]> redis;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
        new Thread(new Runnable() { public void run() {
            final ArrayList<String[]> P = Plays.all(RewindAct.this);
            final ArrayList<Object[]> R = Plays.rediscover(P, MusicLib.tracks(RewindAct.this), System.currentTimeMillis());
            runOnUiThread(new Runnable() { public void run() { plays = P; redis = R; v.invalidate(); } });
        } }).start();
    }

    long from() {
        long now = System.currentTimeMillis();
        if (range == 0) return now - 7 * 86400000L;
        if (range == 1) return now - 30 * 86400000L;
        if (range == 2) { Calendar k = Calendar.getInstance(); k.set(Calendar.DAY_OF_YEAR, 1); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); return k.getTimeInMillis(); }
        return 0;
    }

    final class V extends PageView {
        V(Context c) { super(c); }

        float topList(Canvas c, float w, float y, String title, ArrayList<Object[]> L, boolean two) {
            float m = 16 * dp;
            if (L.isEmpty()) return y;
            y += 36 * dp;
            text(c, title, m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            int max = (Integer) L.get(0)[1];
            for (int i = 0; i < Math.min(10, L.size()); i++) {
                String[] n = ((String) L.get(i)[0]).split("\u0001");
                int k = (Integer) L.get(i)[1];
                y += 28 * dp;
                q.setStyle(Paint.Style.FILL); q.setColor(0x22FFFFFF | (Metro.ACCENT & 0x00FFFFFF));
                c.drawRect(m, y - 18 * dp, m + (w - 2 * m) * k / (float) max, y + 6 * dp, q);
                text(c, (i + 1) + "  " + n[0] + (two && n.length > 1 ? " · " + n[1] : ""), m + 6 * dp, y, 14, 0xFFFFFFFF, Paint.Align.LEFT, false);
                text(c, String.valueOf(k), w - m - 6 * dp, y, 11, 0x99FFFFFF, Paint.Align.RIGHT, true);
            }
            return y;
        }

        @Override float draw(Canvas c, float w) {
            float m = 16 * dp, y = header(c, "REWIND");
            if (plays == null) { text(c, "…", m, y + 40 * dp, 16, 0x99FFFFFF, Paint.Align.LEFT, false); return y + 60 * dp; }
            y += 30 * dp;
            float bx = m;
            for (int i = 0; i < RANGES.length; i++) {
                final int k = i;
                bx = (i == range ? solid(c, RANGES[i], bx, y, new Runnable() { public void run() { range = k; } }) : button(c, RANGES[i], bx, y, 0x99FFFFFF, new Runnable() { public void run() { range = k; } })) + 6 * dp;
            }
            y += 34 * dp;
            if (plays.isEmpty()) {
                return wrap(c, "Nothing logged yet. With TN-HUD Link on, every track that plays for half its length (or 4 minutes) is logged here, on the phone only.",
                        m, y + 40 * dp, w - 2 * m, 16, 0x99FFFFFF, false);
            }
            Plays.Stats s = Plays.stats(plays, from(), System.currentTimeMillis() + 1);
            y += 56 * dp;
            text(c, String.format(Locale.ROOT, "%.1f", s.ms / 3600000.0), m, y, 44, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, "HOURS · " + s.plays + " PLAYS · " + s.artists.size() + " ARTISTS", m + 100 * dp, y, 11, 0x99FFFFFF, Paint.Align.LEFT, true);
            text(c, "SINCE " + new java.text.SimpleDateFormat("d MMM yyyy", Locale.UK).format(new java.util.Date(Long.parseLong(plays.get(0)[0]))).toUpperCase(Locale.UK),
                    m + 100 * dp, y - 20 * dp, 10, 0x55FFFFFF, Paint.Align.LEFT, true);
            // hours of the day
            y += 36 * dp;
            text(c, "WHEN", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            int hm = 1; for (int h : s.hours) hm = Math.max(hm, h);
            float bw = (w - 2 * m) / 24f, base = y + 70 * dp;
            q.setStyle(Paint.Style.FILL);
            for (int h = 0; h < 24; h++) {
                q.setColor(Metro.ACCENT);
                float bh = 56 * dp * s.hours[h] / hm;
                c.drawRect(m + h * bw + 1, base - bh, m + (h + 1) * bw - 1, base, q);
                if (h % 6 == 0) text(c, String.format(Locale.ROOT, "%02d", h), m + h * bw, base + 14 * dp, 9, 0x77FFFFFF, Paint.Align.LEFT, true);
            }
            y = base + 14 * dp;
            y = topList(c, w, y, "ARTISTS", s.artists, false);
            y = topList(c, w, y, "ALBUMS", s.albums, true);
            y = topList(c, w, y, "TRACKS", s.tracks, true);
            if (!s.newArtists.isEmpty()) {
                y += 36 * dp;
                text(c, "NEW TO YOU", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(12, s.newArtists.size()); i++) { if (i > 0) sb.append(" · "); sb.append(s.newArtists.get(i)); }
                y = wrap(c, sb.toString(), m, y + 22 * dp, w - 2 * m, 15, 0xDDFFFFFF, false) - 15 * 1.3f * dp;
            }
            if (!s.rising.isEmpty() && range != 3) {
                y += 36 * dp;
                text(c, "RISING", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
                for (Object[] r : s.rising) {
                    y += 24 * dp;
                    text(c, (String) r[0], m, y, 15, 0xFFFFFFFF, Paint.Align.LEFT, false);
                    text(c, "#" + r[1] + ((Integer) r[2] == 0 ? " · NEW" : " · WAS #" + r[2]), w - m, y, 10, 0x99FFFFFF, Paint.Align.RIGHT, true);
                }
            }
            if (redis != null && !redis.isEmpty()) {
                y += 36 * dp;
                text(c, "REDISCOVER", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
                for (int i = 0; i < Math.min(8, redis.size()); i++) {
                    final Object[] a = redis.get(i);
                    y += 30 * dp;
                    text(c, (String) a[0], m, y, 16, 0xFFFFFFFF, Paint.Align.LEFT, false);
                    String sub = (String) a[1] + ((Integer) a[3] > 0 ? " · " + a[3] + " PLAYS, LAST " + new java.text.SimpleDateFormat("MMM yyyy", Locale.UK).format(new java.util.Date((Long) a[4])).toUpperCase(Locale.UK) : "");
                    text(c, sub.toUpperCase(Locale.getDefault()), m, y + 16 * dp, 10, 0x77FFFFFF, Paint.Align.LEFT, true);
                    text(c, "▶", w - m, y + 6 * dp, 18, Metro.ACCENT, Paint.Align.RIGHT, false);
                    tap(0, y - 22 * dp, w, y + 22 * dp, new Runnable() { public void run() {
                        try { startActivity(Plays.playIntent((Long) a[2])); } catch (Throwable t) { Metro.toast(RewindAct.this, "No player"); }
                    } });
                    y += 14 * dp;
                }
            }
            y += 40 * dp;
            button(c, "LIBRARY DOCTOR", m, y, Metro.ACCENT, new Runnable() { public void run() { startActivity(new Intent(RewindAct.this, MusicAct.class)); } });
            return y + 34 * dp;
        }
    }
}
