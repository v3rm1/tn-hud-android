package com.tokyonight.hud.live;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Every pop-up and long-press menu in TN-HUD, in one look (the settings' look): a black panel near the bottom of the
 * screen (in thumb reach) with a hairline edge, the top-right corner cut and an accent tick; a mono breadcrumb
 * ("TN-HUD // MENU"), an upper-case JetBrains Mono title, an accent rule with a notch; numbered rows with hairlines; mono
 * upper-case buttons on cut-corner plates, the primary one filled with the accent.
 *
 * On Android 12+ with cross-window blur enabled what is behind is blurred a little; the panel itself stays near-opaque
 * so text is readable. The blur needs Android 12 (API 31).
 */
final class Glass {
    interface Pick { void on(int which); }
    interface Multi { void on(boolean[] checked); }

    final Context c;
    final boolean dark = true;
    final Typeface tf, mono, title;
    final float dp;
    final boolean blur;
    int fg, dim, accent, rim, press, rule, fill, onAccent, ok;

    Glass(Context c, boolean dark, Typeface tf) { this(c, dark, tf, true); }

    /** dark and tf are kept for callers: TN-HUD is black everywhere, in JetBrains Mono */
    Glass(Context c, boolean dark, Typeface tf, boolean metro) {
        MetroShade.fonts(c);
        this.c = c;
        this.tf = MetroShade.regular; this.mono = MetroShade.mono(c); this.title = MetroShade.semi;
        dp = c.getResources().getDisplayMetrics().density;
        blur = blurAvailable(c);
        accent = Metro.ACCENT; fg = Metro.TEXT; dim = Metro.SUB; rule = Metro.LINE; rim = Metro.LINE; onAccent = 0xFF000000;
        press = (Metro.ACCENT & 0x00FFFFFF) | 0x24000000; ok = 0xFF9ECE6A;
        fill = 0xFA000000;
    }

    int px(float v) { return Math.round(v * dp); }

    static boolean blurAvailable(Context c) {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            return ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).isCrossWindowBlurEnabled();
        } catch (Throwable e) { return false; }
    }

    TextView text(CharSequence s, float sp, int col) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextColor(col);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    TextView monoText(CharSequence s, float sp, int col) {
        TextView t = text(s, sp, col);
        t.setTypeface(mono);
        t.setLetterSpacing(0.1f);
        return t;
    }

    /** square press highlight (radius kept for callers, ignored) */
    StateListDrawable pressBg(float radius) {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(press));
        sl.addState(new int[0], new ColorDrawable(0));
        return sl;
    }

    /** selected row: faint accent fill with a 2 dp accent bar on the left */
    Drawable selBg() {
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new Drawable[]{
                new ColorDrawable(press), new ColorDrawable(accent)});
        ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        ld.setLayerWidth(1, px(2));
        return ld;
    }

    /** a plate with its top-right corner cut: fill (0 for none), edge (0 for none), cut in px; tick: an accent bar on the left edge */
    static final class Cut extends Drawable {
        final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path p = new Path();
        final int fillC, edge, tickC; final float cut, sw, tickY, tickH;
        Cut(int fillC, int edge, float cut, float sw, int tickC, float tickY, float tickH) {
            this.fillC = fillC; this.edge = edge; this.cut = cut; this.sw = sw; this.tickC = tickC; this.tickY = tickY; this.tickH = tickH;
        }
        @Override public void draw(Canvas cv) {
            android.graphics.Rect r = getBounds();
            float h = sw / 2, l = r.left + h, t = r.top + h, rr = r.right - h, b = r.bottom - h;
            p.reset();
            p.moveTo(l, t); p.lineTo(rr - cut, t); p.lineTo(rr, t + cut); p.lineTo(rr, b); p.lineTo(l, b); p.close();
            if (fillC != 0) { q.setStyle(Paint.Style.FILL); q.setColor(fillC); cv.drawPath(p, q); }
            if (edge != 0) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(sw); q.setColor(edge); cv.drawPath(p, q); }
            if (tickC != 0) {
                q.setStyle(Paint.Style.FILL); q.setColor(tickC);
                cv.drawRect(r.left, r.top + tickY, r.left + 2.5f * sw, r.top + tickY + tickH, q);
                float arm = Math.min(cut * 0.65f, 14f);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1.5f, sw * 1.4f)); q.setColor(tickC);
                cv.drawLine(l, b - arm, l, b, q); cv.drawLine(l, b, l + arm, b, q);
                cv.drawLine(rr - arm, b, rr, b, q); cv.drawLine(rr, b - arm, rr, b, q);
            }
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    Cut plate(int fillC, int edge, float cutDp) { return new Cut(fillC, edge, px(cutDp), Math.max(1, px(1)), 0, 0, 0); }

    /** the title's rule: accent for a third, a notch down, then a hairline */
    Drawable rule() {
        return new Drawable() {
            final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas cv) {
                android.graphics.Rect r = getBounds();
                float w = r.width() / 3f, y0 = r.top + 2 * dp, y1 = r.bottom - 2 * dp;
                q.setStrokeWidth(2 * dp); q.setColor(accent);
                cv.drawLine(r.left, y0, r.left + w, y0, q);
                cv.drawLine(r.left + w, y0, r.left + w + 4 * dp, y1, q);
                q.setStrokeWidth(Math.max(1, dp)); q.setColor(rule);
                cv.drawLine(r.left + w + 4 * dp, y1, r.right, y1, q);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** a button: mono upper case on a cut-corner plate; primary = accent fill */
    TextView button(String label, boolean primary) {
        TextView b = monoText(label.toUpperCase(java.util.Locale.getDefault()), 12, primary ? onAccent : fg);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(44));
        b.setPadding(px(16), px(8), px(18), px(8));
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, plate(primary ? (accent & 0x00FFFFFF) | 0xB3000000 : press, accent, 8));
        sl.addState(new int[0], plate(primary ? accent : 0, primary ? 0 : rule, 8));
        b.setBackground(sl);
        return b;
    }

    /** breadcrumb, title (may be null), a scrolling body, and buttons; button i calls onBtn.on(i) and closes */
    Dialog sheet(String head, View body, final String[] buttons, final Pick onBtn) { return sheet(head, null, body, buttons, onBtn); }

    Dialog sheet(String head, String crumb, View body, final String[] buttons, final Pick onBtn) {
        final Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(true);

        final int cap = Math.round(c.getResources().getDisplayMetrics().heightPixels * 0.72f);
        LinearLayout box = new LinearLayout(c) {
            // never taller than cap: the weighted scroll view in the middle shrinks and scrolls instead
            @Override protected void onMeasure(int w, int h) {
                if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED || MeasureSpec.getSize(h) > cap)
                    h = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
                super.onMeasure(w, h);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(14), 0, px(buttons == null || buttons.length == 0 ? 10 : 0));

        LinearLayout hd = new LinearLayout(c);                    // breadcrumb and ESC, the title, the rule
        hd.setOrientation(LinearLayout.VERTICAL);
        hd.setPadding(px(18), 0, px(10), px(6));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        String cr = crumb != null ? crumb : buttons != null && buttons.length > 0 ? "CONFIRM" : "MENU";
        top.addView(monoText("TN-HUD // " + cr.toUpperCase(java.util.Locale.getDefault()), 10, accent), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView x = monoText("ESC ✕", 10, dim);
        x.setGravity(Gravity.CENTER);
        x.setPadding(px(10), 0, px(8), 0);
        x.setContentDescription("Close");
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); } });
        top.addView(x, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(32)));
        hd.addView(top);
        if (head != null) {
            TextView h = text(head.toUpperCase(java.util.Locale.getDefault()), 22, fg);
            h.setTypeface(title);
            h.setLetterSpacing(0.04f);
            h.setIncludeFontPadding(false);
            h.setMaxLines(2); h.setEllipsize(android.text.TextUtils.TruncateAt.END);
            h.setPadding(0, px(2), px(8), px(8));
            hd.addView(h);
        }
        View rl = new View(c);
        rl.setBackground(rule());
        hd.addView(rl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(8)));
        box.addView(hd);

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.addView(body);
        // weight + wrap: the list takes its natural height but shrinks (and scrolls) when the dialog hits the screen cap
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (buttons != null && buttons.length > 0) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            row.setPadding(px(14), px(10), px(14), px(14));
            for (int i = 0; i < buttons.length; i++) {
                final int w = i;
                TextView b = button(buttons[i], i == buttons.length - 1);
                b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    d.dismiss();
                    if (onBtn != null) onBtn.on(w);
                } });
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bl.leftMargin = px(8);
                row.addView(b, bl);
            }
            box.addView(row);
        }

        d.setContentView(box);
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {   // crisp 140 ms slide-up + fade-in
            public void onViewAttachedToWindow(View v) {
                if (Motion.on(c)) {
                    v.setTranslationY(20 * dp); v.setAlpha(0f);
                    v.animate().translationY(0f).alpha(1f).setDuration(140).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                }
                Motion.frameIn(v, 40);
            }
            public void onViewDetachedFromWindow(View v) { }
        });
        Window win = d.getWindow();
        if (win != null) {
            Context base = c;
            while (base instanceof android.content.ContextWrapper && !(base instanceof android.app.Activity) && !(base instanceof android.accessibilityservice.AccessibilityService)) {
                base = ((android.content.ContextWrapper) base).getBaseContext();
            }
            if (base instanceof android.accessibilityservice.AccessibilityService) {
                win.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY);
            } else if (!(base instanceof android.app.Activity)) {
                win.setType(Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE);
            }
            win.setBackgroundDrawable(new Cut(fill, rim, px(18), Math.max(1, px(1)), accent, px(16), px(22)));
            DisplayMetrics m = c.getResources().getDisplayMetrics();
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.width = Math.min(m.widthPixels - px(24), px(440));
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;   // in thumb reach
            lp.y = px(28);
            lp.dimAmount = blur ? 0.35f : 0.55f;
            win.setAttributes(lp);
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if (blur) {
                try {
                    win.addFlags(0x4 /* FLAG_BLUR_BEHIND */);
                    WindowManager.LayoutParams a = win.getAttributes();
                    a.setBlurBehindRadius(px(8));
                    win.setAttributes(a);
                } catch (Throwable ignored) { }
            }
        }
        return d;
    }

    /** a numbered row: mono index, the label, a mark on the right; hairline under it */
    LinearLayout row(int i, String label, String mark, boolean on) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(48));
        r.setPadding(px(18), px(4), px(16), px(4));
        TextView ix = monoText(String.format(java.util.Locale.US, "%02d", i + 1), 11, on ? accent : dim);
        r.addView(ix, new LinearLayout.LayoutParams(px(34), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView t = text(label, 17, on ? accent : fg);
        t.setPadding(0, px(8), 0, px(8));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (mark != null) { TextView mk = monoText(mark, 12, on ? accent : dim); mk.setPadding(px(8), 0, 0, 0); r.addView(mk); }
        r.setBackground(new android.graphics.drawable.LayerDrawable(new Drawable[]{on ? selBg() : pressBg(0), hairline()}));
        r.setContentDescription(label);
        return r;
    }

    Drawable hairline() {
        return new Drawable() {
            final Paint q = new Paint();
            @Override public void draw(Canvas cv) { android.graphics.Rect r = getBounds(); q.setColor(rule); cv.drawRect(r.left + px(18), r.bottom - Math.max(1, px(1)), r.right - px(16), r.bottom, q); }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    /** a tappable list; checked (or -1) is marked in the accent colour; a pick closes the dialog */
    Dialog list(String head, String[] items, int checked, final Pick pick) { return list(head, null, items, checked, pick); }

    /** the same with a breadcrumb of its own ("APP · 42 RUNS") instead of MENU / SELECT */
    Dialog list(String head, String crumb, String[] items, int checked, final Pick pick) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] ref = new Dialog[1];
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            boolean on = i == checked;
            LinearLayout r = row(i, items[i], checked >= 0 ? (on ? "■" : "□") : "›", on);
            r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (ref[0] != null) ref[0].dismiss();
                if (pick != null) pick.on(w);
            } });
            col.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        ref[0] = sheet(head, crumb != null ? crumb : checked >= 0 ? "SELECT" : "MENU", col, null, null);
        return ref[0];
    }

    /** a list of switches, saved with the last button ({cancel, save}) */
    Dialog multi(String head, String[] items, final boolean[] on, String[] buttons, final Multi done) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            final int w = i;
            final LinearLayout[] r = new LinearLayout[1];
            final String label = items[i];
            r[0] = row(i, label, on[i] ? "[■]" : "[ ]", on[i]);
            r[0].setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                on[w] = !on[w];
                LinearLayout nr = row(w, label, on[w] ? "[■]" : "[ ]", on[w]);
                r[0].setBackground(nr.getBackground());
                for (int k = 0; k < r[0].getChildCount() && k < nr.getChildCount(); k++) {
                    TextView a = (TextView) r[0].getChildAt(k), b = (TextView) nr.getChildAt(k);
                    a.setText(b.getText()); a.setTextColor(b.getCurrentTextColor());
                }
            } });
            col.addView(r[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final String[] bt = buttons;
        return sheet(head, "SELECT", col, bt, new Pick() { public void on(int w) { if (w == bt.length - 1 && done != null) done.on(on); } });
    }

    /** a message with buttons */
    Dialog message(String head, String msg, String[] buttons, Pick onBtn) {
        TextView t = text(msg, 16, fg);
        t.setLineSpacing(0, 1.12f);
        t.setPadding(px(18), px(10), px(18), px(8));
        return sheet(head, t, buttons, onBtn);
    }

    /** an input field: mono on a pure-#000000 cut-corner plate with a focus-reactive accent edge */
    android.widget.EditText field(String s) {
        android.widget.EditText e = new android.widget.EditText(c);
        e.setText(s); e.setTextColor(fg); e.setHintTextColor(dim);
        e.setTypeface(mono);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, plate(0xFF000000, accent, 10));
        bg.addState(new int[]{}, plate(0xFF000000, rim, 10));
        e.setBackground(bg);
        e.setPadding(px(14), px(12), px(14), px(12));
        return e;
    }

    /** wraps a view with the panel's side margins (for sheet bodies) */
    View padded(View v) {
        LinearLayout f = new LinearLayout(c);
        f.setPadding(px(18), px(8), px(18), px(8));
        f.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return f;
    }

    /** tactile pure-#000000 chamfered plate with crisp accent wash on press */
    static Drawable tactileCut(int strokeCol, int cutPx, int strokePx) {
        StateListDrawable s = new StateListDrawable();
        int pressFill = (strokeCol & 0x00FFFFFF) | 0x26000000;
        s.addState(new int[]{android.R.attr.state_pressed}, new Cut(pressFill, strokeCol, cutPx, strokePx, 0, 0, 0));
        s.addState(new int[]{}, new Cut(0xFF000000, strokeCol, cutPx, strokePx, 0, 0, 0));
        return s;
    }
}
