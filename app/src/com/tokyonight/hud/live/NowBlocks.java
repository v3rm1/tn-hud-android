package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.HashMap;

/** What is happening (NowPick) in words, one under the other beside the day's thread; a track, a charge or a timer with its line under it (Reach). Drawn for the home (HomeNow) and the lock (LockClean). */
final class NowBlocks {
    ArrayList<NowPick.Subject> all = new ArrayList<NowPick.Subject>();
    private final HashMap<String, Reach> lines = new HashMap<String, Reach>();
    private final HashMap<String, Long> since = new HashMap<String, Long>();
    /** {RectF, Runnable, opens something} as drawn: the words first */
    final ArrayList<Object[]> hits = new ArrayList<Object[]>(); RectF track;                       // the track's line: a finger on it seeks
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    static final float LINE = 22;

    /** a message that is done with stays a moment, drawn into the thread; true while it does. fx: with movement */
    boolean set(ArrayList<NowPick.Subject> L, long now, boolean fx) {
        java.util.HashSet<String> k = new java.util.HashSet<String>(); for (NowPick.Subject s : L) k.add(s.id());
        if (gone != null) { if (now - goneAt < OUT) return true; gone = null; }
        else if (fx) for (NowPick.Subject s : all) if (s.note != null && !k.contains(s.id())) { gone = s; goneAt = now; return true; }
        for (String x : k) if (!since.containsKey(x)) since.put(x, now); all = L; lines.keySet().retainAll(k); since.keySet().retainAll(k); return false;
    }
    static final long OUT = 260; NowPick.Subject gone; private long goneAt;
    /** one that is still on its way down the thread shows from then on */
    void hold(String note, long until) { for (NowPick.Subject s : all) if (note.equals(s.note)) since.put(s.id(), until); }
    /** the one at a height, or null */
    NowPick.Subject subject(float at, float sd) {
        float y = 0;
        for (int i = 0; i < all.size(); i++) { float h = tall(all.get(i), i == 0) * sd; if (at >= y && at < y + h) return all.get(i); y += h; }
        return null;
    }
    /** the middle of its first line, from the top of these, or -1 */
    float lineOf(NowPick.Subject q, float sd) { float y = 0; for (int i = 0; i < all.size(); i++) { if (all.get(i) == q) return y + 20 * sd; y += tall(all.get(i), i == 0) * sd; } return -1; }
    float lineOf(String note, float sd) { for (NowPick.Subject s : all) if (note.equals(s.note)) return lineOf(s, sd); return -1; }

    // what can be done: a line of words, or all of it, one under the other (after "more")
    String wide = ""; private boolean every; private long outAt = -1; Runnable grew;
    private static Options.Opts opts(NowPick.Subject s) { Options.Opts o = new Options.Opts(); for (int k = 0; k < s.words.length; k++) o.add(s.words[k], s.does[k]); return o; }
    private int ways(NowPick.Subject s) { return s.words.length == 0 ? 0 : s.id().equals(wide) ? Options.rows(opts(s), every) : 1; }
    private float out() { float g = outAt < 0 ? 1 : Motion.out((Motion.now() - outAt) / 300f); if (g >= 1) outAt = -1; return g; }

    /** heights in sp-scaled dp: the title, a line of words (two for a message), what can be done, its line */
    private float tall(NowPick.Subject s, boolean first) {
        return (first ? 40 : 36) + (s.line.isEmpty() ? 0 : s.run ? 20 : 40) + (s.words.length > 0 ? ways(s) * Options.STEP + 6 : 6) + (s.run ? LINE + 6 : 0) + 10;
    }
    float height(float sd) { float h = 0; for (int i = 0; i < all.size(); i++) h += tall(all.get(i), i == 0) * sd; return h; }

    /** where they stand, for the thread: from y, the first parts it fully */
    void beside(DayThread.Marks m, float y, float sd, float hour) { for (int i = 0; i < all.size(); i++) { float h = tall(all.get(i), i == 0) * sd; m.add(y, y + h - 12 * sd, Math.max(0.3f, Math.min(1, all.get(i).weight / 90f)) * (i == 0 ? 1 : 0.7f), hour);
        NowPick.Subject s = all.get(i); int n = ways(s); if ((n > 0 || !s.line.isEmpty()) && s != gone) {
            float at = y + (i == 0 ? 32 : 28) * sd, q = Math.max(0, Math.min(1, (Motion.now() - since.get(s.id())) / 340f));
            DayThread.Tree b = Threaded.tree(y + (i == 0 ? 33 : 29) * sd, s.col, sd, 1);
            if (!s.line.isEmpty()) { b.at.add(at + 12 * sd); at += (s.run ? 20 : 40) * sd; }
            if (n > 0 && b.at.isEmpty()) b.at.add(at + (4 + 0.5f * Options.STEP) * sd); b.grow = s.id().equals(wide) ? Math.min(q, out()) : q; m.trees.add(b);
        } y += h; } }

    private float say(Canvas c, String s, float x, float y, float size, android.graphics.Typeface f, int col, int a, float room, boolean right) {
        if (s.isEmpty() || room < size) return 0;
        tp.setTypeface(f);
        tp.setTextSize(size);
        tp.setFontFeatureSettings("tnum");
        tp.setColor(HomeTimeline.withA(col, a));
        String t = Metro.shrink(tp, s, room);
        float w = tp.measureText(t);
        c.drawText(t, right ? x - w : x, y, tp);
        return w;
    }

    /** at 0, 0, w wide. True while it moves. */
    boolean draw(Canvas c, float w, float dp, float sd, boolean fx, long now) {
        hits.clear(); track = null; float y = 0; boolean moves = false; android.graphics.Typeface light = MetroShade.light, reg = MetroShade.regular;
        final float X = Threaded.TIME * sd;                        // the times by the thread, the rest beside them
        for (int i = 0; i < all.size(); i++) {
            NowPick.Subject s = all.get(i);
            boolean first = i == 0;
            float h = tall(s, first) * sd, q = fx ? Math.max(0, Math.min(1, (now - since.get(s.id())) / 340f)) : 1, out = s == gone ? Math.min(1, (now - goneAt) / (OUT * 0.8f)) : 0;
            int a = Math.round(255 * q * (1 - out));
            moves |= q < 1 || s == gone;
            float ts = (first ? 26 : 21) * sd, b = y + (first ? 28 : 24) * sd;
            c.save(); c.translate(-(1 - Motion.spring(q)) * 28 * dp - 38 * dp * out * out, 0);                    // out of the thread, and back into it
            tp.setTypeface(reg);
            tp.setTextSize(14 * sd);
            float bw = Math.min(w * 0.5f, tp.measureText(s.big));
            say(c, s.big, w, b, 14 * sd, reg, s.col, a, w * 0.5f, true);
            say(c, s.at, 0, b, 14 * sd, reg, s.col, a, X - 5 * dp, false);
            say(c, s.title, X, b, ts, light, Metro.TEXT, a, w - X - bw - 12 * dp, false);
            float yy = y + (first ? 32 : 28) * sd;
            if (!s.line.isEmpty()) {
                yy += 16 * sd;
                tp.setTypeface(reg);
                tp.setTextSize(14 * sd);
                int n = s.run ? s.line.length() : tp.breakText(s.line, true, w - X, null);
                if (n < s.line.length()) { int sp = s.line.lastIndexOf(' ', n); if (sp > n / 2) n = sp; }
                say(c, s.line.substring(0, n).trim(), X, yy, 14 * sd, reg, Metro.SUB, a, w - X, false);
                yy += 4 * sd;
                if (!s.run) {
                    yy += 16 * sd;
                    if (n < s.line.length()) say(c, s.line.substring(n).trim(), X, yy, 14 * sd, reg, Metro.SUB, a, w - X, false);
                    yy += 4 * sd;
                }
            }
            if (s.words.length > 0) {
                final String id = s.id();
                boolean full = id.equals(wide);
                Options.Opts o = opts(s);
                yy += 4 * sd;
                Runnable all1 = grew == null ? null : new Runnable() {
                    public void run() { every = id.equals(wide); wide = id; outAt = Motion.now(); grew.run(); }
                };
                tp.setTextSize(14 * sd);
                if (full) Options.down(c, tp, o, every, X, yy, w - X, 15 * sd, sd / dp, s.col, Metro.TEXT, a, fx ? out() : 1, dp, hits, all1);
                else Options.draw(c, tp, MetroStart.self, s.title, o, X, Metro.mid(tp, yy + Options.STEP / 2f * sd), w - X, 14 * sd, s.col, Metro.SUB, a, dp, hits, all1);
                yy += ways(s) * Options.STEP * sd;
                moves |= outAt >= 0;
            }
            c.restore();
            if (s.run) {
                float at = yy + 4 * sd + LINE / 2 * sd; byte[] wave = s.seek && MetroStart.self != null ? SongWave.now(MetroStart.self.l) : null;
                if (wave != null) SongWave.draw(c, p, wave, X, at, w - X, LINE * sd, s.level, HomeTimeline.withA(s.col, 255), dp);
                else {
                    Reach l = lines.get(s.id());
                    if (l == null) lines.put(s.id(), l = new Reach());
                    c.save();
                    c.translate(X, 0);
                    moves |= l.draw(c, p, w - X, at, s.level, s.col, fx, dp, now);
                    c.restore();
                }
                if (s.seek) track = new RectF(X, at - 11 * sd, w, at + 24 * sd);
            }
            if (s.id().equals(wide) && grew != null) hits.add(new Object[]{
                new RectF(0, y, w, y + h - 8 * sd), new Runnable() { public void run() { wide = ""; every = false; grew.run(); } }, true
            });
            else if (s.open != null && s != gone) hits.add(new Object[]{new RectF(0, y, w, y + h - 8 * sd), s.open, true});
            y += h;
        }
        return moves;
    }

    Object[] at(float x, float y) { for (Object[] o : hits) if (((RectF) o[0]).contains(x, y)) return o; return null; }
    String said() {
        StringBuilder b = new StringBuilder();
        for (NowPick.Subject s : all) b.append(s.at).append(s.at.isEmpty() ? "" : " ").append(s.title).append(", ").append(s.big).append(", ").append(s.line).append(". ");
        return b.toString();
    }
}
