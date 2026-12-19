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
import android.os.SystemClock;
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
    final ArrayList<Object[]> inlineHits = new ArrayList<Object[]>(); // {RectF, Integer actionIdx}

    // inline card quick-action strip (opened on 450 ms long-press)
    HudLauncher.App inlineApp;
    final RectF inlineAnchor = new RectF();
    long inlineAnimAt;
    private static final String[] INLINE_LABELS = {"RULES", "PRIV", "INFO", "HIDE", "MORE \u203a"};

    // touch state
    int dragZone;             // 0 none, 1 rail, 2 grid, 3 inline bar
    float x0, y0, lastY;
    boolean moved, longFired, railScrubbed;
    int pressedRail = -1;
    HudLauncher.App pressedApp;

    // Cyberdeck animation clocks (uptimeMillis; 0 = inactive)
    long openAnimAt;                  // staggered rail + card boot cascade & vertical cyan scanline
    long switchAnimAt;                // sector switch slide + horizontal scanline + chromatic header glitch
    int switchDir;                    // -1 up, +1 down, 0 search/filter pulse
    int prevSecIdx = -1;              // for smooth rail indicator glide
    long holdStartAt;                 // 450 ms press charge bar along card/rail bottom edge
    long holdFlashAt;                 // 180 ms accent shockwave when long-press triggers
    HudLauncher.App holdFlashApp;
    long launchAnimAt;                // 95 ms target-lock reticle snap before launching app
    HudLauncher.App launchApp;
    final Runnable launchRun = new Runnable() {
        public void run() {
            HudLauncher.App target = launchApp;
            launchApp = null;
            launchAnimAt = 0;
            if (target != null) l.launch(target);
            invalidate();
        }
    };

    private static final float OPEN_DUR = 320f;
    private static final float SWITCH_DUR = 210f;
    private static final float HOLD_DUR = 450f;
    private static final float FLASH_DUR = 180f;
    private static final float LAUNCH_DUR = 95f;
    private static final char[] GLITCH_HEX = "0123456789ABCDEF/#>_".toCharArray();

    private static float easeOutCubic(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    private static int withAlpha(int col, int alpha) {
        return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }

    /** Triggers full Cyberdeck boot-cascade animation when drawer opens */
    void playOpenAnim() {
        removeCallbacks(launchRun);
        launchApp = null;
        launchAnimAt = 0;
        inlineApp = null;
        if (Metro.calm) {
            openAnimAt = 0;
            switchAnimAt = 0;
            invalidate();
            return;
        }
        openAnimAt = SystemClock.uptimeMillis();
        switchAnimAt = 0;
        postInvalidateOnAnimation();
    }

    /** Triggers sector-switch card slide */
    void playSectorSwitch(int fromIdx, int toIdx) {
        inlineApp = null;
        if (Metro.calm) {
            switchAnimAt = 0;
            invalidate();
            return;
        }
        prevSecIdx = fromIdx;
        switchDir = Integer.compare(toIdx, fromIdx);
        switchAnimAt = SystemClock.uptimeMillis();
        postInvalidateOnAnimation();
    }

    final Runnable holdRun = new Runnable() {
        public void run() {
            if (moved) return;
            if (dragZone == 2 && pressedApp != null) {
                longFired = true;
                holdStartAt = 0;
                holdFlashApp = pressedApp;
                holdFlashAt = Metro.calm ? 0 : SystemClock.uptimeMillis();
                inlineApp = pressedApp;
                inlineAnimAt = Metro.calm ? 0 : SystemClock.uptimeMillis();
                inlineAnchor.setEmpty();
                for (Object[] h : cardHits) {
                    if (h[1] == pressedApp) { inlineAnchor.set((RectF) h[0]); break; }
                }
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                pressedApp = null;
                invalidate();
            } else if (dragZone == 1 && pressedRail >= 0 && pressedRail < sectors.size() && searchQ.isEmpty()) {
                longFired = true;
                holdStartAt = 0;
                inlineApp = null;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                openSectorMenu(pressedRail);
                pressedRail = -1;
                invalidate();
            }
        }
    };

    private void runInlineAction(HudLauncher.App a, int actionIdx) {
        if (a == null) return;
        inlineApp = null;
        MetroFx.haptic(this, MetroFx.TICK);
        String pk = a.cn.getPackageName();
        switch (actionIdx) {
            case 0: // RULES
                AppRules.pick(l, a);
                break;
            case 1: // PRIV
                AppInspectAct.open(l, pk);
                break;
            case 2: // INFO
                try { l.la.startAppDetailsActivity(a.cn, a.user, null, null); } catch (Throwable ignored) { }
                break;
            case 3: // HIDE
                boolean hid = l.hidden(a);
                l.sp.edit().putBoolean("lh_" + a.key, !hid).apply();
                Metro.toast(l, (hid ? "Unhidden: " : "Hidden: ") + a.label);
                l.filter();
                break;
            default: // MORE
                l.appMenu(a);
                break;
        }
        invalidate();
    }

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
            case "PHOTO": return new String[]{"PHOTO", "PHOTO ASSIST"};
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
        String prevQ = searchQ;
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
            if (!searchQ.equals(prevQ) && !Metro.calm) {
                switchDir = 0;
                prevSecIdx = 0;
                switchAnimAt = SystemClock.uptimeMillis();
            }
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
            return lb.indexOf("x-t50") >= 0 || lb.indexOf("fuji") >= 0 || lb.indexOf("camera") >= 0 || lb.indexOf("photo assist") >= 0 || lb.indexOf("gallery") >= 0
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
        c.save();
        c.clipRect(0, 0, W, H);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000);
        c.drawRect(0, 0, W, H, p);
        railHits.clear();
        cardHits.clear();
        inlineHits.clear();

        if (sectors.isEmpty()) {
            tp.setTypeface(mono); tp.setTextSize(12 * sd); tp.setColor(Metro.DIM); tp.setTextAlign(Paint.Align.CENTER);
            c.drawText("NO MATCHING APPS", W / 2f, H / 2f, tp);
            c.restore();
            return;
        }

        long nowUp = SystemClock.uptimeMillis();
        boolean keepAnimating = false;

        // Evaluate active Cyberdeck animation phases
        float openMs = (!Metro.calm && openAnimAt > 0) ? (nowUp - openAnimAt) : -1f;
        if (openMs >= 0f && openMs < OPEN_DUR + 200f) {
            keepAnimating = true;
        } else {
            openAnimAt = 0;
            openMs = -1f;
        }

        float switchMs = (!Metro.calm && switchAnimAt > 0) ? (nowUp - switchAnimAt) : -1f;
        float switchT = 1f;
        if (switchMs >= 0f && switchMs < SWITCH_DUR) {
            switchT = easeOutCubic(switchMs / SWITCH_DUR);
            keepAnimating = true;
        } else {
            switchAnimAt = 0;
            switchMs = -1f;
        }

        float holdFrac = 0f;
        if (!Metro.calm && holdStartAt > 0 && !moved && !longFired && (pressedApp != null || pressedRail >= 0)) {
            holdFrac = Math.min(1f, (nowUp - holdStartAt) / HOLD_DUR);
            keepAnimating = true;
        }

        float flashT = -1f;
        if (!Metro.calm && holdFlashAt > 0 && holdFlashApp != null) {
            float fm = nowUp - holdFlashAt;
            if (fm < FLASH_DUR) {
                flashT = fm / FLASH_DUR;
                keepAnimating = true;
            } else {
                holdFlashAt = 0;
                holdFlashApp = null;
            }
        }

        float launchT = -1f;
        if (!Metro.calm && launchAnimAt > 0 && launchApp != null) {
            float lm = nowUp - launchAnimAt;
            if (lm < LAUNCH_DUR + 40f) {
                launchT = easeOutCubic(Math.min(1f, lm / LAUNCH_DUR));
                keepAnimating = true;
            }
        }

        float railW = Math.round(W * 0.22f);
        float sepX = railW;
        float gridX = sepX + 6 * dp;
        float gridW = W - gridX - 2 * dp;

        // Vertical divider line between Sector Rail and Card Pane
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        c.drawRect(sepX, 2 * dp, sepX + Math.max(1, dp), H - 4 * dp, p);

        // ---- LEFT 22% SECTOR RAIL (fills 100% of vertical height edge-to-edge)
        float rGap = 4 * dp;
        float rItemH = Math.max(40 * dp, (H - 4 * dp - Math.max(0, sectors.size() - 1) * rGap) / Math.max(1, sectors.size()));
        float ry = 2 * dp - railScroll;
        c.save();
        c.clipRect(0, 0, sepX, H);
        for (int i = 0; i < sectors.size(); i++) {
            Sector s = sectors.get(i);
            boolean sel = i == secIdx;
            boolean down = i == pressedRail;

            // Staggered boot cascade on open
            float railAlpha = 1f;
            float railDx = 0f;
            if (openMs >= 0f) {
                float rt = (openMs - i * 16f) / 200f;
                if (rt <= 0f) {
                    railAlpha = 0f;
                    railDx = -18 * dp;
                } else if (rt < 1f) {
                    float e = easeOutCubic(rt);
                    railAlpha = e;
                    railDx = (1f - e) * (-18 * dp);
                }
            }

            RectF rr = new RectF(railDx, ry, railW - 5 * dp + railDx, ry + rItemH);
            if (rr.bottom >= 0 && rr.top <= H && railAlpha > 0.01f) {
                int aFill = Math.round((sel ? 0x26 : 0x18) * railAlpha);
                int aFull = Math.round(255 * railAlpha);
                Metro.ncShape(path, rr.left, rr.top, rr.right, rr.bottom, 5 * dp, 1.5f * dp, rr.width() * 0.25f);
                if (sel || down) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(withAlpha(s.col, aFill));
                    c.drawPath(path, p);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1, (sel ? 1.5f : 0.9f) * dp));
                p.setColor(withAlpha(sel ? s.col : Metro.LINE, aFull));
                c.drawPath(path, p);

                // Hold-to-organise charge bar on rail sector
                if (down && holdFrac > 0.05f && searchQ.isEmpty()) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(withAlpha(s.col, 210));
                    c.drawRect(rr.left + 2 * dp, rr.bottom - 2.5f * dp, rr.left + 2 * dp + (rr.width() - 4 * dp) * holdFrac, rr.bottom - 0.5f * dp, p);
                }

                float midY = rr.centerY();
                tp.setTypeface(mono);
                tp.setTextSize(10 * sd);
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(withAlpha(sel ? Metro.BRIGHT : ("NEW".equals(s.id) ? HomeData.CYAN : 0xFF4B5478), aFull));
                c.drawText(s.code, rr.left + 8 * dp, midY - 2 * dp, tp);

                tp.setTextSize(10 * sd);
                String cnt = s.apps.size() + ("NEW".equals(s.id) ? " NEW" : "");
                if (sel) {
                    float cw = tp.measureText(cnt) + 8 * dp;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(Math.max(1, 0.9f * dp));
                    p.setColor(withAlpha(s.col, Math.round(180 * railAlpha)));
                    c.drawRect(rr.left + 7 * dp, midY + 3 * dp, rr.left + 7 * dp + cw, midY + 15 * dp, p);
                    tp.setColor(withAlpha(s.col, aFull));
                    c.drawText(cnt, rr.left + 11 * dp, midY + 12 * dp, tp);
                } else {
                    tp.setColor(withAlpha(0xFF3A425E, aFull));
                    c.drawText(cnt, rr.left + 8 * dp, midY + 11 * dp, tp);
                }
                railHits.add(new Object[]{new RectF(0, ry, railW - 5 * dp, ry + rItemH), i});
            }
            ry += rItemH + rGap;
        }

        // Gliding vertical accent indicator bar on active rail sector
        if (secIdx >= 0 && secIdx < sectors.size()) {
            Sector activeSec = sectors.get(secIdx);
            float targetY = 2 * dp - railScroll + secIdx * (rItemH + rGap);
            float barY = targetY;
            if (switchMs >= 0f && prevSecIdx >= 0 && prevSecIdx < sectors.size() && prevSecIdx != secIdx) {
                float fromY = 2 * dp - railScroll + prevSecIdx * (rItemH + rGap);
                barY = fromY + (targetY - fromY) * switchT;
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(activeSec.col);
            c.drawRect(0, barY + 6 * dp, 2.5f * dp, barY + rItemH - 6 * dp, p);
        }
        c.restore();
        float totalRailH = sectors.size() * (rItemH + rGap) + 12 * dp;
        maxRailScroll = Math.max(0, totalRailH - H);

        // ---- RIGHT 78% LIVE 3-COL CARD PANE
        Sector sec = currentSector();
        if (sec == null) {
            if (keepAnimating) postInvalidateOnAnimation();
            c.restore();
            return;
        }

        // Top sector header with subtle CP2077 chromatic glitch on open / sector switch
        float headerH = 26 * dp;
        String hdrText = "// " + sec.name;
        float glitchMs = openMs >= 0f ? openMs : switchMs;
        boolean glitching = glitchMs >= 0f && glitchMs < 150f;
        if (glitching) {
            float gAmt = (1f - glitchMs / 150f) * 2.5f * dp;
            String scr = hdrText;
            if (hdrText.length() > 5 && glitchMs < 95f) {
                int step = (int) (glitchMs / 24f);
                char[] ch = hdrText.toCharArray();
                for (int k = ch.length - 1; k >= Math.max(3, ch.length - 3); k--) {
                    ch[k] = GLITCH_HEX[(k * 7 + step * 5) % GLITCH_HEX.length];
                }
                scr = new String(ch);
            }
            tp.setTypeface(mono); tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.LEFT);
            tp.setColor(withAlpha(HomeData.RED, Math.round(135 * (1f - glitchMs / 150f))));
            c.drawText(scr, gridX - gAmt, 16 * dp, tp);
            tp.setColor(withAlpha(HomeData.CYAN, Math.round(165 * (1f - glitchMs / 150f))));
            c.drawText(scr, gridX + gAmt, 16 * dp, tp);
            tp.setColor(sec.col);
            c.drawText(scr, gridX, 16 * dp, tp);
        } else {
            tp.setTypeface(mono); tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(sec.col);
            c.drawText(hdrText, gridX, 16 * dp, tp);
        }
        tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Metro.DIM);
        c.drawText(sec.apps.size() + " APPS", W - 6 * dp, 16 * dp, tp);
        p.setStyle(Paint.Style.FILL); p.setColor(0x28FFFFFF);
        c.drawRect(gridX, headerH - 4 * dp, W - 6 * dp, headerH - 3 * dp, p);

        c.save();
        c.clipRect(gridX - 2 * dp, headerH, W, H);
        int cols = gridW >= 270 * dp ? 3 : 2;
        float gap = 6 * dp;
        float cardW = (gridW - (cols - 1) * gap) / cols;
        float cardH = 88 * dp;
        float switchDy = (switchMs >= 0f && switchDir != 0) ? (1f - switchT) * (switchDir * 18 * dp) : 0f;
        float startY = headerH + 4 * dp - gridScroll + switchDy;

        for (int i = 0; i < sec.apps.size(); i++) {
            HudLauncher.App a = sec.apps.get(i);
            int row = i / cols, colIdx = i % cols;
            float cx = gridX + colIdx * (cardW + gap);
            float cy = startY + row * (cardH + gap);
            if (cy + cardH < headerH || cy > H) continue;

            // Per-card materialisation (open cascade or sector switch)
            float cardAlpha = 1f;
            float cardScale = 1f;
            float cardDy = 0f;
            if (openMs >= 0f) {
                int capIdx = Math.min(i, 14);
                float ct = (openMs - capIdx * 14f) / 190f;
                if (ct <= 0f) {
                    cardAlpha = 0f;
                    cardScale = 0.90f;
                    cardDy = 14 * dp;
                } else if (ct < 1f) {
                    float e = easeOutCubic(ct);
                    cardAlpha = e;
                    cardScale = 0.90f + 0.10f * e;
                    cardDy = (1f - e) * 14 * dp;
                }
            } else if (switchMs >= 0f) {
                cardAlpha = 0.25f + 0.75f * switchT;
                cardScale = 0.96f + 0.04f * switchT;
            }
            if (cardAlpha <= 0.01f) continue;

            RectF cr = new RectF(cx, cy + cardDy, cx + cardW, cy + cardH + cardDy);
            boolean isDown = a == pressedApp;
            boolean isLaunching = a == launchApp && launchT >= 0f;
            boolean isFlashing = a == holdFlashApp && flashT >= 0f;
            int badge = Link.badge(a.cn.getPackageName());
            boolean isNew = newPkgs.contains(a.cn.getPackageName());
            int aFull = Math.round(255 * cardAlpha);

            c.save();
            if (cardScale < 0.999f || isLaunching) {
                float sc = isLaunching ? (1f - 0.03f * launchT) : cardScale;
                c.scale(sc, sc, cr.centerX(), cr.centerY());
            }

            Metro.ncShape(path, cr.left, cr.top, cr.right, cr.bottom, 7 * dp, 1.5f * dp, cr.width() * 0.26f);
            p.setStyle(Paint.Style.FILL);
            if (isLaunching) {
                p.setColor(withAlpha(sec.col, Math.round(65 + 75 * (1f - launchT))));
            } else if (isFlashing) {
                p.setColor(withAlpha(sec.col, Math.round(120 * (1f - flashT))));
            } else if (isDown) {
                p.setColor(withAlpha(sec.col, 0x33));
            } else {
                p.setColor(withAlpha(0xFF000000, aFull));
            }
            c.drawPath(path, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, ((isDown || isLaunching || isFlashing) ? 1.7f : 1f) * dp));
            int borderCol = (isDown || isLaunching || isFlashing) ? sec.col : (badge > 0 ? HomeData.ORANGE : 0xFF1E2538);
            p.setColor(withAlpha(borderCol, aFull));
            c.drawPath(path, p);

            // Subtle 1 dp top specular highlight + corner notch for unread/NEW cards (pure-#000000 interior)
            p.setStyle(Paint.Style.FILL);
            p.setColor(withAlpha((badge > 0 ? HomeData.ORANGE : (isNew ? HomeData.CYAN : sec.col)), Math.round((badge > 0 || isNew ? 160 : 55) * cardAlpha)));
            c.drawRect(cr.left + 2 * dp, cr.top + 0.5f * dp, cr.right - 9 * dp, cr.top + 1.5f * dp, p);

            // Large 44 dp crisp icon
            int icoSz = Math.round(44 * dp);
            int ix = Math.round(cr.centerX() - icoSz / 2f);
            int iy = Math.round(cr.top + 13 * dp);
            Bitmap bmp = l.icons.get(a.key);
            if (bmp == null) {
                l.loadIcon(a, null);
                p.setStyle(Paint.Style.STROKE); p.setColor(withAlpha(sec.col, aFull));
                c.drawRect(ix, iy, ix + icoSz, iy + icoSz, p);
                tp.setTypeface(mono); tp.setTextSize(14 * sd); tp.setTextAlign(Paint.Align.CENTER); tp.setColor(withAlpha(sec.col, aFull));
                c.drawText(Metro.sym(a.label), ix + icoSz / 2f, iy + icoSz * 0.65f, tp);
            } else if (!bmp.isRecycled()) {
                iconDst.set(ix, iy, ix + icoSz, iy + icoSz);
                bmpP.setAlpha(aFull);
                c.drawBitmap(bmp, null, iconDst, bmpP);
                bmpP.setAlpha(255);
            }

            // Unread badge or NEW cyan pip in top-right corner
            if (badge > 0) {
                tp.setTypeface(mono); tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(withAlpha(HomeData.ORANGE, aFull));
                c.drawText(badge > 99 ? "99+" : String.valueOf(badge), cr.right - 6 * dp, cr.top + 14 * dp, tp);
            } else if (isNew && !"NEW".equals(sec.id)) {
                p.setStyle(Paint.Style.FILL); p.setColor(withAlpha(HomeData.CYAN, aFull));
                c.drawCircle(cr.right - 9 * dp, cr.top + 10 * dp, 3 * dp, p);
            }

            // Full readable label below icon
            tp.setTypeface(reg);
            tp.setTextSize(11.5f * sd);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setColor(withAlpha(Metro.TEXT, aFull));
            String ell = TextUtils.ellipsize(a.label, tp, cardW - 8 * dp, TextUtils.TruncateAt.END).toString();
            c.drawText(ell, cr.centerX(), cr.bottom - 9 * dp, tp);

            // Long-press charge progress bar along bottom edge of card
            if (isDown && holdFrac > 0.05f) {
                float bw = (cr.width() - 6 * dp) * holdFrac;
                p.setStyle(Paint.Style.FILL);
                p.setColor(withAlpha(sec.col, 225));
                c.drawRect(cr.left + 3 * dp, cr.bottom - 3 * dp, cr.left + 3 * dp + bw, cr.bottom - 0.8f * dp, p);
                p.setColor(0xFFFFFFFF);
                c.drawRect(cr.left + 3 * dp + Math.max(0, bw - 4 * dp), cr.bottom - 3.5f * dp, cr.left + 3 * dp + bw, cr.bottom - 0.5f * dp, p);
            }

            // Tactical target-lock L-bracket reticle on app launch
            if (isLaunching) {
                float pad = (1f - launchT) * 7 * dp;
                float arm = 10 * dp;
                float lx = cr.left - pad, rx = cr.right + pad, ty = cr.top - pad, by = cr.bottom + pad;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.2f * dp);
                p.setColor(HomeData.CYAN);
                // top-left
                c.drawLine(lx, ty + arm, lx, ty, p); c.drawLine(lx, ty, lx + arm, ty, p);
                // top-right
                c.drawLine(rx - arm, ty, rx, ty, p); c.drawLine(rx, ty, rx, ty + arm, p);
                // bottom-left
                c.drawLine(lx, by - arm, lx, by, p); c.drawLine(lx, by, lx + arm, by, p);
                // bottom-right
                c.drawLine(rx - arm, by, rx, by, p); c.drawLine(rx, by, rx, by - arm, p);
            }

            c.restore();
            cardHits.add(new Object[]{new RectF(cx, cy, cx + cardW, cy + cardH), a});
        }

        c.restore();

        int rows = (sec.apps.size() + cols - 1) / cols;
        float totalGridH = rows * (cardH + gap) + 36 * dp;
        maxGridScroll = Math.max(0, totalGridH - (H - headerH));

        // ---- INLINE CARD QUICK-ACTION STRIP (anchored near held card)
        if (inlineApp != null && !inlineAnchor.isEmpty()) {
            float inT = 1f;
            if (!Metro.calm && inlineAnimAt > 0) {
                float im = nowUp - inlineAnimAt;
                if (im < 160f) {
                    inT = easeOutCubic(im / 160f);
                    keepAnimating = true;
                } else {
                    inlineAnimAt = 0;
                }
            }
            float barH = 44 * dp;
            float barL = gridX;
            float barR = W - 4 * dp;
            float barT = (inlineAnchor.bottom + 6 * dp + barH <= H - 4 * dp)
                    ? (inlineAnchor.bottom + 6 * dp)
                    : Math.max(headerH + 4 * dp, inlineAnchor.top - barH - 6 * dp);
            float barB = barT + barH;
            float dy = (1f - inT) * 8 * dp;
            int aBar = Math.round(255 * inT);

            c.save();
            c.translate(0, dy);
            Metro.ncShape(path, barL, barT, barR, barB, 7 * dp, 1.5f * dp, (barR - barL) * 0.14f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(withAlpha(0xFF000000, Math.round(255 * inT)));
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(withAlpha(sec.col, aBar));
            c.drawPath(path, p);

            // Title badge on top border
            float cellW = (barR - barL - 8 * dp) / INLINE_LABELS.length;
            tp.setTypeface(mono);
            tp.setTextSize(10 * sd);
            tp.setTextAlign(Paint.Align.CENTER);
            for (int k = 0; k < INLINE_LABELS.length; k++) {
                float xl = barL + 4 * dp + k * cellW;
                float xr = xl + cellW;
                if (k > 0) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(withAlpha(Metro.LINE, aBar));
                    c.drawRect(xl, barT + 10 * dp, xl + dp, barB - 10 * dp, p);
                }
                int col = (k == 4) ? sec.col : (k == 3 ? HomeData.RED : Metro.TEXT);
                tp.setColor(withAlpha(col, aBar));
                String lbl = (k == 3 && l.hidden(inlineApp)) ? "SHOW" : INLINE_LABELS[k];
                c.drawText(lbl, (xl + xr) / 2f, barT + barH * 0.58f, tp);
                inlineHits.add(new Object[]{new RectF(xl, barT, xr, barB), k});
            }
            c.restore();
        }

        if (keepAnimating) postInvalidateOnAnimation();
        c.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        float x = e.getX(), y = e.getY();
        float railW = getWidth() * 0.22f;

        if (a == MotionEvent.ACTION_DOWN) {
            if (PageSwipe.isEdge(e.getRawX(), getResources().getDisplayMetrics().widthPixels, dp)) return false;
            x0 = x; y0 = y; lastY = y;
            moved = false; longFired = false; railScrubbed = false;
            pressedRail = -1; pressedApp = null;

            // Check inline quick-action bar first if open
            if (inlineApp != null) {
                for (Object[] h : inlineHits) {
                    if (((RectF) h[0]).contains(x, y)) {
                        dragZone = 3;
                        runInlineAction(inlineApp, (Integer) h[1]);
                        return true;
                    }
                }
                // Tap outside inline bar dismisses it
                inlineApp = null;
                invalidate();
            }

            if (x < railW) {
                dragZone = 1;
                for (Object[] h : railHits) if (((RectF) h[0]).contains(x, y)) { pressedRail = (Integer) h[1]; break; }
            } else {
                dragZone = 2;
                for (Object[] h : cardHits) if (((RectF) h[0]).contains(x, y)) { pressedApp = (HudLauncher.App) h[1]; break; }
            }
            holdStartAt = (!Metro.calm && (pressedApp != null || (pressedRail >= 0 && searchQ.isEmpty())))
                    ? SystemClock.uptimeMillis() : 0;
            removeCallbacks(holdRun);
            postDelayed(holdRun, 450);
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_MOVE) {
            if (dragZone == 3) return true;
            float dy = y - lastY;
            if (!moved && Math.hypot(x - x0, y - y0) > PageSwipe.TAP_SLOP_DP * dp) {
                moved = true;
                holdStartAt = 0;
                removeCallbacks(holdRun);
                pressedRail = -1;
                pressedApp = null;
            }
            if (moved) {
                if (dragZone == 1) {
                    // Thumb-scrub live through sectors along the left rail
                    int hitIdx = -1;
                    for (Object[] h : railHits) {
                        RectF hr = (RectF) h[0];
                        if (y >= hr.top && y <= hr.bottom) { hitIdx = (Integer) h[1]; break; }
                    }
                    if (hitIdx >= 0 && hitIdx < sectors.size() && hitIdx != secIdx) {
                        int oldIdx = secIdx;
                        secIdx = hitIdx;
                        gridScroll = 0;
                        railScrubbed = true;
                        MetroFx.haptic(this, MetroFx.TICK);
                        playSectorSwitch(oldIdx, secIdx);
                    }
                    if (maxRailScroll > 1f) {
                        railScroll = Math.max(0, Math.min(maxRailScroll, railScroll - dy));
                    }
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
            holdStartAt = 0;
            pressedRail = -1; pressedApp = null; dragZone = 0; railScrubbed = false;
            invalidate();
            return true;
        }
        if (a == MotionEvent.ACTION_UP) {
            removeCallbacks(holdRun);
            holdStartAt = 0;
            if (dragZone == 3) { dragZone = 0; return true; }
            if (!moved && !longFired && !railScrubbed) {
                if (dragZone == 1 && pressedRail >= 0 && pressedRail < sectors.size()) {
                    int oldIdx = secIdx;
                    secIdx = pressedRail;
                    gridScroll = 0;
                    MetroFx.haptic(this, MetroFx.TICK);
                    if (oldIdx != secIdx) playSectorSwitch(oldIdx, secIdx);
                } else if (dragZone == 2 && pressedApp != null) {
                    MetroFx.haptic(this, MetroFx.TICK);
                    if (Metro.calm) {
                        l.launch(pressedApp);
                    } else {
                        removeCallbacks(launchRun);
                        launchApp = pressedApp;
                        launchAnimAt = SystemClock.uptimeMillis();
                        postDelayed(launchRun, (long) LAUNCH_DUR);
                    }
                }
            }
            pressedRail = -1; pressedApp = null; dragZone = 0; railScrubbed = false;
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
