package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.util.ArrayList;

/**
 * The day as a thread: one straight vertical line down the left, coloured by the hour each stretch of it stands for, from the morning's
 * yellow to the night's blue. It never bends: what lives in it is light. Beside what matters now it is brighter; it breathes a little; a
 * light runs down it now and then; where it is touched a light starts and runs to both ends and back, a scroll sends one along, a beat
 * flashes; left alone for a while it rests. What belongs to a thing beside it hangs off it as the leaves of a tree (Tree). Drawn on the
 * home, beside the panel's notifications, in pop-ups and on every other screen. hue(), part(), hourAt(), glow() and sway() are pure (ThreadTest).
 */
final class DayThread {
    static final int N = 72;
    /** what stands beside it: from, to (px), how bright the thread is there (0..1), the hour it stands for (-1: none), and how much of it is over (0..1; -1: it isn't running) */
    static final class Marks {
        final ArrayList<float[]> at = new ArrayList<float[]>();
        final ArrayList<Tree> trees = new ArrayList<Tree>();
        void add(float from, float to, float part, float hour) { add(from, to, part, hour, -1); }
        void add(float from, float to, float part, float hour, float gone) { if (to > from) at.add(new float[]{from, to, part, hour, gone}); }
    }

    /** what belongs to a thing beside it: a line turns off the thread at from and runs down lane, a leaf to each thing, and ends in the last one. grow: how much of it is out; top, foot: the window it shows in; side: it comes from there instead (a letter beside the thread) */
    static final class Tree {
        float from, lane, stub, grow = 1, top = -1e6f, foot = 1e6f, side = -1;
        int col;
        final ArrayList<Float> at = new ArrayList<Float>();
        Tree(float from, float lane, float stub, int col) { this.from = from; this.lane = lane; this.stub = stub; this.col = col; }
    }
    private static final float[] HOUR = {0, 5, 8, 12, 16, 19, 22, 24};
    private static final int[] COL = {0xFF3D59A1, 0xFF7AA2F7, 0xFFE0AF68, 0xFFFF9E64, 0xFFF7768E, 0xFFBB9AF7, 0xFF7AA2F7, 0xFF3D59A1};
    private final float[] off = new float[N], v = new float[N], lit = new float[N]; private long at = -1; private boolean made; private LinearGradient shade; private String shadeOf = "";

    /** an hour's colour (0..24) */
    static int hue(float h) {
        h = ((h % 24) + 24) % 24; int[] own = Look.own; int life = Look.life;
        int c = own == null ? usual(h) : Look.at(own, h);
        if (life != 0) c = SkyTint.blend(c, Look.LIFE[life], 0.2f);
        if (Film.now != Film.NONE) c = Film.grade(c, Film.now);
        int[] ph = Look.photo; if (ph == null) return c;                                  // this evening: the colours of today's photos, one after the other round the day
        float q = h / 24 * ph.length; int i = (int) q % ph.length; return SkyTint.blend(c, SkyTint.blend(ph[i], ph[(i + 1) % ph.length], q - (int) q), 0.4f);
    }
    private static int usual(float h) {
        int i = 0; while (i < HOUR.length - 2 && h >= HOUR[i + 1]) i++; float q = (h - HOUR[i]) / (HOUR[i + 1] - HOUR[i]); int a = COL[i], b = COL[i + 1], c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) c |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * q) << s; return c;
    }

    /** the hour's colour for words on black: the night's blue lifted until it can be read (pure) */
    static int ink(float h) { return MetroIcons.bright(hue(h)); }

    // ---- a light on its way along it: something came, something is done, the charge
    private static final class Light { float from, to; long at = -1, dur; int col; Runnable then; }
    private final ArrayList<Light> lights = new ArrayList<Light>();
    void send(float from, float to, int col, long dur, Runnable then) {
        Light l = new Light();
        l.from = from;
        l.to = to;
        l.col = col;
        l.dur = Math.max(1, dur);
        l.then = then;
        lights.add(l);
        woke = -1;
    }
    /** as send, but not a reason to stay awake */
    void climb(float from, float to, int col, long dur) { long w = woke; send(from, to, col, dur, null); woke = w; }
    /** a small light without waking it: a beat */
    void nudge(float y, float by, float dp) { if (made) for (int i = 1; i < N - 1; i++) { float d = (yOf(i) - y) / (30 * dp); v[i] += by * dp * (float) Math.exp(-d * d); } }

    // its light moves as a string would (off: how bright, v: how that changes): what is lit in one place runs along it to both ends and comes back
    /** how near something is, 0 (a free day) to 1 (it is due) */
    float tight = 0.42f; static volatile float shine = 1;
    /** how fast light runs along it, the nearer the faster; and how deep it breathes, the freer the deeper, 0..1 (pure) */
    static float pullOf(float tight) { return 1200 + 7800 * tight * tight; }
    static float breath(float tight) { return 0.08f + 0.5f * (float) Math.pow(1 - tight, 1.5); }
    /** a light so strong, 0..1, whichever way it swings (pure) */
    static float bright(float off, float dp) { return Math.min(1, Math.abs(off) / (9 * dp)); }

    /** how bright it is at a height, 0..1 */
    static float part(ArrayList<float[]> marks, float y) {
        float g = 0;
        for (float[] m : marks) {
            float u = (y - m[0]) / (m[1] - m[0]);
            if (u > 0 && u < 1) { float s = (float) Math.sin(Math.PI * u); g = Math.max(g, m[2] * Math.min(1, 1.5f * s * s)); }
        }
        return g;
    }

    static float hour(long t) { java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(t); return k.get(java.util.Calendar.HOUR_OF_DAY) + k.get(java.util.Calendar.MINUTE) / 60f; }

    /** it runs down from the top, as when a page opens or the home comes back */
    void grow() { from = -1; growing = true; woke = -1; }

    /** a finger beside it: a light starts there, runs to both ends and comes back */
    void pluck(float y, float dp) { if (!made) return; woke = -1; for (int i = 1; i < N - 1; i++) { float d = (yOf(i) - y) / (40 * dp); v[i] += 260 * dp * (float) Math.exp(-d * d); } }

    /** the rows beside it scrolled by so many pixels: a light goes with them */
    void tug(float by, float dp) {
        if (!made) return;
        woke = -1;
        by = Math.max(-30 * dp, Math.min(30 * dp, by));
        for (int i = 1; i < N - 1; i++) v[i] += 2.2f * by * (float) Math.sin(Math.PI * i / (N - 1));
    }

    private ThreadLight chip;                                     // the graphics chip draws the light, where it can
    private boolean growing; private long from, woke = -1; private float top, foot;
    static final long LIVES = 20000;                              // ms it stays lively after the last touch
    boolean near, quiet;                                          // near: something is due now; quiet: only swaying, a slower beat will do
    private float yOf(int i) { return top + (foot - top) * i / (N - 1); }

    /** a finger on it at a height, so bright; let go (y below 0) the light runs off */
    void hold(float y, float aside) { holdY = y; holdX = aside; arm = 0; woke = -1; }
    /** a finger draws a new line out of it at a height, so many pixels long */
    void arm(float y, float out) { hold(y, 0); arm = Math.max(0, out); }
    private float holdY = -1, holdX, arm, at0; private final android.graphics.Path way = new android.graphics.Path();

    /** the lines that hang off it */
    private void trees(Canvas c, Paint p, Marks m, float down, float dp) {
        p.setShader(null); p.setStrokeWidth(1.6f * dp); p.setStrokeJoin(Paint.Join.ROUND);
        for (Tree t : m.trees) {
            if (t.at.isEmpty() || t.grow <= 0) continue; float n0 = t.at.get(0), n1 = t.at.get(t.at.size() - 1), r = 7 * dp;
            if (t.side >= 0) {
                float a0 = Math.min(t.from, n0 < t.from - 1 ? n0 + r : t.from), b0 = Math.max(t.from, n1 > t.from + 1 ? n1 - r : t.from), mid = t.from;
                p.setColor(t.col);
                way.reset();
                way.moveTo(t.side, mid);
                way.lineTo(t.lane, mid);
                way.moveTo(t.lane, mid - (mid - a0) * t.grow);
                way.lineTo(t.lane, mid + (b0 - mid) * t.grow);
                for (float y : t.at) {
                    if (Math.abs(y - mid) > Math.max(mid - n0, n1 - mid) * t.grow + dp) continue;
                    if (Math.abs(y - mid) <= 1) way.moveTo(t.lane, y);
                    else { way.moveTo(t.lane, y < mid ? y + r : y - r); way.quadTo(t.lane, y, t.lane + r, y); }
                    way.lineTo(t.stub, y);
                }
                c.drawPath(way, p); continue;
            }
            float q = Math.max(2 * dp, Math.min(r, (n0 - t.from) / 2));
            c.save();
            c.clipRect(0, Math.max(t.top, top), 4000 * dp, Math.min(Math.min(t.foot, down), t.from + (n1 + 4 * dp - t.from) * t.grow + dp));
            p.setColor(t.col);
            way.reset(); way.moveTo(at0, t.from); way.lineTo(t.lane - q, t.from); way.quadTo(t.lane, t.from, t.lane, t.from + q); way.lineTo(t.lane, Math.max(t.from + q, n1 - r));
            for (float y : t.at) { way.moveTo(t.lane, y - r); way.quadTo(t.lane, y, t.lane + r, y); way.lineTo(t.stub, y); }
            c.drawPath(way, p); c.restore();
        }
        if (arm > 0 && holdY >= 0) { p.setColor(ink(hourAt(holdY))); way.reset(); way.moveTo(at0, holdY); way.lineTo(at0 + arm, holdY); c.drawPath(way, p); }
    }

    /** the hour it stands for at a height (as last drawn), between the marks beside it (pure: hourAt) */
    float hourAt(float y) { return hourAt(stops, foot <= top ? 0 : (y - top) / (foot - top)); }
    private ArrayList<float[]> stops = new ArrayList<float[]>();
    static float hourAt(ArrayList<float[]> s, float q) {
        if (s.isEmpty()) return -1; float[] a = s.get(0); float h = a[1]; if (q <= a[0]) return h;
        for (int i = 1; i < s.size(); i++) { float[] b = s.get(i); float to = Math.max(h, b[1]); if (q <= b[0]) return h + (to - h) * (q - a[0]) / Math.max(0.0001f, b[0] - a[0]); a = b; h = to; }
        return h;
    }

    boolean rest;                                                 // it only moves while touched (LastUntil)
    /** how lively it is, 0..1: fully for a while after it was touched, then it comes to rest */
    float alive(long now) { return rest ? 0 : woke < 0 ? 1 : Math.max(0, Math.min(1, 1 - (now - woke - LIVES) / 3000f)); }

    /** where the light is on its way, 0..1, or -1 between two rounds: every nine seconds round the ring and on down the thread, every four and a half when something is due (pure) */
    static volatile float pace = 1;                                // how often, by the time of day (Look.pace)
    static float glow(long t, boolean near, boolean ring) { if (pace != 1) t = (long) (t * (double) pace); float s = t % (near ? 4500 : 9000) / 1000f, u = ring ? s / 1.6f : (s - 1.5f) / 2.2f; return u >= 0 && u <= 1 ? u : -1; }

    /** how far it sways at a height u (0..1) at a time, -1..1, still at both ends (pure) */
    static float sway(float u, long t) {
        return (float) (Math.sin(Math.PI * u) * (0.7 * Math.sin(2 * Math.PI * (1.15 * u - t % 8500 / 8500.0)) + 0.3 * Math.sin(2 * Math.PI * (0.6 * u + t % 13000 / 13000.0))));
    }

    /** how much an event so many minutes off lights the thread: hours away hardly, a quarter of an hour fully (pure) */
    static float pull(long min) { return min < 0 ? 0.2f : min <= 15 ? 1 : min <= 60 ? 1 - 0.45f * (min - 15) / 45f : min <= 240 ? 0.55f - 0.35f * (min - 60) / 180f : 0.2f; }

    /** at x from y0 to y1; first, last: the hours its ends stand for. True while it moves. */
    boolean draw(Canvas c, Paint p, float x, float y0, float y1, Marks m, float first, float last, boolean fx, float dp, long now) {
        if (y1 - y0 < 4 * dp) return false;
        top = y0; foot = y1; float dt = at < 0 ? 0.016f : Math.min(0.034f, Math.max(0, now - at) / 1000f), move = 0, py = 0; at = now;
        if (growing) { if (from < 0) from = now; }
        float down = !fx || !growing ? 1 : Motion.out((now - from) / 640f);
        if (down >= 1) growing = false;
        c.save();
        c.clipRect(x - 40 * dp, y0 - 4 * dp, x + 400 * dp, y0 + (y1 - y0) * down + 2 * dp);
        colour(m, y0, y1, first, last); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(2 * dp); p.setColor(0xFFFFFFFF); p.setShader(shade);
        near = false;
        for (float[] k : m.at) near |= k[2] > 0.97f;
        if (woke < 0) woke = now;
        float live = fx ? alive(now) : 0, light = live > 0 ? glow(now, near, false) : -1, ly = y0 + (y1 - y0) * light, la = Math.min(255, 190 * shine) * live * (float) Math.sin(Math.PI * Math.max(0, light));
        at0 = x; float pull = pullOf(tight), wear = holdY >= 0 ? 22 : 1.4f + 5 * tight, deep = breath(tight); ArrayList<Runnable> done = new ArrayList<Runnable>();
        for (int k = lights.size() - 1; k >= 0; k--) { Light l = lights.get(k); if (l.at < 0) l.at = now; if (!fx || now - l.at >= l.dur) { lights.remove(k); if (l.then != null) done.add(l.then); } }
        if (fx) for (int s = 0; s < 4; s++) {                                      // as on a string held at both ends
            for (int i = 1; i < N - 1; i++) v[i] += (pull * (off[i - 1] - 2 * off[i] + off[i + 1]) - 26 * off[i] - wear * v[i]) * dt / 4;
            for (int i = 1; i < N - 1; i++) off[i] += v[i] * dt / 4;
            if (holdY >= 0) { int i = Math.max(1, Math.min(N - 2, Math.round((holdY - top) / (foot - top) * (N - 1)))); off[i] = holdX; v[i] = 0; }
        } else { java.util.Arrays.fill(off, 0); java.util.Arrays.fill(v, 0); }
        chip = ThreadLight.on(c, chip, N);
        for (int i = 0; i < N; i++) {
            float y = yOf(i), g = part(m.at, y);
            if (holdY >= 0) { float q = (y - holdY) / (40 * dp); g = Math.max(g, (float) Math.exp(-q * q)); }
            if (fx && made) {
                lit[i] += (g - lit[i]) * (1 - (float) Math.exp(-dt * 9));
                move = Math.max(move, 6 * dp * Math.abs(g - lit[i]));
            } else lit[i] = g;
            move = Math.max(move, Math.abs(v[i])); float u = i / (float) (N - 1), b = bright(off[i], dp);
            if (i > 0 || chip != null) {
                float my = chip != null ? y : (py + y) / 2;
                int al = Math.max(70, Math.min(255, Math.round(140 + 115 * lit[i] + (live > 0 ? 110 * deep * live * sway(u, now) * (1 - lit[i]) : 0))));
                for (float[] k : m.at) if (k[4] >= 0 && my >= k[0] && my <= k[1]) al = (my - k[0]) / (k[1] - k[0]) < k[4] ? 46 : 255;
                float halo = Math.max(b, 0.45f * lit[i]);
                if (chip != null) {
                    int col = 0;
                    for (Light l : lights) {
                        float at = l.from + (l.to - l.from) * (now - l.at) / l.dur, q = (my - at) / (26 * dp), core = (my - at) / (8 * dp);
                        col = ThreadLight.lay(ThreadLight.lay(col, l.col, (float) Math.exp(-q * q)), 0xFFFFFFFF, 0.86f * (float) Math.exp(-core * core));
                    }
                    float q = (my - ly) / (34 * dp), run = light >= 0 ? la / 255 * (float) Math.exp(-q * q) : 0; chip.set(i, al / 255f, halo, 1 - (1 - 0.84f * b) * (1 - run), col); continue;
                }
                if (halo > 0.12f) { p.setStrokeWidth(7 * dp); p.setAlpha(Math.round(46 * halo)); c.drawLine(x, py, x, y, p); p.setStrokeWidth(2 * dp); }      // a glow round what is bright
                p.setAlpha(al); c.drawLine(x, py, x, y, p); if (b > 0.03f) over(c, p, x, py, x, y, 0xFFFFFFFF, Math.round(215 * b));
                for (Light l : lights) {
                    float at = l.from + (l.to - l.from) * (now - l.at) / l.dur, q = (my - at) / (26 * dp), core = (my - at) / (8 * dp);
                    over(c, p, x, py, x, y, l.col, Math.round(255 * (float) Math.exp(-q * q)));
                    over(c, p, x, py, x, y, 0xFFFFFFFF, Math.round(220 * (float) Math.exp(-core * core)));
                }
                if (light >= 0) { float q = (my - ly) / (34 * dp); over(c, p, x, py, x, y, 0xFFFFFFFF, Math.round(la * (float) Math.exp(-q * q))); }
            }
            py = y;
        }
        if (chip != null) chip.draw(c, shade, x, y0, y1, dp);
        trees(c, p, m, y0 + (y1 - y0) * down + 2 * dp, dp); p.setStrokeWidth(2 * dp);
        made = true; c.restore(); p.setShader(null); p.setAlpha(255); quiet = !growing && holdY < 0 && lights.isEmpty() && move < 6 * dp; for (Runnable r : done) r.run();
        return fx && (growing || holdY >= 0 || !lights.isEmpty() || move > 0.6f * dp || live > 0);
    }

    private void over(Canvas c, Paint p, float x0, float y0, float x1, float y1, int col, int a) {
        if (a < 7) return;
        p.setShader(null);
        p.setColor(HomeTimeline.withA(col, a));
        c.drawLine(x0, y0, x1, y1, p);
        p.setColor(0xFFFFFFFF);
        p.setShader(shade);
    }

    /** each mark's hour at its middle, the ends' at the ends */
    private void colour(Marks m, float y0, float y1, float first, float last) {
        ArrayList<float[]> s = new ArrayList<float[]>(); s.add(new float[]{0, first}); float was = 0;
        for (float[] k : m.at) {
            float q = ((k[0] + k[1]) / 2 - y0) / (y1 - y0);
            if (k[3] >= 0 && q > was + 0.004f && q < 0.99f) { s.add(new float[]{q, k[3]}); was = q; }
        }
        s.add(new float[]{1, last});
        stops = s;
        StringBuilder b = new StringBuilder().append((int) y0).append('|').append((int) y1);
        for (float[] e : s) b.append('|').append(Math.round(e[0] * 200)).append(':').append(Math.round(e[1] * 4));
        if (b.toString().equals(shadeOf)) return;
        shadeOf = b.toString(); int[] col = new int[s.size()]; float[] pos = new float[s.size()]; for (int i = 0; i < col.length; i++) { col[i] = hue(s.get(i)[1]); pos[i] = s.get(i)[0]; }
        shade = new LinearGradient(0, y0, 0, y1, col, pos, Shader.TileMode.CLAMP);
    }
}
