package com.tokyonight.hud.live;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Concept 4 — Avionics Heading-Tape Carousel App Drawer:
 * Pure-#000000 AMOLED tactical canvas. Near the bottom thumb zone sits a curved fighter-jet
 * avionics heading tape with degree ticks and sector markers (LOADOUT, HUD, SAM, SOC, CAM, ...).
 * Above the tape, apps in the active sector fan as layered perspective chamfered cards:
 *   - Center hero card: L-shaped tactical corner brackets, crisp app icon, recency heat dot,
 *     unread badge, and mono telemetry.
 *   - Tap center card -> launch; tap flanking card -> snap to center;
 *     long-press center card (480 ms) -> HudLauncher.hold(app) full context menu.
 *   - Scrub cards OR scrub bottom heading tape -> smooth haptic-detent navigation.
 *   - 28 dp screen-edge guard keeps Android system Back gestures untouched.
 */
final class DrawerTapeView extends View {
    static final class Sector {
        final int groupId;    // AppGroups index, or -1 for LOAD / FIND
        final String code, name;
        final int col;
        final ArrayList<HudLauncher.App> apps = new ArrayList<HudLauncher.App>();
        Sector(int groupId, String code, String name, int col) { this.groupId = groupId; this.code = code; this.name = name; this.col = col; }
    }

    final HudLauncher l;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    final RectF centerCardR = new RectF();
    final Rect iconDst = new Rect();
    final Typeface mono;

    final ArrayList<Sector> sectors = new ArrayList<Sector>();
    String searchQ = "";
    int secIdx;
    float cardPos;            // continuous index into current sector's apps
    float cardTarget;
    int lastCardTick = -1;

    // touch state
    int dragMode;             // 0 none, 1 cards, 2 tape
    float x0, y0, lastX, secStart;
    boolean moved, longFired;
    final Runnable holdRun = new Runnable() { public void run() {
        if (moved) return;
        if (dragMode == 1) {
            HudLauncher.App a = centerApp();
            if (a == null) return;
            longFired = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            l.hold(a);
        } else if (dragMode == 2 && searchQ.isEmpty()) {
            longFired = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            openSectorMenu();
        }
    } };

    DrawerTapeView(HudLauncher launcher) {
        super(launcher);
        this.l = launcher;
        dp = launcher.getResources().getDisplayMetrics().density;
        sd = launcher.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(launcher);
        mono = MetroShade.mono(launcher);
        tp.setTypeface(mono);
        tp.setFontFeatureSettings("tnum");
        setBackgroundColor(0xFF000000);
    }

    /** rebuilds sectors from HudLauncher.apps; when query is non-empty, filters directly onto the carousel */
    void syncData(String query) {
        searchQ = query == null ? "" : query.trim();
        if (!searchQ.isEmpty()) {
            sectors.clear();
            String qLow = searchQ.toLowerCase(Locale.ROOT);
            final ArrayList<HudLauncher.App> hits = new ArrayList<HudLauncher.App>();
            final ArrayList<Integer> sc = new ArrayList<Integer>();
            long now = System.currentTimeMillis();
            for (HudLauncher.App a : l.apps) {
                if (l.hidden(a) && !l.sp.getBoolean("lnSearchHidden", true)) continue;
                int s = HudLauncher.score(a.label, qLow);
                if (s > 0) {
                    hits.add(a);
                    sc.add(s * 100000 + Math.min(99999, Math.round(a.now(now) * 100)));
                }
            }
            Integer[] idx = new Integer[hits.size()];
            for (int i = 0; i < idx.length; i++) idx[i] = i;
            java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() {
                public int compare(Integer a, Integer b) { return sc.get(b) - sc.get(a); }
            });
            Sector match = new Sector(-1, "FIND", "SEARCH \u00b7 \"" + searchQ.toUpperCase(Locale.ROOT) + "\"", HomeData.CYAN);
            for (Integer i : idx) match.apps.add(hits.get(i));
            sectors.add(match);
            secIdx = 0; cardPos = 0; cardTarget = 0; lastCardTick = 0;
            invalidate();
            return;
        }
        String prevCode = (secIdx >= 0 && secIdx < sectors.size()) ? sectors.get(secIdx).code : "HUD";
        sectors.clear();

        // Contextual LOADOUT sector when a HUD Mode is active
        String mode = ModeEngine.active(l);
        if (!mode.isEmpty()) {
            Sector ld = new Sector(-1, "LOAD", mode, ModeEngine.colorOf(mode));
            for (HudLauncher.App a : l.apps) {
                if (l.hidden(a)) continue;
                if (matchesLoadout(mode, a)) ld.apps.add(a);
            }
            if (!ld.apps.isEmpty()) sectors.add(ld);
        }

        ArrayList<ArrayList<HudLauncher.App>> grouped = new ArrayList<ArrayList<HudLauncher.App>>();
        for (int g = 0; g < AppGroups.NAMES.length; g++) grouped.add(new ArrayList<HudLauncher.App>());
        for (HudLauncher.App a : l.apps) {
            if (l.hidden(a)) continue;
            int g = AppGroups.of(l, a);
            if (g >= 0 && g < grouped.size()) grouped.get(g).add(a);
        }
        for (int g : AppGroups.order(l)) {
            if (AppGroups.hidden(l, g) || grouped.get(g).isEmpty()) continue;
            int col = g == AppGroups.TNHUD ? HomeData.CYAN : HudFrame.groupCol(g);
            Sector s = new Sector(g, AppGroups.SHORT[g], AppGroups.NAMES[g].toUpperCase(Locale.ROOT), col);
            s.apps.addAll(grouped.get(g));
            sectors.add(s);
        }

        secIdx = 0;
        for (int i = 0; i < sectors.size(); i++) {
            if (sectors.get(i).code.equals(prevCode)) { secIdx = i; break; }
        }
        clampCard();
        invalidate();
    }

    static boolean matchesLoadout(String mode, HudLauncher.App a) {
        String pk = a.cn.getPackageName().toLowerCase(Locale.ROOT);
        String lb = a.label.toLowerCase(Locale.ROOT);
        if ("PHOTO WALK".equals(mode)) {
            return lb.indexOf("x-t50") >= 0 || lb.indexOf("fuji") >= 0 || lb.indexOf("camera") >= 0 || lb.indexOf("gallery") >= 0
                    || lb.indexOf("paths") >= 0 || pk.indexOf("camera") >= 0 || pk.indexOf("gallery") >= 0 || pk.indexOf("maps") >= 0;
        }
        if ("DEEP WORK".equals(mode)) {
            return pk.indexOf("obsidian") >= 0 || pk.indexOf("anthropic") >= 0 || pk.indexOf("bard") >= 0 || pk.indexOf("termux") >= 0
                    || lb.indexOf("brief") >= 0 || lb.indexOf("inbox") >= 0 || pk.indexOf("gm") >= 0;
        }
        if ("COMMUTE".equals(mode)) {
            return pk.indexOf("maps") >= 0 || pk.indexOf("bahn") >= 0 || pk.indexOf("hafas") >= 0 || pk.indexOf("spotify") >= 0
                    || pk.indexOf("music") >= 0 || lb.indexOf("inbox") >= 0 || pk.indexOf("whatsapp") >= 0 || pk.indexOf("telegram") >= 0;
        }
        if ("TRAVEL".equals(mode)) {
            return pk.indexOf("maps") >= 0 || pk.indexOf("bahn") >= 0 || pk.indexOf("booking") >= 0 || pk.indexOf("uber") >= 0
                    || pk.indexOf("translate") >= 0 || lb.indexOf("trip") >= 0 || lb.indexOf("brief") >= 0;
        }
        if ("NIGHTSTAND".equals(mode)) {
            return lb.indexOf("battery") >= 0 || lb.indexOf("brief") >= 0 || lb.indexOf("settings") >= 0 || pk.indexOf("clock") >= 0;
        }
        return lb.indexOf("inbox") >= 0 || lb.indexOf("kitchen") >= 0 || lb.indexOf("brief") >= 0 || pk.indexOf("spotify") >= 0;
    }

    private void clampCard() {
        Sector s = currentSector();
        int max = s == null ? 0 : Math.max(0, s.apps.size() - 1);
        cardTarget = Math.max(0, Math.min(max, Math.round(cardTarget)));
        cardPos = Math.max(0, Math.min(max, cardPos));
    }

    private Sector currentSector() {
        return (secIdx >= 0 && secIdx < sectors.size()) ? sectors.get(secIdx) : null;
    }

    private HudLauncher.App centerApp() {
        Sector s = currentSector();
        if (s == null || s.apps.isEmpty()) return null;
        int idx = Math.max(0, Math.min(s.apps.size() - 1, Math.round(cardPos)));
        return s.apps.get(idx);
    }

    /** heat dot colour from recency: Cyan < 1h, Green < 24h, 0 older */
    static int heatCol(HudLauncher.App a, long now) {
        if (a == null || a.last <= 0) return 0;
        long age = now - a.last;
        if (age < 3600_000L) return HomeData.CYAN;
        if (age < 86400_000L) return HomeData.GREEN;
        return 0;
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        if (W <= 0 || H <= 0) return;
        c.drawColor(0xFF000000);
        if (sectors.isEmpty()) {
            tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(12 * sd); tp.setColor(Metro.DIM);
            c.drawText("NO APPS IN SECTOR", W / 2f, H / 2f, tp);
            return;
        }

        // smooth spring toward cardTarget when not actively dragging cards
        if (dragMode != 1 && Math.abs(cardTarget - cardPos) > 0.004f) {
            cardPos += (cardTarget - cardPos) * 0.28f;
            if (Math.abs(cardTarget - cardPos) <= 0.004f) cardPos = cardTarget;
            postInvalidateOnAnimation();
        }

        Sector sec = currentSector();
        int col = sec.col;
        long now = System.currentTimeMillis();

        // Top sector telemetry header
        tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(10 * sd); tp.setColor(col);
        c.drawText("SECTOR // " + sec.name, 16 * dp, 20 * dp, tp);
        int curIdx = Math.max(0, Math.min(sec.apps.size() - 1, Math.round(cardPos)));
        tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(10 * sd); tp.setColor(Metro.SUB);
        c.drawText(String.format(Locale.US, "%02d / %02d", sec.apps.isEmpty() ? 0 : curIdx + 1, sec.apps.size()), W - 16 * dp, 20 * dp, tp);

        // Layout zones: compact tape (54 dp) when IME/keyboard shrinks H, roomy upper-centered cards
        boolean tight = H < 420 * dp;
        float tapeH = tight ? 54 * dp : 104 * dp;
        float tapeTop = H - tapeH;
        float cardCy = (22 * dp + tapeTop) * (tight ? 0.50f : 0.46f);
        float baseW = Math.min(tight ? 184 * dp : 206 * dp, W * 0.54f);
        float baseH = Math.min(tight ? 204 * dp : 236 * dp, Math.max(120 * dp, (tapeTop - 28 * dp) * 0.90f));

        // Draw cards back-to-front: offsets -2, +2, -1, +1, then 0 (center hero)
        int[] order = {-2, 2, -1, 1, 0};
        for (int off : order) {
            int idx = curIdx + off;
            if (idx < 0 || idx >= sec.apps.size()) continue;
            float delta = idx - cardPos;
            float absD = Math.abs(delta);
            if (absD > 2.4f) continue;

            float scale = Math.max(0.58f, 1f - absD * 0.20f);
            float cw = baseW * scale, ch = baseH * scale;
            float cx = W / 2f + delta * (baseW * 0.62f);
            float cy = cardCy + absD * 10 * dp;
            float alpha = Math.max(0.28f, 1f - absD * 0.34f);

            r.set(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f);
            boolean isCenter = off == 0;
            if (isCenter) centerCardR.set(r);

            HudLauncher.App a = sec.apps.get(idx);
            drawCard(c, a, r, col, alpha, isCenter, now);
        }

        // Bottom curved Avionics Heading Tape
        drawTape(c, W, H, tapeTop, tight, col);
    }

    private void drawCard(Canvas c, HudLauncher.App a, RectF q, int col, float alpha, boolean center, long now) {
        int aInt = Math.round(255 * alpha);
        float k = 10 * dp;
        path.reset();
        path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
        path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();

        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);

        if (center) {
            // Subtle inner outline + crisp tactical L-shaped corner brackets
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp));
            p.setColor(HomeTimeline.withA(col, 0x55)); c.drawPath(path, p);
            float arm = 12 * dp;
            p.setStrokeWidth(Math.max(1.5f, 1.8f * dp)); p.setColor(col);
            c.drawLine(q.left, q.top, q.left + arm, q.top, p); c.drawLine(q.left, q.top, q.left, q.top + arm, p);
            c.drawLine(q.right - arm, q.bottom, q.right, q.bottom, p); c.drawLine(q.right, q.bottom - arm, q.right, q.bottom, p);
        } else {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp));
            p.setColor((col & 0x00FFFFFF) | ((aInt / 2) << 24)); c.drawPath(path, p);
        }

        // App icon: native TN-HUD vector first, then cached bitmap, then async loadIcon + LauncherActivityInfo fallback
        float icoSz = Math.min(q.width() * 0.42f, center ? 74 * dp : 52 * dp);
        float icoCx = q.centerX(), icoCy = q.top + q.height() * 0.37f;
        iconDst.set(Math.round(icoCx - icoSz / 2f), Math.round(icoCy - icoSz / 2f),
                Math.round(icoCx + icoSz / 2f), Math.round(icoCy + icoSz / 2f));
        try {
            Drawable own = l.ownIcon(a.cn);
            if (own != null) {
                own.setBounds(iconDst);
                own.setAlpha(aInt);
                own.draw(c);
                own.setAlpha(255);
            } else {
                Bitmap bm = l.icons.get(a.key);
                if (bm != null) {
                    p.setAlpha(aInt);
                    c.drawBitmap(bm, null, iconDst, p);
                    p.setAlpha(255);
                } else {
                    l.loadIcon(a, null);
                    Drawable d = a.info != null ? a.info.getBadgedIcon(getResources().getDisplayMetrics().densityDpi) : null;
                    if (d != null) {
                        d.setBounds(iconDst);
                        d.setAlpha(aInt);
                        d.draw(c);
                        d.setAlpha(255);
                    }
                }
            }
        } catch (Throwable ignored) { }

        // Recency heat dot (top-left inside card)
        int hc = heatCol(a, now);
        if (hc != 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor((hc & 0x00FFFFFF) | (aInt << 24));
            c.drawCircle(q.left + 12 * dp, q.top + 12 * dp, (center ? 3f : 2.2f) * dp, p);
        }

        // Unread notification badge (top-right inside card)
        String badge = l.badgeText(a);
        if (badge != null && !badge.isEmpty()) {
            tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize((center ? 10 : 8.5f) * sd);
            tp.setColor((HomeData.ORANGE & 0x00FFFFFF) | (aInt << 24));
            c.drawText(badge, q.right - 12 * dp, q.top + 16 * dp, tp);
        }

        // App label
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize((center ? 13 : 10) * sd);
        tp.setColor((Metro.TEXT & 0x00FFFFFF) | (aInt << 24));
        String nm = a.label.toUpperCase(Locale.ROOT);
        c.drawText(Metro.shrink(tp, nm, q.width() - 18 * dp), q.centerX(), q.top + q.height() * 0.72f, tp);

        // Center card mono telemetry line
        if (center) {
            String sub = badge != null ? badge + " UNREAD  \u00b7  HOLD MENU"
                    : hc == HomeData.CYAN ? "ACTIVE < 1H  \u00b7  HOLD MENU"
                    : hc == HomeData.GREEN ? "USED TODAY  \u00b7  HOLD MENU"
                    : "TAP LAUNCH  \u00b7  HOLD MENU";
            tp.setTextSize(8.5f * sd); tp.setColor(Metro.SUB);
            c.drawText(Metro.shrink(tp, sub, q.width() - 16 * dp), q.centerX(), q.bottom - 14 * dp, tp);
        }
    }

    private void drawTape(Canvas c, float W, float H, float top, boolean tight, int col) {
        float midY = top + (tight ? 24 : 40) * dp;
        // Subtle curved horizon rule
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.LINE);
        path.reset();
        path.moveTo(14 * dp, midY + (tight ? 5 : 10) * dp);
        path.quadTo(W / 2f, midY - (tight ? 6 : 12) * dp, W - 14 * dp, midY + (tight ? 5 : 10) * dp);
        c.drawPath(path, p);

        // Central cyan reticle triangle
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        path.reset();
        path.moveTo(W / 2f, top + (tight ? 12 : 17) * dp);
        path.lineTo(W / 2f - 5 * dp, top + (tight ? 5 : 9) * dp);
        path.lineTo(W / 2f + 5 * dp, top + (tight ? 5 : 9) * dp);
        path.close();
        c.drawPath(path, p);

        // Degree ticks & sector codes along the curved heading tape
        float step = 58 * dp;
        for (int i = 0; i < sectors.size(); i++) {
            float dx = (i - secIdx) * step;
            float x = W / 2f + dx;
            if (x < 10 * dp || x > W - 10 * dp) continue;
            float norm = (x - W / 2f) / (W / 2f);
            float yCurve = midY - 1 * dp + norm * norm * (tight ? 5 : 11) * dp;
            boolean on = i == secIdx;

            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(on ? Math.max(1.5f, 1.6f * dp) : Math.max(1f, dp));
            p.setColor(on ? col : Metro.LINE);
            c.drawLine(x, yCurve - (on ? 7 : 4) * dp, x, yCurve + 3 * dp, p);

            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize((on ? 11f : 9.5f) * sd);
            tp.setColor(on ? col : Metro.DIM);
            c.drawText(sectors.get(i).code, x, yCurve + (tight ? 16 : 20) * dp, tp);
        }

        // Bottom hint (hidden in compact IME mode so cards have room)
        if (!tight) {
            tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(8.5f * sd); tp.setColor(Metro.DIM);
            String hint = !searchQ.isEmpty()
                    ? (currentSector().apps.isEmpty() ? "NO MATCHING APPS  \u00b7  TAP \u00d7 TO CLEAR" : "FILTERED ON CAROUSEL  \u00b7  TAP \u00d7 TO RESTORE SECTORS")
                    : "\u2039 SCRUB TAPE  \u00b7  HOLD TO ORGANISE SECTORS \u203a";
            c.drawText(hint, W / 2f, H - 12 * dp, tp);
        }
    }

    /** Glass organiser menu for the active sector: move left/right, hide/show, or reset order */
    void openSectorMenu() {
        final Sector sec = currentSector();
        if (sec == null) return;
        final ArrayList<Integer> shown = new ArrayList<Integer>();
        for (Sector s : sectors) if (s.groupId >= 0) shown.add(s.groupId);
        final int g = sec.groupId;
        int pos = shown.indexOf(g);

        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (g >= 0 && pos > 0) {
            labels.add("Move left (\u2039)");
            acts.add(new Runnable() { public void run() { AppGroups.move(l, g, -1, shown); l.filter(); } });
        }
        if (g >= 0 && pos >= 0 && pos < shown.size() - 1) {
            labels.add("Move right (\u203a)");
            acts.add(new Runnable() { public void run() { AppGroups.move(l, g, 1, shown); l.filter(); } });
        }
        if (g >= 0) {
            labels.add("Hide sector \"" + AppGroups.NAMES[g] + "\"");
            acts.add(new Runnable() { public void run() { AppGroups.setHidden(l, g, true); l.filter(); } });
        }
        if (!l.sp.getString("lgHidden", "").isEmpty()) {
            labels.add("Show all hidden sectors");
            acts.add(new Runnable() { public void run() { l.sp.edit().remove("lgHidden").apply(); l.filter(); } });
        }
        if (!l.sp.getString("lgOrder", "").isEmpty()) {
            labels.add("Reset default sector order");
            acts.add(new Runnable() { public void run() { l.sp.edit().remove("lgOrder").apply(); l.filter(); } });
        }
        if (labels.isEmpty()) {
            Metro.toast(l, "Scrub to a group sector to reorder");
            return;
        }
        l.glass().list("Organise \u00b7 " + sec.name, "TAPE // SECTORS", labels.toArray(new String[0]), -1, new Glass.Pick() {
            public void on(int w) { if (w >= 0 && w < acts.size()) acts.get(w).run(); }
        }).show();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        float W = getWidth(), H = getHeight();
        float tapeTop = H - (H < 420 * dp ? 54 : 104) * dp;

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (x < 28 * dp || x > W - 28 * dp) return false;   // edge guard for Android system Back
                x0 = x; y0 = y; lastX = x; moved = false; longFired = false;
                dragMode = y >= tapeTop ? 2 : 1;
                secStart = secIdx;
                removeCallbacks(holdRun);
                postDelayed(holdRun, 480L);
                return true;

            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - x0, y - y0) > 12 * dp) {
                    moved = true;
                    removeCallbacks(holdRun);
                }
                if (dragMode == 1) {
                    Sector s = currentSector();
                    if (s != null && s.apps.size() > 1) {
                        float dx = x - lastX;
                        lastX = x;
                        cardPos = Math.max(-0.35f, Math.min(s.apps.size() - 0.65f, cardPos - dx / (115 * dp)));
                        cardTarget = Math.max(0, Math.min(s.apps.size() - 1, Math.round(cardPos)));
                        int tick = Math.round(cardPos);
                        if (tick != lastCardTick && tick >= 0 && tick < s.apps.size()) {
                            lastCardTick = tick;
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        }
                        invalidate();
                    }
                } else if (dragMode == 2 && sectors.size() > 1) {
                    float deltaSec = -(x - x0) / (54 * dp);
                    int want = Math.max(0, Math.min(sectors.size() - 1, Math.round(secStart + deltaSec)));
                    if (want != secIdx) {
                        secIdx = want;
                        cardPos = 0; cardTarget = 0; lastCardTick = 0;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        invalidate();
                    }
                }
                return true;

            case MotionEvent.ACTION_UP:
                removeCallbacks(holdRun);
                if (!moved && !longFired) {
                    if (y < 32 * dp && searchQ.isEmpty()) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        openSectorMenu();
                    } else if (dragMode == 1) {
                        Sector s = currentSector();
                        if (s != null && !s.apps.isEmpty()) {
                            if (centerCardR.contains(x, y)) {
                                HudLauncher.App a = centerApp();
                                if (a != null) {
                                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                                    l.launch(a);
                                }
                            } else {
                                int dir = x < W / 2f ? -1 : 1;
                                cardTarget = Math.max(0, Math.min(s.apps.size() - 1, Math.round(cardPos) + dir));
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                invalidate();
                            }
                        }
                    } else if (dragMode == 2 && sectors.size() > 1) {
                        int dir = x < W / 2f ? -1 : 1;
                        int want = Math.max(0, Math.min(sectors.size() - 1, secIdx + dir));
                        if (want != secIdx) {
                            secIdx = want; cardPos = 0; cardTarget = 0;
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            invalidate();
                        }
                    }
                } else if (dragMode == 1) {
                    clampCard();
                    invalidate();
                }
                dragMode = 0;
                return true;

            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(holdRun);
                dragMode = 0;
                clampCard();
                invalidate();
                return true;
        }
        return true;
    }
}
