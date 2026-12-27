package com.tokyonight.hud.live;

import android.content.ClipData;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * What a row says, taken out of the thread and dropped into another app (Android's drag and drop, as text): a held row pulled
 * sideways on the home, a held message on top, a held find of the thread over an app, "drag out" among a notification's options.
 * On the home a wait over one of the apps at the bottom opens it, and the finger goes on into it (MetroStart.Edge).
 */
final class Takeout {
    private Takeout() { }
    static final long WAIT = 550;                                 // ms over an app at the bottom until it opens

    /** what is dropped: an event with when and where, a message as it was written, anything else as it stands (pure) */
    static String text(boolean event, String title, String time, String place, String said, String sub) {
        if (event) return title + (time.isEmpty() ? "" : ", " + time) + (place == null || place.trim().isEmpty() ? "" : ", " + place.trim().replace('\n', ' '));
        if (said != null && !said.trim().isEmpty()) return said.trim();
        return title.isEmpty() ? sub : title;
    }

    static String of(HomeData.Item e) {
        int i = e.note0 == null ? -1 : Options.index(e.note0); boolean ev = e.kind == HomeData.EVENT;
        String day = ev ? new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.UK).format(new java.util.Date(e.at)) + (e.allDay ? "" : " " + Day.hm(e.at)) : "";
        return text(ev, e.title, day, e.loc, i < 0 ? null : Moments.str(Link.nText, i), e.sub);
    }

    /** the finger that is down on v goes on with the text; false when Android won't have it */
    static boolean start(View v, String text, final int col) {
        if (text == null || text.trim().isEmpty()) return false;
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        final float sd = v.getResources().getDisplayMetrics().scaledDensity; final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG); p.setTypeface(MetroShade.regular); p.setTextSize(17 * sd);
        final String s = String.valueOf(android.text.TextUtils.ellipsize(text.replace('\n', ' '), p, 260 * sd, android.text.TextUtils.TruncateAt.END));
        final int w = Math.round(p.measureText(s) + 24 * sd), h = Math.round(46 * sd);
        View.DragShadowBuilder b = new View.DragShadowBuilder(v) {
            @Override public void onProvideShadowMetrics(Point size, Point touch) { size.set(w, h); touch.set(w / 2, h + Math.round(14 * sd)); }   // above the finger
            // read over any app: a dark halo, no frame
            @Override public void onDrawShadow(Canvas c) {
                p.setShadowLayer(9 * sd, 0, 0, 0xFF000000);
                p.setColor(MetroIcons.bright(col));
                for (int k = 0; k < 3; k++) c.drawText(s, 12 * sd, Metro.mid(p, h / 2f), p);
            }
        };
        try { return v.startDragAndDrop(ClipData.newPlainText("TN-HUD", text), b, null, View.DRAG_FLAG_GLOBAL); }
        catch (RuntimeException e) { Incidents.fail(v.getContext(), "drag out", e); return false; }
    }
}
