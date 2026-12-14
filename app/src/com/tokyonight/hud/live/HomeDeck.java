package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;

import java.util.Locale;

/**
 * Swipeable Live Module Strip on Home (HomeOne, between HomeDial and HomeTimeline).
 * Cycles 5 compact chamfered #000000 cards: MEDIA, TIMERS, RAIL, TASKS, MODE.
 * Respects a 32 dp horizontal screen-edge guard so Android system Back gestures are never touched.
 */
final class HomeDeck extends HomeView {
    static final int CARD_MEDIA = 0, CARD_TIMERS = 1, CARD_RAIL = 2, CARD_TASKS = 3, CARD_MODE = 4, COUNT = 5;

    final MetroStart ms;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    final RectF actRect = new RectF();
    int card;
    float x0, y0;
    boolean swiped;

    HomeDeck(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        dp = ms.l.getResources().getDisplayMetrics().density;
        sd = ms.l.getResources().getDisplayMetrics().scaledDensity;
        tp.setTypeface(MetroShade.mono(ms.l));
        tp.setFontFeatureSettings("tnum");
        card = Prefs.num(Prefs.of(ms.l), "hmDeckIdx", CARD_MEDIA);
        if (card < 0 || card >= COUNT) card = CARD_MEDIA;
        setVisibility(Prefs.bool(Prefs.of(ms.l), "hmDeck", false) ? VISIBLE : GONE);
    }

    @Override void refresh(boolean animate) {
        setVisibility(Prefs.bool(Prefs.of(ms.l), "hmDeck", false) ? VISIBLE : GONE);
        invalidate();
    }

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), getVisibility() == GONE ? 0 : Math.round(42 * dp));
    }

    private String[] cardContent() {
        Context c = ms.l;
        long now = System.currentTimeMillis();
        switch (card) {
            case CARD_MEDIA: {
                boolean has = Link.mTitle != null && !Link.mTitle.isEmpty();
                String art = Link.mArtist == null ? "" : Link.mArtist;
                String title = has ? (Link.mState == 3 ? "\u25b6 " : "\u23f8 ") + Link.mTitle + (art.isEmpty() ? "" : " \u00b7 " + art) : "No active media";
                return new String[]{"MEDIA", title, "OUT"};
            }
            case CARD_TIMERS: {
                if (FocusTimer.running(c)) {
                    long m = Math.max(1, (FocusTimer.until(c) - now + 30000) / 60000);
                    return new String[]{"TIMER", "Focus active \u00b7 " + m + "m left", "STOP"};
                }
                try {
                    for (String[] f : Kitchen.timers(c)) {
                        long s = (Long.parseLong(f[1]) - now + 999) / 1000;
                        if (s > 0) return new String[]{"TIMER", f[0] + " \u00b7 " + String.format(Locale.US, "%02d:%02d", s / 60, s % 60), "+5M"};
                    }
                } catch (Throwable ignored) { }
                return new String[]{"TIMER", "No active timers", "25M"};
            }
            case CARD_RAIL: {
                if (Transit.stop != null && !Transit.deps.isEmpty()) {
                    Transit.Dep d = Transit.deps.get(0);
                    return new String[]{"RAIL", d.line + " " + d.dest + " \u00b7 " + Transit.until(d.at, true), "DB"};
                }
                return new String[]{"RAIL", "Live departures & DB rail", "DB"};
            }
            case CARD_TASKS: {
                java.util.ArrayList<String> todos = Vault.todos(c);
                String t = todos.isEmpty() ? "No open Obsidian tasks" : todos.size() + " open \u00b7 " + todos.get(0);
                return new String[]{"TASKS", t, "OPEN"};
            }
            case CARD_MODE:
            default: {
                String m = ModeEngine.active(c);
                return new String[]{"MODE", m.isEmpty() ? "Normal \u00b7 tap to switch mode" : "Active: " + m, m.isEmpty() ? "SET" : "OFF"};
            }
        }
    }

    private int cardColor() {
        switch (card) {
            case CARD_MEDIA: return HomeData.CYAN;
            case CARD_TIMERS: return HomeData.ORANGE;
            case CARD_RAIL: return HomeData.BLUE;
            case CARD_TASKS: return HomeData.GREEN;
            case CARD_MODE:
            default: {
                String m = ModeEngine.active(ms.l);
                return m.isEmpty() ? HomeData.VIOLET : ModeEngine.colorOf(m);
            }
        }
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), pad = 16 * dp, arm = 7 * dp;
        if (W <= 0 || H <= 0) return;
        int col = cardColor();
        String[] info = cardContent();

        r.set(pad, 2 * dp, W - pad, H - 2 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(r, p);
        // tactical L-shaped corner brackets
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.2f * dp)); p.setColor(HomeTimeline.withA(col, 0xAA));
        c.drawLine(r.left, r.top, r.left + arm, r.top, p); c.drawLine(r.left, r.top, r.left, r.top + arm, p);
        c.drawLine(r.right - arm, r.top, r.right, r.top, p); c.drawLine(r.right, r.top, r.right, r.top + arm, p);
        c.drawLine(r.left, r.bottom - arm, r.left, r.bottom, p); c.drawLine(r.left, r.bottom, r.left + arm, r.bottom, p);
        c.drawLine(r.right - arm, r.bottom, r.right, r.bottom, p); c.drawLine(r.right, r.bottom - arm, r.right, r.bottom, p);

        // breathing left accent rail when live (media playing, active timer, or active mode)
        boolean live = (card == CARD_MEDIA && Link.mState == 3)
                || (card == CARD_TIMERS && FocusTimer.running(ms.l))
                || (card == CARD_MODE && !ModeEngine.active(ms.l).isEmpty());
        int railAlpha = (live && Motion.on(ms.l)) ? Math.round(255 * Motion.breath(1800L)) : 255;
        p.setStyle(Paint.Style.FILL);
        p.setColor((col & 0x00FFFFFF) | (railAlpha << 24));
        c.drawRect(r.left, r.top + 5 * dp, r.left + 2.5f * dp, r.bottom - 5 * dp, p);
        if (live && Motion.on(ms.l)) postInvalidateDelayed(90L);

        // action chip on right
        float aw = 48 * dp, ah = 24 * dp;
        actRect.set(r.right - aw - 8 * dp, H / 2f - ah / 2f, r.right - 8 * dp, H / 2f + ah / 2f);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(col);
        c.drawRect(actRect, p);
        tp.setTextSize(9.5f * sd); tp.setColor(col); tp.setTextAlign(Paint.Align.CENTER);
        c.drawText(info[2], actRect.centerX(), Metro.mid(tp, actRect.centerY()), tp);

        // badge + text
        float tx = r.left + 11 * dp;
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setTextSize(9f * sd); tp.setColor(col);
        c.drawText(info[0], tx, H / 2f - 4 * dp, tp);

        // page dots beside badge
        float dx = tx + tp.measureText(info[0]) + 8 * dp;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < COUNT; i++) {
            p.setColor(i == card ? col : Metro.LINE);
            c.drawCircle(dx + i * 6 * dp, H / 2f - 7 * dp, i == card ? 2f * dp : 1.3f * dp, p);
        }

        // body line
        float maxW = actRect.left - tx - 8 * dp;
        tp.setTextSize(11.5f * sd); tp.setColor(Metro.TEXT);
        c.drawText(Metro.shrink(tp, info[1], Math.max(40 * dp, maxW)), tx, H / 2f + 10 * dp, tp);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int W = getWidth();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (x < 32 * dp || x > W - 32 * dp) return false;   // edge guard for Android Back gesture
                x0 = x; y0 = y; swiped = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!swiped && Math.abs(x - x0) > 28 * dp && Math.abs(x - x0) > Math.abs(y - y0)) {
                    swiped = true;
                    card = (card + (x < x0 ? 1 : COUNT - 1)) % COUNT;
                    Prefs.of(ms.l).edit().putInt("hmDeckIdx", card).apply();
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!swiped && Math.hypot(x - x0, y - y0) < 20 * dp) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (actRect.contains(x, y)) onAction();
                    else onBody();
                }
                return true;
            default:
                return true;
        }
    }

    private void onAction() {
        Context c = ms.l;
        switch (card) {
            case CARD_MEDIA:
                MediaOut.show(c);
                break;
            case CARD_TIMERS:
                if (FocusTimer.running(c)) { FocusTimer.finish(c, false); Metro.toast(c, "Focus stopped"); }
                else {
                    try {
                        java.util.ArrayList<String[]> tm = Kitchen.timers(c);
                        if (!tm.isEmpty() && tm.get(0).length >= 3) { Kitchen.extend(c, Integer.parseInt(tm.get(0)[2]), 5); Metro.toast(c, "+5m added"); invalidate(); return; }
                    } catch (Throwable ignored) { }
                    FocusTimer.start(c, 25); Metro.toast(c, "Focus 25m started");
                }
                invalidate();
                break;
            case CARD_RAIL:
                Metro.toast(c, "Fetching live DB departures\u2026");
                new Thread(new Runnable() { public void run() {
                    final String out = DbRail.departures("");
                    ms.l.runOnUiThread(new Runnable() { public void run() {
                        new Glass(ms.l, true, null).message("DB Live Rail", out, new String[]{"Close"}, null).show();
                    } });
                } }, "deck-db").start();
                break;
            case CARD_TASKS:
                ObsidianSheet.show(c, "Todos.md");
                break;
            case CARD_MODE:
                String cur = ModeEngine.active(c);
                if (!cur.isEmpty()) { Metro.toast(c, ModeEngine.clear(c)); invalidate(); }
                else ModeEngine.showSheet(c);
                break;
        }
    }

    private void onBody() {
        Context c = ms.l;
        switch (card) {
            case CARD_MEDIA:
                if (Link.mTitle != null && !Link.mTitle.isEmpty()) Link.send(c, "media_toggle", null, 0);
                else MediaOut.show(c);
                break;
            case CARD_TIMERS:
                onAction();
                break;
            case CARD_RAIL:
                onAction();
                break;
            case CARD_TASKS:
                ObsidianSheet.show(c, "Todos.md");
                break;
            case CARD_MODE:
                ModeEngine.showSheet(c);
                break;
        }
    }
}
