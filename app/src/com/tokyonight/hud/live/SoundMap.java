package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * The music library as land: tempo runs west to east (70 to 140 beats a minute, half and double time folded in), the key south
 * round the Camelot wheel (so neighbours mix), and the ground rises where you play a lot. A path drawn over it picks the tracks it
 * passes, in order, for a playlist. Made from KeyLib's analysis and Rewind's play log; SoundMapAct draws it. The geometry is pure.
 */
final class SoundMap {
    private SoundMap() { }

    static final int COLS = 40, ROWS = 48;

    static final class Spot { long id; float x, y, h; int plays; String title = "", artist = "", cam = ""; double bpm; long dur; }

    /** 0 at 70 beats a minute, 1 at 140; log, so a step is a ratio */
    static float east(double bpm) { return (float) (Math.log(Setlist.folded(bpm) / 70) / Math.log(2)); }

    /** 0..1 round the wheel: 1A, 1B, 2A ... 12B */
    static float south(String cam) { return ((Setlist.num(cam) - 1) * 2 + (cam.endsWith("B") ? 1 : 0) + 0.5f) / 24f; }

    /** the ground, 0..1: a soft hill for each track, higher the more it is played; the wheel closes at the top and bottom */
    static float[][] ground(List<Spot> S) {
        float[][] g = new float[ROWS][COLS]; float mx = 0;
        for (Spot s : S) {
            float w = (float) (0.4 + Math.log(1 + Math.min(40, s.plays))), cx = s.x * (COLS - 1), cy = s.y * ROWS - 0.5f;
            for (int dy = -5; dy <= 5; dy++) {
                int r = Math.round(cy) + dy; float ey = (r - cy) / 1.8f;
                for (int c = Math.max(0, Math.round(cx) - 5); c <= Math.min(COLS - 1, Math.round(cx) + 5); c++) {
                    float ex = (c - cx) / 1.8f;
                    g[((r % ROWS) + ROWS) % ROWS][c] += w * (float) Math.exp(-(ex * ex + ey * ey) / 2);
                }
            }
        }
        for (float[] r : g) for (float v : r) mx = Math.max(mx, v);
        if (mx > 0) for (float[] r : g) for (int c = 0; c < COLS; c++) r[c] /= mx;
        return g;
    }

    static float height(float[][] g, float x, float y) {
        float fx = Math.max(0, Math.min(1, x)) * (COLS - 1), fy = y * ROWS - 0.5f; int c = Math.min(COLS - 2, (int) fx), r = (int) Math.floor(fy); float u = fx - c, v = fy - r;
        int r0 = ((r % ROWS) + ROWS) % ROWS, r1 = (r0 + 1) % ROWS;
        return (g[r0][c] * (1 - u) + g[r0][c + 1] * u) * (1 - v) + (g[r1][c] * (1 - u) + g[r1][c + 1] * u) * v;
    }

    /** the tracks a drawn path passes, in its order: a stop every `step`, at each the nearest one not taken within `reach`, another
     *  artist than the one before if there is one about as near. path and at: screen points; the answer: indices into at */
    static ArrayList<Integer> along(List<float[]> path, float[][] at, String[] artist, float step, float reach, int max) {
        ArrayList<Integer> out = new ArrayList<Integer>(); boolean[] used = new boolean[at.length];
        float due = 0, gone = 0; String last = null;
        for (int i = 0; i < path.size() && out.size() < max; i++) {
            float[] b = path.get(i), a = i == 0 ? b : path.get(i - 1); float len = (float) Math.hypot(b[0] - a[0], b[1] - a[1]);
            while (due <= gone + len && out.size() < max) {
                float q = len == 0 ? 0 : (due - gone) / len, x = a[0] + (b[0] - a[0]) * q, y = a[1] + (b[1] - a[1]) * q;
                due += step;
                int best = -1; float bc = Float.MAX_VALUE;
                for (int k = 0; k < at.length; k++) {
                    if (used[k]) continue;
                    float d = (float) Math.hypot(at[k][0] - x, at[k][1] - y); if (d > reach) continue;
                    float cost = d + (artist[k].equals(last) ? reach / 2 : 0);
                    if (cost < bc) { bc = cost; best = k; }
                }
                if (best >= 0) { used[best] = true; out.add(best); last = artist[best]; }
            }
            gone += len;
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    /** the analysed tracks with a trusted key, with their plays (off the main thread) */
    static ArrayList<Spot> read(Context c, HashMap<Long, MusicLib.Track> byId) {
        HashMap<String, Integer> plays = new HashMap<String, Integer>();
        for (String[] p : Plays.all(c)) Mix.inc(plays, Mix.key(p[2]) + "\u0001" + Mix.key(p[3]));
        ArrayList<Spot> L = new ArrayList<Spot>();
        for (Setlist.Item it : KeyLib.pool(c, byId)) {
            MusicLib.Track t = byId.get(it.id); Integer n = plays.get(Mix.key(t.artist) + "\u0001" + Mix.key(t.title));
            Spot s = new Spot();
            s.id = it.id;
            s.x = east(it.bpm);
            s.y = south(it.cam);
            s.plays = n == null ? 0 : n;
            s.title = t.title;
            s.artist = t.artist;
            s.cam = it.cam;
            s.bpm = it.bpm;
            s.dur = t.dur;
            // tracks of one key and tempo would lie on one point: spread a little, always the same way
            s.x = Math.max(0, Math.min(1, s.x + ((it.id * 7919 % 101) / 101f - 0.5f) * 0.02f)); s.y = Math.max(0.002f, Math.min(0.998f, s.y + ((it.id * 104729 % 97) / 97f - 0.5f) * 0.034f));
            L.add(s);
        }
        return L;
    }
}
