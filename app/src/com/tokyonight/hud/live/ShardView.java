package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.Locale;

/**
 * A data shard: one notification as a chamfered black card with an accent edge and typewriter text. Start shows it
 * at its top; the TN-HUD pull-down service shows it over any app in place of the system pop-up. Tap opens it, swipe
 * up collects it (it stays in the shade and the feed), swipe sideways clears it; messages get quick-reply chips.
 * Leaves by itself after 6 s (10 s with chips). Where it lives is the host's business.
 */
final class ShardView extends View {
    interface Host {
        void open(ShardView s);
        void clear(ShardView s);
        void reply(ShardView s, String text);
        void gone(ShardView s);
    }

    final String key, app, title, body; final long at; final boolean reply;
    final Host host;
    final float dp, sd;
    int col = Metro.ACCENT;
    final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path pth = new Path();
    String[] chips = new String[0];
    RectF[] chipR = new RectF[0];
    long shownAt, sentAt;
    float x0, y0; boolean moved, gone;
    final Runnable auto = new Runnable() { public void run() { leave(0, -1); } };

    ShardView(Context c, Host host, String key, String app, String title, String body, long at, boolean reply) {
        super(c);
        this.host = host; this.key = key; this.app = app == null ? "" : app; this.title = title == null ? "" : title;
        this.body = body == null ? "" : body; this.at = at;
        String[] ch = reply ? Moments.replies(c, c.getSharedPreferences("hud", Context.MODE_PRIVATE), Moments.indexOf(key), key) : new String[0];
        chips = ch; this.reply = ch.length > 0;                   // Android's suggested replies only; no chips row without them
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
        setContentDescription("New notification from " + this.app + ": " + this.title + ". " + this.body);
    }

    /** the app's own icon colour for its shard (the same colour as its tile and lock-screen card); too dark: the accent */
    static int appColour(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return Metro.ACCENT;
        try { int k = MetroIcons.colour(c, pkg); return MetroIcons.lum(k) < 0.22f ? Metro.ACCENT : k; } catch (Throwable t) { return Metro.ACCENT; }
    }

    /** height the host should give it */
    int heightPx() { return Math.round((reply ? 134 : 100) * dp); }

    long life() { return reply ? 10000 : 6000; }

    void drop() {
        shownAt = SystemClock.uptimeMillis();
        setTranslationY(-130 * dp); setAlpha(0f);
        animate().translationY(0).alpha(1f).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        postDelayed(auto, life());
    }

    /** fly off: dx sideways (-1, 1) or dy up (-1) */
    void leave(int dx, int dy) {
        if (gone) return;
        gone = true;
        removeCallbacks(auto);
        animate().translationX(dx * getWidth()).translationY(dy < 0 ? -getHeight() * 1.3f : getTranslationY()).scaleX(dy < 0 ? 0.7f : 1f).alpha(0f)
                .setDuration(200).withEndAction(new Runnable() { public void run() { host.gone(ShardView.this); } }).start();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cut = 16 * dp, nt = 6 * dp;
        pth.reset();
        pth.moveTo(0, 0); pth.lineTo(w - cut, 0); pth.lineTo(w, cut); pth.lineTo(w, h);
        pth.lineTo(44 * dp, h); pth.lineTo(38 * dp, h - nt); pth.lineTo(0, h - nt); pth.close();
        q.setStyle(Paint.Style.FILL); q.setColor(0xF2000000); c.drawPath(pth, q);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(col);
        q.setShadowLayer(8 * dp, 0, 0, (0x88 << 24) | (col & 0xFFFFFF)); c.drawPath(pth, q); q.clearShadowLayer();
        q.setStyle(Paint.Style.FILL);
        c.drawRect(0, 12 * dp, 3 * dp, h - 18 * dp, q);              // edge strip
        float x = 16 * dp, tw = w - 32 * dp;
        q.setTypeface(MetroShade.semi); q.setTextSize(11 * sd); q.setColor(col);
        c.drawText(clip("breach".equals(key) ? app : app.toUpperCase(Locale.getDefault()), tw * 0.6f), x, 20 * dp, q);
        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(9 * sd); q.setColor(Metro.DIM); q.setTextAlign(Paint.Align.RIGHT);
        c.drawText(String.format(Locale.US, "0x%04X", key.hashCode() & 0xFFFF) + " · " + new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(at)), w - cut - 4 * dp, 20 * dp, q);
        q.setTextAlign(Paint.Align.LEFT);
        q.setTypeface(MetroShade.semi); q.setTextSize(16 * sd); q.setColor(Metro.TEXT);
        c.drawText(clip(title, tw), x, 42 * dp, q);
        long age = SystemClock.uptimeMillis() - shownAt;             // typewriter: 22 ms a character
        int n = (int) Math.min(body.length(), Math.max(0, (age - 200) / 22));
        q.setTypeface(MetroShade.regular); q.setTextSize(14 * sd); q.setColor(Metro.SUB);
        String typed = body.substring(0, n).replace('\n', ' ');
        float y = 62 * dp;
        for (int lines = 0; typed.length() > 0 && lines < 2; lines++) {
            int k = q.breakText(typed, true, tw, null);
            if (lines == 1 && k < typed.length()) { c.drawText(clip(typed, tw), x, y, q); break; }
            int cutAt = k < typed.length() && typed.lastIndexOf(' ', k) > 0 ? typed.lastIndexOf(' ', k) : k;
            c.drawText(typed.substring(0, cutAt), x, y, q);
            typed = typed.substring(Math.min(typed.length(), cutAt)).trim();
            y += 17 * sd;
        }
        if (n < body.length()) { q.setColor(col); c.drawRect(x + tw - 6 * dp, 54 * dp, x + tw, 64 * dp, q); postInvalidateOnAnimation(); }
        if (reply) chipsRow(c, x, h - 40 * dp, tw);
        q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(8.5f * sd); q.setColor(Metro.LINE); q.setTextAlign(Paint.Align.RIGHT);
        c.drawText(reply ? "↑ collect · ↔ clear" : "tap open · ↑ collect · ↔ clear", w - 10 * dp, h - 10 * dp, q);
        q.setTextAlign(Paint.Align.LEFT);
    }

    void chipsRow(Canvas c, float x, float top, float tw) {
        if (sentAt > 0) {
            q.setTypeface(MetroShade.semi); q.setTextSize(13 * sd); q.setColor(col);
            c.drawText("↩ SENT", x, top + 15 * dp, q);
            return;
        }
        q.setTypeface(MetroShade.regular); q.setTextSize(13 * sd);
        float cx = x;
        RectF[] R = new RectF[chips.length];
        int shown = 0;
        for (int i = 0; i < chips.length; i++) {
            float cw = q.measureText(chips[i]) + 18 * dp;
            if (cx + cw > x + tw) break;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(col);
            c.drawRect(cx, top, cx + cw, top + 22 * dp, q);
            q.setStyle(Paint.Style.FILL); q.setColor(Metro.TEXT);
            c.drawText(chips[i], cx + 9 * dp, top + 15.5f * dp, q);
            R[i] = new RectF(cx, top - 6 * dp, cx + cw, top + 28 * dp);
            cx += cw + 8 * dp; shown++;
        }
        chipR = java.util.Arrays.copyOf(R, shown);
    }

    String clip(String s, float w) {
        if (q.measureText(s) <= w) return s;
        int k = q.breakText(s, true, w - q.measureText("…"), null);
        return s.substring(0, Math.max(0, k)) + "…";
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); moved = false; removeCallbacks(auto); return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) moved = true;
                if (moved) { setTranslationX(Math.abs(dx) > Math.abs(dy) ? dx : 0); setTranslationY(Math.min(0, dy)); }
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved) {
                    for (int i = 0; i < chipR.length; i++) if (chipR[i] != null && chipR[i].contains(e.getX(), e.getY())) {
                        host.reply(this, chips[i]); sentAt = SystemClock.uptimeMillis(); invalidate();
                        postDelayed(auto, 1200);
                        return true;
                    }
                    host.open(this); leave(0, -1);
                } else if (Math.abs(dx) > getWidth() * 0.3f && Math.abs(dx) > Math.abs(dy)) { MetroFx.both(this, MetroFx.TICK); host.clear(this); leave(dx > 0 ? 1 : -1, 0); }
                else if (dy < -28 * dp) { MetroFx.both(this, MetroFx.TICK); leave(0, -1); }
                else { animate().translationX(0).translationY(0).setDuration(160).start(); postDelayed(auto, 4000); }
                return true;
            case MotionEvent.ACTION_CANCEL:
                animate().translationX(0).translationY(0).setDuration(160).start(); postDelayed(auto, 4000);
                return true;
        }
        return true;
    }
}
