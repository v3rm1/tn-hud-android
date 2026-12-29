package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;

import java.util.ArrayList;

/** The day as a map of its phases (search "phases"; Forecast, Phases): each a word along a straight line, in the order they usually begin, joined
 *  by strokes as thick as you usually pass from one to the other. A tap on one leaves only its ways and says how long it lasts and what follows. */
public class PhasesAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final V v = new V(this); PageView.host(this, v);
        if (Forecast.model == null) {
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            Bg.run(new Runnable() { public void run() { Forecast.build(PhasesAct.this); h.post(new Runnable() { public void run() { v.read = true; v.invalidate(); } }); } });
        } else v.read = true;
    }

    static final class V extends PageView {
        boolean read; private int on = -1;
        V(Context c) { super(c); }

        @Override float draw(Canvas c, float w) {
            float m = 16 * dp, y = header(c, "PHASES") + 24 * dp; Forecast.Model f = Forecast.model; ArrayList<Forecast.Place> P = f == null || f.days < 5 ? null : f.map();
            if (P == null || P.isEmpty()) return wrap(c, read ? "Too little is known yet: this needs about five days of apps opened and places visited." : "Looking\u2026", m, y, w - 2 * m, 15, Metro.SUB, false);
            y = wrap(c, "What your days are made of. The thicker a stroke, the more often you pass that way. Tap one for its own.", m, y, w - 2 * m, 13, Metro.SUB, false) + 26 * dp;
            float line = m + 84 * dp, step = 74 * dp, top = y; int n = P.size(), now = Forecast.phaseNow();
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.2f * dp); q.setColor(Metro.LINE); c.drawLine(line, top, line, top + (n - 1) * step, q);
            for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) {                                 // the ways, to the left of the line: down where the day goes on, up where it goes back
                double s = P.get(a).to[b];
                if (a == b || s < (on == a ? 0.05 : 0.2) || on >= 0 && on != a) continue;
                float y0 = top + a * step, y1 = top + b * step, bow = Math.min(76, 12 + 13 * Math.abs(a - b)) * dp;
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth((float) (0.8 + 5 * s) * dp); q.setColor(HomeTimeline.withA(DayThread.ink(P.get(a).hour), on == a ? 0xFF : 0x90));
                c.drawArc(new RectF(line - bow, Math.min(y0, y1), line + bow, Math.max(y0, y1)), 90, 180, false, q);
            }
            for (int i = 0; i < n; i++) {
                final int k = i; Forecast.Place p = P.get(i); float at = top + i * step, x = line + 16 * dp; int col = on < 0 || on == i || P.get(on).to[i] >= 0.05 ? Metro.TEXT : Metro.DIM;
                text(c, p.name, x, at + 2 * dp, 17, i == now ? Metro.ACCENT : col, Paint.Align.LEFT, false);
                String s = Trace.clock(p.hour * 60) + ", " + span(p.minutes) + (i == now ? ", now" : "");
                if (on >= 0 && on != i && P.get(on).to[i] >= 0.05) s = Math.round(P.get(on).to[i] * 100) + " % go here";
                text(c, s, x, at + 20 * dp, 12, on >= 0 && on != i && P.get(on).to[i] >= 0.05 ? DayThread.ink(P.get(on).hour) : Metro.SUB, Paint.Align.LEFT, false);
                tap(0, at - 28 * dp, w, at + 34 * dp, new Runnable() { public void run() { on = on == k ? -1 : k; invalidate(); } });
            }
            y = top + (n - 1) * step + 62 * dp;
            if (on >= 0) { Forecast.Place p = P.get(on); y = wrap(c, "Usually begins about " + Trace.clock(p.hour * 60) + " and lasts " + span(p.minutes) + "; " + Math.round(p.share * 100) + " % of your time.", m, y, w - 2 * m, 15, Metro.TEXT, false); }
            String d = Forecast.phase();
            return d == null ? y : wrap(c, d, m, y + 8 * dp, w - 2 * m, 13, Metro.SUB, false);
        }
        private static String span(int min) { return Depart.span(min); }
    }
}
