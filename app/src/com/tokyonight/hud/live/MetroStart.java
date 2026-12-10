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
    static final int K_LEAVE = 87, K_FLIGHT = 88, K_CHARGE = 89, K_UNANS = 90, K_GOLDEN = 91, K_WEEK = 92, K_FOCUS = 93, K_UNUSUAL = 94, K_AWAY = 95, K_ROUTINE = 96, K_GO = 97, K_NAV = 98, K_PATHS = 99, K_SLOT = 100, K_REMIND = 101, K_DELAY = 102, K_PARK = 103, K_TRIP = 104, K_LOAD = 105, K_FOCUSWIN = 106, K_SNOOP = 107, K_UPDATES = 108, K_ASK = 109, K_DEAD = 110, K_LOOPS = 111, K_TRAIL = 112, K_INSIGHT = 113, K_PEAKS = 114, K_RAIN = 115, K_WARN = 116, K_ENERGY = 117, K_SHIFT = 118, K_FLOOR = 119, K_SPEND = 120, K_SUBS = 121, K_PLANE = 122, K_SKYLINE = 123, K_EXPLORE = 124, K_STORY = 125, K_GIG = 126, K_DRIFT = 127, K_SEASON = 128, K_WINDOW = 129, K_WALKED = 130, K_PAIR = 131, K_BRIEF = 132, K_SHUT = 133, K_REPORT = 134, K_RECON = 135, K_YEAR = 136, K_SOCIAL = 137, K_FTIMER = 138, K_HOLIDAY = 139, K_VOCAB = 140, K_RECIPE = 141, K_ASSIGN = 142, K_METER = 143;   // now only, as above   // now only: found in notifications, the alarm, the forecast (Moments)   // join: a meeting link (key "url|title"); chat: a live conversation (key: its notification)
    static final int K_LOG = 148, K_MISSION = 149;   // K_LOG: the sys sheet's incident log row (not a tile); K_MISSION: today's top three objectives
    static final int K_GROUP = 147;   // a dossier group: its members and how long since you were in touch (key: the encoded group name)
    static final int K_SEC = 144, K_VITALS = 145, K_DAYLINE = 146;   // the command centre's own tiles (Ops): security posture, device vitals, today's timeline
    static boolean multi(int k) { return k == K_CONTACT || k == K_COUNT || k == K_CHECK || k == K_GROUP; }   // pinned more than once
    static final int S_SMALL = 0, S_MEDIUM = 1, S_WIDE = 2, S_LARGE = 3;
    // sky pivot (the HUD's sky data as tiles) and sys pivot (its device telemetry)
    static final int K_WIND = 10, K_BZ = 11, K_CLOUD = 12, K_XRAY = 13, K_DARK = 14, K_MOON = 15, K_METEOR = 16, K_ISS = 17, K_CSS = 18, K_TRAIN = 19, K_WX = 20;
    static final int K_BATT = 30, K_POWER = 31, K_TEMP = 32, K_RAM = 33, K_DISK = 34, K_NET = 35, K_BT = 36, K_UP = 37, K_THERM = 38 /* retired: dropped from saved layouts */, K_STEPS = 39, K_OS = 40;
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
            case K_STEPS: return "Steps"; case K_OS: return "Android";
            case K_PHOTOS: return "Photos";
            case K_TIMER: return "Timer"; case K_RINGER: return "Ringer"; case K_CONTACT: return "Speed dial"; case K_GROUP: return "Group"; case K_MISSION: return "Objectives";
            case K_COUNT: return "Counter"; case K_CHECK: return "Checklist"; case K_NETW: return "Network";
            case K_SITU: return "Now"; case K_DEPART: return "Departures"; case K_DEVS: return "Devices";
            case K_JOIN: return "Join meeting"; case K_CHAT: return "Conversation";
            case K_BED: return "Bedtime"; case K_CODE: return "Sign-in code"; case K_PARCEL: return "Parcel"; case K_RAIL: return "Ticket";
            case K_DRY: return "Dry spell"; case K_TRAVEL: return "Travel";
            case K_LEAVE: return "Leave now"; case K_FLIGHT: return "Flight"; case K_CHARGE: return "Charging";
            case K_UNANS: return "Unanswered"; case K_GOLDEN: return "Golden hour"; case K_WEEK: return "Week"; case K_FOCUS: return "Focus"; case K_UNUSUAL: return "Unusual use"; case K_AWAY: return "While away"; case K_ROUTINE: return "Quiet routine"; case K_GO: return "Go home / to work"; case K_NAV: return "Arrival"; case K_PATHS: return "Paths"; case K_SLOT: return "Free slot"; case K_REMIND: return "Reminder here"; case K_DELAY: return "Delay";
            case K_PARK: return "Parked car"; case K_TRIP: return "Trip"; case K_LOAD: return "Meeting load"; case K_FOCUSWIN: return "Focus window";
            case K_SEC: return "Security"; case K_VITALS: return "Vitals"; case K_DAYLINE: return "Today";
            case K_RECIPE: return "Film recipe"; case K_ASSIGN: return "Photo assignment"; case K_METER: return "Light meter";
            case K_SNOOP: return "Privacy"; case K_UPDATES: return "Updates"; case K_ASK: return "Teach"; case K_DEAD: return "Signal ahead"; case K_LOOPS: return "Quick checks"; case K_TRAIL: return "Trail"; case K_INSIGHT: return "Insights"; case K_PEAKS: return "Peaks"; case K_RAIN: return "Rain"; case K_WARN: return "Warnings"; case K_ENERGY: return "Alertness"; case K_SHIFT: return "Habit shift"; case K_FLOOR: return "Floor"; case K_SPEND: return "Spending"; case K_SUBS: return "Subscriptions"; case K_PLANE: return "Plane overhead"; case K_SKYLINE: return "Skyline"; case K_EXPLORE: return "Explorer"; case K_STORY: return "Nearby story"; case K_GIG: return "Gigs"; case K_DRIFT: return "Photo walk"; case K_SEASON: return "Season"; case K_WINDOW: return "Dry window"; case K_WALKED: return "Walked so far"; case K_PAIR: return "Split pair"; case K_BRIEF: return "Morning briefing"; case K_SHUT: return "Evening shutdown"; case K_REPORT: return "Week in review"; case K_RECON: return "Reconnect"; case K_YEAR: return "A year ago"; case K_SOCIAL: return "Social battery"; case K_FTIMER: return "Focus timer"; case K_HOLIDAY: return "Holidays"; case K_VOCAB: return "Vocab";
            default: return k >= 0 && k < KIND_NAME.length ? KIND_NAME[k] : "Tile";
        }
    }

    static final int[] WIDGETS = {K_DEPART, K_DEVS, K_TIMER, K_FTIMER, K_RINGER, K_CONTACT, K_GROUP, K_MISSION, K_COUNT, K_CHECK, K_NETW, K_PHOTOS, K_FEED, K_SHELL, K_GIGS, K_THREAT, K_PLACE, K_MAP, K_HACK, K_WX, K_ISS, K_DARK, K_MOON, K_CLOUD, K_WIND, K_BZ, K_XRAY, K_METEOR, K_CSS, K_TRAIN,
            K_BATT, K_POWER, K_TEMP, K_RAM, K_DISK, K_NET, K_BT, K_UP, K_STEPS, K_OS, K_PATHS, K_TRAIL, K_INSIGHT, K_PEAKS, K_RAIN, K_WARN, K_ENERGY, K_SPEND, K_SUBS, K_SKYLINE, K_EXPLORE, K_STORY, K_GIG, K_RECIPE, K_ASSIGN, K_METER, K_DRIFT, K_SEASON, K_WINDOW, K_WALKED, K_BRIEF, K_SHUT, K_REPORT, K_SEC, K_VITALS, K_DAYLINE};
    static final String[] KIND_NAME = {"Clock + weather", "App", "Aurora", "Calendar", "Music", "System"};

    static final class Tile {
        int kind, size; String key;
        float conf = 1;                                           // how sure now is about this tile (Features.confidence)
        final RectF r = new RectF();
        Path shp; final RectF shpR = new RectF(); boolean shpNc;  // the outline kept for r (Grid.shape)
        Path dash; final RectF dashR = new RectF(); float dashConf; boolean dashNc;   // the dashed edge of a guess (Grid.drawTile)
        Object node; int recSig; long recAt, wakeAt; boolean recAnim;   // the tile kept drawn (a RenderNode, API 29+; Grid.drawCached)
        Object[] calNodes; int[] calSigs;                         // the calendar's two faces kept drawn (Grid.calNode)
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
        boolean collapsed;                                         // nothing to report: a small square for now (Grid.layout, Ops.empty)
        int rowsFor;                                               // the notification feed: as many rows as its cards need (Grid.layout), 0 for its size
        int w() { return collapsed || size == S_SMALL ? 1 : size == S_MEDIUM ? 2 : 4; }
        int h() { return collapsed || size == S_SMALL ? 1 : rowsFor > 0 ? rowsFor : size == S_LARGE ? 4 : 2; }
    }

    final HudLauncher l;
    final TileMenus menus = new TileMenus(this);
    final SharedPreferences sp;
    final float dp, sd;
    final FrameLayout view;
    final StartScroll scroll;
    final Grid grid;
    final TextView sub;
    TextView cond, ticker;                                        // the header's condition (right of the readout) and the ticker line under it
    SectorBar sector;                                             // the sectors: pivots numbered, with how many tiles want a look
    static final int HOME_TIMELINE = 0, HOME_TERMINAL = 1, HOME_CLASSIC = 2, HOME_DIAL = 3;   // pref homeStyle: the day on an axis, the phone as rows, or the pivots as they were
    HomeView homeView;                                            // the new home's content (null on the classic pivots)
    View homeBox;                                                 // what start's column holds for it
    boolean homeNew;                                              // the new home is showing: no pivots, no grid
    boolean homeBusy;                                             // a thumb is circling the dial: the page leaves its touches alone
    int[] homeBadge = new int[4];                                 // per view (NOW, WORLD, FOCUS, OPS): things that want a look

    /** the home shows another view: NOW, WORLD, FOCUS or OPS (pref homeSector) */
    void setHomeView(int v) {
        if (v == HomeViews.of(l) || homeView == null) return;
        sp.edit().putInt("homeSector", v).apply();
        scroll.scrollTo(0, 0);
        homeView.refresh(true);
        if (sector != null) sector.invalidate();
        view.post(new Runnable() { public void run() { if (homeView != null) homeView.scrollToNow(); } });
    }
    android.content.SharedPreferences.OnSharedPreferenceChangeListener homeL;
    LinearLayout head;
    android.widget.ImageView ghost;
    TextView hint;
    final ArrayList<Tile> tiles = new ArrayList<Tile>();
    final ArrayList<Tile> skyTiles = new ArrayList<Tile>(), sysTiles = new ArrayList<Tile>();
    final ArrayList<Tile> skyAll = new ArrayList<Tile>();                 // world as arranged; skyTiles is the part for now (day or night)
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
        G.addAll(skyAll);
        for (ArrayList<Tile> L : extraTiles.values()) G.addAll(L);
        G.add(new Tile(K_DEPART, S_WIDE, null)); G.add(new Tile(K_DEVS, S_MEDIUM, null));
        ArrayList<Tile> ok = new ArrayList<Tile>();
        for (Tile t : G) if (t.kind != K_WIDGET && t.kind != K_COUNT && t.kind != K_CHECK && t.kind != K_TIMER && t.kind != K_FTIMER && t.kind != K_SHELL) ok.add(t);   // nothing whose state lives in its own tab
        return ok;
    }

    void morph() { recompose(); }

    // ---- "now" (Compose): the page is built for the moment and rebuilt as it changes
    final ArrayList<Tile> nowTiles = new ArrayList<Tile>();
    long composedAt;
    final Runnable recomposeR = new Runnable() { public void run() { recompose(); } };

    /** rebuild "now"; never under the finger (put off while a tile is held, dragged or was just touched) */
    void recomposeNow() { if (grid != null) grid.downAt = 0; freshNext = true; recompose(); }   // the page stays until the new one is built
    boolean freshNext;                                            // the next build ignores what is shown (no stickiness)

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

    /** the line under the pivot's name, as a status readout: where you are, the weather warnings in force, the
     *  conversations waiting, rain on its way, and whether now is still learning this place; "all clear" when none
     *  (it used to read the phone's model and the tile count) */
    String statusLine() {
        StringBuilder b = new StringBuilder(Ops.place(l));        // @home 4h12 · 3.2 km today
        int w = Sky.warns == null ? 0 : Sky.warns.size();
        if (w > 0) b.append(" \u00b7 ").append(w).append(w == 1 ? " warning" : " warnings");
        int chats = 0;
        for (int i = 0; i < Link.nConv.length; i++) if (Link.nConv[i]) chats++;
        if (chats > 0) b.append(" \u00b7 ").append(chats).append(chats == 1 ? " chat waiting" : " chats waiting");
        long[] rn = Sky.rain; long now = System.currentTimeMillis();
        if (rn != null) b.append(" \u00b7 ").append(rn[0] <= now + 60000L ? "raining" : "rain in " + Math.max(1, (rn[0] - now) / 60000) + " min");
        if (page == P_START && Compose.learning) b.append(" \u00b7 learning here");
        String bat = Ops.battery(l, HudBus.data);                 // battery empty ~02:40 / full 22:15
        if (bat != null) b.append(" \u00b7 ").append(bat);
        if (frozen() && page == P_START) b.append(" \u00b7 frozen");   // freezing is about now only
        if (w == 0 && chats == 0 && rn == null) b.append(" \u00b7 all clear");
        return b.toString();
    }

    long undoUntil;

    /** the layout changed under your eyes: "put it back" in the subtitle for ten seconds (the old layout holds a minute) */
    void offerUndo(long up) {
        if (sub == null) return;
        undoUntil = up + 10000;
        String head = Compose.cause != null && up - Compose.causeAt < 4000 ? "\u2192 " + Compose.cause + "  " : "";
        sub.setText(head + "\u21B6 PUT IT BACK");
        sub.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (SystemClock.uptimeMillis() > undoUntil) return;
            undoUntil = 0; showPrevious(); refreshSub();
        } });
        sub.postDelayed(new Runnable() { public void run() { if (SystemClock.uptimeMillis() >= undoUntil) { sub.setOnClickListener(null); refreshSub(); } } }, 10050);
    }

    /** your own pivots stay as you arranged them; their stacks show the tile that fits now (unless flipped in the last minute) */
    void ownFaces() {
        skyFilter(false);                                         // sunset or sunrise: world's night or day tiles
        if (!isOwn(page) && !isSky(page)) return;                  // horizon's stacks follow the moment too
        final HudRenderer.Data d = HudBus.data;
        final int situ = grid == null ? 0 : grid.situNow;
        final ArrayList<Tile> stacks = new ArrayList<Tile>();
        for (Tile t : cur()) if (t.stack != null && !t.stack.isEmpty() && SystemClock.uptimeMillis() - t.faceAt >= 60000) stacks.add(t);
        if (stacks.isEmpty()) return;
        // the rules behind each face are the same ones now is built from, and as slow: scored on the compose thread
        // (they held the main thread when world came on screen), the winners applied back here
        composer().post(new Runnable() { public void run() {
            final int[] best = new int[stacks.size()];
            try {
                String[] cx = Morph.ctx(l, d);
                for (int i = 0; i < stacks.size(); i++) {
                    Tile t = stacks.get(i);
                    int b = 0; float bs = faceScore(t, d, situ, cx);
                    for (int f = 0; f < t.stack.size(); f++) { float v = faceScore(t.stack.get(f), d, situ, cx); if (v > bs + 0.1f) { bs = v; b = f + 1; } }
                    best[i] = b;
                }
            } catch (Throwable e) { return; }
            if (grid != null) grid.post(new Runnable() { public void run() {
                boolean changed = false;
                for (int i = 0; i < stacks.size(); i++) {
                    Tile t = stacks.get(i);
                    if (SystemClock.uptimeMillis() - t.faceAt < 60000 || best[i] == t.face || t.stack == null || best[i] > t.stack.size()) continue;   // flipped by hand meanwhile
                    t.faceFrom = t.face; t.face = best[i]; t.faceDir = 1; t.faceAt = SystemClock.uptimeMillis() - 61000; changed = true;
                }
                if (changed && grid != null) grid.invalidate();
            } });
        } });
    }

    float faceScore(Tile t, HudRenderer.Data d, int situ, String[] cx) {
        return (t.kind == K_APP ? 0.3f : Compose.rule(l, t.kind, d, situ, cx)) * 0.7f + 0.3f * Morph.usage(cx, Morph.key(t));
    }

    void recompose() {
        if (grid == null || homeNew) return;
        if (grid.leaving != null) { grid.removeCallbacks(recomposeR); grid.postDelayed(recomposeR, 360); return; }   // mid-slide: after it (it stalled the slide's first frame by up to 70 ms)
        ownFaces();
        long up = SystemClock.uptimeMillis();
        if (grid.dragging != null || grid.ctl != null || grid.stackT != null || grid.pressed != null || up - grid.downAt < 1500) {
            grid.removeCallbacks(recomposeR); grid.postDelayed(recomposeR, 1500); return;
        }
        if (up < peekUntil) return;                               // a peek is showing: it ends by itself
        flexOrder();
        groupOrder();
        composedAt = up;
        Places.track(l);                                          // arrivals and departures, for the rules
        if (composing) { composeAgain = true; return; }           // one build at a time; the newest request runs after it
        composing = true;
        final HudRenderer.Data d0 = HudBus.data;
        final int situ0 = grid.situNow;
        final ArrayList<Tile> shown0 = freshNext ? new ArrayList<Tile>() : new ArrayList<Tile>(nowTiles);
        freshNext = false;
        final ArrayList<HudLauncher.App> apps0 = new ArrayList<HudLauncher.App>(l.apps);
        composer().post(new Runnable() { public void run() {      // the rules and the learning take a while: off the main thread
            ArrayList<Tile> nw0 = null;
            try { nw0 = Compose.build(MetroStart.this, d0, situ0, shown0, apps0); } catch (Throwable t) { android.util.Log.w("tnhud", "now: build failed", t); }
            final ArrayList<Tile> nw = nw0;
            grid.post(new Runnable() { public void run() {
                composing = false;
                if (nw != null) applyNow(nw);
                if (composeAgain) { composeAgain = false; recompose(); }
            } });
        } });
    }

    boolean composing, composeAgain;
    android.os.Handler composeH;

    /** the worker that builds now: one thread, so builds never overlap */
    android.os.Handler composer() {
        if (composeH == null) {
            android.os.HandlerThread ht = new android.os.HandlerThread("tnhud-compose", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            ht.start();
            composeH = new android.os.Handler(ht.getLooper());
        }
        return composeH;
    }

    /** a built page onto the screen (the main thread): name the change, move the tiles from where they were */
    void applyNow(ArrayList<Tile> nw) {
        if (grid == null) return;
        long up = SystemClock.uptimeMillis();
        if (up < peekUntil) return;                               // a peek came up meanwhile: it ends by itself
        if (grid.entering(up)) {                                  // start is sliding in: the new page moves in after it
            final ArrayList<Tile> later = nw;
            grid.postDelayed(new Runnable() { public void run() { applyNow(later); } }, Math.max(16, 650 - (up - grid.enterAt)));
            return;
        }
        if (grid.dragging != null || grid.pressed != null || up - grid.downAt < 1500) { composeAgain = true; return; }   // a touch began meanwhile: build again after
        prevNow = new ArrayList<Tile>(nowTiles);
        if (Compose.cause != null && up - Compose.causeAt < 4000 && page == P_START) {   // name the change for a moment
            sub.setText("\u2192 " + Compose.cause);
            final String shown0 = Compose.cause;
            sub.postDelayed(new Runnable() { public void run() { if (shown0.equals(Compose.cause)) { Compose.cause = null; refreshSub(); } } }, 4000);
        }
        if (Compose.same(nw, nowTiles)) return;
        final java.util.HashMap<String, RectF> was = new java.util.HashMap<String, RectF>();
        for (Tile t : nowTiles) if (t.r.width() > 0) was.put(Morph.key(t), new RectF(t.r));
        final java.util.HashMap<String, Integer> wasSize = new java.util.HashMap<String, Integer>();
        for (Tile t : nowTiles) wasSize.put(Morph.key(t), t.size);
        for (Tile t : nw) t.from = was.get(Morph.key(t));
        boolean auto = !was.isEmpty() && page == P_START && grid.isShown() && up - grid.downAt > 3000;   // changed by itself while you look
        // changed by itself while you look (pref nwFadeMove), or reduce motion: the page fades out and back in, rearranged,
        // instead of tiles gliding across one another
        final boolean fade = page == P_START && grid.isShown() && !was.isEmpty() && ((auto && sp.getBoolean("nwFadeMove", true)) || Metro.calm);
        if (auto && sp.getBoolean("nwUndo", true)) offerUndo(up);
        final ArrayList<Tile> nwF = nw;
        final Runnable swap = new Runnable() { public void run() {
            long up1 = SystemClock.uptimeMillis();
            if (fade) for (Tile t : nwF) t.from = null;
            nowTiles.clear(); nowTiles.addAll(nwF);
            morphAt = fade ? 0 : up1;
            if (page == P_START) { grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate(); }
            if (!was.isEmpty()) for (Tile t : nwF) {              // trace: what arrived, moved or changed size
                Integer z = wasSize.get(Morph.key(t));
                RectF f0 = was.get(Morph.key(t));
                boolean moved = f0 != null && t.r.width() > 0 && (Math.abs(f0.left - t.r.left) > dp || Math.abs(f0.top - t.r.top) > dp);
                if (f0 == null || moved || (z != null && z != t.size)) t.bornAt = up1;
            }
        } };
        if (!fade) { swap.run(); tileLook(); return; }
        final float target = tileAlpha();
        grid.animate().cancel();
        grid.animate().alpha(0f).setDuration(140).withEndAction(new Runnable() { public void run() {
            swap.run();
            grid.animate().alpha(target).setDuration(220).start();
        } }).start();
    }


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
    /** your own pivots and world: related tiles gathered where the first of them is, the most relevant first (scores
     *  rounded to 0.1, so they only move for a real change); the arrangement you saved is not rewritten */
    void groupOrder() {
        if (!isOwn(page) && !isSky(page)) return;
        final ArrayList<Tile> L = cur();
        HudRenderer.Data d = HudBus.data;
        String[] cx = Morph.ctx(l, d);
        int situ = grid.situNow;
        java.util.HashMap<Integer, Float> sc = new java.util.HashMap<Integer, Float>();
        for (Tile t : L) { float v = faceScore(t.top(), d, situ, cx); Float o = sc.get(t.kind); if (o == null || v > o) sc.put(t.kind, v); }
        ArrayList<Tile> nw = Compose.gather(L, sc, false, false);
        if (nw.equals(L)) return;
        for (Tile t : L) { t.from = t.r.width() > 0 ? new RectF(t.r) : null; t.bornAt = SystemClock.uptimeMillis(); }
        L.clear(); L.addAll(nw);
        morphAt = SystemClock.uptimeMillis(); grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate();
    }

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
        int[] allowed = kind == K_WIDGET || kind == K_FEED || kind == K_SHELL || kind == K_GIGS || kind == K_GROUP || kind == K_MISSION ? new int[]{S_MEDIUM, S_WIDE, S_LARGE}
                : kind == K_APP || kind >= K_WIND || kind == K_PHOTOS ? new int[]{S_SMALL, S_MEDIUM, S_WIDE}
                : kind == K_MUSIC ? new int[]{S_MEDIUM, S_WIDE, S_LARGE}
                : kind == K_CAL ? new int[]{S_MEDIUM, S_WIDE}
                : kind == K_SYS ? new int[]{S_SMALL} : new int[]{S_WIDE};
        for (int a : allowed) if (a == size) return true;
        return false;
    }

    ArrayList<Tile> cur() {
        if (isOwn(page) && extraTiles.containsKey(pivotName(page))) return extraTiles.get(pivotName(page));
        return page == P_START ? nowTiles : isSky(page) ? skyTiles : sysTiles;
    }

    /** what the pivot you're on shows now, as text for Ask: each tile drawn once onto a throwaway canvas, its words kept
     *  (the top face of a stack; the + tile left out) */
    String pivotContext() {
        StringBuilder out = new StringBuilder();
        android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ALPHA_8);
        Canvas cv = new Canvas(bm);
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis(), wake = grid.nextWake;
        ArrayList<Tile> L = new ArrayList<Tile>(cur());
        try {
            for (int i = 0; i < L.size() && out.length() < 3000; i++) {
                Tile t = L.get(i).top();
                if (t == grid.add || t.kind == K_ADD) continue;
                grid.capture = new StringBuilder();
                int k = cv.save();
                try { grid.drawTile0(cv, t, i, d, now); } catch (Throwable ignored) { }
                cv.restoreToCount(k);
                String words = grid.capture.toString().replaceAll("( \u00b7 )+$", "").trim();
                out.append("- ").append(tileName(t)).append(words.isEmpty() ? "" : ": " + words).append('\n');
            }
        } finally { grid.capture = null; grid.nextWake = wake; grid.curTile = null; bm.recycle(); }
        return out.toString();
    }

    void loadPivots() {
        pivotNames.clear(); extraTiles.clear();
        pivotNames.add("sys"); pivotNames.add("start");
        String order = sp.getString("msPivots", "");               // everything after start, in order; "sky" is one of them
        if (!(("," + order + ",").contains(",sky,"))) order = "sky" + (order.isEmpty() ? "" : "," + order);
        if (("," + order + ",").contains(",terrain,") && !sp.getBoolean("msHorizon", false)) {   // the terrain pivot is part of horizon now
            order = ("," + order + ",").replace(",terrain,", ",").replaceAll("^,|,$", "");
            sp.edit().putString("msPivots", order).remove("msPv_terrain").apply();
        }
        if (!sp.getBoolean("opsAdded", false)) {                   // 345: the ops pivot, once (remove it like any pivot)
            if (!(("," + order + ",").contains(",ops,"))) order = order + (order.isEmpty() ? "" : ",") + "ops";
            sp.edit().putString("msPivots", order).putBoolean("opsAdded", true).apply();
        }
        for (String n : order.split(",")) {
            n = n.trim().toLowerCase(Locale.getDefault());
            if (n.isEmpty() || pivotNames.contains(n) || pivotNames.size() >= pivots.length) continue;
            pivotNames.add(n);
            if (n.equals("sky")) continue;
            ArrayList<Tile> L = new ArrayList<Tile>();
            if (!parse(sp.getString("msPv_" + n, null), L)) template(n, L);
            else if (n.contains("focus") && !sp.getBoolean("ftAdded_" + n, false)) {   // a focus pivot made before the timer: it gets one, once
                boolean has = false; for (Tile t : L) if (t.kind == K_FTIMER) has = true;
                if (!has) { L.add(0, new Tile(K_FTIMER, S_WIDE, "25")); sp.edit().putString("msPv_" + n, flat(L)).apply(); }
                sp.edit().putBoolean("ftAdded_" + n, true).apply();
            }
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
        if (n.equals("ops") || n.contains("command")) {           // the command centre: security, the network, the phone, who waits, the day
            add(L, K_SEC, S_WIDE); add(L, K_NET, S_WIDE); add(L, K_VITALS, S_WIDE); add(L, K_MISSION, S_WIDE); add(L, K_UNANS, S_MEDIUM); add(L, K_DEVS, S_MEDIUM); add(L, K_DAYLINE, S_WIDE);
            return;
        }
        if (n.contains("terrain") || n.contains("hike") || n.contains("outdoor")) {   // everything about the land around you
            add(L, K_SKYLINE, S_WIDE); add(L, K_PEAKS, S_MEDIUM); add(L, K_FLOOR, S_MEDIUM); add(L, K_EXPLORE, S_LARGE);
            add(L, K_DRIFT, S_WIDE); add(L, K_SEASON, S_WIDE);
            add(L, K_PATHS, S_WIDE); add(L, K_TRAIL, S_MEDIUM); add(L, K_GIG, S_MEDIUM); add(L, K_STORY, S_WIDE);
            return;
        }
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
            add(L, K_BATT, S_MEDIUM); add(L, K_POWER, S_SMALL); add(L, K_TEMP, S_SMALL); add(L, K_RAM, S_SMALL); add(L, K_DISK, S_WIDE);
        }
        else if (n.contains("fit") || n.contains("health") || n.contains("walk")) { add(L, K_STEPS, S_WIDE); add(L, K_WX, S_WIDE); add(L, K_DARK, S_MEDIUM); add(L, K_MOON, S_MEDIUM); }
        else if (n.contains("focus") || n.contains("work")) { if (n.contains("focus")) L.add(new Tile(K_FTIMER, S_WIDE, "25")); add(L, K_CLOCK, S_WIDE); add(L, K_GIGS, S_WIDE); add(L, K_CAL, S_WIDE); add(L, K_HACK, S_MEDIUM); }
        else if (n.contains("tools") || n.contains("cyber")) { add(L, K_HACK, S_MEDIUM); add(L, K_DOC, S_MEDIUM); add(L, K_BD, S_WIDE); }
        else if (n.contains("travel") || n.contains("go") || n.contains("trip")) {
            add(L, K_WX, S_WIDE); add(L, K_MAP, S_MEDIUM); add(L, K_PLACE, S_MEDIUM); add(L, K_THREAT, S_MEDIUM);
            appTiles(L, "com.google.android.apps.maps", "com.waze", "net.osmand", "app.organicmaps", "com.ubercab", "com.bolt.client",
                    "no.ruter.app", "no.entur", "de.hafas.android.db", "de.db.navigator", "com.citymapper.app.release", "com.booking", "com.airbnb.android");
        }
        else add(L, K_CLOCK, S_MEDIUM);
    }

    /** app tiles on the pivots (pref msAppTiles, default off): the notification feed carries the messaging apps instead */
    static boolean appTiles(Context c) { return Prefs.of(c).getInt("msAppTiles", 0) == 1; }

    /** installed apps from the list, as small tiles (at most 8) */
    void appTiles(ArrayList<Tile> L, String... pkgs) {
        if (!appTiles(l)) return;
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

    /** a tile with others stacked under it: the stack shows whichever fits the moment (swipe sideways for the rest) */
    static Tile stack(int kind, int size, int... under) {
        Tile t = new Tile(kind, size, null);
        t.stack = new ArrayList<Tile>();
        for (int k : under) t.stack.add(new Tile(k, size, null));
        return t;
    }

    /** horizon: the sky and the land around you. Few tiles on show, each a stack whose face follows the moment. The
     *  weather, camera, paths and gigs are always there; the land and what flies by by day; the night sky, space
     *  weather and satellite passes after sunset (skyFilter) */
    static final int[][] HORIZON = {
            {K_SKYLINE, S_WIDE, K_WX, K_RAIN, K_SEASON, K_WARN},   // always: the sky over the hills: sun, moon, rain, weather
            {K_RECIPE, S_WIDE, K_ASSIGN, K_METER},                 // always: the camera: the light now, this week's theme, a meter
            {K_PATHS, S_WIDE, K_TRAIL},                            // always: where you went
            {K_GIG, S_MEDIUM},                                     // always
            {K_PEAKS, S_MEDIUM, K_FLOOR},                          // day: the hills in view
            {K_PLANE, S_MEDIUM},                                   // day: what flies over
            {K_EXPLORE, S_LARGE},                                  // day: new ground
            {K_DRIFT, S_WIDE, K_STORY},                            // day: where to go
            {K_DARK, S_MEDIUM, K_MOON, K_METEOR, K_CLOUD},         // night: the dark, the moon, meteors, cloud
            {K_ISS, S_MEDIUM, K_CSS, K_TRAIN},                     // night: satellite passes
            {K_AURORA, S_WIDE, K_BZ, K_WIND, K_XRAY}};             // night: space weather

    static void horizon(ArrayList<Tile> L) {
        L.clear();
        for (int[] h : HORIZON) {
            if (h.length == 2) { L.add(h[0] == K_EXPLORE ? new Tile(h[0], h[1], null) : stack(h[0], h[1])); continue; }
            L.add(stack(h[0], h[1], java.util.Arrays.copyOfRange(h, 2, h.length)));
        }
    }

    /** a world tile's part of the day, by its face on top: 0 always, 1 day (sun up), 2 night (after sunset) */
    static int dayPart(int kind) {
        switch (kind) {
            case K_PEAKS: case K_FLOOR: case K_EXPLORE: case K_DRIFT: case K_STORY: case K_PLANE: return 1;
            case K_DARK: case K_MOON: case K_METEOR: case K_CLOUD: case K_AURORA: case K_BZ: case K_WIND: case K_XRAY: case K_ISS: case K_CSS: case K_TRAIN: return 2;
            default: return 0;
        }
    }

    /** the sun below the horizon where you are (sunset to sunrise); by the clock (19:00 to 07:00) without a fix */
    static boolean afterSunset() {
        android.location.Location f = Places.fix;
        if (f != null) try { return Astro.pos(Astro.SUN, System.currentTimeMillis(), f.getLatitude(), f.getLongitude())[0] < -0.833; } catch (Throwable ignored) { }
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 19 || h < 7;
    }

    int skyPart = -1;

    /** world shows the always tiles and the day's or the night's; again at sunset and sunrise (not mid-edit) */
    void skyFilter(boolean force) {
        int p = afterSunset() ? 2 : 1;
        if (!force && p == skyPart) return;
        if (!force && grid != null && (grid.dragging != null || grid.ctl != null)) return;
        skyPart = p;
        skyTiles.clear();
        for (Tile t : skyAll) { int q = dayPart(t.kind); if (q == 0 || q == p) skyTiles.add(t); }
        if (!force && grid != null && isSky(page)) { morphAt = SystemClock.uptimeMillis(); grid.layout(grid.getWidth()); grid.requestLayout(); grid.invalidate(); }
    }

    /** world after an edit: the shown tiles in their new order, the other part's tiles where they were */
    void skySave() {
        ArrayList<Tile> out = new ArrayList<Tile>();
        java.util.Iterator<Tile> shown = new ArrayList<Tile>(skyTiles).iterator();
        java.util.HashSet<Tile> vis = new java.util.HashSet<Tile>();
        for (Tile t : skyAll) { int q = dayPart(t.kind); if (q == 0 || q == skyPart) vis.add(t); }
        for (Tile t : skyAll) {
            if (!vis.contains(t)) out.add(t);                         // the other part's: kept in place
            else if (shown.hasNext()) out.add(shown.next());          // a shown slot: the next shown tile, as now arranged
        }
        while (shown.hasNext()) out.add(shown.next());                // added in this edit
        skyAll.clear(); skyAll.addAll(out);
        sp.edit().putString("msSky", flat(skyAll)).apply();
    }

    void buildPages() {
        loadPivots();
        if (!sp.getBoolean("msHorizon", false)) {                  // once: sky becomes horizon (sky plus terrain, in stacks)
            ArrayList<Tile> H = new ArrayList<Tile>(); horizon(H);
            sp.edit().putBoolean("msHorizon", true).putString("msSky", flat(H)).apply();
        }
        if (!sp.getBoolean("msSkyCam", false)) {                   // once: the camera stack joins an existing world
            ArrayList<Tile> W = new ArrayList<Tile>();
            if (parse(sp.getString("msSky", null), W)) {
                boolean has = false; for (Tile t : W) if (t.kind == K_RECIPE || (t.stack != null && t.stack.size() > 0 && t.stack.get(0).kind == K_ASSIGN)) has = true;
                if (!has) { W.add(stack(K_RECIPE, S_WIDE, K_ASSIGN, K_METER)); sp.edit().putString("msSky", flat(W)).apply(); }
            }
            sp.edit().putBoolean("msSkyCam", true).apply();
        }
        if (!sp.getBoolean("msSkyDN", false)) {                    // once: world in day, night and always stacks; your own tiles kept at the end
            ArrayList<Tile> W = new ArrayList<Tile>(), H = new ArrayList<Tile>(); horizon(H);
            java.util.HashSet<Integer> ks = new java.util.HashSet<Integer>();
            for (Tile t : H) { ks.add(t.kind); if (t.stack != null) for (Tile u : t.stack) ks.add(u.kind); }
            if (parse(sp.getString("msSky", null), W)) for (Tile t : W) {
                boolean known = ks.contains(t.kind) && t.kind != K_APP;
                if (t.stack != null) for (Tile u : t.stack) if (ks.contains(u.kind) && u.kind != K_APP) known = true;
                if (!known) H.add(t);
            }
            sp.edit().putBoolean("msSkyDN", true).putString("msSky", flat(H)).apply();
        }
        skyAll.clear();
        if (!parse(sp.getString("msSky", null), skyAll)) horizon(skyAll);
        skyFilter(true);
        sysTiles.clear();
        if (parse(sp.getString("msSys", null), sysTiles)) { sysShortcuts(); return; }
        add(sysTiles, K_BATT, S_MEDIUM); add(sysTiles, K_POWER, S_SMALL); add(sysTiles, K_TEMP, S_SMALL); add(sysTiles, K_RAM, S_SMALL);
        add(sysTiles, K_DISK, S_SMALL); add(sysTiles, K_NET, S_WIDE); add(sysTiles, K_BT, S_MEDIUM); add(sysTiles, K_UP, S_SMALL);
        add(sysTiles, K_STEPS, S_SMALL); add(sysTiles, K_OS, S_SMALL);
        sysShortcuts();
    }

    /** once: insights and paths at the top of the sys sheet (swipe right on now, one tap) */
    void sysShortcuts() {
        if (sp.getBoolean("msSysIP", false)) return;
        sp.edit().putBoolean("msSysIP", true).apply();
        // (the sys sheet draws its own readouts: insights and paths are links at its top, see Sys.onDraw)
    }


    /** "kind,size,key;..." into L; false if there is nothing stored */
    boolean parse(String s, ArrayList<Tile> L) {
        if (s == null || s.length() == 0) return false;
        for (String e : s.split(";")) { Tile t = decode(e); if (t != null && t.kind != K_THERM) L.add(t); }   // the thermal tile is gone: Android gave it nothing to show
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
        else if (isSky(page)) skySave();
        else sp.edit().putString("msSys", flat(cur())).apply();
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
        if (offset != 0) learnt(l, "hintN_swipe");                       // a pivot reached by dragging, not by tapping its name
        final int dir = pg > page ? 1 : -1;
        final float w = view.getWidth() > 0 ? view.getWidth() : l.getResources().getDisplayMetrics().widthPixels;
        final android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(1.8f);
        long dur = Math.max(180, Math.round(320 * (1 - Math.abs(offset) / w)));
        // panorama: the page being left and the one arriving are both drawn live by the grid, side by side, moving as one
        // strip from where the finger let go (no snapshot, no second view); nothing glows, so the slide draws only the tiles
        grid.leaving = new ArrayList<Tile>(cur());
        grid.slideDir = dir; grid.slideW = w; grid.slideFrom = offset; grid.slideP = 0;
        grid.decFrom = SystemClock.uptimeMillis();                 // the arriving pivot's text decodes in
        page = pg;
        MetroFx.both(grid, MetroFx.SWEEP);
        glowPivots();
        hintText();
        labelHeader(true);
        refresh();
        Metro.decode(sub, sub.getText(), 80);                       // the line under the names decodes too
        scroll.smoothScrollTo(0, 0);
        grid.animate().cancel();
        tileLook();                                                // a fade cut short ends at the tiles' level
        grid.setTranslationX(0);
        if (slideAnim != null) slideAnim.cancel();
        slideAnim = android.animation.ValueAnimator.ofFloat(0, 1);
        slideAnim.setDuration(dur);
        slideAnim.setInterpolator(dec);
        slideAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator a) { grid.slideP = (Float) a.getAnimatedValue(); grid.invalidate(); }
        });
        slideAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { grid.leaving = null; grid.slideP = 1; grid.invalidate(); compass(startOn && has(K_MAP)); }   // the compass after the slide: registering it stalled the first frame
        });
        slideAnim.start();
    }

    android.animation.ValueAnimator slideAnim;

    /** header position for a page */
    float headTx(int pg) { return 0; }                        // the header stays put (where the current name always sat): its names decode instead

    /** finger tracking: the content follows the drag; past the last page it only stretches a little */
    void drag(float dx) {
        if (dx > 0 && page == P_START) { sysProgress(dx / sysWidth()); return; }   // the sys sheet follows the finger
        boolean edge = dx < 0 && page == lastPage();
        float d = edge ? dx * 0.3f : dx;
        grid.setTranslationX(d);
    }

    /** every pivot's tiles: 70 %, in quiet hours too */
    static float tileAlpha() { return 0.7f; }
    /** The grid's own alpha: text and figures at full strength; only the tiles' fills and edges take
     *  tileAlpha (fillK), so the map shows through the tiles but not through their words (all of a tile was 70 %). */
    static float gridAlpha() { return 1f; }
    static float fillK() { return tileAlpha() / gridAlpha(); }
    static int mulA(int col, float k) { return (Math.round(((col >>> 24) & 0xFF) * k) << 24) | (col & 0xFFFFFF); }
    void tileLook() { if (grid != null) grid.setAlpha(gridAlpha()); }

    void springBack() {
        android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(2f);
        grid.animate().translationX(0).setDuration(220).setInterpolator(dec).start();
    }

    /** the footer's gesture hint goes once both gestures it teaches have been used 8 times each (its row then goes to the tiles) */
    static void learnt(Context c, String key) {                    // key: hintN_swipe or hintN_panel
        android.content.SharedPreferences p = Prefs.of(c);
        int n = p.getInt(key, 0);
        if (n < 8) p.edit().putInt(key, n + 1).apply();
    }

    static boolean hintLearnt(Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        return p.getInt("hintN_swipe", 0) >= 8 && p.getInt("hintN_panel", 0) >= 8;
    }

    void hintText() {
        if (hint == null) return;
        tileLook();
        hint.setVisibility(hintLearnt(l) ? View.GONE : View.VISIBLE);
        if (page == P_SYS) hint.setText("\u2190 start   \u21e3 panel");
        else hint.setText((page < lastPage() ? "\u2190 " : "") + "\u2192 " + (page == P_START ? "sys" : "") + "   \u21e3 panel");   // only the pivot you're on is named
        paintTabs();
    }

    void glowPivots() {
        paintTabs();                                               // the strip follows the page
        boolean cy = sp.getBoolean("msCyber", true);
        for (int i = 0; i < pivots.length; i++) {
            if (pivots[i] == null) continue;
            pivots[i].setTextColor(i == page ? Metro.TEXT : Metro.LINE);
            if (i == page && cy) pivots[i].setShadowLayer(3 * dp, 0, 0, Metro.accent(0x66)); else pivots[i].setShadowLayer(0, 0, 0, 0);
        }
    }

    /** header position for the active pivot (the pivot before it peeks in from the left) */
    /** the pivot titles: sys · start · sky · the user's own */
    /** a pivot's name as shown: start is "now", sky is "world" (the sky and the land around you) */
    String label(int p) { String n = pivotName(p); return "start".equals(n) ? "now" : "sky".equals(n) ? "world" : n; }

    TextView title;                                                // the one name in the header: the pivot you're on

    /** the header: only the current pivot's name; on a switch it decodes into the next one's */
    void fillHeader() {
        head.removeAllViews();
        head.setTranslationX(headTx(page));
        title = l.ctv(label(page), Metro.TITLE, Metro.TEXT, MetroShade.condL);
        title.setLetterSpacing(-0.02f);
        title.setSingleLine(true);
        title.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (page == P_START) peek(); } });   // on now: a peek an hour ahead
        title.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { v.performHapticFeedback(0); menus.startMenu(); return true; } });   // the pivot's own menu
        head.addView(title);
        labelHeader(false);
    }

    void labelHeader(boolean animate) {
        for (int i = 0; i < pivots.length; i++) pivots[i] = null;
        if (title == null) return;
        String t = label(page);
        title.setContentDescription(t);
        if (animate && !t.contentEquals(title.getText())) Metro.decode(title, t, 0); else { Metro.cancelDecode(title); title.setText(t); }
        if (page >= 0 && page < pivots.length) pivots[page] = title;
        glowPivots();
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
        head.setTranslationX(headTx(page));
    }
    boolean loaded;

    static volatile MetroStart self;
    Topo.Home topoBg;                                              // the terrain, faint, behind the tiles

    /** The map's own view, under the tiles. It used to be the background of the whole start view, which every scroll
     *  step redrew so the map could fade as the tiles pass over it (Topo.Home.draw was 9.7 % of the main thread on
     *  339). Now the fade is this view's alpha (mapFade), and the map is redrawn only when it changes (topoTick, the
     *  reveal). No overlapping rendering: the alpha applies to each draw instead of an offscreen copy of the screen. */
    static final class MapLayer extends View {
        MapLayer(Context c) { super(c); }
        @Override public boolean hasOverlappingRendering() { return false; }
    }
    MapLayer mapView;

    /** the map's strength for how far start is scrolled (Topo.homeDim) and how far it is revealed */
    void mapFade() { if (mapView != null) mapView.setAlpha(1 - 0.7f * Math.max(0, Math.min(1, Topo.homeDim)) * (1 - Topo.reveal)); }

    boolean revealing, mapLatched; android.animation.ValueAnimator revealAnim;

    /** the gesture action "Show the map": the tiles fade away until the next touch */
    void showMap() { if (!sp.getBoolean("msTopoHome", true) || page == P_SYS) return; revealMap(true); mapLatched = true; }

    static float spread(MotionEvent e) { return e.getPointerCount() < 2 ? 0 : (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }

    /** hold empty space on start: everything on it fades away and the terrain shows at full strength; let go to bring
     *  it back (the parallax-and-decode pair is for changes of page; this is a look behind) */
    void revealMap(final boolean on) {
        if (on == revealing) return;
        revealing = on;
        if (grid != null) grid.getParent().requestDisallowInterceptTouchEvent(on);
        if (revealAnim != null) revealAnim.cancel();
        revealAnim = android.animation.ValueAnimator.ofFloat(Topo.reveal, on ? 1f : 0f);
        revealAnim.setDuration(on ? 260 : 200);
        revealAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        revealAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(android.animation.ValueAnimator a) {
            float v = (Float) a.getAnimatedValue();
            Topo.reveal = v;
            for (int i = 0; i < view.getChildCount(); i++) if (view.getChildAt(i) != mapView) view.getChildAt(i).setAlpha(1 - v);
            mapFade();
            if (mapView != null) mapView.invalidate();
        } });
        revealAnim.start();
    }
    /** while start shows: its background redrawn 4 times a second when something on the map moves */
    long topoSig;
    final Runnable topoTick = new Runnable() { public void run() {
        if (view == null) return;
        if (view.getWindowVisibility() != View.VISIBLE) return;    // home not on screen (another app, screen off): the loop
                                                                   // stops until the window shows again (the listener at
                                                                   // view.post below); it used to wake the main thread every
                                                                   // second all day
        boolean on = view.isShown() && sp.getBoolean("msTopoHome", true);
        int mv = on ? Topo.moving() : 0;                         // 2: a walk recording, 1: only your position
        long sig = (Tracker.rec == null ? -1 : Tracker.rec.size()) * 31L + (Places.fix == null ? 0 : Places.fix.getTime());
        if (mv > 0 && mapView != null && sig != topoSig) { topoSig = sig; mapView.invalidate(); }   // redrawn only when the walk grew or the fix moved
        view.postDelayed(this, mv == 2 ? 1000 : 10000);               // a walk recording draws itself once a second; a position alone every ten
    } };                              // the start screen, for the now page's rules (to-dos)

    MetroStart(HudLauncher launcher) {
        self = this;
        l = launcher;
        sp = l.sp;
        dp = l.dp;
        TileFaces.feedFilter = sp.getInt("fdFilter", 0);
        sd = l.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(l);
        if (!sp.getBoolean("msStateSet", false))                   // 344: colour means state; once, then the setting is yours
            sp.edit().putBoolean("msStateSet", true).putInt("msTileMode", 3).apply();

        view = new FrameLayout(l);
        view.setBackgroundColor(0xFF000000);
        mapView = new MapLayer(l);                                // the map behind everything, in its own view (see MapLayer)
        mapView.setBackground(topoBg != null ? topoBg : (topoBg = new Topo.Home(l)));
        view.addView(mapView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        view.post(topoTick);                                      // the map's moving parts
        view.post(tickerRun);
        view.getViewTreeObserver().addOnWindowVisibilityChangeListener(new android.view.ViewTreeObserver.OnWindowVisibilityChangeListener() {
            public void onWindowVisibilityChanged(int v) { if (v == View.VISIBLE) { view.removeCallbacks(topoTick); view.post(topoTick); view.removeCallbacks(tickerRun); view.post(tickerRun); } }
        });
        view.setFitsSystemWindows(true);

        scroll = new StartScroll(l);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final LinearLayout col = new LinearLayout(l);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), 0, px(16), px(128));                  // room for the footer (hint, app bar), set to its height once laid out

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
        sub.setPadding(0, px(4), 0, px(4));
        LinearLayout subRow = new LinearLayout(l);                 // the readout, and the phone's condition at its right end
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        subRow.addView(sub, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cond = l.tv("", 11, Metro.DIM);
        cond.setPadding(px(8), px(4), 0, px(4));
        cond.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); showCondition(); } });
        subRow.addView(cond);
        col.addView(subRow);
        ticker = l.tv("", 11, Metro.SUB);                          // one line cycling through what is next (the ticker)
        ticker.setSingleLine(true); ticker.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ticker.setPadding(0, 0, 0, px(4));
        ticker.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tickerOpen(); } });
        col.addView(ticker);
        sector = new SectorBar(l);
        col.addView(sector, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(26)));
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
        int hs = sp.getInt("homeStyle", HOME_TIMELINE);
        if (hs != HOME_CLASSIC) try {                              // the timeline or the terminal in place of the pivots' header and grid
            homeBox = hs == HOME_TERMINAL ? HomeTerminal.make(this) : hs == HOME_DIAL ? (homeView = new HomeDial(this)) : (homeView = new HomeTimeline(this));
            col.addView(homeBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            head.setVisibility(View.GONE); ((View) tabStrip.getParent()).setVisibility(View.GONE); gridBox.setVisibility(View.GONE);
            subRow.setPadding(0, px(26), 0, 0);                    // below the level bar (the pivots' big title used to be there)
            homeNew = true; page = P_START;
        } catch (Throwable t) { homeNew = false; homeView = null; if (homeBox != null) col.removeView(homeBox); homeBox = null; }   // anything wrong: the pivots as they were
        homeL = new android.content.SharedPreferences.OnSharedPreferenceChangeListener() { public void onSharedPreferenceChanged(android.content.SharedPreferences s, String k) {
            if ("homeStyle".equals(k)) l.runOnUiThread(new Runnable() { public void run() { try { l.recreate(); } catch (Throwable ignored) { } } });   // the new style takes over
        } };
        sp.registerOnSharedPreferenceChangeListener(homeL);
        scroll.addView(col);
        if (homeNew && homeView != null) view.post(new Runnable() { public void run() { homeView.scrollToNow(); } });
        view.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- bottom: hint and the round "all apps" arrow, over a fade to black
        // ---- footer, within thumb reach: the hint, then the search bar and the round "all apps" arrow, over a fade to black
        LinearLayout foot = new LinearLayout(l);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.BOTTOM);
        foot.setPadding(px(16), px(18), px(16), px(6));
        foot.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() { public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
            int b = in.getSystemWindowInsetBottom();                 // the navigation bar, or the gesture handle's strip
            if (Build.VERSION.SDK_INT >= 29) b = Math.max(b, in.getMandatorySystemGestureInsets().bottom);   // the strip where a swipe up always means home
            v.setPadding(px(16), px(18), px(16), px(6) + b);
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
        foot.addView(tray, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(46)));
        view.addView(foot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        foot.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {   // the last tiles scroll clear of the footer, and no further
            public void onLayoutChange(View v, int a, int b, int c, int d, int e, int f, int g, int h) {
                int pb = v.getHeight() + px(4);
                if (col.getPaddingBottom() != pb) col.setPadding(px(16), 0, px(16), pb);
            }
        });
        netwatch = new Cyber.Netwatch(l);
        view.addView(netwatch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cred = new Cyber.Cred(l);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(px(120), px(18), Gravity.TOP | Gravity.END);
        clp.rightMargin = px(16); clp.topMargin = px(2);
        view.addView(cred, clp);
    }

    Edge tray;

    /** Ask, listening, with what this pivot's tiles show as context */
    void askHere() {
        if (!Ask.on(l)) { Metro.toast(l, "Ask is off: TN-HUD settings \u203a Learning & model \u203a On-device model"); return; }
        Ask.warm(l);
        Brain.pivot(label(page), pivotContext());
        l.startActivity(AskAct.open(l, "listen", null));
    }

    void fillTray() { if (tray != null) tray.invalidate(); }

    /** the bottom edge of start: three buttons (shortcut A, the app list, shortcut B), each a short pill mark with its name
     *  under it; the shortcuts' marks in the app's own colour, the app list's in the accent */
    final class Edge extends View {
        final android.graphics.Paint q = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float x0, y0; boolean held; float show;                    // show: extra label opacity after a tap, fading out
        final Runnable hold = new Runnable() { public void run() {
            int z = zone(x0);
            held = true; performHapticFeedback(0);
            if (z == 1) { askHere(); return; }                    // the app list's mark, held: ask about the pivot you're on
            pickTray(z == 0 ? 0 : 1);
        } };
        Edge() {
            super(l);
            setContentDescription("Left shortcut, all apps, right shortcut. Hold a side to change it; hold the middle to ask about this pivot.");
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
        if (k == K_APP && (!appTiles(l) || t.key == null || app(t.key) == null)) return false;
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
        if (!appTiles(l)) for (java.util.Iterator<Tile> it = tiles.iterator(); it.hasNext(); ) if (it.next().kind == K_APP) it.remove();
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

    /** a split pair on start: two apps that open side by side */
    void pinPair(String ka, String kb) {
        if (frozen()) { Metro.toast(l, "Start is frozen: unfreeze it to pin"); return; }
        tiles.add(new Tile(K_PAIR, S_MEDIUM, enc(ka + "|" + kb)));
        save(); refresh();
    }

    void pin(String key) {
        if (frozen()) { Metro.toast(l, "Start is frozen: unfreeze it to pin"); return; }
        if (!appTiles(l)) { Metro.toast(l, "App tiles are off (Settings \u203a Look \u203a App tiles)"); return; }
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
        if (mapView != null) mapView.setBackground(topoBg != null ? topoBg : (topoBg = new Topo.Home(l)));   // always pure black (a tab's accent colours its glow and highlights only)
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
        if (homeNew) { homeRefresh(HudBus.data); return; }
        int n = tiles.size();
        String model = Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-');
        HudRenderer.Data d = HudBus.data;
        String sky = d == null ? "waiting for the HUD" : (d.wxCity != null ? d.wxCity.replace(" \u00B7 LIVE", "").toLowerCase(Locale.getDefault()) : "no location")
                + (d.swUpd > 0 ? " \u00B7 noaa " + ago(d.wallMs - d.swUpd) : "");
        // one line under every pivot's name: what it is about, as a readout
        String pn = pivotName(page);
        sub.setText(isOwn(page) && pn.equals("ops") ? Ops.opsLine(l, d) : isOwn(page) && cur().isEmpty() ? "no tiles \u00b7 hold the pivot for its menu"
                : isSky(page) ? Ops.skyLine(d) : page == P_SYS ? model + " \u00B7 live" : statusLine());
        fillTray();
        hud(d);
        morph();
        grid.requestLayout();
        grid.invalidate();
        compass(startOn && has(K_MAP));
    }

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
    }

    static String ago(long ms) {
        long m = Math.max(0, ms) / 60000;
        return m < 1 ? "just now" : m < 60 ? m + " min ago" : (m / 60) + " h ago";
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
                if (!cmd.isEmpty()) { setShellCmd(t, cmd); TermuxKit.refresh(l, cmd, 0, grid.faces.redrawSoon); MetroFx.pattern(l, MetroFx.HACK); }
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
            if (pi != null || Shade.clear(i)) Shade.open(l, Shade.pkg(i), Shade.clear(i), pi);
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
        if (ni >= 0 && ni < Link.nIntent.length && Link.nIntent[ni] != null) { try { Shade.open(l, Shade.pkg(ni), Shade.clear(ni), Link.nIntent[ni]); return; } catch (Throwable ignored) { } }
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

    // ---- the group tile: its members, from Groups, with how long ago you were in touch (People.touch), worked out off the main thread
    final java.util.HashMap<String, Object[]> grpCache = new java.util.HashMap<String, Object[]>();   // group to {time, rows}
    boolean grpBusy;

    /** the group's members as {name, "3 D" ago, number, lookup key, "1" when overdue}, overdue first then longest ago; null until first worked out */
    @SuppressWarnings("unchecked")
    ArrayList<String[]> groupMembers(final String group) {
        Object[] e = grpCache.get(group);
        long now = SystemClock.uptimeMillis();
        if ((e == null || now - (Long) e[0] > 5 * 60000L) && !grpBusy) {
            grpBusy = true;
            new Thread(new Runnable() { public void run() {
                ArrayList<String[]> out = Groups.rows(l, group);
                final ArrayList<String[]> fin = out;
                l.runOnUiThread(new Runnable() { public void run() { grpCache.put(group, new Object[]{SystemClock.uptimeMillis(), fin}); grpBusy = false; grid.invalidate(); } });
            } }).start();
        }
        return e == null ? null : (ArrayList<String[]>) e[1];
    }

    /** pick the group a tile shows (a new tile when t is null); the groups are those set in dossiers (Groups) */
    void pickGroup(final Tile t) {
        final ArrayList<String> gs = Groups.all(l);
        if (gs.isEmpty()) { Metro.toast(l, "No groups yet: set them in a dossier"); return; }
        l.glass().list("group", gs.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            String key = enc(gs.get(w));
            if (t != null) t.key = key; else cur().add(new Tile(K_GROUP, S_WIDE, key));
            grpCache.remove(gs.get(w));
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
        long id = People.idOf(l, num);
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

    /** a to-do from search ("remind keys @home"): onto the first checklist tile, wherever it is; false when there is none */
    boolean addTodo(String text) {
        for (Tile t : tiles) if (t.kind == K_CHECK) { ArrayList<String[]> L = checks(t); L.add(new String[]{"0", text}); t.key = enc(joinChecks(L)); save(); return true; }
        for (java.util.Map.Entry<String, ArrayList<Tile>> e : extraTiles.entrySet()) for (Tile t : e.getValue()) if (t.kind == K_CHECK) {
            ArrayList<String[]> L = checks(t); L.add(new String[]{"0", text}); t.key = enc(joinChecks(L));
            sp.edit().putString("msPv_" + e.getKey(), flat(e.getValue())).apply(); return true;
        }
        return false;
    }

    static String joinChecks(ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] x : L) { if (b.length() > 0) b.append('\n'); b.append(x[0]).append('|').append(x[1].replace('\n', ' ')); }
        return b.toString();
    }

    void saveChecks(Tile t, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] x : L) { if (b.length() > 0) b.append('\n'); b.append(x[0]).append('|').append(x[1].replace('\n', ' ')); }
        t.key = enc(b.toString()); saveCur(); grid.invalidate();
    }

    /** a to-do into the free slot: Google Calendar's new-event screen, filled in (it saves to your Google calendar) */
    void blockSlot(String what, long from, long to) {
        Intent i = new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, from).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, to)
                .putExtra(android.provider.CalendarContract.Events.TITLE, what)
                .putExtra(android.provider.CalendarContract.Events.AVAILABILITY, android.provider.CalendarContract.Events.AVAILABILITY_BUSY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { l.startActivity(new Intent(i).setPackage("com.google.android.calendar")); }
        catch (Throwable e) { try { l.startActivity(i); } catch (Throwable ignored) { Metro.toast(l, "No calendar app"); } }
    }

    // ---- voice to-dos and Samsung Notes
    static final int RC_SPEAK = 61, RC_SPEAK_NOTE = 62;
    Tile speakTo;

    void speak(Tile t, boolean note) {
        speakTo = t;
        Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, note ? "A note for Samsung Notes" : "A to-do");
        try { l.startActivityForResult(i, note ? RC_SPEAK_NOTE : RC_SPEAK); } catch (Throwable e) { Metro.toast(l, "No speech recognition on this phone"); }
    }

    /** the recogniser's answer: onto the checklist, or into Samsung Notes */
    void spoken(int rc, Intent data) {
        java.util.ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (r == null || r.isEmpty() || r.get(0).trim().isEmpty()) return;
        String s = r.get(0).trim();
        s = Character.toUpperCase(s.charAt(0)) + s.substring(1);
        if (rc == RC_SPEAK_NOTE) { toNotes(l, s, s); return; }
        if (speakTo == null) return;
        ArrayList<String[]> L = checks(speakTo); L.add(new String[]{"0", s}); saveChecks(speakTo, L);
        Metro.toast(l, "Added: " + s);
    }

    /** text into a new Samsung Notes note (its editor opens with it; back saves); another notes app if it is missing */
    static void toNotes(Context c, String title, String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(new Intent(i).setPackage("com.samsung.android.app.notes")); }
        catch (Throwable e) { try { c.startActivity(Intent.createChooser(i, "Save note").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { } }
    }

    /** pin a tile of this kind to the tab on show (from the tile picker's kinds, or PinAct over adb) */
    static volatile int pendingPin = -1;
    void pinKind(int k) {
        if (has(k)) { Metro.toast(l, kindName(k) + " is already pinned"); return; }
        cur().add(new Tile(k, k == K_PATHS ? S_WIDE : S_MEDIUM, null)); saveCur(); refresh();
        Metro.toast(l, kindName(k) + " pinned");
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
                long[] u = grid.faces.usageOf(a.cn.getPackageName());
                if (u != null && u.length > 0) R.add(new String[]{"TODAY", Ops.MIN(u[0] / 60000)});
                R.add(new String[]{"RARITY", l.rarity(a) + ""});
            }
        } else if (t.kind == K_CLOCK) {
            Calendar k = Calendar.getInstance();
            R.add(new String[]{"WEEK", String.valueOf(k.get(Calendar.WEEK_OF_YEAR))});
            R.add(new String[]{"DAY", k.get(Calendar.DAY_OF_YEAR) + " / " + k.getActualMaximum(Calendar.DAY_OF_YEAR)});
            R.add(new String[]{"ZONE", java.util.TimeZone.getDefault().getID().toUpperCase(Locale.ROOT)});
            java.util.ArrayList<String[]> nerd = Nerd.of(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));   // the minute as a number
            for (String[] nz : nerd) R.add(new String[]{nz[0], nz[1].toUpperCase(Locale.ROOT)});
            if (nerd.isEmpty()) R.add(new String[]{"NUMBER", Nerd.factors(k.get(Calendar.HOUR_OF_DAY) * 100 + k.get(Calendar.MINUTE))});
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
        for (Tile t : cur()) if (t.kind == K_SHELL && Termux.allowed(l)) { TermuxKit.at.remove(shellCmd(t)); TermuxKit.refresh(l, shellCmd(t), 0, grid.faces.redrawSoon); }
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
                if (a != null) l.launch(a, grid, new android.graphics.Rect(Math.round(t.r.left), Math.round(t.r.top), Math.round(t.r.right), Math.round(t.r.bottom)));   // it grows out of the tile
                break;
            }
            case K_CLOCK: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;   // the clock app's alarms (Samsung Clock)
            case K_AURORA: if (page == P_START) setPage(skyPage()); else skyText(t); break;   // start: go to sky; on sky: the readout
            case K_WX: openWeather(); break;
            case K_PHOTOS:
                if (!photos.allowed()) photos.ask();
                else {
                    Intent g = l.getPackageManager().getLaunchIntentForPackage(Postcard.GALLERY);   // Samsung Gallery, else the phone's gallery app
                    startIntent(g != null ? g : Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY));
                }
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
            case K_RAM: case K_UP: case K_OS: startIntent(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)); break;
            case K_ADD: menus.addMenu(); break;
            case K_THREAT: openSys(); break;                       // the details are in the sys sheet
            case K_MAP: {
                HudRenderer.Data d = HudBus.data;
                if (d != null && !Double.isNaN(d.obsLat)) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?z=17", d.obsLat, d.obsLon))));
                else openPkg("com.google.android.apps.maps");
                break;
            }
            case K_GIGS: {
                float y = grid.dy0;
                for (float[] row : grid.faces.gigRows) if (y >= row[0] && y < row[1]) {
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
                TermuxKit.refresh(l, shellCmd(t), 0, grid.faces.redrawSoon);
                grid.invalidate();
                break;
            case K_FEED: {                                        // a filter chip, or the gig under the finger: open it
                for (float[] z : grid.faces.feedChips) if (grid.dx0 >= z[0] && grid.dx0 < z[1] && grid.dy0 >= z[2] && grid.dy0 < z[3]) {
                    TileFaces.feedFilter = (int) z[4]; sp.edit().putInt("fdFilter", (int) z[4]).apply();
                    MetroFx.both(grid, MetroFx.TICK); refresh(); return;
                }
                float y = grid.dy0;
                for (float[] row : grid.faces.feedRows) if (y >= row[0] && y < row[1]) { openNote((int) row[2]); return; }
                break;
            }
            case K_TIMER: timer(t); break;
            case K_FTIMER: {                                      // focus for the minutes set, or end it now
                if (FocusTimer.running(l)) { FocusTimer.finish(l, false); Metro.toast(l, "Focus off"); }
                else if (FocusTimer.start(l, FocusTimer.minutes(t.key))) Metro.toast(l, "Focus until " + Day.hm(FocusTimer.until(l)));
                else { Metro.toast(l, "Allow Do Not Disturb access for TN-HUD"); startIntent(new Intent("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS")); }
                grid.invalidate();
                break;
            }
            case K_SITU: situTap(); break;
            case K_BED: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case K_CODE: {
                String[] cd = Moments.code();
                if (cd != null) {
                    Metro.copySecret(l, cd[0]);
                    Metro.toast(l, "Copied " + cd[0]);
                }
                break;
            }
            case K_PARCEL: {
                int pi = Moments.parcel();
                if (pi < 0) break;
                String pc = Moments.pickupNote(pi) ? Moments.pickup(pi)[0] : null;   // a pickup code: on the clipboard as well
                if (pc != null) { Metro.copySecret(l, pc); Metro.toast(l, "Copied " + pc); }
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
            case K_PATHS: if (sysOpen) closeSys(); startIntent(new Intent(l, TracksAct.class)); break;
            case K_INSIGHT: if (sysOpen) closeSys(); startIntent(new Intent(l, InsightAct.class).putExtra("page", 0)); break;
            case K_PEAKS: case K_SKYLINE: startIntent(new Intent(l, PeakAct.class)); break;
            case K_STORY: { Stories.Story st = Stories.story; if (st != null) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(st.url))); break; }
            case K_EXPLORE: {
                int[] sh = Explore.share(l);
                l.glass().message("Explorer", (sh == null ? "Reading the streets around you\u2026" : sh[0] + " of " + sh[1] + " blocks with streets or paths around here explored (" + Math.round(sh[0] * 100f / Math.max(1, sh[1])) + " %).")
                        + "\nNew today: " + Explore.newToday(l) + ". This week: " + Explore.newThisWeek(l) + ".\nA block is about 150 m; one counts once you've been in it with a good GPS fix.", new String[]{"OK"}, null).show();
                break;
            }
            case K_DRIFT: {
                final java.util.ArrayList<Photo.Spot> W = Photo.walk(l);
                if (W == null || W.isEmpty()) { Metro.toast(l, W == null ? "Still finding the spots" : "No photo spots within 2.5 km"); break; }
                String[] it = new String[W.size() + 1];
                it[0] = "Start the walk in Google Maps";
                for (int i = 0; i < W.size(); i++) { Photo.Spot s = W.get(i); it[i + 1] = s.name + (s.view ? " \u00b7 viewpoint" : "") + (s.photos > 0 ? " \u00b7 " + s.photos + " photos" : ""); }
                l.glass().list("Photo walk", String.format(java.util.Locale.US, "%.1f KM LOOP", Photo.walkKm), it, -1, new Glass.Pick() { public void on(int w) {
                    if (w == 0) Photo.open(l, W);
                    else { Photo.Spot s = W.get(w - 1); startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(java.util.Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", s.lat, s.lon, s.lat, s.lon, android.net.Uri.encode(s.name))))); }
                } }).show();
                break;
            }
            case K_SEASON: { String fl = Season.fogLine(); if (fl != null && Season.fogPeak != null) startIntent(new Intent(l, PeakAct.class)); break; }
            case K_RECIPE: case K_ASSIGN: startIntent(new Intent(l, FujiAct.class)); break;
            case K_METER: startIntent(new Intent(l, MeterAct.class)); break;
            case K_GIG: {
                java.util.ArrayList<Gigs.Gig> G = Gigs.week(l); String[] it = new String[G.size()];
                for (int i = 0; i < it.length; i++) { Gigs.Gig x = G.get(i); it[i] = (x.done ? "\u2713 " : "") + x.text + "  " + Math.round(Math.min(x.have, x.need)) + "/" + Math.round(x.need) + " \u00b7 " + x.xp + " XP"; }
                l.glass().list("Gigs this week", "LEVEL " + Cyber.level(Cyber.xp(l)), it, -1, null).show();
                break;
            }
            case K_SHIFT: startIntent(new Intent(l, InsightAct.class).putExtra("page", 4)); break;
            case K_RAIN: { android.location.Location rf = Places.fix;                 // the radar of whoever measured it
                startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(rf != null && !Sky.germany(rf.getLatitude(), rf.getLongitude()) ? "https://www.yr.no/en" : "https://www.dwd.de/DE/leistungen/radarbild_film/radarbild_film.html"))); break; }
            case K_WINDOW: {                                      // go: record the walk
                if (!Tracker.manual) { Tracker.startManual(l); Metro.toast(l, "Recording the walk: tap the trail tile to end it"); recomposeNow(); }
                else Metro.toast(l, "Already recording");
                break;
            }
            case K_WALKED: startIntent(new Intent(l, TracksAct.class)); break;
            case K_BRIEF: case K_SHUT: Day.done(l, t.kind == K_BRIEF); recomposeNow();          // read: folds away for the day
                if (t.kind == K_SHUT) startIntent(new Intent(l, WindDownAct.class));   // the evening: a minute of breathing, then night mode
                break;
            case K_RECON: {                                       // their dossier (call, text from there); the tile folds for the day
                Bonds.Pick p = Bonds.pick(l);
                Bonds.markDone(l, p);
                if (p != null && p.key != null) People.open(l, android.provider.ContactsContract.Contacts.getLookupUri(0, p.key));
                recomposeNow();
                break;
            }
            case K_VOCAB: startIntent(AskAct.open(l, "vocab", null)); recomposeNow(); break;   // the cards; done for the day once picked
            case K_HOLIDAY: {                                     // the calendar on that day; the tile folds for the day
                Holidays.Off o = Holidays.next(l);
                Holidays.markDone(l);
                if (o != null) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("content://com.android.calendar/time/" + o.start)));
                recomposeNow();
                break;
            }
            case K_SOCIAL: {                                      // block the free evening; the tile folds for the day
                Intent bi = Social.block(l, Social.read(l));
                if (bi != null) startIntent(bi);
                recomposeNow();
                break;
            }
            case K_YEAR: {                                        // the chronicle of that day
                Chronicle.Year y = Chronicle.yearAgo(l);
                Chronicle.markYear(l);
                if (y != null) startIntent(new Intent(l, ChronicleAct.class).putExtra("day", y.day));
                recomposeNow();
                break;
            }
            case K_REPORT: startIntent(new Intent(l, InsightAct.class).putExtra("page", 5)); break;   // read: folds away for the day
            case K_PAIR: {                                        // two apps side by side
                String[] ks = dec(t.key).split("\\|", 2);
                HudLauncher.App a = app(ks[0]), b = ks.length > 1 ? app(ks[1]) : null;
                if (a != null && b != null) l.launchPair(a, b); else Metro.toast(l, "One of the pair isn't installed");
                break;
            }
            case K_WARN: {
                java.util.ArrayList<Object[]> W = Sky.warns; String[] it = new String[W.size()];
                for (int i = 0; i < it.length; i++) it[i] = W.get(i)[0] + " \u00b7 " + W.get(i)[1];
                if (it.length > 0) l.glass().list("Warnings here", "DWD \u00b7 NINA", it, -1, null).show();
                else startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://warnung.bund.de/meldungen")));
                break;
            }
            case K_ENERGY: {
                long[] al = Body.alertness(l);
                java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
                l.glass().message("Alertness", al == null ? "Needs five nights of learnt sleep first." : "A model of a typical day from your learnt bedtime and wake-up (two-process model: sleep pressure and the body clock), not a measurement.\n\nDip around " + hm.format(new java.util.Date(al[1])) + ".\nBest two hours from " + hm.format(new java.util.Date(al[2])) + ".\nDaylight today: " + Body.daylightToday(l) + " min.", new String[]{"OK"}, null).show();
                break;
            }
            case K_FLOOR: l.glass().message("Floor", "Floor " + Body.floor + " (from the barometer, against where it read when you arrived).\nFloors climbed today: " + Body.floorsToday(l) + ".", new String[]{"OK"}, null).show(); break;
            case K_SPEND: {
                Object[] st = sp.getBoolean("mindSpend", true) ? Spend.totals(l) : null;
                if (st != null) {                                          // the week's payments and the week by shop
                    String cu = (String) st[0];
                    java.util.ArrayList<String> it = new java.util.ArrayList<String>();
                    it.add(("TODAY " + Spend.money((Long) st[1], cu) + " \u00b7 MONTH " + Spend.money((Long) st[3], cu)).toUpperCase(java.util.Locale.getDefault()));
                    String f = Spend.facts(l);
                    if (f != null && f.contains("by shop:")) for (String s0 : f.substring(f.indexOf("by shop:") + 8).split(";")) if (!s0.trim().isEmpty()) it.add(s0.trim());
                    it.addAll(Spend.weekLines(l));
                    l.glass().list("This week " + Spend.money((Long) st[2], cu), "FROM PAYMENT NOTIFICATIONS", it.toArray(new String[0]), -1, null).show();
                    break;
                }
                java.util.ArrayList<Money.Pay> P = Money.week(l); Object[] ws = Money.weekSum(l);
                java.util.ArrayList<String> it = new java.util.ArrayList<String>();
                for (Object o : (java.util.ArrayList<?>) ws[1]) it.add(String.valueOf(o).toUpperCase(java.util.Locale.getDefault()));
                java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault());
                for (Money.Pay p : P) it.add(df.format(new java.util.Date(p.at)) + "  " + p.shop + "  " + Money.eur(p.eur));
                l.glass().list("This week " + Money.eur((Float) ws[0]), "FROM PAYMENT NOTIFICATIONS", it.toArray(new String[0]), -1, null).show();
                break;
            }
            case K_SUBS: {
                java.util.ArrayList<Money.Sub> S = Money.subs(l); String[] it = new String[S.size()]; float mo = 0;
                java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault());
                for (int i = 0; i < it.length; i++) { Money.Sub s = S.get(i); it[i] = s.shop + "  " + Money.eur(s.eur) + (s.yearly ? " a year" : "") + "  next " + df.format(new java.util.Date(s.next)); if (!s.yearly) mo += s.eur; }
                l.glass().list("Subscriptions", Money.eur(mo).toUpperCase(java.util.Locale.ROOT) + " A MONTH", it, -1, null).show();
                break;
            }
            case K_PLANE: { Sky.Plane pl = Sky.plane; if (pl != null) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://globe.adsbexchange.com/?icao=" + pl.hex))); break; }
            case K_TRAIL: {                                       // start or end a trail by hand
                if (Tracker.manual) { Tracker.stopManual(l); Metro.toast(l, "Trail saved"); }
                else { Tracker.startManual(l); Metro.toast(l, "Recording the trail: tap again to end it"); }
                recomposeNow();
                break;
            }
            case K_PARK: { double[] pk = Life.parked(); if (pk != null) startIntent(Moments.navigate("car", new double[]{pk[0], pk[1]}, "walk")); break; }
            case K_SNOOP: startIntent(new Intent(l, InsightAct.class).putExtra("page", 1)); break;
            case K_SEC: startIntent(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)); break;   // the phone's security page
            case K_VITALS: openSys(); break;                       // the sys sheet has the detail
            case K_DAYLINE: startIntent(new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build())); break;
            case K_UPDATES: case K_LOOPS: startIntent(new Intent(l, InsightAct.class).putExtra("page", t.kind == K_UPDATES ? 3 : 4)); break;
            case K_TRIP: case K_LOAD: case K_FOCUSWIN: startIntent(new Intent(l, InsightAct.class).putExtra("page", t.kind == K_TRIP ? 2 : 4)); break;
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
                final java.util.ArrayList<String> td = t.kind == K_REMIND ? Flow.reminders : todo();
                final Flow.Slot sl = t.kind == K_SLOT ? Flow.slot(l, td) : null;
                if (!td.isEmpty()) l.glass().list(t.kind == K_REMIND ? "Here: to do" : "Free time: to do", sl == null ? null : "PICK ONE TO BLOCK THE SLOT", td.toArray(new String[0]), -1,
                        sl == null ? null : new Glass.Pick() { public void on(int w) { blockSlot(td.get(w), sl.from, Math.min(sl.to, sl.from + 90 * 60000L)); } }).show();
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
            case K_MISSION: missionTap(t); break;
            case K_GROUP: {                                       // a member: the dossier; the CALL end of the row: a call
                ArrayList<String[]> L = groupMembers(dec(t.key));
                float y = grid.dy0;
                for (float[] row : grid.groupRows) if (row[3] == t.r.top && y >= row[0] && y < row[1]) {
                    int i = (int) row[2];
                    if (L == null || i >= L.size()) return;
                    String[] m = L.get(i);
                    if (grid.dx0 > t.r.right - 56 * dp && !m[2].isEmpty()) {
                        boolean can = l.checkSelfPermission("android.permission.CALL_PHONE") == 0;
                        startIntent(new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(m[2]))));
                    } else People.open(l, android.provider.ContactsContract.Contacts.getLookupUri(0, m[3]));
                    return;
                }
                if (L == null || L.isEmpty()) pickGroup(t);
                break;
            }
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
    boolean scanning, scanTouch, mapTouch; float spread0;

    final class StartScroll extends ScrollView {
        float x0, y0; boolean atTop, hTrack; long t0;
        StartScroll(Context c) { super(c); }
        /** panorama motion: the big header and its sub line scroll at about half the speed of the tiles */
        @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
            super.onScrollChanged(x, y, ox, oy);
            float py = y * 0.45f;
            Topo.homeDim = y / (float) Math.max(1, getHeight());   // the map fades as the tiles scroll over it
            mapFade();                                            // the map fades by its view's alpha, not redrawn
            if (grid != null) grid.scrolled();                    // tiles coming into view are drawn
            if (head != null) head.setTranslationY(py);
            sub.setTranslationY(py * 0.8f);
        }
        final Runnable scanOn = new Runnable() { public void run() { scanning = true; MetroFx.both(grid, MetroFx.SHEET); grid.invalidate(); } };
        float holdX, holdY;
        /** the new homes' "hold empty space": the map at full strength for as long as you hold */
        final Runnable hold = new Runnable() { public void run() {
            if (!homeNew || homeView == null || revealing || homeBusy || !sp.getBoolean("msTopoHome", true)) return;
            int[] b = new int[2];
            homeView.getLocationOnScreen(b);
            if (homeView.emptyAt(holdX - b[0], holdY - b[1])) { performHapticFeedback(0); revealMap(true); }
        } };
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int act = e.getActionMasked();
            if (homeNew) {
                if (revealing && !mapLatched) { if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) revealMap(false); return true; }
                if (act == MotionEvent.ACTION_DOWN) { holdX = e.getRawX(); holdY = e.getRawY(); removeCallbacks(hold); postDelayed(hold, ViewConfiguration.getLongPressTimeout()); }
                else if (act == MotionEvent.ACTION_MOVE && Math.hypot(e.getRawX() - holdX, e.getRawY() - holdY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(hold);
                else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) removeCallbacks(hold);
            }
            if (mapLatched) {                                       // the map shown by a gesture: a touch brings the tiles back
                if (act == MotionEvent.ACTION_DOWN) { mapLatched = false; revealMap(false); }
                return true;
            }
            // two fingers on start: held still for a moment, the scanner; spread apart, the map (the tiles fade until you lift)
            if (act == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && grid.dragging == null) {
                MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                hTrack = false; scanTouch = true; mapTouch = false; spread0 = spread(e); postDelayed(scanOn, 350);
                return true;
            }
            if (scanTouch) {
                if (act == MotionEvent.ACTION_MOVE && !scanning && !mapTouch && e.getPointerCount() >= 2 && spread(e) - spread0 > 48 * dp
                        && sp.getBoolean("msTopoHome", true)) {
                    removeCallbacks(scanOn); mapTouch = true; revealMap(true);
                }
                if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    scanTouch = false; removeCallbacks(scanOn);
                    if (scanning) { scanning = false; grid.invalidate(); }
                    if (mapTouch) { mapTouch = false; revealMap(false); }
                }
                return true;
            }
            if (act == MotionEvent.ACTION_DOWN) {
                x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); atTop = getScrollY() == 0; hTrack = false;
            }
            else if (act == MotionEvent.ACTION_MOVE && grid.dragging == null && grid.ctl == null && grid.stackT == null && !homeBusy) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                if (!hTrack && !(homeNew && dx < 0) && Math.abs(dx) > ViewConfiguration.get(getContext()).getScaledTouchSlop() * 1.5f && Math.abs(dx) > 1.6f * Math.abs(dy)) {   // the new home: a leftward swipe is its own (clear a card)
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
                if (dx < 0) { if (!homeNew && page < lastPage()) setPage(page + 1, grid.getTranslationX()); else springBack(); }   // start -> sky -> yours (the app list has its own button)
                else if (page > P_START) setPage(page - 1, grid.getTranslationX());                   // sky -> start
                return true;
            }
            else if (act == MotionEvent.ACTION_UP) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                String g = null;
                if (atTop && dy > 120 * dp && dy > 1.4f * Math.abs(dx))
                    g = x0 > getResources().getDisplayMetrics().widthPixels * 0.6f ? Gestures.DOWN_RIGHT : Gestures.DOWN_LEFT;
                boolean left = !homeNew && dx < -110 * dp && Math.abs(dx) > 1.6f * Math.abs(dy), right = dx > 110 * dp && Math.abs(dx) > 1.6f * Math.abs(dy);
                if (grid.dragging != null || grid.ctl != null || grid.stackT != null || homeBusy) return super.dispatchTouchEvent(e);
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
            if (glow && grid.cyber()) p.setShadowLayer(2.5f * dp, 0, 0, (col & 0xFFFFFF) | 0x55000000);   // a tight halo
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

        String logLast = ""; int logN; long logAt; boolean logBusy;

        /** the LOG row's newest line and today's count, read off the main thread at most every 20 seconds */
        void logRefresh() {
            long now = SystemClock.uptimeMillis();
            if (logBusy || now - logAt < 20000) return;
            logBusy = true; logAt = now;
            new Thread(new Runnable() { public void run() {
                final ArrayList<String> L = Incidents.lines(l, 1);
                final int n = Incidents.today(l);
                post(new Runnable() { public void run() { logLast = L.isEmpty() ? "" : L.get(0); logN = n; logBusy = false; invalidate(); } });
            } }).start();
        }

        String gb(double b) { return b >= 1e9 ? String.format(Locale.US, "%.1f G", b / 1073741824.0) : String.format(Locale.US, "%.0f M", b / 1048576.0); }
        /** Memory row of the sys sheet, tapped: ends the cached and background processes of the installed apps (Shizuku: Android's own
         *  `am kill-all`; else killBackgroundProcesses per app). What an app keeps in the foreground, a running service or the
         *  music playing stays. The toast says how much came free a moment later. */
        void clearMemory() {
            final android.app.ActivityManager am = (android.app.ActivityManager) l.getSystemService(Context.ACTIVITY_SERVICE);
            final android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            final long before = mi.availMem;
            final java.util.ArrayList<String> pk = new java.util.ArrayList<String>();
            for (HudLauncher.App a : l.apps) {
                String p = a.cn.getPackageName();
                if (!p.startsWith("com.tokyonight.hud") && !p.equals(Link.mPkg) && !pk.contains(p)) pk.add(p);
            }
            MetroFx.both(this, MetroFx.TICK);
            new Thread(new Runnable() { public void run() {
                if (Priv.ready()) Priv.run("am kill-all");
                else for (String p : pk) { try { am.killBackgroundProcesses(p); } catch (Throwable ignored) { } }
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                am.getMemoryInfo(mi);
                final long got = mi.availMem - before, now = mi.availMem;
                l.runOnUiThread(new Runnable() { public void run() {
                    Metro.toast(l, got > 50L * 1048576 ? "memory cleared: " + gb(got) + " freed, " + gb(now) + " free" : "memory: " + gb(now) + " free, nothing more to clear");
                    invalidate();
                } });
            } }).start();
        }
        String rate(float bps) { return bps >= 1e6f ? String.format(Locale.US, "%.1f MB/s", bps / 1e6f) : String.format(Locale.US, "%.0f kB/s", bps / 1e3f); }
        String dur(long ms) { return Ops.dur(ms); }                // one form everywhere (Ops.min)

        /** the largest size up to sz (sp) at which s fits in width w: values never run into the meters */
        float fit(String s, float sz, float w) {
            p.setTypeface(MetroShade.light);
            while (sz > 12) { p.setTextSize(sp(sz)); if (p.measureText(s) <= w) break; sz -= 1; }
            return sz;
        }

        void row(Canvas c, float top, int kind, String label, String value, String sub, float frac, int col, float[] spk) {
            float x = 20 * dp, w = getWidth() - 40 * dp, h = 66 * dp;
            rowY.add(new float[]{top, top + h, kind});
            txt(c, label, x, top + 16 * dp, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
            txt(c, dec(value), x, top + 16 * dp + sp(26), fit(value, 24, frac >= 0 ? w * 0.52f - 10 * dp : w), MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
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
            txt(c, "sys", 18 * dp, top + sp(48), Metro.TITLE, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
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
                row(c, y, K_RAM, "MEMORY", d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) : "--", d.ramAvail >= 0 ? gb(d.ramAvail) + " free \u00b7 tap: clear" : "",
                        d.ramPct / 100f, d.ramPct > 85 ? Metro.RED : 0xFF7AA2F7, null); y += 66 * dp;
                row(c, y, K_DISK, "STORAGE", gb(d.free) + " free", "of " + gb(d.total), d.total > 0 ? 1f - d.free / (float) d.total : 0, Metro.PURPLE, null); y += 66 * dp;
                // network: sparkline of download speed
                String net = d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT) + (d.carrier != null ? " \u00B7 " + d.carrier.toLowerCase(Locale.getDefault()) : "") + (d.vpn ? " \u00B7 vpn" : "");
                rowY.add(new float[]{y, y + 66 * dp, K_NET});
                txt(c, "NETWORK", 20 * dp, y + 16 * dp, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
                long[] nt = Ops.netToday(l);                         // and the data used today
                txt(c, "\u2193 " + rate(d.rxBps) + "  \u2191 " + rate(d.txBps) + (nt == null ? "" : " \u00b7 today " + Ops.bytes(nt[0] + nt[1]).toLowerCase(Locale.ROOT)), getWidth() - 20 * dp, y + 16 * dp, 10, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
                txt(c, dec(net), 20 * dp, y + 16 * dp + sp(26), fit(net, 20, (getWidth() - 40 * dp) * 0.52f - 10 * dp), MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
                spark(c, 20 * dp + (getWidth() - 40 * dp) * 0.52f, y + 26 * dp, (getWidth() - 40 * dp) * 0.48f, 22 * dp, d.hRx, d.hLen, d.hHead, Metro.ACCENT);
                p.setColor(0xFF15161E); c.drawRect(20 * dp, y + 66 * dp - 1, getWidth() - 20 * dp, y + 66 * dp, p);
                y += 66 * dp;
                String bt = d.btN > 0 ? d.btN + (d.btN == 1 ? " device" : " devices") : (d.btState != null && d.btState.toLowerCase(Locale.ROOT).contains("off") ? "off" : "none");
                String btSub = d.btN > 0 && d.btName[0] != null ? d.btName[0].toLowerCase(Locale.getDefault()) + (d.btLvl[0] >= 0 ? " " + d.btLvl[0] + "%" : "") : "";
                row(c, y, K_BT, "BLUETOOTH", bt, btSub, d.btN > 0 && d.btLvl[0] >= 0 ? d.btLvl[0] / 100f : -1, 0xFF7AA2F7, null); y += 66 * dp;
                row(c, y, K_UP, "UPTIME", d.uptimeMs > 0 ? dur(d.uptimeMs) : "--", d.unlocks + " unlocks \u00B7 " + (d.steps < 0 ? "--" : d.steps) + " steps", -1, 0, null); y += 66 * dp;
                String os = d.os == null ? "--" : d.os.toLowerCase(Locale.ROOT).replace("android ", "android ");
                row(c, y, K_OS, "SYSTEM", os, d.patch != null ? "patch " + d.patch : "", -1, 0, null); y += 66 * dp;
                // security posture (Ops): the open issues, or secure and what is in force; tap: the phone's security page
                Ops.Sec sec = Ops.security(l, d);
                int ni = sec.issues.size();
                row(c, y, K_SEC, "SECURITY", ni == 0 ? "secure" : ni + (ni == 1 ? " open issue" : " open issues"),
                        (ni == 0 ? android.text.TextUtils.join(" \u00b7 ", sec.fine) : sec.issues.get(0) + (ni > 1 ? " +" + (ni - 1) : "")).toLowerCase(Locale.ROOT),
                        -1, 0, null); y += 66 * dp;
                logRefresh();
                row(c, y, K_LOG, "LOG", logLast.isEmpty() ? "--" : logLast, logN + " today", -1, 0, null); y += 66 * dp;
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
                            } else if (k == K_RAM) clearMemory();
                            else if (k == K_LOG) showLog();
                            else if (k == K_DISK || k == K_NET || k == K_BATT || k == K_POWER || k == K_UP || k == K_BT) sysMenu(k);
                            else tap(new Tile(k, S_SMALL, null));
                            break;
                        }
                    return true;
                }
                default: return true;
            }
        }
    }

    // ---- the header's condition, the ticker and the sectors (Condition, Incidents)
    int[] sectorN = new int[0], sectorWorst = new int[0];          // per pivot: tiles that want a look, and the worst state among them
    long sectorAt;
    int tickN, tickWhat;
    final ArrayList<Object[]> tickItems = new ArrayList<Object[]>();

    ArrayList<Tile> tilesOf(int p) {
        if (isOwn(p)) { ArrayList<Tile> L = extraTiles.get(pivotName(p)); return L == null ? new ArrayList<Tile>() : L; }
        return p == P_START ? nowTiles : isSky(p) ? skyTiles : sysTiles;
    }

    /** the new home's refresh: the date under the title, the header's condition and ticker, and the content itself */
    void homeRefresh(HudRenderer.Data d) {
        String ds = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date()).toUpperCase(Locale.UK);
        sub.setText(ds + (d == null || d.wxCity == null ? "" : " \u00b7 " + d.wxCity.replace(" \u00B7 LIVE", "").toUpperCase(Locale.getDefault())));
        fillTray();
        hud(d);
        if (homeView != null) homeView.refresh(false);
    }

    /** the condition at the right of the readout, and the sector counts (at most every eight seconds) */
    void hud(HudRenderer.Data d) {
        if (cond != null) {
            Condition.State s = Condition.of(l, d);
            String ct = "COND " + s.level + " \u00b7 " + Condition.WORD[s.level];
            if (!ct.contentEquals(cond.getText())) { cond.setText(ct); cond.setTextColor(Condition.colour(s.level)); }    // a setText relays out the row: only when it changed
        }
        if (ticker != null && sp.getBoolean("msTicker", true) && ticker.getVisibility() != View.VISIBLE) { view.removeCallbacks(tickerRun); view.post(tickerRun); }   // switched back on
        long now = SystemClock.uptimeMillis();
        if (homeNew) {                                            // the bar names the views, each with how many things want a look
            if (sector != null) {
                if (sector.getVisibility() != View.VISIBLE) sector.setVisibility(View.VISIBLE);
                if (now - sectorAt > 8000) {
                    sectorAt = now;
                    int[] nb = new int[HomeViews.NAMES.length];
                    for (int i = 0; i < nb.length; i++) nb[i] = HomeViews.badge(l, d, i);
                    if (!java.util.Arrays.equals(nb, homeBadge)) { homeBadge = nb; sector.invalidate(); }
                }
            }
            return;
        }
        if (sector != null && grid != null && now - sectorAt > 8000) {
            sectorAt = now;
            int n = pivotNames.size();
            int[] cn = new int[n], cw = new int[n];
            for (int p = 0; p < n; p++) for (Tile t : tilesOf(p)) { int st = grid.state(t); if (st > 0) { cn[p]++; cw[p] = Math.max(cw[p], st); } }
            sector.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
            if (!java.util.Arrays.equals(cn, sectorN) || !java.util.Arrays.equals(cw, sectorWorst)) { sectorN = cn; sectorWorst = cw; sector.invalidate(); }
        }
    }

    void showCondition() {
        Condition.State s = Condition.of(l, HudBus.data);
        ArrayList<String> rows = new ArrayList<String>(s.why);
        if (rows.isEmpty()) rows.add("nothing needs a look");
        l.glass().list("condition " + s.level + " \u00b7 " + Condition.WORD[s.level].toLowerCase(Locale.ROOT), rows.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { } }).show();
    }

    /** the ticker line: one thing at a time every five seconds, only while start is on screen */
    final Runnable tickerRun = new Runnable() { public void run() {
        if (view == null || ticker == null || view.getWindowVisibility() != View.VISIBLE) return;      // not on screen: stops until the window shows again
        if (!sp.getBoolean("msTicker", true)) { ticker.setVisibility(View.GONE); return; }
        ticker.setVisibility(View.VISIBLE);
        tickerStep();
        view.postDelayed(this, 5000);
    } };

    void tickerStep() {
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis();
        tickItems.clear();
        if (d != null && d.calN > 0 && d.calB[0] > now) tickItems.add(new Object[]{"NEXT " + Day.hm(d.calB[0]) + " " + (d.calT[0] == null ? "" : d.calT[0]) + " \u00b7 IN " + Ops.dur(d.calB[0] - now).toUpperCase(Locale.ROOT), 0});
        if (Sky.rain != null && Sky.rain[0] > now) tickItems.add(new Object[]{"RAIN IN " + Ops.dur(Sky.rain[0] - now).toUpperCase(Locale.ROOT), 1});
        int w = Ops.waiting().size();
        if (w > 0) tickItems.add(new Object[]{w + (w == 1 ? " CHAT WAITING" : " CHATS WAITING"), 2});
        if (d != null) {
            if (d.charging) tickItems.add(new Object[]{"CHARGING " + d.battery + "%" + (d.fullInMs > 0 ? " \u00b7 FULL IN " + Ops.dur(d.fullInMs).toUpperCase(Locale.ROOT) : ""), 3});
            else if (d.battery <= 40) tickItems.add(new Object[]{"CELL " + d.battery + "%", 3});
        }
        Condition.State s = Condition.of(l, d);
        if (s.level < 5 && !s.why.isEmpty()) tickItems.add(new Object[]{"CONDITION " + s.level + " " + Condition.WORD[s.level] + " \u00b7 " + s.why.get(0), 4});
        if (d != null && d.wxCity != null && !Float.isNaN(d.wxTemp)) tickItems.add(new Object[]{"SKY " + Math.round(d.wxTemp) + "\u00b0 " + d.wxCity.replace(" \u00b7 LIVE", "").toUpperCase(Locale.getDefault()), 5});
        if (tickItems.isEmpty()) tickItems.add(new Object[]{"ALL QUIET", 6});
        tickN = (tickN + 1) % tickItems.size();
        Object[] it = tickItems.get(tickN);
        tickWhat = (Integer) it[1];
        Metro.decode(ticker, (String) it[0], 0);
    }

    /** the ticker tapped: what it shows, opened */
    void tickerOpen() {
        switch (tickWhat) {
            case 0: startIntent(new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build())); break;
            case 1: case 5: setPage(skyPage()); break;
            case 2: { int p = pivotNames.indexOf("ops"); if (p >= 0) setPage(p); else tickerStep(); break; }
            case 3: setPage(P_SYS); break;
            case 4: showCondition(); break;
            default: tickerStep();
        }
    }

    /** the sectors: every pivot numbered ("01 SYS 02 NOW 2"), the count after a name being its tiles that want a look (red when one is an alert); tap to go */
    final class SectorBar extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<float[]> zones = new ArrayList<float[]>();
        SectorBar(Context c) { super(c); p.setTypeface(l.mono); }

        @Override protected void onDraw(Canvas c) {
            zones.clear();
            p.setTextSize(10 * sd);
            float x = 0, y = getHeight() * 0.62f;
            if (homeNew) {                                         // the new homes: their views, numbered, the one showing bright; a tap switches
                int cur = HomeViews.of(l);
                for (int i = 0; i < HomeViews.NAMES.length; i++) {
                    String s = String.format(Locale.US, "%02d ", i + 1) + HomeViews.NAMES[i];
                    int n = i < homeBadge.length ? homeBadge[i] : 0;
                    float w = p.measureText(s), cw = n > 0 ? p.measureText(" " + n) : 0;
                    if (x + w + cw > getWidth()) break;
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(i == cur ? Metro.ACCENT : Metro.DIM); c.drawText(s, x, y, p);
                    if (n > 0) { p.setColor(i == HomeViews.OPS || i == HomeViews.WORLD ? Metro.RED : Metro.ACCENT); c.drawText(" " + n, x + w, y, p); }
                    if (i == cur) { p.setColor(Metro.ACCENT); c.drawRect(x, y + 4 * dp, x + w, y + 5 * dp, p); }
                    zones.add(new float[]{x, x + w + cw + 10 * dp, i});
                    x += w + cw + 18 * dp;
                }
                return;
            }
            for (int i = 0; i < pivotNames.size(); i++) {
                String nm = label(i).toUpperCase(Locale.getDefault());
                if (nm.length() > 6) nm = nm.substring(0, 6);
                int n = i < sectorN.length ? sectorN[i] : 0, worst = i < sectorWorst.length ? sectorWorst[i] : 0;
                String s = String.format(Locale.US, "%02d ", i + 1) + nm;
                float w = p.measureText(s), cw = n > 0 ? p.measureText(" " + n) : 0;
                if (x + w + cw > getWidth()) break;
                p.setStyle(Paint.Style.FILL);
                p.setColor(i == page ? Metro.ACCENT : Metro.DIM); c.drawText(s, x, y, p);
                if (n > 0) { p.setColor(worst >= 2 ? Metro.RED : Metro.ACCENT); c.drawText(" " + n, x + w, y, p); }
                if (i == page) { p.setColor(Metro.ACCENT); c.drawRect(x, y + 4 * dp, x + w, y + 5 * dp, p); }
                zones.add(new float[]{x, x + w + cw + 10 * dp, i});
                x += w + cw + 18 * dp;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) for (float[] z : zones) if (e.getX() >= z[0] && e.getX() < z[1]) {
                performHapticFeedback(1);
                if (homeNew) setHomeView((int) z[2]);                  // the same home, showing that view
                else setPage((int) z[2]);
            }
            return true;
        }
    }

    /** the sys sheet's LOG row tapped: the newest incidents and today's calls */
    void showLog() {
        ArrayList<String> L = Incidents.lines(l, 40);
        if (L.isEmpty()) L.add("nothing logged yet");
        l.glass().list("incident log", L.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { } }).show();
    }

    /** the objectives tile tapped: a task done or open again, an event in the calendar */
    void missionTap(Tile t) {
        ArrayList<Object[]> M = faces().mission(HudBus.data);
        for (float[] row : grid.faces.missionRows) if (row[3] == t.r.top && grid.dy0 >= row[0] && grid.dy0 < row[1]) {
            int i = (int) row[2];
            if (i >= M.size()) return;
            Object[] m = M.get(i);
            int type = (Integer) m[3];
            if (type == 0) {
                ArrayList<String[]> G = gigs(); int gi = (Integer) m[4];
                if (gi < G.size()) { boolean was = "1".equals(G.get(gi)[0]); G.get(gi)[0] = was ? "0" : "1"; saveGigs(G); if (!was) MetroFx.pattern(l, MetroFx.GIG); grid.invalidate(); }
            } else if (type == 1) startIntent(new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build()));
            else Metro.toast(l, String.valueOf(m[1]));
            return;
        }
    }

    TileFaces faces() { return grid.faces; }

    /** a sys row tapped: what can be done about it on the spot (storage: clear caches; network: Private DNS, the panel, VPN settings;
     *  battery and power: battery saver, battery usage). Without Shizuku or the secure-settings grant, Android's own page opens. */
    void sysMenu(final int k) {
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        String title;
        if (k == K_DISK) {
            title = "storage";
            items.add("clear caches"); acts.add(new Runnable() { public void run() { clearCaches(); } });
            items.add("storage settings"); acts.add(new Runnable() { public void run() { startIntent(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); } });
        } else if (k == K_NET) {
            title = "network";
            final String host = android.provider.Settings.Global.getString(l.getContentResolver(), "private_dns_specifier");
            final boolean dns = "hostname".equals(android.provider.Settings.Global.getString(l.getContentResolver(), "private_dns_mode"));
            if (host != null && !host.isEmpty()) { items.add("private dns " + (dns ? "off" : "on") + " \u00b7 " + host); acts.add(new Runnable() { public void run() {
                String to = dns ? "off" : "hostname";
                if (Toggles.canSecure(l)) android.provider.Settings.Global.putString(l.getContentResolver(), "private_dns_mode", to);
                else if (Priv.ready()) Priv.runAsync("settings put global private_dns_mode " + to, null);
                else { startIntent(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)); return; }
                Metro.toast(l, "Private DNS " + (dns ? "off" : "on"));
            } }); }
            items.add("internet panel"); acts.add(new Runnable() { public void run() { startIntent(new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")); } });
            items.add("vpn settings"); acts.add(new Runnable() { public void run() { startIntent(new Intent("android.settings.VPN_SETTINGS")); } });
        } else if (k == K_UP) {
            title = "uptime";
            items.add("restart"); acts.add(new Runnable() { public void run() { power("restart the phone?", "svc power reboot"); } });
            items.add("power off"); acts.add(new Runnable() { public void run() { power("power the phone off?", "svc power shutdown"); } });
            items.add("steps \u00b7 health"); acts.add(new Runnable() { public void run() {
                if (byPkg("com.sec.android.app.shealth") != null) openPkg("com.sec.android.app.shealth");
                else startIntent(new Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"));
            } });
            items.add("device info"); acts.add(new Runnable() { public void run() { startIntent(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)); } });
        } else if (k == K_BT) {
            title = "bluetooth";
            final boolean on = android.provider.Settings.Global.getInt(l.getContentResolver(), "bluetooth_on", 0) == 1;
            items.add("bluetooth " + (on ? "off" : "on")); acts.add(new Runnable() { public void run() {
                if (Priv.ready()) { Priv.runAsync("svc bluetooth " + (on ? "disable" : "enable"), null); Metro.toast(l, "Bluetooth " + (on ? "off" : "on")); }
                else startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));   // Android won't let an app switch it
            } });
            items.add("bluetooth settings"); acts.add(new Runnable() { public void run() { startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); } });
        } else {
            title = "battery";
            final boolean on = Toggles.saver(l);
            items.add("battery saver " + (on ? "off" : "on")); acts.add(new Runnable() { public void run() {
                if (Toggles.canSecure(l)) Toggles.setSaver(l, !on);
                else if (Priv.ready()) Priv.runAsync("settings put global low_power " + (on ? 0 : 1), null);
                else { startIntent(new Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)); return; }
                Metro.toast(l, "Battery saver " + (on ? "off" : "on"));
            } });
            items.add("battery usage"); acts.add(new Runnable() { public void run() { startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); } });
        }
        l.glass().list(title, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    /** restart or power off: asked first, and only with Shizuku (a shell command; an app can't do it itself) */
    void power(String ask, final String cmd) {
        if (!Priv.ready()) { Metro.toast(l, "Needs Shizuku"); return; }
        l.glass().list(ask, new String[]{"yes", "cancel"}, -1, new Glass.Pick() { public void on(int w) { if (w == 0) Priv.runAsync(cmd, null); } }).show();
    }

    /** storage: with Shizuku `pm trim-caches` asks Android for the space back (every app's cache that can go); else Android's own
     *  clear-caches dialog. The toast says how much came free. */
    void clearCaches() {
        if (!Priv.ready()) { startIntent(new Intent("android.os.storage.action.CLEAR_APP_CACHE")); return; }
        final String dir = android.os.Environment.getDataDirectory().getPath();
        final long before = new android.os.StatFs(dir).getAvailableBytes();
        Metro.toast(l, "Clearing caches\u2026");
        Priv.runAsync("pm trim-caches 999G", new Runnable() { public void run() {
            final long got = new android.os.StatFs(dir).getAvailableBytes() - before;
            l.runOnUiThread(new Runnable() { public void run() { Metro.toast(l, got > 1048576 ? "Caches cleared: " + String.format(Locale.US, "%.0f", got / 1048576.0) + " MB freed" : "Caches were already small"); } });
        } });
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
                if (Build.VERSION.SDK_INT >= 29) return l.getContentResolver().loadThumbnail(u, new android.util.Size(size, size), null);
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
        final TileFaces faces = new TileFaces(this);           // the tiles' faces (TileFaces)
        MetroStart ms() { return MetroStart.this; }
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
        final ArrayList<float[]> groupRows = new ArrayList<float[]>();   // group tile rows: {top, bottom, index, tile top}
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
            if (t == null) { invalidate(); revealMap(true); return; }   // hold empty space: the map, for as long as you hold
            if (t.kind == K_SITU) { invalidate(); return; }               // the situation tile can't be moved or pinned
            if (t.kind == K_ADD) { invalidate(); menus.addMenu(); return; }
            if (frozen() || t.guest || page == P_START) { invalidate(); menus.tileMenu(t); return; }   // "now" isn't arranged by hand: hold for its menu   // a suggestion can't be dragged: hold for "Pin here"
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

        /** The grid is always drawn at the tiles' alpha (tileLook: 0.7 at every hour). With overlapping rendering
         *  Android draws the whole grid into an offscreen layer and blends that, on every frame anything moves: in a
         *  profile on 330 that layer took 56 % of the render thread (tile text and paths redrawn into it, glyphs and
         *  masks uploaded each time). Applying the alpha to each draw instead looks the same except where a tile's text
         *  overlaps its own fill, which then shows the map behind a little more. */
        @Override public boolean hasOverlappingRendering() { return false; }

        /** lays the tiles out row by row, each at the first free spot that fits it (4 columns) */
        void layout(float width) {
            boolean compact = sp.getBoolean("msCompact", true);   // compact: tighter gaps, rows 80 % as tall as wide
            gap = (compact ? 5 : 8) * dp;
            cell = (width - 3 * gap) / 4;
            rowH = compact ? cell * 0.8f : cell;
            ArrayList<boolean[]> occ = new ArrayList<boolean[]>();
            ArrayList<Tile> all = new ArrayList<Tile>(shown());
            // (the situation is the "now" page's hero tile, from Compose)
            if (editable()) all.add(add);
            rowsN = 0;
            for (Tile t : all) {                                  // a tile with nothing to report shrinks (not on now, not while arranging)
                t.collapsed = page != P_START && dragging == null && t.kind != K_ADD && Ops.empty(l, t.kind);
                t.rowsFor = t.kind == K_FEED ? feedRows(TileFaces.feedCards(), rowH, gap) : 0;   // the feed grows with its cards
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

        /** rows of the grid that n feed cards need (the face's header and 50 dp a card), at least two, at most eight; 0 for none */
        int feedRows(int n, float rowH, float gap) {
            if (n == 0) return 0;
            float need = (12 + 18 + 50 * n + 6) * dp;
            int r = 2;
            while (r < 8 && r * rowH + (r - 1) * gap < need) r++;
            return r;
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
            if (revealing) {                                       // showing the map: let go to bring the tiles back
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) revealMap(false);
                return true;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dx0 = e.getX(); dy0 = e.getY(); longFired = false; downAt = SystemClock.uptimeMillis();
                    pressed = at(dx0, dy0);
                    ctl = null; ctlMoved = false; feedKey = null; grpSwipe = null;
                    if (pressed != null && !pressed.back && !inCorner(pressed, dx0, dy0)) {
                        if (pressed.kind == K_TIMER) { ctl = pressed; ctlV0 = timerMin(pressed); }
                        if (pressed.kind == K_FTIMER && !FocusTimer.running(l)) { ctl = pressed; ctlV0 = FocusTimer.minutes(pressed.key); }
                        else if (pressed.kind == K_MUSIC && Link.mediaActive() && Link.mDur > 0 && pressed.size != S_SMALL && dy0 > pressed.r.bottom - pressed.r.height() * 0.3f) ctl = pressed;
                        if (ctl != null) getParent().requestDisallowInterceptTouchEvent(true);
                        else if (pressed.faces() > 1) { stackT = pressed; getParent().requestDisallowInterceptTouchEvent(true); }   // a stack: sideways swipes are its own
                        else if (pressed.kind == K_GROUP) {                                // a member of a group: a swipe right messages them
                            ArrayList<String[]> gm = groupMembers(dec(pressed.key));
                            for (float[] row : groupRows) if (row[3] == pressed.r.top && dy0 >= row[0] && dy0 < row[1] && gm != null && (int) row[2] < gm.size()) grpSwipe = gm.get((int) row[2]);
                        }
                        else if (pressed.kind == K_FEED) {                                 // a card of the feed: a sideways swipe clears it
                            for (float[] row : faces.feedRows) if (dy0 >= row[0] && dy0 < row[1] && (int) row[2] < Link.nKey.length) feedKey = Link.nKey[(int) row[2]];
                        }
                    }
                    invalidate();
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragging != null) { dragTo(e.getX(), e.getY()); return true; }
                    if ((feedKey != null || grpSwipe != null) && Math.abs(e.getX() - dx0) > ViewConfiguration.get(getContext()).getScaledTouchSlop() && Math.abs(e.getX() - dx0) > Math.abs(e.getY() - dy0)) {
                        removeCallbacks(longPress); if (pressed != null) { pressed = null; invalidate(); } return true;       // a swipe on a card: not a tap or a hold
                    }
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
                        } else if (ctl.kind == K_FTIMER) {             // focus: five minutes per 14 dp
                            int m = Math.max(5, Math.min(180, ctlV0 + 5 * Math.round(dx / (14 * dp))));
                            if (m != FocusTimer.minutes(ctl.key)) { ctl.key = String.valueOf(m); performHapticFeedback(1); }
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
                        if (dragMoved) saveCur(); else menus.tileMenu(dt);
                        return true;
                    }
                    if (grpSwipe != null) {                                                 // a member swiped right: a message to them
                        String[] gm = grpSwipe; grpSwipe = null;
                        float sx = e.getX() - dx0, sy = e.getY() - dy0;
                        if (!longFired && sx > 60 * dp && sx > 1.5f * Math.abs(sy)) {
                            pressed = null; invalidate();
                            if (gm[2].isEmpty()) Metro.toast(l, gm[0] + " has no number");
                            else { MetroFx.both(this, MetroFx.TICK); startIntent(new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(gm[2])))); }
                            return true;
                        }
                    }
                    if (feedKey != null) {                                                  // a card swiped sideways: cleared
                        String fk = feedKey; feedKey = null;
                        float sx = e.getX() - dx0, sy = e.getY() - dy0;
                        if (!longFired && Math.abs(sx) > 60 * dp && Math.abs(sx) > 1.5f * Math.abs(sy)) {
                            pressed = null;
                            for (int i = 0; i < Link.nKey.length; i++) if (Link.nKey[i].equals(fk)) {
                                if (i < Link.nClear.length && Link.nClear[i]) { Link.send(l, "dismiss", fk, 0); MetroFx.both(this, MetroFx.TICK); }
                                else Metro.toast(l, "That one can't be cleared");
                                break;
                            }
                            invalidate();
                            return true;
                        }
                    }
                    if (stackT != null) {
                        Tile st = stackT; stackT = null;
                        float sx = e.getX() - dx0, sy = e.getY() - dy0;
                        if (!longFired && Math.abs(sx) > 40 * dp && Math.abs(sx) > 1.5f * Math.abs(sy)) { removeCallbacks(longPress); pressed = null; cycle(st, sx < 0 ? 1 : -1); return true; }
                    }
                    if (ctl != null && ctlMoved) {
                        Tile c0 = ctl; ctl = null;
                        if (c0.kind == K_TIMER || c0.kind == K_FTIMER) { if (c0.orig != null) c0.orig.key = c0.key; saveCur(); }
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
                    if (ctl != null && (ctl.kind == K_TIMER || ctl.kind == K_FTIMER) && ctlMoved) saveCur();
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
            if (mode == 3) {                                       // state: neutral, the accent when it wants a look, red on an alert
                int st = state(t);
                // the edge stays a clear outline when nothing is up: DIM, not the hairline LINE (which vanished over the map)
                return new int[]{Metro.EMPTY_BG, Metro.TEXT, st == 2 ? Metro.RED : st == 1 ? Metro.ACCENT : Metro.DIM};
            }
            if (mode == 1) return dark ? new int[]{Metro.EMPTY_BG, Metro.TEXT, Metro.LINE} : new int[]{Metro.EMPTY_BG, MetroIcons.lum(base) > 0.3f ? base : Metro.TEXT, base};
            if (mode == 2) {
                boolean hero = t.kind == K_CLOCK || t.kind == K_AURORA || (t.kind == K_APP && t.size != S_SMALL);
                return hero ? new int[]{Metro.ACCENT, 0xFF000000, Metro.ACCENT} : new int[]{Metro.TILE_BG, Metro.TEXT, Metro.LINE};
            }
            return dark ? new int[]{Metro.TILE_BG, Metro.TEXT, Metro.LINE} : new int[]{base, t.kind == K_APP ? MetroIcons.on(base) : 0xFF000000, base};
        }

        /** A tile's state for the State colours: 2 an alert (a security issue, an app sensing in the background, a severe
         *  weather warning, the battery at 15 % or less), 1 wants a look (unread, someone waiting, a warning, rain coming,
         *  an event within 30 minutes, the battery at 30 % or less), 0 nothing to act on. */
        int state(Tile t) {
            HudRenderer.Data d = HudBus.data;
            long now = System.currentTimeMillis();
            try {
                switch (t.kind) {
                    case K_SEC: return Ops.security(l, d).issues.isEmpty() ? 0 : 2;
                    case K_SNOOP: return Privacy.snooping(l).isEmpty() ? 0 : 2;
                    case K_WARN: { java.util.ArrayList<Object[]> W = Sky.warns; return W == null || W.isEmpty() ? 0 : (Integer) W.get(0)[2] >= 3 ? 2 : 1; }
                    case K_BATT: return d == null || d.charging ? 0 : d.battery <= 15 ? 2 : d.battery <= 30 ? 1 : 0;
                    case K_UNANS: case K_CHAT: return Ops.waiting().isEmpty() ? 0 : 1;
                    case K_RAIN: case K_DRY: return Sky.rain != null && Sky.rain[0] - now < 3600000L ? 1 : 0;
                    case K_CAL: return d != null && d.calN > 0 && d.calB[0] > now && d.calB[0] - now < 30 * 60000L ? 1 : 0;
                    case K_APP: {
                        HudLauncher.App a = app(t.key);
                        return a != null && !a.work && Link.badge(a.cn.getPackageName()) > 0 ? 1 : 0;
                    }
                    default: return 0;
                }
            } catch (Throwable e) { return 0; }
        }

        int baseColour(Tile t) {
            switch (t.kind) {
                case K_CLOCK: return 0xFF7AA2F7;
                case K_AURORA: return 0xFFBB9AF7;
                case K_CAL: return 0xFFFF9E64;
                case K_MUSIC: return Palette.tile(l, artColour());   // the playing album's colour, in the palette
                case K_PHOTOS: return 0;
                case K_RECIPE: case K_ASSIGN: case K_METER: return 0xFFE0AF68;
                case K_SEC: return 0xFFF7768E; case K_VITALS: return 0xFF9ECE6A; case K_DAYLINE: return 0xFF7DCFFF;
                case K_SYS: return 0;
                case K_WIND: return 0xFF7DCFFF; case K_BZ: return 0xFF9ECE6A; case K_CLOUD: return 0xFF565F89; case K_XRAY: return 0xFFFF9E64;
                case K_DARK: return 0xFF3D59A1; case K_MOON: return 0xFFC0CAF5; case K_METEOR: return 0xFFE0AF68; case K_ISS: return 0xFF7DCFFF;
                case K_CSS: return 0xFF7AA2F7; case K_TRAIN: return 0; case K_WX: return 0xFF7AA2F7;
                case K_BATT: return 0xFF9ECE6A; case K_POWER: return 0xFF7DCFFF; case K_TEMP: return 0xFFFF9E64; case K_RAM: return 0xFF7AA2F7;
                case K_DISK: return 0xFFBB9AF7; case K_NET: return 0xFF7DCFFF; case K_BT: return 0xFF7AA2F7; case K_UP: return 0;
                case K_STEPS: return 0xFF9ECE6A; case K_OS: return 0;
                default: {
                    HudLauncher.App a = app(t.key);
                    if (a == null) return 0;
                    MetroIcons.Art art = l.metroArt(a);
                    return Palette.tile(l, art != null ? art.colour : MetroIcons.colour(l, a.cn.getPackageName()));   // the app's icon colour, in the palette (msTilePal)
                }
            }
        }

        /** Night City detail over a tile: an edge strip in the text colour (the data tag is ncTag); no scanlines, so type stays sharp */
        void ncDecor(Canvas c, Tile t, int fg, int bg) {
            RectF r = t.r;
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
        /** pref msTileStyle: 0 Metro (square), 1 Night City (chamfered corner and a notch, data tag, edge strip) */
        boolean nc() { look(); return ncF; }

        // the look's switches, asked many times per tile per frame: read from the settings at most every 250 ms
        boolean ncF, glitchF, cyberF; long lookAt;
        void look() {
            long up = SystemClock.uptimeMillis();
            if (lookAt != 0 && up - lookAt < 250) return;
            lookAt = up;
            ncF = sp.getInt("msTileStyle", 1) == 1; glitchF = sp.getBoolean("msGlitch", true); cyberF = sp.getBoolean("msCyber", true);
        }

        /** where the bottom-left notch ends, from the tile's left edge */
        float notchEnd(Tile t, RectF r) { return Math.min(r.width() * 0.3f, 28 * dp) + 6 * dp; }

        String tagText(Tile t) {
            String cls = t.kind == K_APP ? "APP" : t.kind == K_MAP ? "NAV" : t.kind >= K_BATT && t.kind < K_HACK ? "SYS" : t.kind >= K_WIND && t.kind < K_BATT ? "SKY"
                    : t.kind >= K_HACK ? "NET" : "CORE";
            int h = Math.abs((t.kind * 31 + (t.key == null ? 0 : t.key.hashCode())) % 0xFFFF);
            String hx = Integer.toHexString(h).toUpperCase(Locale.ROOT);
            return cls + " " + "0000".substring(Math.min(4, hx.length())) + hx;   // %04X without a Formatter per frame
        }

        /** the data tag's left edge (it ends 14 dp from the tile's right edge) */
        float tagLeft(Tile t) {
            p.setTypeface(MetroShade.condS); p.setTextSize(9.5f * sd);
            return t.r.right - 14 * dp - p.measureText(tagText(t)) - 10 * dp;
        }

        /** A tile's outline. The tile's own rect gets a Path kept on the tile and rebuilt only when the rect or the look
         *  changes: Night City's notched outline is concave, so the GPU can't fill it directly and Skia draws it on the CPU
         *  into a mask and uploads that; a path rebuilt every frame is new to Skia every frame, so that happened for every
         *  tile on every frame (on 332, 12 % of the render thread uploading and 17 % of the app's samples rasterising). A
         *  kept path keeps its id, and Skia reuses the mask. */
        Path shape(Tile t, RectF r) {
            if (r != t.r || t == add) return shape0(t, r);
            boolean n = nc();
            if (t.shp != null && t.shpNc == n && t.shpR.equals(r)) return t.shp;
            Path b = shape0(t, r);
            t.shp = new Path(b);                                   // a new object: a changed path never shares a cached mask
            t.shpR.set(r); t.shpNc = n;
            return t.shp;
        }

        Path shape0(Tile t, RectF r) {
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

        /**
         * Tiles slide in. A stale "now" starts building first (on the composer thread, so the slide never waits on it);
         * the new page is put in place once the slide has landed (applyNow), never moved about during it, which once
         * froze the columns part-way, overlapping each other.
         */
        void turnstileIn() {
            exitAt = 0;
            long up = SystemClock.uptimeMillis();
            if (getWidth() > 0 && (page == P_START || isOwn(page)) && up - composedAt > (Compose.saving ? 180000 : 60000)) {
                removeCallbacks(recomposeR);
                enterAt = 0;                                      // the last slide is long over: let this build start now
                try { recompose(); } catch (Throwable ignored) { }
            }
            enterAt = Metro.calm(getContext()) ? 0 : SystemClock.uptimeMillis(); decFrom = enterAt; cyberIn();   // reduce motion: no slide
        }

        /** the slide in is still running (the last row lands about 0.55 s after it starts) */
        boolean entering(long up) { return enterAt > 0 && up - enterAt < 650; }
        void turnstileOut() { exitAt = Metro.calm ? 0 : SystemClock.uptimeMillis(); invalidate(); }

        /** applies the tile's motion transform; false when it is fully swung away (nothing to draw) */
        /** A tile drawn once into its own RenderNode with a compositing layer, and that layer reused on the frames where
         *  nothing it shows changed: a pivot sliding, the page scrolling, another tile animating. Every tile's text was
         *  drawn again on every frame (text the largest part of the render thread, 12 %). Recorded again when what it
         *  shows may have changed (sig: the data, the minute, a press, the face, the accent, the page, its place and
         *  size), when it asked to be woken (a countdown's nextWake), while it animates (a decode, a flip: nextWake 0 or
         *  postInvalidateOnAnimation during its recording), and every 2 s at most otherwise. Recorded at its place on
         *  the grid with a margin for what hangs outside it (the data tags). Off below Android 10, while dragging, and
         *  while the words are being read (capture). */
        boolean animReq;
        @Override public void postInvalidateOnAnimation() { animReq = true; super.postInvalidateOnAnimation(); }

        int sig(Tile t, HudRenderer.Data d, long now) {
            Tile o = t.owner();
            int h = System.identityHashCode(d);
            h = h * 31 + (d == null ? 0 : (int) (d.wallMs / 1000));
            h = h * 31 + (int) (now / 60000);
            h = h * 31 + (int) (Link.at / 1000);
            h = h * 31 + (pressed == t ? 1 : 0) + (ctl == t ? 2 : 0) + (lowCells ? 4 : 0) + (t.back ? 8 : 0);
            h = h * 31 + o.face;
            h = h * 31 + Metro.ACCENT;
            h = h * 31 + page * 64 + tab;
            h = h * 31 + Float.floatToIntBits(t.r.left);
            h = h * 31 + Float.floatToIntBits(t.r.top);
            h = h * 31 + Float.floatToIntBits(t.r.right);
            h = h * 31 + Float.floatToIntBits(t.r.bottom);
            h = h * 31 + Float.floatToIntBits(t.conf);
            return h;
        }

        /** the kept tiles let go (home left the screen and Android wants memory back): drawn again on the next frame */
        void dropCache() {
            if (Build.VERSION.SDK_INT < 29) return;
            for (ArrayList<Tile> L : new ArrayList[]{tiles, nowTiles}) for (Tile t : L) {
                if (t.node != null) ((android.graphics.RenderNode) t.node).discardDisplayList();
                t.node = null;
            }
        }

        void drawCached(Canvas c, Tile t, int i, HudRenderer.Data d, long now, long up) {
            if (Build.VERSION.SDK_INT < 29 || !(c instanceof android.graphics.RecordingCanvas) || capture != null || dragging != null || scanning) {
                drawFace(c, t, i, d, now, up); return;
            }
            android.graphics.RenderNode n = (android.graphics.RenderNode) t.node;
            if (t.recAnim) {                                       // animating (a decode, a flip): drawn straight onto the grid
                // each frame; rebuilding its layer every frame cost the render thread the layer and then the blend (on
                // 339, renderLayersImpl was 43 % of it). The frame it stops animating, it is kept again.
                long nw = nextWake; boolean ar = animReq;
                nextWake = Long.MAX_VALUE; animReq = false;
                drawFace(c, t, i, d, now, up);
                long want = nextWake;
                t.recAnim = want <= 16 || animReq;
                t.recSig = 0;                                      // record afresh once it settles
                t.wakeAt = want == Long.MAX_VALUE ? Long.MAX_VALUE : up + want;
                nextWake = Math.min(nw, want); animReq = ar || animReq;
                return;
            }
            int sg = sig(t, d, now);
            boolean stale = n == null || t.recSig != sg || t.recAnim || up >= t.wakeAt || up - t.recAt > 2000;
            if (stale) {
                if (n == null) { n = new android.graphics.RenderNode("tile"); n.setUseCompositingLayer(true, null); t.node = n; }
                float m = 14 * dp;
                int L = (int) Math.floor(t.r.left - m), T = (int) Math.floor(t.r.top - m), R = (int) Math.ceil(t.r.right + m), B = (int) Math.ceil(t.r.bottom + m);
                n.setPosition(L, T, R, B);
                long nw = nextWake; boolean ar = animReq;
                nextWake = Long.MAX_VALUE; animReq = false;
                android.graphics.RecordingCanvas rc = n.beginRecording(R - L, B - T);
                try { rc.translate(-L, -T); drawFace(rc, t, i, d, now, up); }
                finally { n.endRecording(); }
                long want = nextWake;
                t.recAnim = want <= 16 || animReq;
                t.wakeAt = want == Long.MAX_VALUE ? Long.MAX_VALUE : up + want;
                t.recAt = up; t.recSig = sg;
                nextWake = Math.min(nw, want); animReq = ar || animReq;
            } else if (t.wakeAt != Long.MAX_VALUE) nextWake = Math.min(nextWake, Math.max(0, t.wakeAt - up));
            ((android.graphics.RecordingCanvas) c).drawRenderNode(n);
        }

        boolean motion(Canvas c, Tile t, long up) {
            int col = Math.round(t.r.left / (cell + gap)), row = Math.round(t.r.top / (rowH + gap));
            float deg = 0;
            gAmt = 0;
            float W = getWidth() > 0 ? getWidth() : 1080, depth = 0.10f + 0.07f * col;   // parallax: each column a layer further back
            if (exitAt > 0) {                                       // leaving: the tiles slide off left, the far columns faster
                float q = HudLauncher.smooth((up - exitAt - row * 14) / 180f);
                if (q < 1) nextWake = 0; else return false;
                if (q > 0) c.translate(-q * W * depth * 2.2f, 0);
            } else if (enterAt > 0) {                               // arriving: they slide in from the right and settle (the text decodes)
                float q = HudLauncher.smooth((up - enterAt - row * 18) / 300f);
                if (q < 1) nextWake = 0;
                if (q <= 0) return false;
                if (q < 1) c.translate((1 - q) * W * depth * 1.6f, 0);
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
        Tile releasedT; long releasedAt;
        boolean glitchFx() { look(); return glitchF; }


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
            int w = d.wxCode;
            if (w >= 51 && w <= 57) rainNow = 0.4f;
            else if (w == 61 || w == 80) rainNow = 0.6f;
            else if (w == 63 || w == 81) rainNow = 0.8f;
            else if (w == 65 || w == 66 || w == 67 || w == 82 || w >= 95) rainNow = 1f;
            else if ((w >= 71 && w <= 77) || w == 85 || w == 86) { rainNow = w == 75 || w == 86 ? 1f : 0.6f; rainSnow = true; }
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
            band();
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
            if (lowCells) nextWake = Math.min(nextWake, 2300 - up % 2300);

            if (exitAt > 0 && up - exitAt > 900) exitAt = 0;      // the app didn't open: bring the tiles back
            if (isShown()) {
                if (nextWake <= 16) postInvalidateOnAnimation(); else postDelayed(tick, nextWake);
            }
        }

        // ---- cyberpunk layer (pref msCyber, on by default): a soft halo on big type and the active pivot, the sys sheet's neon edge

        boolean cyber() { look(); return cyberF; }

        // ---- pivot slide: progress 0..1 of the strip [leaving | arriving] moving from where the finger let go
        ArrayList<Tile> leaving;
        int slideDir; float slideW, slideFrom, slideP = 1;
        float newX() { return leaving == null ? 0 : (slideDir * slideW + slideFrom) * (1 - slideP); }
        float oldX() { return slideFrom + (-slideDir * slideW - slideFrom) * slideP; }

        void cyberIn() { invalidate(); }                             // neon only: no glitch, no decode (smooth, futuristic)

        // ---- decode (with glitch FX): when a tile's text changes, and as tiles turn in, the new text scrambles
        //      through glyphs and resolves left to right (a decrypt effect); each string is known by tile, place and size
        static final String GLYPHS = "01<>/\\[]{}#$%&*+=?ABCDEF";
        final java.util.HashMap<Long, Object[]> decMap = new java.util.HashMap<Long, Object[]>();
        Tile curTile; long decFrom;
        StringBuilder capture;                                    // set while pivotContext reads the tiles' words

        long decKey;                                              // the string decQ last answered for: its glyphs' seed

        /** how far a tile's string has decoded (0..1) while it scrambles in, else -1; drawn by scrambled() */
        float decQ(String s, float x, float y, float size) {
            if (capture != null && s != null && !s.trim().isEmpty()) capture.append(s.trim()).append(" \u00b7 ");   // pivotContext: the words a tile draws
            if (curTile == null || s == null || s.isEmpty() || s.length() > 48 || !glitchFx()) return -1;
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
            if (q >= 1 || q < 0 || at == 0) return -1;
            nextWake = 0;
            decKey = key;
            return q;
        }

        /** Only the tiles in view are drawn, with a row's margin above and below: the grid is as tall as all its tiles
         *  inside the scroll view, and every redraw (new data, the minute, a decode, a flip) drew the ones scrolled out of
         *  sight too. bandTop / bandBot: the part of the grid the last draw covered; scrolling past it redraws (scrolled),
         *  otherwise scrolling moves what is drawn as before. A tile two screens out of the band lets its layer go. */
        final android.graphics.Rect vis = new android.graphics.Rect();
        float bandTop = Float.NaN, bandBot = Float.NaN;

        void band() {
            float m = rowH + gap;
            if (capture != null || !getLocalVisibleRect(vis)) { bandTop = -Float.MAX_VALUE; bandBot = Float.MAX_VALUE; return; }
            bandTop = vis.top - m; bandBot = vis.bottom + m;
        }

        boolean inBand(Tile t) { return t == dragging || capture != null || Float.isNaN(bandTop) || (t.r.bottom >= bandTop && t.r.top <= bandBot); }

        /** the scroll view moved: redraw when the view reaches past what the last draw covered */
        void scrolled() {
            if (Float.isNaN(bandTop) || !getLocalVisibleRect(vis)) { invalidate(); return; }
            if (vis.top < bandTop + gap || vis.bottom > bandBot - gap) invalidate();
        }

        void drawAll(Canvas c, ArrayList<Tile> L, HudRenderer.Data d, long now, long up) {
            if (false) { int ks = c.save(); if (motion(c, situT, up)) drawTile(c, situT, 0, d, now); c.restoreToCount(ks); }
            float far = Float.isInfinite(bandBot) ? Float.MAX_VALUE : 2 * (bandBot - bandTop);
            for (int i = 0; i < L.size(); i++) {
                Tile t = L.get(i);
                if (t == dragging) continue;                       // drawn last, under the finger
                if (!inBand(t)) {                                  // out of sight: not drawn; far out, its kept layer goes
                    if (t.node != null && (t.r.top > bandBot + far || t.r.bottom < bandTop - far) && Build.VERSION.SDK_INT >= 29) {
                        ((android.graphics.RenderNode) t.node).discardDisplayList(); t.node = null;
                    }
                    continue;
                }
                int k = c.save();
                RectF tgt = null;                                  // auto-arrange: slide and resize from the old spot
                float mv = (up - morphAt) / 480f;
                if (mv < 1) {
                    float e = HudLauncher.smooth(mv);
                    if (t.from != null) { tgt = new RectF(t.r); t.r.set(t.from.left + (tgt.left - t.from.left) * e, t.from.top + (tgt.top - t.from.top) * e, t.from.right + (tgt.right - t.from.right) * e, t.from.bottom + (tgt.bottom - t.from.bottom) * e); }
                    else { c.scale(0.85f + 0.15f * e, 0.85f + 0.15f * e, t.r.centerX(), t.r.centerY()); }   // a visitor grows in
                    nextWake = 0;
                }
                try {
                    if (motion(c, t, up)) { if (tgt == null) drawCached(c, t, i, d, now, up); else drawFace(c, t, i, d, now, up); }
                } finally { if (tgt != null) t.r.set(tgt); }          // a face that fails must not leave the tile at its mid-move spot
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

        /** every tile at the pivots' one level (tileAlpha); on now a learnt guess (conf under 0.9) is marked by a dashed
         *  accent edge, its dashes shorter the less sure it is, not by fading it (pref nwFade) */
        void drawTile(Canvas c, Tile t, int idx, HudRenderer.Data d, long now) {
            drawTile0(c, t, idx, d, now);
            if (t.conf >= 0.9f || page != P_START || !sp.getBoolean("nwFade", true)) return;
            // the dashes as a filled outline, made once per rect, confidence and look: a dash effect applied while drawing
            // made a new path every frame, which Skia rasterised on the CPU and uploaded each time
            boolean n = nc();
            if (t.dash == null || t.dashConf != t.conf || t.dashNc != n || !t.dashR.equals(t.r)) {
                float on = (3 + 7 * Math.max(0, Math.min(1, t.conf))) * dp;
                Paint dp2 = new Paint(Paint.ANTI_ALIAS_FLAG);
                dp2.setStyle(Paint.Style.STROKE); dp2.setStrokeWidth(1.5f * dp);
                dp2.setPathEffect(new DashPathEffect(new float[]{on, 4 * dp}, 0));
                tmp.set(t.r); tmp.inset(dp, dp);
                Path out = new Path();
                dp2.getFillPath(shape(t, tmp), out);
                t.dash = out; t.dashConf = t.conf; t.dashNc = n; t.dashR.set(t.r);
            }
            p.setStyle(Paint.Style.FILL); p.setColor(Palette.alpha(Metro.ACCENT, 0xCC));
            c.drawPath(t.dash, p);
        }

        void drawTile0(Canvas c, Tile t, int idx, HudRenderer.Data d, long now) {
            RectF r = t.r;
            int[] sc = scheme(t, baseColour(t));
            int bg = sc[0], fg = sc[1], bd = sc[2];
            Path sh = shape(t, r);
            curTile = t;
            // no glow around the tiles: it cost a blurred image of every tile on every frame, and made start lag
            p.setStyle(Paint.Style.FILL); p.setColor(mulA(bg, fillK())); c.drawPath(sh, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(mulA(bd, Math.min(1, fillK() + 0.2f))); c.drawPath(sh, p);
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
                case K_MUSIC: faces.music(c, t, fg, now); break;
                case K_PHOTOS: faces.photo(c, t, fg); break;
                case K_SYS: faces.sys(c, t, d, fg); break;
                default:
                    if (t.kind == K_WIDGET) faces.stat(c, t, fg, "", "WIDGET", "loading");   // under the widget's own view
                    else if (t.kind == K_FEED) faces.feedTile(c, t, fg);
                    else if (t.kind == K_SHELL) faces.shellTile(c, t, fg);
                    else if (t.kind == K_THREAT) faces.threatTile(c, t, d, fg);
                    else if (t.kind == K_GIGS) faces.gigsTile(c, t, d, fg);
                    else if (t.kind == K_PLACE) faces.placeTile(c, t, d, fg);
                    else if (t.kind == K_MAP) faces.mapTile(c, t, d, fg);
                    else if (t.kind == K_SEC) faces.secTile(c, t, d, fg);
                    else if (t.kind == K_VITALS) faces.vitalsTile(c, t, d, fg);
                    else if (t.kind == K_DAYLINE) faces.daylineTile(c, t, d, fg, now);
                    else if (t.kind >= K_TIMER) ctlTile(c, t, d, fg, now);
                    else if (t.kind >= K_HACK) faces.cyberTile(c, t, d, fg);
                    else if (t.kind >= K_BATT) faces.sysTile(c, t, d, fg);
                    else if (t.kind >= K_WIND) faces.skyTile(c, t, d, fg, now);
                    else faces.appTile(c, t, fg, bg, idx, now);
                    break;
            }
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
            if (scanning && t != add) faces.scan(c, t, d);
            long up = SystemClock.uptimeMillis();
            long da = t.size == S_SMALL ? 0 : Ops.dataAt(t.kind, d);   // how old the tile's data is, top right (stat faces keep their figure left and their label at the foot): LIVE, 5M, 2H
            if (da > 0) {
                long ag = System.currentTimeMillis() - da;
                bold(c, Ops.age(da, System.currentTimeMillis()), r.right - 8 * dp, r.top + 8 * dp + 8 * sd, 8, ag > 3 * 3600000L ? Metro.ORANGE : dim(fg, 0.55f), Paint.Align.RIGHT);
            }
            sh = shape(t, r);
            if (pressed == t) { p.setStyle(Paint.Style.FILL); p.setColor(0x33FFFFFF); c.drawPath(sh, p); }
            if (lowCells && t != add && slotRnd(t, up / 2300, 3) < 0.22f && up % 2300 < 90) {   // low cells: a dark flicker
                p.setStyle(Paint.Style.FILL); p.setColor(0xB0000000); c.drawPath(sh, p); nextWake = 0;
            }
            curTile = null;
        }

        /** a tile, or the top of its stack: sliding sideways when it was just swiped, with a dot per tile underneath */
        Tile stackT;                                               // the stack under the finger (a sideways swipe cycles it)
        String feedKey;                                            // the feed card under the finger (a sideways swipe clears it)
        String[] grpSwipe;                                         // the group member under the finger (a swipe right messages them)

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
            if (f == null) { faces.stat(c, t, fg, "--", "DEPARTURES", "locating\u2026"); nextWake = Math.min(nextWake, 5000); return; }
            String at = Places.at(l, f);
            java.util.ArrayList<Transit.Dep> cm = Commute.now(l);    // at home before the usual leaving time: the usual stop
            String st = Transit.stop; double stM = Transit.stopM;
            java.util.ArrayList<Transit.Dep> L = Transit.deps;
            if (cm != null && !cm.isEmpty()) { L = cm; st = Commute.stop; stM = -1; }
            else {
            if (at != null && Places.leavingSoon(l) == null) { faces.stat(c, t, fg, "--", "DEPARTURES", "at " + at); return; }   // at home or work only when you usually leave about now
            if (Transit.provider(f.getLatitude(), f.getLongitude()) == Transit.NONE) { faces.stat(c, t, fg, "--", "DEPARTURES", "no planner here"); return; }
            Transit.near(f.getLatitude(), f.getLongitude());
            L = Transit.deps; st = Transit.stop; stM = Transit.stopM;
            }
            if (st == null || L.isEmpty()) {
                String why = Transit.busy ? "asking\u2026" : Transit.note != null ? Transit.note : "no stop within 500 m";
                faces.stat(c, t, fg, "--", Transit.stop != null ? Transit.stop.toUpperCase(Locale.getDefault()) : "DEPARTURES", why + (Transit.busy ? "" : " \u00b7 \u00b1" + Math.round(f.getAccuracy()) + " m"));
                return;
            }
            text(c, fit(st.toUpperCase(Locale.getDefault()) + (stM < 0 ? " \u00b7 COMMUTE" : " \u00b7 " + Math.round(stM) + " M"), 9, mono, w), x, r.top + 16 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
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
            if (con.isEmpty() && miss.isEmpty() && t.size == S_SMALL) { faces.stat(c, t, fg, "0", "DEVICES"); return; }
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
            if (NowFaces.draw(MetroStart.this, this, c, t, d, fg)) return;   // the now page's moment tiles (NowFaces)
            switch (t.kind) {
                case K_SITU: situTile(c, t, d, fg); return;
                case K_JOIN: {                                     // a meeting with a video link, starting now
                    String[] f = MetroStart.dec(t.key).split("\\|", 2);
                    String title = f.length > 1 ? f[1] : "", host = f[0].replaceAll("https?://([^/]+).*", "$1");
                    int mi = -1; if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) if (title.equals(d.calT[i])) mi = i;
                    long m = mi >= 0 ? (d.calB[mi] - System.currentTimeMillis()) / 60000 : 0;
                    text(c, "JOIN", r.left + 12 * dp, r.top + 50 * dp, 40, MetroShade.light, Metro.ACCENT, Paint.Align.LEFT);
                    text(c, fit(title, 16, MetroShade.light, r.width() - 24 * dp), r.left + 12 * dp, r.top + 74 * dp, 16, MetroShade.light, fg, Paint.Align.LEFT);
                    text(c, (m > 0 ? "IN " + Ops.MIN(m) : "NOW") + " \u00b7 " + host.toUpperCase(Locale.ROOT), r.left + 12 * dp, r.bottom - 10 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
                    return;
                }
                case K_CHAT: {                                     // a live conversation: who, and the latest lines
                    int ni = -1; for (int i = 0; i < Link.nKey.length; i++) if (Link.nKey[i].equals(t.key)) ni = i;
                    if (ni < 0) { faces.stat(c, t, fg, "--", "CONVERSATION", "ended"); return; }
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
                case K_FTIMER: {                                   // focus: the minutes to set, or the time left
                    long left = FocusTimer.running(getContext()) ? FocusTimer.until(getContext()) - System.currentTimeMillis() : -1;
                    if (left > 0) {
                        long s = left / 1000;
                        faces.stat(c, t, Metro.ACCENT, String.format(Locale.US, "%d:%02d", s / 60, s % 60), "FOCUS ON \u00b7 TAP TO END", t.size == S_SMALL ? new String[0]
                                : new String[]{"DO NOT DISTURB UNTIL " + Day.hm(FocusTimer.until(getContext())) + (FocusTimer.unlocks(getContext()) > 0 ? " \u00b7 " + FocusTimer.unlocks(getContext()) + " UNLOCK" + (FocusTimer.unlocks(getContext()) == 1 ? "" : "S") : ""),
                                        Places.nowAt != null && !Places.nowAt.isEmpty() ? "THEN " + Places.nowAt.toUpperCase(Locale.getDefault()) + "'S RULES" : "THEN AS BEFORE"});
                        nextWake = Math.min(nextWake, 1000 - System.currentTimeMillis() % 1000);   // the seconds tick
                    } else {
                        int m = FocusTimer.minutes(t.key);
                        faces.stat(c, t, fg, m + "'", ctl == t && ctlMoved ? "DRAG \u00b7 MIN" : "FOCUS \u00b7 MIN", t.size == S_SMALL ? new String[0] : new String[]{FocusTimer.weekLine(getContext()), "TAP STARTS \u00b7 DRAG SETS THE TIME"});
                    }
                    break;
                }
                case K_TIMER: {
                    int m = timerMin(t);
                    faces.stat(c, t, fg, String.valueOf(m), ctl == t && ctlMoved ? "DRAG · MIN" : "TIMER · MIN", t.size == S_SMALL ? new String[0] : new String[]{"TAP STARTS", "DRAG SETS"});
                    break;
                }
                case K_RINGER: {
                    android.media.AudioManager am = (android.media.AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
                    int rm = am == null ? 2 : am.getRingerMode();
                    faces.stat(c, t, fg, rm == 2 ? "♪" : rm == 1 ? "≋" : "Ø", rm == 2 ? "SOUND" : rm == 1 ? "VIBRATE" : "SILENT");
                    break;
                }
                case K_CONTACT: {
                    String[] ct = contact(t);
                    faces.stat(c, t, fg, Metro.sym(ct[0]), ct[0].toUpperCase(Locale.getDefault()), t.size == S_SMALL ? new String[0] : new String[]{ct[1]});
                    text(c, "MSG", r.right - 8 * dp, r.bottom - 8 * dp, 9, mono, Metro.accent(0xCC), Paint.Align.RIGHT);
                    break;
                }
                case K_COUNT: {
                    String[] f = counter(t);
                    faces.stat(c, t, fg, f[1], f[0].toUpperCase(Locale.getDefault()), t.size == S_SMALL ? new String[0] : new String[]{"TAP +1"});
                    break;
                }
                case K_MISSION: faces.missionTile(c, t, d, fg); break;
                case K_GROUP: {
                    for (int i = groupRows.size() - 1; i >= 0; i--) if (groupRows.get(i)[3] == r.top) groupRows.remove(i);
                    String g = dec(t.key);
                    ArrayList<String[]> L = groupMembers(g);
                    float x = r.left + 10 * dp, y = r.top + 8 * dp, rh = 26 * dp;
                    text(c, "GROUP \u00b7 " + g.toUpperCase(Locale.getDefault()) + (L == null ? "" : " \u00b7 " + L.size()), x, y + 10 * dp, 9, mono, Metro.DIM, Paint.Align.LEFT);
                    y += 16 * dp;
                    if (L == null) text(c, "LOADING\u2026", x, y + 15 * dp, 10, mono, Metro.DIM, Paint.Align.LEFT);
                    else if (L.isEmpty()) text(c, "NO ONE IN IT \u00b7 TAP TO PICK", x, y + 15 * dp, 10, mono, Metro.accent(0xCC), Paint.Align.LEFT);
                    else for (int i = 0; i < L.size() && y + rh <= r.bottom - 4 * dp; i++, y += rh) {
                        boolean od = "1".equals(L.get(i)[4]);
                        text(c, fit(L.get(i)[0], 14, MetroShade.light, r.width() - 96 * dp), x, y + 16 * dp, 14, MetroShade.light, fg, Paint.Align.LEFT);
                        text(c, L.get(i)[1], r.right - 10 * dp - (L.get(i)[2].isEmpty() ? 0 : 38 * dp), y + 16 * dp, 10, mono, od ? 0xFFF7768E : Metro.DIM, Paint.Align.RIGHT);
                        if (!L.get(i)[2].isEmpty()) text(c, "CALL", r.right - 8 * dp, y + 16 * dp, 9, mono, Metro.accent(0xCC), Paint.Align.RIGHT);
                        groupRows.add(new float[]{y, y + rh, i, r.top});
                    }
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
                    faces.stat(c, t, fg, big, "NETWORK", t.size == S_SMALL ? new String[]{"VPN " + nwVpn} : new String[]{"VPN " + nwVpn + " · DNS " + nwDns, "PING " + nwPing, ago});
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
            float q = decQ(s, x, y, size);
            if (q >= 0) scrambled(c, s, q, x, y, a);                 // decoding: no halo while the glyphs churn
            else if (big && cyber() && MetroIcons.lum(col) > 0.5f) haloText(c, s, x, y, col, a);   // neon type: a tight halo, the edges stay crisp
            else c.drawText(s, x, y, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        /** Big neon type with its halo, drawn once into a bitmap and reused. A shadow layer on text makes Skia draw the
         *  glyphs as paths, blur them on the CPU and upload the mask on every frame (on 333, most of the 16 % of the
         *  render thread spent uploading). Kept per string, face, size and colour, 6 MB at most. */
        final android.util.LruCache<String, android.graphics.Bitmap> halos = new android.util.LruCache<String, android.graphics.Bitmap>(6 * 1024 * 1024) {
            @Override protected int sizeOf(String k, android.graphics.Bitmap b) { return b.getByteCount(); }
        };
        final Paint.FontMetrics haloFm = new Paint.FontMetrics();
        final Paint haloBlit = new Paint(Paint.FILTER_BITMAP_FLAG);

        void haloText(Canvas c, String s, float x, float y, int col, Paint.Align a) {
            col &= 0xFFF0F0F0;                                     // colours that drift (dusk, album art) reuse the image in steps
            float pad = 6 * dp, w = p.measureText(s);
            p.getFontMetrics(haloFm);
            String k = new StringBuilder(s.length() + 32).append(System.identityHashCode(p.getTypeface())).append('|')
                    .append(Float.floatToIntBits(p.getTextSize())).append('|').append(col).append('|').append(s).toString();
            android.graphics.Bitmap b = halos.get(k);
            if (b == null) {
                int bw = (int) Math.ceil(w + 2 * pad), bh = (int) Math.ceil(haloFm.bottom - haloFm.top + 2 * pad);
                if (bw <= 0 || bh <= 0 || bw * bh > 1 << 21) { c.drawText(s, x, y, p); return; }
                b = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888);
                Paint hp = new Paint(p);
                hp.setTextAlign(Paint.Align.LEFT); hp.setColor(col);
                hp.setShadowLayer(2.5f * dp, 0, 0, (col & 0xFFFFFF) | 0x44000000);
                new Canvas(b).drawText(s, pad, pad - haloFm.top, hp);
                halos.put(k, b);
            }
            float left = a == Paint.Align.LEFT ? x : a == Paint.Align.CENTER ? x - w / 2 : x - w;
            c.drawBitmap(b, left - pad, y + haloFm.top - pad, haloBlit);
        }

        /** Text decoding in: the resolved part as one string, each glyph still scrambling drawn alone from a fixed set of
         *  one-letter strings, centred in the advance of the letter it stands for. Built as whole strings, every frame
         *  of a decode was new text for Android to lay out (14 % of the main thread while swiping pivots); single
         *  glyphs and the growing prefix are laid out once and then come from the layout cache. */
        final String[] GLYPH_S = new String[GLYPHS.length()];
        { for (int i = 0; i < GLYPHS.length(); i++) GLYPH_S[i] = String.valueOf(GLYPHS.charAt(i)).intern(); }
        float[] advs = new float[64];

        void scrambled(Canvas c, String s, float q, float x, float y, Paint.Align a) {
            int n = s.length(), shown = (int) (q * n);
            if (advs.length < n) advs = new float[n];
            p.getTextWidths(s, advs);
            float w = 0; for (int i = 0; i < n; i++) w += advs[i];
            float cx = a == Paint.Align.LEFT ? x : a == Paint.Align.CENTER ? x - w / 2 : x - w;
            p.setTextAlign(Paint.Align.LEFT);
            if (shown > 0) c.drawText(s, 0, shown, cx, y, p);
            for (int i = 0; i < shown; i++) cx += advs[i];
            long f = SystemClock.uptimeMillis() / 45, key = decKey;
            p.setTextAlign(Paint.Align.CENTER);
            for (int i = shown; i < n; i++) {
                char ch = s.charAt(i);
                if (ch != ' ' && !Character.isLowSurrogate(ch)) {
                    String g = ch == '\u00b7' ? "\u00b7" : GLYPH_S[(int) (((f * 31 + i * 17 + key) & 0x7FFFFFFF) % GLYPHS.length())];
                    c.drawText(g, cx + advs[i] / 2, y, p);
                }
                cx += advs[i];
            }
        }

        void bold(Canvas c, String s, float x, float y, float size, int col, Paint.Align a) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(l.mono); p.setTextSize(size * sd); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(true);
            float q = decQ(s, x, y, size);
            if (q >= 0) scrambled(c, s, q, x, y, a); else c.drawText(s, x, y, p);
            p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
        }

        // text measured once per string, face, size and width: tiles redraw every frame while they move, and measuring
        // (fit's search for a size or a cut, wrap's words) was the largest part of drawing them
        final java.util.HashMap<String, Object> textMemo = new java.util.HashMap<String, Object>();

        String memoKey(char kind, String s, Typeface tf, float size, float w, int n) {
            return new StringBuilder(s.length() + 40).append(kind).append(System.identityHashCode(tf)).append('|').append(Float.floatToIntBits(size * sd))
                    .append('|').append(Float.floatToIntBits(w)).append('|').append(n).append('|').append(s).toString();
        }

        Object memo(String key) { return textMemo.get(key); }

        void memo(String key, Object v) { if (textMemo.size() > 2000) textMemo.clear(); textMemo.put(key, v); }

        String fit(String s, float size, Typeface tf, float maxW) {
            p.setTypeface(tf); p.setTextSize(size * sd);
            String key = memoKey('c', s, tf, size, maxW, 0);
            String r = (String) memo(key);
            if (r != null) return r;
            if (p.measureText(s) <= maxW) r = s;
            else {                                                  // the longest start that fits with an ellipsis: widths grow with length
                int lo = 0, hi = s.length() - 1;
                while (lo < hi) { int m = (lo + hi + 1) >>> 1; if (p.measureText(s.substring(0, m) + "\u2026") <= maxW) lo = m; else hi = m - 1; }
                r = lo > 0 ? s.substring(0, lo) + "\u2026" : "\u2026";
            }
            memo(key, r);
            return r;
        }

        /** greedy word wrap into at most maxLines lines; the last one is ellipsised */
        @SuppressWarnings("unchecked")
        ArrayList<String> wrap(String s, float size, Typeface tf, float maxW, int maxLines) {
            String key = memoKey('w', s, tf, size, maxW, maxLines);
            ArrayList<String> got = (ArrayList<String>) memo(key);
            if (got == null) { got = wrap0(s, size, tf, maxW, maxLines); memo(key, got); }
            p.setTypeface(tf); p.setTextSize(size * sd);
            return new ArrayList<String>(got);                      // callers may change their copy
        }

        ArrayList<String> wrap0(String s, float size, Typeface tf, float maxW, int maxLines) {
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
            boolean h24 = Fmt.h24(l);
            String time = Fmt.date(h24 ? "HH:mm" : "h:mm", now);
            boolean wide = t.size == S_WIDE;
            float ts = (wide ? 76 : 44) * Metro.clockK(sp);
            p.setTypeface(MetroShade.condL); p.setTextSize(ts * sd);
            Paint.FontMetrics fm = p.getFontMetrics();
            float base = y - fm.ascent * 0.78f;
            faces.relic(now);                                            // a call or alarm arriving: its haptic (the colour split is gone)
            int sunC = Layers.on(l) ? Layers.sunNow(d) : 0;
            if (sunC != 0) {                                       // colour layer: an outline in the sun's colour
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * dp); p.setStrokeJoin(Paint.Join.ROUND);
                p.setTypeface(MetroShade.light); p.setTextSize(ts * sd); p.setColor(sunC); p.setTextAlign(Paint.Align.LEFT);
                c.drawText(time, x, base, p);
                p.setStyle(Paint.Style.FILL);
            }
            java.util.ArrayList<String[]> nerd = sp.getBoolean("msNerdClock", true) ? Nerd.of(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE)) : new java.util.ArrayList<String[]>();
            long into = System.currentTimeMillis() % 60000;
            if (!nerd.isEmpty() && into < 900 && !Metro.calm) {            // a special minute begins: the time slips sideways in slices, settling
                float top = base + fm.ascent * 0.78f, bot = base + fm.descent, sh = (bot - top) / 5, amp = (1 - into / 900f) * 7 * dp;
                java.util.Random rnd = new java.util.Random(into / 45);
                for (int i = 0; i < 5; i++) {
                    int sv = c.save();
                    c.clipRect(r.left, top + i * sh, r.right, top + (i + 1) * sh + (i == 4 ? 4 * dp : 0));
                    text(c, time, x + (rnd.nextFloat() * 2 - 1) * amp, base, ts, MetroShade.light, fg, Paint.Align.LEFT);
                    c.restoreToCount(sv);
                }
                postInvalidateOnAnimation();
            } else text(c, time, x, base, ts, MetroShade.light, fg, Paint.Align.LEFT);
            String date = Fmt.date("EEEE d MMMM", now).toLowerCase(Locale.getDefault())
                    + " \u00b7 w" + k.get(Calendar.WEEK_OF_YEAR);
            text(c, fit(date, 11, l.mono, (wide ? r.width() * 0.62f : r.width() - 28 * dp)), x, base + 20 * sd, 11, l.mono, Layers.on(l) ? Layers.load(l, dim(fg, 0.85f)) : dim(fg, 0.85f), Paint.Align.LEFT);   // the date: today's calendar
            // the room a smaller clock leaves (Settings › Clock size): what's next in the calendar, one line an event
            float ay = base + 20 * sd + 17 * sd, lim = r.bottom - 22 * dp, cw = wide ? r.width() * 0.62f : r.width() - 28 * dp;
            long wall = System.currentTimeMillis();
            if (d != null) for (int e = 0; e < d.calN && e < 2 && ay < lim; e++) {
                if (d.calT[e] == null || d.calE[e] <= wall) continue;
                Calendar ek = Calendar.getInstance(); ek.setTimeInMillis(d.calB[e]);
                boolean today = ek.get(Calendar.DAY_OF_YEAR) == k.get(Calendar.DAY_OF_YEAR) && ek.get(Calendar.YEAR) == k.get(Calendar.YEAR);
                String when = d.calB[e] <= wall ? "now" : d.calAll[e] ? (today ? "today" : Fmt.date("EEE", ek.getTime()).toLowerCase(Locale.getDefault()))
                        : (today ? "" : Fmt.date("EEE ", ek.getTime()).toLowerCase(Locale.getDefault())) + Fmt.date(h24 ? "HH:mm" : "h:mm", ek.getTime());
                text(c, fit(when + "  " + d.calT[e].toLowerCase(Locale.getDefault()), 11, l.mono, cw), x, ay, 11, l.mono, e == 0 ? fg : dim(fg, 0.7f), Paint.Align.LEFT);
                ay += 16 * sd;
            }
            String sl = null, bl = null, wl = null;                     // the extra lines: one that fails is left out, never the home screen
            try { sl = ay < lim ? Spend.line(l) : null; } catch (Throwable e) { sl = null; }   // spending today and this week
            if (sl != null) { text(c, fit(sl, 11, l.mono, cw), x, ay, 11, l.mono, dim(fg, 0.85f), Paint.Align.LEFT); ay += 16 * sd; }
            try { bl = ay < lim ? Bills.line(l) : null; } catch (Throwable e) { bl = null; }   // the next bill within a week
            if (bl != null) { text(c, fit(bl, 11, l.mono, cw), x, ay, 11, l.mono, Metro.ACCENT, Paint.Align.LEFT); ay += 16 * sd; }
            try { wl = ay < lim ? Watch.line(l) : null; } catch (Throwable e) { wl = null; }   // the wrist watch's rate (search "watch accuracy")
            if (wl != null) text(c, fit(wl, 11, l.mono, cw), x, ay, 11, l.mono, dim(fg, 0.7f), Paint.Align.LEFT);
            bold(c, nerd.isEmpty() ? "CLOCK" : "CLOCK \u00b7 " + nerd.get(0)[0], x, r.bottom - 8 * dp, 10, nerd.isEmpty() ? dim(fg, 0.7f) : Metro.ACCENT, Paint.Align.LEFT);
            if (!wide || d == null) return;
            float xr = r.right - 14 * dp;
            String temp = Float.isNaN(d.wxTemp) ? "--\u00b0" : String.format(Locale.US, "%.0f\u00b0", d.wxTemp).replace('-', '\u2212');
            text(c, temp, xr, r.top + 12 * dp + 36 * sd, 40, MetroShade.light, Layers.on(l) ? Layers.temp(d.wxTemp, fg) : fg, Paint.Align.RIGHT);
            airChip(c, d, xr, r.top + 22 * dp + 36 * sd);
            String l1 = Float.isNaN(d.wxTemp) ? (d.wxCity == null ? "set a city" : "acquiring") : wmo(d.wxCode) + (d.wxRh < 0 ? "" : " " + d.wxRh + "%");
            String l2 = Float.isNaN(d.wxWind) ? (d.wxCity == null ? "" : d.wxCity.toLowerCase(Locale.getDefault())) : String.format(Locale.US, "wind %.0f m/s", d.wxWind);
            text(c, l1, xr, r.bottom - 26 * dp, 11, l.mono, dim(fg, 0.85f), Paint.Align.RIGHT);
            text(c, l2, xr, r.bottom - 10 * dp, 11, l.mono, dim(fg, 0.85f), Paint.Align.RIGHT);
            rainBars(c, d, r.left + r.width() * 0.66f, r.top + 22 * dp + 36 * sd + 16 * dp, xr, r.bottom - 42 * dp, fg, wall);
        }

        /** the clock's right column between the temperature and the weather lines: the chance of rain for the next 12
         *  hours, one bar an hour from this one, on a hairline (no bars: dry) */
        void rainBars(Canvas c, HudRenderer.Data d, float x0, float y0, float x1, float y1, int fg, long wall) {
            if (y1 - y0 < 10 * dp || x1 - x0 < 48 * dp || d.hrT == null || d.hrPop == null) return;
            int i0 = 0;
            while (i0 < d.hrT.length && d.hrT[i0] + 3600000L <= wall) i0++;
            int n = Math.min(12, Math.min(d.hrT.length, d.hrPop.length) - i0);
            if (n <= 0) return;
            float bw = (x1 - x0) / 12;
            p.setStyle(Paint.Style.FILL);
            p.setColor(dim(fg, 0.3f)); c.drawRect(x0, y1 - Math.max(1, dp * 0.75f), x1, y1, p);
            for (int i = 0; i < n; i++) {
                float v = Math.max(0, Math.min(100, d.hrPop[i0 + i])) / 100f;
                if (v <= 0.05f) continue;
                p.setColor(v >= 0.5f ? Metro.ACCENT : dim(fg, 0.6f));
                c.drawRect(x0 + i * bw + 1, y1 - v * (y1 - y0), x0 + (i + 1) * bw - 1.5f * dp, y1, p);
            }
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
            return Fmt.hm(l, ms);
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
            if (n >= 2 && Build.VERSION.SDK_INT >= 29 && c instanceof android.graphics.RecordingCanvas && capture == null)
                ((android.graphics.RecordingCanvas) c).drawRenderNode(calNode(t, d, fg, face, now));   // the flip turns a kept face
            else calFace(c, t, d, fg, n, face, now);
            c.restoreToCount(k);
        }

        /** The calendar's two faces kept drawn, each recorded again only when its event, the minute or the colour
         *  changes; the flip between them (0.9 s every 9 s) scales the kept face instead of laying out and drawing its
         *  text on every frame (the calendar was 10.8 % of the main thread on 339). */
        android.graphics.RenderNode calNode(Tile t, HudRenderer.Data d, int fg, int face, long now) {
            if (t.calNodes == null) { t.calNodes = new Object[2]; t.calSigs = new int[2]; }
            android.graphics.RenderNode fn = (android.graphics.RenderNode) t.calNodes[face];
            int h = String.valueOf(d.calT[face]).hashCode();
            h = h * 31 + (int) (d.calB[face] / 60000) + (d.calAll[face] ? 7 : 0);
            h = h * 31 + (int) (now / 60000);
            h = h * 31 + fg;
            h = h * 31 + Float.floatToIntBits(t.r.left) + 3 * Float.floatToIntBits(t.r.top) + 5 * Float.floatToIntBits(t.r.width()) + 7 * Float.floatToIntBits(t.r.height());
            if (fn != null && t.calSigs[face] == h) return fn;
            if (fn == null) { fn = new android.graphics.RenderNode("calendar"); fn.setUseCompositingLayer(true, null); t.calNodes[face] = fn; }
            float m = 4 * dp;
            int L = (int) Math.floor(t.r.left - m), T = (int) Math.floor(t.r.top - m), R = (int) Math.ceil(t.r.right + m), B = (int) Math.ceil(t.r.bottom + m);
            fn.setPosition(L, T, R, B);
            long nw = nextWake; nextWake = Long.MAX_VALUE;
            android.graphics.RecordingCanvas rc = fn.beginRecording(R - L, B - T);
            try { rc.translate(-L, -T); calFace(rc, t, d, fg, d.calN, face, now); }
            finally { fn.endRecording(); }
            t.calSigs[face] = nextWake <= 16 ? 0 : h;              // a face still decoding is recorded again next frame
            nextWake = Math.min(nw, nextWake);
            return fn;
        }

        void calFace(Canvas c, Tile t, HudRenderer.Data d, int fg, int n, int face, long now) {
            RectF r = t.r;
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
                    rel = b <= now ? "now" : m < 24 * 60 ? "in " + Ops.min(m) : "";   // one form (Ops.min)
                }
                float my = r.centerY() + 6 * sd;
                text(c, fit(when, 11, l.mono, w), x, my, 11, l.mono, fg, Paint.Align.LEFT);
                if (rel.length() > 0) text(c, rel, x, my + 15 * sd, 11, l.mono, fg, Paint.Align.LEFT);
            }
            bold(c, face == 1 ? "CALENDAR \u00b7 NEXT" : "CALENDAR", x, r.bottom - 10 * dp, 10, fg, Paint.Align.LEFT);
            if (face == 0) bold(c, String.valueOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH)), r.right - 12 * dp, r.bottom - 10 * dp, 10, fg, Paint.Align.RIGHT);
        }

        boolean sameDay(long a, long b) {
            Calendar x = Calendar.getInstance(), y = Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
            return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
        }

        String dayName(long ms) { return Fmt.date("EEE", ms).toLowerCase(Locale.getDefault()); }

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
                "Last at " + Days.hm(at) + ". PIN, pattern or password only; fingerprint and face misses aren't counted.", at, false);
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

    android.hardware.SensorManager sm;

    /** the rotation vector (with north), only while a minimap is on the page on screen */
    void compass(boolean on) {
        if (on == compassOn) return;
        if (on && grid != null && grid.leaving != null) return;  // mid-slide: the slide's end turns it on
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
                org.json.JSONArray el = new org.json.JSONObject(Osm.query(q)).getJSONArray("elements");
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
