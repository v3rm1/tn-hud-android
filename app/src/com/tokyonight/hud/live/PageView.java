package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * The common ground of the full pages added in v318 (kitchen, ferments, music, rewind, game night, roulette): black,
 * the mono header, light text, outlined buttons, tap targets that run a Runnable, and a height that follows what
 * was drawn (inside a ScrollView). A page draws in draw(Canvas, w) from the top and returns where it ended.
 */
abstract class PageView extends View {
    final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.graphics.Path bp = new android.graphics.Path();
    final ArrayList<Object[]> hits = new CanvasA11y.Hits();      // {RectF, Runnable}
    RectF pressed;
    int contentH;

    PageView(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); CanvasA11y.attach(this, (CanvasA11y.Hits) hits); q.setFontFeatureSettings("tnum"); }

    /** draw from the top; returns the y it ended at */
    abstract float draw(Canvas c, float w);

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.max(MeasureSpec.getSize(hs), contentH));
    }

    @Override protected final void onDraw(Canvas c) {
        hits.clear();
        foldOn = false; cardOn = false;
        int h = (int) (foldEnd(draw(c, getWidth())) + 60 * dp);
        if (h != contentH) { contentH = h; post(new Runnable() { public void run() { requestLayout(); } }); }
    }

    void refresh() { invalidate(); }

    float text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
        int c0 = (col == 0x77FFFFFF || col == 0x66FFFFFF) ? Metro.SUB : col;
        q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(c0); q.setTextAlign(al);
        ((CanvasA11y.Hits) hits).say(al == Paint.Align.LEFT ? x + 1 : al == Paint.Align.CENTER ? x : x - 1, y, s);
        c.drawText(s == null ? "" : s, x, y, q);
        return q.measureText(s == null ? "" : s);
    }

    /** s cut with an ellipsis to fit maxW in the paint q is set up with */
    String ell(String s, float maxW) {
        if (s == null) return "";
        if (q.measureText(s) <= maxW) return s;
        int lo = 0, hi = s.length();                                      // the longest prefix that fits with the ellipsis
        while (lo < hi) { int mid = (lo + hi + 1) / 2; if (q.measureText(s, 0, mid) + q.measureText("\u2026") <= maxW) lo = mid; else hi = mid - 1; }
        return s.substring(0, lo).trim() + "\u2026";
    }

    /** a list row: the right label at the right edge (w - x), the left text from x cut short so the two never overlap */
    void row(Canvas c, String left, float x, float y, float sz, int col, boolean mono, String right, float rsz, int rcol, float w) {
        float rw = right == null || right.isEmpty() ? 0 : text(c, right, w - x, y, rsz, rcol, Paint.Align.RIGHT, true) + 12 * dp;
        q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp);
        text(c, ell(left, w - 2 * x - rw), x, y, sz, col, Paint.Align.LEFT, mono);
    }

    /** wrapped text from y (the first baseline); returns the y below the last line */
    float wrap(Canvas c, String s, float x, float y, float maxW, float sz, int col, boolean mono) {
        q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp);
        float lh = sz * dp * 1.3f;
        for (String para : (s == null ? "" : s).split("\n")) {
            StringBuilder ln = new StringBuilder();
            for (String word : para.split(" ")) {
                String t = ln.length() == 0 ? word : ln + " " + word;
                if (q.measureText(t) > maxW && ln.length() > 0) { text(c, ln.toString(), x, y, sz, col, Paint.Align.LEFT, mono); y += lh; ln = new StringBuilder(word); }
                else ln = new StringBuilder(t);
            }
            text(c, ln.toString(), x, y, sz, col, Paint.Align.LEFT, mono); y += lh;
        }
        return y;
    }

    String settingsGroup;

    // ---- foldable sections: fold() draws a section's heading with a chevron and a tap that folds it; a folded section's body is
    //      still drawn by the page, but clipped away, and its height and taps are dropped at the next fold() or the page's end
    private boolean foldOn; private float foldY0; private int foldHit0; private Canvas foldC;

    /** the heading of a section at baseline y (the page then draws its body as before); key names the fold, kept between visits.
     *  Returns the baseline to go on from: y, or higher up when the section before this one is folded. */
    float fold(Canvas c, final String key, String title, float m, float y, float w) {
        if (cardC != c) cardOn = false;
        if (foldOn && foldC != c) foldOn = false;
        if (foldOn || cardOn) y = foldEnd(y) + 16 * dp;            // the section before ends here (its card is closed), a little lower
        cardOn = true; cardTop = y - 22 * dp; cardC = c; cardX0 = Math.max(4 * dp, m - 8 * dp); cardX1 = w - cardX0;
        q.setStyle(Paint.Style.FILL); q.setColor(Metro.LINE); c.drawRect(cardX0, cardTop, cardX1, cardTop + Math.max(1f, dp), q);       // the deck heading: a hairline and an accent notch above
        q.setColor(Metro.ACCENT); c.drawRect(cardX0, cardTop, cardX0 + 28 * dp, cardTop + Math.max(2f, 1.8f * dp), q);
        q.setLetterSpacing(0.12f);
        text(c, title, m, y, 10, Metro.ACCENT, Paint.Align.LEFT, true);
        q.setLetterSpacing(0);
        final String pk = "fold|" + getContext().getClass().getSimpleName() + "|" + key;
        boolean shut = Prefs.of(getContext()).getBoolean(pk, false);
        text(c, shut ? "\u25b8" : "\u25be", w - m, y, 12, Metro.DIM, Paint.Align.RIGHT, true);
        hits.add(new Object[]{new RectF(0, y - 18 * dp, w, y + 12 * dp), new Runnable() { public void run() {
            android.content.SharedPreferences sp = Prefs.of(getContext()); sp.edit().putBoolean(pk, !sp.getBoolean(pk, false)).apply(); invalidate();
        } }});
        if (shut) { foldOn = true; foldY0 = y + 22 * dp; foldHit0 = hits.size(); foldC = c; c.save(); c.clipRect(0, 0, 0, 0); }
        return y;
    }

    /** the y after a folded section's body is taken out (y itself when the section is open) */

    float foldEnd(float y) {
        if (foldOn) {
            foldOn = false;
            foldC.restore();
            while (hits.size() > foldHit0) hits.remove(hits.size() - 1);
            y = foldY0;
        }
        if (cardOn) {                                                   // the deck card around the section
            cardOn = false;
            Metro.ncShape(bp, cardX0, cardTop, cardX1, y + 4 * dp, 8 * dp, 2 * dp, (cardX1 - cardX0) * 0.3f);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(Metro.LINE);
            cardC.drawPath(bp, q);
        }
        return y;
    }

    private boolean cardOn; private float cardTop, cardX0, cardX1; private Canvas cardC;

    TextView deckTitle;                                          // the shared header's title (host() sets it)

    /** the page's title goes to the deck header above it (pages that show several views retitle it); returns the y the body starts at */
    float header(Canvas c, String s) {
        final String t = s + " \u25be";
        if (deckTitle != null && !t.contentEquals(deckTitle.getText())) post(new Runnable() { public void run() { deckTitle.setText(t); } });
        return 10 * dp;
    }

    /** an outlined chamfered mono button with its left edge at x and its top at y; returns its right edge */
    float button(Canvas c, String label, float x, float y, int col, Runnable r) {
        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
        RectF a = new RectF(x, y, x + q.measureText(label) + 24 * dp, y + 34 * dp);
        Metro.ncShape(bp, a.left, a.top, a.right, a.bottom, 6 * dp, 2 * dp, 8 * dp);
        if (pressed != null && pressed.top == a.top - 5 * dp && pressed.left == a.left) {
            q.setStyle(Paint.Style.FILL); q.setColor((col & 0x00FFFFFF) | 0x2E000000); c.drawPath(bp, q);
        }
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(col); c.drawPath(bp, q);
        text(c, label, a.left + 12 * dp, a.top + 22 * dp, 12, col, Paint.Align.LEFT, true);
        hits.add(new Object[]{new RectF(a.left, a.top - 5 * dp, a.right, a.bottom + 5 * dp), r});   // drawn 34 dp, taps from 44 dp
        return a.right;
    }

    /** a filled chamfered button (the main action) */
    float solid(Canvas c, String label, float x, float y, Runnable r) {
        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
        RectF a = new RectF(x, y, x + q.measureText(label) + 24 * dp, y + 34 * dp);
        Metro.ncShape(bp, a.left, a.top, a.right, a.bottom, 6 * dp, 2 * dp, 8 * dp);
        q.setStyle(Paint.Style.FILL); q.setColor(pressed != null && pressed.top == a.top - 5 * dp && pressed.left == a.left ? HomeData.CYAN : Metro.ACCENT); c.drawPath(bp, q);
        text(c, label, a.left + 12 * dp, a.top + 22 * dp, 12, 0xFF000000, Paint.Align.LEFT, true);
        hits.add(new Object[]{new RectF(a.left, a.top - 5 * dp, a.right, a.bottom + 5 * dp), r});   // drawn 34 dp, taps from 44 dp
        return a.right;
    }

    void tap(float l, float t, float r, float b, Runnable run) { hits.add(new Object[]{new RectF(l, t, r, b), run}); }

    void rule(Canvas c, float y, float w) { q.setStyle(Paint.Style.FILL); q.setColor(0x22FFFFFF); c.drawRect(16 * dp, y, w - 16 * dp, y + Math.max(1, dp), q); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            pressed = null;
            for (int i = hits.size() - 1; i >= 0; i--) {
                RectF hr = (RectF) hits.get(i)[0];
                if (hr.contains(e.getX(), e.getY())) { pressed = hr; invalidate(); break; }
            }
            return true;
        }
        if (act == MotionEvent.ACTION_CANCEL) {
            if (pressed != null) { pressed = null; invalidate(); }
            return true;
        }
        if (act != MotionEvent.ACTION_UP) return true;
        pressed = null;
        for (int i = hits.size() - 1; i >= 0; i--) {                    // the last drawn (a button over a row) first
            Object[] h = hits.get(i);
            if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
            MetroFx.haptic(this, 0);
            ((Runnable) h[1]).run();
            invalidate();
            break;
        }
        invalidate();
        return true;
    }

    static android.widget.ScrollView host(android.app.Activity a, PageView v) {
        a.getWindow().setStatusBarColor(0xFF000000); a.getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(a));
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        View set = null;
        if (v.settingsGroup != null) {
            final String grp = v.settingsGroup;
            android.widget.TextView t = new android.widget.TextView(a);
            t.setText("SET"); t.setTextColor(Metro.SUB); t.setTypeface(MetroShade.mono(a)); t.setTextSize(10); t.setLetterSpacing(0.10f);
            float dp = a.getResources().getDisplayMetrics().density;
            t.setPadding(Math.round(9 * dp), Math.round(6 * dp), Math.round(9 * dp), Math.round(6 * dp));
            t.setBackground(Glass.tactileCut(Metro.LINE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
            t.setContentDescription("Settings for this page");
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { MetroFx.haptic(x, MetroFx.TICK); SetWallpaper.openGroup(x.getContext(), grp); } });
            set = t;
        }
        android.widget.LinearLayout frame = SubAppChrome.deckFrame(a, String.valueOf(a.getTitle()).toUpperCase(java.util.Locale.getDefault()), Metro.ACCENT, sv, set);
        v.deckTitle = (android.widget.TextView) frame.getChildAt(0).getTag();
        a.setContentView(frame);
        return sv;
    }

    /** a one-line text prompt; done gets the text (not called on cancel) */
    interface Got { void on(String s); }

    static void ask(android.app.Activity a, String title, String hint, String now, int type, final Got done) {
        Glass g = new Glass(a, true, null);
        final android.widget.EditText e = g.field(now != null ? now : "");
        e.setSingleLine(true); Metro.shrinkable(e); e.setHint(hint);
        e.setInputType(type);
        e.setSelection(e.getText().length());
        g.sheet(title, "INPUT", g.padded(e), new String[]{"Cancel", "OK"}, new Glass.Pick() {
            public void on(int w) { if (w == 1) done.on(e.getText().toString().trim()); }
        }).show();
    }

    static void pick(android.app.Activity a, String title, String[] items, final Glass.Pick p) {
        new Glass(a, true, null).list(title, items, -1, p).show();
    }
}
