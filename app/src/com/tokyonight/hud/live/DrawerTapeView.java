package com.tokyonight.hud.live;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * Split-Pane Cyberdeck App Drawer (pure-#000000 AMOLED):
 *   - Left 25% vertical Sector Rail (12 redesigned sectors, hold any to reorder/hide):
 *       NEW (installed/updated in last 14d), HUD (TN-HUD hubs), COMMS, BANK (banking & credit),
 *       WORK, PHOTO, TRANSIT, MEDIA, LIFE, TOOLS, SAMSUNG (isolated bloatware), A-Z.
 *     Prepends LOAD (active HUD mode loadout) when a mode is engaged.
 *   - Right 75% scrollable 2-column chamfered Metro cards:
 *       Large 40 dp crisp icons, full 2-line readable labels, unread badges, NEW cyan pips,
 *       tap to launch, long-press (450 ms) for full HudLauncher.hold(app) context menu.
 *   - Instant search filters directly onto the right pane with match ranking.
 *   - Preserves 28 dp screen-edge Android Back gesture guard.
 */
final class DrawerTapeView extends View {
    static final class Sector {
        final String id;        // stable key for reorder/hide ("NEW", "HUD", "COMMS", "BANK", ...)
        final String code;      // rail label
        final String name;      // full header
        final int col;
        final ArrayList<HudLauncher.App> apps = new ArrayList<HudLauncher.App>();
        Sector(String id, String code, String name, int col) { this.id = id; this.code = code; this.name = name; this.col = col; }
    }

    static final String[] DEFAULT_ORDER = {
            "NEW", "HUD", "COMMS", "BANK", "WORK", "PHOTO", "TRANSIT", "MEDIA", "LIFE", "TOOLS", "SAMSUNG", "AZ"
    };

    final HudLauncher l;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint bmpP = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    final Rect iconDst = new Rect();
    final Typeface mono, reg;

    final ArrayList<Sector> sectors = new ArrayList<Sector>();
    final HashMap<String, Long> installTimes = new HashMap<String, Long>();
    final HashSet<String> newPkgs = new HashSet<String>();
    long installCacheAt;

    String searchQ = "";
    int secIdx;
    float railScroll, gridScroll;
    float maxRailScroll, maxGridScroll;

    // hit targets rebuilt on draw
    final ArrayList<Object[]> railHits = new ArrayList<Object[]>();   // {RectF, Integer idx}
    final ArrayList<Object[]> cardHits = new ArrayList<Object[]>();   // {RectF, HudLauncher.App}

    // touch state
    int dragZone;             // 0 none, 1 rail, 2 grid
    float x0, y0, lastY;
    boolean moved, longFired;
    int pressedRail = -1;
    HudLauncher.App pressedApp;

    final Runnable holdRun = new Runnable() {
        public void run() {
            if (moved) return;
            if (dragZone == 2 && pressedApp != null) {
                longFired = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                l.hold(pressedApp);
                pressedApp = null;
                invalidate();
            } else if (dragZone == 1 && pressedRail >= 0 && pressedRail < sectors.size() && searchQ.isEmpty()) {
                longFired = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                openSectorMenu(pressedRail);
                pressedRail = -1;
                invalidate();
            }
        }
    };

    DrawerTapeView(HudLauncher launcher) {
        super(launcher);
        this.l = launcher;
        dp = launcher.getResources().getDisplayMetrics().density;
        sd = launcher.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(launcher);
        mono = MetroShade.mono(launcher);
        reg = MetroShade.regular;
        tp.setTypeface(mono);
        tp.setFontFeatureSettings("tnum");
        setBackgroundColor(0xFF000000);
    }

    private void refreshInstallTimes() {
        long now = System.currentTimeMillis();
        if (!installTimes.isEmpty() && now - installCacheAt < 60_000L) return;
        installCacheAt = now;
        installTimes.clear();
        newPkgs.clear();
        long cutoff = now - 14L * 86400_000L;
        PackageManager pm = l.getPackageManager();
        for (HudLauncher.App a : l.apps) {
            String pk = a.cn.getPackageName();
            if (installTimes.containsKey(pk)) continue;
            if (pk.equals(l.getPackageName())) { installTimes.put(pk, 0L); continue; }
            try {
                PackageInfo pi = pm.getPackageInfo(pk, 0);
                long t = pi.firstInstallTime;                        // newly installed only (Play Store auto-updates don't flood NEW)
                installTimes.put(pk, t);
                if (t >= cutoff) newPkgs.add(pk);
            } catch (Throwable ignored) {
                installTimes.put(pk, 0L);
            }
        }
    }

    /** Maps legacy 15 AppGroups into our 10 clean non-meta Cyberdeck sectors */
    private static String sectorIdFor(int g) {
        switch (g) {
            case AppGroups.TNHUD: return "HUD";
            case AppGroups.SOCIAL: return "COMMS";
            case AppGroups.MONEY: return "BANK";
            case AppGroups.WORK:
            case AppGroups.AI: return "WORK";
            case AppGroups.CAMERA: return "PHOTO";
            case AppGroups.MAPS: return "TRANSIT";
            case AppGroups.MEDIA:
            case AppGroups.GAMES:
            case AppGroups.NEWS: return "MEDIA";
            case AppGroups.SHOP:
            case AppGroups.HEALTH: return "LIFE";
            case AppGroups.SAMSUNG: return "SAMSUNG";
            default: return "TOOLS";
        }
    }

    private static String[] metaFor(String id) {
        switch (id) {
            case "NEW": return new String[]{"NEW", "NEWLY INSTALLED (14D)"};
            case "HUD": return new String[]{"HUD", "TN-HUD HUBS"};
            case "COMMS": return new String[]{"COMMS", "SOCIAL & CHAT"};
            case "BANK": return new String[]{"BANK", "BANKING & CREDIT"};
            case "WORK": return new String[]{"WORK", "WORK · RESEARCH · AI"};
            case "PHOTO": return new String[]{"PHOTO", "CAMERA & PHOTOS"};
            case "TRANSIT": return new String[]{"TRANSIT", "MAPS & TRANSIT"};
            case "MEDIA": return new String[]{"MEDIA", "MEDIA · GAMES · NEWS"};
            case "LIFE": return new String[]{"LIFE", "SHOPPING · HEALTH · POST"};
            case "TOOLS": return new String[]{"TOOLS", "TOOLS & UTILITIES"};
            case "SAMSUNG": return new String[]{"SAM", "SAMSUNG SYSTEM"};
            default: return new String[]{"A-Z", "ALL APPS (A-Z)"};
        }
    }

    private int colorFor(String id) {
        switch (id) {
            case "NEW": return SubAppChrome.nightTint(l, HomeData.CYAN);
            case "HUD": return SubAppChrome.nightTint(l, Metro.ACCENT);
            case "COMMS": return SubAppChrome.nightTint(l, HomeData.GREEN);
            case "BANK": return SubAppChrome.nightTint(l, HomeData.ORANGE);
            case "WORK": return SubAppChrome.nightTint(l, HomeData.BLUE);
            case "PHOTO": return SubAppChrome.nightTint(l, HomeData.VIOLET);
            case "TRANSIT": return SubAppChrome.nightTint(l, HomeData.CYAN);
            case "MEDIA": return SubAppChrome.nightTint(l, HomeData.RED);
            case "LIFE": return SubAppChrome.nightTint(l, HomeData.YELLOW);
            case "TOOLS": return SubAppChrome.nightTint(l, Metro.SUB);
            case "SAMSUNG": return Metro.DIM;
            default: return SubAppChrome.nightTint(l, Metro.TEXT);
        }
    }

    private ArrayList<String> orderedIds() {
        ArrayList<String> out = new ArrayList<String>();
        String raw = Prefs.of(l).getString("cyberSecOrder", "");
        for (String s : raw.split(",")) {
            String t = s.trim();
            if (!t.isEmpty() && !out.contains(t)) out.add(t);
        }
        for (String d : DEFAULT_ORDER) if (!out.contains(d)) out.add(d);
        return out;
    }

    private boolean isHiddenSector(String id) {
        if ("AZ".equals(id) || "HUD".equals(id)) return false;
        return Prefs.of(l).getString("cyberSecHidden", "").indexOf("," + id + ",") >= 0;
    }

    /** Rebuilds sectors from HudLauncher.apps; when query is non-empty, filters directly onto the right card pane */
    void syncData(String query) {
        searchQ = query == null ? "" : query.trim();
        refreshInstallTimes();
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
            java.util.Arrays.sort(idx, new Comparator<Integer>() {
                public int compare(Integer a, Integer b) { return sc.get(b) - sc.get(a); }
            });
            Sector match = new Sector("FIND", "FIND", "SEARCH \u00b7 \"" + searchQ.toUpperCase(Locale.ROOT) + "\" (" + hits.size() + ")", HomeData.CYAN);
            for (Integer i : idx) match.apps.add(hits.get(i));
            sectors.add(match);
            secIdx = 0;
            gridScroll = 0;
            invalidate();
            return;
        }

        String prevId = (secIdx >= 0 && secIdx < sectors.size()) ? sectors.get(secIdx).id : "HUD";
        sectors.clear();

        // Contextual LOADOUT sector when a HUD Mode is active
        String mode = ModeEngine.active(l);
        if (!mode.isEmpty()) {
            Sector ld = new Sector("LOAD", "LOAD", "MODE // " + mode, ModeEngine.colorOf(mode));
            for (HudLauncher.App a : l.apps) {
                if (!l.hidden(a) && matchesLoadout(mode, a)) ld.apps.add(a);
            }
            if (!ld.apps.isEmpty()) sectors.add(ld);
        }

        HashMap<String, ArrayList<HudLauncher.App>> buckets = new HashMap<String, ArrayList<HudLauncher.App>>();
        for (String id : DEFAULT_ORDER) buckets.put(id, new ArrayList<HudLauncher.App>());
        ArrayList<HudLauncher.App> allVisible = new ArrayList<HudLauncher.App>();
        ArrayList<HudLauncher.App> recentNew = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) {
            if (l.hidden(a)) continue;
            allVisible.add(a);
            String pk = a.cn.getPackageName();
            if (newPkgs.contains(pk)) recentNew.add(a);
            String sid = sectorIdFor(AppGroups.of(l, a));
            buckets.get(sid).add(a);
        }
        Collections.sort(recentNew, new Comparator<HudLauncher.App>() {
            public int compare(HudLauncher.App a, HudLauncher.App b) {
                long ta = installTimes.containsKey(a.cn.getPackageName()) ? installTimes.get(a.cn.getPackageName()) : 0L;
                long tb = installTimes.containsKey(b.cn.getPackageName()) ? installTimes.get(b.cn.getPackageName()) : 0L;
                return Long.compare(tb, ta);
            }
        });
        buckets.put("NEW", recentNew);
        buckets.put("AZ", allVisible);

        for (String id : orderedIds()) {
            if (isHiddenSector(id)) continue;
            ArrayList<HudLauncher.App> list = buckets.get(id);
            if (list == null || list.isEmpty()) continue;
            String[] meta = metaFor(id);
            Sector s = new Sector(id, meta[0], meta[1], colorFor(id));
            s.apps.addAll(list);
            sectors.add(s);
        }

        secIdx = 0;
        for (int i = 0; i < sectors.size(); i++) {
            if (sectors.get(i).id.equals(prevId)) { secIdx = i; break; }
        }
        gridScroll = 0;
        invalidate();
    }

    static int heatCol(HudLauncher.App a, long now) {
        if (a == null || a.last <= 0) return 0;
        long age = now - a.last;
        if (age < 3600_000L) return HomeData.CYAN;
        if (age < 86400_000L) return HomeData.GREEN;
        if (age < 7L * 86400_000L) return HomeData.ORANGE;
        return 0;
    }

    static boolean matchesLoadout(String mode, HudLauncher.App a) {
        String pk = a.cn.getPackageName().toLowerCase(Locale.ROOT);
        String lb = a.label.toLowerCase(Locale.ROOT);
        if ("PHOTO WALK".equals(mode)) {
            return lb.indexOf("x-t50") >= 0 || lb.indexOf("fuji") >= 0 || lb.indexOf("camera") >= 0 || lb.indexOf("gallery") >= 0
                    || lb.indexOf("paths") >= 0 || pk.indexOf("camera") >= 0 || pk.indexOf("gallery") >= 0 || pk.indexOf("maps") >= 0;
        }
        if ("DEEP WORK".equals(mode)) {
            return lb.indexOf("obsidian") >= 0 || lb.indexOf("ask") >= 0 || lb.indexOf("claude") >= 0 || lb.indexOf("termux") >= 0
                    || lb.indexOf("chronicle") >= 0 || lb.indexOf("insights") >= 0 || pk.indexOf("obsidian") >= 0;
        }
        if ("COMMUTE".equals(mode) || "TRAVEL".equals(mode)) {
            return lb.indexOf("maps") >= 0 || lb.indexOf("db") >= 0 || lb.indexOf("spotify") >= 0 || lb.indexOf("music") >= 0
                    || lb.indexOf("paths") >= 0 || lb.indexOf("inbox") >= 0 || pk.indexOf("bahn") >= 0 || pk.indexOf("maps") >= 0;
        }
        if ("HOME EVENING".equals(mode)) {
            return lb.indexOf("kitchen") >= 0 || lb.indexOf("spotify") >= 0 || lb.indexOf("youtube") >= 0
                    || lb.indexOf("inbox") >= 0 || lb.indexOf("chronicle") >= 0;
        }
        return lb.indexOf("clock") >= 0 || lb.indexOf("ask") >= 0 || lb.indexOf("settings") >= 0;
    }

    Sector currentSector() {
        return (secIdx >= 0 && secIdx < sectors.size()) ? sectors.get(secIdx) : null;
    }

    @Override protected void onDraw(Canvas c) {
        int W = getWidth(), H = getHeight();
        if (W <= 0 || H <= 0) return;
        c.drawColor(0xFF000000);
        railHits.clear();
        cardHits.clear();

        if (sectors.isEmpty()) {
            tp.setTypeface(mono); tp.setTextSize(12 * sd); tp.setColor(Metro.DIM); tp.setTextAlign(Paint.Align.CENTER);
            c.drawText("NO MATCHING APPS", W / 2f, H / 2f, tp);
            return;
        }

        float railW = Math.round(W * 0.235f);
        float sepX = railW;
        float gridX = sepX + 8 * dp;
        float gridW = W - gridX - 4 * dp;

        // Vertical divider line between Sector Rail and Card Pane
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        c.drawRect(sepX, 4 * dp, sepX + Math.max(1, dp), H - 6 * dp, p);

        // ---- LEFT 23.5% SECTOR RAIL (dynamically fills full vertical height)
        float rGap = 5 * dp;
        float rItemH = Math.max(42 * dp, (H - 12 * dp - Math.max(0, sectors.size() - 1) * rGap) / Math.max(1, sectors.size()));
        if (rItemH > 62 * dp) rItemH = 62 * dp;
        float ry = 4 * dp - railScroll;
        c.save();
        c.clipRect(0, 0, sepX, H);
        for (int i = 0; i < sectors.size(); i++) {
            Sector s = sectors.get(i);
            boolean sel = i == secIdx;
            boolean down = i == pressedRail;
            RectF rr = new RectF(2 * dp, ry, railW - 6 * dp, ry + rItemH);
            if (rr.bottom >= 0 && rr.top <= H) {
                Metro.ncShape(path, rr.left, rr.top, rr.right, rr.bottom, 5 * dp, 1.5f * dp, rr.width() * 0.25f);
                if (sel || down) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor((s.col & 0x00FFFFFF) | (sel ? 0x26000000 : 0x18000000));
                    c.drawPath(path, p);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, (sel ? 1.5f : 0.9f) * dp));
                p.setColor(sel ? s.col : Metro.LINE);
                c.drawPath(path, p);
                if (sel) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(s.col);
                    c.drawRect(rr.left, rr.top + 6 * dp, rr.left + 2.5f * dp, rr.bottom - 6 * dp, p);
                }
                float midY = rr.centerY();
                tp.setTypeface(mono);
                tp.setTextSize(9.5f * sd);
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(sel ? Metro.TEXT : ("NEW".equals(s.id) ? HomeData.CYAN : Metro.SUB));
                c.drawText(s.code, rr.left + 8 * dp, midY - 2 * dp, tp);

                tp.setTextSize(8f * sd);
                tp.setColor(sel ? s.col : Metro.DIM);
                String cnt = s.apps.size() + ("NEW".equals(s.id) ? " NEW" : "");
                c.drawText(cnt, rr.left + 8 * dp, midY + 11 * dp, tp);
                railHits.add(new Object[]{new RectF(rr), i});
            }
            ry += rItemH + rGap;
        }
        c.restore();
        float totalRailH = sectors.size() * (rItemH + rGap) + 12 * dp;
        maxRailScroll = Math.max(0, totalRailH - H);

        // ---- RIGHT 76.5% LIVE 2-COL CARD PANE
        Sector sec = currentSector();
        if (sec == null) return;

        // Top sector header
        float headerH = 26 * dp;
        tp.setTypeface(mono); tp.setTextSize(9.5f * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(sec.col);
        c.drawText("// " + sec.name, gridX, 16 * dp, tp);
        tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Metro.DIM);
        c.drawText(sec.apps.size() + " APPS", W - 6 * dp, 16 * dp, tp);
        p.setStyle(Paint.Style.FILL); p.setColor(0x28FFFFFF);
        c.drawRect(gridX, headerH - 4 * dp, W - 6 * dp, headerH - 3 * dp, p);

        c.save();
        c.clipRect(gridX - 2 * dp, headerH, W, H);
        int cols = 2;
        float gap = 8 * dp;
        float cardW = (gridW - (cols - 1) * gap) / cols;
        float cardH = 96 * dp;
        float startY = headerH + 6 * dp - gridScroll;

        for (int i = 0; i < sec.apps.size(); i++) {
            HudLauncher.App a = sec.apps.get(i);
            int row = i / cols, colIdx = i % cols;
            float cx = gridX + colIdx * (cardW + gap);
            float cy = startY + row * (cardH + gap);
            if (cy + cardH < headerH || cy > H) continue;

            RectF cr = new RectF(cx, cy, cx + cardW, cy + cardH);
            boolean isDown = a == pressedApp;
            int badge = Link.badge(a.cn.getPackageName());
            boolean isNew = newPkgs.contains(a.cn.getPackageName());

            Metro.ncShape(path, cr.left, cr.top, cr.right, cr.bottom, 7 * dp, 1.5f * dp, cr.width() * 0.26f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(isDown ? ((sec.col & 0x00FFFFFF) | 0x33000000) : 0xFF000000);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, (isDown ? 1.6f : 1f) * dp));
            p.setColor(isDown ? sec.col : (badge > 0 ? HomeData.ORANGE : Metro.LINE));
            c.drawPath(path, p);

            // Large 44 dp crisp icon
            int icoSz = Math.round(44 * dp);
            int ix = Math.round(cr.centerX() - icoSz / 2f);
            int iy = Math.round(cr.top + 13 * dp);
            Bitmap bmp = l.icons.get(a.key);
            if (bmp == null) {
                l.loadIcon(a, null);
                p.setStyle(Paint.Style.STROKE); p.setColor(sec.col);
                c.drawRect(ix, iy, ix + icoSz, iy + icoSz, p);
                tp.setTypeface(mono); tp.setTextSize(14 * sd); tp.setTextAlign(Paint.Align.CENTER); tp.setColor(sec.col);
                c.drawText(Metro.sym(a.label), ix + icoSz / 2f, iy + icoSz * 0.65f, tp);
            } else if (!bmp.isRecycled()) {
                iconDst.set(ix, iy, ix + icoSz, iy + icoSz);
                c.drawBitmap(bmp, null, iconDst, bmpP);
            }

            // Unread badge or NEW cyan pip in top-right corner
            if (badge > 0) {
                tp.setTypeface(mono); tp.setTextSize(8.5f * sd); tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(HomeData.ORANGE);
                c.drawText(badge > 99 ? "99+" : String.valueOf(badge), cr.right - 6 * dp, cr.top + 14 * dp, tp);
            } else if (isNew && !"NEW".equals(sec.id)) {
                p.setStyle(Paint.Style.FILL); p.setColor(HomeData.CYAN);
                c.drawCircle(cr.right - 9 * dp, cr.top + 10 * dp, 3 * dp, p);
            }

            // Full readable label below icon
            tp.setTypeface(reg);
            tp.setTextSize(12.5f * sd);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setColor(Metro.TEXT);
            String ell = TextUtils.ellipsize(a.label, tp, cardW - 12 * dp, TextUtils.TruncateAt.END).toString();
            c.drawText(ell, cr.centerX(), cr.bottom - 12 * dp, tp);

            cardHits.add(new Object[]{new RectF(cr), a});
        }
        c.restore();

        int rows = (sec.apps.size() + cols - 1) / cols;
        float totalGridH = rows * (cardH + gap) + 36 * dp;
        maxGridScroll = Math.max(0, totalGridH - (H - headerH));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        float x = e.getX(), y = e.getY();
        float railW = getWidth() * 0.235f;

        if (a == MotionEvent.ACTION_DOWN) {
            if (PageSwipe.isEdge(e.getRawX(), getResources().getDisplayMetrics().widthPixels, dp)) return false;
            x0 = x; y0 = y; lastY = y;
            moved = false; longFired = false;
            pressedRail = -1; pressedApp = null;
            if (x < railW) {
                dragZone = 1;
                for (Object[] h : railHits) if (((RectF) h[0]).contains(x, y)) { pressedRail = (Integer) h[1]; break; }
            } else {
                dragZone = 2;
                for (Object[] h : cardHits) if (((RectF) h[0]).contains(x, y)) { pressedApp = (HudLauncher.App) h[1]; break; }
            }
            removeCallbacks(holdRun);
            postDelayed(holdRun, 450);
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE) {
            float dy = y - lastY;
            if (!moved && Math.hypot(x - x0, y - y0) > PageSwipe.TAP_SLOP_DP * dp) {
                moved = true;
                removeCallbacks(holdRun);
                pressedRail = -1;
                pressedApp = null;
            }
            if (moved) {
                if (dragZone == 1) {
                    railScroll = Math.max(0, Math.min(maxRailScroll, railScroll - dy));
                } else if (dragZone == 2) {
                    gridScroll = Math.max(0, Math.min(maxGridScroll, gridScroll - dy));
                }
                invalidate();
            }
            lastY = y;
            return true;
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(holdRun);
            pressedRail = -1; pressedApp = null; dragZone = 0;
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP) {
            removeCallbacks(holdRun);
            if (!moved && !longFired) {
                if (dragZone == 1 && pressedRail >= 0 && pressedRail < sectors.size()) {
                    secIdx = pressedRail;
                    gridScroll = 0;
                    MetroFx.haptic(this, MetroFx.TICK);
                } else if (dragZone == 2 && pressedApp != null) {
                    MetroFx.haptic(this, MetroFx.TICK);
                    l.launch(pressedApp);
                }
            }
            pressedRail = -1; pressedApp = null; dragZone = 0;
            invalidate();
            return true;
        }
        return true;
    }

    /** Long-press rail organiser: move sector up/down, hide/show, or reset default order */
    void openSectorMenu(final int idx) {
        if (idx < 0 || idx >= sectors.size()) return;
        final Sector sec = sectors.get(idx);
        if ("LOAD".equals(sec.id) || "FIND".equals(sec.id)) {
            Metro.toast(l, "System sector cannot be reordered");
            return;
        }
        final ArrayList<String> ord = orderedIds();
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();

        final int pos = ord.indexOf(sec.id);
        if (pos > 0) {
            labels.add("Move \"" + sec.code + "\" UP");
            acts.add(new Runnable() { public void run() {
                Collections.swap(ord, pos, pos - 1);
                saveOrder(ord);
                syncData(searchQ);
            } });
        }
        if (pos >= 0 && pos < ord.size() - 1) {
            labels.add("Move \"" + sec.code + "\" DOWN");
            acts.add(new Runnable() { public void run() {
                Collections.swap(ord, pos, pos + 1);
                saveOrder(ord);
                syncData(searchQ);
            } });
        }
        if (!"AZ".equals(sec.id) && !"HUD".equals(sec.id)) {
            labels.add("Hide sector \"" + sec.code + "\"");
            acts.add(new Runnable() { public void run() {
                String cur = Prefs.of(l).getString("cyberSecHidden", "");
                if (cur.indexOf("," + sec.id + ",") < 0) {
                    Prefs.of(l).edit().putString("cyberSecHidden", (cur.isEmpty() ? "," : cur) + sec.id + ",").apply();
                }
                syncData(searchQ);
            } });
        }
        if (!Prefs.of(l).getString("cyberSecHidden", "").isEmpty()) {
            labels.add("Show all hidden sectors");
            acts.add(new Runnable() { public void run() {
                Prefs.of(l).edit().remove("cyberSecHidden").apply();
                syncData(searchQ);
            } });
        }
        labels.add("Reset default sector order");
        acts.add(new Runnable() { public void run() {
            Prefs.of(l).edit().remove("cyberSecOrder").remove("cyberSecHidden").apply();
            syncData(searchQ);
        } });
        new Glass(l, true, null).list("Sector: " + sec.name, "ORGANISE RAIL", labels.toArray(new String[0]), -1, new Glass.Pick() {
            public void on(int w) { if (w >= 0 && w < acts.size()) acts.get(w).run(); }
        }).show();
    }

    private void saveOrder(ArrayList<String> ord) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ord.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(ord.get(i));
        }
        Prefs.of(l).edit().putString("cyberSecOrder", sb.toString()).apply();
    }
}
