package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

/**
 * The common ground of the full pages added in v318 (kitchen, ferments, music, rewind, game night, roulette): black,
 * the mono header, light text, outlined buttons, tap targets that run a Runnable, and a height that follows what
 * was drawn (inside a ScrollView). A page draws in draw(Canvas, w) from the top and returns where it ended.
 */
abstract class PageView extends View {
    final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.graphics.Path bp = new android.graphics.Path();
    final ArrayList<Object[]> hits = new ArrayList<Object[]>();      // {RectF, Runnable}
    RectF pressed;
    int contentH;

    PageView(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); q.setFontFeatureSettings("tnum"); }

    /** draw from the top; returns the y it ended at */
    abstract float draw(Canvas c, float w);

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.max(MeasureSpec.getSize(hs), contentH));
    }

    @Override protected final void onDraw(Canvas c) {
        hits.clear();
        int h = (int) (draw(c, getWidth()) + 60 * dp);
        if (h != contentH) { contentH = h; post(new Runnable() { public void run() { requestLayout(); } }); }
    }

    void refresh() { invalidate(); }

    float text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
        int c0 = (col == 0x77FFFFFF || col == 0x66FFFFFF) ? Metro.SUB : col;
        q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(c0); q.setTextAlign(al);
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

    float header(Canvas c, String s) {
        text(c, "TN-HUD // " + s, 16 * dp, 26 * dp, 11, Metro.ACCENT, Paint.Align.LEFT, true);
        if (settingsGroup != null && getWidth() > 0) {
            final String grp = settingsGroup;
            float r = getWidth() - 16 * dp;
            text(c, "SET", r, 26 * dp, 11, Metro.DIM, Paint.Align.RIGHT, true);
            hits.add(new Object[]{new RectF(r - 44 * dp, 6 * dp, getWidth() - 4 * dp, 38 * dp),
                    new Runnable() { public void run() { SetWallpaper.openGroup(getContext(), grp); } }});
        }
        if (getWidth() > 0) {
            float ry = 34 * dp;
            q.setStyle(Paint.Style.FILL); q.setColor(Metro.LINE);
            c.drawRect(16 * dp, ry, getWidth() - 16 * dp, ry + Math.max(1f, dp), q);
            q.setColor(Metro.ACCENT);
            c.drawRect(16 * dp, ry, 40 * dp, ry + Math.max(1.5f, 1.5f * dp), q);
        }
        return 34 * dp;
    }

    /** an outlined chamfered mono button with its left edge at x and its top at y; returns its right edge */
    float button(Canvas c, String label, float x, float y, int col, Runnable r) {
        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
        RectF a = new RectF(x, y, x + q.measureText(label) + 24 * dp, y + 34 * dp);
        Metro.ncShape(bp, a.left, a.top, a.right, a.bottom, 6 * dp, 2 * dp, 8 * dp);
        if (pressed != null && pressed.equals(a)) {
            q.setStyle(Paint.Style.FILL); q.setColor((col & 0x00FFFFFF) | 0x2E000000); c.drawPath(bp, q);
        }
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(col); c.drawPath(bp, q);
        text(c, label, a.left + 12 * dp, a.top + 22 * dp, 12, col, Paint.Align.LEFT, true);
        hits.add(new Object[]{a, r});
        return a.right;
    }

    /** a filled chamfered button (the main action) */
    float solid(Canvas c, String label, float x, float y, Runnable r) {
        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
        RectF a = new RectF(x, y, x + q.measureText(label) + 24 * dp, y + 34 * dp);
        Metro.ncShape(bp, a.left, a.top, a.right, a.bottom, 6 * dp, 2 * dp, 8 * dp);
        q.setStyle(Paint.Style.FILL); q.setColor(pressed != null && pressed.equals(a) ? HomeData.CYAN : Metro.ACCENT); c.drawPath(bp, q);
        text(c, label, a.left + 12 * dp, a.top + 22 * dp, 12, 0xFF000000, Paint.Align.LEFT, true);
        hits.add(new Object[]{a, r});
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
        a.setContentView(sv);
        return sv;
    }

    /** a one-line text prompt; done gets the text (not called on cancel) */
    interface Got { void on(String s); }

    static void ask(android.app.Activity a, String title, String hint, String now, int type, final Got done) {
        final android.widget.EditText e = new android.widget.EditText(a);
        e.setSingleLine(true); Metro.shrinkable(e); e.setHint(hint); if (now != null) e.setText(now);
        e.setInputType(type);
        android.widget.FrameLayout f = new android.widget.FrameLayout(a);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0); f.addView(e);
        new android.app.AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert).setTitle(title).setView(f)
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) { done.on(e.getText().toString().trim()); } })
                .setNegativeButton("Cancel", null).show();
    }

    static void pick(android.app.Activity a, String title, String[] items, final Glass.Pick p) {
        new android.app.AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert).setTitle(title)
                .setItems(items, new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) { p.on(w); } }).show();
    }
}
