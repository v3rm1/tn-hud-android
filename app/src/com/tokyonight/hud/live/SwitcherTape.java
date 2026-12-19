package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Avionics Heading-Tape Carousel mode for Switcher (pref "swTape", default true):
 * matches DrawerTapeView's curved bottom heading tape and layered perspective chamfered cards.
 *   - Scrub cards or bottom tape to cycle open apps with haptic detents.
 *   - Tap center card -> switch to app; tap flanking card -> snap to center.
 *   - Swipe UP on center card -> terminate app (crimson threshold glow).
 *   - Hold center card (520 ms) -> Glass quick sheet (Pop-up window / Close all others / Close app).
 *   - Tap top-right GRID pill -> toggle back to live-tile grid; tap outside / swipe down -> close switcher.
 */
final class SwitcherTape {
    final Switcher s;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    final RectF centerCardR = new RectF();
    final RectF toggleR = new RectF();
    final Typeface mono;

    float cardPos, cardTarget;
    int lastTick = -1;

    int dragMode;             // 0 none, 1 cards horiz, 2 tape, 3 card swipe-up kill
    float x0, y0, lastX, secStart, upDrag;
    boolean moved, longFired;

    final Runnable holdRun = new Runnable() { public void run() {
        if (moved || dragMode != 1) return;
        final Switcher.Item it = centerItem();
        if (it == null) return;
        longFired = true;
        s.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        openMenu(it);
    } };

    SwitcherTape(Switcher sw) {
        this.s = sw;
        dp = sw.dp; sd = sw.sd;
        mono = MetroShade.mono(sw.getContext());
        tp.setTypeface(mono);
        tp.setFontFeatureSettings("tnum");
    }

    private ArrayList<Switcher.Item> liveItems() {
        ArrayList<Switcher.Item> out = new ArrayList<Switcher.Item>();
        for (Switcher.Item it : s.items) if (!it.gone) out.add(it);
        return out;
    }

    private Switcher.Item centerItem() {
        ArrayList<Switcher.Item> L = liveItems();
        if (L.isEmpty()) return null;
        int idx = Math.max(0, Math.min(L.size() - 1, Math.round(cardPos)));
        return L.get(idx);
    }

    private void clamp(int n) {
        int max = Math.max(0, n - 1);
        cardTarget = Math.max(0, Math.min(max, Math.round(cardTarget)));
        cardPos = Math.max(0, Math.min(max, cardPos));
    }

    void draw(Canvas c) {
        float W = s.getWidth(), H = s.getHeight();
        if (W <= 0 || H <= 0) return;
        c.drawColor(0xF5000000);

        ArrayList<Switcher.Item> L = liveItems();
        int n = L.size();
        clamp(n);

        // Top HUD bar + GRID toggle pill
        float topY = 52 * dp;
        tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(10.5f * sd); tp.setColor(Metro.ACCENT);
        c.drawText("SWITCHER // " + n + " OPEN", 18 * dp, topY, tp);

        float tw = 52 * dp, th = 26 * dp;
        toggleR.set(W - 18 * dp - tw, topY - 17 * dp, W - 18 * dp, topY - 17 * dp + th);
        cutPath(toggleR, 5 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.ACCENT); c.drawPath(path, p);
        tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(9.5f * sd); tp.setColor(Metro.ACCENT);
        c.drawText("GRID", toggleR.centerX(), Metro.mid(tp, toggleR.centerY()), tp);

        if (s.loading) {
            tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(12 * sd); tp.setColor(Metro.DIM);
            c.drawText("SCANNING TASKS\u2026", W / 2f, H * 0.45f, tp);
            return;
        }
        if (!s.allowed) {
            tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(12 * sd); tp.setColor(HomeData.ORANGE);
            c.drawText("TAP TO GRANT USAGE ACCESS", W / 2f, H * 0.45f, tp);
            return;
        }
        if (n == 0) {
            tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(12 * sd); tp.setColor(Metro.DIM);
            c.drawText("NO OPEN APPS", W / 2f, H * 0.45f, tp);
            return;
        }

        if (dragMode != 1 && Math.abs(cardTarget - cardPos) > 0.004f) {
            cardPos += (cardTarget - cardPos) * 0.28f;
            if (Math.abs(cardTarget - cardPos) <= 0.004f) cardPos = cardTarget;
            s.postInvalidateOnAnimation();
        }

        int curIdx = Math.max(0, Math.min(n - 1, Math.round(cardPos)));
        float tapeTop = H - 122 * dp;
        float cardCy = (topY + 24 * dp + tapeTop) * 0.48f;
        float baseW = Math.min(220 * dp, W * 0.58f);
        float baseH = Math.min(260 * dp, (tapeTop - topY - 40 * dp) * 0.84f);

        long now = System.currentTimeMillis();
        int[] order = {-2, 2, -1, 1, 0};
        for (int off : order) {
            int idx = curIdx + off;
            if (idx < 0 || idx >= n) continue;
            float delta = idx - cardPos;
            float absD = Math.abs(delta);
            if (absD > 2.4f) continue;

            float scale = Math.max(0.58f, 1f - absD * 0.20f);
            float cw = baseW * scale, ch = baseH * scale;
            float cx = W / 2f + delta * (baseW * 0.62f);
            float cy = cardCy + absD * 10 * dp + (off == 0 ? upDrag : 0);
            float alpha = Math.max(0.28f, 1f - absD * 0.34f);

            r.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);
            if (off == 0) centerCardR.set(r);
            drawCard(c, L.get(idx), r, alpha, off == 0, now);
        }

        drawTape(c, L, curIdx, W, H, tapeTop);
    }

    private void drawCard(Canvas c, Switcher.Item it, RectF q, float alpha, boolean center, long now) {
        boolean killReady = center && -upDrag > 140 * dp;
        int col = killReady ? HomeData.RED : (it.col != 0 ? it.col : HomeData.CYAN);
        int aInt = Math.round(255 * alpha);
        cutPath(q, 11 * dp);

        p.setStyle(Paint.Style.FILL);
        p.setColor(killReady ? 0xFF1A0005 : 0xFF000000);
        c.drawPath(path, p);

        if (center) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp));
            p.setColor(HomeTimeline.withA(col, 0x66)); c.drawPath(path, p);
            float arm = 13 * dp;
            p.setStrokeWidth(Math.max(1.5f, 1.8f * dp)); p.setColor(col);
            c.drawLine(q.left, q.top, q.left + arm, q.top, p); c.drawLine(q.left, q.top, q.left, q.top + arm, p);
            c.drawLine(q.right - arm, q.bottom, q.right, q.bottom, p); c.drawLine(q.right, q.bottom - arm, q.right, q.bottom, p);
        } else {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp));
            p.setColor((col & 0x00FFFFFF) | ((aInt / 2) << 24)); c.drawPath(path, p);
        }

        // Line-art icon
        float icoSz = Math.min(q.width() * 0.36f, center ? 64 * dp : 44 * dp);
        float icoY = q.top + q.height() * 0.22f;
        int icoCol = (col & 0x00FFFFFF) | (aInt << 24);
        if (it.icon != null) s.icon(c, it.icon, q.centerX() - icoSz / 2f, icoY, icoSz, icoCol);

        // Top-right recency age
        String age = Switcher.ago(Math.max(0, now - it.last));
        tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize((center ? 9.5f : 8f) * sd);
        tp.setColor((Metro.SUB & 0x00FFFFFF) | (aInt << 24));
        c.drawText(age, q.right - 12 * dp, q.top + 16 * dp, tp);

        // App name
        tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize((center ? 13.5f : 10f) * sd);
        tp.setColor((Metro.TEXT & 0x00FFFFFF) | (aInt << 24));
        c.drawText(Metro.shrink(tp, it.label.toUpperCase(Locale.ROOT), q.width() - 18 * dp), q.centerX(), q.top + q.height() * 0.64f, tp);

        // Live state (playing track / notification) or today's time
        if (center) {
            String info = killReady ? "\u2191 RELEASE TO CLOSE"
                    : (it.state != null && !it.state.isEmpty()) ? it.state
                    : (it.today >= 60000L ? (it.today / 60000L) + " MIN TODAY" : "ACTIVE TASK");
            tp.setTextSize(9.5f * sd); tp.setColor(killReady ? HomeData.RED : HomeData.CYAN);
            c.drawText(Metro.shrink(tp, info, q.width() - 20 * dp), q.centerX(), q.top + q.height() * 0.77f, tp);

            tp.setTextSize(8.2f * sd); tp.setColor(Metro.DIM);
            c.drawText("TAP OPEN \u00b7 \u2191 CLOSE \u00b7 HOLD MENU", q.centerX(), q.bottom - 13 * dp, tp);
        }
    }

    private void drawTape(Canvas c, ArrayList<Switcher.Item> L, int curIdx, float W, float H, float top) {
        int col = L.get(curIdx).col != 0 ? L.get(curIdx).col : Metro.ACCENT;
        float midY = top + 40 * dp;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.LINE);
        path.reset();
        path.moveTo(14 * dp, midY + 10 * dp);
        path.quadTo(W / 2f, midY - 12 * dp, W - 14 * dp, midY + 10 * dp);
        c.drawPath(path, p);

        p.setStyle(Paint.Style.FILL); p.setColor(col);
        path.reset();
        path.moveTo(W / 2f, top + 16 * dp);
        path.lineTo(W / 2f - 5.5f * dp, top + 8 * dp);
        path.lineTo(W / 2f + 5.5f * dp, top + 8 * dp);
        path.close();
        c.drawPath(path, p);

        float step = 62 * dp;
        for (int i = 0; i < L.size(); i++) {
            float x = W / 2f + (i - cardPos) * step;
            if (x < 10 * dp || x > W - 10 * dp) continue;
            float norm = (x - W / 2f) / (W / 2f);
            float yCurve = midY - 1 * dp + norm * norm * 11 * dp;
            boolean on = i == curIdx;

            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(on ? Math.max(1.5f, 1.6f * dp) : Math.max(1f, dp));
            p.setColor(on ? col : Metro.LINE);
            c.drawLine(x, yCurve - (on ? 8 : 5) * dp, x, yCurve + 4 * dp, p);

            String tag = shortCode(L.get(i).label);
            tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize((on ? 10.5f : 9f) * sd);
            tp.setColor(on ? col : Metro.DIM);
            c.drawText(tag, x, yCurve + 20 * dp, tp);
        }

        tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(8.5f * sd); tp.setColor(Metro.DIM);
        c.drawText("\u2039 SCRUB HEADING TAPE \u00b7 SWIPE DOWN TO EXIT \u203a", W / 2f, H - 18 * dp, tp);
    }

    private static String shortCode(String label) {
        if (label == null || label.trim().isEmpty()) return "APP";
        String clean = label.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (clean.isEmpty()) return "APP";
        return clean.length() <= 4 ? clean : clean.substring(0, 4);
    }

    private void cutPath(RectF q, float k) {
        path.reset();
        path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
        path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();
    }

    private void openMenu(final Switcher.Item it) {
        ArrayList<String> opts = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (it.pkg2 == null && it.task == null) {
            opts.add("Open in pop-up window");
            acts.add(new Runnable() { public void run() { MetroFx.both(s, MetroFx.TICK); s.popUp(it.pkg); } });
        }
        opts.add("Close this app");
        acts.add(new Runnable() { public void run() { s.terminate(it); s.invalidate(); } });
        if (s.live() > 1) {
            opts.add("Close the other " + (s.live() - 1) + " apps");
            acts.add(new Runnable() { public void run() {
                for (Switcher.Item o : s.items) if (!o.gone && o != it && o.pkg2 == null && !o.same(it) && (it.pkg2 == null || !o.pkg.equals(it.pkg2))) s.terminate(o);
                cardPos = 0; cardTarget = 0;
                s.invalidate();
            } });
        }
        new Glass(s.getContext(), true, null).list(it.label, "SWITCHER // TASK", opts.toArray(new String[0]), -1, new Glass.Pick() {
            public void on(int w) { if (w >= 0 && w < acts.size()) acts.get(w).run(); }
        }).show();
    }

    boolean onTouch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        float W = s.getWidth(), H = s.getHeight();
        float tapeTop = H - 122 * dp;

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = x; y0 = y; lastX = x; upDrag = 0; moved = false; longFired = false;
                if (SystemClock.uptimeMillis() - s.openedAt < 240) { dragMode = 0; return true; }
                if (toggleR.contains(x, y)) { dragMode = 4; return true; }
                if (x < 28 * dp || x > W - 28 * dp) return false;
                dragMode = y >= tapeTop ? 2 : 1;
                secStart = cardPos;
                if (dragMode == 1) {
                    s.removeCallbacks(holdRun);
                    s.postDelayed(holdRun, PageSwipe.HOLD_MS);
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (dragMode == 0 || dragMode == 4) return true;
                float dx0 = x - x0, dy0 = y - y0;
                if (Math.hypot(dx0, dy0) > 12 * dp) {
                    moved = true;
                    s.removeCallbacks(holdRun);
                }
                ArrayList<Switcher.Item> L = liveItems();
                if (dragMode == 1 && !L.isEmpty()) {
                    if (upDrag == 0 && dy0 < -22 * dp && Math.abs(dy0) > 1.4f * Math.abs(dx0) && centerCardR.contains(x0, y0)) {
                        dragMode = 3;
                    }
                }
                if (dragMode == 3) {
                    boolean was = -upDrag > 140 * dp;
                    upDrag = Math.min(0, dy0);
                    if ((-upDrag > 140 * dp) != was) s.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    s.invalidate();
                } else if (dragMode == 1 && L.size() > 1) {
                    float dx = x - lastX; lastX = x;
                    cardPos = Math.max(-0.35f, Math.min(L.size() - 0.65f, cardPos - dx / (115 * dp)));
                    cardTarget = Math.max(0, Math.min(L.size() - 1, Math.round(cardPos)));
                    int tick = Math.round(cardPos);
                    if (tick != lastTick && tick >= 0 && tick < L.size()) {
                        lastTick = tick;
                        s.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    s.invalidate();
                } else if (dragMode == 2 && L.size() > 1) {
                    float want = secStart - dx0 / (56 * dp);
                    cardPos = Math.max(0, Math.min(L.size() - 1, want));
                    cardTarget = Math.round(cardPos);
                    int tick = Math.round(cardPos);
                    if (tick != lastTick && tick >= 0 && tick < L.size()) {
                        lastTick = tick;
                        s.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    s.invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP: {
                s.removeCallbacks(holdRun);
                int dm = dragMode; float ud = upDrag;
                dragMode = 0; upDrag = 0;
                if (!s.allowed) { s.open(new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
                if (dm == 4 && toggleR.contains(x, y)) {
                    s.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    Prefs.of(s.getContext()).edit().putBoolean("swTape", false).apply();
                    s.laidOut = false;
                    s.invalidate();
                    return true;
                }
                if (dm == 3) {
                    Switcher.Item it = centerItem();
                    if (it != null && -ud > 140 * dp) {
                        s.terminate(it);
                        clamp(liveItems().size());
                    }
                    s.invalidate();
                    return true;
                }
                if (y - y0 > 88 * dp && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) {
                    MetroFx.haptic(s, MetroFx.TICK);
                    s.host.close(s);
                    return true;
                }
                if (!moved && !longFired) {
                    ArrayList<Switcher.Item> cur = liveItems();
                    if (cur.isEmpty()) { s.host.close(s); return true; }
                    if (dm == 1 && centerCardR.contains(x, y)) {
                        Switcher.Item it = centerItem();
                        if (it != null) {
                            MetroFx.both(s, MetroFx.TICK);
                            if (it.pkg2 != null) s.openPair(it);
                            else if (it.task != null) { try { ((android.app.ActivityManager.AppTask) it.task).moveToFront(); } catch (Throwable ignored) { } s.host.close(s); }
                            else s.open(s.getContext().getPackageManager().getLaunchIntentForPackage(it.pkg));
                        }
                        return true;
                    }
                    if (dm == 1 || dm == 2) {
                        int dir = x < W / 2f ? -1 : 1;
                        cardTarget = Math.max(0, Math.min(cur.size() - 1, Math.round(cardPos) + dir));
                        s.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        s.invalidate();
                        return true;
                    }
                    s.host.close(s);
                    return true;
                }
                clamp(liveItems().size());
                s.invalidate();
                return true;
            }

            case MotionEvent.ACTION_CANCEL:
                s.removeCallbacks(holdRun);
                dragMode = 0; upDrag = 0;
                clamp(liveItems().size());
                s.invalidate();
                return true;
        }
        return true;
    }
}
