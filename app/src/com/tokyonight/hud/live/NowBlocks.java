package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.HashMap;

/** What is happening (NowPick) in words, one under the other beside the day's thread; a track, a charge or a timer with its line branching off the thread. Drawn for the home (HomeNow) and the lock (LockClean). */
final class NowBlocks {
    ArrayList<NowPick.Subject> all = new ArrayList<NowPick.Subject>(); private final HashMap<String, Strands> lines = new HashMap<String, Strands>(); private final HashMap<String, Long> since = new HashMap<String, Long>();
    /** {RectF, Runnable, opens something} as drawn: the words first */
    final ArrayList<Object[]> hits = new ArrayList<Object[]>(); RectF track;                       // the track's line: a finger on it seeks
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    static final float LINE = 34;

    void set(ArrayList<NowPick.Subject> L, long now) {
        java.util.HashSet<String> k = new java.util.HashSet<String>(); for (NowPick.Subject s : L) { k.add(s.key); if (!since.containsKey(s.key)) since.put(s.key, now); }
        all = L; lines.keySet().retainAll(k); since.keySet().retainAll(k);
    }

    /** heights in sp-scaled dp: the title, a line of words (two for a message), what can be done, its line */
    private static float tall(NowPick.Subject s, boolean first) { return (first ? 36 : 32) + (s.line.isEmpty() ? 0 : s.form < 0 ? 40 : 20) + (s.words.length > 0 ? 34 : 6) + (s.form >= 0 ? LINE + 6 : 0) + 10; }
    float height(float sd) { float h = 0; for (int i = 0; i < all.size(); i++) h += tall(all.get(i), i == 0) * sd; return h; }

    /** where they stand, for the thread: from y, the first parts it fully */
    void beside(DayThread.Marks m, float y, float sd, float hour) { for (int i = 0; i < all.size(); i++) { float h = tall(all.get(i), i == 0) * sd; m.add(y, y + h - 12 * sd, Math.max(0.3f, Math.min(1, all.get(i).weight / 90f)) * (i == 0 ? 1 : 0.7f), hour); y += h; } }

    private float say(Canvas c, String s, float x, float y, float size, android.graphics.Typeface f, int col, int a, float room, boolean right) {
        if (s.isEmpty() || room < size) return 0; tp.setTypeface(f); tp.setTextSize(size); tp.setFontFeatureSettings("tnum"); tp.setColor(HomeTimeline.withA(col, a)); String t = Metro.shrink(tp, s, room); float w = tp.measureText(t); c.drawText(t, right ? x - w : x, y, tp); return w;
    }

    /** at 0, 0, w wide; lead: how far left the thread runs. True while it moves. */
    boolean draw(Canvas c, float w, float lead, float dp, float sd, boolean fx, long now) {
        hits.clear(); track = null; float y = 0; boolean moves = false; android.graphics.Typeface light = MetroShade.light, reg = MetroShade.regular;
        for (int i = 0; i < all.size(); i++) {
            NowPick.Subject s = all.get(i); boolean first = i == 0; float h = tall(s, first) * sd, q = fx ? Math.max(0, Math.min(1, (now - since.get(s.key)) / 300f)) : 1; int a = Math.round(255 * q); moves |= q < 1; float ts = (first ? 26 : 21) * sd, b = y + (first ? 28 : 24) * sd;
            c.save(); c.translate(-(1 - Motion.spring(q)) * 20 * dp, 0);                    // out of the thread
            tp.setTypeface(reg); tp.setTextSize(14 * sd); float bw = Math.min(w * 0.5f, tp.measureText(s.big)); say(c, s.big, w, b, 14 * sd, reg, s.col, a, w * 0.5f, true); say(c, s.title, 0, b, ts, light, Metro.TEXT, a, w - bw - 12 * dp, false);
            float yy = b;
            if (!s.line.isEmpty()) {
                yy += 20 * sd; tp.setTypeface(reg); tp.setTextSize(14 * sd); int n = s.form >= 0 ? s.line.length() : tp.breakText(s.line, true, w, null); if (n < s.line.length()) { int sp = s.line.lastIndexOf(' ', n); if (sp > n / 2) n = sp; }
                say(c, s.line.substring(0, n).trim(), 0, yy, 14 * sd, reg, Metro.SUB, a, w, false); if (s.form < 0) { yy += 20 * sd; if (n < s.line.length()) say(c, s.line.substring(n).trim(), 0, yy, 14 * sd, reg, Metro.SUB, a, w, false); }
            }
            if (s.words.length > 0) {
                yy += 28 * sd; float x = 0; for (int k = 0; k < s.words.length; k++) { float ww = say(c, s.words[k], x, yy, 14 * sd, reg, k == 0 ? s.col : Metro.SUB, a, w - x, false); hits.add(new Object[]{new RectF(x - 10 * dp, yy - 26 * sd, x + ww + 11 * dp, yy + 14 * sd), s.does[k], false}); x += ww + 22 * dp; }
            }
            c.restore();
            if (s.form >= 0) {
                Strands l = lines.get(s.key); if (l == null) lines.put(s.key, l = new Strands()); float top = yy + 10 * sd, lh = LINE * sd; c.save(); c.translate(0, top); moves |= l.draw(c, p, s.form, w, lh, lead, s.level, s.beat, s.col, fx, dp, now); c.restore();
                if (s.form == Strands.WAVE) track = new RectF(0, top, w, top + lh);
            }
            if (s.open != null) hits.add(new Object[]{new RectF(0, y, w, y + h - 8 * sd), s.open, true}); y += h;
        }
        return moves;
    }

    Object[] at(float x, float y) { for (Object[] o : hits) if (((RectF) o[0]).contains(x, y)) return o; return null; }
    String said() { StringBuilder b = new StringBuilder(); for (NowPick.Subject s : all) b.append(s.title).append(", ").append(s.big).append(", ").append(s.line).append(". "); return b.toString(); }
}
