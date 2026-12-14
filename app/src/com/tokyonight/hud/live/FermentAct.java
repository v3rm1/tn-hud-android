package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Locale;

/** Ferments and doughs (Ferment): what is going with its next check, START for a new one, DONE to log how it went;
 *  then the log. Search "ferments". */
public class FermentAct extends Activity {
    V v;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
    }

    @Override protected void onResume() { super.onResume(); if (v != null) v.invalidate(); }

    void newOne() {
        String[] names = new String[Ferment.KINDS.length];
        for (int i = 0; i < names.length; i++) names[i] = (String) Ferment.KINDS[i][0];
        PageView.pick(this, "Start", names, new Glass.Pick() { public void on(int w) { Ferment.start(FermentAct.this, w); v.invalidate(); } });
    }

    void done(final String id) {
        PageView.pick(this, "How did it go?", new String[]{"Good", "Meh", "Threw it out"}, new Glass.Pick() { public void on(final int w) {
            PageView.ask(FermentAct.this, "A note for next time", "e.g. less salt, warmer spot", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                    new PageView.Got() { public void on(String s) { Ferment.end(FermentAct.this, id, w == 0 ? 2 : 1, w == 2 ? ("thrown out" + (s.isEmpty() ? "" : "; " + s)) : s); v.invalidate(); } });
        } });
    }

    void temp() {
        PageView.ask(this, "Kitchen temperature (°C)", "21", String.format(Locale.ROOT, "%.0f", Ferment.temp(this)), android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL,
                new PageView.Got() { public void on(String s) { try { Prefs.of(FermentAct.this).edit().putFloat("fmTemp", Float.parseFloat(s.replace(',', '.'))).apply(); } catch (Throwable ignored) { } v.invalidate(); } });
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Days & notes"; }

        @Override float draw(Canvas c, float w) {
            float m = 16 * dp, y = header(c, "FERMENTS");
            Context x = getContext();
            ArrayList<String[]> L = Ferment.log(x);
            long now = System.currentTimeMillis();
            int going = 0;
            for (String[] f : L) if ("0".equals(f[4])) going++;
            y += 46 * dp;
            text(c, String.valueOf(going), m, y, 44, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, "GOING", m + 60 * dp, y, 11, 0x99FFFFFF, Paint.Align.LEFT, true);
            final String tl = String.format(Locale.ROOT, "KITCHEN %.0f °C", Ferment.temp(x));
            text(c, tl, w - m, y, 11, Metro.ACCENT, Paint.Align.RIGHT, true);
            tap(w / 2, y - 30 * dp, w, y + 10 * dp, new Runnable() { public void run() { temp(); } });
            y += 24 * dp;
            for (int i = L.size() - 1; i >= 0; i--) {
                final String[] f = L.get(i);
                if (!"0".equals(f[4])) continue;
                int kind = Integer.parseInt(f[1]);
                long st = Long.parseLong(f[2]);
                y += 26 * dp;
                row(c, (String) Ferment.KINDS[kind][0], m, y, 20, 0xFFFFFFFF, false, Ferment.ago(now - st), 11, 0x99FFFFFF, w);
                y += 8 * dp;
                double t = Double.parseDouble(f[3]);
                for (Object[] p : Ferment.timeline(kind, st, t)) {
                    long at = (Long) p[0];
                    boolean past = at <= now;
                    y += 20 * dp;
                    text(c, (at - now > 86400000L ? new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(at)).toUpperCase(Locale.UK) : Days.hm(at)),
                            m, y, 11, past ? 0x55FFFFFF : Metro.ACCENT, Paint.Align.LEFT, true);
                    y = wrap(c, (String) p[1], m + 80 * dp, y, w - 2 * m - 80 * dp, 14, past ? 0x66FFFFFF : 0xDDFFFFFF, false) - 14 * 1.3f * dp;
                }
                String g = Ferment.lastGood(L, kind);
                if (!g.isEmpty()) { y += 22 * dp; y = wrap(c, g, m, y, w - 2 * m, 12, 0x99FFFFFF, false) - 12 * 1.3f * dp; }
                y += 14 * dp;
                float fb = button(c, "DONE", m, y, Metro.ACCENT, new Runnable() { public void run() { done(f[0]); } });
                final String fname = (String) Ferment.KINDS[kind][0];
                button(c, "NOTE \u203a DAILY", fb + 8 * dp, y, HomeData.VIOLET, new Runnable() { public void run() {
                    PageView.ask(FermentAct.this, "Taste / progress note", "e.g. tangy, bubbly, +1d", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                            new PageView.Got() { public void on(String s) {
                                if (!s.trim().isEmpty()) Metro.toast(FermentAct.this, Integrations.appendDaily(FermentAct.this, "Ferment (" + fname + "): " + s.trim()));
                            } });
                } });
                y += 40 * dp;
                rule(c, y, w);
            }
            y += 20 * dp;
            solid(c, "+ START", m, y, new Runnable() { public void run() { newOne(); } });
            y += 60 * dp;
            int shown = 0;
            for (int i = L.size() - 1; i >= 0 && shown < 30; i--) {
                String[] f = L.get(i);
                if ("0".equals(f[4])) continue;
                if (shown == 0) { text(c, "LOG", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true); y += 10 * dp; }
                shown++;
                int kind = Integer.parseInt(f[1]);
                long h = Long.parseLong(f[4]) - Long.parseLong(f[2]);
                y += 24 * dp;
                String r = "2".equals(f[5]) ? "GOOD" : f[6].startsWith("thrown out") ? "BINNED" : "MEH";
                text(c, (String) Ferment.KINDS[kind][0], m, y, 16, 0xDDFFFFFF, Paint.Align.LEFT, false);
                text(c, r, w - m, y, 11, "GOOD".equals(r) ? Metro.ACCENT : 0x99FFFFFF, Paint.Align.RIGHT, true);
                y += 16 * dp;
                text(c, new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(Long.parseLong(f[2]))).toUpperCase(Locale.UK) + " · " + f[3] + " °C · " + Ferment.ago(h)
                        + (f[6].isEmpty() ? "" : " · " + f[6]), m, y, 10, 0x77FFFFFF, Paint.Align.LEFT, true);
            }
            return y;
        }
    }
}
