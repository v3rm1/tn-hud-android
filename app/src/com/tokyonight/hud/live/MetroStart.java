package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The launcher's Metro start screen (pref lnLook = 1): a scrolling grid of live tiles over the HUD wallpaper.
 * Tiles: clock + weather, apps (unread count, latest notification peeking in on medium / wide tiles), aurora
 * (Kp, sparkline, Bz, clouds, next ISS pass), calendar (flips between the next two events), music, system, and
 * an add tile. Data comes from the wallpaper engine (HudBus.data) and from TN-HUD Link, both in this process.
 * Pinned tiles live in pref msTiles as "kind,size,appKey;..."; the colour mode in msTileMode (0 solid, 1 outline, 2 mono).
 */
final class MetroStart {
    static final int K_CLOCK = 0, K_APP = 1, K_AURORA = 2, K_CAL = 3, K_MUSIC = 4, K_SYS = 5, K_ADD = 6, K_PHOTOS = 9;
    static final int K_HACK = 50, K_DOC = 51, K_BD = 52;
    static final int K_WIDGET = 60, K_FEED = 61, K_SHELL = 62, K_THREAT = 63, K_GIGS = 64, K_PLACE = 65, K_MAP = 66;   // K_SHELL: a Termux command's output (key: the URL-encoded command)                // K_FEED: the newest notifications as gig cards                                // an Android app widget (MetroWidgets), key "id:look"          // Night City tiles (Cyber.java)
    // controls: tiles that act on the spot (a Samsung Clock timer, the ringer, speed dial, a counter, a checklist, Netwatch)
    static final int K_TIMER = 70, K_RINGER = 71, K_CONTACT = 72, K_COUNT = 73, K_CHECK = 74, K_NETW = 75;
    // dynamic: the situation tile (not pinned: it appears on top of start while a situation is on, pref msSitu), the
    // nearest stop's departures, and the Bluetooth devices with their batteries
    static final int K_SITU = 76, K_DEPART = 77, K_DEVS = 78, K_JOIN = 79, K_CHAT = 80;
    static final int K_BED = 81, K_CODE = 82, K_PARCEL = 83, K_RAIL = 84, K_DRY = 85, K_TRAVEL = 86;
    static final int K_LEAVE = 87, K_FLIGHT = 88, K_CHARGE = 89, K_UNANS = 90, K_GOLDEN = 91, K_WEEK = 92, K_FOCUS = 93, K_UNUSUAL = 94, K_AWAY = 95, K_ROUTINE = 96, K_GO = 97, K_NAV = 98, K_PATHS = 99, K_SLOT = 100, K_REMIND = 101, K_DELAY = 102, K_PARK = 103, K_TRIP = 104, K_LOAD = 105, K_FOCUSWIN = 106, K_SNOOP = 107, K_UPDATES = 108, K_ASK = 109, K_DEAD = 110, K_LOOPS = 111;   // now only, as above   // now only: found in notifications, the alarm, the forecast (Moments)   // join: a meeting link (key "url|title"); chat: a live conversation (key: its notification)
    static boolean multi(int k) { return k == K_CONTACT || k == K_COUNT || k == K_CHECK; }   // pinned more than once
    static final int S_SMALL = 0, S_MEDIUM = 1, S_WIDE = 2, S_LARGE = 3;
    // sky pivot (the HUD's sky data as tiles) and sys pivot (its device telemetry)
    static final int K_WIND = 10, K_BZ = 11, K_CLOUD = 12, K_XRAY = 13, K_DARK = 14, K_MOON = 15, K_METEOR = 16, K_ISS = 17, K_CSS = 18, K_TRAIN = 19, K_WX = 20;
    static final int K_BATT = 30, K_POWER = 31, K_TEMP = 32, K_RAM = 33, K_DISK = 34, K_NET = 35, K_BT = 36, K_UP = 37, K_THERM = 38, K_STEPS = 39, K_OS = 40;
    static final String[] PIVOTS = {"sys", "start", "sky"};
    static final int P_SYS = 0, P_START = 1, P_SKY = 2;

    static String kindName(int k) {
        switch (k) {
            case K_WIND: return "Solar wind"; case K_BZ: return "Bz"; case K_CLOUD: return "Cloud cover"; case K_XRAY: return "X-ray flares";
            case K_DARK: return "Darkness window"; case K_MOON: return "Moon phase"; case K_METEOR: return "Meteor shower";
            case K_WIDGET: return "Widget"; case K_FEED: return "Notification feed"; case K_SHELL: return "Termux shell";
            case K_THREAT: return "Alert level"; case K_GIGS: return "Task board"; case K_PLACE: return "Directions"; case K_MAP: return "Minimap";
            case K_HACK: return "Actions"; case K_DOC: return "Diagnostics"; case K_BD: return "Replay";
            case K_ISS: return "ISS pass"; case K_CSS: return "Tiangong pass"; case K_TRAIN: return "Starlink train"; case K_WX: return "Weather";
            case K_BATT: return "Battery"; case K_POWER: return "Power"; case K_TEMP: return "Battery temperature"; case K_RAM: return "Memory";
            case K_DISK: return "Storage"; case K_NET: return "Network"; case K_BT: return "Bluetooth"; case K_UP: return "Uptime";
            case K_THERM: return "Thermal"; case K_STEPS: return "Steps"; case K_OS: return "Android";
            case K_PHOTOS: return "Photos";
            case K_TIMER: return "Timer"; case K_RINGER: return "Ringer"; case K_CONTACT: return "Speed dial";
            case K_COUNT: return "Counter"; case K_CHECK: return "Checklist"; case K_NETW: return "Network";
            case K_SITU: return "Now"; case K_DEPART: return "Departures"; case K_DEVS: return "Devices";
            case K_JOIN: return "Join meeting"; case K_CHAT: return "Conversation";
            case K_BED: return "Bedtime"; case K_CODE: return "Sign-in code"; case K_PARCEL: return "Parcel"; case K_RAIL: return "Ticket";
            case K_DRY: return "Dry spell"; case K_TRAVEL: return "Travel";
            case K_LEAVE: return "Leave now"; case K_FLIGHT: return "Flight"; case K_CHARGE: return "Charging";
            case K_UNANS: return "Unanswered"; case K_GOLDEN: return "Golden hour"; case K_WEEK: return "Week"; case K_FOCUS: return "Focus"; case K_UNUSUAL: return "Unusual use"; case K_AWAY: return "While away"; case K_ROUTINE: return "Quiet routine"; case K_GO: return "Go home / to work"; case K_NAV: return "Arrival"; case K_PATHS: return "Paths"; case K_SLOT: return "Free slot"; case K_REMIND: return "Reminder here"; case K_DELAY: return "Delay";
            case K_PARK: return "Parked car"; case K_TRIP: return "Trip"; case K_LOAD: return "Meeting load"; case K_FOCUSWIN: return "Focus window";
            case K_SNOOP: return "Privacy"; case K_UPDATES: return "Updates"; case K_ASK: return "Teach"; case K_DEAD: return "Signal ahead"; case K_LOOPS: return "Quick checks";
            default: return k >= 0 && k < KIND_NAME.length ? KIND_NAME[k] : "Tile";
        }
    }

    static final int[] WIDGETS = {K_DEPART, K_DEVS, K_TIMER, K_RINGER, K_CONTACT, K_COUNT, K_CHECK, K_NETW, K_PHOTOS, K_FEED, K_SHELL, K_GIGS, K_THREAT, K_PLACE, K_MAP, K_HACK, K_WX, K_ISS, K_DARK, K_MOON, K_CLOUD, K_WIND, K_BZ, K_XRAY, K_METEOR, K_CSS, K_TRAIN,
            K_BATT, K_POWER, K_TEMP, K_RAM, K_DISK, K_NET, K_BT, K_UP, K_THERM, K_STEPS, K_OS};
    static final String[] KIND_NAME = {"Clock + weather", "App", "Aurora", "Calendar", "Music", "System"};

    static final class Tile {
        int kind, size; String key;
        float conf = 1;                                           // how sure now is about this tile (Features.confidence)
        final RectF r = new RectF();
        boolean back; long flipAt;                                // the detail face (tap the cut corner), and when it last turned
        Tile orig; boolean guest; RectF from;                     // auto-arrange: the saved tile behind a copy, a visitor from elsewhere, where it slides from
        ArrayList<Tile> stack;                                    // more tiles stacked under this one (swipe sideways to cycle)
        int face; int faceFrom = -1, faceDir; long faceAt;        // which one shows (0 = this), and the slide between them
        long bornAt;                                              // "now": when it arrived or moved (a faint edge for a few seconds)
        Tile owner() { return orig != null ? orig : this; }
        int faces() { return 1 + (owner().stack == null ? 0 : owner().stack.size()); }
        /** the tile on top of the stack now (drawn in this tile's place) */
        Tile top() { Tile o = owner(); int f = o.face % faces(); if (f == 0) return this; Tile t = o.stack.get(f - 1); t.r.set(r); return t; }
        Tile(int kind, int size, String key) { this.kind = kind; this.size = size; this.key = key; }
        int w() { return size == S_SMALL ? 1 : size == S_MEDIUM ? 2 : 4; }
        int h() { return size == S_SMALL ? 1 : size == S_LARGE ? 4 : 2; }
    }

    final HudLauncher l;
    final SharedPreferences sp;
    final float dp, sd;
    final FrameLayout view;
    final StartScroll scroll;
    final Grid grid;
    final TextView sub;
    LinearLayout head;
    android.widget.ImageView ghost;
    TextView hint;
    final ArrayList<Tile> tiles = new ArrayList<Tile>();
    final ArrayList<Tile> skyTiles = new ArrayList<Tile>(), sysTiles = new ArrayList<Tile>();
    int page = P_START;                                           // sys | start | sky
    final TextView[] pivots = new TextView[12];
    // pivots: sys (a sheet), start, sky, then the user's own pivots (pref msPivots, "name,name"; tiles in msPv_<name>)
    final ArrayList<String> pivotNames = new ArrayList<String>();
    final java.util.HashMap<String, ArrayList<Tile>> extraTiles = new java.util.HashMap<String, ArrayList<Tile>>();   // your pivots' tiles, by name
    // start's tabs (pref msTabs, "home|work"; tab 0's tiles in msTiles, tab k's in msTiles_k; msTab = the open one)
    final ArrayList<String> tabNames = new ArrayList<String>();
    int tab;
    LinearLayout tabStrip;

    int lastPage() { return Math.max(P_START, pivotNames.size() - 1); }
    /** sky can sit anywhere after start, like your own pivots */
    int skyPage() { int i = pivotNames.indexOf("sky"); return i < 0 ? P_SKY : i; }
    boolean isSky(int p) { return p == skyPage(); }
    boolean isOwn(int p) { return p > P_START && !isSky(p); }
    String pivotName(int p) { return p >= 0 && p < pivotNames.size() ? pivotNames.get(p) : PIVOTS[Math.max(0, Math.min(2, p))]; }
    String tabKey() { return tab == 0 ? "msTiles" : "msTiles_" + tab; }

    // ---- auto-arrange (Morph, pref msMorph): the home tab as it fits right now
    ArrayList<Tile> morphed;
    long morphAt;
    /** frozen start still arranges itself (freezing stops edits: no tiles added, moved by hand or removed) */
    boolean morphing() { return page == P_START && tab == 0 && Morph.on(sp) && grid != null && grid.dragging == null; }
    /** the page as drawn: on the home tab, the suggestions first, then your own tiles exactly as you placed them */
    ArrayList<Tile> shown() { return cur(); }

    java.util.Set<String> pinnedSet() {
        java.util.HashSet<String> S = new java.util.HashSet<String>();
        for (String k : sp.getString("msPinned", "").split("\n")) if (!k.isEmpty()) S.add(k);
        return S;
    }

    void setPinned(Tile t, boolean on) {
        java.util.Set<String> S = pinnedSet();
        String k = Morph.key(t.orig != null ? t.orig : t);
        if (on) S.add(k); else S.remove(k);
        StringBuilder b = new StringBuilder(); for (String x : S) { if (b.length() > 0) b.append('\n'); b.append(x); }
        sp.edit().putString("msPinned", b.toString()).apply();
        morph();
    }

    /** tiles that may visit the home tab: other tabs, sky and your pivots, and the dynamic tiles */
    ArrayList<Tile> guests() {
        ArrayList<Tile> G = new ArrayList<Tile>();
        for (int k = 1; k < tabNames.size(); k++) { ArrayList<Tile> L = new ArrayList<Tile>(); parse(sp.getString("msTiles_" + k, ""), L); G.addAll(L); }
        G.addAll(skyTiles);
        for (ArrayList<Tile> L : extraTiles.values()) G.addAll(L);
        G.add(new Tile(K_DEPART, S_WIDE, null)); G.add(new Tile(K_DEVS, S_MEDIUM, null));
        ArrayList<Tile> ok = new ArrayList<Tile>();
        for (Tile t : G) if (t.kind != K_WIDGET && t.kind != K_COUNT && t.kind != K_CHECK && t.kind != K_TIMER && t.kind != K_SHELL) ok.add(t);   // nothing whose state lives in its own tab
        return ok;
    }

    void morph() { recompose(); }

    // ---- "now" (Compose): the page is built for the moment and rebuilt as it changes
    final ArrayList<Tile> nowTiles = new ArrayList<Tile>();
    long composedAt;
    final Runnable recomposeR = new Runnable() { public void run() { recompose(); } };

    /** rebuild "now"; never under the finger (put off while a tile is held, dragged or was just touched) */
    void recomposeNow() { if (grid != null) grid.downAt = 0; nowTiles.clear(); recompose(); }

    ArrayList<Tile> prevNow = new ArrayList<Tile>();

    /** "What was here": the layout before the last change, for a minute (then the moment takes over again) */
    void showPrevious() {
        if (prevNow.isEmpty()) { Metro.toast(l, "Nothing changed yet"); return; }
        ArrayList<Tile> back = new ArrayList<Tile>();
        for (Tile t : prevNow) { Tile u = new Tile(t.kind, t.size, t.key); u.from = new RectF(t.r); back.add(u); }
        nowTiles.clear(); nowTiles.addAll(back);
        composedAt = SystemClock.uptimeMillis();                  // holds for a minute before the next rebuild
        morphAt = composedAt;
        grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate();
    }

    void refreshSub() { if (grid != null) refresh(); }

    /** your own pivots stay as you arranged them; their stacks show the tile that fits now (unless flipped in the last minute) */
    void ownFaces() {
        if (!isOwn(page)) return;
        HudRenderer.Data d = HudBus.data;
        String[] cx = Morph.ctx(l, d);
        int situ = grid == null ? 0 : grid.situNow;
        boolean changed = false;
        for (Tile t : cur()) {
            if (t.stack == null || t.stack.isEmpty() || SystemClock.uptimeMillis() - t.faceAt < 60000) continue;
            int best = 0; float bs = faceScore(t, d, situ, cx);
            for (int f = 0; f < t.stack.size(); f++) { float v = faceScore(t.stack.get(f), d, situ, cx); if (v > bs + 0.1f) { bs = v; best = f + 1; } }
            if (best != t.face) { t.faceFrom = t.face; t.face = best; t.faceDir = 1; t.faceAt = SystemClock.uptimeMillis() - 61000; changed = true; }
        }
        if (changed && grid != null) grid.invalidate();
    }

    float faceScore(Tile t, HudRenderer.Data d, int situ, String[] cx) {
        return (t.kind == K_APP ? 0.3f : Compose.rule(l, t.kind, d, situ, cx)) * 0.7f + 0.3f * Morph.usage(cx, Morph.key(t));
    }

    void recompose() {
        if (grid == null) return;
        ownFaces();
        long up = SystemClock.uptimeMillis();
        if (grid.dragging != null || grid.ctl != null || grid.stackT != null || grid.pressed != null || up - grid.downAt < 1500) {
            grid.removeCallbacks(recomposeR); grid.postDelayed(recomposeR, 1500); return;
        }
        if (up < peekUntil) return;                               // a peek is showing: it ends by itself
        flexOrder();
        composedAt = up;
        Places.track(l);                                          // arrivals and departures, for the rules
        prevNow = new ArrayList<Tile>(nowTiles);
        ArrayList<Tile> nw = Compose.build(this, HudBus.data, grid.situNow, nowTiles);
        if (Compose.cause != null && up - Compose.causeAt < 4000 && page == P_START) {   // name the change for a moment
            sub.setText("\u2192 " + Compose.cause);
            final String shown0 = Compose.cause;
            sub.postDelayed(new Runnable() { public void run() { if (shown0.equals(Compose.cause)) { Compose.cause = null; refreshSub(); } } }, 4000);
        }
        if (Compose.same(nw, nowTiles)) return;
        java.util.HashMap<String, RectF> was = new java.util.HashMap<String, RectF>();
        for (Tile t : nowTiles) if (t.r.width() > 0) was.put(Morph.key(t), new RectF(t.r));
        java.util.HashMap<String, Integer> wasSize = new java.util.HashMap<String, Integer>();
        for (Tile t : nowTiles) wasSize.put(Morph.key(t), t.size);
        for (Tile t : nw) t.from = was.get(Morph.key(t));
        nowTiles.clear(); nowTiles.addAll(nw);
        morphAt = up;
        if (page == P_START) { grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate(); }
        if (!was.isEmpty()) for (Tile t : nw) {                   // trace: what arrived, moved or changed size
            Integer z = wasSize.get(Morph.key(t));
            boolean moved = t.from != null && t.r.width() > 0 && (Math.abs(t.from.left - t.r.left) > dp || Math.abs(t.from.top - t.r.top) > dp);
            if (t.from == null || moved || (z != null && z != t.size)) t.bornAt = up;
        }
        quietLook();
    }

    /** quiet hours on now: the page dims */
    void quietLook() { if (grid != null) grid.setAlpha(page == P_START && Compose.quiet ? 0.7f : 1f); }

    // ---- peek: now as the rules see it an hour from now, for eight seconds
    long peekUntil;

    void peek() {
        if (grid == null) return;
        long up = SystemClock.uptimeMillis();
        ArrayList<Tile> nw;
        Compose.offset = 3600000L;
        try { nw = Compose.build(this, HudBus.data, 0, null); } finally { Compose.offset = 0; }
        java.util.HashMap<String, RectF> was = new java.util.HashMap<String, RectF>();
        for (Tile t : nowTiles) if (t.r.width() > 0) was.put(Morph.key(t), new RectF(t.r));
        for (Tile t : nw) t.from = was.get(Morph.key(t));
        nowTiles.clear(); nowTiles.addAll(nw);
        morphAt = up; composedAt = up; peekUntil = up + 8000;
        MetroFx.both(grid, MetroFx.SHEET);
        java.text.DateFormat tf = android.text.format.DateFormat.getTimeFormat(l);
        sub.setText("\u2192 in an hour \u00b7 " + tf.format(new java.util.Date(System.currentTimeMillis() + 3600000L)));
        grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate();
        grid.postDelayed(new Runnable() { public void run() { peekUntil = 0; recomposeNow(); refreshSub(); } }, 8000);
    }

    /** pull a tile off now: gone from this context for three hours, and it counts against it here */
    void awayTile(Tile t) {
        String key = Morph.key(t), cx0 = Morph.ctx(l, HudBus.data)[0];
        Compose.away.put(cx0 + "|" + key, System.currentTimeMillis() + 3 * 3600000L);
        Morph.record(l, "-" + key); Morph.record(l, "-" + key);
        Learn.tileNo(l, key, 2);
        MetroFx.both(grid, MetroFx.TICK);
        Metro.toast(l, "Off now here for a while \u00b7 hold a tile for more");
        recomposeNow();
    }

    /** your own pivots: tiles marked flexible (pref pvFlex) reorder among their flexible neighbours by how well they fit
     *  now; the rest stay put. Scores are rounded to tenths so near ties keep their order */
    void flexOrder() {
        if (!isOwn(page)) return;
        java.util.Set<String> fl = Compose.set(sp, "pvFlex");
        if (fl.isEmpty()) return;
        final ArrayList<Tile> L = cur();
        final HudRenderer.Data d = HudBus.data;
        final String[] cx = Morph.ctx(l, d);
        final int situ = grid.situNow;
        String pv = pivotName(page) + "\t";
        boolean changed = false;
        int i = 0;
        while (i < L.size()) {
            if (!fl.contains(pv + Morph.key(L.get(i)))) { i++; continue; }
            int j = i;
            while (j < L.size() && fl.contains(pv + Morph.key(L.get(j)))) j++;
            if (j - i > 1) {
                ArrayList<Tile> run = new ArrayList<Tile>(L.subList(i, j));
                final java.util.HashMap<Tile, Integer> sc = new java.util.HashMap<Tile, Integer>();
                for (Tile t : run) sc.put(t, Math.round(faceScore(t.top(), d, situ, cx) * 10));
                ArrayList<Tile> sorted = new ArrayList<Tile>(run);
                java.util.Collections.sort(sorted, new java.util.Comparator<Tile>() { public int compare(Tile a, Tile b) { return sc.get(b) - sc.get(a); } });
                if (!sorted.equals(run)) {
                    for (Tile t : run) { t.from = t.r.width() > 0 ? new RectF(t.r) : null; t.bornAt = SystemClock.uptimeMillis(); }
                    for (int k = 0; k < sorted.size(); k++) L.set(i + k, sorted.get(k));
                    changed = true;
                }
            }
            i = j;
        }
        if (changed) { morphAt = SystemClock.uptimeMillis(); grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate(); }
    }

    static boolean allowedSize(int kind, int size) {
        int[] allowed = kind == K_WIDGET || kind == K_FEED || kind == K_SHELL || kind == K_GIGS ? new int[]{S_MEDIUM, S_WIDE, S_LARGE}
                : kind == K_APP || kind >= K_WIND || kind == K_PHOTOS ? new int[]{S_SMALL, S_MEDIUM, S_WIDE}
                : kind == K_CAL || kind == K_MUSIC ? new int[]{S_MEDIUM, S_WIDE}
                : kind == K_SYS ? new int[]{S_SMALL} : new int[]{S_WIDE};
        for (int a : allowed) if (a == size) return true;
        return false;
    }

    ArrayList<Tile> cur() {
        if (isOwn(page) && extraTiles.containsKey(pivotName(page))) return extraTiles.get(pivotName(page));
        return page == P_START ? nowTiles : isSky(page) ? skyTiles : sysTiles;
    }

    void loadPivots() {
        pivotNames.clear(); extraTiles.clear();
        pivotNames.add("sys"); pivotNames.add("start");
        String order = sp.getString("msPivots", "");               // everything after start, in order; "sky" is one of them
        if (!(("," + order + ",").contains(",sky,"))) order = "sky" + (order.isEmpty() ? "" : "," + order);
        for (String n : order.split(",")) {
            n = n.trim().toLowerCase(Locale.getDefault());
            if (n.isEmpty() || pivotNames.contains(n) || pivotNames.size() >= pivots.length) continue;
            pivotNames.add(n);
            if (n.equals("sky")) continue;
            ArrayList<Tile> L = new ArrayList<Tile>();
            if (!parse(sp.getString("msPv_" + n, null), L)) template(n, L);
            extraTiles.put(n, L);
        }
        tabNames.clear();
        for (String n : sp.getString("msTabs", "home").split("\\|")) if (!n.trim().isEmpty()) tabNames.add(n.trim());
        if (tabNames.isEmpty()) tabNames.add("home");
        tab = Math.max(0, Math.min(tabNames.size() - 1, sp.getInt("msTab", 0)));
    }

    /** preset pivots: name and what it starts with */
    static final String[][] PRESETS = {
        {"media", "music and photos"}, {"time", "clock, calendar, weather"}, {"net", "actions, network, bluetooth"},
        {"comms", "your messaging apps and the notification feed"}, {"feed", "every notification as a card"},
        {"night", "aurora, darkness, moon, cloud, passes, meteors"}, {"power", "battery, power, heat, memory, storage"},
        {"fit", "steps, weather, daylight"}, {"focus", "clock, calendar, actions"}, {"tools", "actions, diagnostics, replay"},
        {"shell", "Termux tiles: weather and sysinfo output, actions"},
        {"travel", "maps, weather, transit and ride apps"}};

    /** a new pivot's first tiles, by name (presets above; any other name starts with a clock) */
    void template(String n, ArrayList<Tile> L) {
        if (n.contains("media") || n.contains("music") || n.contains("play")) { add(L, K_MUSIC, S_WIDE); add(L, K_PHOTOS, S_WIDE); }
        else if (n.contains("time") || n.contains("day") || n.contains("cal") || n.contains("agenda")) { add(L, K_CLOCK, S_WIDE); add(L, K_CAL, S_WIDE); add(L, K_WX, S_WIDE); }
        else if (n.contains("net") || n.contains("hack")) { add(L, K_HACK, S_MEDIUM); add(L, K_NET, S_WIDE); add(L, K_BT, S_MEDIUM); add(L, K_SHELL, S_WIDE); }
        else if (n.contains("shell") || n.contains("term")) {
            L.add(new Tile(K_SHELL, S_WIDE, null));
            try { L.add(new Tile(K_SHELL, S_LARGE, java.net.URLEncoder.encode(TermuxKit.byName("sysinfo")[2], "UTF-8"))); } catch (Exception ignored) { }
            add(L, K_HACK, S_MEDIUM); appTiles(L, "com.termux");
        }
        else if (n.contains("comm") || n.contains("chat") || n.contains("msg")) {
            appTiles(L, "com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging",
                    "com.facebook.orca", "com.discord", "com.slack", "com.microsoft.teams", "com.google.android.gm", "com.samsung.android.dialer", "com.google.android.dialer");
            add(L, K_FEED, S_WIDE);
        }
        else if (n.contains("feed") || n.contains("noti") || n.contains("task")) add(L, K_FEED, S_LARGE);
        else if (n.contains("night") || n.contains("sky") || n.contains("star")) {
            add(L, K_AURORA, S_WIDE); add(L, K_DARK, S_MEDIUM); add(L, K_MOON, S_MEDIUM); add(L, K_CLOUD, S_SMALL); add(L, K_ISS, S_SMALL);
            add(L, K_CSS, S_SMALL); add(L, K_METEOR, S_SMALL);
        }
        else if (n.contains("power") || n.contains("batt") || n.contains("device")) {
            add(L, K_BATT, S_MEDIUM); add(L, K_POWER, S_SMALL); add(L, K_TEMP, S_SMALL); add(L, K_THERM, S_SMALL); add(L, K_RAM, S_SMALL); add(L, K_DISK, S_WIDE);
        }
        else if (n.contains("fit") || n.contains("health") || n.contains("walk")) { add(L, K_STEPS, S_WIDE); add(L, K_WX, S_WIDE); add(L, K_DARK, S_MEDIUM); add(L, K_MOON, S_MEDIUM); }
        else if (n.contains("focus") || n.contains("work")) { add(L, K_CLOCK, S_WIDE); add(L, K_GIGS, S_WIDE); add(L, K_CAL, S_WIDE); add(L, K_HACK, S_MEDIUM); }
        else if (n.contains("tools") || n.contains("cyber")) { add(L, K_HACK, S_MEDIUM); add(L, K_DOC, S_MEDIUM); add(L, K_BD, S_WIDE); }
        else if (n.contains("travel") || n.contains("go") || n.contains("trip")) {
            add(L, K_WX, S_WIDE); add(L, K_MAP, S_MEDIUM); add(L, K_PLACE, S_MEDIUM); add(L, K_THREAT, S_MEDIUM);
            appTiles(L, "com.google.android.apps.maps", "com.waze", "net.osmand", "app.organicmaps", "com.ubercab", "com.bolt.client",
                    "no.ruter.app", "no.entur", "de.hafas.android.db", "de.db.navigator", "com.citymapper.app.release", "com.booking", "com.airbnb.android");
        }
        else add(L, K_CLOCK, S_MEDIUM);
    }

    /** installed apps from the list, as small tiles (at most 8) */
    void appTiles(ArrayList<Tile> L, String... pkgs) {
        int n = 0;
        for (String p : pkgs) {
            if (n >= 8) break;
            HudLauncher.App a = byPkg(p);
            if (a != null) { L.add(new Tile(K_APP, S_SMALL, a.key)); n++; }
        }
    }

    /** "Add a pivot": the presets, or a name of your own */
    void addPivot() {
        final ArrayList<String> names = new ArrayList<String>();
        ArrayList<String> rows = new ArrayList<String>();
        for (String[] pr : PRESETS) if (!pivotNames.contains(pr[0])) { names.add(pr[0]); rows.add(pr[0] + " \u00b7 " + pr[1]); }
        names.add(null); rows.add("a name of your own\u2026");
        l.glass().list("add a pivot", rows.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            String n = names.get(w);
            if (n != null) newPivot(n);
            else askName("new pivot", "", new NameCb() { public void on(String nm) { newPivot(nm); } });
        } }).show();
    }

    void newPivot(String n) {
        if (pivotNames.contains(n) || pivotNames.size() >= pivots.length) return;
        pivotNames.add(n); ArrayList<Tile> L = new ArrayList<Tile>(); template(n, L); extraTiles.put(n, L);
        sp.edit().putString("msPv_" + n, flat(L)).apply();
        savePivots(); fillHeader(); glowPivots();
        final int np = pivotNames.size() - 1;
        view.postDelayed(new Runnable() { public void run() { setPage(np); } }, 250);   // after the sheet has gone and the header laid out
    }

    void savePivots() {
        StringBuilder b = new StringBuilder();
        for (int i = 2; i < pivotNames.size(); i++) { if (b.length() > 0) b.append(','); b.append(pivotNames.get(i)); }
        StringBuilder t = new StringBuilder();
        for (String n : tabNames) { if (t.length() > 0) t.append('|'); t.append(n.replace("|", "/")); }
        sp.edit().putString("msPivots", b.toString()).putString("msTabs", t.toString()).putInt("msTab", tab).apply();
    }

    boolean headPlaced;

    boolean frozen() { return sp.getBoolean("msFrozen", false); }

    /** every pivot on the grid (start, sky, your own) takes new tiles through the + tile, unless start is frozen */
    boolean editable() { return page != P_SYS && page != P_START && !frozen(); }   // "now" builds itself: no + tile

    static void add(ArrayList<Tile> L, int kind, int size) { L.add(new Tile(kind, size, null)); }

    void buildPages() {
        loadPivots();
        if (parse(sp.getString("msSky", null), skyTiles) && parse(sp.getString("msSys", null), sysTiles)) return;
        skyTiles.clear(); sysTiles.clear();
        add(skyTiles, K_AURORA, S_WIDE); add(skyTiles, K_ISS, S_MEDIUM); add(skyTiles, K_WIND, S_SMALL); add(skyTiles, K_BZ, S_SMALL);
        add(skyTiles, K_CLOUD, S_SMALL); add(skyTiles, K_XRAY, S_SMALL); add(skyTiles, K_DARK, S_MEDIUM); add(skyTiles, K_MOON, S_MEDIUM);
        add(skyTiles, K_CSS, S_SMALL); add(skyTiles, K_TRAIN, S_SMALL); add(skyTiles, K_METEOR, S_MEDIUM); add(skyTiles, K_WX, S_WIDE);
        add(sysTiles, K_BATT, S_MEDIUM); add(sysTiles, K_POWER, S_SMALL); add(sysTiles, K_TEMP, S_SMALL); add(sysTiles, K_RAM, S_SMALL);
        add(sysTiles, K_DISK, S_SMALL); add(sysTiles, K_NET, S_WIDE); add(sysTiles, K_BT, S_MEDIUM); add(sysTiles, K_UP, S_SMALL);
        add(sysTiles, K_THERM, S_SMALL); add(sysTiles, K_STEPS, S_SMALL); add(sysTiles, K_OS, S_SMALL);
    }

    /** "kind,size,key;..." into L; false if there is nothing stored */
    boolean parse(String s, ArrayList<Tile> L) {
        if (s == null || s.length() == 0) return false;
        for (String e : s.split(";")) { Tile t = decode(e); if (t != null) L.add(t); }
        return !L.isEmpty();
    }

    /** "kind,size,key" with any stacked tiles after it, each behind a '^' */
    static String encode(Tile t) {
        StringBuilder b = new StringBuilder();
        b.append(t.kind).append(',').append(t.size).append(',').append(t.key == null ? "" : t.key);
        if (t.stack != null) for (Tile u : t.stack) b.append('^').append(u.kind).append(',').append(u.size).append(',').append(u.key == null ? "" : u.key);
        return b.toString();
    }

    static Tile decode(String e) {
        Tile base = null;
        for (String part : e.split("\\^")) {
            String[] f = part.split(",", 3);
            if (f.length < 2) continue;
            try {
                Tile t = new Tile(Integer.parseInt(f[0]), Integer.parseInt(f[1]), f.length > 2 && f[2].length() > 0 ? f[2] : null);
                if (base == null) base = t;
                else { if (base.stack == null) base.stack = new ArrayList<Tile>(); base.stack.add(t); }
            } catch (NumberFormatException ignored) { }
        }
        return base;
    }

    static String flat(ArrayList<Tile> L) {
        StringBuilder b = new StringBuilder();
        for (Tile t : L) { if (b.length() > 0) b.append(';'); b.append(encode(t)); }
        return b.toString();
    }

    /** saves whichever page was edited */
    void saveCur() {
        if (page == P_START) return;                              // "now" is built, not saved
        else if (isOwn(page)) sp.edit().putString("msPv_" + pivotName(page), flat(cur())).apply();
        else sp.edit().putString(isSky(page) ? "msSky" : "msSys", flat(cur())).apply();
    }

    /** switch pivot (pivot tap, back / home): the panorama slide below, starting from rest */
    void setPage(int pg) { setPage(pg, 0); }

    /** switch pivot, panorama style: the page you leave slides off with the finger while the next one slides in beside
     *  it, and the header follows more slowly (parallax). No fades, no flashes. offset: where a drag left the content. */
    void setPage(int pg, float offset) {
        pg = Math.max(P_SYS, Math.min(lastPage(), pg));
        if (pg == P_SYS) { springBack(); openSys(); return; }        // sys is a side sheet over start, not a page
        if (sysOpen) closeSys();
        if (pg == page) { springBack(); return; }
        Metro.wipe(view);                                         // a scanline sweep with every pivot change
        final int dir = pg > page ? 1 : -1;
        final float w = view.getWidth() > 0 ? view.getWidth() : l.getResources().getDisplayMetrics().widthPixels;
        final android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(1.8f);
        long dur = Math.max(180, Math.round(320 * (1 - Math.abs(offset) / w)));
        // panorama: the page being left and the one arriving are both drawn live by the grid, side by side, moving as one
        // strip from where the finger let go (no snapshot, no second view); the neon glow pauses while they move
        grid.leaving = new ArrayList<Tile>(cur());
        grid.slideDir = dir; grid.slideW = w; grid.slideFrom = offset; grid.slideP = 0;
        grid.decFrom = SystemClock.uptimeMillis();                 // the arriving pivot's text decodes in
        page = pg;
        MetroFx.both(grid, MetroFx.SWEEP);
        glowPivots();
        hintText();
        placeHeader(true);
        refresh();
        scroll.smoothScrollTo(0, 0);
        grid.animate().cancel();
        grid.setTranslationX(0);
        if (slideAnim != null) slideAnim.cancel();
        slideAnim = android.animation.ValueAnimator.ofFloat(0, 1);
        slideAnim.setDuration(dur);
        slideAnim.setInterpolator(dec);
        slideAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator a) { grid.slideP = (Float) a.getAnimatedValue(); grid.invalidate(); }
        });
        slideAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { grid.leaving = null; grid.slideP = 1; grid.invalidate(); }
        });
        slideAnim.start();
        sub.setTranslationX(dir * w * 0.5f + offset * 0.8f);
        sub.animate().translationX(0).setDuration(dur + 60).setInterpolator(dec).start();
        compass(startOn && has(K_MAP));
    }

    android.animation.ValueAnimator slideAnim;

    /** header position for a page */
    float headTx(int pg) { return pivots[pg] == null || pg == P_SYS ? 0 : -(pivots[pg].getLeft() - px(56)); }

    /** finger tracking: the content follows the drag; past the last page it only stretches a little */
    void drag(float dx) {
        if (dx > 0 && page == P_START) { sysProgress(dx / sysWidth()); return; }   // the sys sheet follows the finger
        boolean edge = dx < 0 && page == lastPage();
        float d = edge ? dx * 0.3f : dx;
        grid.setTranslationX(d);
        sub.setTranslationX(d * 0.8f);
        head.setTranslationX(headTx(page) + d * 0.4f);
    }

    void springBack() {
        android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(2f);
        grid.animate().translationX(0).setDuration(220).setInterpolator(dec).start();
        sub.animate().translationX(0).setDuration(220).setInterpolator(dec).start();
        head.animate().translationX(headTx(page)).setDuration(260).setInterpolator(dec).start();
    }

    void hintText() {
        if (hint == null) return;
        quietLook();
        if (page == P_SYS) hint.setText("\u2190 start   \u21e3 panel");
        else hint.setText((page < lastPage() ? "\u2190 " + pivotName(page + 1) + "   " : "") + "\u2192 " + (page == P_START ? "sys" : pivotName(page - 1)) + "   \u21e3 panel");
        paintTabs();
    }

    void glowPivots() {
        paintTabs();                                               // the strip follows the page
        boolean cy = sp.getBoolean("msCyber", true);
        for (int i = 0; i < pivots.length; i++) {
            if (pivots[i] == null) continue;
            pivots[i].setTextColor(i == page ? Metro.TEXT : Metro.LINE);
            if (i == page && cy) pivots[i].setShadowLayer(9 * dp, 0, 0, Metro.accent(0x88)); else pivots[i].setShadowLayer(0, 0, 0, 0);
        }
    }

    /** header position for the active pivot (the pivot before it peeks in from the left) */
    /** the pivot titles: sys · start · sky · the user's own */
    void fillHeader() {
        head.removeAllViews();
        for (int i = 0; i < pivots.length; i++) pivots[i] = null;
        for (int i = 0; i < pivotNames.size(); i++) {
            if (i == P_SYS) continue;                              // sys is the left side sheet, not a pivot: swipe right on now
            final int pg = i;
            TextView pv = l.ctv((i == P_START ? "" : " \u00B7 ") + ("start".equals(pivotNames.get(i)) ? "now" : pivotNames.get(i)), 66, i == page ? Metro.TEXT : Metro.LINE, MetroShade.condL);
            pv.setLetterSpacing(-0.02f);
            pv.setSingleLine(true);
            pv.setContentDescription(pivotNames.get(i));
            pv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (pg == P_START && page == P_START) peek();             // tap "now" while on it: a peek an hour ahead
                else setPage(pg);
            } });
            pv.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {   // the held pivot's own menu
                v.performHapticFeedback(0);
                if (pg != page && pg != P_SYS) setPage(pg);
                startMenu(); return true; } });
            pivots[i] = pv;
            head.addView(pv);                                      // header wider than the screen: a panorama
        }
    }

    /** start's tab strip: lowercase names, the open one bright with an accent underline */
    /** the header names the pivots; no second strip under it */
    void paintTabs() {
        if (tabStrip != null) ((View) tabStrip.getParent()).setVisibility(View.GONE);
    }

    void switchTab(int k) {
        if (k == tab) return;
        manualAt = System.currentTimeMillis();
        tab = k;
        sp.edit().putInt("msTab", k).apply();
        load();
        MetroFx.both(grid, MetroFx.SWEEP);
        refresh();
        grid.turnstileIn();
        paintTabs();
    }

    /** a name from the keyboard, in a Metro sheet */
    void askName(String head, String start, final NameCb cb) {
        Glass g = l.glass();
        final android.widget.EditText e = g.field(start);
        e.setSingleLine(true);
        android.app.Dialog dlg = g.sheet(head, g.padded(e), new String[]{"cancel", "ok"}, new Glass.Pick() { public void on(int w) {
            String n = e.getText().toString().trim().toLowerCase(Locale.getDefault()).replace(",", " ").replace("|", " ");
            if (w == 1 && !n.isEmpty()) cb.on(n);
        } });
        if (dlg.getWindow() != null) dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        e.requestFocus();
        dlg.show();
    }
    interface NameCb { void on(String name); }

    void placeHeader(boolean animate) {
        if (pivots[page] == null) return;
        float tx = headTx(page);
        if (animate) head.animate().translationX(tx).setDuration(460).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        else head.setTranslationX(tx);
    }
    boolean loaded;

    static volatile MetroStart self;
    Topo.Home topoBg;                                              // the terrain, faint, behind the tiles
    /** while start shows: its background redrawn 4 times a second when something on the map moves */
    final Runnable topoTick = new Runnable() { public void run() {
        if (view == null) return;
        if (view.isShown() && sp.getBoolean("msTopoHome", true) && Topo.moving()) view.invalidate();
        view.postDelayed(this, 250);
    } };                              // the start screen, for the now page's rules (to-dos)

    MetroStart(HudLauncher launcher) {
        self = this;
        l = launcher;
        sp = l.sp;
        dp = l.dp;
        sd = l.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(l);

        view = new FrameLayout(l);
        view.setBackground(topoBg != null ? topoBg : (topoBg = new Topo.Home(l)));
        view.post(topoTick);                                      // the map's moving parts
        view.setFitsSystemWindows(true);

        scroll = new StartScroll(l);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout col = new LinearLayout(l);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), 0, px(16), px(128));                  // room for the footer: hint, search bar, apps arrow

        head = new LinearLayout(l);
        head.setGravity(Gravity.BOTTOM);
        if (pivotNames.isEmpty()) loadPivots();
        fillHeader();
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.leftMargin = -px(2); hl.topMargin = px(6);
        hl.width = px(3000); hl.rightMargin = -px(3000);           // let the pivots run past the right edge
        col.addView(head, hl);
        head.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int a, int b, int c, int d, int e, int f, int g, int h) { if (!headPlaced && pivots[page].getLeft() > 0) { headPlaced = true; placeHeader(false); } }
        });
        sub = l.tv("", 11, Metro.DIM);
        sub.setPadding(0, px(4), 0, px(12));
        col.addView(sub);
        tabStrip = new LinearLayout(l);                            // start's tabs, when there is more than one
        tabStrip.setPadding(0, 0, 0, px(10));
        android.widget.HorizontalScrollView ts = new android.widget.HorizontalScrollView(l);
        ts.setHorizontalScrollBarEnabled(false);
        ts.addView(tabStrip);
        col.addView(ts);
        buildPages();
        glowPivots();
        grid = new Grid(l);
        FrameLayout gridBox = new FrameLayout(l);                   // the grid, and the image of the page being left
        gridBox.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ghost = new android.widget.ImageView(l);
        ghost.setScaleType(android.widget.ImageView.ScaleType.MATRIX);
        ghost.setVisibility(View.GONE);
        gridBox.addView(ghost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        gridBox.setClipChildren(false);
        widgets = new MetroWidgets(this, gridBox);                 // Android widgets over their tiles
        col.addView(gridBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(col);
        view.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- bottom: hint and the round "all apps" arrow, over a fade to black
        // ---- footer, within thumb reach: the hint, then the search bar and the round "all apps" arrow, over a fade to black
        LinearLayout foot = new LinearLayout(l);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.BOTTOM);
        foot.setPadding(px(16), px(26), px(16), px(10));
        foot.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() { public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
            int b = in.getSystemWindowInsetBottom();                 // the navigation bar, or the gesture handle's strip
            try {                                                    // API 29+: the strip where a swipe up always means home
                Object g = in.getClass().getMethod("getMandatorySystemGestureInsets").invoke(in);
                b = Math.max(b, g.getClass().getField("bottom").getInt(g));
            } catch (Throwable ignored) { }
            v.setPadding(px(16), px(26), px(16), px(10) + b);
            return in;
        } });
        // a short fade, then solid black under the hint and the app bar (no tiles showing through behind the buttons)
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000}));
        hint = l.tv("", 11, Metro.DIM);
        hint.setPadding(0, 0, 0, px(8));
        foot.addView(hint);
        hintText();
        // the bottom edge: three short pill marks with names under them; tap the left one for shortcut A, the middle for the
        // app list, the right one for shortcut B (hold a side to change it)
        tray = new Edge();
        foot.addView(tray, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(52)));
        view.addView(foot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        netwatch = new Cyber.Netwatch(l);
        view.addView(netwatch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cred = new Cyber.Cred(l);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(px(120), px(18), Gravity.TOP | Gravity.END);
        clp.rightMargin = px(16); clp.topMargin = px(2);
        view.addView(cred, clp);
    }

    Edge tray;

    void fillTray() { if (tray != null) tray.invalidate(); }

    /** the bottom edge of start: three buttons (shortcut A, the app list, shortcut B), each a short pill mark with its name
     *  under it; the shortcuts' marks in the app's own colour, the app list's in the accent */
    final class Edge extends View {
        final android.graphics.Paint q = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float x0, y0; boolean held; float show;                    // show: extra label opacity after a tap, fading out
        final Runnable hold = new Runnable() { public void run() {
            int z = zone(x0);
            if (z == 1) return;
            held = true; performHapticFeedback(0); pickTray(z == 0 ? 0 : 1);
        } };
        Edge() {
            super(l);
            setContentDescription("Left shortcut, all apps, right shortcut. Hold a side to change it.");
        }
        int zone(float x) { float w = getWidth(); return x < w / 3f ? 0 : x > w * 2f / 3f ? 2 : 1; }
        String name(int z) {
            if (z == 1) return "apps";
            HudLauncher.App a = app(sp.getString(z == 0 ? "msTrayA" : "msTrayB", defaultTray(z == 0 ? 0 : 1)));
            return a == null ? "hold to choose" : a.label.toLowerCase(java.util.Locale.getDefault());
        }
        /** a shortcut's mark: the app's own colour; the right one steps to the next palette colour if both would match */
        int sideColour(int z) {
            HudLauncher.App a = app(sp.getString("msTrayA", defaultTray(0))), b = app(sp.getString("msTrayB", defaultTray(1)));
            int ca = a == null ? Metro.LINE : Metro.colourFor(a.cn.getPackageName());
            if (z == 0) return ca;
            if (b == null) return Metro.LINE;
            int cb = Metro.colourFor(b.cn.getPackageName());
            if (cb == ca) for (int i = 0; i < Metro.PALETTE.length; i++) if (Metro.PALETTE[i] == cb) { cb = Metro.PALETTE[(i + 1) % Metro.PALETTE.length]; break; }
            return cb;
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight();
            float la = Math.max(0.8f, show);
            for (int z = 0; z < 3; z++) {
                float cx = w * (z * 2 + 1) / 6f;
                q.setStyle(android.graphics.Paint.Style.FILL);
                q.setColor(z == 1 ? Metro.blend(Metro.ACCENT, 0xFF000000, 0.35f) : sideColour(z));
                float half = (z == 1 ? 14 : 10) * dp;
                c.drawRoundRect(cx - half, h * 0.32f, cx + half, h * 0.32f + 3 * dp, 1.5f * dp, 1.5f * dp, q);
                if (la <= 0.01f) continue;
                q.setTypeface(MetroShade.light); q.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
                q.setTextAlign(android.graphics.Paint.Align.CENTER);
                q.setColor(Metro.DIM); q.setAlpha(Math.round(255 * la));
                String t = String.valueOf(android.text.TextUtils.ellipsize(name(z), new android.text.TextPaint(q), w / 3f - 12 * dp, android.text.TextUtils.TruncateAt.END));
                c.drawText(t, cx, h * 0.32f + 22 * dp, q);
                q.setAlpha(255);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); held = false; postDelayed(hold, 450); return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(l).getScaledTouchSlop()) removeCallbacks(hold);
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(hold);
                    if (held) return true;
                    if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(l).getScaledTouchSlop() * 2) return true;   // moved: not a tap
                    go(zone(x0));
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); return true;
            }
            return true;
        }
        void go(int z) {
            MetroFx.both(this, MetroFx.TICK);
            if (z == 1) { l.openDrawerUp(""); return; }
            HudLauncher.App a = app(sp.getString(z == 0 ? "msTrayA" : "msTrayB", defaultTray(z == 0 ? 0 : 1)));
            if (a == null) pickTray(z == 0 ? 0 : 1); else { Morph.record(l, "a:" + a.key); l.launch(a); }
        }
        void reveal() {
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(1f, 1f, 0f);
            va.setDuration(2600);
            va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(android.animation.ValueAnimator v) { show = (Float) v.getAnimatedValue(); invalidate(); } });
            va.start();
        }
    }

    String defaultTray(int i) {
        HudLauncher.App a = i == 0 ? byPkg("com.tokyonight.hud.live", "com.samsung.android.dialer", "com.google.android.dialer")
                : byPkg("com.sec.android.app.camera", "com.google.android.GoogleCamera");
        if (i == 0) { HudLauncher.App d = byPkg("com.samsung.android.dialer", "com.google.android.dialer"); if (d != null) a = d; }
        return a == null ? "" : a.key;
    }

    void pickTray(final int slot) {
        final ArrayList<HudLauncher.App> L = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) if (!l.hidden(a)) L.add(a);
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = L.get(i).label + (L.get(i).work ? " (work)" : "");
        l.glass().list(slot == 0 ? "left shortcut" : "right shortcut", names, -1, new Glass.Pick() { public void on(int w) {
            sp.edit().putString(slot == 0 ? "msTrayA" : "msTrayB", L.get(w).key).apply();
            fillTray();
        } }).show();
    }

    int px(float v) { return Math.round(v * dp); }

    // ------------------------------------------------------------------ tiles: load, defaults, save, edit
    void load() {
        tiles.clear();
        String s = sp.getString(tabKey(), null);
        if (s == null) { if (tab == 0) defaults(); else loaded = true; return; }
        for (String e : s.split(";")) {
            Tile t = decode(e);
            if (t == null || !keep(t)) continue;
            if (t.stack != null) { for (int i = t.stack.size() - 1; i >= 0; i--) if (!keep(t.stack.get(i))) t.stack.remove(i); if (t.stack.isEmpty()) t.stack = null; }
            tiles.add(t);
        }
        loaded = true;
    }

    /** a stored tile still makes sense (an uninstalled app's doesn't) */
    boolean keep(Tile t) {
        int k = t.kind;
        if (k == K_APP && (t.key == null || app(t.key) == null)) return false;
        return (k >= K_CLOCK && k < K_ADD) || k >= K_WIND || k == K_PHOTOS;
    }

    void save() { sp.edit().putString(tabKey(), flat(tiles)).apply(); }

    /** first start: the concept's layout, with apps that are installed (small app slots fall back to frequent apps) */
    void defaults() {
        if (l.apps.isEmpty()) return;                              // apps not loaded yet: try again on the next refresh
        tiles.add(new Tile(K_CLOCK, S_WIDE, null));
        HudLauncher.App msg = byPkg("com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging");
        if (msg != null) tiles.add(new Tile(K_APP, S_MEDIUM, msg.key));
        ArrayList<String> used = new ArrayList<String>();
        if (msg != null) used.add(msg.key);
        HudLauncher.App[] small = {
                byPkg(resolvePkg(new Intent(Intent.ACTION_DIAL)), "com.google.android.dialer", "com.samsung.android.dialer"),
                byPkg("com.google.android.gm", "com.samsung.android.email.provider", "com.microsoft.office.outlook"),
                byPkg("com.termux"),
                byPkg("com.github.android")};
        int n = 0;
        for (HudLauncher.App a : small) if (a != null && !used.contains(a.key)) { tiles.add(new Tile(K_APP, S_SMALL, a.key)); used.add(a.key); n++; }
        for (HudLauncher.App a : frequent()) { if (n >= 4) break; if (!used.contains(a.key)) { tiles.add(new Tile(K_APP, S_SMALL, a.key)); used.add(a.key); n++; } }
        tiles.add(new Tile(K_AURORA, S_WIDE, null));
        tiles.add(new Tile(K_CAL, S_MEDIUM, null));
        tiles.add(new Tile(K_MUSIC, S_MEDIUM, null));
        HudLauncher.App cam = byPkg(resolvePkg(new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)), "com.sec.android.app.camera", "com.google.android.GoogleCamera");
        HudLauncher.App map = byPkg("com.google.android.apps.maps", "net.osmand", "app.organicmaps");
        if (cam != null && !used.contains(cam.key)) tiles.add(new Tile(K_APP, S_SMALL, cam.key));
        if (map != null && !used.contains(map.key)) tiles.add(new Tile(K_APP, S_SMALL, map.key));
        tiles.add(new Tile(K_SYS, S_SMALL, null));
        loaded = true;
        save();
    }

    String resolvePkg(Intent i) {
        try {
            android.content.pm.ResolveInfo r = l.getPackageManager().resolveActivity(i, 0);
            if (r != null && r.activityInfo != null && !"android".equals(r.activityInfo.packageName)) return r.activityInfo.packageName;
        } catch (Throwable ignored) { }
        return null;
    }

    HudLauncher.App byPkg(String... pkgs) {
        for (String p : pkgs) {
            if (p == null) continue;
            for (HudLauncher.App a : l.apps) if (!a.work && a.cn.getPackageName().equals(p)) return a;
        }
        return null;
    }

    ArrayList<HudLauncher.App> frequent() {
        final long now = System.currentTimeMillis();
        ArrayList<HudLauncher.App> fr = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) if (a.now(now) > 0.05f && !l.hidden(a)) fr.add(a);
        java.util.Collections.sort(fr, new java.util.Comparator<HudLauncher.App>() {
            public int compare(HudLauncher.App x, HudLauncher.App y) { return Float.compare(y.now(now), x.now(now)); }
        });
        return fr;
    }

    HudLauncher.App app(String key) {
        if (key == null) return null;
        for (HudLauncher.App a : l.apps) if (a.key.equals(key)) return a;
        return null;
    }

    boolean has(int kind) { for (Tile t : cur()) if (t.kind == kind) return true; return false; }

    /** the open items of the checklists on your tabs */
    java.util.ArrayList<String> todo() {
        java.util.ArrayList<String> L = new java.util.ArrayList<String>();
        for (Tile t : tiles) if (t.kind == K_CHECK) for (String[] x : checks(t)) if (!"1".equals(x[0]) && !x[1].trim().isEmpty()) L.add(x[1].trim());
        for (java.util.ArrayList<Tile> tab : extraTiles.values()) for (Tile t : tab) if (t.kind == K_CHECK) for (String[] x : checks(t)) if (!"1".equals(x[0]) && !x[1].trim().isEmpty()) L.add(x[1].trim());
        return L;
    }

    boolean carNow() { for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) return true; return false; }

    void pin(String key) {
        if (frozen()) { Metro.toast(l, "Start is frozen: unfreeze it to pin"); return; }
        for (Tile t : tiles) if (t.kind == K_APP && key.equals(t.key)) return;
        tiles.add(new Tile(K_APP, S_SMALL, key));
        save(); refresh();
    }

    /** apps, refreshed by the launcher whenever its list or Link changes */
    /** start's open tab may have its own accent (msTabAcc_<k>, -1 = the global one) and tile colours (msTabMode_<k>, -1 = global) */
    int tabAcc() { return page == P_START ? sp.getInt("msTabAcc_" + tab, -1) : -1; }
    int tileMode() { int m = page == P_START ? sp.getInt("msTabMode_" + tab, -1) : -1; return m >= 0 ? m : sp.getInt("msTileMode", 0); }
    void applyTheme() {
        int a = tabAcc();
        if (a < 0 || a >= Metro.ACCENTS.length) Metro.loadAccent(sp); else { Metro.ACCENT = Metro.ACCENTS[a]; Metro.GLOW = Metro.GLOWS[a]; }
        view.setBackground(topoBg != null ? topoBg : (topoBg = new Topo.Home(l)));                     // always pure black (a tab's accent colours its glow and highlights only)
        focus();
    }

    // ---- smart tabs: a tab can open by itself (msTabAuto_<k>) and can turn on Do Not Disturb while it's open (msTabFocus_<k>)
    static final String[] AUTO = {"Opens by itself: never", "Opens on weekdays 09\u201317", "Opens when headphones connect", "Opens while charging",
            "Opens in the evening 19\u201306", "Opens in the morning 05\u201310"};
    long manualAt;                                                 // a tab picked by hand wins for 30 minutes

    boolean autoMatch(int rule) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        int h = k.get(java.util.Calendar.HOUR_OF_DAY), dow = k.get(java.util.Calendar.DAY_OF_WEEK);
        switch (rule) {
            case 1: return dow != java.util.Calendar.SATURDAY && dow != java.util.Calendar.SUNDAY && h >= 9 && h < 17;
            case 2: {
                try {
                    android.media.AudioManager am = (android.media.AudioManager) l.getSystemService(Context.AUDIO_SERVICE);
                    for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                        int t = d.getType();
                        if (t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
                                || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == android.media.AudioDeviceInfo.TYPE_USB_DEVICE || t == 22 /* USB headset */) return true;
                    }
                } catch (Throwable ignored) { }
                return false;
            }
            case 3: { HudRenderer.Data d = HudBus.data; return d != null && d.charging; }
            case 4: return h >= 19 || h < 6;
            case 5: return h >= 5 && h < 10;
        }
        return false;
    }

    /** on refresh: open the first tab whose rule matches (home when none does), unless a tab was picked by hand lately */
    void autoTab() {
        if (page != P_START || tabNames.size() < 2 || System.currentTimeMillis() - manualAt < 30 * 60000L) return;
        boolean any = false; int want = 0;
        for (int k = 0; k < tabNames.size(); k++) {
            int r = sp.getInt("msTabAuto_" + k, 0);
            if (r == 0) continue;
            any = true;
            if (autoMatch(r)) { want = k; break; }
        }
        if (any && want != tab) {
            tab = want; sp.edit().putInt("msTab", want).apply(); load(); paintTabs();
        }
    }

    /** focus: Do Not Disturb (priority only) while a focus tab is the open one; switched back only if TN-HUD switched it on */
    void focus() {
        boolean want = sp.getBoolean("msTabFocus_" + tab, false);
        boolean ours = sp.getBoolean("msFocusOn", false);
        if (want == ours) return;
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) l.getSystemService(Context.NOTIFICATION_SERVICE);
            if (!nm.isNotificationPolicyAccessGranted()) return;
            if (want) {
                if (nm.getCurrentInterruptionFilter() != android.app.NotificationManager.INTERRUPTION_FILTER_ALL) return;   // already quiet: leave it
                nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            } else nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
            sp.edit().putBoolean("msFocusOn", want).apply();
        } catch (Throwable ignored) { }
    }

    void tabRules() {
        final int cur = sp.getInt("msTabAuto_" + tab, 0);
        final boolean f = sp.getBoolean("msTabFocus_" + tab, false);
        String[] rows = new String[AUTO.length + 1];
        for (int i = 0; i < AUTO.length; i++) rows[i] = (i == cur ? "\u2713 " : "") + AUTO[i];
        rows[AUTO.length] = (f ? "\u2713 " : "") + "Focus: Do Not Disturb while this tab is open";
        l.glass().list(tabNames.get(tab) + " rules", rows, -1, new Glass.Pick() { public void on(int w) {
            if (w < AUTO.length) { sp.edit().putInt("msTabAuto_" + tab, w).apply(); return; }
            android.app.NotificationManager nm = (android.app.NotificationManager) l.getSystemService(Context.NOTIFICATION_SERVICE);
            if (!f && !nm.isNotificationPolicyAccessGranted()) {
                Metro.toast(l, "Allow Do Not Disturb access for TN-HUD, then turn focus on again");
                startIntent(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                return;
            }
            sp.edit().putBoolean("msTabFocus_" + tab, !f).apply();
            focus();
        } }).show();
    }

    void refresh() {
        autoTab();
        applyTheme();
        if (!loaded || tiles.isEmpty() && tab == 0 && sp.getString("msTiles", null) == null) load();
        int n = tiles.size();
        String model = Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-');
        HudRenderer.Data d = HudBus.data;
        String sky = d == null ? "waiting for the HUD" : (d.wxCity != null ? d.wxCity.replace(" \u00B7 LIVE", "").toLowerCase(Locale.getDefault()) : "no location")
                + (d.swUpd > 0 ? " \u00B7 noaa " + ago(d.wallMs - d.swUpd) : "");
        sub.setText(isOwn(page) ? cur().size() + " tile" + (cur().size() == 1 ? "" : "s") + " \u00b7 hold a pivot for its menu" : isSky(page) ? sky : page == P_SYS ? model + " \u00B7 live"
                : model + " \u00b7 " + n + " tile" + (n == 1 ? "" : "s") + (frozen() ? " \u00b7 frozen" : "") + (page == P_START && Compose.learning ? " \u00b7 learning here" : ""));
        fillTray();
        morph();
        grid.requestLayout();
        grid.invalidate();
        compass(startOn && has(K_MAP));
    }

    // ---- depth parallax (pref msParallax, on by default): the game rotation vector, only while start is on screen
    android.hardware.SensorManager sm;
    boolean sensing;
    float baseRoll = Float.NaN, basePitch;
    final float[] rotM = new float[9], orient = new float[3];
    final android.hardware.SensorEventListener tiltL = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            try {
                android.hardware.SensorManager.getRotationMatrixFromVector(rotM, e.values);
                android.hardware.SensorManager.getOrientation(rotM, orient);
            } catch (Throwable t) { return; }
            float roll = orient[2], pitch = orient[1];
            if (Float.isNaN(baseRoll)) { baseRoll = roll; basePitch = pitch; }
            baseRoll += (roll - baseRoll) * 0.015f; basePitch += (pitch - basePitch) * 0.015f;   // follows the way it's held
            float tx = Math.max(-1, Math.min(1, (roll - baseRoll) / 0.35f)), ty = Math.max(-1, Math.min(1, (pitch - basePitch) / 0.35f));
            float nx = grid.tiltX + (tx - grid.tiltX) * 0.25f, ny = grid.tiltY + (ty - grid.tiltY) * 0.25f;
            if (Math.abs(nx - grid.tiltX) + Math.abs(ny - grid.tiltY) > 0.01f) { grid.tiltX = nx; grid.tiltY = ny; grid.invalidate(); }
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    MetroWidgets widgets;
    final Runnable syncWidgets = new Runnable() { public void run() { if (widgets != null) widgets.sync(); } };

    /** pin an Android widget (after HudLauncher bound and configured it) on the page on screen */
    void addWidgetTile(int id) {
        android.appwidget.AppWidgetProviderInfo info = l.awm.getAppWidgetInfo(id);
        int size = S_WIDE;
        if (info != null) {
            float cellDp = (view.getWidth() > 0 ? view.getWidth() : l.getResources().getDisplayMetrics().widthPixels) / dp / 4.4f;
            float mw = info.minWidth / dp, mh = info.minHeight / dp;
            if (mw <= 2 * cellDp && mh <= 2 * cellDp) size = S_MEDIUM;
            if (mh > 2.2f * cellDp) size = S_LARGE;
        }
        cur().add(new Tile(K_WIDGET, size, id + ":0"));
        saveCur(); refresh();
    }

    Cyber.Netwatch netwatch;
    Cyber.Cred cred;

    /** start's share of the data: the sampler runs while start is on screen; new data redraws the tiles */
    long dataAt;
    final Runnable dataIn = new Runnable() { public void run() {
        if (grid == null) return;
        grid.postInvalidate();
        long up = SystemClock.uptimeMillis();
        if (up - dataAt > (Compose.saving ? 30000 : 5000)) { dataAt = up; grid.post(recomposeR); }   // fresh data: "now" may change (at most every 5 s)
    } };

    void sensors(boolean on) {
        HudSampler hs = HudSampler.get(l);
        if (on) { hs.listen(dataIn, true); hs.acquire("start"); } else { hs.release("start"); hs.listen(dataIn, false); }
        if (on && !startOn) morph();                               // start just came on screen: arrange it for now
        startOn = on;
        compass(on && has(K_MAP));
        if (on) breach();
        if (!on && shard != null) { view.removeView(shard); shard = null; }
        if (netwatch != null) netwatch.watch(on && sp.getBoolean("msNetwatch", true));
        if (cred != null) { cred.setVisibility(sp.getBoolean("msCred", true) ? View.VISIBLE : View.GONE); cred.invalidate(); }
        on = on && sp.getBoolean("msParallax", true) && sp.getBoolean("msCyber", true) && view.getVisibility() == View.VISIBLE;
        if (on == sensing) return;
        if (sm == null) sm = (android.hardware.SensorManager) l.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        if (on) {
            android.hardware.Sensor rv = sm.getDefaultSensor(15 /* TYPE_GAME_ROTATION_VECTOR */);
            if (rv == null) return;
            baseRoll = Float.NaN;
            sensing = sm.registerListener(tiltL, rv, 40000);           // 25 Hz is plenty for a glow
        } else { sm.unregisterListener(tiltL); sensing = false; grid.tiltX = 0; grid.tiltY = 0; grid.invalidate(); }
    }

    static String ago(long ms) {
        long m = Math.max(0, ms) / 60000;
        return m < 1 ? "just now" : m < 60 ? m + " min ago" : (m / 60) + " h ago";
    }

    void tileMenu(final Tile t0) {
        final Tile t = t0.orig != null ? t0.orig : t0;            // auto-arranged: act on the saved tile
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (page == P_START && t.kind != K_SITU) {                // "now": steer the rules, nothing to arrange
            final String key = Morph.key(t);
            final HudLauncher.App na = t.kind == K_APP ? app(t.key) : null;
            if (na != null) for (final Object[] sc : na.work ? new ArrayList<Object[]>() : l.shortcuts(na)) { items.add("\u203A " + sc[0]); acts.add(new Runnable() { public void run() { l.startShortcut(sc[1]); } }); }
            final Tile tn = t0;
            items.add("Not now"); acts.add(new Runnable() { public void run() { awayTile(tn); } });   // off now here for three hours
            if (nowTiles.indexOf(t0) == 0) { items.add("Peek an hour ahead"); acts.add(new Runnable() { public void run() { peek(); } }); }
            String wh = Compose.why.get(key);
            if (wh != null && !wh.isEmpty()) { final String w0 = wh; items.add("Why: " + wh); acts.add(new Runnable() { public void run() { Metro.toast(l, w0); } }); }
            items.add("More of this here"); acts.add(new Runnable() { public void run() { Learn.tileYes(l, key, 3); Morph.record(l, key); recomposeNow(); } });
            items.add("Less of this here"); acts.add(new Runnable() { public void run() { Morph.record(l, "-" + key); Morph.record(l, "-" + key); Learn.tileNo(l, key, 3); recomposeNow(); } });   // counts against it in this context
            final boolean pin = Compose.set(sp, "nwPin").contains(key);
            items.add(pin ? "Let the moment decide" : "Always here"); acts.add(new Runnable() { public void run() { Compose.toggle(sp, "nwPin", key, !pin); recomposeNow(); } });
            if (t.kind == K_ROUTINE) { items.add("No thanks"); acts.add(new Runnable() { public void run() { sp.edit().putBoolean("lnAutoQuietAsked", true).apply(); recomposeNow(); } }); }
            items.add("Never here"); acts.add(new Runnable() { public void run() { Compose.toggle(sp, "nwHide", key, true); Compose.toggle(sp, "nwPin", key, false); recomposeNow(); } });
            if (!Compose.set(sp, "nwHide").isEmpty()) { items.add("Bring back hidden tiles"); acts.add(new Runnable() { public void run() { sp.edit().remove("nwHide").apply(); recomposeNow(); } }); }
            if (na != null) { items.add("App info"); acts.add(new Runnable() { public void run() { try { l.la.startAppDetailsActivity(na.cn, na.user, null, null); } catch (Throwable ignored) { } } }); }
            l.glass().list(na != null ? na.label : kindName(t.kind), items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
            return;
        }
        if (!frozen() && t0.kind != K_SITU && !t0.guest) {           // stacks: put this tile on another, take one out, undo
            final ArrayList<Tile> L0 = cur();
            items.add("Stack onto\u2026"); acts.add(new Runnable() { public void run() { stackOnto(t, L0); } });
            if (t.stack != null && !t.stack.isEmpty()) {
                final int fi = t.face % t.faces();
                if (fi > 0) { final Tile top = t.stack.get(fi - 1); items.add("Take out \u201c" + tileName(top) + "\u201d"); acts.add(new Runnable() { public void run() {
                    t.stack.remove(top); if (t.stack.isEmpty()) t.stack = null; t.face = 0; L0.add(Math.max(0, L0.indexOf(t)) + 1, top); saveCur(); refresh();
                } }); }
                items.add("Unstack all"); acts.add(new Runnable() { public void run() {
                    int at = L0.indexOf(t); L0.addAll(at + 1, t.stack); t.stack = null; t.face = 0; saveCur(); refresh();
                } });
            }
        }
        if (t0.guest && !frozen()) { items.add("Pin here"); acts.add(new Runnable() { public void run() { tiles.add(0, new Tile(t0.kind, t0.size, t0.key)); save(); morph(); } }); }
        final HudLauncher.App a = t.kind == K_APP ? app(t.key) : null;
        if (a != null) {
            for (final Object[] sc : a.work ? new ArrayList<Object[]>() : l.shortcuts(a)) {   // the app's own short menu
                items.add("\u203A " + sc[0]); acts.add(new Runnable() { public void run() { l.startShortcut(sc[1]); } });
            }
            items.add("Open " + a.label); acts.add(new Runnable() { public void run() { l.launch(a); } });
            items.add("App info"); acts.add(new Runnable() { public void run() { try { l.la.startAppDetailsActivity(a.cn, a.user, null, null); } catch (Throwable ignored) { } } });
        }
        final boolean ro = frozen();
        if (ro) {
            items.add("Unfreeze start"); acts.add(new Runnable() { public void run() { sp.edit().putBoolean("msFrozen", false).apply(); refresh(); } });
            String head = a != null ? a.label : kindName(t.kind);
            l.glass().list(head, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
            return;
        }
        if (isOwn(page) && !t0.guest) {
            final String fk = pivotName(page) + "\t" + Morph.key(t);
            final boolean fl = Compose.set(sp, "pvFlex").contains(fk);
            items.add(fl ? "Keep this in place" : "Let this move with the moment"); acts.add(new Runnable() { public void run() {
                Compose.toggle(sp, "pvFlex", fk, !fl);
                if (!fl) Metro.toast(l, "It trades places with the flexible tiles next to it");
                if (grid != null) grid.downAt = 0;
                recompose();
            } });
        }
        if (page != P_START && t.kind >= K_WIND && t.kind != K_WIDGET) {
            items.add("Pin to start"); acts.add(new Runnable() { public void run() {
                tiles.add(new Tile(t.kind, t.size, null)); save(); Metro.toast(l, "Pinned to start");
            } });
        }
        if (t.kind == K_MUSIC && Link.mPkg != null) {
            items.add("Open player"); acts.add(new Runnable() { public void run() { openPkg(Link.mPkg); } });
        }
        if (t.kind == K_SHELL) {
            items.add("Command\u2026"); acts.add(new Runnable() { public void run() { shellMenu(t); } });
            items.add("Schedule\u2026 (" + TermuxKit.TRIGGERS[TermuxKit.trigger(sp, shellCmd(t))] + ")"); acts.add(new Runnable() { public void run() { scheduleMenu(t); } });
            items.add("Open full output"); acts.add(new Runnable() { public void run() { TermuxKit.show(l, "$ shell", TermuxKit.out.containsKey(shellCmd(t)) ? TermuxKit.out.get(shellCmd(t)) : "nothing yet"); } });
        }
        if (t.kind == K_GIGS) {
            items.add("New task\u2026"); acts.add(new Runnable() { public void run() { addGig(); } });
            items.add("Clear done tasks"); acts.add(new Runnable() { public void run() {
                ArrayList<String[]> G = gigs(), K = new ArrayList<String[]>(); for (String[] g : G) if (!"1".equals(g[0])) K.add(g); saveGigs(K); grid.invalidate();
            } });
        }
        if (t.kind == K_PLACE) { items.add("Set place\u2026"); acts.add(new Runnable() { public void run() { setPlace(t); } }); }
        if (t.kind == K_CONTACT) {
            items.add("Message"); acts.add(new Runnable() { public void run() { message(t); } });
            items.add("Edit contact"); acts.add(new Runnable() { public void run() { editContact(t); } });
            items.add("Change contact\u2026"); acts.add(new Runnable() { public void run() { pickContact(t); } });
        }
        if (t.kind == K_COUNT) {
            items.add("\u2212 1"); acts.add(new Runnable() { public void run() { count(t, -1); } });
            items.add("Reset to 0"); acts.add(new Runnable() { public void run() { count(t, Integer.MIN_VALUE); } });
            items.add("Rename\u2026"); acts.add(new Runnable() { public void run() {
                askText("counter name", counter(t)[0], new NameCb() { public void on(String n) { t.key = enc(n + "|" + counter(t)[1]); saveCur(); grid.invalidate(); } });
            } });
        }
        if (t.kind == K_CHECK) {
            items.add("Add item\u2026"); acts.add(new Runnable() { public void run() { addCheck(t); } });
            items.add("Clear done"); acts.add(new Runnable() { public void run() {
                ArrayList<String[]> L = checks(t), K = new ArrayList<String[]>(); for (String[] x : L) if (!"1".equals(x[0])) K.add(x); saveChecks(t, K);
            } });
        }
        if (t.kind == K_TIMER) {
            for (final int m : new int[]{1, 3, 5, 10, 15, 25, 45, 60}) { items.add("Set " + m + " min"); acts.add(new Runnable() { public void run() { t.key = String.valueOf(m); saveCur(); grid.invalidate(); } }); }
        }
        if (t.kind == K_FEED) { items.add("Clear all notifications"); acts.add(new Runnable() { public void run() { Link.send(l, "clear", null, 0); grid.invalidate(); } }); }
        if (t.kind == K_WIDGET) {                                   // the widget's look, and moving it (it can't be dragged)
            final int lk = MetroWidgets.look(t);
            for (int i = 0; i < MetroWidgets.LOOKS.length; i++) if (i != lk) {
                final int li = i;
                items.add("Look: " + MetroWidgets.LOOKS[i]); acts.add(new Runnable() { public void run() { t.key = MetroWidgets.id(t) + ":" + li; saveCur(); refresh(); } });
            }
            final ArrayList<Tile> L = cur();
            final int at = L.indexOf(t);
            if (at > 0) { items.add("Move earlier"); acts.add(new Runnable() { public void run() { L.remove(t); L.add(at - 1, t); saveCur(); refresh(); } }); }
            if (at >= 0 && at < L.size() - 1) { items.add("Move later"); acts.add(new Runnable() { public void run() { L.remove(t); L.add(at + 1, t); saveCur(); refresh(); } }); }
        }
        int[] allowed = t.kind == K_WIDGET || t.kind == K_FEED || t.kind == K_SHELL || t.kind == K_GIGS ? new int[]{S_MEDIUM, S_WIDE, S_LARGE}
                : t.kind == K_APP || t.kind >= K_WIND || t.kind == K_PHOTOS ? new int[]{S_SMALL, S_MEDIUM, S_WIDE}
                : t.kind == K_CAL || t.kind == K_MUSIC ? new int[]{S_MEDIUM, S_WIDE}
                : t.kind == K_SYS ? new int[]{S_SMALL} : new int[]{S_WIDE};
        String[] nm = {"Size: small", "Size: medium", "Size: wide", "Size: large"};
        for (final int z : allowed) if (z != t.size) {
            items.add(nm[z]); acts.add(new Runnable() { public void run() { t.size = z; saveCur(); refresh(); } });
        }
        if (page != P_SYS) { items.add("Unpin"); acts.add(new Runnable() { public void run() { if (t.kind == K_WIDGET) widgets.remove(t); cur().remove(t); saveCur(); refresh(); } }); }
        String head = a != null ? a.label : kindName(t.kind);
        l.glass().list(head, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    void addMenu() {
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Integer> kinds = new ArrayList<Integer>();
        items.add("App\u2026"); kinds.add(K_APP);
        items.add("Android widget\u2026"); kinds.add(K_WIDGET);
        for (int k = K_CLOCK; k < K_ADD; k++) if (k != K_APP && !has(k)) { items.add(KIND_NAME[k]); kinds.add(k); }
        for (int k : WIDGETS) if (multi(k) || !has(k)) { items.add(kindName(k)); kinds.add(k); }    // controls, the sky and sys tiles, as widgets
        l.glass().list("Pin a tile", items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            int k = kinds.get(w);
            if (k == K_APP) { pickApp(); return; }
            if (k == K_WIDGET) { l.pickWidget(true); return; }
            if (k == K_CONTACT) { pickContact(null); return; }
            if (k == K_COUNT) { askText("counter name", "", new NameCb() { public void on(String n) { cur().add(new Tile(K_COUNT, S_SMALL, enc(n + "|0"))); saveCur(); refresh(); } }); return; }
            if (k == K_CHECK) { askText("first item", "", new NameCb() { public void on(String n) { cur().add(new Tile(K_CHECK, S_WIDE, enc("0|" + n))); saveCur(); refresh(); } }); return; }
            if (k == K_DEPART || k == K_DEVS) { cur().add(new Tile(k, k == K_DEPART ? S_WIDE : S_MEDIUM, null)); saveCur(); refresh(); return; }
            if (k == K_TIMER || k == K_RINGER || k == K_NETW) { cur().add(new Tile(k, k == K_NETW ? S_MEDIUM : S_SMALL, k == K_TIMER ? "5" : null)); saveCur(); refresh(); return; }
            cur().add(new Tile(k, k == K_MAP ? S_MEDIUM : k == K_SHELL || k == K_FEED || k == K_GIGS || k == K_THREAT || k == K_PLACE ? (k == K_THREAT || k == K_PLACE ? S_MEDIUM : S_WIDE) : k == K_SYS || k >= K_WIND ? (k == K_WX || k == K_NET ? S_WIDE : S_SMALL) : k == K_CAL || k == K_MUSIC ? S_MEDIUM : S_WIDE, null));
            saveCur(); refresh();
        } }).show();
    }

    void pickApp() {
        final ArrayList<HudLauncher.App> L = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) if (!l.hidden(a)) L.add(a);
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = L.get(i).label + (L.get(i).work ? " (work)" : "");
        l.glass().list("Pin an app", names, -1, new Glass.Pick() { public void on(int w) {
            String key = L.get(w).key;
            if (page == P_START) { pin(key); return; }
            for (Tile t : cur()) if (t.kind == K_APP && key.equals(t.key)) return;   // on sky or your own pivot: pin it there
            cur().add(new Tile(K_APP, S_SMALL, key)); saveCur(); refresh();
        } }).show();
    }

    void startMenu() {
        final boolean ro = frozen();
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (editable()) { items.add("Pin a tile\u2026"); acts.add(new Runnable() { public void run() { addMenu(); } }); }
        if (page == P_START) { items.add("What was here"); acts.add(new Runnable() { public void run() { showPrevious(); } }); }
        if (false) {                                               // (start's tabs: "now" has none)
            items.add("New tab\u2026"); acts.add(new Runnable() { public void run() {
                askName("new tab", "", new NameCb() { public void on(String n) { tabNames.add(n); savePivots(); switchTab(tabNames.size() - 1); } });
            } });
            items.add("Rename tab \u201c" + tabNames.get(tab) + "\u201d\u2026"); acts.add(new Runnable() { public void run() {
                askName("rename tab", tabNames.get(tab), new NameCb() { public void on(String n) { tabNames.set(tab, n); savePivots(); paintTabs(); } });
            } });
            if (tabNames.size() > 1) { items.add("Remove tab \u201c" + tabNames.get(tab) + "\u201d"); acts.add(new Runnable() { public void run() { removeTab(); } }); }
            if (tab > 0) { items.add("Move tab left"); acts.add(new Runnable() { public void run() { moveTab(-1); } }); }
            if (tab < tabNames.size() - 1) { items.add("Move tab right"); acts.add(new Runnable() { public void run() { moveTab(1); } }); }
            items.add("Tab colours\u2026"); acts.add(new Runnable() { public void run() { tabTheme(); } });
            items.add("Tab rules\u2026 (opens by itself, focus)"); acts.add(new Runnable() { public void run() { tabRules(); } });
        }
        {                                                          // pivots of your own, after sky (allowed while frozen too)
            items.add("Add a pivot\u2026"); acts.add(new Runnable() { public void run() { addPivot(); } });
            if (page > P_START + 1) { items.add("Move pivot left"); acts.add(new Runnable() { public void run() { movePivot(-1); } }); }
            if (page > P_START && page < lastPage()) { items.add("Move pivot right"); acts.add(new Runnable() { public void run() { movePivot(1); } }); }
            if (isOwn(page)) { items.add("Rename pivot \u201c" + pivotName(page) + "\u201d\u2026"); acts.add(new Runnable() { public void run() { renamePivot(); } }); }
            items.add("Refresh this pivot"); acts.add(new Runnable() { public void run() { refreshPivot(); } });
            if (isOwn(page)) { items.add("Remove pivot \u201c" + pivotName(page) + "\u201d"); acts.add(new Runnable() { public void run() {
                String n = pivotName(page);
                setPage(P_START);
                pivotNames.remove(n); extraTiles.remove(n);
                sp.edit().remove("msPv_" + n).apply();
                savePivots(); fillHeader(); glowPivots(); hintText();
            } }); }
        }
        String[] modes = {"Tile colours: solid", "Tile colours: outline", "Tile colours: mono"};
        for (int m = 0; m < 3; m++) {
            final int mm = m;
            items.add((sp.getInt("msTileMode", 0) == m ? "\u2713 " : "") + modes[m]);
            acts.add(new Runnable() { public void run() { sp.edit().putInt("msTileMode", mm).apply(); grid.invalidate(); } });
        }
        items.add(ro ? "Unfreeze start (allow edits)" : "Freeze start (no edits)");
        acts.add(new Runnable() { public void run() { sp.edit().putBoolean("msFrozen", !ro).apply(); refresh(); } });
        items.add("HUD settings"); acts.add(new Runnable() { public void run() { l.openSettings(); } });
        l.glass().list(pivotName(page), items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    /** the open tab's own accent and tile colours (Metro.ACCENTS order: Netwatch, Voodoo, Militech, Arasaka) */
    void tabTheme() {
        final String[] acc = {"Accent: same as everywhere", "Accent: cyan", "Accent: purple", "Accent: amber", "Accent: red",
                "Tiles: same as everywhere", "Tiles: solid", "Tiles: outline", "Tiles: mono"};
        int ca = sp.getInt("msTabAcc_" + tab, -1), cm = sp.getInt("msTabMode_" + tab, -1);
        String[] shown = new String[acc.length];
        for (int i = 0; i < acc.length; i++) shown[i] = ((i < 5 ? i - 1 == ca : i - 6 == cm) ? "\u2713 " : "") + acc[i];
        l.glass().list(tabNames.get(tab) + " colours", shown, -1, new Glass.Pick() { public void on(int w) {
            if (w < 5) sp.edit().putInt("msTabAcc_" + tab, w - 1).apply(); else sp.edit().putInt("msTabMode_" + tab, w - 6).apply();
            refresh(); glowPivots(); paintTabs(); grid.invalidate();
        } }).show();
    }

    /** swap a pivot after start (sky or one of yours) with its neighbour; sys and start stay where they are */
    void movePivot(int dir) {
        int a = page, b = page + dir;
        if (a <= P_START || b <= P_START || b >= pivotNames.size()) return;
        java.util.Collections.swap(pivotNames, a, b);
        page = b;
        savePivots(); fillHeader(); glowPivots(); hintText();
        headPlaced = false; head.requestLayout();
        view.post(new Runnable() { public void run() { placeHeader(true); } });
    }

    /** swap the open tab with its neighbour, with its tiles, colours and rules */
    void moveTab(int dir) {
        int a = tab, b = tab + dir;
        if (b < 0 || b >= tabNames.size()) return;
        SharedPreferences.Editor e = sp.edit();
        String ka = a == 0 ? "msTiles" : "msTiles_" + a, kb = b == 0 ? "msTiles" : "msTiles_" + b;
        String ta = sp.getString(ka, null), tb = sp.getString(kb, null);
        if (tb == null) e.remove(ka); else e.putString(ka, tb);
        if (ta == null) e.remove(kb); else e.putString(kb, ta);
        for (String k : new String[]{"msTabAcc_", "msTabMode_", "msTabAuto_"}) {
            int def = k.equals("msTabAuto_") ? 0 : -1;
            int va = sp.getInt(k + a, def), vb = sp.getInt(k + b, def);
            e.putInt(k + a, vb).putInt(k + b, va);
        }
        boolean fa = sp.getBoolean("msTabFocus_" + a, false), fb = sp.getBoolean("msTabFocus_" + b, false);
        e.putBoolean("msTabFocus_" + a, fb).putBoolean("msTabFocus_" + b, fa).apply();
        java.util.Collections.swap(tabNames, a, b);
        tab = b;
        manualAt = System.currentTimeMillis();
        savePivots();
        paintTabs();
    }

    /** drop the open tab; later tabs move down one key */
    void removeTab() {
        if (tabNames.size() <= 1) return;
        SharedPreferences.Editor e = sp.edit();
        for (int k = tab; k < tabNames.size() - 1; k++) {
            String next = sp.getString("msTiles_" + (k + 1), null);
            String key = k == 0 ? "msTiles" : "msTiles_" + k;
            if (next == null) e.remove(key); else e.putString(key, next);
            e.putInt("msTabAcc_" + k, sp.getInt("msTabAcc_" + (k + 1), -1)).putInt("msTabMode_" + k, sp.getInt("msTabMode_" + (k + 1), -1))
             .putInt("msTabAuto_" + k, sp.getInt("msTabAuto_" + (k + 1), 0)).putBoolean("msTabFocus_" + k, sp.getBoolean("msTabFocus_" + (k + 1), false));
        }
        int last = tabNames.size() - 1;
        e.remove("msTiles_" + last).remove("msTabAcc_" + last).remove("msTabMode_" + last).remove("msTabAuto_" + last).remove("msTabFocus_" + last).apply();
        tabNames.remove(tab);
        tab = Math.max(0, tab - 1);
        savePivots();
        load(); refresh(); paintTabs();
    }

    static final String SHELL_DEFAULT = "curl -s 'wttr.in/?format=%l:+%c+%t+%w+%p'; echo";

    String shellCmd(Tile t) {
        try { return t.key == null ? SHELL_DEFAULT : java.net.URLDecoder.decode(t.key, "UTF-8"); } catch (Exception e) { return SHELL_DEFAULT; }
    }

    void setShellCmd(Tile t, String cmd) {
        try { t.key = java.net.URLEncoder.encode(cmd, "UTF-8"); } catch (Exception ignored) { }
        TermuxKit.at.remove(cmd);
        saveCur(); refresh();
    }

    /** a prompt typed straight into a shell tile's top line; Enter runs it and it stays the tile's command */
    void inlineShell(final Tile t) {
        final android.widget.EditText e = new android.widget.EditText(l);
        e.setSingleLine(true);
        e.setTypeface(l.mono);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
        e.setTextColor(Metro.ACCENT); e.setHintTextColor(Metro.DIM); e.setHint("$ command");
        e.setBackgroundColor(0xF2000000);
        e.setPadding(px(10), 0, px(10), 0);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(t.r.width()), px(40));
        lp.leftMargin = Math.round(t.r.left); lp.topMargin = Math.round(t.r.top);
        widgets.layer.addView(e, lp);
        e.requestFocus();
        final android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) l.getSystemService(Context.INPUT_METHOD_SERVICE);
        e.post(new Runnable() { public void run() { if (im != null) im.showSoftInput(e, 0); } });
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, android.view.KeyEvent ev) {
                String cmd = e.getText().toString().trim();
                if (im != null) im.hideSoftInputFromWindow(e.getWindowToken(), 0);
                widgets.layer.removeView(e);
                if (!cmd.isEmpty()) { setShellCmd(t, cmd); TermuxKit.refresh(l, cmd, 0, grid.redrawSoon); MetroFx.pattern(l, MetroFx.HACK); }
                return true;
            }
        });
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() { public void onFocusChange(View v, boolean has) { if (!has) widgets.layer.removeView(e); } });
    }

    /** when a shell tile's command runs by itself (TermuxKit scheduler, run by the pull-down service) */
    void scheduleMenu(final Tile t) {
        final String cmd = shellCmd(t);
        int cur = TermuxKit.trigger(sp, cmd);
        String[] rows = new String[TermuxKit.TRIGGERS.length];
        for (int i = 0; i < rows.length; i++) rows[i] = (i == cur ? "\u2713 " : "") + "Runs " + TermuxKit.TRIGGERS[i];
        l.glass().list("schedule", rows, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) sp.edit().remove(TermuxKit.key(cmd)).apply(); else sp.edit().putInt(TermuxKit.key(cmd), w).apply();
            if (w > 0) Metro.toast(l, "Scheduled: runs " + TermuxKit.TRIGGERS[w] + " (needs the TN-HUD pull-down service)");
        } }).show();
    }

    /** a shell tile's command: a snippet, or your own line */
    void shellMenu(final Tile t) {
        final java.util.ArrayList<String[]> L = new java.util.ArrayList<String[]>();
        for (String[] sn : TermuxKit.SNIPPETS) if ("bg".equals(sn[3]) && !sn[2].isEmpty()) L.add(sn);
        String[] rows = new String[L.size() + 1];
        for (int i = 0; i < L.size(); i++) rows[i] = "$ " + L.get(i)[0] + " \u00b7 " + L.get(i)[1];
        rows[L.size()] = "a command of your own\u2026";
        l.glass().list("shell tile", rows, -1, new Glass.Pick() { public void on(int w) {
            if (w < L.size()) { setShellCmd(t, L.get(w)[2]); return; }
            Glass g = l.glass();
            final android.widget.EditText e = g.field(shellCmd(t));
            e.setSingleLine(true);
            e.setTypeface(l.mono);
            android.app.Dialog dlg = g.sheet("$ command", g.padded(e), new String[]{"cancel", "ok"}, new Glass.Pick() { public void on(int b) {
                String v = e.getText().toString().trim();
                if (b == 1 && !v.isEmpty()) setShellCmd(t, v);
            } });
            if (dlg.getWindow() != null) dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            dlg.show();
        } }).show();
    }

    /** gigs: lines "done<TAB>deadline ms<TAB>text" in pref msGigs */
    ArrayList<String[]> gigs() {
        ArrayList<String[]> G = new ArrayList<String[]>();
        for (String ln : sp.getString("msGigs", "").split("\n")) { String[] f = ln.split("\t", 3); if (f.length == 3) G.add(f); }
        return G;
    }

    void saveGigs(ArrayList<String[]> G) {
        StringBuilder b = new StringBuilder();
        for (String[] g : G) { if (b.length() > 0) b.append('\n'); b.append(g[0]).append('\t').append(g[1]).append('\t').append(g[2].replace('\n', ' ').replace('\t', ' ')); }
        sp.edit().putString("msGigs", b.toString()).apply();
    }

    void addGig() {
        askText("new task", "", new NameCb() { public void on(final String text) {
            final String[] when = {"no deadline", "today 17:00", "tonight 21:00", "tomorrow 12:00", "in 1 hour"};
            l.glass().list("deadline", when, -1, new Glass.Pick() { public void on(int w) {
                Calendar k = Calendar.getInstance(); k.set(Calendar.SECOND, 0);
                long dl = 0;
                if (w == 1) { k.set(Calendar.HOUR_OF_DAY, 17); k.set(Calendar.MINUTE, 0); dl = k.getTimeInMillis(); }
                else if (w == 2) { k.set(Calendar.HOUR_OF_DAY, 21); k.set(Calendar.MINUTE, 0); dl = k.getTimeInMillis(); }
                else if (w == 3) { k.add(Calendar.DAY_OF_YEAR, 1); k.set(Calendar.HOUR_OF_DAY, 12); k.set(Calendar.MINUTE, 0); dl = k.getTimeInMillis(); }
                else if (w == 4) dl = System.currentTimeMillis() + 3600000L;
                ArrayList<String[]> G = gigs(); G.add(0, new String[]{"0", String.valueOf(dl), text}); saveGigs(G);
                MetroFx.pattern(l, MetroFx.GIG); grid.invalidate();
            } }).show();
        } });
    }

    /** "name | address or lat,lon" in a place tile's key (URL-encoded) */
    String[] place(Tile t) {
        String v = "home|";
        try { if (t.key != null) v = java.net.URLDecoder.decode(t.key, "UTF-8"); } catch (Exception ignored) { }
        String[] f = v.split("\\|", 2);
        return new String[]{f[0].trim(), f.length > 1 ? f[1].trim() : ""};
    }

    void setPlace(final Tile t) {
        String[] pl = place(t);
        askText("name | address or lat,lon", pl[0] + " | " + pl[1], new NameCb() { public void on(String v) {
            try { t.key = java.net.URLEncoder.encode(v, "UTF-8"); } catch (Exception ignored) { }
            saveCur(); refresh();
        } });
    }

    /** like askName, but keeps the case (commands, addresses, gigs) */
    void askText(String head, String start, final NameCb cb) {
        Glass g = l.glass();
        final android.widget.EditText e = g.field(start);
        e.setSingleLine(true);
        android.app.Dialog dlg = g.sheet(head, g.padded(e), new String[]{"cancel", "ok"}, new Glass.Pick() { public void on(int w) {
            String v = e.getText().toString().trim();
            if (w == 1 && !v.isEmpty()) cb.on(v);
        } });
        if (dlg.getWindow() != null) dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        e.requestFocus();
        dlg.show();
    }

    void openNote(int i) {
        try {
            android.app.PendingIntent pi = i < Link.nIntent.length ? Link.nIntent[i] : null;
            if (pi != null) Shade.sendPending(l, pi);
            else startIntent(l.getPackageManager().getLaunchIntentForPackage(Link.nPkg[i]));
            if (i < Link.nClear.length && Link.nClear[i]) Link.send(l, "dismiss", Link.nKey[i], 0);
        } catch (Throwable ignored) { }
    }

    void openWeather() { openWeather(l); }

    /** the weather app: the one that's installed from a list of common ones, else a web search */
    static void openWeather(Context c) {
        String[] pk = {"com.sec.android.daemonapp", "com.google.android.apps.weather", "com.accuweather.android", "com.weather.Weather",
                "org.breezyweather", "com.yr.android", "no.nrk.yr", "com.windyty.android", "de.mdiener.rain.usa"};
        for (String p : pk) {
            try { Intent i = c.getPackageManager().getLaunchIntentForPackage(p); if (i != null) { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } } catch (Exception ignored) { }
        }
        try { c.startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, "weather").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    void openPkg(String pkg) {
        try { Intent i = l.getPackageManager().getLaunchIntentForPackage(pkg); if (i != null) l.startActivity(i); } catch (Exception ignored) { }
    }

    HudRenderer textHud;

    /** a sky tile's tap: the old text HUD's lines for that subject, in a Metro sheet */
    void skyText(Tile t) {
        HudRenderer.Data d = HudBus.data;
        if (d == null) return;
        java.util.ArrayList<Object[]> rows = skyRows(t, d);
        if (rows.isEmpty()) rows.add(new Object[]{kindName(t.kind).toUpperCase(Locale.ROOT), "NO DATA YET", 0xFF565F89});
        skySheet(t, rows);
    }

    /** a sky tile's readout rows: {label, value, colour} */
    java.util.ArrayList<Object[]> skyRows(Tile t, HudRenderer.Data d) {
        if (textHud == null) textHud = new HudRenderer();
        java.util.ArrayList<Object[]> rows = new java.util.ArrayList<Object[]>();
        int[] ids;
        switch (t.kind) {
            case K_AURORA: ids = new int[]{2}; break;
            case K_DARK: ids = new int[]{3, 4}; break;
            case K_MOON: ids = new int[]{5}; break;
            case K_ISS: ids = new int[]{6}; break;
            case K_CSS: ids = new int[]{7}; break;
            case K_METEOR: ids = new int[]{8}; break;
            case K_TRAIN: ids = new int[]{9}; break;
            case K_CLOUD: ids = new int[]{1, 3}; break;
            default: ids = new int[]{2}; break;                    // wind, Bz, X-ray: the aurora line, plus the raw space weather
        }
        for (int id : ids) rows.addAll(textHud.textLines(id, d));
        int cy = 0xFF7DCFFF, fg = 0xFFC0CAF5;
        if (t.kind == K_WIND || t.kind == K_BZ || t.kind == K_XRAY || t.kind == K_AURORA) {
            rows.add(new Object[]{"KP", Double.isNaN(d.kp) ? "--" : String.format(Locale.US, "%.1f", d.kp) + (Double.isNaN(d.kpNeed) ? "" : String.format(Locale.US, " \u00b7 NEED %.0f HERE", d.kpNeed)), cy});
            rows.add(new Object[]{"SOLAR WIND", Double.isNaN(d.swSpeed) ? "--" : String.format(Locale.US, "%.0f KM/S", d.swSpeed), fg});
            rows.add(new Object[]{"BZ", Double.isNaN(d.bz) ? "--" : String.format(Locale.US, "%.1f NT \u00b7 %s", d.bz, d.bz < 0 ? "SOUTH (GOOD)" : "NORTH"), d.bz < 0 ? 0xFF9ECE6A : fg});
            if (!Double.isNaN(d.xrFlux)) rows.add(new Object[]{"X-RAY FLUX", String.format(Locale.US, "%.1e W/M\u00b2", d.xrFlux), fg});
            if (d.scR >= 0) rows.add(new Object[]{"NOAA SCALES", "R" + d.scR + " \u00b7 S" + Math.max(0, d.scS) + " \u00b7 G" + Math.max(0, d.scG), fg});
        }
        if (t.kind == K_CLOUD && !Double.isNaN(d.cloud)) rows.add(0, new Object[]{"CLOUD NOW", String.format(Locale.US, "%.0f%%", d.cloud), fg});
        return rows;
    }

    void skySheet(Tile t, java.util.ArrayList<Object[]> rows) {
        LinearLayout body = new LinearLayout(l);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(px(16), px(4), px(16), px(12));
        for (Object[] r : rows) {
            TextView lab = l.tv(String.valueOf(r[0]), 11, Metro.SUB);
            lab.setTypeface(l.mono);
            lab.setPadding(0, px(8), 0, 0);
            body.addView(lab);
            TextView val = l.tv(String.valueOf(r[1]), 17, (Integer) r[2]);
            val.setTypeface(l.mono);
            body.addView(val);
        }
        MetroFx.both(grid, MetroFx.TICK);
        l.glass().sheet(kindName(t.kind), body, new String[]{"close"}, new Glass.Pick() { public void on(int w) { } }).show();
    }

    /** the situation for start: the lock screen's rules (Situ), limited to what matters with the phone in hand */
    int startSitu(HudRenderer.Data d, long now) {
        if (!sp.getBoolean("msSitu", true)) return 0;
        int m = Situ.mode(sp, d, now);
        return m == Situ.NAVIGATING || m == Situ.DRIVING || m == Situ.TIMER || m == Situ.TRANSIT || m == Situ.MOVING || m == Situ.MEETING ? m : 0;
    }

    /** a tap on the situation tile: open what it is about */
    void situTap() {
        int m = grid.situNow;
        int ni = m == Situ.NAVIGATING ? Situ.nav() : m == Situ.TIMER ? Situ.timerNote : -1;
        if (ni >= 0 && ni < Link.nIntent.length && Link.nIntent[ni] != null) { try { Link.nIntent[ni].send(); return; } catch (Throwable ignored) { } }
        if (m == Situ.TIMER) startIntent(new Intent("android.intent.action.SHOW_TIMERS"));
        else if (m == Situ.MEETING) startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR));
        else if (m == Situ.DRIVING && Link.mPkg != null) openPkg(Link.mPkg);
        else if (m == Situ.TRANSIT) { android.location.Location f = Places.fresh(l); if (f != null) { Transit.triedAt = 0; Transit.near(f.getLatitude(), f.getLongitude()); } }
    }

    String tileName(Tile t) { HudLauncher.App a = t.kind == K_APP ? app(t.key) : null; return a != null ? a.label : kindName(t.kind); }

    /** put t (and anything stacked on it) on another tile of this page; the stack takes that tile's size */
    void stackOnto(final Tile t, final ArrayList<Tile> L) {
        final ArrayList<Tile> others = new ArrayList<Tile>();
        for (Tile u : L) if (u != t && u.kind != K_WIDGET) others.add(u);
        if (others.isEmpty()) { Metro.toast(l, "No other tile to stack onto"); return; }
        String[] names = new String[others.size()];
        for (int i = 0; i < names.length; i++) names[i] = tileName(others.get(i)) + (others.get(i).stack != null ? "  \u00b7  stack of " + others.get(i).faces() : "");
        l.glass().list("stack " + tileName(t).toLowerCase(Locale.getDefault()) + " onto", names, -1, new Glass.Pick() { public void on(int w) {
            Tile target = others.get(w);
            if (target.stack == null) target.stack = new ArrayList<Tile>();
            target.stack.add(new Tile(t.kind, t.size, t.key));
            if (t.stack != null) target.stack.addAll(t.stack);
            L.remove(t);
            target.face = target.stack.size();                    // show the tile just stacked
            saveCur(); refresh();
            Metro.toast(l, "Stacked \u00b7 swipe the tile sideways to flip through");
        } }).show();
    }

    /** the album art's most saturated common colour, lifted to be readable on black; cyan without art */
    android.graphics.Bitmap artFor; int artCol = 0xFF7DCFFF;
    int artColour() {
        android.graphics.Bitmap b = Link.mArt;
        if (b == null || b.isRecycled()) return 0xFF7DCFFF;
        if (b == artFor) return artCol;
        artFor = b;
        try {
            android.graphics.Bitmap sm = android.graphics.Bitmap.createScaledBitmap(b, 24, 24, true);
            float[] bins = new float[24], hsv = new float[3]; float[][] acc = new float[24][3];
            for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
                android.graphics.Color.colorToHSV(sm.getPixel(x, y), hsv);
                if (hsv[1] < 0.25f || hsv[2] < 0.25f) continue;
                int k = ((int) (hsv[0] / 15)) % 24; float w = hsv[1] * hsv[2];
                bins[k] += w; acc[k][0] += hsv[0] * w; acc[k][1] += hsv[1] * w; acc[k][2] += hsv[2] * w;
            }
            int best = 0; for (int k = 1; k < 24; k++) if (bins[k] > bins[best]) best = k;
            if (bins[best] <= 0) return artCol = 0xFF7DCFFF;
            float hh = acc[best][0] / bins[best];
            artCol = android.graphics.Color.HSVToColor(new float[]{hh, 0.55f, 0.95f});   // the hue, at Tokyo Night's pastel strength
        } catch (Throwable e) { artCol = 0xFF7DCFFF; }
        return artCol;
    }

    // ------------------------------------------------------------------ control tiles
    static String enc(String s) { try { return java.net.URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }
    static String dec(String s) { try { return s == null ? "" : java.net.URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s == null ? "" : s; } }

    /** speed dial: {name, number} */
    String[] contact(Tile t) { String[] f = dec(t.key).split("\\|", 2); return new String[]{f[0], f.length > 1 ? f[1] : ""}; }

    /** contacts with a number, by name; pick one for a new speed-dial tile, or for t */
    void pickContact(final Tile t) {
        if (l.checkSelfPermission("android.permission.READ_CONTACTS") != 0) { l.requestPermissions(new String[]{"android.permission.READ_CONTACTS"}, 44); return; }
        final ArrayList<String[]> L = new ArrayList<String[]>();
        android.database.Cursor c = null;
        try {
            c = l.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC");
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            while (c != null && c.moveToNext() && L.size() < 600) {
                String n = c.getString(0), num = c.getString(1);
                if (n == null || num == null || !seen.add(n + num.replaceAll("[^0-9+]", ""))) continue;
                L.add(new String[]{n, num});
            }
        } catch (Throwable ignored) { } finally { if (c != null) c.close(); }
        if (L.isEmpty()) { Metro.toast(l, "No contacts with a number"); return; }
        String[] rows = new String[L.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = L.get(i)[0] + "  ·  " + L.get(i)[1];
        l.glass().list("speed dial", rows, -1, new Glass.Pick() { public void on(int w) {
            String key = enc(L.get(w)[0] + "|" + L.get(w)[1]);
            if (t != null) t.key = key; else cur().add(new Tile(K_CONTACT, S_SMALL, key));
            saveCur(); refresh();
        } }).show();
    }

    void call(Tile t) {
        String num = contact(t)[1];
        if (num.isEmpty()) { pickContact(t); return; }
        boolean can = l.checkSelfPermission("android.permission.CALL_PHONE") == 0;
        startIntent(new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(num))));
    }

    void message(Tile t) {
        String num = contact(t)[1];
        if (!num.isEmpty()) startIntent(new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(num))));
    }

    /** the contact in the system's contacts editor (or a new one with this number) */
    void editContact(Tile t) {
        String num = contact(t)[1];
        long id = -1;
        android.database.Cursor c = null;
        try {
            c = l.getContentResolver().query(android.net.Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI, android.net.Uri.encode(num)),
                    new String[]{android.provider.ContactsContract.PhoneLookup._ID}, null, null, null);
            if (c != null && c.moveToFirst()) id = c.getLong(0);
        } catch (Throwable ignored) { } finally { if (c != null) c.close(); }
        Intent i = id >= 0 ? new Intent(Intent.ACTION_EDIT, android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI, id))
                : new Intent(Intent.ACTION_INSERT_OR_EDIT).setType(android.provider.ContactsContract.Contacts.CONTENT_ITEM_TYPE).putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, num);
        startIntent(i.putExtra("finishActivityOnSaveCompleted", true));
    }

    /** counter: {name, count} */
    String[] counter(Tile t) { String[] f = dec(t.key).split("\\|", 2); return new String[]{f[0], f.length > 1 ? f[1] : "0"}; }

    /** add d (Integer.MIN_VALUE resets) */
    void count(Tile t, int d) {
        String[] f = counter(t);
        int n; try { n = Integer.parseInt(f[1].trim()); } catch (NumberFormatException e) { n = 0; }
        n = d == Integer.MIN_VALUE ? 0 : Math.max(0, n + d);
        t.key = enc(f[0] + "|" + n);
        saveCur();
        if (d > 0) MetroFx.both(grid, MetroFx.TICK);
        grid.invalidate();
    }

    /** checklist items: {done "0"/"1", text}, one per line */
    ArrayList<String[]> checks(Tile t) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : dec(t.key).split("\n")) { if (ln.isEmpty()) continue; String[] f = ln.split("\\|", 2); L.add(new String[]{f[0], f.length > 1 ? f[1] : ""}); }
        return L;
    }

    void saveChecks(Tile t, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] x : L) { if (b.length() > 0) b.append('\n'); b.append(x[0]).append('|').append(x[1].replace('\n', ' ')); }
        t.key = enc(b.toString()); saveCur(); grid.invalidate();
    }

    void addCheck(final Tile t) {
        askText("new item", "", new NameCb() { public void on(String n) { ArrayList<String[]> L = checks(t); L.add(new String[]{"0", n}); saveChecks(t, L); } });
    }

    /** the timer tile: its minutes go to Samsung Clock's timer, started without opening it */
    int timerMin(Tile t) { try { return Math.max(1, Math.min(90, Integer.parseInt(t.key))); } catch (Exception e) { return 5; } }

    void timer(Tile t) {
        int m = timerMin(t);
        try {
            l.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, m * 60)
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Metro.toast(l, "Timer · " + m + " min"); MetroFx.pattern(l, MetroFx.SENT);
            Situ.startedTimer(l, m * 60);
        } catch (Throwable e) { Metro.toast(l, "No clock app takes timers"); }
    }

    /** sound, vibrate, silent */
    void ringer() {
        android.media.AudioManager am = (android.media.AudioManager) l.getSystemService(Context.AUDIO_SERVICE);
        int rm = am.getRingerMode();
        try { am.setRingerMode(rm == 2 ? 1 : rm == 1 ? 0 : 2); }
        catch (SecurityException e) { am.setRingerMode(2); Metro.toast(l, "Silent needs Do Not Disturb access"); }
        grid.invalidate();
    }

    // Netwatch: network type, VPN, private DNS and the time to connect to two resolvers; a tap scans again
    volatile String nwNet = "--", nwVpn = "--", nwDns = "--", nwPing = "--"; volatile long nwAt, nwScanAt;

    void netScan() {
        nwScanAt = SystemClock.uptimeMillis(); grid.decFrom = nwScanAt; grid.invalidate();
        final Context ac = l.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            try {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager) ac.getSystemService(Context.CONNECTIVITY_SERVICE);
                android.net.Network n = cm.getActiveNetwork();
                android.net.NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
                boolean vpn = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
                String net = "NO NET";
                for (android.net.Network m : cm.getAllNetworks()) {
                    android.net.NetworkCapabilities u = cm.getNetworkCapabilities(m);
                    if (u == null || u.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) continue;
                    if (u.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) { net = "WIFI"; break; }
                    if (u.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) net = "MOBILE";
                }
                nwNet = net; nwVpn = vpn ? "ON" : "OFF";
                String mode = android.provider.Settings.Global.getString(ac.getContentResolver(), "private_dns_mode");
                String host = android.provider.Settings.Global.getString(ac.getContentResolver(), "private_dns_specifier");
                nwDns = "hostname".equals(mode) && host != null ? host.toUpperCase(Locale.ROOT) : "opportunistic".equals(mode) ? "AUTO" : "off".equals(mode) ? "OFF" : "AUTO";
                StringBuilder b = new StringBuilder();
                for (String[] hp : new String[][]{{"1.1.1.1", "443"}, {"8.8.8.8", "53"}}) {
                    long t0 = System.nanoTime();
                    java.net.Socket s = new java.net.Socket();
                    try { s.connect(new java.net.InetSocketAddress(hp[0], Integer.parseInt(hp[1])), 1500); b.append(b.length() > 0 ? " · " : "").append((System.nanoTime() - t0) / 1000000).append(" MS"); }
                    catch (Throwable e) { b.append(b.length() > 0 ? " · " : "").append("LOST"); }
                    finally { try { s.close(); } catch (Throwable ignored) { } }
                }
                nwPing = b.toString();
            } catch (Throwable ignored) { }
            nwAt = System.currentTimeMillis();
            grid.post(new Runnable() { public void run() { grid.invalidate(); } });
        } }).start();
    }

    /** the detail face (tap a tile's cut corner): {label, value} rows */
    ArrayList<String[]> backRows(Tile t, HudRenderer.Data d) {
        ArrayList<String[]> R = new ArrayList<String[]>();
        long now = System.currentTimeMillis();
        if (t.kind == K_APP) {
            HudLauncher.App a = app(t.key);
            if (a != null) {
                R.add(new String[]{"RUNS", String.valueOf(a.launches)});
                R.add(new String[]{"LAST", a.last > 0 ? ago(now - a.last) : "--"});
                long[] u = grid.usageOf(a.cn.getPackageName());
                if (u != null && u.length > 0) R.add(new String[]{"TODAY", u[0] / 60000 + " MIN"});
                R.add(new String[]{"RARITY", l.rarity(a) + ""});
            }
        } else if (t.kind == K_CLOCK) {
            Calendar k = Calendar.getInstance();
            R.add(new String[]{"WEEK", String.valueOf(k.get(Calendar.WEEK_OF_YEAR))});
            R.add(new String[]{"DAY", k.get(Calendar.DAY_OF_YEAR) + " / " + k.getActualMaximum(Calendar.DAY_OF_YEAR)});
            R.add(new String[]{"ZONE", java.util.TimeZone.getDefault().getID().toUpperCase(Locale.ROOT)});
            long up = SystemClock.elapsedRealtime() / 60000;
            R.add(new String[]{"UPTIME", (up / 1440 > 0 ? up / 1440 + "D " : "") + (up / 60) % 24 + "H " + up % 60 + "M"});
        } else if (t.kind == K_MUSIC) {
            R.add(new String[]{"TRACK", Link.mTitle == null ? "--" : Link.mTitle});
            R.add(new String[]{"ARTIST", Link.mArtist == null ? "--" : Link.mArtist});
            if (Link.mDur > 0) R.add(new String[]{"LENGTH", Link.mDur / 60000 + ":" + String.format(Locale.US, "%02d", (Link.mDur / 1000) % 60)});
            R.add(new String[]{"PLAYER", Link.mPkg == null ? "--" : Link.mPkg});
        } else if (t.kind == K_CONTACT) {
            R.add(new String[]{"NUMBER", contact(t)[1]});
            R.add(new String[]{"TAP", "CALL"}); R.add(new String[]{"CORNER", "MESSAGE"});
        } else if (d != null && (t.kind == K_SYS || (t.kind >= K_BATT && t.kind < K_HACK))) {
            R.add(new String[]{"BATTERY", d.battery + " %" + (d.charging ? " · CHARGING" : "")});
            if (d.fullInMs > 0) R.add(new String[]{"FULL IN", d.fullInMs / 3600000 + "H " + (d.fullInMs / 60000) % 60 + "M"});
            long up = SystemClock.elapsedRealtime() / 60000;
            R.add(new String[]{"UPTIME", (up / 1440 > 0 ? up / 1440 + "D " : "") + (up / 60) % 24 + "H " + up % 60 + "M"});
            R.add(new String[]{"ANDROID", Build.VERSION.RELEASE + " · SDK " + Build.VERSION.SDK_INT});
        } else if (d != null && (t.kind == K_AURORA || (t.kind >= K_WIND && t.kind < K_BATT))) {
            for (Object[] r : skyRows(t, d)) { R.add(new String[]{String.valueOf(r[0]), String.valueOf(r[1])}); if (R.size() >= 5) break; }
        }
        if (R.isEmpty()) R.add(new String[]{kindName(t.kind).toUpperCase(Locale.ROOT), "NO DETAIL"});
        return R;
    }

    void renamePivot() {
        final String old = pivotName(page);
        askName("rename pivot", old, new NameCb() { public void on(String n) {
            if (n.isEmpty() || pivotNames.contains(n) || n.equals("sys") || n.equals("start") || n.equals("sky")) return;
            int i = pivotNames.indexOf(old);
            if (i < 0) return;
            pivotNames.set(i, n);
            ArrayList<Tile> L = extraTiles.remove(old);
            if (L != null) extraTiles.put(n, L);
            String v = sp.getString("msPv_" + old, null);
            SharedPreferences.Editor e = sp.edit().remove("msPv_" + old);
            if (v != null) e.putString("msPv_" + n, v);
            e.apply();
            savePivots(); fillHeader(); glowPivots(); hintText();
        } });
    }

    /** pull at the top, or the pivot menu: the page decodes in again with fresh data */
    void refreshPivot() {
        MetroFx.both(grid, MetroFx.SWEEP);
        if (Link.installed(l)) Link.send(l, "refresh", null, 0);
        for (Tile t : cur()) if (t.kind == K_SHELL && Termux.allowed(l)) { TermuxKit.at.remove(shellCmd(t)); TermuxKit.refresh(l, shellCmd(t), 0, grid.redrawSoon); }
        if (has(K_NETW)) netScan();
        l.loadApps();
        grid.turnstileIn();
        grid.invalidate();
    }

    void startIntent(Intent i) {
        try { l.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    void tap(Tile t) {
        if (t.kind != K_ADD && t.kind != K_SITU) { Morph.record(l, Morph.key(t)); if (page == P_START) Learn.tileYes(l, Morph.key(t), 1); }
        if (page == P_START && t.kind != K_ADD) {                  // taps now saved: an app not on your own tabs, or a live tile
            boolean own = false;
            if (t.kind == K_APP) for (Tile o : tiles) if (o.kind == K_APP && t.key != null && t.key.equals(o.key)) own = true;
            if (!own) Flow.saved(l, t.kind == K_APP ? 2 : 1);
        }
        if (t.orig != null) { Tile o = t.orig; o.back = t.back; t = o; }   // auto-arranged copies act on the saved tile
        switch (t.kind) {
            case K_APP: {
                final HudLauncher.App a = app(t.key);
                if (a != null) { grid.turnstileOut(); grid.postDelayed(new Runnable() { public void run() { l.launch(a); } }, 180); }
                break;
            }
            case K_CLOCK: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;   // the clock app's alarms (Samsung Clock)
            case K_AURORA: if (page == P_START) setPage(skyPage()); else skyText(t); break;   // start: go to sky; on sky: the readout
            case K_WX: openWeather(); break;
            case K_PHOTOS:
                if (!photos.allowed()) photos.ask();
                else startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY));
                break;
            case K_CAL: startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)); break;
            case K_MUSIC:
                if (Link.mediaActive()) {                          // left quarter: previous, right quarter: next, else play / pause
                    float fx = (grid.dx0 - t.r.left) / t.r.width();
                    boolean longForm = Link.mDur > 20 * 60000L;        // a podcast or audiobook: skip 30 s back and forth instead of tracks
                    if (longForm && t.size != S_SMALL && (fx < 0.25f || fx > 0.75f)) {
                        long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
                        Link.send(l, "media", "seek:" + Math.max(0, Math.min(Link.mDur, pos + (fx < 0.25f ? -30000 : 30000))), 0);
                    } else
                    Link.send(l, "media", t.size != S_SMALL && fx < 0.25f ? "prev" : t.size != S_SMALL && fx > 0.75f ? "next" : "toggle", 0);
                    grid.postDelayed(new Runnable() { public void run() { grid.invalidate(); } }, 400);
                }
                else startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC));
                break;
            case K_SYS: case K_BATT: case K_POWER: case K_TEMP: startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); break;
            case K_NET: startIntent(new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")); break;
            case K_BT: startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); break;
            case K_DISK: startIntent(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); break;
            case K_RAM: case K_THERM: case K_UP: case K_OS: startIntent(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)); break;
            case K_ADD: addMenu(); break;
            case K_THREAT: openSys(); break;                       // the details are in the sys sheet
            case K_MAP: {
                HudRenderer.Data d = HudBus.data;
                if (d != null && !Double.isNaN(d.obsLat)) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?z=17", d.obsLat, d.obsLon))));
                else openPkg("com.google.android.apps.maps");
                break;
            }
            case K_GIGS: {
                float y = grid.dy0;
                for (float[] row : grid.gigRows) if (y >= row[0] && y < row[1]) {
                    int i = (int) row[2];
                    if (i < 0) { startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)); return; }
                    ArrayList<String[]> G = gigs();
                    if (i < G.size()) {
                        boolean was = "1".equals(G.get(i)[0]);
                        G.get(i)[0] = was ? "0" : "1"; saveGigs(G);
                        if (!was) { Cyber.addXp(l, 25); MetroFx.pattern(l, MetroFx.GIG); Metro.toast(l, "Task done \u00b7 +25 XP"); }
                        grid.invalidate();
                    }
                    return;
                }
                addGig();
                break;
            }
            case K_PLACE: {
                String q = place(t)[1];
                if (q.isEmpty()) { setPlace(t); break; }
                try { startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(q)))); }
                catch (Throwable e) { startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(q)))); }
                break;
            }
            case K_SHELL:
                if (!Termux.allowed(l)) { l.requestPermissions(new String[]{Termux.PERM}, HudLauncher.RC_TERMUX); break; }
                if (grid.dy0 < t.r.top + 28 * dp) { inlineShell(t); break; }   // the "$" line: type a command right there
                TermuxKit.at.remove(shellCmd(t));
                TermuxKit.refresh(l, shellCmd(t), 0, grid.redrawSoon);
                grid.invalidate();
                break;
            case K_FEED: {                                        // the gig under the finger: open it
                float y = grid.dy0;
                for (float[] row : grid.feedRows) if (y >= row[0] && y < row[1]) { openNote((int) row[2]); return; }
                break;
            }
            case K_TIMER: timer(t); break;
            case K_SITU: situTap(); break;
            case K_BED: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case K_CODE: {
                String[] cd = Moments.code();
                if (cd != null) {
                    ((android.content.ClipboardManager) l.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("code", cd[0]));
                    Metro.toast(l, "Copied " + cd[0]);
                }
                break;
            }
            case K_PARCEL: {
                int pi = Moments.parcel();
                if (pi < 0) break;
                String pc = Moments.pickupNote(pi) ? Moments.pickup(pi)[0] : null;   // a pickup code: on the clipboard as well
                if (pc != null) { ((android.content.ClipboardManager) l.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("code", pc)); Metro.toast(l, "Copied " + pc); }
                openNote(pi);
                break;
            }
            case K_LEAVE: {
                Moments.Leave lv = Moments.leave(l, HudBus.data, false);
                if (lv != null) startIntent(Moments.navigate(lv.place, lv.ll, lv.mode));   // straight into Maps' navigation in the mode that fits
                break;
            }
            case K_GO: {                                          // Maps' own Home / Work shortcut, else navigation to TN-HUD's
                String to = "work".equals(Places.leavingSoon(l)) ? "home" : "work";
                HudLauncher.App mp = byPkg("com.google.android.apps.maps");
                boolean done = false;
                if (mp != null) for (Object[] sc : l.shortcuts(mp)) {
                    String lb = String.valueOf(sc[0]).toLowerCase(Locale.ROOT);
                    if (lb.contains(to) || (to.equals("home") && (lb.contains("zuhause") || lb.contains("hjem"))) || (to.equals("work") && (lb.contains("arbeit") || lb.contains("jobb")))) { l.startShortcut(sc[1]); done = true; break; }
                }
                if (!done) { double[] pl = Places.place(l, to); if (pl != null) startIntent(Moments.navigate(to, pl, Habits.mode() == Habits.M_BIKE ? "bike" : HudBus.data != null && Devices.connected().size() > 0 && carNow() ? "drive" : "walk")); }
                break;
            }
            case K_FLIGHT: { Moments.Flight fl = Moments.flight(); if (fl != null) openNote(fl.note); break; }
            case K_CHARGE: startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); break;
            case K_UNANS: {
                Moments.Unans u = Moments.unanswered(l);
                if (u == null) break;
                if (u.note >= 0) openNote(u.note); else if (u.number != null) startIntent(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + u.number)));
                break;
            }
            case K_GOLDEN: startIntent(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); break;
            case K_NAV: openPkg(Situ.nav() >= 0 ? Link.nPkg[Situ.nav()] : "com.google.android.apps.maps"); break;
            case K_PATHS: startIntent(new Intent(l, TracksAct.class)); break;
            case K_PARK: { double[] pk = Life.parked(); if (pk != null) startIntent(Moments.navigate("car", new double[]{pk[0], pk[1]}, "walk")); break; }
            case K_SNOOP: startIntent(new Intent(l, InsightAct.class).putExtra("page", 0)); break;
            case K_UPDATES: case K_LOOPS: startIntent(new Intent(l, InsightAct.class).putExtra("page", t.kind == K_UPDATES ? 2 : 3)); break;
            case K_TRIP: case K_LOAD: case K_FOCUSWIN: startIntent(new Intent(l, InsightAct.class).putExtra("page", t.kind == K_TRIP ? 1 : 3)); break;
            case K_DEAD: Metro.toast(l, "Signal usually drops just ahead: load what you need now"); break;
            case K_ASK: {                                         // teach mode: today's question
                final String[] qq = Features.question(l);
                if (qq == null) break;
                final java.util.ArrayList<String> keys = new java.util.ArrayList<String>(), names = new java.util.ArrayList<String>();
                if ("morning".equals(qq[0])) for (HudLauncher.App a : l.apps) if (!l.hidden(a) && a.launches > 0) { keys.add(a.key); names.add(a.label); if (keys.size() >= 12) break; }
                final String[] opts = Features.options(l, qq[0], names);
                l.glass().list(qq[1], opts, -1, new Glass.Pick() { public void on(int w) { Features.answer(l, qq[0], opts[w], keys, w); Metro.toast(l, "Learnt"); recomposeNow(); } }).show();
                break;
            }
            case K_SLOT: case K_REMIND: {                          // the to-dos, in full
                java.util.ArrayList<String> td = t.kind == K_REMIND ? Flow.reminders : todo();
                if (!td.isEmpty()) l.glass().list(t.kind == K_REMIND ? "Here: to do" : "Free time: to do", td.toArray(new String[0]), -1, null).show();
                break;
            }
            case K_DELAY: { Moments.Leave lv = Moments.leave(l, HudBus.data, carNow()); if (lv != null) startIntent(Moments.navigate(lv.place, lv.ll, "transit")); else setPage(P_START); break; }
            case K_AWAY: l.openPanel(); Habits.awayShownUntil = 0; recompose(); break;   // read: the digest goes
            case K_ROUTINE: {
                sp.edit().putBoolean("lnAutoQuiet", true).putBoolean("lnAutoQuietAsked", true).apply();
                Habits.routineTick(l);
                Metro.toast(l, "TN-HUD will silence the phone here at this hour, and turn the sound back on when you leave");
                recompose();
                break;
            }
            case K_UNUSUAL:
            case K_WEEK: {                                        // the phone's own screen-time screen
                Intent wi = null;
                for (String pk : new String[]{"com.samsung.android.forest", "com.google.android.apps.wellbeing"}) { wi = l.getPackageManager().getLaunchIntentForPackage(pk); if (wi != null) break; }
                startIntent(wi != null ? wi : new Intent(android.provider.Settings.ACTION_SETTINGS));
                break;
            }
            case K_FOCUS: {                                       // focus on until the block ends, or off again
                Moments.Busy bz = Moments.busyNow(l);
                if (Moments.focusing(l)) { Moments.focus(l, 0); Metro.toast(l, "Focus off"); }
                else if (bz != null) {
                    if (Moments.focus(l, bz.end)) Metro.toast(l, "Focus until " + Compose.clock(bz.end));
                    else startIntent(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                }
                recompose();
                break;
            }
            case K_RAIL: { Moments.Rail rl = Moments.rail(); if (rl != null) openNote(rl.note); break; }
            case K_DRY: { HudRenderer.Data dd = HudBus.data; if (dd != null && dd.lkRain != null) Metro.toast(l, dd.lkRain.toLowerCase(Locale.getDefault())); break; }
            case K_TRAVEL: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case K_JOIN: { String u = dec(t.key).split("\\|", 2)[0]; startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))); break; }
            case K_CHAT: { for (int i = 0; i < Link.nKey.length; i++) if (Link.nKey[i].equals(t.key)) { openNote(i); break; } break; }
            case K_DEPART: { android.location.Location f = Places.fresh(l); if (f != null) { Transit.triedAt = 0; Transit.near(f.getLatitude(), f.getLongitude()); MetroFx.both(grid, MetroFx.SWEEP); } break; }
            case K_DEVS: startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); break;
            case K_RINGER: ringer(); break;
            case K_CONTACT:
                if (grid.dx0 > t.r.left + t.r.width() * 0.6f && grid.dy0 > t.r.top + t.r.height() * 0.62f) message(t); else call(t);   // the MSG corner
                break;
            case K_COUNT: count(t, 1); break;
            case K_CHECK: {
                float y = grid.dy0;
                for (float[] row : grid.checkRows) if (row[3] == t.r.top && y >= row[0] && y < row[1]) {
                    int i = (int) row[2];
                    if (i < 0) { addCheck(t); return; }
                    ArrayList<String[]> L = checks(t);
                    if (i < L.size()) { boolean was = "1".equals(L.get(i)[0]); L.get(i)[0] = was ? "0" : "1"; saveChecks(t, L); if (!was) MetroFx.pattern(l, MetroFx.GIG); }
                    return;
                }
                addCheck(t);
                break;
            }
            case K_NETW: netScan(); break;
            case K_HACK: Cyber.quickhacks(this); break;
            case K_DOC: if (sysOpen) closeSys(); Cyber.ripperdoc(this); break;
            case K_BD: if (sysOpen) closeSys(); Cyber.braindance(this); break;
            default: if (t.kind >= K_WIND && t.kind < K_BATT) skyText(t); break;   // sky tiles: the old text HUD readout
        }
    }

    // ------------------------------------------------------------------ scroll container: pull down at the top, swipe left
    boolean scanning, scanTouch;

    final class StartScroll extends ScrollView {
        float x0, y0; boolean atTop, hTrack; long t0;
        StartScroll(Context c) { super(c); }
        /** panorama motion: the big header and its sub line scroll at about half the speed of the tiles */
        @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
            super.onScrollChanged(x, y, ox, oy);
            float py = y * 0.45f;
            Topo.homeDim = y / (float) Math.max(1, getHeight());   // the map fades as the tiles scroll over it
            if (view != null) view.invalidate();
            if (head != null) head.setTranslationY(py);
            sub.setTranslationY(py * 0.8f);
        }
        final Runnable scanOn = new Runnable() { public void run() { scanning = true; MetroFx.both(grid, MetroFx.SHEET); grid.invalidate(); } };
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int act = e.getActionMasked();
            // scanner: hold two fingers on start for a moment; lift to end
            if (act == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && grid.dragging == null) {
                MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                hTrack = false; scanTouch = true; postDelayed(scanOn, 350);
                return true;
            }
            if (scanTouch) {
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) { scanTouch = false; removeCallbacks(scanOn); if (scanning) { scanning = false; grid.invalidate(); } }
                return true;
            }
            if (act == MotionEvent.ACTION_DOWN) {
                x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); atTop = getScrollY() == 0; hTrack = false;
            }
            else if (act == MotionEvent.ACTION_MOVE && grid.dragging == null && grid.ctl == null && grid.stackT == null) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                if (!hTrack && Math.abs(dx) > ViewConfiguration.get(getContext()).getScaledTouchSlop() * 1.5f && Math.abs(dx) > 1.6f * Math.abs(dy)) {
                    hTrack = true;                                  // a sideways drag: the page follows the finger
                    MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                }
                if (hTrack) { drag(dx); return true; }
            }
            else if (hTrack && (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL)) {
                hTrack = false;
                float dx = e.getRawX() - x0, w = getWidth();
                float v = dx / Math.max(1, e.getEventTime() - t0) * 1000f / dp;      // dp per second
                boolean go = act == MotionEvent.ACTION_UP && (Math.abs(dx) > w * 0.22f || (Math.abs(v) > 700 && Math.abs(dx) > 24 * dp));
                if (dx > 0 && page == P_START) {                    // sys: open from where the finger left it, or settle back
                    if (go || sysFrac > 0.35f) openSys(); else closeSys();
                    return true;
                }
                if (!go) { springBack(); return true; }
                if (dx < 0) { if (page < lastPage()) setPage(page + 1, grid.getTranslationX()); else springBack(); }   // start -> sky -> yours (the app list has its own button)
                else if (page > P_START) setPage(page - 1, grid.getTranslationX());                   // sky -> start
                return true;
            }
            else if (act == MotionEvent.ACTION_UP) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                String g = null;
                if (atTop && dy > 120 * dp && dy > 1.4f * Math.abs(dx))
                    g = x0 > getResources().getDisplayMetrics().widthPixels * 0.6f ? Gestures.DOWN_RIGHT : Gestures.DOWN_LEFT;
                boolean left = dx < -110 * dp && Math.abs(dx) > 1.6f * Math.abs(dy), right = dx > 110 * dp && Math.abs(dx) > 1.6f * Math.abs(dy);
                if (grid.dragging != null || grid.ctl != null || grid.stackT != null) return super.dispatchTouchEvent(e);
                if (atTop && dy > 56 * dp && dy <= 120 * dp && dy > 1.4f * Math.abs(dx)) {   // a short pull at the top: refresh (a long one runs the gesture)
                    MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                    refreshPivot();
                    return true;
                }
                if (g != null || left || (right && page > P_SYS)) {
                    MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                    if (left) { if (page < lastPage()) setPage(page + 1); }   // sys <- start -> sky -> yours
                    else if (right) setPage(page - 1);
                    else l.run(g);
                    return true;
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }

    // ================================================================== sys: a cyberpunk-meets-Metro side sheet
    //  Slides in over start from the edge set in settings (msSysEdge, msSysSize; swipe right on start, or tap "sys"): a neon edge, a shell prompt, and live
    //  readouts as rows with htop-style tick meters. Tap a row for its Android settings screen; tap outside, swipe
    //  left, back or home to close.
    FrameLayout sysLayer, sysPane;
    SysSheet sysSheet;
    ScrollView sysWrap;
    View sysScrim;
    boolean sysOpen;
    int sysEdge = -1, sysSize = -1;                                // built for: edge 0 left, 1 right, 2 top, 3 bottom; size 0 half, 1 wide, 2 full
    static final float[] SYS_FRAC = {0.5f, 0.84f, 1f};

    /** (re)build the sheet when it's closed and its edge or size pref has changed */
    void ensureSys() {
        int e = Math.max(0, Math.min(3, sp.getInt("msSysEdge", 0))), z = Math.max(0, Math.min(2, sp.getInt("msSysSize", 1)));
        if (sysLayer != null && (e != sysEdge || z != sysSize) && !sysOpen && sysLayer.getVisibility() != View.VISIBLE) {
            view.removeView(sysLayer); sysLayer = null;
            scroll.setTranslationX(0); scroll.setTranslationY(0);
        }
        if (sysLayer == null) { sysEdge = e; sysSize = z; buildSys(); }
    }

    boolean sysVert() { return sysEdge >= 2; }
    /** -1 when the sheet hides towards the left or top, +1 towards the right or bottom */
    float sysSign() { return sysEdge == 0 || sysEdge == 2 ? -1 : 1; }

    void buildSys() {
        sysLayer = new FrameLayout(l);
        sysLayer.setVisibility(View.GONE);
        sysScrim = new View(l);
        sysScrim.setBackgroundColor(0xB3000000);
        sysScrim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeSys(); } });
        sysLayer.addView(sysScrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sysSheet = new SysSheet(l);
        sysWrap = new ScrollView(l) {                               // the sheet scrolls when its rows run past its edge
            float iy;
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                // a top or bottom sheet: a drag towards its edge closes it once the rows can't scroll that way
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) iy = e.getY();
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && sysVert()) {
                    float dy = e.getY() - iy;
                    if (sysEdge == 2 && dy < 0 && !canScrollVertically(1)) return false;
                    if (sysEdge == 3 && dy > 0 && !canScrollVertically(-1)) return false;
                }
                return super.onInterceptTouchEvent(e);
            }
        };
        sysWrap.setVerticalScrollBarEnabled(false);
        sysWrap.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sysWrap.addView(sysSheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sysPane = new FrameLayout(l);
        sysPane.setBackgroundColor(0xF5000000);
        sysPane.addView(sysWrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View edge = new View(l) {                                  // the neon line on the sheet's inner side
            final Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float W = getWidth(), H = getHeight(), g = 3 * dp, t = 1.5f * dp;
                if (sysSize == 2) return;                           // full screen: no inner side
                RectF line = new RectF(), glow = new RectF();
                if (sysEdge == 0) { line.set(W - t, 0, W, H); glow.set(W - g, 0, W + g, H); }
                else if (sysEdge == 1) { line.set(0, 0, t, H); glow.set(-g, 0, g, H); }
                else if (sysEdge == 2) { line.set(0, H - t, W, H); glow.set(0, H - g, W, H + g); }
                else { line.set(0, 0, W, t); glow.set(0, -g, W, g); }
                if (grid.cyber()) {
                    ep.setMaskFilter(new android.graphics.BlurMaskFilter(8 * dp, android.graphics.BlurMaskFilter.Blur.NORMAL));
                    ep.setColor(Metro.accent(0x99)); c.drawRect(glow, ep); ep.setMaskFilter(null);
                }
                ep.setColor(Metro.ACCENT); c.drawRect(line, ep);
            }
        };
        sysPane.addView(edge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int ext = Math.round(sysExt());
        FrameLayout.LayoutParams lp = sysVert()
            ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ext, sysEdge == 2 ? Gravity.TOP : Gravity.BOTTOM)
            : new FrameLayout.LayoutParams(ext, ViewGroup.LayoutParams.MATCH_PARENT, sysEdge == 0 ? Gravity.START : Gravity.END);
        sysLayer.addView(sysPane, lp);
        view.addView(sysLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    float sysFrac;                                                 // 0 closed .. 1 open (follows the finger while dragging)

    /** the sheet's size along the axis it slides on */
    float sysExt() {
        android.util.DisplayMetrics m = l.getResources().getDisplayMetrics();
        float full = sysVert() ? (view.getHeight() > 0 ? view.getHeight() : m.heightPixels) : (view.getWidth() > 0 ? view.getWidth() : m.widthPixels);
        return Math.round(full * SYS_FRAC[Math.max(0, sysSize)]);
    }

    float sysWidth() { if (sysLayer == null) ensureSys(); return sysExt(); }

    /** place the sheet at f (0..1): it slides in from its edge, the dimming fades in, start drifts aside */
    void sysProgress(float f) {
        if (sysLayer == null || !sysOpen) ensureSys();
        f = Math.max(0, Math.min(1, f));
        sysFrac = f;
        float w = sysExt(), sg = sysSign();
        sysLayer.setVisibility(View.VISIBLE);
        sysPane.animate().cancel(); sysScrim.animate().cancel(); scroll.animate().cancel();
        if (sysVert()) { sysPane.setTranslationY(sg * w * (1 - f)); scroll.setTranslationY(-sg * w * 0.12f * f); }
        else { sysPane.setTranslationX(sg * w * (1 - f)); scroll.setTranslationX(-sg * w * 0.12f * f); }
        sysScrim.setAlpha(f);
    }

    void animSys(final float to, long dur) {
        float w = sysExt(), sg = sysSign();
        android.animation.TimeInterpolator ip = to > 0 ? new android.view.animation.DecelerateInterpolator(2f) : new android.view.animation.DecelerateInterpolator(1.4f);
        android.view.ViewPropertyAnimator a = sysPane.animate(), b = scroll.animate();
        if (sysVert()) { a.translationY(sg * w * (1 - to)); b.translationY(-sg * w * 0.12f * to); }
        else { a.translationX(sg * w * (1 - to)); b.translationX(-sg * w * 0.12f * to); }
        a.setDuration(dur).setInterpolator(ip).withEndAction(new Runnable() { public void run() {
            if (to <= 0) sysLayer.setVisibility(View.GONE);
        } }).start();
        b.setDuration(dur).setInterpolator(ip).start();
        sysScrim.animate().alpha(to).setDuration(dur).setInterpolator(ip).start();
        sysFrac = to;
    }

    void openSys() {
        if (sysLayer == null || !sysOpen) ensureSys();
        boolean fresh = !sysOpen;
        if (fresh && sysLayer.getVisibility() != View.VISIBLE) sysProgress(0);
        sysOpen = true;
        HudBus.fastSample = true;                                   // the wallpaper samples every second while it's open
        if (fresh) { MetroFx.both(grid, MetroFx.SHEET); sysWrap.scrollTo(0, 0); sysSheet.openedAt = SystemClock.uptimeMillis(); }
        animSys(1, Math.max(140, Math.round(300 * (1 - sysFrac))));
        sysSheet.invalidate();
        if (pivots[P_SYS] != null) pivots[P_SYS].setTextColor(Metro.TEXT);
    }

    void closeSys() {
        if (sysLayer == null) return;
        sysOpen = false;
        HudBus.fastSample = false;
        animSys(0, Math.max(120, Math.round(240 * sysFrac)));
        glowPivots();
    }

    final class SysSheet extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
        final java.util.ArrayList<float[]> rowY = new java.util.ArrayList<float[]>();   // {top, bottom, kind}
        long openedAt;
        float x0, y0;
        final Runnable tick = new Runnable() { public void run() { invalidate(); } };

        SysSheet(Context c) { super(c); setClickable(true); }
        int contentH;

        @Override protected void onMeasure(int ws, int hs) {
            int screen = l.getResources().getDisplayMetrics().heightPixels;
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.max(screen, contentH));
        }

        float sp(float v) { return v * sd; }

        void txt(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a, boolean bold, boolean glow) {
            long age = SystemClock.uptimeMillis() - openedAt - (long) (y / Math.max(1, getHeight()) * 900);   // decodes in, top to bottom
            if (age < 520 && Metro.glitch(l)) { s = Metro.scramble(s, age / 520f, SystemClock.uptimeMillis() / 45 + (long) y); postInvalidateOnAnimation(); }
            p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(sp(size)); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(bold);
            if (glow && grid.cyber()) p.setShadowLayer(7 * dp, 0, 0, (col & 0xFFFFFF) | 0x77000000);
            c.drawText(s, x, y, p);
            p.clearShadowLayer(); p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
        }

        String dec(String s) { return s; }

        /** live wave meter: htop-style ticks that ease toward the value, and a light sweep across the lit ticks each
         *  time a new sample changes it */
        final java.util.HashMap<Integer, float[]> meters = new java.util.HashMap<Integer, float[]>();   // kind -> {shown, target, pulseAt}
        boolean moving;

        void meter(Canvas c, float x, float y, float w, float frac, int col, int key) {
            frac = Math.max(0, Math.min(1, frac));
            long up = SystemClock.uptimeMillis();
            float[] m = meters.get(key);
            if (m == null) { m = new float[]{0, frac, up}; meters.put(key, m); }
            if (Math.abs(m[1] - frac) > 0.002f) { m[1] = frac; m[2] = up; }
            m[0] += (m[1] - m[0]) * 0.16f;
            if (Math.abs(m[1] - m[0]) > 0.003f) moving = true; else m[0] = m[1];
            int n = 18;
            float g = 2 * dp, tw = (w - (n - 1) * g) / n, lit = m[0] * n;
            float sweep = (up - m[2]) / 700f;                        // 0..1 while the sweep runs
            if (sweep < 1) moving = true;
            for (int i = 0; i < n; i++) {
                float on = Math.max(0, Math.min(1, lit - i));        // the last tick fills partly
                int base = 0xFF1F2335;
                int cc = on <= 0 ? base : mix(base, col, on);
                if (sweep < 1 && on > 0) {                           // the sweep brightens the ticks it passes
                    float dist = Math.abs(i / (float) n - sweep * Math.max(0.05f, m[0]));
                    if (dist < 0.12f) cc = mix(cc, 0xFFFFFFFF, (0.12f - dist) / 0.12f * 0.55f);
                }
                p.setColor(cc);
                c.drawRect(x + i * (tw + g), y, x + i * (tw + g) + tw, y + 10 * dp, p);
            }
        }

        int mix(int a, int b, float t) {
            int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
            return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
        }

        // ---- top apps today (UsageStats; needs "Usage access"): a ps-style list, refreshed at most every 30 s
        java.util.ArrayList<Object[]> topApps = new java.util.ArrayList<Object[]>();   // {label, uid, ms, pkg}
        long topAt;
        boolean usageOk;

        boolean usageAllowed() {
            try {
                android.app.AppOpsManager ao = (android.app.AppOpsManager) l.getSystemService(Context.APP_OPS_SERVICE);
                return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), l.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
            } catch (Throwable t) { return false; }
        }

        void loadTop() {
            long now = System.currentTimeMillis();
            if (now - topAt < 30000) return;
            topAt = now;
            usageOk = usageAllowed();
            topApps.clear();
            if (!usageOk) return;
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) l.getSystemService("usagestats");
                Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
                java.util.Map<String, android.app.usage.UsageStats> m = um.queryAndAggregateUsageStats(k.getTimeInMillis(), now);
                java.util.ArrayList<android.app.usage.UsageStats> L = new java.util.ArrayList<android.app.usage.UsageStats>(m.values());
                java.util.Collections.sort(L, new java.util.Comparator<android.app.usage.UsageStats>() {
                    public int compare(android.app.usage.UsageStats a, android.app.usage.UsageStats b) { return Long.compare(b.getTotalTimeInForeground(), a.getTotalTimeInForeground()); }
                });
                android.content.pm.PackageManager pm = l.getPackageManager();
                for (android.app.usage.UsageStats u : L) {
                    String pk = u.getPackageName();
                    if (u.getTotalTimeInForeground() < 60000 || pk.equals(l.getPackageName()) || pk.startsWith("com.android.systemui") || pk.contains("launcher")) continue;
                    try {
                        android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pk, 0);
                        topApps.add(new Object[]{String.valueOf(pm.getApplicationLabel(ai)).toLowerCase(Locale.getDefault()), ai.uid, u.getTotalTimeInForeground(), pk});
                    } catch (Exception ignored) { }
                    if (topApps.size() >= 5) break;
                }
            } catch (Throwable ignored) { }
        }

        void spark(Canvas c, float x, float y, float w, float h, float[] a, int len, int head, int col) {
            if (len < 2) return;
            float mx = 1;
            for (int i = 0; i < len; i++) mx = Math.max(mx, a[(head - len + i + a.length) % a.length]);
            android.graphics.Path path = new android.graphics.Path();
            for (int i = 0; i < len; i++) {
                float v = a[(head - len + i + a.length) % a.length];
                float px = x + w * i / (len - 1), py = y + h - v / mx * h;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(col); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
        }

        String gb(double b) { return b >= 1e9 ? String.format(Locale.US, "%.1f G", b / 1073741824.0) : String.format(Locale.US, "%.0f M", b / 1048576.0); }
        String rate(float bps) { return bps >= 1e6f ? String.format(Locale.US, "%.1f MB/s", bps / 1e6f) : String.format(Locale.US, "%.0f kB/s", bps / 1e3f); }
        String dur(long ms) { long m = Math.max(0, ms) / 60000; return m >= 1440 ? (m / 1440) + "d " + (m / 60) % 24 + "h" : (m / 60) + "h " + (m % 60) + "m"; }

        void row(Canvas c, float top, int kind, String label, String value, String sub, float frac, int col, float[] spk) {
            float x = 20 * dp, w = getWidth() - 40 * dp, h = 66 * dp;
            rowY.add(new float[]{top, top + h, kind});
            txt(c, label, x, top + 16 * dp, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
            txt(c, dec(value), x, top + 16 * dp + sp(26), 24, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
            if (sub != null && sub.length() > 0) txt(c, sub, x + w, top + 16 * dp, 10, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
            float mx = x + w * 0.52f, mw = w * 0.48f;
            if (frac >= 0) meter(c, mx, top + 32 * dp, mw, frac, col, kind);
            p.setColor(0xFF15161E); c.drawRect(x, top + h - 1, x + w, top + h, p);
        }

        @Override protected void onDraw(Canvas c) {
            removeCallbacks(tick);
            float W = getWidth(), H = getHeight();
            // header: big light "sys" and a shell prompt
            float top = 64 * dp;
            txt(c, "sys", 18 * dp, top + sp(48), 60, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
            String model = Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-');
            txt(c, "tn@" + model + ":~$ sys --live", 20 * dp, top + sp(48) + 24 * dp, 11, l.mono, Metro.ACCENT, Paint.Align.LEFT, false, false);
            if ((SystemClock.uptimeMillis() / 530) % 2 == 0) {        // blinking block cursor
                p.setTypeface(l.mono); p.setTextSize(sp(11));
                float cx = 20 * dp + p.measureText("tn@" + model + ":~$ sys --live ");
                p.setColor(Metro.ACCENT); c.drawRect(cx, top + sp(48) + 14 * dp, cx + 7 * dp, top + sp(48) + 26 * dp, p);
            }
            rowY.clear();
            HudRenderer.Data d = HudBus.data;
            float y = top + sp(48) + 44 * dp;
            if (d == null) txt(c, "waiting for the HUD\u2026", 20 * dp, y + 20 * dp, 14, l.mono, Metro.DIM, Paint.Align.LEFT, false, false);
            else {
                int bc = d.charging ? Metro.GREEN : d.battery <= 15 ? Metro.RED : d.battery <= 30 ? Metro.ORANGE : Metro.GREEN;
                row(c, y, K_BATT, "BATTERY", d.battery + "%" + (d.charging ? " +" : ""), (d.voltMv > 0 ? String.format(Locale.US, "%.2f V", d.voltMv / 1000f) : "")
                        + (Float.isNaN(d.tempC) ? "" : String.format(Locale.US, " \u00B7 %.0f\u00B0", d.tempC)), d.battery / 100f, bc, null); y += 66 * dp;
                row(c, y, K_POWER, "POWER", Float.isNaN(d.pwrW) ? "--" : String.format(Locale.US, "%.1f W", d.pwrW), d.pwrIn ? "in" : "out",
                        Float.isNaN(d.pwrW) ? 0 : d.pwrW / 12f, Metro.ACCENT, null); y += 66 * dp;
                row(c, y, K_RAM, "MEMORY", d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) : "--", d.ramAvail >= 0 ? gb(d.ramAvail) + " free" : "",
                        d.ramPct / 100f, d.ramPct > 85 ? Metro.RED : 0xFF7AA2F7, null); y += 66 * dp;
                row(c, y, K_DISK, "STORAGE", gb(d.free) + " free", "of " + gb(d.total), d.total > 0 ? 1f - d.free / (float) d.total : 0, Metro.PURPLE, null); y += 66 * dp;
                // network: sparkline of download speed
                String net = d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT) + (d.carrier != null ? " \u00B7 " + d.carrier.toLowerCase(Locale.getDefault()) : "") + (d.vpn ? " \u00B7 vpn" : "");
                rowY.add(new float[]{y, y + 66 * dp, K_NET});
                txt(c, "NETWORK", 20 * dp, y + 16 * dp, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
                txt(c, "\u2193 " + rate(d.rxBps) + "  \u2191 " + rate(d.txBps), getWidth() - 20 * dp, y + 16 * dp, 10, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
                txt(c, dec(net), 20 * dp, y + 16 * dp + sp(26), 20, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
                spark(c, 20 * dp + (getWidth() - 40 * dp) * 0.52f, y + 26 * dp, (getWidth() - 40 * dp) * 0.48f, 22 * dp, d.hRx, d.hLen, d.hHead, Metro.ACCENT);
                p.setColor(0xFF15161E); c.drawRect(20 * dp, y + 66 * dp - 1, getWidth() - 20 * dp, y + 66 * dp, p);
                y += 66 * dp;
                String bt = d.btN > 0 ? d.btN + (d.btN == 1 ? " device" : " devices") : (d.btState != null && d.btState.toLowerCase(Locale.ROOT).contains("off") ? "off" : "none");
                String btSub = d.btN > 0 && d.btName[0] != null ? d.btName[0].toLowerCase(Locale.getDefault()) + (d.btLvl[0] >= 0 ? " " + d.btLvl[0] + "%" : "") : "";
                row(c, y, K_BT, "BLUETOOTH", bt, btSub, d.btN > 0 && d.btLvl[0] >= 0 ? d.btLvl[0] / 100f : -1, 0xFF7AA2F7, null); y += 66 * dp;
                String[] th = {"none", "light", "moderate", "severe", "critical", "emergency", "shutdown"};
                row(c, y, K_THERM, "THERMAL", d.thermal < 0 ? "--" : th[Math.min(6, d.thermal)], d.saver ? "saver on" : "",
                        d.thermal < 0 ? -1 : d.thermal / 6f, d.thermal >= 3 ? Metro.RED : Metro.ORANGE, null); y += 66 * dp;
                row(c, y, K_UP, "UPTIME", d.uptimeMs > 0 ? dur(d.uptimeMs) : "--", d.unlocks + " unlocks \u00B7 " + (d.steps < 0 ? "--" : d.steps) + " steps", -1, 0, null); y += 66 * dp;
                String os = d.os == null ? "--" : d.os.toLowerCase(Locale.ROOT).replace("android ", "android ");
                row(c, y, K_OS, "SYSTEM", os, d.patch != null ? "patch " + d.patch : "", -1, 0, null); y += 66 * dp;
            }
            // ---- deeper views: hardware health and the 24 h replay (the readouts above are the live state)
            y += 14 * dp;
            String[][] deep = {{"diagnostics \u203A", "battery wear \u00b7 cameras \u00b7 sensors \u00b7 display"}, {"replay \u203A", "the last 24 h"}};
            for (int k = 0; k < 2; k++) {
                rowY.add(new float[]{y - 22 * dp, y + 22 * dp, k == 0 ? K_DOC : K_BD});
                txt(c, deep[k][0], 20 * dp, y, 20, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, false);
                txt(c, deep[k][1], 20 * dp, y + 17 * dp, 11, l.mono, Metro.SUB, Paint.Align.LEFT, false, false);
                y += 52 * dp;
            }
            // ---- ps-style list of today's busiest apps
            loadTop();
            y += 18 * dp;
            txt(c, "$ top -d today", 20 * dp, y, 11, l.mono, Metro.ACCENT, Paint.Align.LEFT, false, false);
            y += 22 * dp;
            if (!usageOk) {
                rowY.add(new float[]{y - 16 * dp, y + 14 * dp, -1});
                txt(c, "grant usage access \u203A", 20 * dp, y, 13, l.mono, Metro.SUB, Paint.Align.LEFT, false, false);
                y += 30 * dp;
            } else {
                txt(c, "UID     APP                 TIME", 20 * dp, y, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
                y += 20 * dp;
                long mx = topApps.isEmpty() ? 1 : Math.max(1, (Long) topApps.get(0)[2]);
                for (int i = 0; i < topApps.size(); i++) {
                    Object[] a = topApps.get(i);
                    rowY.add(new float[]{y - 16 * dp, y + 10 * dp, -100 - i});
                    String lab = (String) a[0];
                    if (lab.length() > 16) lab = lab.substring(0, 15) + "\u2026";
                    txt(c, String.format(Locale.US, "%-7d %-18s", (Integer) a[1], lab), 20 * dp, y, 12, l.mono, Metro.TEXT, Paint.Align.LEFT, false, false);
                    txt(c, dur((Long) a[2]), getWidth() - 20 * dp, y, 12, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
                    p.setColor(Metro.accent(0x99));
                    c.drawRect(20 * dp, y + 5 * dp, 20 * dp + (getWidth() - 40 * dp) * (Long) a[2] / (float) mx, y + 7 * dp, p);
                    y += 28 * dp;
                }
                if (topApps.isEmpty()) { txt(c, "nothing over a minute yet", 20 * dp, y, 12, l.mono, Metro.DIM, Paint.Align.LEFT, false, false); y += 28 * dp; }
            }
            int want = Math.round(y + 40 * dp);
            if (Math.abs(want - contentH) > 4 * dp) { contentH = want; requestLayout(); }
            long since = SystemClock.uptimeMillis() - openedAt;
            boolean anim = moving; moving = false;
            if (isShown() && sysOpen) postDelayed(tick, anim || since < 500 ? 16 : 1000);
        }

        boolean closing; long downT; float ry0;

        /** how far the finger has moved towards the sheet's own edge (positive = closing) */
        float outward(MotionEvent e) { return sysSign() * (sysVert() ? e.getRawY() - ry0 : e.getRawX() - x0); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getY(); ry0 = e.getRawY(); downT = e.getEventTime(); closing = false; return true;
                case MotionEvent.ACTION_MOVE: {                     // drag towards the sheet's edge: it follows the finger out
                    float out = outward(e), cross = sysVert() ? e.getRawX() - x0 : e.getRawY() - ry0;
                    if (!closing && out > ViewConfiguration.get(getContext()).getScaledTouchSlop() * 1.5f && Math.abs(out) > 1.4f * Math.abs(cross)) {
                        closing = true; getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (closing) sysProgress(1 - Math.max(0, out) / sysWidth());
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: if (closing) { closing = false; openSys(); } return true;
                case MotionEvent.ACTION_UP: {
                    float dx = e.getRawX() - x0, dy = e.getY() - y0;
                    if (closing) {
                        closing = false;
                        float v = outward(e) / Math.max(1, e.getEventTime() - downT) * 1000f / dp;
                        if (sysFrac < 0.65f || v > 700) closeSys(); else openSys();
                        return true;
                    }
                    if (Math.hypot(dx, dy) < 16 * dp)
                        for (float[] r : rowY) if (y0 >= r[0] && y0 < r[1]) {
                            MetroFx.both(this, MetroFx.TICK);
                            int k = (int) r[2];
                            if (k == -1) startIntent(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                            else if (k <= -100) {                   // a top app: open it
                                int i = -100 - k;
                                if (i < topApps.size()) openPkg((String) topApps.get(i)[3]);
                            } else tap(new Tile(k, S_SMALL, null));
                            break;
                        }
                    return true;
                }
                default: return true;
            }
        }
    }

    // ------------------------------------------------------------------ Photos tile feed: the 40 newest pictures (MediaStore),
    //  thumbnails loaded off the main thread at the tile's size; one new picture every 9 s with a 900 ms cross-fade
    final PhotoFeed photos = new PhotoFeed();

    final class PhotoFeed {
        static final long EVERY = 9000, FADE = 900;
        final ArrayList<android.net.Uri> uris = new ArrayList<android.net.Uri>();
        android.graphics.Bitmap cur, nxt;
        int idx;
        long listAt, fadeAt, shownAt;
        boolean loading, none;

        String perm() { return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE"; }
        boolean allowed() { return l.checkSelfPermission(perm()) == android.content.pm.PackageManager.PERMISSION_GRANTED; }
        void ask() { try { l.requestPermissions(new String[]{perm()}, 77); } catch (Throwable ignored) { } }

        float fade() {
            if (fadeAt == 0) return 0;
            float f = (SystemClock.uptimeMillis() - fadeAt) / (float) FADE;
            if (f >= 1) { android.graphics.Bitmap old = cur; cur = nxt; nxt = null; fadeAt = 0; shownAt = SystemClock.uptimeMillis(); if (old != null && old != cur) old.recycle(); return 0; }
            return f * f * (3 - 2 * f);
        }

        /** advances the feed; returns ms until it wants the next frame */
        long tick(final int size) {
            long up = SystemClock.uptimeMillis();
            if (fadeAt != 0) return 16;
            if (System.currentTimeMillis() - listAt > 600000) list();
            if (!loading && uris.size() > 0 && (cur == null || up - shownAt >= EVERY)) {
                loading = true;
                final android.net.Uri u = uris.get(idx % uris.size());
                idx++;
                l.iconExec.execute(new Runnable() { public void run() {
                    final android.graphics.Bitmap b = thumb(u, Math.min(640, Math.max(160, size)));
                    l.h.post(new Runnable() { public void run() {
                        loading = false;
                        if (b == null) return;
                        if (cur == null) { cur = b; shownAt = SystemClock.uptimeMillis(); }
                        else { nxt = b; fadeAt = SystemClock.uptimeMillis(); }
                        grid.invalidate();
                    } });
                } });
            }
            return cur == null ? 1000 : Math.max(16, EVERY - (up - shownAt));
        }

        void list() {
            listAt = System.currentTimeMillis();
            uris.clear();
            android.database.Cursor q = null;
            try {
                android.net.Uri base = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                q = l.getContentResolver().query(base, new String[]{"_id"}, null, null, "date_added DESC");
                while (q != null && q.moveToNext() && uris.size() < 40) uris.add(android.content.ContentUris.withAppendedId(base, q.getLong(0)));
            } catch (Throwable ignored) { }
            finally { if (q != null) q.close(); }
            none = uris.isEmpty();
            idx = 0;
        }

        /** a thumbnail at about size px (ContentResolver.loadThumbnail on API 29+, else a sampled decode) */
        android.graphics.Bitmap thumb(android.net.Uri u, int size) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    Object sz = Class.forName("android.util.Size").getConstructor(int.class, int.class).newInstance(size, size);
                    return (android.graphics.Bitmap) android.content.ContentResolver.class.getMethod("loadThumbnail", android.net.Uri.class, Class.forName("android.util.Size"), android.os.CancellationSignal.class)
                            .invoke(l.getContentResolver(), u, sz, null);
                }
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                java.io.InputStream in = l.getContentResolver().openInputStream(u);
                android.graphics.BitmapFactory.decodeStream(in, null, o); in.close();
                int smp = 1; while (Math.max(o.outWidth, o.outHeight) / (smp * 2) >= size) smp *= 2;
                o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = smp;
                in = l.getContentResolver().openInputStream(u);
                android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeStream(in, null, o); in.close();
                return b;
            } catch (Throwable t) { return null; }
        }
    }

    // ------------------------------------------------------------------ the tile grid
    static final long PEEK_MS = 7000, FLIP_MS = 9000;

    final class Grid extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final RectF tmp = new RectF();
        float cell, gap, rowH;
        int rowsN;
        final Tile add = new Tile(K_ADD, S_SMALL, null);
        Tile pressed;
        float dx0, dy0; boolean longFired;
        // drag and drop: hold a tile to lift it, move it over another tile to take its place, let go to drop;
        // let go without moving and the tile's menu opens instead. Frozen: hold opens the menu only.
        Tile dragging; float gx, gy, fx, fy; boolean dragMoved;
        // controls: a drag that stays on its tile (the timer's minutes, the music tile's scrub bar); the page doesn't scroll
        Tile ctl; int ctlV0; boolean ctlMoved; float scrubF = -1;
        long downAt;
        final Tile situT = new Tile(K_SITU, S_WIDE, null);        // the situation tile, on top of start while a situation is on
        int situNow;
        final ArrayList<float[]> checkRows = new ArrayList<float[]>();   // checklist rows: {top, bottom, index (-1 add), tile top}
        /** the cut corner, top right: tap it to turn the tile to its detail face */
        boolean inCorner(Tile t, float x, float y) { return t != add && t.kind != K_WIDGET && x > t.r.right - 30 * dp && y < t.r.top + 30 * dp; }
        final Runnable flipBack = new Runnable() { public void run() {
            long up = SystemClock.uptimeMillis();
            for (Tile t : cur()) if (t.back && up - t.flipAt > 9000) { t.back = false; t.flipAt = up; }
            invalidate();
        } };
        final Runnable longPress = new Runnable() { public void run() {
            longFired = true; performHapticFeedback(0);
            Tile t = pressed; pressed = null;
            if (t == null) { invalidate(); startMenu(); return; }
            if (t.kind == K_SITU) { invalidate(); return; }               // the situation tile can't be moved or pinned
            if (t.kind == K_ADD) { invalidate(); addMenu(); return; }
            if (frozen() || t.guest || page == P_START) { invalidate(); tileMenu(t); return; }   // "now" isn't arranged by hand: hold for its menu   // a suggestion can't be dragged: hold for "Pin here"
            dragging = t; dragMoved = false;
            gx = dx0 - t.r.left; gy = dy0 - t.r.top; fx = dx0; fy = dy0;
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
        } };

        void dragTo(float x, float y) {
            fx = x; fy = y;
            if (Math.hypot(x - dx0, y - dy0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragMoved = true;
            ArrayList<Tile> L = cur();
            Tile over = null;
            for (Tile t : L) if (t != dragging && t.r.contains(x, y)) { over = t; break; }
            if (over != null) {
                int from = L.indexOf(dragging), to = L.indexOf(over);
                L.remove(from); L.add(to, dragging);
                layout(getWidth());
                requestLayout();
            }
            invalidate();
        }
        final Runnable tick = new Runnable() { public void run() { invalidate(); } };

        Grid(Context c) { super(c); }

        /** lays the tiles out row by row, each at the first free spot that fits it (4 columns) */
        void layout(float width) {
            boolean compact = sp.getBoolean("msCompact", false);   // compact: tighter gaps, rows 80 % as tall as wide
            gap = (compact ? 5 : 8) * dp;
            cell = (width - 3 * gap) / 4;
            rowH = compact ? cell * 0.8f : cell;
            ArrayList<boolean[]> occ = new ArrayList<boolean[]>();
            ArrayList<Tile> all = new ArrayList<Tile>(shown());
            // (the situation is the "now" page's hero tile, from Compose)
            if (editable()) all.add(add);
            rowsN = 0;
            for (Tile t : all) {
                int w = t.w(), h = t.h();
                boolean placed = false;
                for (int r = 0; !placed; r++) {
                    while (occ.size() < r + h) occ.add(new boolean[4]);
                    for (int c = 0; c + w <= 4 && !placed; c++) {
                        boolean free = true;
                        for (int y = r; y < r + h && free; y++) for (int x = c; x < c + w; x++) if (occ.get(y)[x]) { free = false; break; }
                        if (!free) continue;
                        for (int y = r; y < r + h; y++) for (int x = c; x < c + w; x++) occ.get(y)[x] = true;
                        float l0 = c * (cell + gap), t0 = r * (rowH + gap);
                        t.r.set(l0, t0, l0 + w * cell + (w - 1) * gap, t0 + h * rowH + (h - 1) * gap);
                        rowsN = Math.max(rowsN, r + h);
                        placed = true;
                    }
                }
            }
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            layout(w);
            setMeasuredDimension(w, Math.round(rowsN * rowH + Math.max(0, rowsN - 1) * gap + 8 * dp));   // room for the last row's data tags, which sit half below the tiles
            removeCallbacks(syncWidgets); post(syncWidgets);
        }

        Tile at(float x, float y) {

            for (Tile t : shown()) if (t.r.contains(x, y)) return t;
            if (editable() && add.r.contains(x, y)) return add;
            float mg = Senses.margin() * dp;                       // an unsteady hand: the nearest tile within the margin
            Tile best = null; float bd = mg;
            if (mg > 0) for (Tile t : shown()) { float dx = Math.max(0, Math.max(t.r.left - x, x - t.r.right)), dy = Math.max(0, Math.max(t.r.top - y, y - t.r.bottom)), dd = (float) Math.hypot(dx, dy); if (dd <= bd) { bd = dd; best = t; } }
            return best;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dx0 = e.getX(); dy0 = e.getY(); longFired = false; downAt = SystemClock.uptimeMillis();
                    pressed = at(dx0, dy0);
                    ctl = null; ctlMoved = false;
                    if (pressed != null && !pressed.back && !inCorner(pressed, dx0, dy0)) {
                        if (pressed.kind == K_TIMER) { ctl = pressed; ctlV0 = timerMin(pressed); }
                        else if (pressed.kind == K_MUSIC && Link.mediaActive() && Link.mDur > 0 && pressed.size != S_SMALL && dy0 > pressed.r.bottom - pressed.r.height() * 0.3f) ctl = pressed;
                        if (ctl != null) getParent().requestDisallowInterceptTouchEvent(true);
                        else if (pressed.faces() > 1) { stackT = pressed; getParent().requestDisallowInterceptTouchEvent(true); }   // a stack: sideways swipes are its own
                    }
                    invalidate();
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging != null) { dragTo(e.getX(), e.getY()); return true; }
                    if (stackT != null) {
                        float sx = e.getX() - dx0, sy = e.getY() - dy0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (Math.abs(sy) > slop && Math.abs(sy) > Math.abs(sx)) { stackT = null; getParent().requestDisallowInterceptTouchEvent(false); }   // a scroll after all
                        else if (Math.abs(sx) > slop) { removeCallbacks(longPress); if (pressed != null) { pressed = null; invalidate(); } return true; }
                    }
                    if (ctl != null) {
                        float dx = e.getX() - dx0;
                        if (!ctlMoved && Math.abs(dx) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) { ctlMoved = true; removeCallbacks(longPress); pressed = null; }
                        if (!ctlMoved) return true;
                        if (ctl.kind == K_TIMER) {                     // one minute per 14 dp
                            int m = Math.max(1, Math.min(90, ctlV0 + Math.round(dx / (14 * dp))));
                            if (m != timerMin(ctl)) { ctl.key = String.valueOf(m); performHapticFeedback(1); }
                        } else scrubF = Math.max(0, Math.min(1, (e.getX() - ctl.r.left) / ctl.r.width()));
                        invalidate();
                        return true;
                    }
                    if (Math.hypot(e.getX() - dx0, e.getY() - dy0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        removeCallbacks(longPress);
                        if (pressed != null) { pressed = null; invalidate(); }
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(longPress);
                    if (dragging != null) {
                        Tile dt = dragging; dragging = null; invalidate();
                        if (dragMoved) saveCur(); else tileMenu(dt);
                        return true;
                    }
                    if (stackT != null) {
                        Tile st = stackT; stackT = null;
                        float sx = e.getX() - dx0, sy = e.getY() - dy0;
                        if (!longFired && Math.abs(sx) > 40 * dp && Math.abs(sx) > 1.5f * Math.abs(sy)) { removeCallbacks(longPress); pressed = null; cycle(st, sx < 0 ? 1 : -1); return true; }
                    }
                    if (ctl != null && ctlMoved) {
                        Tile c0 = ctl; ctl = null;
                        if (c0.kind == K_TIMER) { if (c0.orig != null) c0.orig.key = c0.key; saveCur(); }
                        else if (scrubF >= 0) { Link.send(l, "media", "seek:" + (long) (scrubF * Link.mDur), 0); scrubF = -1; }
                        invalidate();
                        return true;
                    }
                    ctl = null;
                    Tile t = pressed; pressed = null; invalidate();
                    if (!longFired && t != null && (t.back || inCorner(t, e.getX(), e.getY()))) {   // turn to the detail face, or back
                        t.back = !t.back; t.flipAt = SystemClock.uptimeMillis();
                        MetroFx.both(this, MetroFx.TICK);
                        removeCallbacks(flipBack); postDelayed(flipBack, 9200);
                        invalidate();
                        return true;
                    }
                    if (SystemClock.uptimeMillis() - morphAt < 700 || downAt - morphAt < 480) return true;   // tiles were still moving: no tap on a tile that slid under the finger
                    if (!longFired && t != null) { releasedT = t; releasedAt = SystemClock.uptimeMillis(); MetroFx.both(this, MetroFx.TICK); tap(t.faces() > 1 ? faceOf(t, t.owner().face % t.faces()) : t); }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    if (ctl != null && ctl.kind == K_TIMER && ctlMoved) saveCur();
                    ctl = null; scrubF = -1; stackT = null;
                    if (dragging != null && dragMoved) saveCur();
                    dragging = null; pressed = null; invalidate();
                    return true;
            }
            return true;
        }

        // ---- colours: solid (tile colour, black text), outline (coloured border and text), mono (accent on the big ones)
        int[] scheme(Tile t, int base) {
            boolean dark = base == 0 || base == Metro.TILE_BG;
            int mode = tileMode();
            if (mode == 1) return dark ? new int[]{Metro.EMPTY_BG, Metro.TEXT, Metro.LINE} : new int[]{Metro.EMPTY_BG, MetroIcons.lum(base) > 0.3f ? base : Metro.TEXT, base};
            if (mode == 2) {
                boolean hero = t.kind == K_CLOCK || t.kind == K_AURORA || (t.kind == K_APP && t.size != S_SMALL);
                return hero ? new int[]{Metro.ACCENT, 0xFF000000, Metro.ACCENT} : new int[]{Metro.TILE_BG, Metro.TEXT, Metro.LINE};
            }
            return dark ? new int[]{Metro.TILE_BG, Metro.TEXT, Metro.LINE} : new int[]{base, t.kind == K_APP ? MetroIcons.on(base) : 0xFF000000, base};
        }

        int baseColour(Tile t) {
            switch (t.kind) {
                case K_CLOCK: return 0xFF7AA2F7;
                case K_AURORA: return 0xFFBB9AF7;
                case K_CAL: return 0xFFFF9E64;
                case K_MUSIC: return artColour();                 // the playing album's own colour
                case K_PHOTOS: return 0;
                case K_SYS: return 0;
                case K_WIND: return 0xFF7DCFFF; case K_BZ: return 0xFF9ECE6A; case K_CLOUD: return 0xFF565F89; case K_XRAY: return 0xFFFF9E64;
                case K_DARK: return 0xFF3D59A1; case K_MOON: return 0xFFC0CAF5; case K_METEOR: return 0xFFE0AF68; case K_ISS: return 0xFF7DCFFF;
                case K_CSS: return 0xFF7AA2F7; case K_TRAIN: return 0; case K_WX: return 0xFF7AA2F7;
                case K_BATT: return 0xFF9ECE6A; case K_POWER: return 0xFF7DCFFF; case K_TEMP: return 0xFFFF9E64; case K_RAM: return 0xFF7AA2F7;
                case K_DISK: return 0xFFBB9AF7; case K_NET: return 0xFF7DCFFF; case K_BT: return 0xFF7AA2F7; case K_UP: return 0;
                case K_THERM: return 0; case K_STEPS: return 0xFF9ECE6A; case K_OS: return 0;
                default: {
                    HudLauncher.App a = app(t.key);
                    if (a == null) return 0;
                    MetroIcons.Art art = l.metroArt(a);
                    return art != null ? art.colour : MetroIcons.colour(l, a.cn.getPackageName());   // the app's own icon colour
                }
            }
        }

        /** Night City detail over a tile: scanlines, an edge strip in the text colour, and a data tag (class and an ID) */
        final Paint scan = new Paint();
        void ncDecor(Canvas c, Tile t, int fg, int bg) {
            RectF r = t.r;
            if (scan.getShader() == null) {                         // scanlines: one 1 px dark row every 3 dp, as a repeating shader
                int hgt = Math.max(3, Math.round(3 * dp));
                android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(1, hgt, android.graphics.Bitmap.Config.ARGB_8888);
                b.setPixel(0, 0, 0x30000000);
                scan.setShader(new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT));
            }
            scan.setAlpha(Math.round(255 * (0.25f + 0.75f * Metro.STREET)));   // corpo day: faint; street night: heavy
            c.drawRect(r, scan);
            p.setStyle(Paint.Style.FILL);
            p.setColor((Math.round(0xCC * (0.5f + 0.5f * Metro.STREET)) << 24) | (fg & 0xFFFFFF));   // edge strip: the left edge, upper third
            c.drawRect(r.left, r.top + r.height() * 0.12f, r.left + 2.5f * dp, r.top + r.height() * 0.42f, p);
        }

        /** the data tag, sitting on the tile's bottom edge (half in the gap below) so it never covers what the tile says */
        void ncTag(Canvas c, Tile t, int fg, int bg) {
            if (t.size == S_SMALL || t == add) return;
            RectF r = t.r;
            String tag = tagText(t);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(MetroShade.condS); p.setTextSize(9.5f * sd);
            float tw = p.measureText(tag), th = 11 * dp, x1 = r.right - 14 * dp, y1 = r.bottom + th / 2;
            int chip = bg == Metro.TILE_BG || bg == Metro.EMPTY_BG || bg == 0 ? Metro.ACCENT : bg;
            p.setColor(0xFF000000); c.drawRect(x1 - tw - 10 * dp, y1 - th, x1, y1, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(chip);
            c.drawRect(x1 - tw - 10 * dp, y1 - th, x1, y1, p);
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText(tag, x1 - 5 * dp, y1 - 2.5f * dp, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        /** tile outline; the wide clock has its top-right corner cut, the wide aurora its bottom-left */
        /** pref msTileStyle: 0 Metro (square), 1 Night City (chamfered corner and a notch, data tag, edge strip, scanlines) */
        boolean nc() { return sp.getInt("msTileStyle", 1) == 1; }

        /** where the bottom-left notch ends, from the tile's left edge */
        float notchEnd(Tile t, RectF r) { return Math.min(r.width() * 0.3f, 28 * dp) + 6 * dp; }

        String tagText(Tile t) {
            String cls = t.kind == K_APP ? "APP" : t.kind == K_MAP ? "NAV" : t.kind >= K_BATT && t.kind < K_HACK ? "SYS" : t.kind >= K_WIND && t.kind < K_BATT ? "SKY"
                    : t.kind >= K_HACK ? "NET" : "CORE";
            int h = Math.abs((t.kind * 31 + (t.key == null ? 0 : t.key.hashCode())) % 0xFFFF);
            return cls + " " + String.format(Locale.US, "%04X", h);
        }

        /** the data tag's left edge (it ends 14 dp from the tile's right edge) */
        float tagLeft(Tile t) {
            p.setTypeface(MetroShade.condS); p.setTextSize(9.5f * sd);
            return t.r.right - 14 * dp - p.measureText(tagText(t)) - 10 * dp;
        }

        Path shape(Tile t, RectF r) {
            path.reset();
            float c = 22 * dp;
            if (nc() && t != add) {                                // Night City: top-right corner cut, a small notch bottom-left
                float k = t.size == S_SMALL ? 10 * dp : 16 * dp, nt = 6 * dp, nl = notchEnd(t, r) - nt;
                path.moveTo(r.left, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k);
                path.lineTo(r.right, r.bottom); path.lineTo(r.left + nl + nt, r.bottom); path.lineTo(r.left + nl, r.bottom - nt);
                path.lineTo(r.left + 4 * dp, r.bottom - nt); path.lineTo(r.left, r.bottom - nt - 4 * dp);
                path.close();
                return path;
            }
            if (t.kind == K_CLOCK && t.size == S_WIDE) {
                path.moveTo(r.left, r.top); path.lineTo(r.right - c, r.top); path.lineTo(r.right, r.top + c); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom);
            } else if (t.kind == K_AURORA && t.size == S_WIDE) {
                path.moveTo(r.left, r.top); path.lineTo(r.right, r.top); path.lineTo(r.right, r.bottom); path.lineTo(r.left + c, r.bottom); path.lineTo(r.left, r.bottom - c);
            } else path.addRect(r, Path.Direction.CW);
            path.close();
            return path;
        }

        long nextWake;

        // ---- motion: turnstile in (tiles swing in from a hinge on the left edge, column by column, row by row),
        //      turnstile out before an app opens, and the press tilt
        final android.graphics.Camera cam = new android.graphics.Camera();
        final android.graphics.Matrix mtx = new android.graphics.Matrix();
        long enterAt, exitAt, cycleAt;

        void turnstileIn() { exitAt = 0; enterAt = SystemClock.uptimeMillis(); decFrom = enterAt; cyberIn(); }
        void turnstileOut() { exitAt = SystemClock.uptimeMillis(); invalidate(); }

        /** applies the tile's motion transform; false when it is fully swung away (nothing to draw) */
        boolean motion(Canvas c, Tile t, long up) {
            int col = Math.round(t.r.left / (cell + gap)), row = Math.round(t.r.top / (rowH + gap));
            float deg = 0;
            gAmt = 0;
            if (exitAt > 0) {
                float q = HudLauncher.smooth((up - exitAt - (row * 18 + col * 28)) / 160f);
                deg = 88 * q;
                if (q < 1) nextWake = 0; else return false;
                if (q <= 0) deg = 0;
                else if (q < 0.75f) gAmt = (float) Math.sin(Math.PI * q / 0.75f);   // glitch turnstile: slices tear mid-flip
            } else if (enterAt > 0) {
                float q = HudLauncher.smooth((up - enterAt - (row * 22 + col * 34)) / 300f);
                if (q < 1) nextWake = 0;
                if (q <= 0) return false;
                deg = -80 * (1 - q);
                if (q < 0.6f) gAmt = 1 - q / 0.6f;                 // ... and snap shut as it lands
            }
            gAmt = 0;                                              // no torn slices or cyan / magenta split on the turnstile
            if (deg != 0) {
                cam.save(); cam.rotateY(deg); cam.getMatrix(mtx); cam.restore();
                float cy = t.r.centerY();
                mtx.preTranslate(0, -cy); mtx.postTranslate(0, cy);  // hinge: the screen's left edge
                c.concat(mtx);
            }
            if (pressed == t && dragging == null) tilt(c, t);
            return true;
        }

        /** Metro press tilt: the corner nearest the finger sinks, the far one rises (a perspective quad, no 3D camera) */
        final android.graphics.Matrix tiltM = new android.graphics.Matrix();
        final float[] tSrc = new float[8], tDst = new float[8];
        void tilt(Canvas c, Tile t) {
            RectF r = t.r;
            float cx = r.centerX(), cy = r.centerY();
            float nx = Math.max(-1, Math.min(1, (dx0 - cx) / (r.width() / 2))), ny = Math.max(-1, Math.min(1, (dy0 - cy) / (r.height() / 2)));
            float k = t.size == S_SMALL ? 0.07f : t.size == S_LARGE ? 0.03f : 0.045f;
            float[] sx = {-1, 1, 1, -1}, sy = {-1, -1, 1, 1};
            for (int i = 0; i < 4; i++) {
                float x = sx[i] < 0 ? r.left : r.right, y = sy[i] < 0 ? r.top : r.bottom;
                float sc = 0.97f - (sx[i] * nx + sy[i] * ny) * 0.5f * k;
                tSrc[2 * i] = x; tSrc[2 * i + 1] = y;
                tDst[2 * i] = cx + (x - cx) * sc; tDst[2 * i + 1] = cy + (y - cy) * sc;
            }
            tiltM.setPolyToPoly(tSrc, 0, tDst, 0, 4);
            c.concat(tiltM);
        }

        // ---- glitch FX (pref msGlitch): torn slices and a cyan / magenta split on the turnstile, a blink on release
        float gAmt;
        boolean noGlow;
        Tile releasedT; long releasedAt;
        boolean glitchFx() { return sp.getBoolean("msGlitch", true); }

        /** the tile in horizontal slices pushed sideways by up to 16 dp, over a cyan and a magenta copy of its outline */
        void glitched(Canvas c, Tile t, int idx, HudRenderer.Data d, long now, long up, float g) {
            RectF r = t.r;
            java.util.Random rnd = new java.util.Random((up / 45) * 31 + System.identityHashCode(t));
            Path sh = shape(t, r);
            float off = 4 * dp * g;
            int a = Math.round(0x70 * g) << 24;
            p.setStyle(Paint.Style.FILL);
            int k = c.save(); c.translate(-off, 0); p.setColor(a | 0x00E5FF); c.drawPath(sh, p); c.restoreToCount(k);
            k = c.save(); c.translate(off, 0); p.setColor(a | 0xFF2A6D); c.drawPath(sh, p); c.restoreToCount(k);
            int n = 5;
            float bh = (r.height() + 14 * dp) / n;
            noGlow = true;
            for (int i = 0; i < n; i++) {
                int kb = c.save();
                float top = r.top - 2 * dp + i * bh;
                c.clipRect(r.left - 60 * dp, top, r.right + 60 * dp, top + bh);
                float dx = rnd.nextFloat() < 0.35f ? 0 : (rnd.nextFloat() * 2 - 1) * 16 * dp * g;
                c.translate(dx, 0);
                drawTile(c, t, idx, d, now);
                c.restoreToCount(kb);
            }
            noGlow = false;
            nextWake = 0;
        }

        // ---- heat glitch (pref msHeat): as the battery passes 39 C tiles tear now and then, more often and harder as it climbs
        //      to 46 C; low cells (15 % or less, not charging): tiles flicker dark for a moment
        float heatNow; boolean lowCells;

        /** a stable random 0..1 for a tile in a time slot */
        float slotRnd(Tile t, long slot, int salt) {
            long h = slot * 2654435761L + System.identityHashCode(t) * 40503L + salt * 69069L;
            h ^= h >>> 13; h *= 0x5bd1e995L; h ^= h >>> 15;
            return (h & 0xFFFF) / 65535f;
        }

        float heatAmt(Tile t, long up) {
            if (heatNow <= 0 || leaving != null || t == dragging) return 0;
            long slot = up / 1700, into = up % 1700;
            boolean burst = slotRnd(t, slot, 1) < heatNow * 0.35f;
            if (burst && into < 140) { nextWake = 0; return 0.35f + 0.65f * heatNow; }
            nextWake = Math.min(nextWake, 1700 - into);
            return 0;
        }

        // ---- rain on the tiles (pref msRain): streaks (or drifting snow) while the weather says so; 20 frames a second
        float rainNow; boolean rainSnow;

        void weatherFx(HudRenderer.Data d) {
            rainNow = 0; rainSnow = false;
            if (true) return;                                      // rain and snow streaks on the tiles are gone
            int w = d.wxCode;
            if (w >= 51 && w <= 57) rainNow = 0.4f;
            else if (w == 61 || w == 80) rainNow = 0.6f;
            else if (w == 63 || w == 81) rainNow = 0.8f;
            else if (w == 65 || w == 66 || w == 67 || w == 82 || w >= 95) rainNow = 1f;
            else if ((w >= 71 && w <= 77) || w == 85 || w == 86) { rainNow = w == 75 || w == 86 ? 1f : 0.6f; rainSnow = true; }
        }

        void rain(Canvas c, Tile t, int idx) {
            RectF r = t.r;
            long up = SystemClock.uptimeMillis() % 100000000L;
            int n = Math.max(3, Math.round(r.width() * r.height() / (dp * dp) / (rainSnow ? 1100 : 700) * (0.5f + 0.5f * rainNow)));
            float len = rainSnow ? 0 : 11 * dp;
            double speed = (rainSnow ? 0.025 : 0.45) * dp;
            p.setStrokeWidth(Math.max(1, dp));
            p.setColor(rainSnow ? 0x55FFFFFF : 0x30C0CAF5);
            for (int i = 0; i < n; i++) {
                float f1 = slotRnd(t, i, 7), f2 = slotRnd(t, i, 11), f3 = slotRnd(t, i, 13);
                double span = r.height() + len;
                float y = (float) (r.top - len + (f2 * span + up * speed * (0.75 + 0.5 * f3)) % span);
                float x = r.left + f1 * (r.width() + len * 0.3f);
                if (rainSnow) {
                    x += (float) Math.sin(up / 900.0 + i) * 3 * dp;
                    p.setStyle(Paint.Style.FILL); c.drawCircle(x, y, 1.3f * dp, p);
                } else { p.setStyle(Paint.Style.STROKE); c.drawLine(x, y, x - len * 0.25f, y + len, p); }
            }
            p.setStyle(Paint.Style.FILL);
        }

        /** air quality chip, right-aligned: acid rain (raining, AQI 40+) or smog (AQI 60+) */
        void airChip(Canvas c, HudRenderer.Data d, float xr, float y0) {
            if (d == null || d.aqi < 0 || d.wallMs - d.wxUpd > 3 * 3600000L) return;
            String s; int col;
            if (rainNow > 0 && !rainSnow && d.aqi >= 40) { s = "ACID RAIN \u00b7 AQI " + d.aqi; col = 0xFFE0AF68; }
            else if (d.aqi >= 60) { s = "SMOG \u00b7 AQI " + d.aqi; col = 0xFFFF9E64; }
            else return;
            p.setTypeface(MetroShade.condS); p.setTextSize(10 * sd); p.setTextAlign(Paint.Align.LEFT);
            float tw = p.measureText(s), th = 14 * dp, x0 = xr - tw - 12 * dp;
            p.setStyle(Paint.Style.FILL); p.setColor(col);
            c.drawRect(x0, y0, xr, y0 + th, p);
            p.setColor(0xFF000000);
            c.drawText(s, x0 + 6 * dp, y0 + th - 4 * dp, p);
        }


        @Override protected void onDraw(Canvas c) {
            removeCallbacks(tick);
            long now = System.currentTimeMillis();
            nextWake = 60000 - now % 60000;                         // the clock tile changes on the minute
            if (!loaded) { load(); if (loaded) post(new Runnable() { public void run() { refresh(); } }); }
            HudRenderer.Data d = HudBus.data;
            long up = SystemClock.uptimeMillis();
            ArrayList<Tile> L = shown();
            if (page == P_SYS) nextWake = Math.min(nextWake, 2000);  // live telemetry
            boolean heatOn = sp.getBoolean("msHeat", true) && d != null;
            heatNow = 0;                                           // no heat tearing (the low-cells flicker stays)
            lowCells = heatOn && d.battery >= 0 && d.battery <= 15 && !d.charging;
            weatherFx(d);
            if (up - cycleAt > 60000) {                             // corpo / street: the accent follows the sun
                cycleAt = up;
                if (tabAcc() < 0) {
                    int was = Metro.ACCENT;
                    Metro.loadAccent(sp);
                    if (was != Metro.ACCENT) post(new Runnable() { public void run() { glowPivots(); paintTabs(); } });
                }
            }
            if ((page == P_START || isOwn(page)) && up - composedAt > (Compose.saving ? 180000 : 60000)) post(recomposeR);   // slower while saving battery   // "now" re-thinks itself every minute while it shows
            int sn = startSitu(d, now);                           // a situation on now: the tile on top of start comes and goes
            if (sn != situNow) { situNow = sn; post(new Runnable() { public void run() { morph(); layout(getWidth()); requestLayout(); invalidate(); } }); }
            if (situNow != 0) nextWake = Math.min(nextWake, 1000);
            if (leaving != null) {                                 // mid-slide: the page being left, beside the new one
                int k = c.save();
                c.translate(oldX(), 0);
                drawAll(c, leaving, d, now, up);
                c.restoreToCount(k);
            }
            int k0 = c.save();
            c.translate(newX(), 0);
            drawAll(c, L, d, now, up);
            c.restoreToCount(k0);
            if (rainNow > 0 && leaving == null) nextWake = Math.min(nextWake, 50);
            if (lowCells) nextWake = Math.min(nextWake, 2300 - up % 2300);

            if (exitAt > 0 && up - exitAt > 900) exitAt = 0;      // the app didn't open: bring the tiles back
            if (isShown()) {
                if (nextWake <= 16) postInvalidateOnAnimation(); else postDelayed(tick, nextWake);
            }
        }

        // ---- cyberpunk layer (pref msCyber, on by default): neon glow on tile edges and big type
        final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.BlurMaskFilter glowF;

        boolean cyber() { return sp.getBoolean("msCyber", true); }

        // ---- pivot slide: progress 0..1 of the strip [leaving | arriving] moving from where the finger let go
        ArrayList<Tile> leaving;
        int slideDir; float slideW, slideFrom, slideP = 1;
        float newX() { return leaving == null ? 0 : (slideDir * slideW + slideFrom) * (1 - slideP); }
        float oldX() { return slideFrom + (-slideDir * slideW - slideFrom) * slideP; }
        float tiltX, tiltY;                                          // -1..1, smoothed device tilt (depth parallax)

        void cyberIn() { invalidate(); }                             // neon only: no glitch, no decode (smooth, futuristic)

        // ---- decode (with glitch FX): when a tile's text changes, and as tiles turn in, the new text scrambles
        //      through glyphs and resolves left to right (a decrypt effect); each string is known by tile, place and size
        static final String GLYPHS = "01<>/\\[]{}#$%&*+=?ABCDEF";
        final java.util.HashMap<Long, Object[]> decMap = new java.util.HashMap<Long, Object[]>();
        Tile curTile; long decFrom;

        String dec(String s, float x, float y, float size) {
            if (curTile == null || s == null || s.isEmpty() || s.length() > 48 || !glitchFx()) return s;
            long key = ((long) System.identityHashCode(curTile) << 32) ^ (Math.round(x) * 73856093L) ^ (Math.round(y) * 19349663L) ^ Math.round(size * 10);
            long up = SystemClock.uptimeMillis();
            Object[] e = decMap.get(key);
            long at;
            if (e == null) {                                        // first sight: only the turn-in wave decodes it
                if (decMap.size() > 600) decMap.clear();
                decMap.put(key, new Object[]{s, 0L});
                at = decFrom;
            } else {
                if (!s.equals(e[0])) { e[0] = s; e[1] = up; }
                at = Math.max((Long) e[1], decFrom);
            }
            float dur = Math.min(560, 180 + s.length() * 24);
            float q = (up - at) / dur;
            if (q >= 1 || q < 0 || at == 0) return s;
            nextWake = 0;
            int shown = (int) (q * s.length());
            StringBuilder b = new StringBuilder(s.length());
            long f = up / 45;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (i < shown || ch == ' ' || ch == '\u00b7') b.append(ch);
                else b.append(GLYPHS.charAt((int) (((f * 31 + i * 17 + key) & 0x7FFFFFFF) % GLYPHS.length())));
            }
            return b.toString();
        }

        void drawAll(Canvas c, ArrayList<Tile> L, HudRenderer.Data d, long now, long up) {
            if (false) { int ks = c.save(); if (motion(c, situT, up)) drawTile(c, situT, 0, d, now); c.restoreToCount(ks); }
            for (int i = 0; i < L.size(); i++) {
                Tile t = L.get(i);
                if (t == dragging) continue;                       // drawn last, under the finger
                int k = c.save();
                RectF tgt = null;                                  // auto-arrange: slide and resize from the old spot
                float mv = (up - morphAt) / 480f;
                if (mv < 1) {
                    float e = HudLauncher.smooth(mv);
                    if (t.from != null) { tgt = new RectF(t.r); t.r.set(t.from.left + (tgt.left - t.from.left) * e, t.from.top + (tgt.top - t.from.top) * e, t.from.right + (tgt.right - t.from.right) * e, t.from.bottom + (tgt.bottom - t.from.bottom) * e); }
                    else { c.scale(0.85f + 0.15f * e, 0.85f + 0.15f * e, t.r.centerX(), t.r.centerY()); }   // a visitor grows in
                    nextWake = 0;
                }
                if (motion(c, t, up)) {
                    float g = Math.max(gAmt, heatAmt(t, up));
                    if (g > 0.02f) glitched(c, t, i, d, now, up, g); else drawFace(c, t, i, d, now, up);
                }
                if ((page == P_START || isOwn(page)) && t.bornAt > 0 && up - t.bornAt < 4000) {   // trace: a fading accent edge
                    float fa = 1 - (up - t.bornAt) / 4000f;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(Metro.accent(Math.round(0xCC * fa)));
                    c.drawRect(t.r.left + 0.75f * dp, t.r.top + 0.75f * dp, t.r.right - 0.75f * dp, t.r.bottom - 0.75f * dp, p);
                    p.setStyle(Paint.Style.FILL);
                    nextWake = 0;
                }
                if (tgt != null) t.r.set(tgt);
                if (t.guest) { p.setStyle(Paint.Style.FILL); p.setColor(Metro.accent(0xCC)); c.drawRect(t.r.left + 6 * dp, t.r.top + 4 * dp, t.r.left + 16 * dp, t.r.top + 6 * dp, p); }   // visiting: a small tick
                c.restoreToCount(k);
            }
            int k = c.save();
            if (editable() && motion(c, add, up)) drawAdd(c);
            if (dragging != null) {                                 // the lifted tile follows the finger, slightly larger
                int kd = c.save();
                c.translate(fx - gx - dragging.r.left, fy - gy - dragging.r.top);
                c.scale(1.06f, 1.06f, dragging.r.centerX(), dragging.r.centerY());
                drawTile(c, dragging, L.indexOf(dragging), d, now);
                c.restoreToCount(kd);
            }
            c.restoreToCount(k);
        }

        void drawAdd(Canvas c) {
            RectF r = add.r;
            p.setStyle(Paint.Style.FILL); p.setColor(Metro.EMPTY_BG); c.drawRect(r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(Metro.LINE);
            p.setPathEffect(new DashPathEffect(new float[]{4 * dp, 3 * dp}, 0));
            tmp.set(r); tmp.inset(dp / 2, dp / 2); c.drawRect(tmp, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            text(c, "+", r.centerX(), r.centerY() + 6 * sd, 18, l.mono, Metro.DIM, Paint.Align.CENTER);
            if (pressed == add) { p.setColor(0x33FFFFFF); c.drawRect(r, p); }
        }

        void drawTile(Canvas c, Tile t, int idx, HudRenderer.Data d, long now) {
            if (t.conf >= 0.4f || page != P_START) { drawTile0(c, t, idx, d, now); return; }
            int k = c.saveLayerAlpha(t.r.left - 20 * dp, t.r.top - 20 * dp, t.r.right + 20 * dp, t.r.bottom + 20 * dp, 190, Canvas.ALL_SAVE_FLAG);   // not sure yet: a little dimmer
            drawTile0(c, t, idx, d, now);
            c.restoreToCount(k);
        }

        void drawTile0(Canvas c, Tile t, int idx, HudRenderer.Data d, long now) {
            RectF r = t.r;
            int[] sc = scheme(t, baseColour(t));
            int bg = sc[0], fg = sc[1], bd = sc[2];
            Path sh = shape(t, r);
            curTile = t;
            if (cyber() && leaving == null && !noGlow) {                       // neon: the tile's colour glowing past its edge (paused mid-slide)
                if (glowF == null) glowF = new android.graphics.BlurMaskFilter(7 * dp, android.graphics.BlurMaskFilter.Blur.OUTER);
                int gc = bg == Metro.TILE_BG || bg == Metro.EMPTY_BG ? (bd == Metro.LINE ? Metro.ACCENT : bd) : bg;
                glow.setMaskFilter(glowF); glow.setStyle(Paint.Style.FILL);
                glow.setColor((gc & 0xFFFFFF) | (Math.min(255, Math.round((bg == Metro.TILE_BG || bg == Metro.EMPTY_BG ? 0x40 : 0x8C) * Metro.GLOW)) << 24));
                int kg = c.save();
                c.translate(tiltX * 5 * dp, tiltY * 5 * dp);           // depth parallax: the glow shifts as the phone tilts
                c.drawPath(sh, glow);
                c.restoreToCount(kg);
            }
            p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawPath(sh, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(bd); c.drawPath(sh, p);
            p.setStyle(Paint.Style.FILL);
            int fk = -1;                                          // turning: the tile folds about its middle
            long fa = SystemClock.uptimeMillis() - t.flipAt;
            boolean showBack = t.back;
            if (t.flipAt > 0 && fa < 320) {
                float v = fa / 320f;
                fk = c.save();
                c.scale(Math.max(0.02f, Math.abs((float) Math.cos(v * Math.PI))), 1, r.centerX(), r.centerY());
                if (v < 0.5f) showBack = !t.back;
                nextWake = 0;
            }
            int n = c.save();
            c.clipPath(sh);
            if (showBack) backFace(c, t, d, fg);
            else switch (t.kind) {
                case K_CLOCK: clock(c, t, d, fg, now); break;
                case K_AURORA: aurora(c, t, d, fg); break;
                case K_CAL: calendar(c, t, d, fg, bg, idx, now); break;
                case K_MUSIC: music(c, t, fg, now); break;
                case K_PHOTOS: photo(c, t, fg); break;
                case K_SYS: sys(c, t, d, fg); break;
                default:
                    if (t.kind == K_WIDGET) stat(c, t, fg, "", "WIDGET", "loading");   // under the widget's own view
                    else if (t.kind == K_FEED) feedTile(c, t, fg);
                    else if (t.kind == K_SHELL) shellTile(c, t, fg);
                    else if (t.kind == K_THREAT) threatTile(c, t, d, fg);
                    else if (t.kind == K_GIGS) gigsTile(c, t, d, fg);
                    else if (t.kind == K_PLACE) placeTile(c, t, d, fg);
                    else if (t.kind == K_MAP) mapTile(c, t, d, fg);
                    else if (t.kind >= K_TIMER) ctlTile(c, t, d, fg, now);
                    else if (t.kind >= K_HACK) cyberTile(c, t, d, fg);
                    else if (t.kind >= K_BATT) sysTile(c, t, d, fg);
                    else if (t.kind >= K_WIND) skyTile(c, t, d, fg, now);
                    else appTile(c, t, fg, bg, idx, now);
                    break;
            }
            if (rainNow > 0 && t != add && t.kind != K_WIDGET) rain(c, t, idx);
            if (nc() && t != add) ncDecor(c, t, fg, bg);
            if (t.kind == K_WX && t.size != S_SMALL && !showBack) airChip(c, d, r.right - 22 * dp, r.top + 8 * dp);
            if (t.kind == K_MUSIC && t == ctl && scrubF >= 0 && !showBack) {   // scrubbing: a bar across the tile and the time it lands on
                p.setStyle(Paint.Style.FILL); p.setColor(0xCC000000); c.drawRect(r.left, r.bottom - 30 * dp, r.right, r.bottom, p);
                p.setColor(Metro.LINE); c.drawRect(r.left + 12 * dp, r.bottom - 12 * dp, r.right - 12 * dp, r.bottom - 10 * dp, p);
                float hx = r.left + 12 * dp + (r.width() - 24 * dp) * scrubF;
                p.setColor(Metro.ACCENT); c.drawRect(r.left + 12 * dp, r.bottom - 12 * dp, hx, r.bottom - 10 * dp, p); c.drawRect(hx - 1.5f * dp, r.bottom - 18 * dp, hx + 1.5f * dp, r.bottom - 4 * dp, p);
                long ms = (long) (scrubF * Link.mDur);
                text(c, String.format(Locale.US, "%d:%02d / %d:%02d", ms / 60000, (ms / 1000) % 60, Link.mDur / 60000, (Link.mDur / 1000) % 60), r.left + 12 * dp, r.bottom - 17 * dp, 10, MetroShade.mono(getContext()), Metro.ACCENT, Paint.Align.LEFT);
            }
            c.restoreToCount(n);
            if (fk >= 0) c.restoreToCount(fk);
            if (nc()) ncTag(c, t, fg, bg);
            rail(c, t, d, fg);
            if (scanning && t != add) scan(c, t, d);
            long up = SystemClock.uptimeMillis();
            sh = shape(t, r);
            if (pressed == t) { p.setStyle(Paint.Style.FILL); p.setColor(0x33FFFFFF); c.drawPath(sh, p); }
            if (false && t == releasedT) {                          // (the cyan / magenta release blink is gone)
                if (up - releasedAt < 70) {
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp);
                    int k = c.save(); c.translate(-3 * dp, 0); p.setColor(0xCC00E5FF); c.drawPath(sh, p); c.restoreToCount(k);
                    k = c.save(); c.translate(3 * dp, 0); p.setColor(0xCCFF2A6D); c.drawPath(sh, p); c.restoreToCount(k);
                    p.setStyle(Paint.Style.FILL);
                    nextWake = 0;
                } else releasedT = null;
            }
            if (lowCells && t != add && slotRnd(t, up / 2300, 3) < 0.22f && up % 2300 < 90) {   // low cells: a dark flicker
                p.setStyle(Paint.Style.FILL); p.setColor(0xB0000000); c.drawPath(sh, p); nextWake = 0;
            }
            curTile = null;
        }

        /** a tile, or the top of its stack: sliding sideways when it was just swiped, with a dot per tile underneath */
        Tile stackT;                                               // the stack under the finger (a sideways swipe cycles it)

        Tile faceOf(Tile t, int f) { Tile o = t.owner(); if (f <= 0 || o.stack == null || f > o.stack.size()) return t; Tile u = o.stack.get(f - 1); u.r.set(t.r); return u; }

        void drawFace(Canvas c, Tile t, int i, HudRenderer.Data d, long now, long up) {
            Tile o = t.owner();
            int n = t.faces();
            if (n <= 1) { drawTile(c, t, i, d, now); return; }
            long fa = up - o.faceAt;
            if (o.faceFrom >= 0 && fa < 280) {
                float e = HudLauncher.smooth(fa / 280f), w = t.r.width();
                int k = c.save(); c.clipRect(t.r); c.translate(-o.faceDir * w * e, 0); drawTile(c, faceOf(t, o.faceFrom), i, d, now); c.restoreToCount(k);
                k = c.save(); c.clipRect(t.r); c.translate(o.faceDir * w * (1 - e), 0); drawTile(c, faceOf(t, o.face % n), i, d, now); c.restoreToCount(k);
                nextWake = 0;
            } else drawTile(c, faceOf(t, o.face % n), i, d, now);
            float ds = 3 * dp, gp = 5 * dp, x0 = t.r.centerX() - (n - 1) * (ds + gp) / 2, y0 = t.r.bottom - 6 * dp;
            for (int k = 0; k < n; k++) {
                p.setStyle(Paint.Style.FILL); p.setColor(k == o.face % n ? Metro.ACCENT : Metro.LINE);
                c.drawRect(x0 + k * (ds + gp) - ds / 2, y0 - ds / 2, x0 + k * (ds + gp) + ds / 2, y0 + ds / 2, p);
            }
        }

        void cycle(Tile t, int dir) {
            Tile o = t.owner();
            int n = t.faces();
            o.faceFrom = o.face % n; o.face = ((o.face + dir) % n + n) % n; o.faceDir = dir; o.faceAt = SystemClock.uptimeMillis();
            performHapticFeedback(1);
            invalidate();
        }

        /** what is happening now, from the situational lock screen's rules: the next turn, a timer, the stop's departures,
         *  the walk or run, driving, the meeting */
        void situTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            Typeface mono = MetroShade.mono(getContext());
            float x = r.left + 12 * dp, w = r.width() - 24 * dp;
            String tag = Situ.NAME[situNow];
            long now = System.currentTimeMillis();
            switch (situNow) {
                case Situ.NAVIGATING: {
                    int ni = Situ.nav();
                    String title = ni >= 0 ? Link.nTitle[ni] : "", body = ni >= 0 && ni < Link.nText.length && Link.nText[ni] != null ? Link.nText[ni] : "";
                    String all = title + " " + body, dist = Situ.distance(all), step = dist.isEmpty() ? title : title.contains(dist) ? body : title;
                    float as = r.height() * 0.62f;
                    Situ.arrow(c, p, Situ.turn(all), r.left + 12 * dp + as / 2, r.centerY() - 4 * dp, as, Metro.ACCENT);
                    float tx = r.left + 24 * dp + as;
                    text(c, dist.isEmpty() ? "\u2014" : dist, tx, r.top + 46 * dp, 34, MetroShade.light, fg, Paint.Align.LEFT);
                    text(c, fit(step, 14, MetroShade.light, r.right - tx - 12 * dp), tx, r.top + 70 * dp, 14, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                    break;
                }
                case Situ.TIMER: {
                    long end = Situ.timerEnd(sp), sec = Math.max(0, (end - now + 999) / 1000);
                    text(c, sec >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60) : String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60), x, r.top + 62 * dp, 52, MetroShade.light, sec <= 10 ? Metro.RED : fg, Paint.Align.LEFT);
                    text(c, "RINGS AT " + hm(end), x, r.top + 84 * dp, 10, mono, Metro.DIM, Paint.Align.LEFT);
                    break;
                }
                case Situ.TRANSIT: {
                    text(c, fit((Transit.stop == null ? "" : Transit.stop).toUpperCase(Locale.getDefault()), 10, mono, w), x, r.top + 20 * dp, 10, mono, Metro.DIM, Paint.Align.LEFT);
                    java.util.ArrayList<Transit.Dep> L = Transit.deps;
                    for (int i = 0; i < Math.min(2, L.size()); i++) {
                        Transit.Dep dp0 = L.get(i);
                        float y = r.top + (i == 0 ? 54 : 80) * dp;
                        text(c, dp0.line, x, y, i == 0 ? 26 : 16, MetroShade.semi, i == 0 ? Metro.ACCENT : fg, Paint.Align.LEFT);
                        text(c, fit(dp0.dest, i == 0 ? 16 : 13, MetroShade.light, w * 0.55f), x + 58 * dp, y, i == 0 ? 16 : 13, MetroShade.light, fg, Paint.Align.LEFT);
                        text(c, Transit.until(dp0.at, true), r.right - 12 * dp, y, i == 0 ? 26 : 16, MetroShade.light, i == 0 ? Metro.ACCENT : Metro.SUB, Paint.Align.RIGHT);
                    }
                    break;
                }
                case Situ.MOVING: {
                    int cad = Situ.cadence();
                    long ds = Situ.moveSince > 0 ? (SystemClock.elapsedRealtime() - Situ.moveSince) / 1000 : 0;
                    int st0 = (int) Math.max(0, Situ.lastCount - Situ.moveSteps0);
                    tag = cad >= 140 ? "RUNNING" : "WALKING";
                    text(c, String.format(Locale.US, "%d:%02d", ds / 60, ds % 60), x, r.top + 62 * dp, 52, MetroShade.light, fg, Paint.Align.LEFT);
                    text(c, st0 + " STEPS \u00b7 " + cad + " PER MIN \u00b7 " + String.format(Locale.US, "%.2f KM", st0 * (cad >= 140 ? 1.05f : 0.75f) / 1000f), x, r.top + 84 * dp, 10, mono, Metro.DIM, Paint.Align.LEFT);
                    break;
                }
                case Situ.DRIVING: {
                    String nx = d != null && d.calN > 0 && d.calB[0] > now ? d.calT[0] + " \u00b7 " + hm(d.calB[0]) : Link.mediaActive() && Link.mTitle != null ? Link.mTitle : "eyes on the road";
                    text(c, fit(nx, 22, MetroShade.light, w), x, r.top + 54 * dp, 22, MetroShade.light, fg, Paint.Align.LEFT);
                    break;
                }
                case Situ.MEETING: {
                    int mi = d == null ? -1 : Situ.meeting(d, now);
                    if (mi >= 0) {
                        text(c, fit(d.calT[mi] == null ? "busy" : d.calT[mi], 22, MetroShade.light, w), x, r.top + 50 * dp, 22, MetroShade.light, fg, Paint.Align.LEFT);
                        text(c, "ENDS " + hm(d.calE[mi]) + " \u00b7 " + Situ.left(d.calE[mi] - now), x, r.top + 74 * dp, 10, mono, Metro.ACCENT, Paint.Align.LEFT);
                    }
                    break;
                }
                default: break;
            }
            bold(c, "NOW \u00b7 " + tag, x, r.bottom - 10 * dp, 9, Metro.ACCENT, Paint.Align.LEFT);
        }

        /** the nearest stop (within 500 m) and its next departures */
        void departTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            Typeface mono = MetroShade.mono(getContext());
            float x = r.left + (t.size == S_SMALL ? 8 : 12) * dp, w = r.width() - (t.size == S_SMALL ? 16 : 24) * dp;
            android.location.Location f = Places.fresh(l);          // a precise, fresh fix (the HUD's own is rounded to ~1 km)
            if (f == null) { stat(c, t, fg, "--", "DEPARTURES", "locating\u2026"); nextWake = Math.min(nextWake, 5000); return; }
            String at = Places.at(l, f);
            if (at != null && Places.leavingSoon(l) == null) { stat(c, t, fg, "--", "DEPARTURES", "at " + at); return; }   // at home or work only when you usually leave about now
            if (Transit.provider(f.getLatitude(), f.getLongitude()) == Transit.NONE) { stat(c, t, fg, "--", "DEPARTURES", "no planner here"); return; }
            Transit.near(f.getLatitude(), f.getLongitude());
            java.util.ArrayList<Transit.Dep> L = Transit.deps;
            if (Transit.stop == null || L.isEmpty()) { stat(c, t, fg, "--", "DEPARTURES", Transit.busy ? "asking\u2026" : "no stop within 500 m"); return; }
            text(c, fit(Transit.stop.toUpperCase(Locale.getDefault()) + " \u00b7 " + Math.round(Transit.stopM) + " M", 9, mono, w), x, r.top + 16 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
            int rows = t.size == S_SMALL ? 1 : t.size == S_LARGE ? 6 : 3;
            float rh = (r.height() - 26 * dp) / rows;
            for (int i = 0; i < Math.min(rows, L.size()); i++) {
                Transit.Dep dp0 = L.get(i);
                float y = r.top + 22 * dp + rh * i + rh * 0.62f;
                text(c, dp0.line, x, y, t.size == S_SMALL ? 18 : 16, MetroShade.semi, i == 0 ? Metro.ACCENT : fg, Paint.Align.LEFT);
                if (t.size != S_SMALL) text(c, fit(dp0.dest, 13, MetroShade.light, w * 0.55f), x + 44 * dp, y, 13, MetroShade.light, fg, Paint.Align.LEFT);
                text(c, Transit.until(dp0.at, true) + (dp0.live ? "" : "*"), r.right - (t.size == S_SMALL ? 8 : 12) * dp, y, t.size == S_SMALL ? 14 : 16, MetroShade.light, i == 0 ? Metro.ACCENT : Metro.SUB, Paint.Align.RIGHT);
            }
            nextWake = Math.min(nextWake, 30000);
        }

        /** Bluetooth devices with the phone and their batteries; usual ones that aren't here, with when they were last seen */
        void devicesTile(Canvas c, Tile t, int fg) {
            RectF r = t.r;
            Typeface mono = MetroShade.mono(getContext());
            float x = r.left + (t.size == S_SMALL ? 8 : 12) * dp, w = r.width() - (t.size == S_SMALL ? 16 : 24) * dp;
            java.util.ArrayList<Devices.D> con = Devices.connected(), miss = Devices.missingNow();
            if (con.isEmpty() && miss.isEmpty() && t.size == S_SMALL) { stat(c, t, fg, "0", "DEVICES"); return; }
            float y = r.top + 22 * dp, rh = 22 * dp;
            for (Devices.D dv : miss) {
                if (y > r.bottom - 18 * dp) break;
                text(c, fit("NOT WITH YOU \u00b7 " + dv.name.toUpperCase(Locale.getDefault()), 9, mono, w), x, y, 9, mono, Metro.RED, Paint.Align.LEFT); y += rh * 0.8f;
            }
            for (Devices.D dv : con) {
                if (y > r.bottom - 18 * dp) break;
                text(c, fit(Devices.shortName(dv.name).toLowerCase(Locale.getDefault()), 15, MetroShade.light, w - 70 * dp), x, y, 15, MetroShade.light, fg, Paint.Align.LEFT);
                if (dv.battery >= 0) {
                    int col = dv.battery <= 15 ? Metro.RED : dv.battery <= 30 ? 0xFFE0AF68 : Metro.ACCENT;
                    float gx = r.right - 64 * dp, gw = 30 * dp;
                    p.setStyle(Paint.Style.FILL); p.setColor(Metro.LINE); c.drawRect(gx, y - 7 * dp, gx + gw, y - 3 * dp, p);
                    p.setColor(col); c.drawRect(gx, y - 7 * dp, gx + gw * dv.battery / 100f, y - 3 * dp, p);
                    text(c, dv.battery + "", r.right - 12 * dp, y, 12, mono, col, Paint.Align.RIGHT);
                }
                y += rh;
            }
            for (Devices.D dv : Devices.list()) {
                if (y > r.bottom - 18 * dp) break;
                if (dv.connected || miss.contains(dv) || !dv.usual()) continue;
                String away = Devices.away(dv);
                text(c, fit(dv.name.toLowerCase(Locale.getDefault()) + " \u00b7 " + Devices.ago(dv.lastSeen) + (away.isEmpty() ? "" : " \u00b7 " + away), 10, mono, w), x, y, 10, mono, Metro.DIM, Paint.Align.LEFT);
                y += rh * 0.8f;
            }
            if (con.isEmpty() && miss.isEmpty() && y == r.top + 22 * dp) text(c, "nothing connected", x, y, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
            bold(c, "DEVICES", x, r.bottom - 10 * dp, 9, Metro.ACCENT, Paint.Align.LEFT);
            nextWake = Math.min(nextWake, 30000);
        }

        /** the detail face: a header and label / value rows (MetroStart.backRows) */
        void backFace(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            Typeface mono = MetroShade.mono(getContext());
            float x = r.left + 10 * dp, w = r.width() - 20 * dp, y = r.top + 18 * dp;
            text(c, "// " + kindName(t.kind).toUpperCase(Locale.ROOT), x, y, 9, mono, Metro.accent(0xCC), Paint.Align.LEFT);
            boolean small = t.size == S_SMALL;
            for (String[] row : backRows(t, d)) {
                if (y > r.bottom - (small ? 14 : 20) * dp) break;
                y += (small ? 13 : 16) * dp;
                if (small) { text(c, fit(row[1], 10, mono, w), x, y, 10, mono, fg, Paint.Align.LEFT); continue; }
                text(c, row[0], x, y, 9, mono, Metro.DIM, Paint.Align.LEFT);
                text(c, fit(row[1], 11, mono, w * 0.62f), r.right - 10 * dp, y, 11, mono, fg, Paint.Align.RIGHT);
            }
        }

        /** the control tiles' faces */
        void ctlTile(Canvas c, Tile t, HudRenderer.Data d, int fg, long now) {
            RectF r = t.r;
            Typeface mono = MetroShade.mono(getContext());
            switch (t.kind) {
                case K_SITU: situTile(c, t, d, fg); return;
                case K_BED: {                                      // the next alarm, and the sleep you'd get going now
                    long al = Moments.nextAlarm(getContext()), m = (al - System.currentTimeMillis()) / 60000;
                    if (al <= 0) { stat(c, t, fg, "--", "BEDTIME", "no alarm set"); return; }
                    stat(c, t, fg, hm(al), "ALARM", t.size == S_SMALL ? new String[0] : new String[]{(m / 60) + " H " + (m % 60) + " MIN SLEEP", "IF YOU GO NOW"});
                    return;
                }
                case K_CODE: {                                     // a sign-in code: big, tap copies
                    String[] cd = Moments.code();
                    if (cd == null) { stat(c, t, fg, "--", "CODE", "gone"); return; }
                    text(c, cd[0], r.left + 12 * dp, r.top + 12 * dp + (t.size == S_SMALL ? 22 : 44) * sd, t.size == S_SMALL ? 22 : 44, MetroShade.light, Metro.ACCENT, Paint.Align.LEFT);
                    text(c, fit((cd[1] == null ? "" : cd[1].toUpperCase(Locale.getDefault())) + " \u00b7 TAP TO COPY", 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
                    return;
                }
                case K_PARCEL: {                                   // a delivery today, or a parcel to pick up
                    int pi = Moments.parcel();
                    if (pi < 0) { stat(c, t, fg, "--", "PARCEL", "nothing on its way"); return; }
                    if (Moments.pickupNote(pi)) {                  // the pickup code big (tap copies it), the station under it
                        String[] pk = Moments.pickup(pi);
                        String ap = Moments.str(Link.nApp, pi).toUpperCase(Locale.getDefault());
                        float bz = t.size == S_SMALL ? 22 : 40;
                        text(c, fit(pk[0] != null ? pk[0] : "PICK UP", bz, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 12 * dp + bz * sd, bz, MetroShade.light, pk[0] != null ? Metro.ACCENT : fg, Paint.Align.LEFT);
                        if (t.size != S_SMALL) text(c, fit(pk[1] != null ? pk[1] : Moments.str(Link.nText, pi).replace('\n', ' '), 13, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 26 * dp + bz * sd, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                        text(c, fit(ap + " \u00b7 PICKUP" + (pk[0] != null ? " \u00b7 TAP TO COPY" : ""), 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                        return;
                    }
                    String app = Moments.str(Link.nApp, pi), win = Moments.window(pi);
                    text(c, fit(win != null ? win : "today", 26, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 38 * dp, 26, MetroShade.light, fg, Paint.Align.LEFT);
                    if (t.size != S_SMALL) text(c, fit(Moments.str(Link.nText, pi).replace('\n', ' '), 13, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 60 * dp, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                    text(c, fit(app.toUpperCase(Locale.getDefault()) + " \u00b7 PARCEL", 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    return;
                }
                case K_RAIL: {                                     // a trip: departure, platform, delay, coach and seat
                    Moments.Rail rl = Moments.rail();
                    if (rl == null) { stat(c, t, fg, "--", "TICKET", "no trip"); return; }
                    String big = rl.dep > 0 ? hm(rl.dep) : "GL " + rl.platform;
                    text(c, big, r.left + 12 * dp, r.top + 12 * dp + 34 * sd, 34, MetroShade.light, fg, Paint.Align.LEFT);
                    if (rl.delay > 0) text(c, "+" + rl.delay, r.right - 12 * dp, r.top + 12 * dp + 26 * sd, 26, MetroShade.light, Metro.RED, Paint.Align.RIGHT);
                    StringBuilder b = new StringBuilder();
                    if (rl.platform != null && rl.dep > 0) b.append("PLATFORM ").append(rl.platform);
                    if (rl.coach != null) b.append(b.length() > 0 ? " \u00b7 " : "").append("COACH ").append(rl.coach);
                    if (rl.seat != null) b.append(b.length() > 0 ? " \u00b7 " : "").append("SEAT ").append(rl.seat);
                    if (t.size != S_SMALL) text(c, fit(rl.title, 14, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 70 * dp, 14, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                    text(c, fit(b.length() > 0 ? b.toString() : "TICKET", 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    return;
                }
                case K_LEAVE: {                                    // the next event with a place: when to set off
                    Moments.Leave lv = Moments.leave(getContext(), d, false);
                    if (lv == null) { stat(c, t, fg, "--", "LEAVE NOW", "no trip ahead"); return; }
                    long m = (lv.by - System.currentTimeMillis()) / 60000;
                    String km = lv.km < 10 ? String.format(Locale.US, "%.1f KM", lv.km) : Math.round(lv.km) + " KM";
                    String how = lv.trip != null && lv.trip.summary != null ? lv.trip.summary + (lv.trip.platform != null ? " \u00b7 GL " + lv.trip.platform : "") + " \u00b7 ARR " + hm(lv.trip.arrive)
                            : km + " \u00b7 " + lv.mode.toUpperCase(Locale.ROOT) + " ~" + lv.min + " MIN";
                    stat(c, t, fg, hm(lv.by), "LEAVE BY \u00b7 TAP TO GO", t.size == S_SMALL ? new String[0]
                            : new String[]{m <= 0 ? "LEAVE NOW" : "IN " + m + " MIN", how, (lv.title == null ? "" : lv.title.toUpperCase(Locale.getDefault())) + " " + hm(lv.start)});
                    return;
                }
                case K_FLIGHT: {                                   // boarding or departure, gate, flight number, delay
                    Moments.Flight fl = Moments.flight();
                    if (fl == null) { stat(c, t, fg, "--", "FLIGHT", "no flight"); return; }
                    String big = fl.board > 0 ? hm(fl.board) : fl.dep > 0 ? hm(fl.dep) : "GATE " + fl.gate;
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    if (fl.gate != null && (fl.board > 0 || fl.dep > 0)) L.add("GATE " + fl.gate);
                    if (fl.board > 0 && fl.dep > 0) L.add("DEPARTS " + hm(fl.dep));
                    if (fl.delayed) L.add("DELAYED");
                    stat(c, t, fl.delayed ? Metro.RED : fg, big, (fl.board > 0 ? "BOARDING" : fl.dep > 0 ? "DEPARTS" : "FLIGHT") + (fl.no != null ? " \u00b7 " + fl.no : ""),
                            t.size == S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return;
                }
                case K_CHARGE: {                                   // charging: 80 % and full; else a low battery before a day out
                    if (d == null) { stat(c, t, fg, "--", "CHARGING"); return; }
                    if (!d.charging) {
                        long until = Learn.batteryUntil(getContext(), d);
                        stat(c, t, d.battery <= 20 ? Metro.RED : fg, d.battery + " %", "CHARGE NOW", t.size == S_SMALL ? new String[0]
                                : new String[]{until > 0 ? "LASTS UNTIL ABOUT " + hm(until) : "BEFORE YOU HEAD OUT", d.calN > 0 && !d.calAll[0] ? "FIRST " + hm(d.calB[0]) : ""});
                        return;
                    }
                    long a80 = Moments.at80(getContext(), d), full = Moments.toFull(getContext());
                    stat(c, t, fg, d.battery + " %", "CHARGING", t.size == S_SMALL ? new String[0]
                            : new String[]{a80 == 0 ? "PAST 80 %" : a80 > 0 ? "80 % AT " + hm(a80) : "", full > 0 ? "FULL AT " + hm(System.currentTimeMillis() + full) : ""});
                    return;
                }
                case K_UNANS: {                                    // a starred contact waiting for an answer
                    Moments.Unans u = Moments.unanswered(getContext());
                    if (u == null) { stat(c, t, fg, "--", "UNANSWERED"); return; }
                    long h = (System.currentTimeMillis() - u.when) / 3600000L;
                    stat(c, t, fg, u.name, u.how, t.size == S_SMALL ? new String[0] : new String[]{u.text, h + " H AGO"});
                    return;
                }
                case K_GOLDEN: {                                   // golden hour, and sunset
                    long[] g = Moments.golden(d);
                    if (g == null) { stat(c, t, fg, "--", "GOLDEN HOUR"); return; }
                    long nw = System.currentTimeMillis();
                    double cl = Moments.cloudAt(d, g[1]);
                    stat(c, t, Metro.blend(fg, 0xFFFF9E64, 0.6f), hm(g[1]), "SUNSET", t.size == S_SMALL ? new String[0]
                            : new String[]{nw >= g[0] ? "GOLDEN HOUR NOW" : "GOLDEN FROM " + hm(g[0]), Double.isNaN(cl) ? "" : "CLOUD " + Math.round(cl) + " %"});
                    return;
                }
                case K_PARK: {                                     // where the car is
                    double[] pk = Life.parked();
                    if (pk == null) { stat(c, t, fg, "--", "PARKED"); return; }
                    long ago = (System.currentTimeMillis() - (long) pk[2]) / 60000;
                    stat(c, t, fg, pk[3] >= 1000 ? String.format(Locale.US, "%.1f KM", pk[3] / 1000) : Math.round(pk[3]) + " M", "YOUR CAR \u00b7 TAP TO WALK THERE", t.size == S_SMALL ? new String[0] : new String[]{"PARKED " + (ago >= 60 ? ago / 60 + " H " : "") + ago % 60 + " MIN AGO"});
                    return;
                }
                case K_TRIP: {                                     // far from home
                    String tw = Life.trip(getContext());
                    stat(c, t, fg, tw == null ? "--" : tw.toUpperCase(Locale.getDefault()), "TRIP", t.size == S_SMALL ? new String[0] : new String[]{"FAR FROM HOME", "TAP: YOUR PLACES"});
                    return;
                }
                case K_LOAD: {                                     // the day's meetings
                    Life.Load ld = Life.load(getContext());
                    if (ld == null) { stat(c, t, fg, "--", "MEETINGS"); return; }
                    stat(c, t, ld.backToBack >= 2 ? Metro.ORANGE : fg, String.format(Locale.US, "%.1f H", ld.hours), "IN MEETINGS TODAY", t.size == S_SMALL ? new String[0]
                            : new String[]{ld.events + " EVENTS \u00b7 " + ld.backToBack + " BACK-TO-BACK", ld.longestRun >= 2 * 3600000L ? "LONGEST RUN " + ld.longestRun / 3600000L + " H: KEEP A BREAK" : ""});
                    return;
                }
                case K_FOCUSWIN: {                                 // a stretch that is usually quiet
                    long[] fw = Life.nextFocus(getContext());
                    if (fw == null) { stat(c, t, fg, "--", "FOCUS WINDOW"); return; }
                    stat(c, t, fg, hm(fw[0]), "FOCUS WINDOW \u00b7 UNTIL " + hm(fw[1]), t.size == S_SMALL ? new String[0] : new String[]{"USUALLY FEW INTERRUPTIONS", "A GOOD TIME FOR DEEP WORK"});
                    return;
                }
                case K_SNOOP: {                                    // background use of camera, microphone, location
                    java.util.ArrayList<Privacy.Access> sn = Privacy.snooping(getContext());
                    if (sn.isEmpty()) { stat(c, t, fg, "--", "PRIVACY"); return; }
                    Privacy.Access a = sn.get(0);
                    stat(c, t, Metro.RED, Privacy.label(getContext(), a.pkg), Privacy.opName(a.op).toUpperCase(Locale.ROOT) + " IN THE BACKGROUND", t.size == S_SMALL ? new String[0] : new String[]{"AT " + hm(a.at) + (sn.size() > 1 ? " \u00b7 +" + (sn.size() - 1) + " MORE" : ""), "TAP: THE AUDIT"});
                    return;
                }
                case K_UPDATES: {                                  // an update that asks for more
                    Care.Update up = null;
                    for (Care.Update u : Care.updates(getContext())) if (!u.added.isEmpty()) { up = u; break; }
                    if (up == null) { stat(c, t, fg, "--", "UPDATES"); return; }
                    stat(c, t, Metro.ORANGE, up.label, "UPDATED \u00b7 NEW PERMISSIONS", t.size == S_SMALL ? new String[0] : new String[]{android.text.TextUtils.join(", ", up.added).toLowerCase(Locale.ROOT)});
                    return;
                }
                case K_ASK: {                                      // teach mode
                    String[] qq = Features.question(getContext());
                    stat(c, t, Metro.ACCENT, "?", "TEACH \u00b7 TAP TO ANSWER", t.size == S_SMALL || qq == null ? new String[0] : new String[]{qq[1].toUpperCase(Locale.getDefault())});
                    return;
                }
                case K_DEAD: {                                     // the signal usually drops ahead
                    int m = Senses.deadAhead(getContext());
                    stat(c, t, Metro.ORANGE, m > 0 ? m + " M" : "--", "NO SIGNAL AHEAD", t.size == S_SMALL ? new String[0] : new String[]{"LOAD WHAT YOU NEED NOW"});
                    return;
                }
                case K_LOOPS: {                                    // quick checks today
                    Life.Loops lp = Life.loops(getContext());
                    if (lp == null || lp.top == null) { stat(c, t, fg, "--", "QUICK CHECKS"); return; }
                    stat(c, t, fg, lp.topN + "\u00d7", Privacy.label(getContext(), lp.top).toUpperCase(Locale.getDefault()) + " CHECKS TODAY", t.size == S_SMALL ? new String[0] : new String[]{String.format(Locale.US, "USUALLY %.0f A DAY", lp.topUsual), "SCREEN ON, ONE APP, OFF AGAIN"});
                    return;
                }
                case K_SLOT: {                                     // a gap in the calendar, and what is left to do
                    Flow.Slot sl = Flow.slot(getContext(), todo());
                    if (sl == null) { stat(c, t, fg, "--", "FREE SLOT"); return; }
                    long mn = (sl.to - sl.from) / 60000;
                    stat(c, t, fg, hm(sl.from), "FREE \u00b7 " + (mn >= 120 ? mn / 60 + " H" : mn + " MIN") + " \u00b7 " + sl.todo.size() + " TO DO",
                            t.size == S_SMALL ? new String[0] : new String[]{sl.todo.get(0), sl.todo.size() > 1 ? sl.todo.get(1) : ""});
                    return;
                }
                case K_REMIND: {                                   // arrived where a to-do belongs
                    java.util.ArrayList<String> rm = Flow.reminders;
                    if (rm.isEmpty()) { stat(c, t, fg, "--", "HERE"); return; }
                    stat(c, t, Metro.ACCENT, rm.get(0), "HERE \u00b7 " + (Flow.lastPlace == null ? "" : Flow.lastPlace.toUpperCase(Locale.getDefault())), t.size == S_SMALL ? new String[0] : new String[]{rm.size() > 1 ? rm.get(1) : "", rm.size() > 2 ? "+" + (rm.size() - 2) + " MORE" : ""});
                    return;
                }
                case K_DELAY: {                                    // your connection is running late
                    long[] dl = Flow.delay(getContext(), Moments.leave(getContext(), d, false));
                    if (dl == null) { stat(c, t, fg, "--", "ON TIME"); return; }
                    stat(c, t, Metro.RED, "+" + dl[0], "MIN LATE \u00b7 " + Flow.delayLine(Moments.leave(getContext(), d, false)).toUpperCase(Locale.getDefault()),
                            t.size == S_SMALL ? new String[0] : new String[]{"DEPARTS " + hm(dl[2]), dl[1] == 0 ? "LEAVE A LITTLE LATER" : "AT YOUR STOP"});
                    return;
                }
                case K_GO: {                                       // about to leave work (or home): one tap to navigate the other way
                    String to = "work".equals(Places.leavingSoon(getContext())) ? "HOME" : "WORK";
                    int tm = Learn.trip(getContext(), "work".equals(to.toLowerCase(Locale.ROOT)) ? "home" : "work", to.toLowerCase(Locale.ROOT), System.currentTimeMillis());
                    stat(c, t, fg, to.equals("HOME") ? "\u2302" : "\u25a3", "GO " + to + " \u00b7 TAP", t.size == S_SMALL ? new String[0] : new String[]{tm > 0 ? "USUALLY " + tm + " MIN" : "", "MAPS NAVIGATION"});
                    return;
                }
                case K_NAV: {                                      // on the way: the navigation's arrival
                    long[] nv = Moments.navEta();
                    if (nv == null) { stat(c, t, fg, "--", "ARRIVAL"); return; }
                    stat(c, t, fg, hm(nv[0]), "ARRIVE", t.size == S_SMALL ? new String[0] : new String[]{nv[1] + " MIN" + (nv[2] > 0 ? String.format(Locale.US, " \u00b7 %.1f KM", nv[2] / 1000f) : ""), Situ.nav() >= 0 ? Moments.str(Link.nTitle, Situ.nav()) : ""});
                    return;
                }
                case K_PATHS: {                                    // the latest path, drawn, and the week's climbing
                    java.util.ArrayList<Tracker.Track> wk = Tracker.week(getContext(), 0);
                    float gain = 0; java.util.Calendar kk = java.util.Calendar.getInstance(); kk.setTimeInMillis(Moments.weekStart());
                    for (int q = 0; q < 7; q++) { gain += Tracker.logged(getContext(), Moments.dayKey(kk)); kk.add(java.util.Calendar.DAY_OF_YEAR, 1); }
                    if (!wk.isEmpty() && t.size != S_SMALL) {
                        RectF ar = new RectF(r.left + 10 * dp, r.top + 10 * dp, r.right - 10 * dp, r.bottom - 34 * dp);
                        Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG); pp.setStyle(Paint.Style.STROKE); pp.setStrokeWidth(1.6f * dp); pp.setStrokeCap(Paint.Cap.ROUND);
                        pp.setColor((Metro.ACCENT & 0x00FFFFFF) | 0x60000000);
                        double[] bx = Tracker.box(wk);
                        Tracker.draw(c, ar, wk, pp, bx);
                        pp.setColor(Metro.ACCENT); pp.setStrokeWidth(2.2f * dp);
                        Tracker.draw(c, ar, wk.subList(0, 1), pp, bx);
                    }
                    float km = 0; for (Tracker.Track tk : wk) km += tk.km;
                    text(c, fit(String.format(Locale.US, "%.1f KM \u00b7 \u2191 %d M THIS WEEK", km, Math.round(gain)), 9, mono, r.width() - 24 * dp), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    if (wk.isEmpty() || t.size == S_SMALL) text(c, String.valueOf(Math.round(gain)), r.left + 12 * dp, r.top + 44 * dp, 34, MetroShade.light, fg, Paint.Align.LEFT);
                    return;
                }
                case K_AWAY: {                                     // what came in while away, most important first
                    java.util.ArrayList<Integer> dg = Habits.digest(getContext());
                    if (dg.isEmpty()) { stat(c, t, fg, "--", "WHILE AWAY"); return; }
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    for (int k = 0; k < Math.min(3, dg.size()); k++) {
                        int ni = dg.get(k);
                        L.add(Moments.str(Link.nApp, ni).toUpperCase(Locale.getDefault()) + " \u00b7 " + Moments.str(Link.nTitle, ni) + (Moments.str(Link.nText, ni).isEmpty() ? "" : ": " + Moments.str(Link.nText, ni).replace('\n', ' ')));
                    }
                    java.util.Collections.reverse(L);                 // stat draws its lines bottom-up: the most important on top
                    stat(c, t, fg, String.valueOf(dg.size()), "WHILE AWAY \u00b7 TAP FOR THE PANEL", t.size == S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return;
                }
                case K_ROUTINE: {                                  // a learnt quiet routine, offered once
                    stat(c, t, fg, "\u224b", "QUIET ROUTINE", t.size == S_SMALL ? new String[0] : new String[]{"YOU SILENCE IT HERE NOW", "TAP: DO IT FOR ME"});
                    return;
                }
                case K_UNUSUAL: {                                  // an app far beyond its usual today
                    Learn.Unusual u = Learn.unusual(getContext());
                    if (u == null) { stat(c, t, fg, "--", "UNUSUAL USE"); return; }
                    long mn = u.today / 60000;
                    stat(c, t, fg, u.label, "UNUSUAL TODAY", t.size == S_SMALL ? new String[0] : new String[]{String.format(Locale.US, "%.1f\u00d7 YOUR USUAL DAY", u.ratio), (mn / 60 > 0 ? (mn / 60) + " H " : "") + (mn % 60) + " MIN SO FAR"});
                    return;
                }
                case K_WEEK: {                                     // the week so far
                    Moments.Week wk = Moments.week(getContext(), d);
                    if (wk == null) { stat(c, t, fg, "--", "THIS WEEK", "adding it up"); return; }
                    String big = wk.steps >= 10000 ? String.format(Locale.US, "%.1fK", wk.steps / 1000f) : String.valueOf(wk.steps);
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    if (wk.screen >= 0) {
                        long mn = wk.screen / 60000;
                        String ch = wk.screenPrev > 0 ? String.format(Locale.US, " (%+d %%)", Math.round((wk.screen - wk.screenPrev) * 100f / wk.screenPrev)) : "";
                        L.add("SCREEN " + (mn / 60) + " H " + (mn % 60) + " MIN" + ch);
                    }
                    if (wk.busiest != null) L.add("BUSIEST " + wk.busiest + " \u00b7 " + wk.busiestN + " EVENTS");
                    float acc = Learn.accuracy(getContext());
                    if (acc >= 0) L.add("APPS FOR NOW RIGHT " + Math.round(acc * 100) + " %");
                    int sv = Flow.savedThisWeek(getContext());
                    if (sv > 0) L.add("NOW SAVED YOU ~" + sv + " TAPS");
                    stat(c, t, fg, big, "STEPS THIS WEEK" + (wk.stepDays > 0 && wk.stepDays < 7 ? " \u00b7 " + wk.stepDays + " DAYS" : ""), t.size == S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return;
                }
                case K_FOCUS: {                                    // a busy block: focus on, or tap to set it
                    Moments.Busy bz = Moments.busyNow(getContext());
                    boolean on = Moments.focusing(getContext());
                    long end = on ? Moments.focusUntil(getContext()) : bz != null ? bz.end : 0;
                    if (end == 0) { stat(c, t, fg, "--", "FOCUS"); return; }
                    long m = Math.max(0, (end - System.currentTimeMillis()) / 60000);
                    stat(c, t, on ? Metro.ACCENT : fg, hm(end), on ? "FOCUS ON" : "FOCUS", t.size == S_SMALL ? new String[0]
                            : new String[]{bz != null && bz.title != null ? bz.title.toUpperCase(Locale.getDefault()) : "", on ? m + " MIN LEFT \u00b7 TAP TO END" : "TAP: SILENCE AND HIDE FEEDS"});
                    return;
                }
                case K_DRY: {                                      // raining now: when it stops
                    if (d == null || d.dryAt == 0) { stat(c, t, fg, "--", "DRY SPELL", "not raining"); return; }
                    if (d.dryAt < 0) { stat(c, t, fg, "6 H+", "RAIN", "no dry spell soon"); return; }
                    long m = Math.max(0, (d.dryAt - System.currentTimeMillis()) / 60000);
                    stat(c, t, fg, hm(d.dryAt), "DRY FROM", t.size == S_SMALL ? new String[0] : new String[]{"IN " + m + " MIN", "FOR " + (d.dryMin >= 180 ? "3 H+" : d.dryMin + " MIN")});
                    return;
                }
                case K_TRAVEL: {                                   // another time zone than home's: the time here and at home
                    if (d == null || d.locTz == null) { stat(c, t, fg, "--", "TRAVEL"); return; }
                    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
                    f.setTimeZone(java.util.TimeZone.getTimeZone(d.locTz));
                    String here = f.format(new java.util.Date());
                    String zone = d.locTz.substring(d.locTz.lastIndexOf('/') + 1).replace('_', ' ');
                    float rt = Moments.rate(getContext());
                    String h = Moments.homeCurrency(getContext()), lc = Moments.localCurrency(getContext());
                    java.util.ArrayList<String> L = new java.util.ArrayList<String>();
                    java.text.SimpleDateFormat hf = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
                    hf.setTimeZone(java.util.TimeZone.getTimeZone(Moments.homeTz(getContext())));
                    L.add("HOME " + hf.format(new java.util.Date()));
                    if (!Float.isNaN(rt)) L.add(String.format(Locale.US, "1 %s = %.2f %s", h, rt, lc));
                    if (Moments.roaming(getContext())) L.add("ROAMING");
                    stat(c, t, fg, here, zone.toUpperCase(Locale.getDefault()), t.size == S_SMALL ? new String[0] : L.toArray(new String[0]));
                    return;
                }
                case K_JOIN: {                                     // a meeting with a video link, starting now
                    String[] f = MetroStart.dec(t.key).split("\\|", 2);
                    String title = f.length > 1 ? f[1] : "", host = f[0].replaceAll("https?://([^/]+).*", "$1");
                    int mi = -1; if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) if (title.equals(d.calT[i])) mi = i;
                    long m = mi >= 0 ? (d.calB[mi] - System.currentTimeMillis()) / 60000 : 0;
                    text(c, "JOIN", r.left + 12 * dp, r.top + 50 * dp, 40, MetroShade.light, Metro.ACCENT, Paint.Align.LEFT);
                    text(c, fit(title, 16, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 74 * dp, 16, MetroShade.light, fg, Paint.Align.LEFT);
                    text(c, (m > 0 ? "IN " + m + " MIN" : "NOW") + " \u00b7 " + host.toUpperCase(Locale.ROOT), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
                    return;
                }
                case K_CHAT: {                                     // a live conversation: who, and the latest lines
                    int ni = -1; for (int i = 0; i < Link.nKey.length; i++) if (Link.nKey[i].equals(t.key)) ni = i;
                    if (ni < 0) { stat(c, t, fg, "--", "CONVERSATION", "ended"); return; }
                    String who = ni < Link.nTitle.length ? Link.nTitle[ni] : "", app = ni < Link.nApp.length ? Link.nApp[ni] : "";
                    text(c, fit(who, 26, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 38 * dp, 26, MetroShade.light, fg, Paint.Align.LEFT);
                    String[] lines = ni < Link.nText.length && Link.nText[ni] != null ? Link.nText[ni].split("\n") : new String[0];
                    float y = r.top + 60 * dp;
                    for (int i = Math.max(0, lines.length - 2); i < lines.length; i++, y += 18 * dp) text(c, fit(lines[i], 14, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, y, 14, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                    text(c, (app == null ? "" : app.toUpperCase(Locale.getDefault())) + " \u00b7 TAP TO REPLY", r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.ACCENT, Paint.Align.LEFT);
                    return;
                }
                case K_DEPART: departTile(c, t, d, fg); return;
                case K_DEVS: devicesTile(c, t, fg); return;
                case K_TIMER: {
                    int m = timerMin(t);
                    stat(c, t, fg, String.valueOf(m), ctl == t && ctlMoved ? "DRAG · MIN" : "TIMER · MIN", t.size == S_SMALL ? new String[0] : new String[]{"TAP STARTS", "DRAG SETS"});
                    break;
                }
                case K_RINGER: {
                    android.media.AudioManager am = (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                    int rm = am == null ? 2 : am.getRingerMode();
                    stat(c, t, fg, rm == 2 ? "♪" : rm == 1 ? "≋" : "Ø", rm == 2 ? "SOUND" : rm == 1 ? "VIBRATE" : "SILENT");
                    break;
                }
                case K_CONTACT: {
                    String[] ct = contact(t);
                    stat(c, t, fg, Metro.sym(ct[0]), ct[0].toUpperCase(Locale.getDefault()), t.size == S_SMALL ? new String[0] : new String[]{ct[1]});
                    text(c, "MSG", r.right - 8 * dp, r.bottom - 8 * dp, 9, mono, Metro.accent(0xCC), Paint.Align.RIGHT);
                    break;
                }
                case K_COUNT: {
                    String[] f = counter(t);
                    stat(c, t, fg, f[1], f[0].toUpperCase(Locale.getDefault()), t.size == S_SMALL ? new String[0] : new String[]{"TAP +1"});
                    break;
                }
                case K_CHECK: {
                    for (int i = checkRows.size() - 1; i >= 0; i--) if (checkRows.get(i)[3] == r.top) checkRows.remove(i);
                    ArrayList<String[]> L = checks(t);
                    float x = r.left + 10 * dp, y = r.top + 8 * dp, rh = 22 * dp;
                    int done = 0; for (String[] it : L) if ("1".equals(it[0])) done++;
                    text(c, "CHECKLIST · " + done + "/" + L.size(), x, y + 10 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
                    y += 16 * dp;
                    for (int i = 0; i < L.size() && y + rh <= r.bottom - 4 * dp; i++, y += rh) {
                        boolean on = "1".equals(L.get(i)[0]);
                        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(on ? Metro.ACCENT : Metro.LINE);
                        c.drawRect(x, y + 5 * dp, x + 11 * dp, y + 16 * dp, p);
                        p.setStyle(Paint.Style.FILL);
                        if (on) { p.setColor(Metro.ACCENT); c.drawRect(x + 3 * dp, y + 8 * dp, x + 8 * dp, y + 13 * dp, p); }
                        text(c, fit(L.get(i)[1], 14, MetroShade.light, r.width() - 40 * dp), x + 18 * dp, y + 15 * dp, 14, MetroShade.light, on ? Metro.DIM : fg, Paint.Align.LEFT);
                        if (on) { p.setColor(Metro.DIM); c.drawRect(x + 18 * dp, y + 10.5f * dp, x + 18 * dp + Math.min(r.width() - 40 * dp, p.measureText(L.get(i)[1])), y + 11.5f * dp, p); }
                        checkRows.add(new float[]{y, y + rh, i, r.top});
                    }
                    if (y + rh <= r.bottom) { text(c, "+ ADD", x, y + 15 * dp, 10, mono, Metro.accent(0xCC), Paint.Align.LEFT); checkRows.add(new float[]{y, r.bottom, -1, r.top}); }
                    break;
                }
                case K_NETW: {
                    if (nwAt == 0 && nwScanAt == 0) netScan();
                    boolean scan = SystemClock.uptimeMillis() - nwScanAt < 600;
                    String big = nwPing.startsWith("LOST") ? "LOST" : nwNet;
                    if (scan) { big = Metro.scramble(big, (SystemClock.uptimeMillis() - nwScanAt) / 600f, SystemClock.uptimeMillis() / 45); nextWake = 0; }
                    String ago = nwAt == 0 ? "SCANNING" : "SCAN " + ago(System.currentTimeMillis() - nwAt).toUpperCase(Locale.ROOT);
                    stat(c, t, fg, big, "NETWORK", t.size == S_SMALL ? new String[]{"VPN " + nwVpn} : new String[]{"VPN " + nwVpn + " · DNS " + nwDns, "PING " + nwPing, ago});
                    break;
                }
                default: break;
            }
        }

        /** data rail: a 2 dp strip along the bottom of a live tile, full when its data is fresh, draining as it ages,
         *  amber once stale (weather: 60 min, NOAA space weather: 30 min) */
        void rail(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            if (d == null) return;
            long at, max;
            switch (t.kind) {
                case K_CLOCK: case K_WX: case K_CLOUD: at = d.wxUpd; max = 3600000L; break;
                case K_AURORA: case K_WIND: case K_BZ: case K_XRAY: at = d.swUpd; max = 1800000L; break;
                default: return;
            }
            if (at <= 0) return;
            float age = (d.wallMs - at) / (float) max;
            RectF r = t.r;
            // Night City: the rail runs between the notch and the data tag, so the three never cross
            float x0 = nc() ? r.left + notchEnd(t, r) + 4 * dp : r.left;
            float x1 = nc() && t.size != S_SMALL ? tagLeft(t) - 4 * dp : r.right;
            if (x1 <= x0) return;
            float y0 = r.bottom - 2.5f * dp;
            p.setStyle(Paint.Style.FILL);
            p.setColor(dim(fg, 0.18f)); c.drawRect(x0, y0, x1, r.bottom, p);
            if (age >= 1) { p.setColor(Metro.ORANGE); c.drawRect(x0, y0, x1, r.bottom, p); }
            else { p.setColor(dim(fg, 0.85f)); c.drawRect(x0, y0, x0 + (x1 - x0) * (1 - age), r.bottom, p); }
        }

        // ---- text helpers (sizes in sp)
        void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a) {
            p.setStyle(Paint.Style.FILL);
            boolean big = size >= 28;
            if (big && tf == MetroShade.light) tf = MetroShade.condL;   // big numbers and type: the condensed face
            p.setTypeface(tf); p.setTextSize(size * sd); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(false);
            s = dec(s, x, y, size);
            if (big && cyber() && MetroIcons.lum(col) > 0.5f) p.setShadowLayer(6 * dp, 0, 0, (col & 0xFFFFFF) | 0x66000000);   // neon type
            c.drawText(s, x, y, p);
            p.clearShadowLayer();
            p.setTextAlign(Paint.Align.LEFT);
        }

        void bold(Canvas c, String s, float x, float y, float size, int col, Paint.Align a) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(l.mono); p.setTextSize(size * sd); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(true);
            c.drawText(dec(s, x, y, size), x, y, p);
            p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
        }

        String fit(String s, float size, Typeface tf, float maxW) {
            p.setTypeface(tf); p.setTextSize(size * sd);
            if (p.measureText(s) <= maxW) return s;
            for (int k = s.length() - 1; k > 0; k--) { String t = s.substring(0, k) + "\u2026"; if (p.measureText(t) <= maxW) return t; }
            return "\u2026";
        }

        /** greedy word wrap into at most maxLines lines; the last one is ellipsised */
        ArrayList<String> wrap(String s, float size, Typeface tf, float maxW, int maxLines) {
            ArrayList<String> out = new ArrayList<String>();
            p.setTypeface(tf); p.setTextSize(size * sd);
            String[] words = s.split("\\s+");
            StringBuilder cur = new StringBuilder();
            int i = 0;
            for (; i < words.length; i++) {
                String tryS = cur.length() == 0 ? words[i] : cur + " " + words[i];
                if (p.measureText(tryS) <= maxW || cur.length() == 0) { cur.setLength(0); cur.append(tryS); continue; }
                out.add(cur.toString()); cur.setLength(0); cur.append(words[i]);
                if (out.size() == maxLines - 1) { i++; break; }
            }
            if (out.size() == maxLines - 1) for (; i < words.length; i++) cur.append(' ').append(words[i]);
            if (cur.length() > 0) out.add(fit(cur.toString(), size, tf, maxW));
            return out;
        }

        float pad() { return 10 * dp; }
        int dim(int col, float a) { return (Math.round(a * 255) << 24) | (col & 0xFFFFFF); }

        /** 0 = face, 1 = back; animated with a hold-transition-hold-transition cycle; schedules the next frame */
        float phase(long now, long period, int idx, float hold) {
            long t = (now + idx * 1300L) % period;
            float u = t / (float) period, a = hold, b = 0.5f, cA = 0.5f + hold, cB = 1f;
            float v;
            long wake;
            if (u < a) { v = 0; wake = (long) ((a - u) * period); }
            else if (u < b) { v = HudLauncher.smooth((u - a) / (b - a)); wake = 0; }
            else if (u < cA) { v = 1; wake = (long) ((cA - u) * period); }
            else { v = 1 - HudLauncher.smooth((u - cA) / (cB - cA)); wake = 0; }
            nextWake = Math.min(nextWake, wake);
            return v;
        }

        // ---- clock + weather
        void clock(Canvas c, Tile t, HudRenderer.Data d, int fg, long now) {
            RectF r = t.r;
            float x = r.left + 14 * dp, y = r.top + 12 * dp;
            Calendar k = Calendar.getInstance();
            boolean h24 = android.text.format.DateFormat.is24HourFormat(l);
            String time = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(k.getTime());
            boolean wide = t.size == S_WIDE;
            float ts = wide ? 76 : 44;
            p.setTypeface(MetroShade.condL); p.setTextSize(ts * sd);
            Paint.FontMetrics fm = p.getFontMetrics();
            float base = y - fm.ascent * 0.78f;
            float rl = 0;                                          // no chromatic split on the clock
            if (rl > 0) {                                          // relic: a brief chromatic split when a call or alarm arrives
                float off = 3 * dp * rl;
                text(c, time, x - off, base, ts, MetroShade.light, (Math.round(0x99 * rl) << 24) | 0xF7768E, Paint.Align.LEFT);
                text(c, time, x + off, base + off * 0.3f, ts, MetroShade.light, (Math.round(0x99 * rl) << 24) | 0x7DCFFF, Paint.Align.LEFT);
                postInvalidateOnAnimation();
            }
            text(c, time, x, base, ts, MetroShade.light, fg, Paint.Align.LEFT);
            String date = new java.text.SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(k.getTime()).toLowerCase(Locale.getDefault())
                    + " \u00b7 w" + k.get(Calendar.WEEK_OF_YEAR);
            text(c, fit(date, 11, l.mono, (wide ? r.width() * 0.62f : r.width() - 28 * dp)), x, base + 20 * sd, 11, l.mono, dim(fg, 0.85f), Paint.Align.LEFT);
            bold(c, "CLOCK", x, r.bottom - 8 * dp, 10, dim(fg, 0.7f), Paint.Align.LEFT);
            if (!wide || d == null) return;
            float xr = r.right - 14 * dp;
            String temp = Float.isNaN(d.wxTemp) ? "--\u00b0" : String.format(Locale.US, "%.0f\u00b0", d.wxTemp).replace('-', '\u2212');
            text(c, temp, xr, r.top + 12 * dp + 36 * sd, 40, MetroShade.light, fg, Paint.Align.RIGHT);
            airChip(c, d, xr, r.top + 22 * dp + 36 * sd);
            String l1 = Float.isNaN(d.wxTemp) ? (d.wxCity == null ? "set a city" : "acquiring") : wmo(d.wxCode) + (d.wxRh < 0 ? "" : " " + d.wxRh + "%");
            String l2 = Float.isNaN(d.wxWind) ? (d.wxCity == null ? "" : d.wxCity.toLowerCase(Locale.getDefault())) : String.format(Locale.US, "wind %.0f m/s", d.wxWind);
            text(c, l1, xr, r.bottom - 26 * dp, 11, l.mono, dim(fg, 0.85f), Paint.Align.RIGHT);
            text(c, l2, xr, r.bottom - 10 * dp, 11, l.mono, dim(fg, 0.85f), Paint.Align.RIGHT);
        }

        // ---- aurora: Kp, verdict, 6 h sparkline with the needed-Kp line, Bz / clouds / next ISS pass
        void aurora(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            float x = r.left + 14 * dp, top = r.top + 12 * dp;
            double kp = d == null ? Double.NaN : d.kp;
            text(c, Double.isNaN(kp) ? "--" : String.format(Locale.US, "%.1f", kp), x, top + 46 * sd, 58, MetroShade.light, fg, Paint.Align.LEFT);
            String v = d == null || d.aur < 0 ? (d != null && Double.isNaN(d.obsLat) ? "SET LOCATION" : "AWAITING") : d.aur == 2 ? "GO" : d.aur == 1 ? "MAYBE" : "NO";
            bold(c, "AURORA \u00b7 " + v, x, r.bottom - 12 * dp, 11, fg, Paint.Align.LEFT);
            float gx0 = r.left + 14 * dp + 120 * dp + 12 * dp, gx1 = r.right - 14 * dp, gy0 = top, gy1 = r.bottom - 34 * dp;
            if (gx1 - gx0 < 40 * dp) return;
            if (d != null && d.kpT != null && d.kpV != null && d.kpV.length > 1) {
                long t1 = d.wallMs, t0 = t1 - 6 * 3600000L;
                path.reset(); boolean first = true;
                for (int i = 0; i < d.kpT.length && i < d.kpV.length; i++) {
                    if (d.kpT[i] < t0) continue;
                    float px = gx0 + (float) ((d.kpT[i] - t0) / (double) (t1 - t0)) * (gx1 - gx0);
                    float py = gy1 - (float) Math.max(0, Math.min(9, d.kpV[i])) / 9f * (gy1 - gy0);
                    if (first) { path.moveTo(px, py); first = false; } else path.lineTo(px, py);
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(fg); p.setStrokeJoin(Paint.Join.ROUND);
                c.drawPath(path, p);
                if (!Double.isNaN(d.kpNeed)) {
                    float ny = gy1 - (float) Math.min(9, d.kpNeed) / 9f * (gy1 - gy0);
                    p.setStrokeWidth(Math.max(1, dp)); p.setColor(dim(fg, 0.5f));
                    p.setPathEffect(new DashPathEffect(new float[]{3 * dp, 4 * dp}, 0));
                    c.drawLine(gx0, ny, gx1, ny, p);
                    p.setPathEffect(null);
                }
                p.setStyle(Paint.Style.FILL);
            }
            ArrayList<String> bits = new ArrayList<String>();
            if (d != null && !Double.isNaN(d.bz)) bits.add(String.format(Locale.US, "bz %.1f nT", d.bz).replace('-', '\u2212'));
            if (d != null && !Double.isNaN(d.cloud)) bits.add(String.format(Locale.US, "cloud %.0f%%", d.cloud));
            if (d != null && d.pass[0] != null && d.pass[0].visEnd > d.wallMs) bits.add("iss " + hm(d.pass[0].visStart));
            float bx = gx0, step = bits.isEmpty() ? 0 : (gx1 - gx0) / bits.size();
            for (int i = 0; i < bits.size(); i++) {
                Paint.Align a = bits.size() == 1 ? Paint.Align.LEFT : i == 0 ? Paint.Align.LEFT : i == bits.size() - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER;
                float xx = a == Paint.Align.LEFT ? bx : a == Paint.Align.RIGHT ? gx1 : gx0 + (gx1 - gx0) / 2;
                text(c, fit(bits.get(i), 11, l.mono, step - 4 * dp), xx, r.bottom - 12 * dp, 11, l.mono, fg, a);
            }
        }

        String hm(long ms) {
            return new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(l) ? "HH:mm" : "h:mm", Locale.getDefault()).format(new java.util.Date(ms));
        }

        // ---- calendar: next event, flipping to the one after
        void calendar(Canvas c, Tile t, HudRenderer.Data d, int fg, int bg, int idx, long now) {
            RectF r = t.r;
            int n = d == null ? 0 : d.calN;
            int face = 0;
            float scale = 1;
            if (n >= 2) {
                float v = phase(now, FLIP_MS, idx, 0.45f);       // 0..1, the flip turns over at 0.5
                scale = Math.abs((float) Math.cos(v * Math.PI));
                face = v < 0.5f ? 0 : 1;
            }
            int k = c.save();
            c.scale(1, Math.max(0.02f, scale), r.centerX(), r.centerY());
            float x = r.left + 12 * dp, w = r.width() - 24 * dp;
            if (n == 0) {
                ArrayList<String> L = wrap(d != null && d.calState != null ? d.calState.toLowerCase(Locale.getDefault()) : "no events in the next two days", 15, MetroShade.semi, w, 3);
                for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, r.top + 10 * dp + 15 * sd + i * 19 * sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
            } else {
                String title = d.calT[face] == null || d.calT[face].isEmpty() ? "(no title)" : d.calT[face];
                ArrayList<String> L = wrap(title, 15, MetroShade.semi, w, 2);
                for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, r.top + 10 * dp + 15 * sd + i * 19 * sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
                long b = d.calB[face];
                String when, rel;
                if (d.calAll[face]) { when = b <= now || sameDay(b, now) ? "today" : sameDay(b, now + 86400000L) ? "tomorrow" : dayName(b); rel = "all day"; }
                else {
                    when = (sameDay(b, now) ? "today " : sameDay(b, now + 86400000L) ? "tomorrow " : dayName(b) + " ") + hm(b);
                    long m = (b - now) / 60000;
                    rel = b <= now ? "now" : m < 60 ? "in " + m + " min" : m < 24 * 60 ? "in " + (m / 60) + " h " + (m % 60) + " min" : "";
                }
                float my = r.centerY() + 6 * sd;
                text(c, fit(when, 11, l.mono, w), x, my, 11, l.mono, fg, Paint.Align.LEFT);
                if (rel.length() > 0) text(c, rel, x, my + 15 * sd, 11, l.mono, fg, Paint.Align.LEFT);
            }
            bold(c, face == 1 ? "CALENDAR \u00b7 NEXT" : "CALENDAR", x, r.bottom - 10 * dp, 10, fg, Paint.Align.LEFT);
            if (face == 0) bold(c, String.valueOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH)), r.right - 12 * dp, r.bottom - 10 * dp, 10, fg, Paint.Align.RIGHT);
            c.restoreToCount(k);
        }

        boolean sameDay(long a, long b) {
            Calendar x = Calendar.getInstance(), y = Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
            return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
        }

        String dayName(long ms) { return new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(new java.util.Date(ms)).toLowerCase(Locale.getDefault()); }

        // ---- music: play state, title, artist, progress
        final Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final android.graphics.Rect asrc = new android.graphics.Rect();

        /** photos: the newest pictures in the gallery, one at a time, cross-fading to the next every 9 s */
        void photo(Canvas c, Tile t, int fg) {
            RectF r = t.r;
            if (!photos.allowed()) {
                text(c, "photos", r.left + 10 * dp, r.top + 10 * dp + 22 * sd, 26, MetroShade.light, fg, Paint.Align.LEFT);
                text(c, fit("tap to allow", 10, l.mono, r.width() - 20 * dp), r.left + 10 * dp, r.bottom - 10 * dp, 10, l.mono, dim(fg, 0.7f), Paint.Align.LEFT);
                return;
            }
            long wait = photos.tick(Math.round(Math.max(r.width(), r.height())));
            nextWake = Math.min(nextWake, wait);
            float f = photos.fade();
            if (photos.cur != null) cover(c, photos.cur, r, 255);
            if (photos.nxt != null && f > 0) cover(c, photos.nxt, r, Math.round(255 * f));
            if (photos.cur == null && photos.nxt == null)
                text(c, photos.none ? "no photos" : "\u2026", r.left + 10 * dp, r.top + 10 * dp + 22 * sd, 22, MetroShade.light, fg, Paint.Align.LEFT);
            ap.setShader(new android.graphics.LinearGradient(0, r.bottom - 34 * dp, 0, r.bottom, 0x00000000, 0x99000000, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(r.left, r.bottom - 34 * dp, r.right, r.bottom, ap);
            ap.setShader(null);
            bold(c, "PHOTOS", r.left + 8 * dp, r.bottom - 8 * dp, 10, 0xFFFFFFFF, Paint.Align.LEFT);
        }

        /** centre-crop a bitmap into r at the given alpha */
        void cover(Canvas c, android.graphics.Bitmap b, RectF r, int alpha) {
            if (b.isRecycled()) return;
            float s = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
            float sw = r.width() / s, sh = r.height() / s;
            asrc.set(Math.round((b.getWidth() - sw) / 2), Math.round((b.getHeight() - sh) / 2), Math.round((b.getWidth() + sw) / 2), Math.round((b.getHeight() + sh) / 2));
            ap.setAlpha(alpha);
            c.drawBitmap(b, asrc, r, ap);
            ap.setAlpha(255);
        }

        /** music: album art (TN-HUD Link 3+) filling the tile under a dark fade, play state, title, artist, progress */
        void music(Canvas c, Tile t, int fg, long now) {
            RectF r = t.r;
            float x = r.left + 12 * dp, w = r.width() - 24 * dp;
            boolean on = Link.mediaActive();
            android.graphics.Bitmap art = on ? Link.mArt : null;
            if (art != null && !art.isRecycled()) {
                float s = Math.max(r.width() / art.getWidth(), r.height() / art.getHeight());   // centre crop
                float sw = r.width() / s, sh = r.height() / s;
                asrc.set(Math.round((art.getWidth() - sw) / 2), Math.round((art.getHeight() - sh) / 2), Math.round((art.getWidth() + sw) / 2), Math.round((art.getHeight() + sh) / 2));
                c.drawBitmap(art, asrc, r, ap);
                ap.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.bottom, new int[]{0x33000000, 0x22000000, 0xCC000000}, new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(r, ap);
                ap.setShader(null);
                fg = 0xFFFFFFFF;
            } else {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(dim(fg, 0.25f));
                int k = c.save();
                c.rotate(45, r.right, r.top);
                c.drawRect(r.right - 55 * dp, r.top - 55 * dp, r.right + 55 * dp, r.top + 55 * dp, p);
                c.restoreToCount(k);
                p.setStyle(Paint.Style.FILL);
            }
            bold(c, on && Link.mState == 3 ? "\u275A\u275A" : "\u25B6", x, r.top + 10 * dp + 20 * sd, 22, fg, Paint.Align.LEFT);
            String title = on ? Link.mTitle : "nothing playing";
            String artist = on ? (Link.mArtist != null ? Link.mArtist : Link.mApp != null ? Link.mApp : "") : "tap to open music";
            float by = r.bottom - 14 * dp;
            text(c, fit(artist, 12, MetroShade.light, w), x, by - 6 * dp, 12, MetroShade.light, fg, Paint.Align.LEFT);
            text(c, fit(title, 15, MetroShade.semi, w), x, by - 6 * dp - 16 * sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
            float frac = 0;
            if (on && Link.mDur > 0) {
                long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
                frac = Math.max(0, Math.min(1, pos / (float) Link.mDur));
                if (Link.mState == 3) nextWake = Math.min(nextWake, 5000);
            }
            p.setColor(dim(0xFF7F7F7F, 0.35f)); c.drawRect(x, r.bottom - 10 * dp, x + w, r.bottom - 8 * dp, p);
            p.setColor(fg); c.drawRect(x, r.bottom - 10 * dp, x + w * frac, r.bottom - 8 * dp, p);
        }

        // ---- system: battery, free memory
        void sys(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            float x = r.left + 8 * dp;
            String a = d == null ? "bat --" : "bat " + d.battery + "%" + (d.charging ? "+" : "");
            String b = d == null || d.ramAvail < 0 ? "mem --" : String.format(Locale.US, "mem %.1fG", d.ramAvail / 1073741824.0);
            text(c, a, x, r.top + 8 * dp + 10 * sd, 10, l.mono, fg, Paint.Align.LEFT);
            text(c, b, x, r.top + 8 * dp + 23 * sd, 10, l.mono, fg, Paint.Align.LEFT);
            bold(c, "SYS", x, r.bottom - 8 * dp, 10, fg, Paint.Align.LEFT);
        }

        // ================================================================== sky and sys pivots: the HUD as tiles
        /** one value tile: label (mono caps, bottom left), big value (light, top left), up to three small lines */
        void cyberTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            if (t.kind == K_HACK) stat(c, t, fg, String.valueOf(Cyber.HACKS.length), "ACTIONS", "torch, ringer, radios");
            else if (t.kind == K_DOC) stat(c, t, fg, "OK", "DIAGNOSTICS", "device");
            else {
                float x = Cyber.xp(l);
                stat(c, t, fg, "" + Cyber.level(x), "REPLAY", "last 24 h");
            }
        }

        /** the notification feed: one gig card per notification, newest first; feedRows maps taps to them */
        final ArrayList<float[]> feedRows = new ArrayList<float[]>();
        void feedTile(Canvas c, Tile t, int fg) {
            RectF r = t.r;
            float x = r.left + 12 * dp, w = r.width() - 24 * dp, y = r.top + 12 * dp, rowH = 50 * dp;
            feedRows.clear();
            int n = Link.nKey.length;
            if (n == 0) { stat(c, t, fg, "0", "FEED", Link.live() ? "nothing new" : "needs TN-HUD Link"); return; }
            bold(c, "FEED \u00b7 " + n + (n == 1 ? " CARD" : " CARDS"), x, y + 10 * dp, 10, Metro.ACCENT, Paint.Align.LEFT);
            y += 18 * dp;
            for (int i = 0; i < n && y + rowH <= r.bottom - 4 * dp; i++) {
                String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
                int col = MetroIcons.colour(l, pkg);
                p.setStyle(Paint.Style.FILL); p.setColor(col); c.drawRect(x, y + 4 * dp, x + 3 * dp, y + rowH - 6 * dp, p);
                String app = i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : pkg;
                long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                bold(c, fit(app.toUpperCase(Locale.getDefault()) + (at > 0 ? " \u00b7 " + hm(at) : ""), 9, l.mono, w - 12 * dp), x + 10 * dp, y + 14 * dp, 9, Metro.SUB, Paint.Align.LEFT);
                String title = i < Link.nTitle.length ? Link.nTitle[i] : "", body = i < Link.nText.length ? Link.nText[i] : "";
                text(c, fit(title.isEmpty() ? body : title, 14, MetroShade.semi, w - 12 * dp), x + 10 * dp, y + 31 * dp, 14, MetroShade.semi, fg, Paint.Align.LEFT);
                if (!title.isEmpty() && !body.isEmpty()) text(c, fit(body, 12, MetroShade.light, w - 12 * dp), x + 10 * dp, y + 45 * dp, 12, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
                feedRows.add(new float[]{y, y + rowH, i});
                y += rowH;
            }
        }

        /** a Termux command's last output, mono; refreshed on tap and every 15 minutes while on screen */
        void shellTile(Canvas c, Tile t, int fg) {
            final String cmd = shellCmd(t);
            TermuxKit.refresh(l, cmd, 15 * 60000L, redrawSoon);
            RectF r = t.r;
            float x = r.left + 10 * dp, w = r.width() - 20 * dp, y = r.top + 8 * dp + 10 * sd;
            String name = cmd;
            for (String[] sn : TermuxKit.SNIPPETS) if (sn[2].equals(cmd)) name = sn[0];
            bold(c, fit("$ " + name, 10, l.mono, w), x, y, 10, Metro.ACCENT, Paint.Align.LEFT);
            String o = TermuxKit.out.get(cmd);
            if (o == null) o = !Termux.installed(l) ? "termux isn't installed" : !Termux.allowed(l) ? "tap: allow Termux commands" : "running\u2026";
            float size = t.size == S_SMALL ? 9 : 11;
            for (String line : o.split("\n")) {
                y += (size + 3) * sd;
                if (y > r.bottom - 6 * dp) break;
                text(c, fit(line, size, l.mono, w), x, y, size, l.mono, fg, Paint.Align.LEFT);
            }
            Long at = TermuxKit.at.get(cmd);
            if (at != null && t.size != S_SMALL) text(c, hm(at), r.right - 10 * dp, r.top + 8 * dp + 10 * sd, 9, l.mono, Metro.SUB, Paint.Align.RIGHT);
        }
        final Runnable redrawSoon = new Runnable() { public void run() { post(new Runnable() { public void run() { invalidate(); } }); } };

        // ---- scanner overlay: dim the tile, bracket it, and print what's known about it
        java.util.HashMap<String, long[]> usage;                    // pkg -> {ms in front today, last used}
        long usageAt;
        void scan(Canvas c, Tile t, HudRenderer.Data d) {
            RectF r = t.r;
            p.setStyle(Paint.Style.FILL); p.setColor(0xB3000000); c.drawRect(r, p);
            float s = Math.min(14 * dp, r.width() / 4);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(Metro.ACCENT);
            float[][] q = {{r.left, r.top, 1, 1}, {r.right, r.top, -1, 1}, {r.left, r.bottom, 1, -1}, {r.right, r.bottom, -1, -1}};
            for (float[] k : q) { c.drawLine(k[0], k[1], k[0] + k[2] * s, k[1], p); c.drawLine(k[0], k[1], k[0], k[1] + k[3] * s, p); }
            p.setStyle(Paint.Style.FILL);
            ArrayList<String> L = new ArrayList<String>();
            HudLauncher.App a = t.kind == K_APP ? app(t.key) : null;
            if (a != null) {
                String pkg = a.cn.getPackageName();
                L.add(a.label.toUpperCase(Locale.getDefault()));
                long[] u = usageOf(pkg);
                L.add(u == null ? "USE  --" : "USE  " + (u[0] / 3600000) + "H " + (u[0] / 60000 % 60) + "M TODAY");
                if (u != null && u[1] > 0) L.add("LAST " + hm(u[1]));
                int n = 0; for (String pk : Link.nPkg) if (pkg.equals(pk)) n++;
                L.add("NOTIF " + n);
                L.add(pkg.length() > 22 ? pkg.substring(0, 22) : pkg);
            } else {
                L.add(kindName(t.kind).toUpperCase(Locale.getDefault()));
                L.add("CLASS " + (t.kind >= K_BATT && t.kind < K_HACK ? "SYS" : t.kind >= K_WIND && t.kind < K_BATT ? "SKY" : t.kind >= K_HACK ? "NET" : "CORE"));
                L.add("SIZE  " + t.w() + "\u00d7" + t.h());
                if (d != null) L.add("SYNC  " + (d.swUpd > 0 ? hm(d.swUpd) : "--"));
            }
            float y = r.top + 8 * dp;
            for (int i = 0; i < L.size(); i++) {
                y += 11 * sd;
                if (y > r.bottom - 4 * dp) break;
                text(c, fit(L.get(i), 9, l.mono, r.width() - 16 * dp), r.left + 8 * dp, y, 9, l.mono, i == 0 ? Metro.ACCENT : Metro.TEXT, Paint.Align.LEFT);
            }
        }

        long[] usageOf(String pkg) {
            long now = System.currentTimeMillis();
            if (usage == null || now - usageAt > 60000) {
                usageAt = now; usage = new java.util.HashMap<String, long[]>();
                try {
                    android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) l.getSystemService("usagestats");
                    Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
                    for (android.app.usage.UsageStats u : um.queryAndAggregateUsageStats(k.getTimeInMillis(), now).values())
                        usage.put(u.getPackageName(), new long[]{u.getTotalTimeInForeground(), u.getLastTimeUsed()});
                } catch (Throwable ignored) { }
            }
            return usage.get(pkg);
        }

        // ---- threat level: 0-5 from what's wrong with the phone right now
        void threatTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            ArrayList<String> why = new ArrayList<String>();
            if (d != null) {
                if (d.battery <= 20 && !d.charging) why.add("LOW CELL " + d.battery + "%");
                if (!Float.isNaN(d.tempC) && d.tempC >= 40) why.add(String.format(Locale.US, "HEAT %.0f\u00b0", d.tempC));
                if (d.total > 0 && d.free < d.total * 0.1) why.add("STORAGE " + Math.round(100.0 * d.free / d.total) + "% FREE");
                if ("OFFLINE".equals(d.net)) why.add("NO NET");
            }
            int unread = Link.nKey.length;
            if (unread >= 10) why.add(unread + " UNREAD");
            int lvl = why.size();
            int col = lvl >= 3 ? 0xFFF7768E : lvl == 2 ? 0xFFE0AF68 : fg;
            RectF r = t.r;
            stat(c, t, col, lvl + "/5", "THREAT", lvl == 0 ? "all clear" : why.get(0), why.size() > 1 ? why.get(1) : "");
            float bw = (r.width() - 24 * dp) / 5f;
            for (int i = 0; i < 5; i++) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(i < lvl ? (lvl >= 3 ? 0xFFF7768E : Metro.ACCENT) : 0x33FFFFFF);
                c.drawRect(r.left + 12 * dp + i * bw, r.top + 8 * dp, r.left + 12 * dp + (i + 1) * bw - 3 * dp, r.top + 11 * dp, p);
            }
        }

        // ---- gig board: your to-dos (pref msGigs) and the next calendar events, as fixer contracts
        final ArrayList<float[]> gigRows = new ArrayList<float[]>();   // {top, bottom, index (-1, -2 = calendar)}
        void gigsTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            float x = r.left + 12 * dp, w = r.width() - 24 * dp, y = r.top + 10 * dp, rowH = 38 * dp;
            gigRows.clear();
            ArrayList<String[]> G = gigs();
            int open = 0; for (String[] g : G) if (!"1".equals(g[0])) open++;
            bold(c, "TASKS \u00b7 " + open + " OPEN", x, y + 10 * dp, 10, Metro.ACCENT, Paint.Align.LEFT);
            y += 16 * dp;
            for (int i = 0; i < G.size() && y + rowH <= r.bottom - 2 * dp; i++) {
                String[] g = G.get(i);
                boolean done = "1".equals(g[0]);
                long dl = 0; try { dl = Long.parseLong(g[1]); } catch (Exception ignored) { }
                String head = done ? "DONE \u00b7 +25 XP" : dl > 0 ? "DEADLINE " + hm(dl) + (dl < System.currentTimeMillis() ? " \u00b7 OVERDUE" : "") : "OPEN";
                bold(c, fit(head, 9, l.mono, w), x, y + 12 * dp, 9, done ? Metro.SUB : dl > 0 && dl < System.currentTimeMillis() ? 0xFFF7768E : Metro.SUB, Paint.Align.LEFT);
                text(c, fit(g[2], 14, MetroShade.regular, w), x, y + 29 * dp, 14, MetroShade.regular, done ? Metro.DIM : fg, Paint.Align.LEFT);
                if (done) { p.setColor(Metro.DIM); c.drawRect(x, y + 24 * dp, x + Math.min(w, p.measureText(g[2]) + 0), y + 25 * dp, p); }
                gigRows.add(new float[]{y, y + rowH, i});
                y += rowH;
            }
            if (d != null) for (int k = 0; k < Math.min(2, d.calN) && y + rowH <= r.bottom - 2 * dp; k++) {
                bold(c, fit("CALENDAR \u00b7 " + (d.calAll[k] ? "ALL DAY" : hm(d.calB[k])), 9, l.mono, w), x, y + 12 * dp, 9, Metro.SUB, Paint.Align.LEFT);
                text(c, fit(d.calT[k] == null ? "" : d.calT[k], 14, MetroShade.regular, w), x, y + 29 * dp, 14, MetroShade.regular, fg, Paint.Align.LEFT);
                gigRows.add(new float[]{y, y + rowH, -1 - k});
                y += rowH;
            }
            if (G.isEmpty() && (d == null || d.calN == 0)) text(c, "hold to add a task", x, y + 20 * dp, 13, MetroShade.light, Metro.SUB, Paint.Align.LEFT);
        }

        // ---- fast travel: a saved place, its distance, tap to navigate
        void placeTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            String[] pl = place(t);
            String dist = "";
            try {
                String[] ll = pl[1].split(",");
                if (ll.length == 2 && d != null && !Double.isNaN(d.obsLat)) {
                    double la = Double.parseDouble(ll[0].trim()), lo = Double.parseDouble(ll[1].trim());
                    float[] res = new float[1];
                    android.location.Location.distanceBetween(d.obsLat, d.obsLon, la, lo, res);
                    dist = res[0] >= 1000 ? String.format(Locale.US, "%.1f KM", res[0] / 1000) : Math.round(res[0]) + " M";
                }
            } catch (Exception ignored) { }
            stat(c, t, fg, dist.isEmpty() ? "\u2192" : dist, "FAST TRAVEL", pl[0], pl[1].length() > 28 ? pl[1].substring(0, 28) : pl[1]);
        }

        /** 0..1 during the 1.4 s after a call or alarm notification arrived; fires the relic haptic once */
        long relicWhen; String relicKey;
        float relic(long now) {
            String[] P = {"com.samsung.android.incallui", "com.android.server.telecom", "com.samsung.android.dialer", "com.google.android.dialer",
                    "com.android.dialer", "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock"};
            for (int i = 0; i < Link.nPkg.length; i++) {
                for (String pk : P) if (pk.equals(Link.nPkg[i])) {
                    long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                    String key = i < Link.nKey.length ? Link.nKey[i] : "";
                    if (at > 0 && System.currentTimeMillis() - at < 10000 && !key.equals(relicKey)) {
                        relicKey = key; relicWhen = android.os.SystemClock.uptimeMillis(); MetroFx.pattern(l, MetroFx.RELIC);
                    }
                }
            }
            long e = android.os.SystemClock.uptimeMillis() - relicWhen;
            return relicWhen == 0 || e > 1400 ? 0 : (float) (1 - e / 1400.0) * (((e / 70) % 3 == 0) ? 0.4f : 1f);
        }

        void stat(Canvas c, Tile t, int fg, String big, String label, String... lines) {
            RectF r = t.r;
            float x = r.left + (t.size == S_SMALL ? 8 : 12) * dp, w = r.width() - (t.size == S_SMALL ? 16 : 24) * dp;
            float bs = t.size == S_SMALL ? 30 : 54;
            float z = fitSize(big, MetroShade.light, bs, 16, w);
            text(c, big, x, r.top + (t.size == S_SMALL ? 8 : 10) * dp + z * 0.84f * sd, z, MetroShade.light, fg, Paint.Align.LEFT);
            float y = r.bottom - (t.size == S_SMALL ? 8 : 10) * dp;
            bold(c, fit(label, 10, l.mono, w), x, y, 10, fg, Paint.Align.LEFT);
            // fit the lines: as many as the room under the big text holds, the first ones first (they matter most);
            // a line that doesn't fit at 11 tries 10 and 9.5 before it is cut, and a crowded tile steps the size down
            java.util.ArrayList<String> want = new java.util.ArrayList<String>();
            for (String s0 : lines) if (s0 != null && s0.length() > 0) want.add(s0);
            float topY = r.top + (t.size == S_SMALL ? 8 : 10) * dp + z * 0.84f * sd + 4 * dp;
            float sz = 11, step = 14;
            int room = (int) ((y - topY) / (step * sd)) ;
            if (want.size() > room) { sz = 9.5f; step = 12; room = (int) ((y - topY) / (step * sd)); }
            int keep = Math.max(0, Math.min(want.size(), t.size == S_SMALL ? 1 : room));
            for (int i = keep - 1; i >= 0; i--) {
                y -= step * sd;
                float s1 = sz;
                Paint mp = new Paint(); mp.setTypeface(l.mono);
                while (s1 > 9) { mp.setTextSize(s1 * sd); if (mp.measureText(want.get(i)) <= w) break; s1 -= 0.5f; }
                text(c, fit(want.get(i), s1, l.mono, w), x, y, s1, l.mono, fg, Paint.Align.LEFT);
            }
        }

        String hmOr(long ms) { return ms > 0 ? hm(ms) : "--"; }

        String dur(long ms) {
            long m = Math.max(0, ms) / 60000;
            return m >= 1440 ? (m / 1440) + "d " + (m / 60) % 24 + "h" : m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + " min";
        }

        /** the darkness window (astronomical, else nautical) tonight: {big, label, line} */
        String[] dark(HudRenderer.Data d) {
            long now = d.wallMs;
            String[] kinds = {"ASTRO DARK", "NAUTICAL DARK", "NAUT TWILIGHT"};
            for (long[] tw : new long[][]{d.tw0, d.tw1}) {
                if (tw == null) continue;
                for (int k = 0; k < 3; k++) {
                    long a = tw[3 - k], b = tw[4 + k];
                    if (a <= 0 || b <= 0 || now >= b) continue;
                    if (now >= a) return new String[]{"now", kinds[k], "until " + hm(b) + " \u00B7 " + dur(b - now) + " left"};
                    return new String[]{hm(a), kinds[k], "until " + hm(b) + " \u00B7 in " + dur(a - now)};
                }
            }
            return new String[]{"--", "DARKNESS", Double.isNaN(d.obsLat) ? "set a location" : "white night"};
        }

        void pass(Canvas c, Tile t, HudRenderer.Data d, int k, int fg) {
            Sat.Pass ps = d == null ? null : d.pass[k];
            String name = HudRenderer.PNAMES[k];
            if (ps == null || ps.visEnd < d.wallMs) {
                stat(c, t, fg, "--", name, d != null && d.satState != null ? d.satState.toLowerCase(Locale.getDefault()) : "none \u00B7 36 h");
                return;
            }
            boolean now = d.wallMs >= ps.visStart;
            String dir = Sat.compass(ps.azVisStart) + " \u2192 " + Sat.compass(ps.azVisEnd);
            String line = String.format(Locale.US, "max %.0f\u00B0 \u00B7 %s", ps.maxEl, dir);
            String l2 = now ? "visible now" : "in " + dur(ps.visStart - d.wallMs) + " \u00B7 " + Math.max(1, Math.round((ps.visEnd - ps.visStart) / 60000.0)) + " min";
            if (k == 2) name = "STARLINK \u00B7 " + ps.count + " SATS";
            stat(c, t, fg, now ? "now" : hm(ps.visStart), name, line, l2);
        }

        void skyTile(Canvas c, Tile t, HudRenderer.Data d, int fg, long now) {
            if (d == null) { stat(c, t, fg, "--", "WAITING FOR THE HUD"); return; }
            switch (t.kind) {
                case K_WIND: stat(c, t, fg, Double.isNaN(d.swSpeed) ? "--" : String.format(Locale.US, "%.0f", d.swSpeed), "SOLAR WIND", "km/s"); break;
                case K_BZ: stat(c, t, fg, Double.isNaN(d.bz) ? "--" : String.format(Locale.US, "%.1f", d.bz).replace('-', '\u2212'), "BZ",
                        Double.isNaN(d.bz) ? "" : "nT \u00B7 " + (d.bz < 0 ? "south" : "north")); break;
                case K_CLOUD: {
                    String clear = "";
                    if (d.cloudT != null && d.cloudV != null)
                        for (int i = 0; i < d.cloudT.length && i < d.cloudV.length; i++)
                            if (d.cloudT[i] > d.wallMs && d.cloudV[i] < 30) { clear = "clear " + hm(d.cloudT[i]); break; }
                    stat(c, t, fg, Double.isNaN(d.cloud) ? "--" : String.format(Locale.US, "%.0f%%", d.cloud), "CLOUD", clear);
                    break;
                }
                case K_XRAY: {
                    String cls = "--";
                    if (!Double.isNaN(d.xrFlux) && d.xrFlux > 0) {
                        double f = d.xrFlux; String[] L = {"A", "B", "C", "M", "X"}; double base = 1e-8; int i = 0;
                        while (i < 4 && f >= base * 10) { base *= 10; i++; }
                        cls = L[i] + String.format(Locale.US, "%.1f", f / base);
                    }
                    stat(c, t, fg, cls, "X-RAY", (d.scR < 0 ? "" : "R" + d.scR + " S" + Math.max(0, d.scS) + " G" + Math.max(0, d.scG)));
                    break;
                }
                case K_DARK: { String[] s = dark(d); stat(c, t, fg, s[0], s[1], s[2]); break; }
                case K_MOON: {
                    String[] nm = {"NEW MOON", "FIRST QUARTER", "FULL MOON", "LAST QUARTER"};
                    if (d.phK < 0 || d.phT <= 0) { stat(c, t, fg, "--", "MOON"); break; }
                    stat(c, t, fg, dur(d.phT - d.wallMs), nm[d.phK], new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(new java.util.Date(d.phT)).toLowerCase(Locale.getDefault()));
                    break;
                }
                case K_METEOR: {
                    if (d.met == null) { stat(c, t, fg, "--", "METEORS", "no major shower"); break; }
                    int i = (int) d.met[0];
                    double dp0 = d.met[3];
                    String pk = Math.abs(dp0) < 0.5 ? "peak now" : dp0 > 0 ? "peak in " + Math.round(dp0) + " d" : "peak +" + Math.round(-dp0) + " d";
                    stat(c, t, fg, String.valueOf(Astro.SHOWER_ZHR(i)), Astro.SHOWER_NAME(i).toUpperCase(Locale.getDefault()), "zhr \u00B7 " + pk);
                    break;
                }
                case K_ISS: pass(c, t, d, 0, fg); break;
                case K_CSS: pass(c, t, d, 1, fg); break;
                case K_TRAIN: pass(c, t, d, 2, fg); break;
                case K_WX: {
                    String big = Float.isNaN(d.wxTemp) ? "--\u00B0" : String.format(Locale.US, "%.0f\u00B0", d.wxTemp).replace('-', '\u2212');
                    String l1 = Float.isNaN(d.wxTemp) ? "" : wmo(d.wxCode) + (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, " \u00B7 high %.0f\u00B0 low %.0f\u00B0", d.wxHi, d.wxLo));
                    String l2 = (Float.isNaN(d.wxWind) ? "" : String.format(Locale.US, "wind %.0f m/s", d.wxWind)) + (d.wxRh < 0 ? "" : " \u00B7 humidity " + d.wxRh + "%");
                    stat(c, t, fg, big, d.wxCity != null ? "WEATHER \u00B7 " + d.wxCity.toUpperCase(Locale.getDefault()) : "WEATHER", l1, l2);
                    hourly(c, t, d, fg);
                    break;
                }
                default: break;
            }
        }

        /** wide weather tile: the next 12 hours as bars (temperature) on the right half, rain chance as a dim fill */
        void hourly(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            if (d.hrT == null || d.hrTemp == null || t.size != S_WIDE) return;
            RectF r = t.r;
            float x0 = r.centerX() + 10 * dp, x1 = r.right - 12 * dp, y0 = r.top + 16 * dp, y1 = r.bottom - 34 * dp;
            int start = 0;
            while (start < d.hrT.length && d.hrT[start] < d.wallMs - 3600000L) start++;
            int n = Math.min(12, d.hrT.length - start);
            if (n < 2) return;
            float lo = 99, hi = -99;
            for (int i = 0; i < n; i++) { float v = d.hrTemp[start + i]; if (!Float.isNaN(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); } }
            if (hi < lo) return;
            float bw = (x1 - x0) / n;
            for (int i = 0; i < n; i++) {
                float v = d.hrTemp[start + i];
                if (Float.isNaN(v)) continue;
                float f = hi - lo < 0.5f ? 0.5f : (v - lo) / (hi - lo);
                float top = y1 - (0.2f + 0.8f * f) * (y1 - y0);
                if (d.hrPop != null && start + i < d.hrPop.length && d.hrPop[start + i] > 0) {
                    p.setColor(dim(fg, 0.25f));
                    c.drawRect(x0 + i * bw + 1, y1 - d.hrPop[start + i] / 100f * (y1 - y0), x0 + (i + 1) * bw - 2, y1, p);
                }
                p.setColor(fg);
                c.drawRect(x0 + i * bw + bw * 0.3f, top, x0 + i * bw + bw * 0.7f, top + 3 * dp, p);
            }
            text(c, String.format(Locale.US, "%.0f\u00B0\u2013%.0f\u00B0 \u00B7 12 h", lo, hi), x1, r.bottom - 10 * dp, 10, l.mono, fg, Paint.Align.RIGHT);
        }

        /** sparkline of a ring buffer (newest at head - 1) across the tile's right half */
        void spark(Canvas c, RectF r, float[] a, int len, int head, int fg) {
            if (len < 2) return;
            float x0 = r.centerX(), x1 = r.right - 12 * dp, y0 = r.top + 14 * dp, y1 = r.bottom - 30 * dp, mx = 1;
            for (int i = 0; i < len; i++) mx = Math.max(mx, a[(head - len + i + a.length) % a.length]);
            path.reset();
            for (int i = 0; i < len; i++) {
                float v = a[(head - len + i + a.length) % a.length];
                float px = x0 + (x1 - x0) * i / (len - 1), py = y1 - v / mx * (y1 - y0);
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(fg); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
        }

        String bytes(double b) { return b >= 1e9 ? String.format(Locale.US, "%.1f G", b / 1073741824.0) : b >= 1e6 ? String.format(Locale.US, "%.0f M", b / 1048576.0) : String.format(Locale.US, "%.0f K", b / 1024.0); }
        String rate(float bps) { return bps >= 1e6f ? String.format(Locale.US, "%.1f MB/s", bps / 1e6f) : String.format(Locale.US, "%.0f kB/s", bps / 1e3f); }

        void sysTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            if (d == null) { stat(c, t, fg, "--", "WAITING FOR THE HUD"); return; }
            switch (t.kind) {
                case K_BATT: {
                    String l1 = d.charging ? "charging" + (d.plug != null ? " \u00B7 " + d.plug.toLowerCase(Locale.ROOT) : "") : "on battery";
                    String l2 = d.fullInMs > 0 ? "full in " + dur(d.fullInMs) : d.health != null ? "health " + d.health.toLowerCase(Locale.ROOT) : "";
                    String l3 = d.voltMv > 0 ? String.format(Locale.US, "%.2f V", d.voltMv / 1000f) : "";
                    stat(c, t, fg, d.battery + "%", "BATTERY", l1, l2, l3);
                    break;
                }
                case K_POWER: stat(c, t, fg, Float.isNaN(d.pwrW) ? "--" : String.format(Locale.US, "%.1f W", d.pwrW), "POWER", d.pwrIn ? "in" : "out"); break;
                case K_TEMP: stat(c, t, fg, Float.isNaN(d.tempC) ? "--" : String.format(Locale.US, "%.0f\u00B0", d.tempC), "BATT TEMP", d.tempC >= 40 ? "hot" : ""); break;
                case K_RAM: stat(c, t, fg, d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) : "--", "MEMORY", d.ramAvail >= 0 ? bytes(d.ramAvail) + " free" : ""); break;
                case K_DISK: stat(c, t, fg, bytes(d.free), "STORAGE FREE", "of " + bytes(d.total)); break;
                case K_NET: {
                    String big = d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT);
                    String l1 = (d.carrier != null ? d.carrier : "") + (d.wifiRssi != Integer.MIN_VALUE ? (d.carrier != null ? " \u00B7 " : "") + d.wifiRssi + " dBm" : "") + (d.vpn ? " \u00B7 vpn" : "");
                    String l2 = "\u2193 " + rate(d.rxBps) + "  \u2191 " + rate(d.txBps);
                    stat(c, t, fg, big, "NETWORK", l1, l2);
                    spark(c, t.r, d.hRx, d.hLen, d.hHead, fg);
                    break;
                }
                case K_BT: {
                    if (d.btN <= 0) { String bs = d.btState != null ? d.btState.toLowerCase(Locale.ROOT) : "";
                    stat(c, t, fg, bs.contains("off") ? "off" : "0", "BLUETOOTH", bs.contains("off") ? "" : "nothing linked"); break; }
                    String[] ls = new String[Math.min(3, d.btN)];
                    for (int i = 0; i < ls.length; i++) ls[i] = (d.btName[i] == null ? "?" : d.btName[i].toLowerCase(Locale.getDefault())) + (d.btLvl[i] >= 0 ? " " + d.btLvl[i] + "%" : "");
                    stat(c, t, fg, String.valueOf(d.btN), "BLUETOOTH", ls);
                    break;
                }
                case K_UP: stat(c, t, fg, d.uptimeMs > 0 ? dur(d.uptimeMs) : "--", "UPTIME", d.unlocks > 0 ? d.unlocks + " unlocks" : ""); break;
                case K_THERM: {
                    String[] nm = {"none", "light", "moderate", "severe", "critical", "emergency", "shutdown"};
                    stat(c, t, fg, d.thermal < 0 ? "--" : nm[Math.min(6, d.thermal)], "THERMAL", d.saver ? "saver on" : "");
                    break;
                }
                case K_STEPS: stat(c, t, fg, d.steps < 0 ? "--" : String.format(Locale.US, "%,d", d.steps).replace(',', ' '), "STEPS", "today"); break;
                case K_OS: {                                       // "ANDROID 17 \u00B7 ONE UI 9.0" -> 17 / one ui 9.0
                    String os = d.os == null ? "" : d.os.toLowerCase(Locale.ROOT);
                    String[] parts = os.split(" \u00B7 ");
                    String ver = parts.length > 0 ? parts[0].replace("android", "").trim() : "--";
                    stat(c, t, fg, ver.length() == 0 ? "--" : ver, "ANDROID", parts.length > 1 ? parts[1] : "");
                    break;
                }
                default: break;
            }
        }

        /** largest size (sp, from max down to min) at which s fits maxW on one line */
        float fitSize(String s, Typeface tf, float max, float min, float maxW) {
            p.setTypeface(tf);
            for (float z = max; z > min; z -= 1) { p.setTextSize(z * sd); if (p.measureText(s) <= maxW) return z; }
            return min;
        }

        // ---- minimap: heading-up radar of the places around you (OpenStreetMap), a view cone when the compass is live
        void mapTile(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            boolean wide = t.size == S_WIDE;
            float side = wide ? r.height() : Math.min(r.width(), r.height());
            float cx = wide ? r.left + side / 2 : r.centerX(), cy = r.centerY();
            float R = side / 2 - (t.size == S_SMALL ? 8 : 14) * dp;
            double range = t.size == S_SMALL ? 300 : 500;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp));
            p.setColor(dim(fg, 0.22f)); c.drawCircle(cx, cy, R, p);
            p.setColor(dim(fg, 0.12f)); c.drawCircle(cx, cy, R * 0.5f, p);
            c.drawLine(cx - R, cy, cx + R, cy, p); c.drawLine(cx, cy - R, cx, cy + R, p);
            p.setStyle(Paint.Style.FILL);
            String label = "MINIMAP \u00b7 " + Math.round(range) + " M \u00b7 \u00a9 OSM";   // OpenStreetMap attribution (ODbL)
            if (d == null || Double.isNaN(d.obsLat)) {
                text(c, "NO FIX", cx, cy + 4 * sd, 12, MetroShade.condS, dim(fg, 0.7f), Paint.Align.CENTER);
                if (t.size != S_SMALL) bold(c, label, r.left + 12 * dp, r.bottom - 8 * dp, 10, dim(fg, 0.7f), Paint.Align.LEFT);
                return;
            }
            pois(d);
            boolean live = !Float.isNaN(mapHead);
            double h = Math.toRadians(live ? mapHead : 0);
            double kx = Math.cos(Math.toRadians(d.obsLat)) * 111320, ky = 110540, ch = Math.cos(h), shh = Math.sin(h);
            float sc = (float) (R / range);
            if (live) {                                            // view cone, straight up (heading up)
                path.reset(); path.moveTo(cx, cy);
                path.arcTo(new RectF(cx - R * 0.95f, cy - R * 0.95f, cx + R * 0.95f, cy + R * 0.95f), -120, 60);
                path.close();
                p.setShader(new android.graphics.RadialGradient(cx, cy, R, Metro.accent(0x70), Metro.accent(0), android.graphics.Shader.TileMode.CLAMP));
                c.drawPath(path, p);
                p.setShader(null);
            }
            float nx = cx - (float) shh * R, ny = cy - (float) ch * R;  // north on the ring
            p.setColor(0xFF000000); c.drawCircle(nx, ny, 6 * dp, p);
            text(c, "N", nx, ny + 4 * sd, 11, MetroShade.condS, live ? Metro.ACCENT : dim(fg, 0.6f), Paint.Align.CENTER);
            int[] near = new int[3]; double[] nd = {1e9, 1e9, 1e9};
            for (int i = 0; i < poiLL.size(); i++) {
                double[] ll = poiLL.get(i);
                double ex = (ll[1] - d.obsLon) * kx, ey = (ll[0] - d.obsLat) * ky, dist = Math.hypot(ex, ey);
                for (int j = 0; j < 3; j++) if (dist < nd[j]) {
                    for (int m = 2; m > j; m--) { nd[m] = nd[m - 1]; near[m] = near[m - 1]; }
                    nd[j] = dist; near[j] = i; break;
                }
                if (dist > range * 1.04) continue;
                float px0 = cx + (float) ((ex * ch - ey * shh) * sc), py0 = cy - (float) ((ex * shh + ey * ch) * sc);
                p.setColor(poiColour(poiTN.get(i)[0]));
                c.drawCircle(px0, py0, (t.size == S_SMALL ? 2 : 2.6f) * dp, p);
            }
            p.setColor(Metro.ACCENT);                               // you
            path.reset(); path.moveTo(cx, cy - 6 * dp); path.lineTo(cx + 4.5f * dp, cy + 4.5f * dp); path.lineTo(cx, cy + 2 * dp); path.lineTo(cx - 4.5f * dp, cy + 4.5f * dp); path.close();
            c.drawPath(path, p);
            if (t.size == S_SMALL) return;
            if (wide) {                                            // the three nearest, beside the radar
                float x = r.left + side + 4 * dp, w = r.right - x - 14 * dp, y = r.top + 22 * dp;
                for (int j = 0; j < 3; j++) {
                    if (nd[j] > 5e8) break;
                    String[] tn = poiTN.get(near[j]);
                    p.setColor(poiColour(tn[0])); c.drawRect(x, y - 9 * dp, x + 4 * dp, y + 2 * dp, p);
                    String nm = tn[1].isEmpty() ? tn[0] : tn[1].toLowerCase(Locale.getDefault());
                    text(c, fit(nm, 14, MetroShade.regular, w - 10 * dp), x + 10 * dp, y, 14, MetroShade.regular, fg, Paint.Align.LEFT);
                    text(c, tn[0].toUpperCase(Locale.US) + " \u00b7 " + Math.round(nd[j]) + " M", x + 10 * dp, y + 14 * sd, 10, MetroShade.condS, dim(fg, 0.7f), Paint.Align.LEFT);
                    y += 36 * sd;
                }
                if (poiLL.isEmpty()) text(c, poiBusy ? "scanning\u2026" : "no places yet", x, y, 12, l.mono, dim(fg, 0.7f), Paint.Align.LEFT);
                bold(c, label, x, r.bottom - 8 * dp, 10, dim(fg, 0.7f), Paint.Align.LEFT);
            } else bold(c, label, r.left + 12 * dp, r.bottom - 8 * dp, 10, dim(fg, 0.7f), Paint.Align.LEFT);
        }

        int poiColour(String type) {
            switch (type) {
                case "food": return 0xFFFF9E64; case "shop": return 0xFF9ECE6A; case "med": return 0xFFF7768E;
                case "fuel": return 0xFFE0AF68; case "cash": return 0xFFBB9AF7; case "transit": return 0xFF7DCFFF;
                default: return Metro.DIM;
            }
        }

        // ---- app: text only, as Metro intended, on the app's own icon colour; the unread count in big light
        //      type; medium / wide tiles peek at the latest notification
        void appTile(Canvas c, Tile t, int fg, int bg, int idx, long now) {
            RectF r = t.r;
            HudLauncher.App a = app(t.key);
            if (a == null) return;
            String pkg = a.cn.getPackageName();
            String name = a.label.toLowerCase(Locale.getDefault());
            int badge = a.work ? 0 : Link.badge(pkg);
            boolean playing = !a.work && Link.mediaActive() && pkg.equals(Link.mPkg);
            if (t.size == S_SMALL) {
                float x = r.left + 8 * dp, w = r.width() - 16 * dp;
                int sn = -1;                                       // live tile peek: the face slides up to show who wrote
                for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nPkg.length && pkg.equals(Link.nPkg[i])) { sn = i; break; }
                float sv = sn >= 0 && !a.work ? phase(now, PEEK_MS, idx, 0.42f) : 0;
                int sk = c.save();
                c.translate(0, -sv * r.height());
                if (sn >= 0 && sv > 0) {
                    String who = sn < Link.nTitle.length && Link.nTitle[sn].length() > 0 ? Link.nTitle[sn] : a.label;
                    float by = r.top + r.height();
                    text(c, String.valueOf(Math.max(1, badge)), x, by + 8 * dp + 25 * sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
                    ArrayList<String> W = wrap(who.toLowerCase(Locale.getDefault()), 11, MetroShade.regular, w, 2);
                    for (int i = 0; i < W.size(); i++) text(c, W.get(i), x, by + r.height() - 8 * dp - (W.size() - 1 - i) * 13 * sd, 11, MetroShade.regular, fg, Paint.Align.LEFT);
                }
                if (badge > 0) text(c, badge > 99 ? "99+" : String.valueOf(badge), x, r.top + 8 * dp + 25 * sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
                else if (playing) text(c, "\u25B8", x, r.top + 8 * dp + 25 * sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
                float z = fitSize(name, MetroShade.light, 17, 11, w);
                ArrayList<String> L = z > 11 ? null : wrap(name, 11, MetroShade.light, w, 2);
                if (L == null) text(c, name, x, r.bottom - 8 * dp, z, MetroShade.light, fg, Paint.Align.LEFT);
                else for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, r.bottom - 8 * dp - (L.size() - 1 - i) * 13 * sd, 11, MetroShade.light, fg, Paint.Align.LEFT);
                c.restoreToCount(sk);
                return;
            }
            int note = -1, count = 0;
            for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nPkg.length && pkg.equals(Link.nPkg[i])) { if (note < 0) note = i; count++; }
            float v = note >= 0 && !a.work ? phase(now, PEEK_MS, idx, 0.42f) : 0;
            float x = r.left + 12 * dp, w = r.width() - 24 * dp, hgt = r.height();
            int k = c.save();
            c.translate(0, -v * hgt);
            // face: unread count top left, the name along the bottom
            int n = badge > 0 ? badge : count;
            if (n > 0) text(c, String.valueOf(Math.min(n, 999)), x, r.top + 10 * dp + 52 * sd, 64, MetroShade.light, fg, Paint.Align.LEFT);
            if (playing && Link.mTitle != null) text(c, fit("\u25B8 " + Link.mTitle, 11, l.mono, w), x, r.bottom - 38 * dp, 11, l.mono, fg, Paint.Align.LEFT);
            float z = fitSize(name, MetroShade.light, 24, 14, w);
            text(c, fit(name, z, MetroShade.light, w), x, r.bottom - 10 * dp, z, MetroShade.light, fg, Paint.Align.LEFT);
            // back: latest notification
            if (note >= 0) {
                float y = r.top + hgt + 10 * dp;
                String title = note < Link.nTitle.length ? Link.nTitle[note] : "";
                String body = note < Link.nText.length ? Link.nText[note] : "";
                if (title.length() > 0) { y += 13 * sd; text(c, fit(title, 13, MetroShade.semi, w), x, y, 13, MetroShade.semi, fg, Paint.Align.LEFT); }
                for (String line : wrap(body, 13, MetroShade.light, w, 2)) { y += 16 * sd; text(c, line, x, y, 13, MetroShade.light, fg, Paint.Align.LEFT); }
                long at = note < Link.nWhen.length ? Link.nWhen[note] : 0;
                String foot = (count > 1 ? "+" + (count - 1) + " MORE" : a.label.toUpperCase(Locale.getDefault())) + (at > 0 ? " \u00B7 " + hm(at) : "");
                bold(c, fit(foot, 10, l.mono, w), x, r.bottom + hgt - 10 * dp, 10, fg, Paint.Align.LEFT);
            }
            c.restoreToCount(k);
        }

    }

    boolean startOn;

    // ================================================================== data shards: new notifications drop in at the top
    //  Typewriter text in a chamfered black card; tap opens it, swipe up collects it (it stays in the feed), swipe sideways
    //  clears it. Leaves by itself after 6 s. Only while start is on screen (pref msShards).
    ShardView shard;
    long shardSeen = -1;

    /** start's shards come from the state pushes; when the pull-down service shows shards over every app (system
     *  pop-ups off), it shows them here too, so start stays out of it */
    void shards() {
        long newest = 0; int pick = -1;
        for (int i = 0; i < Link.nWhen.length && i < Link.nKey.length; i++) if (Link.nWhen[i] > newest) { newest = Link.nWhen[i]; pick = i; }
        boolean fresh = shardSeen >= 0 && newest > shardSeen;
        shardSeen = Math.max(shardSeen, newest);
        if (!fresh || pick < 0 || !sp.getBoolean("msShards", true) || view.getVisibility() != View.VISIBLE || !l.hasWindowFocus()) return;
        if (ShadeService.popsActive(l)) return;
        if (System.currentTimeMillis() - newest > 120000) return;  // an old one posted again
        String title = pick < Link.nTitle.length ? Link.nTitle[pick] : "", body = pick < Link.nText.length ? Link.nText[pick] : "";
        if (title.isEmpty() && body.isEmpty()) return;
        ShardView sv = new ShardView(l, shardHost, Link.nKey[pick], pick < Link.nApp.length ? Link.nApp[pick] : "", title, body, newest,
                pick < Link.nReply.length && Link.nReply[pick]);
        sv.col = ShardView.appColour(l, pick < Link.nPkg.length ? Link.nPkg[pick] : null);
        showShard(sv);
    }

    void showShard(ShardView s) {
        if (shard != null) view.removeView(shard);
        shard = s;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, s.heightPx(), Gravity.TOP);
        lp.leftMargin = px(12); lp.rightMargin = px(12); lp.topMargin = px(6);
        view.addView(s, lp);
        s.drop();
    }

    final ShardView.Host shardHost = new ShardView.Host() {
        public void open(ShardView s) { for (int i = 0; i < Link.nKey.length; i++) if (s.key.equals(Link.nKey[i])) { openNote(i); break; } }
        public void clear(ShardView s) { if (!"breach".equals(s.key)) Link.send(l, "dismiss", s.key, 0); }
        public void reply(ShardView s, String text) { Link.reply(l, s.key, text); MetroFx.pattern(l, MetroFx.SENT); }
        public void gone(ShardView s) { view.removeView(s); if (shard == s) shard = null; }
    };

    /** breach log (BreachAdmin): failed unlock attempts since the last unlock, once, as a red shard */
    void breach() {
        int n = sp.getInt("brPendN", 0);
        if (n == 0) return;
        long at = sp.getLong("brPendAt", 0);
        sp.edit().remove("brPendN").remove("brPendAt").apply();
        ShardView s = new ShardView(l, shardHost, "breach", "FAILED UNLOCKS", n + " failed unlock attempt" + (n == 1 ? "" : "s"),
                "Last at " + new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(at)) + ". PIN, pattern or password only; fingerprint and face misses aren't counted.", at, false);
        s.col = Metro.RED;
        showShard(s);
        MetroFx.pattern(l, MetroFx.BREACH);
    }

    // ================================================================== minimap data: compass and nearby places
    float mapHead = Float.NaN;                                     // degrees from true north, smoothed
    float mapHx, mapHy, mapDecl; boolean compassOn, declSet;
    final float[] cRot = new float[9], cOri = new float[3];
    final android.hardware.SensorEventListener compassL = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            try { android.hardware.SensorManager.getRotationMatrixFromVector(cRot, e.values); android.hardware.SensorManager.getOrientation(cRot, cOri); }
            catch (Throwable t) { return; }
            HudRenderer.Data d = HudBus.data;
            if (!declSet && d != null && !Double.isNaN(d.obsLat)) {
                try { mapDecl = new android.hardware.GeomagneticField((float) d.obsLat, (float) d.obsLon, 0f, System.currentTimeMillis()).getDeclination(); declSet = true; } catch (Throwable ignored) { }
            }
            double a = cOri[0] + Math.toRadians(mapDecl);
            mapHx = mapHx * 0.8f + 0.2f * (float) Math.cos(a); mapHy = mapHy * 0.8f + 0.2f * (float) Math.sin(a);
            float hd = (float) ((Math.toDegrees(Math.atan2(mapHy, mapHx)) + 360) % 360);
            if (Float.isNaN(mapHead) || Math.abs(((hd - mapHead + 540) % 360) - 180) > 1.5f) { mapHead = hd; grid.invalidate(); }
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    /** the rotation vector (with north), only while a minimap is on the page on screen */
    void compass(boolean on) {
        if (on == compassOn) return;
        if (sm == null) sm = (android.hardware.SensorManager) l.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        if (on) {
            android.hardware.Sensor rv = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR);
            if (rv == null) return;
            mapHx = 0; mapHy = 0; mapHead = Float.NaN; declSet = false;
            compassOn = sm.registerListener(compassL, rv, 66000);
        } else { sm.unregisterListener(compassL); compassOn = false; mapHead = Float.NaN; }
    }

    // places from OpenStreetMap (Overpass API), within 600 m; fetched again after moving 300 m or after a day,
    // tried at most every 10 minutes; kept in pref mapPoi as "type|name|lat|lon" lines
    final ArrayList<double[]> poiLL = new ArrayList<double[]>();
    final ArrayList<String[]> poiTN = new ArrayList<String[]>();
    boolean poiBusy, poiLoaded; long poiTry;

    void pois(HudRenderer.Data d) {
        if (!poiLoaded) { poiLoaded = true; parsePois(sp.getString("mapPoi", "")); }
        if (poiBusy || SystemClock.uptimeMillis() - poiTry < 600000L && poiTry > 0) return;
        double la = Double.longBitsToDouble(sp.getLong("mapPoiLat", Double.doubleToLongBits(Double.NaN))), lo = Double.longBitsToDouble(sp.getLong("mapPoiLon", 0));
        long age = System.currentTimeMillis() - sp.getLong("mapPoiAt", 0);
        double moved = Double.isNaN(la) ? 1e9 : Math.hypot((d.obsLat - la) * 110540, (d.obsLon - lo) * 111320 * Math.cos(Math.toRadians(la)));
        if (moved < 300 && age < 86400000L) return;
        poiBusy = true; poiTry = SystemClock.uptimeMillis();
        final double lat = d.obsLat, lon = d.obsLon;
        new Thread(new Runnable() { public void run() {
            String out = null;
            try {
                String a = String.format(Locale.US, "(around:600,%.5f,%.5f)", lat, lon);
                String q = "[out:json][timeout:20];("
                        + "node" + a + "[amenity~\"^(cafe|restaurant|fast_food|bar|pub|pharmacy|hospital|clinic|fuel|charging_station|atm|bank)$\"];"
                        + "node" + a + "[shop~\"^(supermarket|convenience)$\"];"
                        + "node" + a + "[highway=bus_stop];"
                        + "node" + a + "[railway~\"^(station|halt|tram_stop)$\"];);out 80;";
                org.json.JSONArray el = new org.json.JSONObject(SetWallpaper.get(new java.net.URL("https://overpass-api.de/api/interpreter?data=" + java.net.URLEncoder.encode(q, "UTF-8")))).getJSONArray("elements");
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < el.length(); i++) {
                    org.json.JSONObject o = el.getJSONObject(i), tg = o.optJSONObject("tags");
                    if (tg == null) continue;
                    String ty = poiType(tg);
                    if (ty == null) continue;
                    if (b.length() > 0) b.append('\n');
                    b.append(ty).append('|').append(tg.optString("name", "").replace('|', ' ').replace('\n', ' ')).append('|')
                            .append(o.getDouble("lat")).append('|').append(o.getDouble("lon"));
                }
                out = b.toString();
            } catch (Throwable ignored) { }
            final String res = out;
            grid.post(new Runnable() { public void run() {
                poiBusy = false;
                if (res == null) return;
                sp.edit().putString("mapPoi", res).putLong("mapPoiAt", System.currentTimeMillis())
                        .putLong("mapPoiLat", Double.doubleToLongBits(lat)).putLong("mapPoiLon", Double.doubleToLongBits(lon)).apply();
                parsePois(res);
                grid.invalidate();
            } });
        } }).start();
    }

    static String poiType(org.json.JSONObject tg) {
        String a = tg.optString("amenity", ""), sh = tg.optString("shop", ""), hw = tg.optString("highway", ""), rw = tg.optString("railway", "");
        if (a.matches("cafe|restaurant|fast_food|bar|pub")) return "food";
        if (a.matches("pharmacy|hospital|clinic")) return "med";
        if (a.matches("fuel|charging_station")) return "fuel";
        if (a.matches("atm|bank")) return "cash";
        if (!sh.isEmpty()) return "shop";
        if (hw.equals("bus_stop") || !rw.isEmpty()) return "transit";
        return null;
    }

    void parsePois(String s) {
        poiLL.clear(); poiTN.clear();
        if (s == null || s.isEmpty()) return;
        for (String line : s.split("\n")) {
            String[] f = line.split("\\|", -1);
            if (f.length < 4) continue;
            try { poiLL.add(new double[]{Double.parseDouble(f[2]), Double.parseDouble(f[3])}); poiTN.add(new String[]{f[0], f[1]}); }
            catch (NumberFormatException ignored) { }
        }
    }

    static String wmo(int code) {
        switch (code) {
            case 0: return "clear";
            case 1: return "mainly clear";
            case 2: return "partly cloudy";
            case 3: return "overcast";
            case 45: case 48: return "fog";
            case 51: case 53: case 55: return "drizzle";
            case 56: case 57: return "freezing drizzle";
            case 61: return "light rain";
            case 63: return "rain";
            case 65: return "heavy rain";
            case 66: case 67: return "freezing rain";
            case 71: return "light snow";
            case 73: return "snow";
            case 75: return "heavy snow";
            case 77: return "snow grains";
            case 80: case 81: case 82: return "showers";
            case 85: case 86: return "snow showers";
            case 95: return "thunderstorm";
            case 96: case 99: return "thunder, hail";
            default: return "--";
        }
    }
}
