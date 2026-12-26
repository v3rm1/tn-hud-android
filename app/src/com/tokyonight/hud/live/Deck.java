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
    static final float T_LABEL = 13f, T_BODY = 14f, T_LEAD = 16f, T_TITLE = 22f;
    /** the smallest a thing to tap may be, in dp */
    static final int TARGET_DP = 44;

    static int px(Context c, float dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }

    static TextView tv(Context c, String s, float sp, int col) {
        TextView t = new TextView(c);
        t.setText(Calm.say(s)); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(MetroShade.mono(c));
        return t;
    }

    /** a word to tap, a thin line under it, 44 dp tall */
    static TextView chip(Context c, String label, int col, final Runnable tap) {
        TextView t = tv(c, label, T_LABEL, col);
        t.setPadding(0, px(c, 6), px(c, 4), px(c, 6));
        t.setMinHeight(px(c, TARGET_DP)); t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), px(c, Glass.CUT), Math.max(1, px(c, 1))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = px(c, 18);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    /** the section heading every screen uses: a quiet line of its own, room above it */
    static TextView head(Context c, String s) { TextView t = tv(c, s, T_LABEL, SubAppChrome.nightTint(c, Metro.ACCENT)); t.setPadding(0, px(c, 24), 0, px(c, 6)); return t; }

    /** a part of a page: a line under it in edge */
    static LinearLayout card(Context c, int edge) {
        LinearLayout k = new LinearLayout(c);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setBackground(new Glass.Cut(0xFF000000, edge, px(c, 7), Math.max(1, px(c, 1)), 0, 0, 0));
        k.setPadding(0, px(c, 12), 0, px(c, 14));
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
