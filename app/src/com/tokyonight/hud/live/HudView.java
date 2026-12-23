package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The scanner-style screens' shared drawing (DossierAct, ChronicleAct, YearAct): one paint and path, text in the
 * three faces (0 mono, 1 light, 2 semi), fitting and wrapping a line, a section heading with its rule, the cut-corner
 * plates, and taps on the areas the last frame registered in hits (a tap is a touch that didn't move 12 dp). A screen
 * draws itself in onDraw, adding {RectF, Runnable} to hits; its height can grow past the screen (contentH) inside a
 * ScrollView.
 */
abstract class HudView extends View {
    final float dp;
    final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final ArrayList<Object[]> hits = new CanvasA11y.Hits();   // {RectF, Runnable}, filled by onDraw
    float contentH;
    float downX, downY;
    RectF pressedRect;

    HudView(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; MetroShade.fonts(c); CanvasA11y.attach(this, (CanvasA11y.Hits) hits); }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(Math.max(contentH, getResources().getDisplayMetrics().heightPixels)));
    }

    /** grow (or shrink) to y once a frame has measured its content */
    void fitHeight(float y) { if (Math.abs(y - contentH) > dp) { contentH = y; requestLayout(); } }

    void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, int face) {
        q.setStyle(Paint.Style.FILL); q.setColor(col); q.setTextAlign(al); q.setTextSize(sz * dp);
        q.setTypeface(face == 0 ? MetroShade.mono(getContext()) : face == 1 ? MetroShade.light : MetroShade.semi);
        q.setLetterSpacing(face == 0 ? 0.12f : 0);
        q.setFontFeatureSettings(face == 0 ? "tnum" : null);
        ((CanvasA11y.Hits) hits).say(x, y, s);
        c.drawText(s, x, y, q);
        q.setLetterSpacing(0);
    }

    /** s cut to w with an ellipsis (in q's current face and size) */
    String fit(String s, float w) {
        if (q.measureText(s) <= w) return s;
        int n = q.breakText(s, true, w - q.measureText("…"), null);
        return s.substring(0, Math.max(0, n)).trim() + "…";
    }

    /** s in lines of at most w wide (max lines; the last one ends in an ellipsis when cut), in q's face and size */
    ArrayList<String> wrap(String s, float w, int max) {
        ArrayList<String> out = new ArrayList<String>();
        String rest = s;
        while (!rest.isEmpty() && out.size() < max) {
            int n = q.breakText(rest, true, w, null);
            if (n >= rest.length()) { out.add(rest); break; }
            int sp = rest.lastIndexOf(' ', n);
            if (sp <= 0) sp = n;
            if (out.size() == max - 1) {
                int e = q.breakText(rest, true, w - q.measureText("…"), null);
                out.add(rest.substring(0, e).trim() + "…"); break;
            }
            out.add(rest.substring(0, sp).trim()); rest = rest.substring(sp).trim();
        }
        return out;
    }

    /** a rule with a 28dp accent notch and an accent heading; returns the y for the first line under it */
    float section(final Canvas c, String s, float y, float W, float m) {
        if (cardC != c) cardOn = false;
        if (foldOn && foldC != c) foldOn = false;                 // a frame that ended inside a folded section
        y = foldEnd(y);                                           // the section before this one ends here
        int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
        y += 14 * dp;
        q.setStyle(Paint.Style.FILL); q.setColor(Metro.LINE); c.drawRect(m, y, W - m, y + Math.max(1, dp), q);
        q.setColor(acc); c.drawRect(m, y, m + 28 * dp, y + Math.max(2, 1.8f * dp), q);
        float head = y;
        cardOn = true; cardTop = head; cardC = c; cardX0 = Math.max(4 * dp, m - 8 * dp); cardX1 = W - cardX0;   // the deck card this section sits in, outlined at its end
        y += 26 * dp;
        text(c, s, m, y, 10, acc, Paint.Align.LEFT, 0);
        final String key = "fold|" + getContext().getClass().getSimpleName() + "|" + s.split(" \u00b7 ")[0];
        boolean shut = Prefs.of(getContext()).getBoolean(key, false);
        text(c, shut ? "\u25b8" : "\u25be", W - m, y, 12, Metro.DIM, Paint.Align.RIGHT, 0);
        hits.add(new Object[]{new RectF(0, head - 8 * dp, W, y + 14 * dp), new Runnable() { public void run() {
            SharedPreferences sp = Prefs.of(getContext()); sp.edit().putBoolean(key, !sp.getBoolean(key, false)).apply(); invalidate();
        } }});
        float after = y + 25 * dp;
        if (shut) {                                               // the body is still drawn, but clipped away, then its height and taps are dropped at foldEnd
            foldOn = true; foldY0 = y + 16 * dp; foldHit0 = hits.size(); foldC = c;
            c.save(); c.clipRect(0, 0, 0, 0);
        }
        return after;
    }

    private boolean foldOn; private float foldY0; private int foldHit0; private Canvas foldC;

    /** where the page ends once a folded section's body is taken out; call with the last y (and at the end of onDraw) */
    float foldEnd(float y) {
        if (foldOn) {
            foldOn = false;
            foldC.restore();
            while (hits.size() > foldHit0) hits.remove(hits.size() - 1);
            y = foldY0;
        }
        if (cardOn) {
            cardOn = false;
            Paint.Style st = q.getStyle();
            Metro.ncShape(path, cardX0, cardTop, cardX1, y + 8 * dp, 8 * dp, 2 * dp, (cardX1 - cardX0) * 0.3f);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(Metro.LINE);
            cardC.drawPath(path, q);
            q.setStyle(st);
        }
        return y;
    }

    private boolean cardOn; private float cardTop, cardX0, cardX1; private Canvas cardC;

    /** a cut-corner plate: filled in the accent when on (a chosen option), else outlined; glows on touch-down */
    void plateFilled(Canvas c, RectF r, boolean on, String label) {
        int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
        boolean down = pressedRect != null && RectF.intersects(pressedRect, r);
        Metro.ncShape(path, r.left, r.top, r.right, r.bottom, Math.min(r.width(), r.height()) * 0.28f, 2 * dp, r.width() * 0.3f);
        q.setStyle(Paint.Style.FILL); q.setColor(on ? acc : down ? ((acc & 0x00FFFFFF) | 0x33000000) : 0xFF000000); c.drawPath(path, q);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, (down ? 1.6f : 1f) * dp)); q.setColor(on || down ? acc : Metro.LINE); c.drawPath(path, q);
        text(c, label.toUpperCase(Locale.getDefault()), r.centerX(), r.centerY() + 4 * dp, 11, on ? MetroIcons.on(acc) : Metro.TEXT, Paint.Align.CENTER, 0);
    }

    /** a cut-corner plate as an outline: accent when it can be tapped, dim when not; glows on touch-down */
    void plateLine(Canvas c, RectF r, String label, boolean on) {
        int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
        boolean down = pressedRect != null && RectF.intersects(pressedRect, r);
        Metro.ncShape(path, r.left, r.top, r.right, r.bottom, r.height() * 0.3f, 2 * dp, r.width() * 0.3f);
        if (down) { q.setStyle(Paint.Style.FILL); q.setColor((acc & 0x00FFFFFF) | 0x2E000000); c.drawPath(path, q); }
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, (down ? 1.6f : 1f) * dp)); q.setColor(on || down ? acc : Metro.LINE); c.drawPath(path, q);
        text(c, label, r.centerX(), r.centerY() + 4 * dp, 11, on || down ? Metro.TEXT : Metro.DIM, Paint.Align.CENTER, 0);
    }

    /** a tap: the registered area under it runs, with a tick */
    boolean tap(float x, float y) {
        for (Object[] h : hits) if (((RectF) h[0]).contains(x, y)) { MetroFx.haptic(this, MetroFx.TICK); ((Runnable) h[1]).run(); return true; }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            downX = e.getX(); downY = e.getY();
            pressedRect = null;
            for (Object[] h : hits) if (((RectF) h[0]).contains(downX, downY)) { pressedRect = (RectF) h[0]; break; }
            if (pressedRect != null) invalidate();
            return true;
        }
        if (act == MotionEvent.ACTION_CANCEL || (act == MotionEvent.ACTION_MOVE && Math.hypot(e.getX() - downX, e.getY() - downY) >= 12 * dp)) {
            if (pressedRect != null) { pressedRect = null; invalidate(); }
            return true;
        }
        if (act == MotionEvent.ACTION_UP) {
            boolean was = pressedRect != null;
            pressedRect = null;
            if (was) invalidate();
            if (Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * dp) tap(e.getX(), e.getY());
        }
        return true;
    }
}
