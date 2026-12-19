package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The deck's shared pieces for screens built from views, in one place: the type scale (10, 12, 14, 18 sp), the minimum touch
 * target, the chip, the card, and where "back" goes from a screen that opened on its own. A change to the look lands here.
 */
final class Deck {
    private Deck() { }

    /** the type scale in sp: label, body, lead, title */
    static final float T_LABEL = 10f, T_BODY = 12f, T_LEAD = 14f, T_TITLE = 18f;
    /** the smallest a thing to tap may be, in dp */
    static final int TARGET_DP = 44;

    static int px(Context c, float dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }

    static TextView tv(Context c, String s, float sp, int col) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(MetroShade.mono(c));
        return t;
    }

    /** the cut-corner chip: mono label on a tinted tactile plate, 44 dp tall to tap */
    static TextView chip(Context c, String label, int col, final Runnable tap) {
        TextView t = tv(c, label, T_LABEL, col);
        t.setPadding(px(c, 10), px(c, 6), px(c, 10), px(c, 6));
        t.setMinHeight(px(c, TARGET_DP)); t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), px(c, Glass.CUT), Math.max(1, px(c, 1))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = px(c, 6);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    /** the section heading every screen uses: a hairline with a 28 dp accent notch above, the title in 10 sp mono accent, a chevron at the right
     *  when the section folds (SubAppChrome.foldHead sets it) */
    static final class Head extends TextView {
        String chev = "";
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Head(Context c, String s) {
            super(c);
            setText(s); setTextColor(SubAppChrome.nightTint(c, Metro.ACCENT)); setTypeface(MetroShade.mono(c)); setTextSize(T_LABEL); setLetterSpacing(0.12f);
            setPadding(0, px(c, 22), px(c, 28), px(c, 8));
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float dp = getResources().getDisplayMetrics().density, w = getWidth(), y = 10 * dp;
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(Metro.LINE); c.drawRect(0, y, w, y + Math.max(1f, dp), p);
            p.setColor(SubAppChrome.nightTint(getContext(), Metro.ACCENT)); c.drawRect(0, y, 28 * dp, y + Math.max(2f, 1.8f * dp), p);
            super.onDraw(c);
            if (!chev.isEmpty()) {
                p.setTypeface(getTypeface()); p.setTextSize(12 * dp); p.setColor(Metro.DIM); p.setTextAlign(android.graphics.Paint.Align.RIGHT);
                c.drawText(chev, w, getBaseline(), p);
            }
        }
    }

    static TextView head(Context c, String s) { return new Head(c, s); }

    /** the card: black, a 1 dp cut-corner outline in edge, 12 by 10 dp inside */
    static LinearLayout card(Context c, int edge) {
        LinearLayout k = new LinearLayout(c);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setBackground(new Glass.Cut(0xFF000000, edge, px(c, 7), Math.max(1, px(c, 1)), 0, 0, 0));
        k.setPadding(px(c, 12), px(c, 10), px(c, 12), px(c, 10));
        return k;
    }

    // ---- back: one table of where a screen that opened on its own (its own task) goes back to

    /** the screen back goes to from a, or null to leave to wherever the task came from */
    static Intent parentOf(Activity a) {
        if (a instanceof DossierAct) return new Intent(a, DialerAct.class).putExtra("tab", "contacts");
        if (a instanceof ExifFrameAct || a instanceof MeterAct || a instanceof AlignAct || a instanceof PostcardAct) return new Intent(a, FujiAct.class);
        return null;
    }

    /** back from a screen: to its parent when it is the root of its own task, else the usual back */
    static boolean back(Activity a) {
        Intent p = a.isTaskRoot() ? parentOf(a) : null;
        if (p == null) return false;
        try { a.startActivity(p); } catch (Throwable ignored) { return false; }
        a.finish();
        return true;
    }
}
