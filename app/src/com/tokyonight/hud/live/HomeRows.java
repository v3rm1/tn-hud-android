package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.HashSet;

/**
 * All of a view's figures, one a row beside the day's thread: a name, its value, a note at the right, a line of its history. A tap on the
 * bright view's name brings them in place of the day; they also stand in while a leave time is tried or a day is played with. A tap
 * opens a row's lines or what it is about, a hold its menu; held and dragged onto another the two are answered together (Combine),
 * out of the top it is carried over other apps (Carry). Commands are typed to Ask (Typed).
 */
final class HomeRows extends HomeView {
    final MetroStart ms;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);   // a TextPaint, so ellipsizing needs no copy each frame
    final Path path = new Path();
    ArrayList<HomeData.Row> all = new ArrayList<HomeData.Row>(), shown = new ArrayList<HomeData.Row>();
    final HashSet<String> open = new HashSet<String>();
    String sig = "";
    float[] tops = new float[0], hs = new float[0];
    final ArrayList<float[]> lines = new ArrayList<float[]>();         // detail lines: {top, bottom, row, line}
    float x0, y0;
    boolean longFired;
    java.util.HashSet<String> alerts;
    boolean termOn;                                               // the rows in place of the timeline (a tap on the bright view's name, or the prompt line)
    View termWin, timeWin;                                        // their window, and the day's
    HomeThread home; private boolean chosen;
    /** the user's choice of what stands below the ring (pref hmTerminal): the terminal, or the thread with the day */
    boolean wanted() { return chosen = Prefs.of(ms.l).getBoolean("hmTerminal", false); }
    void choose(boolean terminal) { Prefs.of(ms.l).edit().putBoolean("hmTerminal", terminal).apply(); chosen = terminal; setTerm(terminal); }

    /** the day's own figures and facts beside it, or (the home is about one thing) not */
    void beside(boolean on) {
        if (termOn || now == null) return;
        int v = on ? android.view.View.VISIBLE : android.view.View.GONE;
        now.setVisibility(v);
        facts.setVisibility(v);
        needs.setVisibility(v);
    }

    /** all the figures in place of the day and its thread, or the day again */
    void setTerm(boolean on) {
        boolean anim = termWin != null && timeWin != null && termOn != on && Motion.on(ms.l) && isAttachedToWindow();
        termOn = on; if (home != null) { home.bare(on); facts.setVisibility(on ? View.GONE : View.VISIBLE); needs.setVisibility(on ? View.GONE : View.VISIBLE); }      // (they are among the figures)
        if (anim) {                                                   // one gives way to the other
            final View out = on ? timeWin : termWin, in = on ? termWin : timeWin;
            MetroFx.cue(ms.l, MetroFx.FOLD);
            out.setPivotY(out.getHeight()); out.animate().cancel();
            out.animate().scaleY(0f).alpha(0f).setDuration(160).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(new Runnable() { public void run() {
                out.setVisibility(View.GONE); out.setScaleY(1f); out.setAlpha(1f);
                in.setVisibility(View.VISIBLE); in.setScaleY(0f); in.setAlpha(0f);
                in.post(new Runnable() { public void run() {
                    in.setPivotY(in.getHeight());
                    in.animate().scaleY(1f).alpha(1f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                    MetroFx.cue(ms.l, MetroFx.UNFOLD);
                } });
            } }).start();
        } else {
            if (termWin != null) termWin.setVisibility(on ? View.VISIBLE : View.GONE);
            if (timeWin != null) timeWin.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        refresh(true);
    }
    long atT = -1; int atDay;                                     // the dial scrubbed to this time of the day (ms), or -1
    HomeDial dl;
    HomeClean.Rows facts, needs; HomeNow now;                     // what the home shows of them by itself, and what is happening

    long rowsAt = -1;                                             // the rows were swapped (scrub): they come in from here
    final Motion.Changes chg = new Motion.Changes();             // a value that changed decodes, with an accent bar by it
    final Runnable longPress = new Runnable() { public void run() {
        longFired = true;
        int i = rowAt(y0);
        if (i < 0) return;
        performHapticFeedback(0);
        held = shown.get(i); hx = x0; hy = y0;                          // let go: its menu; dragged: onto another row (Combine)
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        invalidate();
    } };

    // ---- a row held and dragged onto another
    HomeData.Row held; boolean dragging; float hx, hy;              // the row under the finger, and where the finger is
    final Runnable creep = new Runnable() { public void run() {         // near the window's edge the rows move under the finger
        if (!dragging || !(termWin instanceof android.widget.ScrollView)) return;
        float in = hy - termWin.getScrollY(), edge = 40 * dp; int by = out() ? 0 : in < edge ? -1 : in > termWin.getHeight() - edge ? 1 : 0;
        if (by != 0) { int s0 = termWin.getScrollY(); termWin.scrollBy(0, Math.round(by * 5 * dp)); hy += termWin.getScrollY() - s0; invalidate(); }
        postOnAnimation(this);
    } };

    /** dragged out of the window's top: to be carried over other apps (Carry) */
    boolean out() { return dragging && termWin != null && hy - termWin.getScrollY() < -28 * dp; }

    /** the row the held one hangs over, or null */
    /** between which rows the held one hangs: it goes there, before this one; -1: over a row, or nowhere */
    int gap() {
        if (!dragging || out()) return -1; int from = shown.indexOf(held);
        for (int i = 0; i <= shown.size(); i++) { float y = i < shown.size() ? tops[i] : i == 0 ? 0 : tops[i - 1] + hs[i - 1]; if (Math.abs(hy - y) < 9 * dp * k()) return i == from || i == from + 1 ? -1 : i; }
        return -1;
    }
    HomeData.Row over() {
        if (gap() >= 0) return null;
        int i = dragging && !out() ? rowAt(hy) : -1;
        return i < 0 || shown.get(i) == held ? null : shown.get(i);
    }

    HeldRow lifted;                                              // the held row itself, drawn over the home

    void letGo() { held = null; dragging = false; removeCallbacks(creep); refresh(true); }

    /** a row leans (dp, down) towards the held one it can answer with, the nearer the more; the rest sink back (alpha) */
    static float lean(float rowY, float heldY, float dp) { float d = heldY - rowY; return Math.signum(d) * Math.min(14 * dp, 1500 * dp * dp / (Math.abs(d) + 60 * dp)); }
    final java.util.HashMap<String, Spring[]> leans = new java.util.HashMap<String, Spring[]>();

    boolean pairs(HomeData.Row x) { return held != null && x != held && Combine.kind(Combine.topic(held.key), Combine.topic(x.key)) != Combine.Kind.ASK; }

    /** {how far row i leans, how much of it shows} now */
    float[] leaning(int i, long now) {
        HomeData.Row x = shown.get(i); Spring[] s = leans.get(x.key);
        boolean join = this.join != null;
        if (!dragging && !join && s == null) return null;
        if (s == null) leans.put(x.key, s = new Spring[]{new Spring(0, 320, 24), new Spring(1, 200, 28)});
        float to = dragging && !out() && pairs(x) ? lean(tops[i] + hs[i] / 2, hy, dp) : 0, al = dragging ? pairs(x) ? 1 : 0.28f : join ? x.key.equals(joinB.key) ? 1 : 0.4f : 1;
        if (!Motion.on(ms.l)) { s[0].set(to); s[1].set(al); } else { s[0].to(to, now); s[1].to(al, now); }
        if (!dragging && !join && s[0].still(0) && s[1].still(1)) { leans.remove(x.key); return null; }
        postInvalidateOnAnimation();
        return new float[]{s[0].v, Math.max(0, Math.min(1, s[1].v))};
    }

    // ---- two rows closed into one: the answer stands where the lower one was, for a while; a tap opens it in full
    static final long JOIN_MS = 7000;
    Combine.Ans join; HomeData.Row joinA, joinB; Combine.Kind joinK; 
    final Runnable unjoin = new Runnable() { public void run() { join = null; joinA = joinB = null; refresh(true); } };

    void joined(HomeData.Row a, HomeData.Row b, Combine.Kind k, Combine.Ans ans) {
        if (!isShown() || shown.indexOf(b) < 0) { Combine.panel(ms, k, a.label() + " + " + b.label(), ans); return; }
        join = ans; joinA = a; joinB = b; joinK = k; MetroFx.joined(ms.l);
        removeCallbacks(unjoin); postDelayed(unjoin, JOIN_MS); invalidate();
        announceForAccessibility(ans.full);
    }

    void drawJoined(Canvas c, float top) {
        float K = k(), w = getWidth();
        tp.setTypeface(MetroShade.regular);
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setTextSize(11 * sd);
        tp.setColor(HomeData.ORANGE);
        c.drawText(joinA.label() + " and " + joinB.label(), 0, top + 14 * dp * K, tp);
        tp.setTextSize(14 * sd); tp.setColor(Metro.TEXT); c.drawText(Metro.shrink(tp, Combine.line(join), w), 0, top + 33 * dp * K, tp);
    }

    // ---- the dial's leave marker: what would follow, in place of the rows (the terminal's window shows for as long)
    Depart.In depart; long departAt = -1;

    void leave(Depart.In in, long at) {
        boolean was = departAt >= 0;
        depart = in; departAt = at;
        if (was != at >= 0 && !termOn && termWin != null && timeWin != null) { termWin.setVisibility(at >= 0 ? View.VISIBLE : View.GONE); timeWin.setVisibility(at >= 0 ? View.GONE : View.VISIBLE); }
        refresh(true);
    }

    // ---- rows lent for a while (an event worked back from, a day tried out), in place of the usual ones
    ArrayList<HomeData.Row> lent;

    void lend(ArrayList<HomeData.Row> rows) {
        boolean was = lent != null;
        lent = rows;
        if (was != (rows != null) && !termOn && termWin != null && timeWin != null) {
            termWin.setVisibility(rows != null ? View.VISIBLE : View.GONE);
            timeWin.setVisibility(rows != null ? View.GONE : View.VISIBLE);
        }
        refresh(true);
    }

    HomeRows(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        dp = ms.dp; sd = ms.sd;
        tp.setTypeface(MetroShade.mono(ms.l));
        setClickable(true);
        refresh(true);
    }

    /** the dial scrubbed to a time of a day (one home), or back to now (dayMs < 0) */
    void at(long dayMs, int day) {
        if (dayMs == atT && day == atDay) return;
        if ((dayMs < 0) != (atT < 0)) { rowsAt = Motion.now(); invalidate(); }   // into or out of the scrub: the rows type in again
        atT = dayMs; atDay = day;
        refresh(true);
    }

    @Override void refresh(boolean force) {
        if (held != null || join != null) return;                  // the rows hold still under a held one and beside an answer; letGo() and unjoin catch up
        if (home != null && chosen != Prefs.of(ms.l).getBoolean("hmTerminal", false)) { setTerm(wanted()); return; }      // chosen in Settings
        int view = HomeViews.of(ms.l);
        ArrayList<HomeData.Row> L;
        if (departAt >= 0) {
            L = Depart.rows(depart, departAt);
        } else if (lent != null) {
            L = lent;
        } else if (atT >= 0) {                                                    // the dial is scrubbed: that time's rows
            long t = HomeData.dayAt(atDay) + atT;
            L = HomeOne.rowsAt(ms.l, ms, HudBus.data, t, atDay);
        } else {
            L = HomeMenu.arrange(ms.l, view, HomeViews.rank(ms.l, ms, HudBus.data, HomeViews.rows(ms.l, ms, HudBus.data, view)));   // what matters now leads (the dock shows the first four)
        }
        StringBuilder b = new StringBuilder();
        for (HomeData.Row x : L) {
            b.append(x.key).append('|').append(x.value).append('|').append(x.right).append('|').append(x.detail.size()).append(';');
            if (x.keys != null) for (String g : x.keys) b.append(g);
            if (x.spark != null && x.spark.length > 0) b.append(Math.round(x.spark[x.spark.length - 1] * 10));
        }
        b.append(termOn).append(atT).append(departAt).append(lent != null);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; all = L;
        java.util.HashSet<String> al = new java.util.HashSet<String>();      // a row that newly needs you: the dial pings
        for (HomeData.Row x : L) if (x.alert) al.add(x.key);
        if (alerts != null && dl != null && departAt < 0 && lent == null) for (String k : al) if (!alerts.contains(k)) { dl.ping(HomeData.RED); break; }
        if (atT < 0 && departAt < 0 && lent == null) alerts = al;
        boolean ch = false;
        for (HomeData.Row x : L) ch |= chg.see(x.key, x.value);
        chg.done();
        if (ch) Motion.chirp(ms.l);
        shown = new ArrayList<HomeData.Row>(); for (HomeData.Row x : all) if (!x.stage) shown.add(x);          // (what the phone is doing is said on top)
        if (needs != null && departAt < 0 && lent == null && atT < 0) {
            boolean low = dl != null && dl.plugByC > 0;
            java.util.HashSet<String> told = now == null ? new java.util.HashSet<String>() : NowPick.told(now.now.all);
            facts.feed(all, low, told);
            needs.feed(all, low, told);
        }
        requestLayout(); invalidate();
    }

    /** the font scale beyond the default: rows grow with it so text never overlaps */
    float k() { return Math.max(1f, sd / dp) * dens; }

    float dens = 1f;                                              // 0.85 on a desk or on its side (Posture): the rows tighten, more fit
    private final Posture posture = new Posture();
    private android.hardware.SensorManager psm;
    private final android.hardware.SensorEventListener pl = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            posture.feed(e.values[0], e.values[1], e.values[2], android.os.SystemClock.uptimeMillis());
            float d = Posture.scale(posture.desk);
            if (d != dens) { dens = d; requestLayout(); invalidate(); }
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        try {
            if (!Prefs.of(ms.l).getBoolean("hmAdaptive", true)) return;
            psm = (android.hardware.SensorManager) ms.l.getSystemService(Context.SENSOR_SERVICE);
            android.hardware.Sensor g = psm == null ? null : psm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY);
            if (g == null && psm != null) g = psm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
            if (g != null) psm.registerListener(pl, g, android.hardware.SensorManager.SENSOR_DELAY_NORMAL); else psm = null;
        } catch (Throwable e) { Incidents.fail(ms.l, "posture", e); psm = null; }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (psm != null) { try { psm.unregisterListener(pl); } catch (Throwable bad) { psm = null; } psm = null; }
    }

    float rowH(HomeData.Row x) { return (40 + (open.contains(x.key) && !x.detail.isEmpty() ? 12 + 26 * x.detail.size() : 0)) * dp * k(); }

    @Override protected void onMeasure(int ws, int hs0) {
        tops = new float[shown.size()]; hs = new float[shown.size()];
        float y = 0;
        for (int i = 0; i < shown.size(); i++) { tops[i] = y; hs[i] = rowH(shown.get(i)); y += hs[i]; }
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(y + 12 * dp));
    }

    final ArrayList<float[]> keyR = new ArrayList<float[]>();               // the rows' buttons: {l, t, r, b, row, key}

    final Runnable lyricTick = new Runnable() { public void run() { refresh(false); } };   // the lyrics row follows the song

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), K = k(); lines.clear(); keyR.clear(); removeCallbacks(lyricTick); long t = Motion.now();
        if (termOn && Link.mState == 3) for (HomeData.Row x : shown) if (x.key.equals("lyrics")) { postDelayed(lyricTick, 1000); break; }
        java.util.HashMap<String, String> was = HomeSeen.rows(ms.l, HomeViews.of(ms.l));   // since you last looked
        boolean coming = rowsAt >= 0 && t - rowsAt < 700 && Motion.on(ms.l), anyOpen = false; if (Motion.booting() || chg.live() || coming) postInvalidateOnAnimation();
        for (HomeData.Row x : shown) anyOpen |= exp(x);
        for (int i = 0; i < shown.size(); i++) {
            HomeData.Row x = shown.get(i); float top = tops[i], h = hs[i], bq = coming ? Motion.out((t - rowsAt - i * 35L) / 260f) : Motion.boot(140 + i * 45L, 260); if (bq <= 0) continue;
            if (dragging && x == held || join != null && x.key.equals(joinA.key)) continue;                       // it is under the finger (HeldRow), or closed into the other
            if (join != null && x.key.equals(joinB.key)) { drawJoined(c, top); continue; }
            boolean ex = exp(x);
            float[] ln = leaning(i, t);
            float al = bq * (anyOpen && !ex ? 0.45f : 1) * (ln == null ? 1 : ln[1]), dy = ln == null ? 0 : ln[0];
            int sc = al < 1 ? c.saveLayerAlpha(0, top + Math.min(0, dy), w, top + h + Math.max(0, dy), Math.round(255 * al)) : c.save();
            c.translate(-(1 - bq) * 20 * dp, dy);
            tp.setTypeface(MetroShade.regular);
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setTextSize(13 * sd);
            float base = Metro.mid(tp, top + 20 * dp * K), rx = w;
            int col = Metro.role(x.col);
            boolean fresh = departAt < 0 && lent == null && chg.q(x.key, 500) < 1;
            if (x.keys != null) for (int k = x.keys.length - 1; k >= 0; k--) {
                float kw = tp.measureText(x.keys[k]);
                tp.setColor(Metro.ACCENT);
                c.drawText(x.keys[k], rx - kw, base, tp);
                keyR.add(new float[]{rx - kw - 6 * dp, top, rx + 6 * dp, top + 40 * dp * K, i, k});
                rx -= kw + 20 * dp;
            }
            String dl = was.isEmpty() ? null : MetroLock.delta(was.get(HomeSeen.flat(x.key)), HomeSeen.flat(x.value)); tp.setTextSize(11 * sd); tp.setTextAlign(Paint.Align.RIGHT);
            if (!x.right.isEmpty()) { tp.setColor(Metro.DIM); String r0 = Metro.brief(tp, x.right, w * 0.32f); c.drawText(r0, rx, base, tp); rx -= tp.measureText(r0) + 10 * dp; }
            if (dl != null) { tp.setColor(Metro.ACCENT); c.drawText(dl, rx, base, tp); rx -= tp.measureText(dl) + 10 * dp; }                                    // moved since you last looked
            if (x.cone != null) { Sure.cone(c, p, path, rx - 64 * dp, rx, base - 14 * dp, base, x.cone, col, dp); rx -= 74 * dp; }                                 // how long the charge lasts, as wide as it is unsure
            else if (x.spark != null && x.spark.length > 1) { history(c, x.spark, rx - 56 * dp, base - 13 * dp, 56 * dp, 13 * dp, x.col == Metro.TEXT ? Metro.DIM : col); rx -= 66 * dp; }
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setTextSize(13 * sd);
            tp.setColor(x.alert ? HomeData.RED : ex ? Metro.ACCENT : Metro.DIM);
            String name = Metro.shrink(tp, x.label(), w * 0.34f);
            c.drawText(name, 0, base, tp);
            float vx = tp.measureText(name) + 12 * dp;
            // broken: a forecast; fading dots: a guess
            tp.setTextSize(15 * sd);
            tp.setColor(fresh ? Metro.ACCENT : x.alert ? HomeData.RED : col);
            String v = x.key.startsWith("chat") ? Metro.shrink(tp, x.value, rx - vx - 4 * dp) : Metro.brief(tp, x.value, rx - vx - 4 * dp);
            c.drawText(v, vx, base, tp);
            Sure.rule(c, p, vx, vx + tp.measureText(v), base + 6 * dp, col, Sure.of(x), dp);
            if (ex) for (int k = 0; k < x.detail.size(); k++) {
                float ly = top + (40 + 26 * k) * dp * K;
                Object[] o = x.detail.get(k);
                tp.setTextSize(13 * sd);
                tp.setColor(o.length > 1 && o[1] != null ? Metro.TEXT : Metro.SUB);
                c.drawText(Metro.shrink(tp, (String) o[0], w - 16 * dp), 16 * dp, Metro.mid(tp, ly + 13 * dp * K), tp);
                lines.add(new float[]{ly, ly + 26 * dp * K, i, k});
            }
            c.restoreToCount(sc);
        }
        int g = gap(); if (g >= 0) { float y = g < shown.size() ? tops[g] : tops[g - 1] + hs[g - 1]; p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * dp); p.setColor(Metro.ACCENT); c.drawLine(0, y, w, y, p); p.setStyle(Paint.Style.FILL); }
    }

    private boolean exp(HomeData.Row x) { return open.contains(x.key) && !x.detail.isEmpty(); }

    /** a figure's history as one fine line */
    private void history(Canvas c, float[] v, float x, float y, float w, float h, int col) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE; for (float f : v) if (!Float.isNaN(f)) { lo = Math.min(lo, f); hi = Math.max(hi, f); } if (hi < lo) return;
        path.rewind();
        boolean on = false;
        for (int i = 0; i < v.length; i++) {
            if (Float.isNaN(v[i])) continue;
            float px = x + w * i / (v.length - 1), py = y + h - (hi > lo ? (v[i] - lo) / (hi - lo) : 0.5f) * h;
            if (on) path.lineTo(px, py);
            else path.moveTo(px, py);
            on = true;
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(col); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
    }

    /** where they stand, for the thread: an open one parts it (top: this view's place in the home) */
    void beside(DayThread.Marks m, float top) { for (int i = 0; i < shown.size() && i < tops.length; i++) if (exp(shown.get(i))) m.add(top + tops[i], top + tops[i] + hs[i], 0.8f, -1); }

    @Override boolean emptyAt(float x, float y) { return y >= 0 && rowAt(y) < 0; }

    int rowAt(float y) {
        for (int i = 0; i < shown.size(); i++) if (y >= tops[i] && y < tops[i] + hs[i]) return i;
        return -1;
    }

    float[] lineAt(float y) {
        for (float[] z : lines) if (y >= z[0] && y < z[1]) return z;
        return null;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX(); y0 = e.getY(); longFired = false;
                postDelayed(longPress, Hold.wait(getContext()));
                return true;
            case MotionEvent.ACTION_MOVE:
                if (held != null) {
                    HomeData.Row was = over(); boolean wasOut = out(); int wasGap = gap();
                    hx = e.getX(); hy = e.getY();
                    if (!dragging && Math.hypot(hx - x0, hy - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        dragging = true; postOnAnimation(creep);
                        int[] o = new int[2]; getLocationOnScreen(o); int[] wo = new int[2]; if (termWin != null) termWin.getLocationOnScreen(wo); int hi = shown.indexOf(held);
                        lifted = HeldRow.lift(ms.l, held, getWidth() - 16 * dp, o[0] + getWidth() / 2f, o[1] + (hi < 0 ? y0 : tops[hi] + 20 * dp * k()), wo[1]);
                        MetroFx.cue(ms.l, MetroFx.KEY);
                    }
                    HomeData.Row on = over();
                    if (lifted != null) { lifted.asks = gap() >= 0 ? "put it here" : on == null ? null : "+ " + on.label() + "  " + Combine.hint(Combine.topic(held.key), Combine.topic(on.key)); lifted.finger(e); }
                    if (on != was && on != null || out() != wasOut || gap() != wasGap && gap() >= 0) { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); if (on != null) MetroFx.sound(ms.l, MetroFx.TICK); }
                    invalidate();
                    return true;
                }
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(longPress);
                return true;
            case MotionEvent.ACTION_CANCEL: removeCallbacks(longPress); if (held != null) { if (lifted != null) lifted.back(); lifted = null; letGo(); } return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(longPress);
                if (held != null) {
                    final HomeData.Row a = held, b = over(); boolean moved = dragging, out = out(); final HeldRow h = lifted; lifted = null;
                    final int view = HomeViews.of(ms.l);
                    int bi = b == null ? -1 : shown.indexOf(b);
                    int[] o = new int[2];
                    getLocationOnScreen(o);
                    float by = bi < 0 ? 0 : o[1] + tops[bi] + 20 * dp * k();
                    int gi = gap(); ArrayList<HomeData.Row> L = new ArrayList<HomeData.Row>(shown); final HomeData.Row above = gi > 0 ? L.get(gi - 1) : null, below = gi >= 0 && gi < L.size() ? L.get(gi) : null;
                    final Combine.Kind kind = b == null ? null : Combine.kind(Combine.topic(a.key), Combine.topic(b.key));
                    letGo();
                    if (!moved || h == null) { HomeMenu.row(ms, this, a, view); return true; }          // why it is here, pin, hide, snooze
                    if (gi >= 0) { h.back(); Order.place(ms, this, L, a, above, below); }
                    else if (out && h.flicked()) { h.away(); MetroFx.cue(ms.l, MetroFx.FOLD); }
                    else if (out) h.land(new Runnable() { public void run() { int[] at = h.landed(); Carry.add(ms.l, view, a, at[0], at[1]); } });
                    else if (b != null) {
                        performHapticFeedback(1);
                        h.close(o[0] + getWidth() / 2f, by, new Runnable() { public void run() {
                            if (kind == Combine.Kind.ASK) { Combine.ask(ms, a, b); return; }
                            Combine.work(ms, kind, new Combine.Got() { public void on(Combine.Ans ans) { HomeData.Row now = Carry.find(shown, b.key); joined(a, now == null ? b : now, kind, ans); } });
                        } });
                    } else h.back();
                    return true;
                }
                if (longFired) return true;
                float dx = e.getX() - x0, dy = e.getY() - y0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                float[] z = lineAt(y0);
                if (dx < -60 * dp && Math.abs(dx) > 1.5f * Math.abs(dy) && x0 < getWidth() - 28 * dp) {   // swiped left on a line: clear it (not from the edge: that is Back)
                    if (z != null) {
                        Object[] ln = shown.get((int) z[2]).detail.get((int) z[3]);
                        if (ln.length > 2 && ln[2] != null) { ((Runnable) ln[2]).run(); performHapticFeedback(1); postDelayed(new Runnable() { public void run() { refresh(true); } }, 500); }
                    }
                    return true;
                }
                if (Math.hypot(dx, dy) > slop) return true;
                for (float[] kz : keyR) if (x0 >= kz[0] - 4 * dp && x0 < kz[2] + 4 * dp && y0 >= kz[1] - 4 * dp && y0 < kz[3] + 4 * dp) {   // a row's button: at once
                    HomeData.Row kr = shown.get((int) kz[4]);
                    if (kr.keyRun != null && (int) kz[5] < kr.keyRun.length) {
                        MetroFx.both(this, MetroFx.TICK);
                        kr.keyRun[(int) kz[5]].run();
                        postDelayed(new Runnable() { public void run() { refresh(true); } }, 500);
                    }
                    return true;
                }
                performHapticFeedback(1);
                if (z != null) {                                                             // a detail line
                    Object[] ln = shown.get((int) z[2]).detail.get((int) z[3]);
                    if (ln[1] != null) { HomeData.Row of = shown.get((int) z[2]); Unfold.arm(this, 0, z[0], getWidth(), z[1], of.label(), (String) ln[0], Metro.ACCENT); ((Runnable) ln[1]).run(); }
                    return true;
                }
                int i = rowAt(y0);
                if (join != null) {                                                          // the answer: in full; anywhere else: the rows again
                    boolean on = i >= 0 && shown.get(i).key.equals(joinB.key); Combine.Ans a = join; String name = joinA.label() + " + " + joinB.label();
                    removeCallbacks(unjoin); unjoin.run();
                    if (on) { Combine.panel(ms, joinK, name, a); return true; }
                }
                if (i >= 0 && i < shown.size()) {
                    HomeData.Row x = shown.get(i);
                    HomeViews.tapped(ms.l, x.key);
                    MetroFx.sound(ms.l, MetroFx.TICK);                                      // a row tapped: the tile sound
                    if (x.detail.isEmpty()) {
                        if (x.open != null) {
                            Unfold.arm(this, 0, tops[i], getWidth(), tops[i] + hs[i], x.label(), x.value, x.alert ? HomeData.RED : Metro.ACCENT);
                            x.open.run();
                        }
                    }
                    else if (!open.remove(x.key)) open.add(x.key);
                    requestLayout(); invalidate();
                }
                return true;
            }
            default: return true;
        }
    }
}
