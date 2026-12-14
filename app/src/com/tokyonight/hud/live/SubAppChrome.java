package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shared edge-to-edge WindowInsets, unified notched accent header, tactical corner brackets,
 * and segmented LED progress bar helpers for TN-HUD sub-apps.
 */
final class SubAppChrome {
    private SubAppChrome() { }

    static void pad(final View v, final int leftDp, final int topDp, final int rightDp, final int bottomDp) {
        if (v == null) return;
        final float dp = v.getResources().getDisplayMetrics().density;
        final int l0 = Math.round(leftDp * dp), t0 = Math.round(topDp * dp), r0 = Math.round(rightDp * dp), b0 = Math.round(bottomDp * dp);
        v.setPadding(l0, t0 + Math.round(28 * dp), r0, b0 + Math.round(16 * dp));
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                int top = 0, bot = 0, left = 0, right = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets sys = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    top = sys.top; bot = sys.bottom; left = sys.left; right = sys.right;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bot = insets.getSystemWindowInsetBottom();
                    left = insets.getSystemWindowInsetLeft();
                    right = insets.getSystemWindowInsetRight();
                }
                view.setPadding(l0 + left, t0 + top, r0 + right, b0 + bot);
                return insets;
            }
        });
        v.requestApplyInsets();
    }

    /** unified sub-app header: tappable ‹ back arrow, tracked uppercase mono title, optional right action, and notched accent hairline */
    static LinearLayout header(final Activity a, String title, final int accentCol, View rightAction) {
        final float dp = a.getResources().getDisplayMetrics().density;
        MetroShade.fonts(a);
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = new TextView(a);
        back.setText("\u2039");
        back.setTextColor(accentCol);
        back.setTypeface(MetroShade.mono(a));
        back.setTextSize(18);
        back.setPadding(0, 0, Math.round(10 * dp), 0);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); a.finish(); } });
        row.addView(back);

        TextView ttl = new TextView(a);
        ttl.setText(title);
        ttl.setTextColor(accentCol);
        ttl.setTypeface(MetroShade.mono(a));
        ttl.setTextSize(11);
        ttl.setLetterSpacing(0.14f);
        row.addView(ttl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (rightAction != null) row.addView(rightAction);
        wrap.addView(row);

        // notched accent hairline: 36 dp accent notch on the left + 1 dp Metro.LINE sweep
        View rule = new View(a) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float w = getWidth(), h = getHeight();
                p.setColor(Metro.LINE);
                c.drawRect(0, h - Math.max(1f, dp), w, h, p);
                p.setColor(accentCol);
                c.drawRect(0, h - Math.max(2f, 2f * dp), Math.min(w, 36 * dp), h, p);
            }
        };
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(6 * dp));
        rlp.topMargin = Math.round(4 * dp);
        rlp.bottomMargin = Math.round(4 * dp);
        wrap.addView(rule, rlp);
        return wrap;
    }

    /** crisp tactical L-shaped corner brackets on pure #000000 */
    static Drawable brackets(final int col, final float armPx, final float strokePx) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                float l = b.left + strokePx / 2f, t = b.top + strokePx / 2f;
                float r = b.right - strokePx / 2f, bt = b.bottom - strokePx / 2f;
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);
                c.drawRect(b, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(strokePx); p.setColor(col);
                // top-left
                c.drawLine(l, t, l + armPx, t, p); c.drawLine(l, t, l, t + armPx, p);
                // top-right
                c.drawLine(r - armPx, t, r, t, p); c.drawLine(r, t, r, t + armPx, p);
                // bottom-left
                c.drawLine(l, bt - armPx, l, bt, p); c.drawLine(l, bt, l + armPx, bt, p);
                // bottom-right
                c.drawLine(r - armPx, bt, r, bt, p); c.drawLine(r, bt - armPx, r, bt, p);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(ColorFilter f) { }
            @Override public int getOpacity() { return PixelFormat.OPAQUE; }
        };
    }

    /** segmented LED-style notched horizontal progress bar on pure #000000 */
    static final class SegBar extends View {
        final float dp;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int segments;
        float frac;
        int col;

        SegBar(Context c, int segments, int col) {
            super(c);
            this.dp = c.getResources().getDisplayMetrics().density;
            this.segments = Math.max(4, segments);
            this.col = col;
        }

        void set(float frac, int col) {
            this.frac = Math.max(0f, Math.min(1f, frac));
            this.col = col;
            invalidate();
        }

        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(9 * dp));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), gap = 2 * dp;
            if (w <= 0 || h <= 0) return;
            float segW = (w - gap * (segments - 1)) / segments;
            int lit = Math.round(frac * segments);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < segments; i++) {
                float x0 = i * (segW + gap);
                p.setColor(i < lit ? col : Metro.RULE);
                c.drawRect(x0, 0, x0 + segW, h, p);
            }
        }
    }

    /** vertical 14-segment LED brightness rail inside a pure-#000000 chamfered frame */
    static final class VertLedBar extends View {
        final float dp;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path path = new android.graphics.Path();
        final android.graphics.RectF r = new android.graphics.RectF();
        float value = 0.5f;
        Metro.BarListener l;

        VertLedBar(Context c) {
            super(c);
            dp = c.getResources().getDisplayMetrics().density;
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), k = 6 * dp;
            if (W <= 0 || H <= 0) return;
            r.set(dp, dp, W - dp, H - dp);
            path.reset();
            path.moveTo(r.left, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k);
            path.lineTo(r.right, r.bottom); path.lineTo(r.left + k, r.bottom); path.lineTo(r.left, r.bottom - k); path.close();
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.LINE); c.drawPath(path, p);

            int segs = 14;
            float padX = 8 * dp, padY = 8 * dp, gap = 2.2f * dp;
            float innerH = H - padY * 2;
            float segH = Math.max(2f, (innerH - gap * (segs - 1)) / segs);
            int lit = Math.round(Math.max(0f, Math.min(1f, value)) * segs);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < segs; i++) {
                float by = H - padY - i * (segH + gap);
                p.setColor(i < lit ? HomeData.CYAN : Metro.RULE);
                c.drawRect(padX, by - segH, W - padX, by, p);
            }
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            int act = e.getActionMasked();
            if (act == android.view.MotionEvent.ACTION_DOWN || act == android.view.MotionEvent.ACTION_MOVE || act == android.view.MotionEvent.ACTION_UP) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                float padY = 8 * dp;
                float f = 1f - (e.getY() - padY) / Math.max(1f, getHeight() - padY * 2);
                value = Math.max(0f, Math.min(1f, f));
                invalidate();
                if (l != null) l.onBar(value, act == android.view.MotionEvent.ACTION_UP);
                return true;
            }
            return super.onTouchEvent(e);
        }
    }
}
