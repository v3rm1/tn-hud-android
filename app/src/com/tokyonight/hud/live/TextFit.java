package com.tokyonight.hud.live;

import android.graphics.Paint;

/**
 * Text that never runs into other text, for the screens drawn on a canvas (the lock screen, the sys sheet): every
 * piece of text drawn in a frame is recorded as a box; the next one on the same line gets the room between its
 * neighbours (and the screen's edges), its size shrinks to fit that room down to a minimum, and only below the
 * minimum is it cut short with an ellipsis. The first text drawn on a line keeps its size, so the important one
 * (drawn first: the clock, a value) stays big and the labels beside it give way.
 * One per screen; begin() at the start of each frame. Not thread-safe: each screen draws on one thread.
 */
final class TextFit {
    private float[] box = new float[64];                      // {left, top, right, bottom} per text drawn this frame
    private int n;
    float left, right;                                        // the screen's edges, with its margin
    String out;                                               // the text to draw (the input, or cut short)

    float clipL = -Float.MAX_VALUE, clipR = Float.MAX_VALUE;  // a box the text must also stay inside (a tile), or none

    /** a new frame on a screen whose usable width runs from l to r (px) */
    void begin(float l, float r) { n = 0; left = l; right = r; unclip(); }

    /** keep the text inside l..r too (a tile's own width) until unclip() */
    void clip(float l, float r) { clipL = l; clipR = r; }
    void unclip() { clipL = -Float.MAX_VALUE; clipR = Float.MAX_VALUE; }

    /**
     * fit s, anchored at x on baseline y with alignment a, at size px: returns the size to use (between min and size)
     * and sets out; the paint must already have the typeface. record: whether later text must keep clear of it
     */
    float fit(Paint p, String s, float x, float y, Paint.Align a, float size, float min, boolean record) {
        out = s;
        if (s == null || s.isEmpty()) return size;
        p.setTextSize(size);
        float w = p.measureText(s), top = y - size * 0.80f, bot = y + size * 0.22f;
        float lo = Math.max(left, clipL), hi = Math.min(right, clipR);
        float e0 = a == Paint.Align.LEFT ? x : a == Paint.Align.RIGHT ? x - w : x - w / 2, e1 = e0 + w;   // where it would go
        for (int i = 0; i < n; i++) {                         // the neighbours on this line close the room in
            int j = i * 4;
            if (box[j + 3] <= top || box[j + 1] >= bot) continue;
            float bw = box[j + 2] - box[j], ov = Math.min(e1, box[j + 2]) - Math.max(e0, box[j]);
            if (bw > 0 && ov > 0.6f * bw) continue;               // mostly under it: drawn there on purpose (the clock's holo copy)
            if (box[j + 2] <= x) lo = Math.max(lo, box[j + 2] + size * 0.5f);
            else if (box[j] >= x) hi = Math.min(hi, box[j] - size * 0.5f);
            // a box over the anchor itself: drawn on purpose there (a shadow copy, a ring's label); left alone
        }
        float room = a == Paint.Align.LEFT ? hi - x : a == Paint.Align.RIGHT ? x - lo : 2 * Math.min(x - lo, hi - x);
        float use = size;
        if (room > 0 && w > room) {
            use = Math.max(min, size * room / w);
            p.setTextSize(use);
            w = p.measureText(s);
            if (w > room) { out = cut(p, s, room); w = p.measureText(out); }
        }
        if (record) add(a == Paint.Align.LEFT ? x : a == Paint.Align.RIGHT ? x - w : x - w / 2, y - use * 0.80f, w, y + use * 0.22f);
        p.setTextSize(use);
        return use;
    }

    private void add(float l, float t, float w, float b) {
        if ((n + 1) * 4 > box.length) box = java.util.Arrays.copyOf(box, box.length * 2);
        int j = n++ * 4;
        box[j] = l; box[j + 1] = t; box[j + 2] = l + w; box[j + 3] = b;
    }

    static String cut(Paint p, String s, float room) {
        for (int i = s.length() - 1; i > 0; i--) { String t = s.substring(0, i).trim() + "…"; if (p.measureText(t) <= room) return t; }
        return "…";
    }
}
