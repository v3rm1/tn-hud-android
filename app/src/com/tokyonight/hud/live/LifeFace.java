package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.HashSet;
import java.util.Locale;
import java.util.Random;

/**
 * The screen saver's Life face (Settings › Screen saver › Face): Conway's Game of Life on a wrapping grid, where every
 * notification drops a glider in its app's colour, so a busy day grows a busier colony. A newborn cell takes the
 * colour most of its three parents have. A small clock and the generation sit in a corner. When the colony dies down
 * or settles into a loop, a few R-pentominoes restart it. A tap drops one where you touched. Four generations a second,
 * one in a dark room (dimmed); all of it on the phone, from the notifications TN-HUD already sees.
 */
final class LifeFace {
    final Context c;
    final float dp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Random rnd = new Random();
    int cols, rows;
    int[] col, nxt;                                                 // 0 dead, else the cell's colour
    long gen; int pop;
    final HashSet<String> seen = new HashSet<String>();            // notification keys that already dropped a glider
    final long[] hist = new long[24]; int still;                   // recent board hashes: a loop means it has settled
    long lastStep;

    LifeFace(Context c) { this.c = c; dp = c.getResources().getDisplayMetrics().density; }

    static final int[][] GLIDER = {{1, 0}, {2, 1}, {0, 2}, {1, 2}, {2, 2}};
    static final int[][] RPENT = {{1, 0}, {2, 0}, {0, 1}, {1, 1}, {1, 2}};

    void size(int W, int H) {
        int cell = Math.round(9 * dp);
        int cw = Math.max(20, W / cell), ch = Math.max(20, H / cell);
        if (cw == cols && ch == rows) return;
        cols = cw; rows = ch; col = new int[cols * rows]; nxt = new int[cols * rows]; gen = 0;
        for (int i = 0; i < col.length; i++) if (rnd.nextFloat() < 0.10f) col[i] = 0xFF565F89;   // a dim soup to start from
    }

    void put(int[][] shape, int x, int y, int colour) {
        boolean fx = rnd.nextBoolean(), fy = rnd.nextBoolean(), sw = rnd.nextBoolean();   // any of the eight orientations
        for (int[] s : shape) {
            int a = fx ? 2 - s[0] : s[0], b = fy ? 2 - s[1] : s[1];
            if (sw) { int t = a; a = b; b = t; }
            col[idx(x + a, y + b)] = colour;
        }
    }

    int idx(int x, int y) { return ((y % rows + rows) % rows) * cols + ((x % cols + cols) % cols); }

    /** a glider for each notification not seen before */
    void feed() {
        String[] keys = Link.nKey, pk = Link.nPkg;
        for (int i = 0; i < keys.length; i++) {
            if (!seen.add(keys[i])) continue;
            String pkg = i < pk.length ? pk[i] : "";
            put(GLIDER, rnd.nextInt(cols), rnd.nextInt(rows), 0xFF000000 | MetroIcons.colour(c, pkg));
        }
    }

    void tap(float x, float y, int W, int H) {
        if (cols == 0) return;
        put(RPENT, (int) (x / W * cols), (int) (y / H * rows), Metro.ACCENT | 0xFF000000);
    }

    void step() {
        int n = 0; long hash = 1469598103934665603L;
        int[] cnt = new int[8]; int[] cc = new int[8];
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
            int k = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dy == 0) continue;
                int v = col[idx(x + dx, y + dy)];
                if (v != 0) cc[k++] = v;
            }
            int me = col[y * cols + x], out = 0;
            if (me != 0 && (k == 2 || k == 3)) out = me;
            else if (me == 0 && k == 3) out = cc[0] == cc[1] || cc[0] == cc[2] ? cc[0] : cc[1] == cc[2] ? cc[1] : cc[rnd.nextInt(3)];   // the parents' colour
            nxt[y * cols + x] = out;
            if (out != 0) { n++; hash = (hash ^ (y * cols + x)) * 1099511628211L; }
        }
        int[] t = col; col = nxt; nxt = t;
        gen++; pop = n;
        boolean loop = false;
        for (long h : hist) if (h == hash) loop = true;
        hist[(int) (gen % hist.length)] = hash;
        still = loop ? still + 1 : 0;
        if (pop < cols * rows / 60 || still > 40) {                  // died down or stuck in a loop: restart in places
            for (int i = 0; i < 3; i++) put(RPENT, rnd.nextInt(cols), rnd.nextInt(rows), 0xFF000000 | Metro.ACCENT);
            still = 0;
        }
    }

    /** ms until the next frame */
    long draw(Canvas cv, int W, int H, boolean dark) {
        size(W, H);
        feed();
        long now = android.os.SystemClock.uptimeMillis(), every = dark ? 1000 : 250;
        if (now - lastStep >= every) { step(); lastStep = now; }
        float cw = W / (float) cols, ch = H / (float) rows, r = Math.min(cw, ch) * 0.38f;
        p.setStyle(Paint.Style.FILL);
        int alpha = dark ? 0x55 : 0xE6;
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
            int v = col[y * cols + x];
            if (v == 0) continue;
            p.setColor((alpha << 24) | (v & 0xFFFFFF));
            cv.drawCircle((x + 0.5f) * cw, (y + 0.5f) * ch, r, p);
        }
        // a small clock and the counters, shifted a little each minute so nothing burns in
        java.util.Calendar k = java.util.Calendar.getInstance();
        float jx = (k.get(java.util.Calendar.MINUTE) % 5) * 3 * dp, m = 20 * dp + jx;
        int tc = dark ? 0x88A9B1D6 : 0xFFC0CAF5;
        p.setColor(0xCC000000);
        cv.drawRect(m - 8 * dp, H - 92 * dp, m + 190 * dp, H - 22 * dp, p);
        p.setTypeface(MetroShade.light); p.setTextSize(40 * dp); p.setColor(tc); p.setTextAlign(Paint.Align.LEFT);
        cv.drawText(String.format(Locale.US, "%02d:%02d", k.get(java.util.Calendar.HOUR_OF_DAY), k.get(java.util.Calendar.MINUTE)), m, H - 50 * dp, p);
        p.setTypeface(MetroShade.mono(c)); p.setTextSize(10 * dp); p.setLetterSpacing(0.12f);
        cv.drawText("GEN " + gen + " · POP " + pop + " · " + seen.size() + " GLIDERS", m, H - 30 * dp, p);
        p.setLetterSpacing(0);
        return Math.max(16, every - (android.os.SystemClock.uptimeMillis() - lastStep));
    }
}
