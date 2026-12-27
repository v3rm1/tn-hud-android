package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/** The day's thread pulled apart by two fingers: a stretch of it in five-minute steps, with everything that falls into each (events and
 *  their ends, when to leave, departures, tasks). HomeThread holds and draws it. lines() is pure (ThreadTest). */
final class Apart {
    static final long STEP = 300000L; static final float ROW = 42;       // dp a step

    static final class Line { long at; String name = "", more = ""; int col; Runnable open; }

    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG); final ArrayList<Object[]> hits = new ArrayList<Object[]>();

    /** n steps from a time: what begins or ends in each; the first by name, how many more beside it */
    static ArrayList<Line> lines(List<HomeData.Item> L, long from, int n) {
        ArrayList<Line> R = new ArrayList<Line>(); from = from / STEP * STEP;
        for (int i = 0; i < n; i++) {
            Line l = new Line(); l.at = from + i * STEP; int k = 0;
            for (HomeData.Item e : L) {
                if (e.allDay) continue;
                boolean starts = e.at >= l.at && e.at < l.at + STEP, ends = e.kind == HomeData.EVENT && e.end > e.at && e.end >= l.at && e.end < l.at + STEP;
                if (!starts && !ends) continue;
                if (k++ == 0) {
                    l.name = starts ? TimelinePlain.calm(e.title) : TimelinePlain.calm(e.title) + " ends";
                    l.more = starts ? e.line() : "";
                    l.col = e.due ? HomeData.RED : 0;
                    l.open = e.open;
                }
            }
            if (k > 1) l.more = (l.more.isEmpty() ? "" : l.more + ", ") + "and " + (k - 1) + " more"; R.add(l);
        }
        return R;
    }

    /** from x0, between y0 and y1, the middle of it the time mid; z: how far apart (0..1) */
    void draw(Canvas c, List<HomeData.Item> L, long mid, long now, float x0, float y0, float x1, float y1, float tickX, float z, float dp, float sd) {
        hits.clear();
        float row = ROW * dp * Math.max(1, sd / dp) * (0.35f + 0.65f * z), my = (y0 + y1) / 2;
        int half = (int) Math.ceil((y1 - y0) / 2 / row) + 1;
        long first = (mid / STEP - half) * STEP;
        int a = Math.round(255 * z);
        float X = x0 + Threaded.TIME * sd;
        tp.setTextAlign(Paint.Align.LEFT); c.save(); c.clipRect(0, y0, x1, y1);
        for (Line l : lines(L, first, 2 * half + 1)) {
            float y = my + (l.at - mid) / (float) STEP * row, fade = Math.max(0, Math.min(1, Math.min(y - y0, y1 - y) / (26 * dp)));
            if (fade <= 0) continue;
            int al = Math.round(a * fade * (l.at + STEP <= now ? 0.45f : 1));
            boolean some = !l.name.isEmpty();
            tp.setTypeface(MetroShade.regular);
            tp.setTextSize(13 * sd);
            tp.setColor(HomeTimeline.withA(some ? MetroIcons.bright(DayThread.hue(DayThread.hour(l.at))) : Metro.DIM, al));
            c.drawText(Day.hm(l.at), x0, Metro.mid(tp, y), tp);
            tp.setColor(HomeTimeline.withA(some ? Metro.TEXT : Metro.DIM, al)); c.drawRect(tickX, y - 0.7f * dp, tickX + (some ? 10 : 6) * dp, y + 0.7f * dp, tp); if (!some) continue;
            tp.setTextSize(16 * sd);
            tp.setColor(HomeTimeline.withA(l.col == 0 ? Metro.TEXT : l.col, al));
            c.drawText(Metro.shrink(tp, l.name, x1 - X), X, Metro.mid(tp, y - (l.more.isEmpty() ? 0 : 6 * sd)), tp);
            if (!l.more.isEmpty()) { tp.setTextSize(12 * sd); tp.setColor(HomeTimeline.withA(Metro.SUB, al)); c.drawText(Metro.shrink(tp, l.more, x1 - X), X, Metro.mid(tp, y + 11 * sd), tp); }
            if (l.open != null) hits.add(new Object[]{new RectF(x0, y - row / 2, x1, y + row / 2), l.open});
        }
        c.restore();
    }
}
