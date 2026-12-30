package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/**
 * What the launcher knows of you, on pages of their own. "learnt": each thing it learns, how far it is, what it still waits for, with its
 * switch, and what might go (Keep). "normal": a number now beside your own days at this hour. "changes": when a habit shifted, and what
 * shifted with it (Norm). "develop": the day as a print that comes up (Darkroom). "service": what you do every so often (Interval).
 * "solve": the open tasks laid over the week (Solve). "month": where the spending is likely to land (Month).
 */
public class KnownAct extends Activity {
    static final int LEARNT = 0, NORMAL = 1, CHANGES = 2, DEVELOP = 3, SERVICE = 4, SOLVE = 5, MONTH = 6;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); V v = new V(this, getIntent().getIntExtra("which", LEARNT), getIntent().getIntExtra("figure", -1)); PageView.host(this, v); v.load(); }

    /** one thing it learns: how far (0..1), in words, the switch's key or null */
    static final class Thing { String name, says, key; float far; Thing(String name, float far, String says, String key) { this.name = name; this.far = Math.max(0, Math.min(1, far)); this.says = says; this.key = key; } }
    private static String of(int n, int need, String what) { return n >= need ? "ready" : Math.max(0, n) + " of " + need + " " + what; }

    static ArrayList<Thing> things(Context c) {
        ArrayList<Thing> L = new ArrayList<Thing>(); Forecast.Model m = Forecast.model; int days = m == null ? 0 : m.days, stays = m == null ? 0 : m.stays.size(); boolean ready = days >= 8 && stays >= 12;
        L.add(new Thing("the guessed day", Math.min(days / 8f, stays / 12f), ready ? "from " + stays + " stays in " + days + " days" : of(days, 8, "days") + ", " + of(stays, 12, "stays"), "hmGhosts"));
        double sure = m == null ? 0 : m.sure; L.add(new Thing("the next app", (float) (sure / 0.9), sure >= 0.9 ? "beats plain counting, " + Math.round(sure * 100) + " % sure" : "not clearly better than counting yet: " + Math.round(sure * 100) + " % sure, 90 needed", "@next"));
        String ph = Forecast.phase(); L.add(new Thing("phases of the day", days / 5f, days >= 5 && ph != null ? ph.replaceFirst("^Phase: ", "now ") : of(days, 5, "days"), null));
        L.add(new Thing("which week this is", days / 8f, days < 8 ? of(days, 8, "days") : Forecast.life() == null ? "an ordinary one" : Forecast.life(), null));
        int[] g = Visit.known(); L.add(new Thing("one answer at a glance", g[0] / 20f, g[0] >= 20 ? g[1] + " of " + g[0] + " glances foreseen" : of(g[0], 20, "sure calls"), "hmShape"));
        int r = Reason.list(Prefs.str(c, "rsLog", "")).size(); L.add(new Thing("why you pick it up", r / (float) Reason.LEAST, r >= Reason.LEAST ? "from " + r + " unlocks" : of(r, Reason.LEAST, "unlocks") + ", a plain rule until then", "lkLead"));
        java.util.HashMap<String, Pause.Rec> P = Pause.list(Prefs.str(c, "psSeen", "")); int seen = 0; for (String k : P.keySet()) if (k.startsWith("*")) seen += Math.round(P.get(k).inAll + P.get(k).atAll); L.add(new Thing("which pop-ups can wait", seen / 30f, seen >= 30 ? "from the last " + seen + " pop-ups" : of(seen, 30, "pop-ups"), "popPause"));
        int n = Doing.all(c).size(); L.add(new Thing("when you do tasks", n / (float) Doing.LEAST, n >= Doing.LEAST ? "from " + n + " tasks ticked off" : of(n, Doing.LEAST, "tasks ticked off"), null));
        L.add(new Thing("colours of your day", Look.own != null ? 1 : 0.5f, Look.own != null ? "from your last six weeks" : "needs five days of this sort", "lkHues"));
        int bt = Smart.parse(Prefs.str(c, "btLog", "")).size() / 48; L.add(new Thing("how evenings use the battery", bt / 5f, of(bt, 5, "days noted"), null)); int nb = 0; for (String x : Prefs.str(c, "bdHist", "").split(";")) if (x.split(":").length >= 3 && !x.split(":")[1].startsWith("-")) nb++; L.add(new Thing("your nights", nb / 10f, nb >= 10 ? nb + " nights" : of(nb, 10, "nights"), null));
        String[] t = Taste.say(c, "taste").split("\n"); L.add(new Thing("your taste", Taste.on(c) ? Math.min(1, Taste.days(Prefs.str(c, "tsLog", "")).size() / 20f) : 0, t[t.length - 1], "lkTaste")); L.add(new Thing("loops", m == null ? 0 : (Integer) Rut.exit(m.opens)[0] / 3f, m == null ? "nothing known" : of((Integer) Rut.exit(m.opens)[0], 3, "loops seen"), "rutOn"));
        int th = Thumb.touches(c); L.add(new Thing("where you hit the keys", th / 400f, th >= 400 ? "from " + th + " touches" : of(th, 400, "touches"), "kbThumb"));
        int fd = Found.count(c); L.add(new Thing("what you mean by a few letters", fd / 40f, fd == 0 ? "nothing chosen in the search bar yet" : fd + " letters and what you chose for them", null));
        int wk = Pace.walks(c); L.add(new Thing("how fast you walk", wk / (float) Pace.LEAST, wk >= Pace.LEAST ? Math.round(Pace.at(Pace.of(Prefs.str(c, "lnZ_walk", "")), 0.5)) + " metres a minute, nine walks in ten at least " + Math.round(Pace.at(Pace.of(Prefs.str(c, "lnZ_walk", "")), 0.1)) : of(wk, Pace.LEAST, "stretches walked"), null));
        int sl = Slip.known(c); L.add(new Thing("how late you set off", sl / (float) Slip.ALL, sl >= Slip.ALL ? "from " + sl + " departures" : of(sl, Slip.ALL, "departures"), null));
        int lk = Stale.paces(c).size(); L.add(new Thing("how long a row stays large", lk / 3f, lk == 0 ? "three looks for every row until you have opened some" : "learnt for " + lk + (lk == 1 ? " sort of row" : " sorts of row"), "hmSmall"));
        int po = Pops.senders(c); L.add(new Thing("whose pop-ups you want where", po / 10f, po == 0 ? "no sender counted yet" : "from " + po + (po == 1 ? " sender" : " senders"), "lnNoteLearn"));
        int or = Order.places(c); L.add(new Thing("what matters to you where", or / 2f, or == 0 ? "hold a figure and drag it up once" : "from what you dragged at " + or + (or == 1 ? " place" : " places"), null));
        java.util.HashMap<String, Purse.P> pu = Purse.all(c); int low = 0; for (Purse.P p : pu.values()) if (Purse.size(p) != Purse.FULL) low++; L.add(new Thing("each app's allowance", pu.size() / 8f, pu.isEmpty() ? "no pop-up paid for yet" : pu.size() + " apps, " + low + " of them small just now", "popPurse"));
        int nk = Notch.known(c); L.add(new Thing("where sliders stop", nk / 3f, nk == 0 ? "no notch yet: stop twice at the same place" : nk + (nk == 1 ? " notch" : " notches") + " at your places", "ntOn"));
        int hd = Hold.known(c); L.add(new Thing("the size of your gestures", hd / (float) Hold.TAPS, hd >= Hold.TAPS ? "a hold after " + Hold.wait(c) + " ms, a swipe from " + Math.round(Hold.reach(c)) + " dp" : of(hd, Hold.TAPS, "taps"), "hdOwn"));
        return L;
    }

    static final class V extends PageView {
        final int which; int only; private boolean read; private ArrayList<Thing> things = new ArrayList<Thing>(); private ArrayList<String[]> weak = new ArrayList<String[]>(); private long[] now = {-1, -1, -1, -1}; private List<long[]> log = new ArrayList<long[]>();
        private Ties.Table table; private ArrayList<Norm.Shift> shifts = new ArrayList<Norm.Shift>(); private ArrayList<Interval.I> every = new ArrayList<Interval.I>(); private Bitmap sheet, print; private ArrayList<Solve.Task> plan = new ArrayList<Solve.Task>(); private Month.View money; private ArrayList<Long> put = new ArrayList<Long>(); private boolean putting; private int[] px, shown; private float[] when; private long from; private int back;
        V(Context c, int which, int only) { super(c); this.which = which; this.only = only; }

        void load() {
            final Context c = getContext(); final int off = back; read = false; Bg.run(new Runnable() { public void run() {
                final ArrayList<Thing> T = new ArrayList<Thing>(); final ArrayList<String[]> K = new ArrayList<String[]>(); final ArrayList<Norm.Shift> S = new ArrayList<Norm.Shift>(); final ArrayList<Interval.I> E = new ArrayList<Interval.I>(); Ties.Table tb = null; long[] n = {-1, -1, -1, -1}; List<long[]> l = new ArrayList<long[]>(); Bitmap b = null; int[] p = null; float[] w = null;
                try {
                    if (which == LEARNT) { if (Forecast.model == null) Forecast.build(c); T.addAll(things(c)); K.addAll(Keep.weak(c)); }
                    if (which == NORMAL) { n = Norm.read(c, System.currentTimeMillis()); l = Norm.list(Prefs.str(c, "nmLog", "")); }
                    if (which == CHANGES) { tb = Ties.table(c); for (int f = 0; f < Ties.NAME.length; f++) { double[] v = new double[tb.day.length]; for (int i = 0; i < v.length; i++) v[i] = tb.day[i][f]; Norm.Shift s = f == Ties.RAIN ? null : Norm.shift(v, f); if (s != null) S.add(s); } java.util.Collections.sort(S, new java.util.Comparator<Norm.Shift>() { public int compare(Norm.Shift a, Norm.Shift b0) { return b0.at - a.at; } }); }
                    if (which == SERVICE) E.addAll(Interval.all(c));
                    if (which == SOLVE) { final ArrayList<Solve.Task> P = Solve.week(c); post(new Runnable() { public void run() { plan = P; } }); }
                    if (which == MONTH) { final Month.View w0 = Month.read(c); post(new Runnable() { public void run() { money = w0; } }); }
                    if (which == DEVELOP) { long day = HomeData.dayAt(-off); b = Darkroom.sheet(c, day); if (b != null) { p = new int[Darkroom.W * Darkroom.H]; b.getPixels(p, 0, Darkroom.W, 0, 0, Darkroom.W, Darkroom.H); w = Darkroom.appears(p, Darkroom.W, Darkroom.busy(Trace.read(c, Trace.PHOTO | Trace.WROTE | Trace.CALL | Trace.EVENT | Trace.WALK, day, Spend.dayStart(day + 26 * 3600000L)), day), day / 60000L); } }
                } catch (RuntimeException e) { Incidents.fail(c, "what is learnt", e); }
                final Ties.Table t0 = tb; final long[] n0 = n; final List<long[]> l0 = l; final Bitmap b0 = b; final int[] p0 = p; final float[] w0 = w;
                post(new Runnable() { public void run() { if (off != back) return; things = T; weak = K; table = t0; shifts = S; every = E; now = n0; log = l0; sheet = b0; px = p0; when = w0; shown = p0 == null ? null : new int[p0.length]; print = b0 == null ? null : Bitmap.createBitmap(Darkroom.W, Darkroom.H, Bitmap.Config.ARGB_8888); from = Motion.now(); read = true; invalidate(); } });
            } });
        }

        @Override float draw(Canvas c, float w) {
            float m = 16 * dp, y = header(c, which == LEARNT ? "WHAT IT HAS LEARNT" : which == NORMAL ? "IS THIS NORMAL" : which == CHANGES ? "WHEN IT CHANGED" : which == DEVELOP ? "THE DAY DEVELOPED" : which == SOLVE ? "THE WEEK, SOLVED" : which == MONTH ? "MONTH'S END" : "SERVICE INTERVALS") + 22 * dp;
            if (!read) return wrap(c, "Looking\u2026", m, y, w - 2 * m, 15, Metro.SUB, false);
            return which == LEARNT ? learnt(c, w, m, y) : which == NORMAL ? normal(c, w, m, y) : which == CHANGES ? changes(c, w, m, y) : which == DEVELOP ? develop(c, w, m, y) : which == SOLVE ? solve(c, w, m, y) : which == MONTH ? month(c, w, m, y) : service(c, w, m, y);
        }

        private float learnt(Canvas c, float w, float m, float y) {
            final Context x = getContext(); y = wrap(c, "Each thing the launcher learns from you, how far it is, and its switch. The line is full when it knows enough. All of it stays on the phone.", m, y, w - 2 * m, 13, Metro.SUB, false) + 14 * dp;
            if (!weak.isEmpty()) {
                y += 12 * dp; text(c, "might go", m, y, 13, HomeData.ORANGE, Paint.Align.LEFT, false); y += 8 * dp;
                for (final String[] k : weak) { y += 26 * dp; text(c, Keep.name(k[0]), m, y, 16, Metro.TEXT, Paint.Align.LEFT, false); text(c, k[1], m, y + 18 * dp, 12, Metro.SUB, Paint.Align.LEFT, false); y += 44 * dp; text(c, "leave it out", m, y, 14, Metro.ACCENT, Paint.Align.LEFT, false); tap(m, y - 26 * dp, m + 130 * dp, y + 14 * dp, new Runnable() { public void run() { Keep.leave(x, k[0], true); load(); } }); y += 8 * dp; }
                y += 14 * dp;
            }
            java.util.Set<String> out = HomeMenu.set(Prefs.of(x), "kpOut"); for (final String id : out) { y += 26 * dp; text(c, Keep.name(id) + ", left out", m, y, 14, Metro.DIM, Paint.Align.LEFT, false); text(c, "bring back", w - m, y, 14, Metro.ACCENT, Paint.Align.RIGHT, false); tap(w - m - 110 * dp, y - 26 * dp, w - m, y + 14 * dp, new Runnable() { public void run() { Keep.leave(x, id, false); load(); } }); y += 14 * dp; }
            for (final Thing t : things) {
                y += 30 * dp; final boolean own = t.key != null && t.key.startsWith("@"), on = t.key == null || (own ? !Keep.out(x, t.key.substring(1)) : Prefs.of(x).getBoolean(t.key, true));       // "@": a thing of Keep's, without a setting of its own
                text(c, t.name, m, y, 17, on ? Metro.TEXT : Metro.DIM, Paint.Align.LEFT, false);
                if (t.key != null) { text(c, on ? "on" : "off", w - m, y, 14, on ? Metro.ACCENT : Metro.DIM, Paint.Align.RIGHT, false); tap(w - m - 80 * dp, y - 30 * dp, w, y + 18 * dp, new Runnable() { public void run() { if (own) Keep.leave(x, t.key.substring(1), on); else Prefs.of(x).edit().putBoolean(t.key, !on).apply(); Taste.changed(); Hold.changed(); performHapticFeedback(1); invalidate(); } }); }
                float l = y + 11 * dp, r = w - m; q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.8f * dp)); q.setColor(Metro.LINE); c.drawLine(m, l, r, l, q); if (on) { q.setStrokeWidth(1.8f * dp); q.setColor(t.far >= 1 ? HudFrame.TEAL : HomeData.ORANGE); c.drawLine(m, l, m + (r - m) * t.far, l, q); }
                y = wrap(c, on ? t.says : "switched off", m, l + 18 * dp, w - 2 * m, 12, Metro.SUB, false) + 4 * dp;
            }
            y += 34 * dp; text(c, "forget all of it", m, y, 14, HomeData.RED, Paint.Align.LEFT, false); tap(m, y - 26 * dp, m + 150 * dp, y + 18 * dp, new Runnable() { public void run() { x.startActivity(AskAct.open(x, "text", "forget what the launcher learnt")); } }); return y + 10 * dp;
        }

        private float normal(Canvas c, float w, float m, float y) {
            y = wrap(c, "Now, beside your own days of this sort. Between the fine lines lies the middle half of them.", m, y, w - 2 * m, 13, Metro.SUB, false) + 10 * dp; int hour = Usual.minute(System.currentTimeMillis()) / 60; int[] col = {HomeData.GREEN, HomeData.ORANGE, HomeData.VIOLET, HomeData.YELLOW}; long t = System.currentTimeMillis();
            for (int z = 0; z < 4; z++) {
                int k = only >= 0 ? (only + z) % 4 : z; float[][] r = Norm.range(log, k, t); if (now[k] >= 0) r[3][hour] = now[k]; y += 30 * dp; text(c, Norm.NAME[k], m, y, 14, Metro.SUB, Paint.Align.LEFT, false); text(c, now[k] < 0 ? "not known now" : Norm.word(k, now[k]), w - m, y, z == 0 && only >= 0 ? 24 : 18, Metro.TEXT, Paint.Align.RIGHT, false);
                float top = y + 14 * dp, foot = top + (z == 0 && only >= 0 ? 120 : 66) * dp, most = 1; for (float[] v : r) for (float f : v) most = Math.max(most, f); q.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < 4; i++) { Path p = new Path(); boolean on = false; for (int h = 0; h < 24; h++) { if (r[i][h] < 0) { on = false; continue; } float X = m + (w - 2 * m) * h / 23f, Y = foot - r[i][h] / most * (foot - top); if (on) p.lineTo(X, Y); else p.moveTo(X, Y); on = true; } q.setStrokeWidth((i == 3 ? 2 : i == 1 ? 1 : 0.7f) * dp); q.setColor(i == 3 ? col[k] : i == 1 ? Metro.DIM : Metro.LINE); c.drawPath(p, q); }
                if (now[k] >= 0) c.drawCircle(m + (w - 2 * m) * hour / 23f, foot - now[k] / most * (foot - top), 3.5f * dp, q);
                for (int h = 0; h <= 18; h += 6) text(c, String.valueOf(h), m + (w - 2 * m) * h / 23f, foot + 16 * dp, 12, Metro.DIM, h == 0 ? Paint.Align.LEFT : Paint.Align.CENTER, false); y = wrap(c, now[k] < 0 ? k == Norm.CHARGE ? "charging" : "" : Norm.say(k, now[k], r, hour), m, foot + 36 * dp, w - 2 * m, 13, Metro.TEXT, false) + 6 * dp;
            }
            return y;
        }

        private float changes(Canvas c, float w, float m, float y) {
            int n = table == null ? 0 : table.day.length; if (n < 18) return wrap(c, "This needs eighteen days of figures; there are " + n + " so far.", m, y, w - 2 * m, 15, Metro.SUB, false);
            y = wrap(c, "The day from which on a habit lay elsewhere, in the last " + n + " days. Only steps that chance would hardly give.", m, y, w - 2 * m, 13, Metro.SUB, false) + 10 * dp; if (shifts.isEmpty()) return wrap(c, "Nothing has shifted.", m, y + 20 * dp, w - 2 * m, 16, Metro.TEXT, false); java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMMM", java.util.Locale.UK);
            for (Norm.Shift s : shifts) {
                double lo = 1e18, hi = -1e18; for (double[] d : table.day) if (!Double.isNaN(d[s.figure])) { lo = Math.min(lo, d[s.figure]); hi = Math.max(hi, d[s.figure]); } y += 32 * dp; text(c, Ties.NAME[s.figure] + " since " + f.format(new java.util.Date(Days.start(table.key[s.at]) + 43200000L)), m, y, 17, Metro.TEXT, Paint.Align.LEFT, false); float top = y + 14 * dp, foot = top + 64 * dp; q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.9f * dp)); q.setColor(Metro.LINE); Path p = new Path(); boolean on = false;
                for (int i = 0; i < n; i++) { double v = table.day[i][s.figure]; if (Double.isNaN(v)) { on = false; continue; } float X = m + (w - 2 * m) * i / (n - 1f), Y = foot - (float) ((v - lo) / Math.max(1e-9, hi - lo)) * (foot - top); if (on) p.lineTo(X, Y); else p.moveTo(X, Y); on = true; } q.setColor(Metro.DIM); c.drawPath(p, q);
                float cut = m + (w - 2 * m) * (s.at - 0.5f) / (n - 1f), a = foot - (float) ((s.before - lo) / Math.max(1e-9, hi - lo)) * (foot - top), b = foot - (float) ((s.after - lo) / Math.max(1e-9, hi - lo)) * (foot - top); q.setStrokeWidth(2 * dp); q.setColor(HomeData.VIOLET); c.drawLine(m, a, cut, a, q); q.setColor(HomeData.ORANGE); c.drawLine(cut, b, w - m, b, q); c.drawLine(cut, a, cut, b, q);
                StringBuilder with = new StringBuilder(); for (Norm.Shift o : shifts) if (o != s && Math.abs(o.at - s.at) <= 7) with.append(with.length() == 0 ? "" : ", ").append((o.after > o.before ? Ties.MORE : Ties.LESS)[o.figure]); y = wrap(c, value(s.figure, s.before) + " before, " + value(s.figure, s.after) + " after." + (with.length() == 0 ? "" : " In the same week: " + with + "."), m, foot + 24 * dp, w - 2 * m, 13, Metro.SUB, false) + 8 * dp;
            }
            return wrap(c, "What shifted together need not have caused each other.", m, y + 10 * dp, w - 2 * m, 12, Metro.DIM, false);
        }
        private static String value(int f, double v) { return f == Ties.BED ? Trace.clock(v) : f == 2 ? String.format(java.util.Locale.UK, "%,.0f", v) : f == 7 ? String.format(java.util.Locale.UK, "%.1f a day", v) : f == Ties.WARM ? Math.round(v) + "\u00b0" : Depart.span(Math.round(v)); }

        private float develop(final Canvas c, float w, float m, float y) {
            String day = back == 0 ? "today" : back == 1 ? "yesterday" : new java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.UK).format(new java.util.Date(HomeData.dayAt(-back))); text(c, "the day before", m, y, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m, y - 26 * dp, m + 140 * dp, y + 18 * dp, new Runnable() { public void run() { back++; load(); invalidate(); } }); if (back > 0) { text(c, "the day after", w - m, y, 15, Metro.ACCENT, Paint.Align.RIGHT, false); tap(w - m - 130 * dp, y - 26 * dp, w - m, y + 18 * dp, new Runnable() { public void run() { back--; load(); invalidate(); } }); } y += 26 * dp;
            if (sheet == null) return wrap(c, "Nothing is known of " + day + ".", m, y + 14 * dp, w - 2 * m, 15, Metro.SUB, false);
            float q0 = Motion.on(getContext()) ? Math.min(1, (Motion.now() - from) / (float) Darkroom.LASTS) : 1; if (shown != null) {
                for (int i = 0; i < px.length; i++) { float a = (q0 - when[i] * 0.86f) / 0.14f; if (a <= 0) continue; if (a >= 1) shown[i] = px[i]; else { int v = px[i], k = Math.round(256 * a); shown[i] = 0xFF000000 | ((v >> 16 & 255) * k >> 8) << 16 | ((v >> 8 & 255) * k >> 8) << 8 | (v & 255) * k >> 8; } }
                print.setPixels(shown, 0, Darkroom.W, 0, 0, Darkroom.W, Darkroom.H); if (q0 >= 1) shown = null; else postInvalidateDelayed(60);
            }
            android.graphics.RectF r = Darkroom.fit(w - 2 * m, y); r.offset(m, 0); q.setStyle(Paint.Style.FILL); q.setColor(0xFFFFFFFF); q.setFilterBitmap(true); c.drawBitmap(print, null, r, q); y = r.bottom + 34 * dp; text(c, "keep it", m, y, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m, y - 26 * dp, m + 90 * dp, y + 18 * dp, new Runnable() { public void run() { Darkroom.save(getContext().getApplicationContext(), sheet, HomeData.dayAt(-back)); } });
            text(c, "develop again", w - m, y, 15, Metro.SUB, Paint.Align.RIGHT, false); tap(w - m - 130 * dp, y - 26 * dp, w - m, y + 18 * dp, new Runnable() { public void run() { shown = new int[px.length]; from = Motion.now(); invalidate(); } }); return y + 10 * dp;
        }

        private float solve(Canvas c, float w, float m, float y) {
            final Context x = getContext(); final ArrayList<Solve.Task> in = Solve.placed(plan); y = wrap(c, "Your open tasks over the free time of seven days: the first due first, where you usually do such things, three hours a day at most. A length in its name counts (\u201ctax letter 1h\u201d), else half an hour.", m, y, w - 2 * m, 13, Metro.SUB, false) + 8 * dp;
            if (plan.isEmpty() && put.isEmpty()) return wrap(c, "No open tasks.", m, y + 14 * dp, w - 2 * m, 16, Metro.TEXT, false); java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEEE", java.util.Locale.UK); long day = 0;
            for (final Solve.Task t : in) {
                long d = Spend.dayStart(t.at); if (d != day) { day = d; y += 34 * dp; text(c, d == HomeData.dayAt(0) ? "today" : d == HomeData.dayAt(1) ? "tomorrow" : f.format(new java.util.Date(t.at)), m, y, 14, HudFrame.TEAL, Paint.Align.LEFT, false); }
                y += 30 * dp; text(c, Day.hm(t.at), m, y, 15, Metro.SUB, Paint.Align.LEFT, false); q.setTypeface(MetroShade.light); q.setTextSize(17 * dp); text(c, ell(t.name, w - 2 * m - 62 * dp), m + 62 * dp, y, 17, Metro.TEXT, Paint.Align.LEFT, false); y += 18 * dp;
                text(c, Depart.span(t.len / 60000L) + (t.due() ? ", due " + (t.by < HomeData.dayAt(1) ? "today " : f.format(new java.util.Date(t.by)) + " ") + Day.hm(t.by) : t.why != null ? ", " + t.why : ""), m + 62 * dp, y, 12, Metro.DIM, Paint.Align.LEFT, false); tap(m, y - 44 * dp, w - m, y + 8 * dp, new Runnable() { public void run() { DayPlan.block(x, t.name, t.at, t.at + t.len); } });
            }
            boolean head = false; for (Solve.Task t : plan) if (t.at == 0) { if (!head) { head = true; y += 38 * dp; text(c, "gives way", m, y, 14, HomeData.ORANGE, Paint.Align.LEFT, false); } y += 28 * dp; q.setTypeface(MetroShade.light); q.setTextSize(17 * dp); text(c, ell(t.name, w - 2 * m), m, y, 17, Metro.TEXT, Paint.Align.LEFT, false); y = wrap(c, t.why, m, y + 18 * dp, w - 2 * m, 12, Metro.SUB, false); }
            if (in.isEmpty() && put.isEmpty()) return y + 10 * dp; y += 44 * dp;
            if (!put.isEmpty()) { text(c, "take them out of the calendar again", m, y, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m, y - 28 * dp, w - m, y + 20 * dp, new Runnable() { public void run() { final ArrayList<Long> L = new ArrayList<Long>(put); put.clear(); Bg.run(new Runnable() { public void run() { for (long id : L) x.getContentResolver().delete(android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, id), null, null); load(); } }); } }); return y + 10 * dp; }
            text(c, putting ? "one moment" : "put " + (in.size() == 1 ? "it" : "all " + in.size()) + " in the calendar", m, y, 15, Metro.ACCENT, Paint.Align.LEFT, false); if (!putting) tap(m, y - 28 * dp, w - m, y + 20 * dp, new Runnable() { public void run() {
                if (!Cal.can(x)) { Metro.toast(x, "Needs leave to write to the calendar; tap a task to add it by hand"); return; }
                putting = true; invalidate(); Bg.run(new Runnable() { public void run() { final ArrayList<Long> ids = new ArrayList<Long>(); for (Solve.Task t : in) { long id = Cal.insert(x, t.name, t.at, (int) (t.len / 60000L), null); if (id >= 0) ids.add(id); } post(new Runnable() { public void run() { put = ids; putting = false; Metro.toast(x, ids.size() == in.size() ? "In the calendar" : ids.size() + " of " + in.size() + " went in"); load(); } }); } });
            } });
            return wrap(c, "Each gets its time as an event of its own; the task stays open until you tick it off.", m, y + 20 * dp, w - 2 * m, 12, Metro.DIM, false) + 10 * dp;
        }

        private float month(Canvas c, float w, float m, float y) {
            Month.View v = money; y = wrap(c, "Where this month's spending is likely to land: what is paid, bills still to come, and days like your own last weeks. Only payments the phone was told of count.", m, y, w - 2 * m, 13, Metro.SUB, false) + 14 * dp;
            if (v == null || v.known < Month.LEAST) return wrap(c, Month.say(v), m, y + 10 * dp, w - 2 * m, 16, Metro.TEXT, false);
            y += 24 * dp; text(c, Spend.money(v.low / 100 * 100, v.cur) + " to " + Spend.money(v.high / 100 * 100, v.cur), m, y, 26, Metro.TEXT, Paint.Align.LEFT, false); float top = y + 24 * dp, foot = top + 170 * dp, W = w - 2 * m; int n = v.of - v.day; long s = v.sofar[v.day - 1], most = Math.max(1, Math.max(v.high, s)); if (n > 0) most = Math.max(most, s + Month.quantile(v.ends, n - 1, 0.95));
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.7f * dp)); q.setColor(Metro.LINE); c.drawLine(m, foot, w - m, foot, q); q.setColor(HomeTimeline.withA(HomeData.ORANGE, 0x30));
            for (int k = 0; n > 0 && k < 40; k++) { long[] e = v.ends[k * v.ends.length / 40]; Path p = new Path(); p.moveTo(m + W * v.day / v.of, foot - s / (float) most * (foot - top)); for (int i = 0; i < n; i++) p.lineTo(m + W * (v.day + 1 + i) / v.of, foot - Math.min(1, (s + e[i]) / (float) most) * (foot - top)); c.drawPath(p, q); }
            for (double z : new double[]{0.15, 0.5, 0.85}) { if (n <= 0) break; Path p = new Path(); p.moveTo(m + W * v.day / v.of, foot - s / (float) most * (foot - top)); for (int i = 0; i < n; i++) p.lineTo(m + W * (v.day + 1 + i) / v.of, foot - (s + Month.quantile(v.ends, i, z)) / (float) most * (foot - top)); q.setStrokeWidth((z == 0.5 ? 2 : 1) * dp); q.setColor(HomeTimeline.withA(HomeData.ORANGE, z == 0.5 ? 0xFF : 0x90)); c.drawPath(p, q); }
            Path p = new Path(); p.moveTo(m, foot); for (int i = 0; i < v.day; i++) p.lineTo(m + W * (i + 1) / v.of, foot - v.sofar[i] / (float) most * (foot - top)); q.setStrokeWidth(2 * dp); q.setColor(Metro.TEXT); c.drawPath(p, q);
            text(c, "1", m, foot + 16 * dp, 12, Metro.DIM, Paint.Align.LEFT, false); if (v.day > 3 && v.of - v.day > 3) text(c, "today", m + W * v.day / v.of, foot + 16 * dp, 12, Metro.SUB, Paint.Align.CENTER, false); text(c, String.valueOf(v.of), w - m, foot + 16 * dp, 12, Metro.DIM, Paint.Align.RIGHT, false);
            y = wrap(c, "white: paid; orange: how the rest may go, between the outer lines seven times in ten", m, foot + 36 * dp, W, 12, Metro.DIM, false) + 14 * dp; return wrap(c, Month.say(v), m, y, W, 15, Metro.TEXT, false) + 8 * dp;
        }

        private float service(Canvas c, float w, float m, float y) {
            y = wrap(c, "What you do every so often, by the time you usually leave between. A line runs empty at that pace; at the end it is due by your own measure.", m, y, w - 2 * m, 13, Metro.SUB, false) + 8 * dp;
            if (every.isEmpty()) return wrap(c, "Nothing yet. Tick off a task of the same words three times, or tell Ask \u201cjust descaled the machine\u201d each time you do it.", m, y + 14 * dp, w - 2 * m, 15, Metro.TEXT, false);
            for (Interval.I i : every) {
                y += 34 * dp; float left = Math.max(0, 1 - i.full()), r = w - m; boolean due = left <= 0; q.setTypeface(MetroShade.light); q.setTextSize(17 * dp); text(c, ell(i.name, w - 2 * m - 130 * dp), m, y, 17, Metro.TEXT, Paint.Align.LEFT, false); int d = i.usual - i.since; text(c, d > 0 ? "in " + d + (d == 1 ? " day" : " days") : d == 0 ? "about now" : -d + (d == -1 ? " day" : " days") + " over", r, y, 13, due ? HomeData.ORANGE : Metro.SUB, Paint.Align.RIGHT, false);
                float l = y + 12 * dp; q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.8f * dp)); q.setColor(due ? HomeTimeline.withA(HomeData.ORANGE, 0x90) : Metro.LINE); c.drawLine(m, l, r, l, q); if (!due) { q.setStrokeWidth(2 * dp); q.setColor(i.person ? HomeData.VIOLET : HudFrame.TEAL); c.drawLine(m, l, m + (r - m) * left, l, q); }
                text(c, "about every " + i.usual + " days, last " + (i.since == 0 ? "today" : i.since == 1 ? "yesterday" : i.since + " days ago"), m, l + 18 * dp, 12, Metro.DIM, Paint.Align.LEFT, false); y = l + 22 * dp;
            }
            return y + 10 * dp;
        }
    }
}
