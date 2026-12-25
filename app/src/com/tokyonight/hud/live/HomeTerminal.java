package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

/**
 * The terminal home: the phone as one line per thing (HomeData.rows): a key, its value, a sparkline for what has a history,
 * a note on the right. Tap a row to open it into its detail lines (a tap on a line opens it, a swipe to the left clears
 * a notification); hold a row to open what it is about. The prompt above the rows filters them as you type; Enter opens
 * the first match, or, when nothing matches or it reads as a question, asks it: the answer streams in here as terminal
 * output under the prompt (a question, a question about your own figures, "what can you do", opening a TN-HUD page or
 * action); anything that needs a DO IT goes to Ask. Tap the output to close it, hold it to carry on in Ask. free, next,
 * leave and cell are answered at once from the phone's own figures; mix <mood> makes a mix from your music.
 * Hold a row and drag it onto another for what the two mean together (Combine). A broken line under a value is a forecast,
 * fading dots a guess (Sure); dragged out of the top it is carried over other apps (Carry); the charge has a cone, as wide as its run-out is unsure.
 * Values that moved since you last looked carry the change in the accent colour (HomeSeen).
 *
 * In the one home (HomeOne) it is the dock under the timeline: four rows until its prompt line is tapped (then all of
 * them), the filter dimming the timeline and the dial's events too, and while the dial is scrubbed the rows are that
 * time's (HomeOne.rowsAt: the weather then, the cell by then, what is on or next, when to leave, the free gap).
 */
final class HomeTerminal extends HomeView {
    final MetroStart ms;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);   // a TextPaint, so ellipsizing needs no copy each frame
    final Path path = new Path();
    final RectF r = new RectF();
    ArrayList<HomeData.Row> all = new ArrayList<HomeData.Row>(), shown = new ArrayList<HomeData.Row>();
    final HashSet<String> open = new HashSet<String>();
    String filter = "", sig = "", prompt = "";
    TextView headTv, outTv, watchTv;
    String watchCmd = "";
    final Runnable watchTick = new Runnable() { public void run() { updateWatch(); } };
    volatile int asking;                                          // the question in flight (a newer one ends an older one's output)
    float[] tops = new float[0], hs = new float[0];
    final ArrayList<float[]> lines = new ArrayList<float[]>();         // detail lines: {top, bottom, row, line}
    float x0, y0;
    boolean longFired;
    java.util.HashSet<String> alerts;
    int typedN;                                                  // the rows that have started typing in (one key sound each)                            // the rows that needed you at the last refresh
    boolean termOn;                                               // the rows in place of the timeline (a tap on the prompt line switches; pref hmTerm)
    EditText inputV; View termWin, timeWin, chipBar; LinearLayout chipRow;   // the ask> line, command chips, and windows
    /** show the terminal (its rows where the timeline was, and the ask> line), or the timeline again */
    void setTerm(boolean on) {
        boolean anim = termWin != null && timeWin != null && termOn != on && Motion.on(ms.l) && isAttachedToWindow();
        termOn = on;
        Prefs.of(ms.l).edit().putBoolean("hmTerm", on).apply();
        if (anim) {                                                   // the one going folds down into the prompt line, the other unfolds out of it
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
                if (termOn) { rowsAt = Motion.now(); typedN = 0; invalidate(); }       // the rows type in, a block cursor leading
            } }).start();
        } else {
            if (termWin != null) termWin.setVisibility(on ? View.VISIBLE : View.GONE);
            if (timeWin != null) timeWin.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        if (inputV != null) { inputV.setVisibility(on ? View.VISIBLE : View.GONE); if (!on && inputV.getText().length() > 0) inputV.setText(""); }
        if (chipBar != null) { chipBar.setVisibility(on ? View.VISIBLE : View.GONE); if (on) rebuildChips(); }
        if (!on) stopWatch();
        clean();
        if (!on && outTv != null) { asking++; outTv.setVisibility(View.GONE); }
        refresh(true);
    }
    long atT = -1; int atDay;                                     // the dial scrubbed to this time of the day (ms), or -1
    HomeTimeline tl; HomeDial dl;
    HomeClean.Rows facts, needs; View edge;                       // the clean home's own rows, and the line above the prompt

    /** the clean home: the prompt and its line only while the terminal is open, the rows that need you only while it isn't */
    void clean() {
        if (needs == null) return;
        if (headTv != null) headTv.setVisibility(termOn ? View.VISIBLE : View.GONE);
        if (edge != null) edge.setVisibility(termOn ? View.VISIBLE : View.GONE);
        needs.setVisibility(termOn ? View.GONE : View.VISIBLE);
    }
    long rowsAt = -1;                                             // the rows were swapped (scrub): they type in from here                                 // what the dock's filter dims as well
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
    HomeData.Row over() {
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

    // ---- two rows closed into one: the answer types itself out where the lower one was, for a while; a tap opens it in full
    static final long JOIN_MS = 7000;
    Combine.Ans join; HomeData.Row joinA, joinB; Combine.Kind joinK; long joinAt;
    final Runnable unjoin = new Runnable() { public void run() { join = null; joinA = joinB = null; refresh(true); } };

    void joined(HomeData.Row a, HomeData.Row b, Combine.Kind k, Combine.Ans ans) {
        if (!isShown() || shown.indexOf(b) < 0) { Combine.panel(ms, k, a.label() + " + " + b.label(), ans); return; }
        join = ans; joinA = a; joinB = b; joinK = k; joinAt = Motion.now(); MetroFx.joined(ms.l);
        removeCallbacks(unjoin); postDelayed(unjoin, JOIN_MS); invalidate();
        announceForAccessibility(ans.full);
    }

    void drawJoined(Canvas c, float top) {
        float w = getWidth(), K = k(), h = 40 * dp * K; long t = Motion.now() - joinAt;
        r.set(dp, top + dp, w - dp, top + h - dp); cut(r, 9 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(HomeData.ORANGE); c.drawPath(path, p); Metro.lit(c, path, HomeData.ORANGE, dp, p);
        String s = Combine.line(join); int n = Motion.on(ms.l) ? (int) Math.max(0, Math.min(s.length(), (t - 120) * 0.045f)) : s.length();
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM); c.drawText(joinA.label() + " + " + joinB.label(), 14 * dp, top + 14 * dp * K, tp);
        tp.setTextSize(12 * sd); tp.setColor(Metro.TEXT); String v = Metro.shrink(tp, s.substring(0, n), w - 34 * dp); c.drawText(v, 14 * dp, top + 30 * dp * K, tp);
        if (n < s.length()) { float bx = 16 * dp + tp.measureText(v); p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT); c.drawRect(bx, top + 20 * dp * K, bx + 7 * dp, top + 32 * dp * K, p); postInvalidateOnAnimation(); }
    }

    /** the place the held row left, and the row it hangs over */
    void drawHeld(Canvas c) {
        float w = getWidth(), h = 40 * dp * k(); int i = shown.indexOf(held); HomeData.Row on = over();
        if (i >= 0) {
            r.set(4 * dp, tops[i] + 4 * dp, w - 4 * dp, tops[i] + h - 4 * dp); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(HomeTimeline.withA(Metro.DIM, 0x99)); p.setPathEffect(gap); path.reset(); path.addRect(r, Path.Direction.CW); c.drawPath(path, p); p.setPathEffect(null);
        }
        if (on != null) { int o = shown.indexOf(on); Spring[] s = leans.get(on.key); float y = tops[o] + (s == null ? 0 : s[0].v); r.set(dp, y + dp, w - dp, y + h - dp); cut(r, 9 * dp); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(Metro.ACCENT); c.drawPath(path, p); }
    }
    final android.graphics.DashPathEffect gap;

    // ---- the dial's leave marker: what would follow, in place of the rows (the terminal's window shows for as long)
    Depart.In depart; long departAt = -1;

    void leave(Depart.In in, long at) {
        boolean was = departAt >= 0;
        depart = in; departAt = at;
        if (was != at >= 0 && !termOn && termWin != null && timeWin != null) { termWin.setVisibility(at >= 0 ? View.VISIBLE : View.GONE); timeWin.setVisibility(at >= 0 ? View.GONE : View.VISIBLE); }
        refresh(true);
    }

    // ---- rows lent for a while (an event worked back from, a day tried out), in place of the usual ones
    ArrayList<HomeData.Row> lent; String lentCmd = "";

    void lend(String cmd, ArrayList<HomeData.Row> rows) {
        boolean was = lent != null;
        lent = rows; lentCmd = cmd;
        if (was != (rows != null) && !termOn && termWin != null && timeWin != null) { termWin.setVisibility(rows != null ? View.VISIBLE : View.GONE); timeWin.setVisibility(rows != null ? View.GONE : View.VISIBLE); }
        refresh(true);
    }

    HomeTerminal(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        dp = ms.dp; sd = ms.sd; gap = new android.graphics.DashPathEffect(new float[]{4 * dp, 5 * dp}, 0);
        tp.setTypeface(MetroShade.mono(ms.l));
        setClickable(true);
        refresh(true);
    }

    /** the prompt and the rows, one column; ms.homeView is the rows */

    static View make(final MetroStart ms) {
        final HomeTerminal t = new HomeTerminal(ms);
        ms.homeView = t;
        LinearLayout box = new LinearLayout(ms.l);
        box.setOrientation(LinearLayout.VERTICAL);
        String model = Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-');
        t.prompt = "tn@" + model + ":~$ ";
        TextView head = ms.l.tv(t.prompt + HomeViews.NAMES[HomeViews.of(ms.l)].toLowerCase(Locale.ROOT) + " --live", 12, Metro.ACCENT);
        t.headTv = head;
        head.setPadding(0, ms.px(2), 0, ms.px(8));
        head.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {   // the terminal in place of the timeline, and back
            v.performHapticFeedback(1); t.setTerm(!t.termOn);
        } });
        head.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {   // the panel: a hold, not a pull (409: a scroll of the timeline above it pulled it open)
            v.performHapticFeedback(0); ms.l.openPanel(); return true;
        } });
        // in thumb reach: a sideways swipe on the prompt line steps the view (NOW, WORLD, FOCUS, OPS), a hold opens the panel
        head.setMinHeight(ms.px(40)); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setOnTouchListener(new View.OnTouchListener() {
            float hx, hy;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: hx = e.getRawX(); hy = e.getRawY(); v.getParent().requestDisallowInterceptTouchEvent(true); return false;
                    case MotionEvent.ACTION_UP: {
                        float dx = e.getRawX() - hx, dy = e.getRawY() - hy, far = 48 * ms.dp;
                        if (Math.abs(dx) > far && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                            int n = HomeViews.NAMES.length, cur = HomeViews.of(ms.l);
                            v.performHapticFeedback(1); ms.setHomeView((cur + (dx < 0 ? 1 : n - 1)) % n);
                            v.setPressed(false); return true;
                        }
                        return false;
                    }
                    default: return false;
                }
            }
        });
        box.addView(head);
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(ms.l);
        hsv.setHorizontalScrollBarEnabled(false); hsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout crow = new LinearLayout(ms.l); crow.setOrientation(LinearLayout.HORIZONTAL);
        crow.setPadding(0, 0, 0, ms.px(6));
        hsv.addView(crow);
        box.addView(hsv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t.chipBar = hsv; t.chipRow = crow;
        final TextView wtv = ms.l.tv("", 11, HomeData.GREEN);
        wtv.setPadding(ms.px(10), ms.px(5), ms.px(10), ms.px(5));
        GradientDrawable wb = new GradientDrawable(); wb.setColor(0xFF000000); wb.setStroke(Math.max(1, ms.px(1)), (HomeData.GREEN & 0xFFFFFF) | 0x66000000);
        wtv.setBackground(wb); wtv.setVisibility(View.GONE);
        wtv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { t.stopWatch(); } });
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.bottomMargin = ms.px(6);
        box.addView(wtv, wlp);
        t.watchTv = wtv;
        final EditText f = new EditText(ms.l);
        f.setHint("ask> filter, or ask anything");
        f.setHintTextColor(HomeData.VIOLET); f.setTextColor(HomeData.CYAN);
        f.setTypeface(MetroShade.mono(ms.l)); f.setTextSize(14);
        f.setSingleLine(true); Metro.shrinkable(f);
        f.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        f.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xFF000000); bg.setStroke(Math.max(1, ms.px(1)), HomeData.VIOLET);
        f.setBackground(bg);
        f.setPadding(ms.px(12), ms.px(8), ms.px(12), ms.px(8));
        f.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                t.setFilter(e.toString().trim());
                Prefs.of(ms.l).edit().putString("hmQ", e.toString()).putLong("hmStateAt", System.currentTimeMillis()).apply();
            }
        });
        // after Android closed TN-HUD in the background: the half-typed line and the dock's state as they were (30 min)
        android.content.SharedPreferences st = Prefs.of(ms.l);
        if (System.currentTimeMillis() - st.getLong("hmStateAt", 0) < 30 * 60000L) {
            String q0 = st.getString("hmQ", "");
            if (!q0.isEmpty()) { f.setText(q0); f.setSelection(q0.length()); }
        }
        f.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int action, android.view.KeyEvent ev) {
            if (t.submit(f.getText().toString().trim())) f.setText("");
            return true;
        } });
        box.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t.inputV = f;
        final TextView out = new TextView(ms.l);                           // Ask's answer, as terminal output
        out.setTypeface(MetroShade.mono(ms.l)); out.setTextSize(12); out.setTextColor(Metro.TEXT);
        out.setPadding(ms.px(12), ms.px(10), ms.px(12), ms.px(10));
        out.setLineSpacing(0, 1.15f);
        GradientDrawable ob = new GradientDrawable(); ob.setColor(0xFF000000); ob.setStroke(Math.max(1, ms.px(1)), (Metro.ACCENT & 0xFFFFFF) | 0x55000000);
        out.setBackground(ob);
        out.setVisibility(View.GONE);
        out.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { t.asking++; out.setVisibility(View.GONE); } });
        out.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            Object q = out.getTag(); t.asking++; out.setVisibility(View.GONE);
            ms.l.startActivity(AskAct.open(ms.l, "text", q == null ? null : (String) q));
            return true;
        } });
        t.outTv = out;
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.topMargin = ms.px(6);
        box.addView(out, olp);
        box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    void setFilter(String q) {
        filter = q.toLowerCase(Locale.getDefault()); applyFilter(); requestLayout(); invalidate();
        if (tl != null) { tl.filter = filter; tl.invalidate(); }
        if (dl != null) { dl.filter = filter; dl.invalidate(); }
    }

    void applyFilter() {
        shown = new ArrayList<HomeData.Row>();
        for (HomeData.Row x : all) if (filter.isEmpty() || x.key.contains(filter) || x.value.toLowerCase(Locale.getDefault()).contains(filter)) shown.add(x);
    }

    /** the dial scrubbed to a time of a day (one home), or back to now (dayMs < 0) */
    void at(long dayMs, int day) {
        if (dayMs == atT && day == atDay) return;
        if ((dayMs < 0) != (atT < 0)) { rowsAt = Motion.now(); invalidate(); }   // into or out of the scrub: the rows type in again
        atT = dayMs; atDay = day;
        refresh(true);
    }

    /** Enter: open the first match; a question, or no match, goes to Ask. True when the line was used. */
    boolean submit(String q) {
        if (q.isEmpty()) return false;
        rememberCmd(q);
        String sum = outTv == null ? null : Formula.line(ms.l, q);
        if (sum != null) { outTv.setTag(q); show(++asking, prompt + q + "\n" + sum + "\n\n# tap: close"); refresh(true); return true; }
        if (outTv != null) {                                                     // the dock's own commands: free, next, leave, cell, macros, mix <mood>, db, food, pipes
            String[] pipe = DockPipe.splitPipe(q);
            if (pipe != null) {
                if (DockPipe.runAsync(this, pipe[0], pipe[1])) return true;
                String left = HomeOne.command(ms, pipe[0]);
                if (left != null) {
                    String out = DockPipe.sink(ms, pipe[1], left);
                    outTv.setTag(q); show(++asking, prompt + q + "\n" + out + "\n\n# tap: close");
                    return true;
                }
            }
            if (DockPipe.runAsync(this, q, null)) return true;
            String w = q.toLowerCase(Locale.ROOT);
            if (w.startsWith("watch ")) { startWatch(w.substring(6).trim()); return true; }
            if (w.equals("watch")) { stopWatch(); return true; }
            if (w.startsWith("mix ") && w.length() > 4) { mix(q.substring(4).trim()); return true; }
            if ((w.startsWith("note ") || w.startsWith("todo ") || w.startsWith("buy ")) && q.trim().indexOf(' ') > 0) {   // into the vault's phone folder
                final String kind = w.substring(0, w.indexOf(' ')), text = q.substring(q.indexOf(' ') + 1).trim();
                final int my = ++asking;
                final String file = kind.equals("note") ? "Notes.md" : kind.equals("todo") ? "Todos.md" : "Shopping.md";
                if (kind.equals("buy")) Shopping.add(ms.l, text, "");
                Vault.Done d = new Vault.Done() { public void on(final String err) { ms.view.post(new Runnable() { public void run() {
                    show(my, prompt + q + "\n" + (err == null ? "saved to phone/" + file : (kind.equals("buy") ? "on the shopping list; not in the vault: " : "not saved: ") + err) + "\n\n# tap: close");
                    if (err == null && kind.equals("todo")) refresh(true);
                } }); } };
                if (kind.equals("note")) Vault.note(ms.l, text, d); else if (kind.equals("todo")) Vault.todo(ms.l, text, d); else Vault.buy(ms.l, text, d);
                show(my, prompt + q + "\n" + "saving\u2026");
                return true;
            }
            String ans = HomeOne.command(ms, q);
            if (ans != null) { outTv.setTag(q); show(++asking, prompt + q + "\n" + ans + "\n\n# tap: close"); return true; }
        }
        if (!shown.isEmpty() && q.indexOf(' ') < 0) { open.add(shown.get(0).key); requestLayout(); invalidate(); return false; }
        if (outTv == null || !Ask.on(ms.l) || AskAct.steps(q) != null) { ms.l.startActivity(AskAct.open(ms.l, "text", q)); return true; }
        ask(q);
        return true;
    }

    void startWatch(String what) {
        if (what.isEmpty() || "off".equals(what) || "stop".equals(what)) { stopWatch(); return; }
        watchCmd = what;
        if (watchTv != null) watchTv.setVisibility(View.VISIBLE);
        updateWatch();
    }

    void stopWatch() {
        watchCmd = "";
        removeCallbacks(watchTick);
        if (watchTv != null) watchTv.setVisibility(View.GONE);
    }

    void updateWatch() {
        removeCallbacks(watchTick);
        if (watchCmd.isEmpty() || watchTv == null || !termOn) return;
        HudRenderer.Data d = HudBus.data;
        String line;
        if ("cell".equals(watchCmd) && d != null) {
            line = "WATCH CELL  " + d.battery + "%  " + (Float.isNaN(d.pwrW) ? "" : String.format(Locale.US, "%.1f W  ", d.pwrW)) + (Float.isNaN(d.tempC) ? "" : String.format(Locale.US, "%.1f\u00b0C", d.tempC)) + (d.charging ? "  CHG" : "");
        } else if ("net".equals(watchCmd) && d != null) {
            line = "WATCH NET  " + (d.net == null ? "OFFLINE" : d.net) + (d.wifiRssi != Integer.MIN_VALUE ? "  " + d.wifiRssi + " dBm" : "") + (d.linkMbps > 0 ? "  " + d.linkMbps + " Mbps" : "");
        } else {
            String ans = HomeOne.command(ms, watchCmd);
            line = "WATCH " + watchCmd.toUpperCase(Locale.ROOT) + "  " + (ans == null ? "--" : ans.replace('\n', ' '));
        }
        watchTv.setText(line + "  \u00b7 tap: stop");
        if (isShown() && hasWindowFocus()) postDelayed(watchTick, 5000L);
    }

    static final String[] BUILTIN_CMDS = {"free", "next", "leave", "cell", "macros"};

    static String[] cmdsForView(int view) {
        if (view == HomeViews.FOCUS) return new String[]{"focus", "obs", "mail", "drive", "slots"};
        if (view == HomeViews.OPS) return new String[]{"watch cell", "dl", "routines", "history", "macros"};
        if (view == HomeViews.WORLD) return new String[]{"tz", "timer", "leave", "next", "free"};
        return new String[]{"next", "slots", "claude", "daily", "free"};
    }

    void rememberCmd(String q) {
        String s = q.replace('\n', ' ').trim();
        if (s.isEmpty() || s.length() > 48) return;
        ArrayList<String> L = new ArrayList<String>();
        L.add(s);
        for (String ln : Prefs.str(ms.l, "hmHist", "").split("\n")) {
            String t = ln.trim();
            if (!t.isEmpty() && !t.equalsIgnoreCase(s) && L.size() < 4) L.add(t);
        }
        StringBuilder b = new StringBuilder();
        for (String x : L) { if (b.length() > 0) b.append('\n'); b.append(x); }
        Prefs.of(ms.l).edit().putString("hmHist", b.toString()).apply();
        rebuildChips();
    }

    void rebuildChips() {
        if (chipRow == null) return;
        chipRow.removeAllViews();
        ArrayList<String> items = new ArrayList<String>();
        if (Prefs.of(ms.l).getBoolean("askSug", true)) {                           // FOR NOW first: the questions you usually ask at this hour, one tap
            try {
                for (AskSuggest.Sug g : AskSuggest.rank(Prefs.str(ms.l, "askQlog", ""), Prefs.str(ms.l, "askQhide", ""), System.currentTimeMillis(), 2)) items.add(g.q);
            } catch (Throwable e) { Incidents.fail(ms.l, "for now chips", e); }
        }
        for (String ln : Prefs.str(ms.l, "hmHist", "").split("\n")) {
            String t = ln.trim();
            boolean dup0 = false;
            for (String x : items) if (x.equalsIgnoreCase(t)) { dup0 = true; break; }
            if (!t.isEmpty() && !dup0 && items.size() < 6) items.add(t);
        }
        for (String b : cmdsForView(HomeViews.of(ms.l))) {
            boolean dup = false;
            for (String x : items) if (x.equalsIgnoreCase(b)) { dup = true; break; }
            if (!dup) items.add(b);
        }
        for (final String cmd : items) {
            int cc = HudFrame.cmdChipCol(cmd);
            TextView tv = ms.l.tv(cmd, 11, cc);
            tv.setPadding(ms.px(9), ms.px(4), ms.px(9), ms.px(4));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF000000); bg.setStroke(Math.max(1, ms.px(1)), HomeTimeline.withA(cc, 0x88));
            tv.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = ms.px(6);
            tv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                v.performHapticFeedback(1);
                if (submit(cmd) && inputV != null) inputV.setText("");
            } });
            chipRow.addView(tv, lp);
        }
        try {                                                                              // your latest TN-HUD pages and actions: one tap from the prompt, whatever the view
            int added = 0;
            for (final Actions.A pg : Actions.recent(ms.l, 6)) {
                if (added >= 2 || pg.id.equals("ask") || pg.id.equals("apps") || pg.id.startsWith("view_")) continue;
                final String pid = pg.id;
                TextView tv = ms.l.tv(pg.title.toLowerCase(Locale.ROOT), 11, Metro.ACCENT);
                tv.setPadding(ms.px(9), ms.px(4), ms.px(9), ms.px(4));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFF000000); bg.setStroke(Math.max(1, ms.px(1)), HomeTimeline.withA(Metro.ACCENT, 0x88));
                tv.setBackground(bg);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = ms.px(6);
                tv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); Actions.run(ms.l, pid); } });
                chipRow.addView(tv, lp); added++;
            }
        } catch (Throwable e) { Incidents.fail(ms.l, "page chips", e); }
    }

    /** mix <mood>: a mix from your own music (Mix), made off the main thread */
    void mix(final String mood) {
        final int me = ++asking;
        final String head = prompt + "mix " + mood + "\n";
        outTv.setTag("make a mix for " + mood);
        show(me, head + "mixing\u2026");
        Bg.thread(new Runnable() { public void run() {
            String r;
            try { r = Mix.make(ms.l, mood); } catch (Throwable t) { r = null; }
            show(me, head + (r == null ? "no mix: it needs your music library and the model running (Ask)" : "\u2192 " + r) + "\n\n# tap: close");
        } }, "tnhud-dock-mix").start();
    }

    /** the answer streamed into the output block; what needs a DO IT goes to Ask */
    void ask(final String q) {
        final int me = ++asking;
        final android.content.Context c = ms.l;
        final StringBuilder o = new StringBuilder(prompt + "ask " + q + "\n");
        outTv.setTag(q);
        show(me, o.toString() + "\u2026");
        Bg.thread(new Runnable() { public void run() {
            try {
                String why = Ask.blocker(c);
                if (why != null) { o.append(why); return; }
                Ask.ensure(c);
                long t0 = System.currentTimeMillis();
                int hs;
                while ((hs = Ask.health()) != 200) {
                    if (me != asking) return;
                    if (Ask.startError != null) { o.append("error: ").append(Ask.startError); return; }
                    if (System.currentTimeMillis() - t0 > 120000) { o.append("error: the model didn't start"); return; }
                    show(me, o + (hs < 0 ? "starting the model" : "loading the model") + " \u00b7 " + (System.currentTimeMillis() - t0) / 1000 + " s");
                    Thread.sleep(1000);
                }
                show(me, o + "thinking\u2026");
                org.json.JSONObject r = Brain.route(c, q);
                String in = r == null ? "answer" : r.optString("intent", "answer");
                if (in.equals("help")) { o.append(Actions.summary()); return; }
                if (in.equals("open")) {
                    Actions.A a = Actions.match(r.optString("app", q));
                    if (a != null) { String did = Actions.run(c, a.id); o.append(did == null ? "error: it wouldn't run" : "\u2192 " + did); return; }
                }
                if (!in.equals("answer") && !in.equals("data")) {        // an action: confirmed in Ask
                    o.append("\u2192 handed to Ask (it may want a DO IT)");
                    ms.l.startActivity(AskAct.open(c, "text", q));
                    return;
                }
                org.json.JSONArray m = new org.json.JSONArray();
                Rag.Result rg = Rag.context(c, q, in.equals("data"), false);      // the same memory of the phone Ask has
                String mem = rg == null ? "" : "\n\n" + Rag.prompt(rg);
                if (in.equals("data")) m.put(new org.json.JSONObject().put("role", "system").put("content", Brain.factsPrompt(c, q) + mem))
                        .put(new org.json.JSONObject().put("role", "user").put("content", q));
                else m.put(new org.json.JSONObject().put("role", "system").put("content", Ask.preamble(c) + "\n\n" + Brain.SELF + mem))
                        .put(new org.json.JSONObject().put("role", "user").put("content", Ask.moment(c) + q));
                final StringBuilder a = new StringBuilder();
                final String head = o.toString() + (in.equals("data") ? "# from your phone's own figures\n" : "") + (rg == null ? "" : "# from " + rg.sourceLine() + "\n");
                long asked = System.currentTimeMillis();
                Ask.chat(c, m, new Ask.Stream() { public void on(String piece) { a.append(piece); show(me, head + a); } });
                o.setLength(0); o.append(head).append(Ask.clean(a.toString(), null));
                if (Ask.timingsAt >= asked && Ask.speed() != null) o.append("\n# ").append(Ask.speed());
            } catch (Throwable e) {
                o.append("error: ").append(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                if (me == asking) show(me, o + "\n\n# tap: close \u00b7 hold: carry on in Ask");
            }
        } }, "tnhud-term-ask").start();
    }

    void show(final int me, final String text) {
        ms.l.runOnUiThread(new Runnable() { public void run() {
            if (me != asking || outTv == null) return;
            outTv.setText(text); outTv.setVisibility(View.VISIBLE);
        } });
    }

    @Override void refresh(boolean force) {
        if (held != null || join != null) return;                  // the rows hold still under a held one and beside an answer; letGo() and unjoin catch up
        int view = HomeViews.of(ms.l);
        ArrayList<HomeData.Row> L;
        if (departAt >= 0) {
            L = Depart.rows(depart, departAt);
            if (headTv != null) { headTv.setText(prompt + "now --leave " + Day.hm(departAt)); headTv.setTextColor(HomeData.ORANGE); }
        } else if (lent != null) {
            L = lent;
            if (headTv != null) { headTv.setText(prompt + "now --" + lentCmd); headTv.setTextColor(HomeData.ORANGE); }
        } else if (atT >= 0) {                                                    // the dial is scrubbed: that time's rows
            long t = HomeData.dayAt(atDay) + atT;
            L = HomeOne.rowsAt(ms.l, ms, HudBus.data, t, atDay);
            if (headTv != null) { headTv.setText(prompt + "now --at " + (atDay == 0 ? "" : (atDay > 0 ? "+" : "") + atDay + "d ") + Day.hm(t)); headTv.setTextColor(HomeData.ORANGE); }
        } else {
            L = HomeMenu.arrange(ms.l, view, HomeViews.rank(ms.l, ms, HudBus.data, HomeViews.rows(ms.l, ms, HudBus.data, view)));   // what matters now leads (the dock shows the first four)
            if (headTv != null) {
                headTv.setText(prompt + HomeViews.NAMES[view].toLowerCase(Locale.ROOT) + " --live" + (termOn ? "  \u25b4 timeline" : "  \u00b7 " + L.size() + " rows \u25be"));
                headTv.setTextColor(Metro.ACCENT);
            }
        }
        StringBuilder b = new StringBuilder();
        for (HomeData.Row x : L) {
            b.append(x.key).append('|').append(x.value).append('|').append(x.right).append('|').append(x.detail.size()).append(';');
            if (x.keys != null) for (String g : x.keys) b.append(g);
            if (x.spark != null && x.spark.length > 0) b.append(Math.round(x.spark[x.spark.length - 1] * 10));
        }
        b.append(termOn).append(atT).append(departAt).append(lentCmd).append(lent != null);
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
        applyFilter();
        if (needs != null && departAt < 0 && lent == null && atT < 0) { boolean low = dl != null && dl.plugByC > 0; facts.feed(all, low); needs.feed(all, low); }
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

    /** the key column's width: the widest key shown, so every value starts in one column */
    float keyW() {
        tp.setTextSize(13 * sd); tp.setTypeface(MetroShade.mono(ms.l));
        float m = 0; for (HomeData.Row x : shown) m = Math.max(m, tp.measureText(x.label()));
        return Math.max(86 * dp, m + 30 * dp);                             // the chevron, the key, a gap
    }

    @Override protected void onMeasure(int ws, int hs0) {
        tops = new float[shown.size()]; hs = new float[shown.size()];
        float y = 0;
        for (int i = 0; i < shown.size(); i++) { tops[i] = y; hs[i] = rowH(shown.get(i)); y += hs[i]; }
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(y + 12 * dp));
    }

    final ArrayList<float[]> keyR = new ArrayList<float[]>();               // the rows' buttons: {l, t, r, b, row, key}

    void cut(RectF q, float k) { Metro.cutRect(path, q, k); }

    final Runnable lyricTick = new Runnable() { public void run() { refresh(false); } };   // the lyrics row follows the song

    @Override protected void onDraw(Canvas c) {
        float w = getWidth();
        lines.clear(); keyR.clear();
        removeCallbacks(lyricTick);
        if (termOn && Link.mState == 3) for (HomeData.Row x : shown) if (x.key.equals("lyrics")) { postDelayed(lyricTick, 1000); break; }
        java.util.HashMap<String, String> was = HomeSeen.rows(ms.l, HomeViews.of(ms.l));   // since you last looked
        float kw = keyW(), K = k();
        boolean typing = rowsAt >= 0 && Motion.now() - rowsAt < 700 && Motion.on(ms.l);
        if (Motion.booting() || chg.live() || typing) postInvalidateOnAnimation();
        boolean anyOpen = false;
        for (HomeData.Row x0 : shown) if (open.contains(x0.key) && !x0.detail.isEmpty()) { anyOpen = true; break; }
        for (int i = 0; i < shown.size(); i++) {
            HomeData.Row x = shown.get(i);
            float top = tops[i], h = hs[i];
            // the boot (or a swap of rows): each row types in after the one above, its value decoding; a changed value decodes too
            float bq = typing ? Motion.out((Motion.now() - rowsAt - i * 45L) / 260f) : Motion.boot(140 + i * 45L, 260), cq = departAt >= 0 || lent != null ? 1 : chg.q(x.key, 500);   // (rows that follow a finger don't scramble at each step)
            if (bq <= 0) continue;
            if (dragging && x == held || join != null && x.key.equals(joinA.key)) continue;                       // it is under the finger (HeldRow), or closed into the other
            if (join != null && x.key.equals(joinB.key)) { drawJoined(c, top); continue; }
            float fa = anyOpen && !(open.contains(x.key) && !x.detail.isEmpty()) ? 0.45f : 1f;      // focus lens: while one row is open the rest step back
            float[] ln = leaning(i, Motion.now());
            if (ln != null) fa *= ln[1];
            float ly0 = ln == null ? 0 : ln[0];
            int rsc = bq < 1 || fa < 1 ? c.saveLayerAlpha(0, top + Math.min(0, ly0), w, top + h + Math.max(0, ly0), Math.round(255 * bq * fa)) : c.save();
            c.translate(-(1 - bq) * 14 * dp + Motion.jitter(bq, 3 * dp, i), ly0);
            if (cq < 1) { p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(Metro.ACCENT, Math.round(255 * (1 - cq)))); c.drawRect(0, top + 8 * dp * K, 2 * dp, top + 32 * dp * K, p); }
            boolean exp = open.contains(x.key) && !x.detail.isEmpty();
            if (exp) {
                r.set(0, top + 2 * dp, w, top + h - 2 * dp);
                path.reset(); float k = 9 * dp;
                path.moveTo(r.left, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k); path.lineTo(r.right, r.bottom); path.lineTo(r.left + k, r.bottom); path.lineTo(r.left, r.bottom - k); path.close();
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(HomeTimeline.withA(x.alert ? HomeData.RED : Metro.ACCENT, 0xFF)); c.drawPath(path, p);
                Metro.lit(c, path, x.alert ? HomeData.RED : Metro.ACCENT, dp, p);
            } else if (needs == null) {
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF12141F); c.drawRect(0, top + h - dp, w, top + h, p);
            }
            float px0 = exp ? 12 * dp : 0;
            tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(13 * sd); tp.setTypeface(MetroShade.mono(ms.l));
            float base = Metro.mid(tp, top + 20 * dp * K);                          // one baseline for the row, centred on its line
            tp.setColor(x.alert ? HomeData.RED : x.col == Metro.TEXT ? Metro.DIM : Metro.role(x.col));
            c.drawText(exp ? "▾" : x.alert ? "!" : "›", px0, base, tp);
            tp.setColor(x.alert ? HomeData.RED : exp ? Metro.ACCENT : Metro.DIM);
            c.drawText(x.label(), px0 + 16 * dp, base, tp);
            String dl = was.isEmpty() ? null : MetroLock.delta(was.get(HomeSeen.flat(x.key)), HomeSeen.flat(x.value));
            tp.setTextSize(10 * sd);
            float rightW = x.right.isEmpty() ? 0 : Math.min(tp.measureText(x.right), w * 0.3f) + 8 * dp, dlW = dl == null ? 0 : tp.measureText(dl) + 8 * dp;
            float reserve = (x.spark != null || x.cone != null ? 76 * dp : 0) + rightW + dlW + 4 * dp + (x.keys != null ? x.keys.length * 38 * dp * K : 0);   // measured, so the right-hand notes never overlap the value
            tp.setTextSize(13 * sd); tp.setColor(Metro.role(x.col));
            String shownV = Metro.shrink(tp, Motion.decode(x.value, Math.min(bq, cq)), w - (px0 + kw) - reserve);
            if (typing && bq < 1) shownV = shownV.substring(0, Math.max(0, Math.min(shownV.length(), Math.round(shownV.length() * bq))));   // typed in
            c.drawText(shownV, px0 + kw, base, tp);
            if (bq >= 1) Sure.rule(c, p, px0 + kw, px0 + kw + tp.measureText(shownV), base + 6 * dp, Metro.role(x.col), Sure.of(x), dp);   // broken: a forecast; fading dots: a guess
            if (typing && bq > 0 && i >= typedN) { typedN = i + 1; MetroFx.cue(ms.l, MetroFx.TYPE); }   // a key for each row as it starts typing
            if (typing && bq < 1) {                                                // the block cursor leading the typing
                float bx = px0 + kw + tp.measureText(shownV) + 2 * dp;
                p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT); c.drawRect(bx, base - 11 * dp * K, bx + 7 * dp * K, base + 2 * dp, p);
            }
            float rx = w - 4 * dp - (exp ? 8 * dp : 0);
            if (x.keys != null) {                                                // buttons (music): square, with room for a thumb
                float ks = 32 * dp * K, kg = 6 * dp;
                for (int k = x.keys.length - 1; k >= 0; k--) {
                    r.set(rx - ks, top + 4 * dp * K, rx, top + 4 * dp * K + ks); cut(r, 6 * dp);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(k == 1 ? HomeTimeline.withA(Metro.role(x.col), 0xFF) : Metro.LINE); c.drawPath(path, p);
                    tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(14 * sd); tp.setColor(k == 1 ? Metro.role(x.col) : Metro.TEXT);
                    c.drawText(x.keys[k], r.centerX(), Metro.mid(tp, r.centerY()), tp);
                    keyR.add(new float[]{r.left, r.top, r.right, r.bottom, i, k});
                    rx -= ks + kg;
                }
            }
            if (!x.right.isEmpty()) {
                tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
                c.drawText(Metro.shrink(tp, x.right, w * 0.3f), rx, base, tp); rx -= rightW;
            }
            if (dl != null) {                                                    // moved since you last looked
                tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(10 * sd); tp.setColor(Metro.ACCENT);
                c.drawText(dl, rx, base, tp); rx -= tp.measureText(dl) + 8 * dp;
            }
            if (x.cone != null) Sure.cone(c, p, path, rx - 72 * dp, rx, base - 14 * dp, base, x.cone, Metro.role(x.col), dp);   // how long the charge lasts, as wide as it is unsure
            else if (x.spark != null && x.spark.length > 1) {                       // the history, as bars scaled to its largest
                float mx = 1e-6f; for (float v : x.spark) mx = Math.max(mx, v);
                float bw = 3 * dp, gap = 0.8f * dp, sx = rx - (x.spark.length * (bw + gap));
                p.setStyle(Paint.Style.FILL);
                for (int k = 0; k < x.spark.length; k++) {
                    float bh = Math.max(dp, 14 * dp * x.spark[k] / mx);
                    p.setColor(HomeTimeline.withA(x.col == Metro.TEXT ? Metro.DIM : Metro.role(x.col), k == x.spark.length - 1 ? 0xFF : 0x88));
                    c.drawRect(sx + k * (bw + gap), base - bh, sx + k * (bw + gap) + bw, base, p);
                }
            }
            if (exp) for (int k = 0; k < x.detail.size(); k++) {
                float ly = top + (40 + 26 * k) * dp * K;
                tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(12 * sd); tp.setColor(x.detail.get(k).length > 1 && x.detail.get(k)[1] != null ? Metro.TEXT : Metro.SUB);
                c.drawText(Metro.shrink(tp, (String) x.detail.get(k)[0], w - (px0 + kw) - 8 * dp), px0 + kw, Metro.mid(tp, ly + 13 * dp * K), tp);   // under the value column
                lines.add(new float[]{ly, ly + 26 * dp * K, i, k});
            }
            c.restoreToCount(rsc);
        }
        if (dragging && held != null) drawHeld(c);
    }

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
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (held != null) {
                    HomeData.Row was = over(); boolean wasOut = out();
                    hx = e.getX(); hy = e.getY();
                    if (!dragging && Math.hypot(hx - x0, hy - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        dragging = true; postOnAnimation(creep);
                        int[] o = new int[2]; getLocationOnScreen(o); int[] wo = new int[2]; if (termWin != null) termWin.getLocationOnScreen(wo); int hi = shown.indexOf(held);
                        lifted = HeldRow.lift(ms.l, held, getWidth() - 16 * dp, o[0] + getWidth() / 2f, o[1] + (hi < 0 ? y0 : tops[hi] + 20 * dp * k()), wo[1]);
                        MetroFx.cue(ms.l, MetroFx.KEY);
                    }
                    HomeData.Row on = over();
                    if (lifted != null) { lifted.asks = on == null ? null : "+ " + on.label() + "  " + Combine.hint(Combine.topic(held.key), Combine.topic(on.key)); lifted.finger(e); }
                    if (on != was && on != null || out() != wasOut) { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); if (on != null) MetroFx.sound(ms.l, MetroFx.TICK); }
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
                    final int view = HomeViews.of(ms.l); int bi = b == null ? -1 : shown.indexOf(b); int[] o = new int[2]; getLocationOnScreen(o); float by = bi < 0 ? 0 : o[1] + tops[bi] + 20 * dp * k();
                    final Combine.Kind kind = b == null ? null : Combine.kind(Combine.topic(a.key), Combine.topic(b.key));
                    letGo();
                    if (!moved || h == null) { HomeMenu.row(ms, this, a, view); return true; }          // why it is here, pin, hide, snooze
                    if (out && h.flicked()) { h.away(); MetroFx.cue(ms.l, MetroFx.FOLD); }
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
                    if (kr.keyRun != null && (int) kz[5] < kr.keyRun.length) { MetroFx.both(this, MetroFx.TICK); kr.keyRun[(int) kz[5]].run(); postDelayed(new Runnable() { public void run() { refresh(true); } }, 500); }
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
                    if (x.detail.isEmpty()) { if (x.open != null) { Unfold.arm(this, 0, tops[i], getWidth(), tops[i] + hs[i], x.label(), x.value, x.alert ? HomeData.RED : Metro.ACCENT); x.open.run(); } }
                    else if (!open.remove(x.key)) open.add(x.key);
                    requestLayout(); invalidate();
                }
                return true;
            }
            default: return true;
        }
    }
}
