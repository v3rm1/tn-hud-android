package com.tokyonight.hud.live;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Settings, built to Material 3 specs with framework views only (no AndroidX):
 * large top app bar, filled cards, list items with M3 switches, filled / tonal / outlined buttons,
 * filter chips, outlined text field, ripples, 48 dp targets, edge-to-edge, light + dark, optional dynamic colour.
 */
public class SetWallpaper extends Activity implements App.FullBleed {
    // ---- M3 colour roles
    int primary, onPrimary, primaryC, onPrimaryC, secC, onSecC, error, surface, onSurface, onSurfaceVar,
            surfLow, surf, surfHigh, surfHighest, outline, outlineVar;
    float dp;
    boolean dark;
    SharedPreferences sp;
    LinearLayout col;
    TextView cityStatus, locStatus;
    final ArrayList<Runnable> onResumeHooks = new ArrayList<Runnable>();

    static final String[] MOD_NAME = {"Clock", "Weather", "Device", "Sky", "Sensors", "Calendar", "Search", "To-do", "Notes", "Media", "Widget"};
    static final String[] MOD_SUB = {"Time, date, next alarm", "Conditions, high/low, wind, humidity",
            "Battery, RAM, storage, diagnostics, linked devices, network", "Sky map, stars, Moon, planets, day length",
            "24 h cycle dial, magnetometer, barometer, light, motion graphs", "Day agenda, week and month; tap events to open them",
            "Search bar under the header; opens Google search, mic for voice",
            "(retired)", "Shortcuts: new Samsung note, new Keep note, open the apps",
            "Now playing (when the player broadcasts it) with previous / play-pause / next",
            "A real app widget (e.g. Samsung Music) hosted by the TN-HUD launcher; choose it with a long-press on home"};
    static final boolean[][] DEF_MODS = {
            {true, true, true, true, true, false, false, false, false, false, false}, {true, true, true, false, false, false, true, false, false, true, false},
            {true, true, false, true, true, false, false, false, false, false, false}, {true, true, false, false, false, true, false, false, true, false, false}};

    @Override protected void onCreate(Bundle b) {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        setTheme(night ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        Jank.install(getApplication());                          // its own resume then registers this window too
        sp = Prefs.of(this);
        dp = getResources().getDisplayMetrics().density;
        if (b == null) sp.edit().putInt("uiTab", 0).apply();     // a fresh start opens the root list; a recreate stays put
        build();
    }

    @Override public void onBackPressed() { if (tab > 0) select(0); else super.onBackPressed(); }

    @Override protected void onResume() { super.onResume(); for (Runnable r : onResumeHooks) r.run(); }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { for (Runnable x : onResumeHooks) x.run(); }

    // ------------------------------------------------------------------ colour scheme
    SharedPreferences.OnSharedPreferenceChangeListener sndPreview;
    SharedPreferences.OnSharedPreferenceChangeListener lookPrefs;   // lock look chip: swap the Tiles / HUD option sets
    Runnable lookVisNow;   // plays a sound when it is picked

    void scheme() {
        dark = true;                                               // TN-HUD is black everywhere, whatever the system theme
        if (dark) {   // tonal-spot scheme generated from seed #7AA2F7 (Tokyo Night blue)
            primary = 0xFFB7C6EE; onPrimary = 0xFF314060; primaryC = 0xFF435274; onPrimaryC = 0xFFD9E3FF;
            secC = 0xFF343B4D; onSecC = 0xFFB8BFD5; error = 0xFFFA746F; surface = 0xFF0D0E12; onSurface = 0xFFE3E5F0;
            onSurfaceVar = 0xFFA9ABB5; surfLow = 0xFF111318; surf = 0xFF17191F; surfHigh = 0xFF1D1F26; surfHighest = 0xFF23262D;
            outline = 0xFF73757F; outlineVar = 0xFF454850;
        } else {
            primary = 0xFF4A5E8B; onPrimary = 0xFFF9F8FF; primaryC = 0xFFB7CCFF; onPrimaryC = 0xFF2E436E;
            secC = 0xFFDBE2F9; onSecC = 0xFF4A5264; error = 0xFFA83836; surface = 0xFFFAF9FE; onSurface = 0xFF2F323A;
            onSurfaceVar = 0xFF5C5F68; surfLow = 0xFFF3F3FA; surf = 0xFFEDEDF6; surfHigh = 0xFFE7E7F1; surfHighest = 0xFFE1E2ED;
            outline = 0xFF787A84; outlineVar = 0xFFB0B1BC;
        }
        // Tiles: flat black (or white) with the accent; no tonal surfaces
        Metro.loadAccent(sp);
        int acc = dark ? Metro.ACCENT : blend(Metro.ACCENT, 0xFF000000, 0.35f);
        primary = acc; onPrimary = 0xFF000000; primaryC = acc; onPrimaryC = 0xFF000000;
        secC = acc; onSecC = dark ? 0xFF000000 : 0xFFFFFFFF;
        if (!dark) onPrimary = onPrimaryC = 0xFFFFFFFF;
        surface = dark ? 0xFF000000 : 0xFFFFFFFF; onSurface = dark ? 0xFFFFFFFF : 0xFF000000;
        onSurfaceVar = dark ? 0xFF9AA0B8 : 0xFF5C5F68;
        surfLow = surface; surf = dark ? 0xFF0B0C12 : 0xFFF2F2F2; surfHigh = dark ? 0xFF15161E : 0xFFE6E6E6; surfHighest = dark ? 0xFF1F2029 : 0xFFD9D9D9;
        outline = dark ? 0xFF9AA0B8 : 0xFF5C5F68; outlineVar = dark ? 0xFF2A2C38 : 0xFFCCCCCC;
    }

    /** Material You: map system tonal palettes to M3 roles (Android 12+) */
    boolean dynamic() {
        try {
            if (dark) {
                primary = sys("accent1_200"); onPrimary = sys("accent1_800"); primaryC = sys("accent1_700"); onPrimaryC = sys("accent1_100");
                secC = sys("accent2_700"); onSecC = sys("accent2_100"); surface = sys("neutral1_900"); onSurface = sys("neutral1_100");
                onSurfaceVar = sys("neutral2_200"); surfLow = blend(sys("neutral1_900"), sys("neutral1_800"), 0.25f);
                surf = blend(sys("neutral1_900"), sys("neutral1_800"), 0.5f); surfHigh = sys("neutral1_800");
                surfHighest = blend(sys("neutral1_800"), sys("neutral1_700"), 0.4f); outline = sys("neutral2_400"); outlineVar = sys("neutral2_700");
                error = 0xFFF2B8B5;
            } else {
                primary = sys("accent1_600"); onPrimary = sys("accent1_0"); primaryC = sys("accent1_100"); onPrimaryC = sys("accent1_900");
                secC = sys("accent2_100"); onSecC = sys("accent2_900"); surface = sys("neutral1_10"); onSurface = sys("neutral1_900");
                onSurfaceVar = sys("neutral2_700"); surfLow = sys("neutral1_10"); surf = sys("neutral1_50"); surfHigh = blend(sys("neutral1_50"), sys("neutral1_100"), 0.5f);
                surfHighest = sys("neutral1_100"); outline = sys("neutral2_500"); outlineVar = sys("neutral2_200"); error = 0xFFB3261E;
            }
            return true;
        } catch (Exception e) { return false; }
    }

    int sys(String n) throws Exception {
        int id = getResources().getIdentifier("system_" + n, "color", "android");
        if (id == 0) throw new Exception(n);
        return getColor(id);
    }

    static int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t),
                bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static int withAlpha(int c, float a) { return (c & 0x00FFFFFF) | (Math.round(255 * a) << 24); }

    int px(float v) { return Math.round(v * dp); }

    // ------------------------------------------------------------------ screen
    void build() {
        scheme();
        onResumeHooks.clear();
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        int ui = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!dark) ui |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? 0x10 : 0);   // light nav bar
        getWindow().getDecorView().setSystemUiVisibility(ui);

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(surface);
        final FrameLayout host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pageViews.clear(); pageCols.clear(); pageWraps.clear(); sections.clear();

        page(host, "Wallpaper & data", "The live wallpaper behind start and the lock screen, and where you are");

        // ---- wallpaper
        LinearLayout c1 = card("Wallpaper", "Use TN-HUD on the home and lock screen. Choose “Home and lock screens” in the preview.");
        LinearLayout r1 = row();
        r1.addView(button("Apply wallpaper", 0, new View.OnClickListener() { public void onClick(View v) { applyWallpaper(); } }));
        c1.addView(r1);

        // ---- retired with the HUD home look (Tile start replaced it): still built so the code stays whole, never shown

        // ---- weather & location
        LinearLayout c3 = card("Weather & location", null);
        final EditText city = outlinedField(c3, "City", sp.getString("cityQuery", ""));
        LinearLayout r3 = row();
        r3.addView(button("Set city", 1, new View.OnClickListener() { public void onClick(View v) { geocode(city.getText().toString().trim()); } }));
        c3.addView(r3);
        cityStatus = text(sp.contains("city") ? "Saved: " + sp.getString("city", "") : "No city set", 14, onSurfaceVar, false);
        cityStatus.setPadding(px(4), px(8), 0, px(8));
        c3.addView(cityStatus);
        c3.addView(wxAppItem());
        divider(c3);
        c3.addView(switchItem("Live location", "Approximate location, passive first; the saved city is the fallback.", "liveloc", false,
                new Runnable() { public void run() { if (sp.getBoolean("liveloc", false)) requestPermissions(new String[]{"android.permission.ACCESS_COARSE_LOCATION"}, 3); } }));
        locStatus = text("", 12, onSurfaceVar, false);
        locStatus.setPadding(px(4), px(4), 0, 0);
        c3.addView(locStatus);
        onResumeHooks.add(new Runnable() { public void run() { updateLocStatus(); } });

        // ---- display
        LinearLayout c4 = card("Display", null);
        c4.addView(chipItem("Night mode", "A dim, muted slate in place of colour after dark: easy on the eyes. Applies to the lock screen and the screen saver.", "redMode", 0,
                new int[]{0, 1, 2, 3}, new String[]{"Off", "Night", "Aurora", "Always"}));
        c4.addView(body("Night: sun more than 6° below the horizon. Aurora: only when the aurora verdict is GO and it's dark."));

        // ---- automatic views

        // ================================================================ launcher
        page(host, "Launcher", "Tile start, home app, app drawer, panel and gestures");
        // ---- the cards the launcher's switches are grouped into (TREE places them; the rows below pick their card)
        LinearLayout pvc = card("Preview", "Start and the lock screen with the look below, redrawn as you change it.");
        deps.lookPreview = new LookPreview(this);
        pvc.addView(deps.lookPreview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout look = card("Tile look", "Shape, colour and the effects on start's tiles, the panel and the sys sheet.");
        LinearLayout colour = card("Colour", "What the accent and the clocks' colours follow.");
        LinearLayout feel = card("Haptics & sounds", null);
        LinearLayout now = card("Now", "The now page: what leads it, what it learns from and how it shows a guess.");
        LinearLayout cards = card("Cards & pop-ups", "How notifications arrive: as cards on start and over apps, and in the panel.");
        LinearLayout busy = card("Busy & quiet", "When pop-ups wait and the phone goes quiet by itself.");
        LinearLayout sbar = card("Status bar", null);
        LinearLayout phone = card("Phone & calls", null);
        LinearLayout sens = card("Sensors", "What the phone's own sensors change.");
        LinearLayout world = card("Paths & the world around", "What TN-HUD records of where you go, and fetches about it.");
        LinearLayout devs = card("Devices", "The Bluetooth devices you carry (earbuds, watch, car): their batteries, and a check that they're with you.");
        LinearLayout ears = card("Headphones", "What happens when earbuds or headphones are on.");
        LinearLayout cam = card("Camera & photos", "Your Fujifilm X-T50 and your photos: recipes, the light meter, assignments, firmware, postcards. Its own app: Camera in the app list.");
        LinearLayout wrist = card("Watch", "Your wrist watch: time by touch here; its accuracy log under search \u201cwatch accuracy\u201d.");
        LinearLayout days = card("Days & plans", "Trips, weekends, the week ahead and the mornings.");
        LinearLayout errands = card("Everyday", "Read from notifications and messages by the on-device model (Ask on): shopping, bills, spending, returns and gifts.");
        LinearLayout hobby = card("Kitchen, music & games", "Pages in search: kitchen, ferments, music library, rewind, game night, backlog roulette.");
        hobby.addView(switchItem("Rewind", "Every track that plays for half its length (or 4 minutes) is logged on the phone, never sent: stats under search \u201crewind\u201d, and on Fridays from 18:00 an album you loved and haven't played in 6 months.", "rwOn", true, null));
        hobby.addView(switchItem("In season and markets", "What grows in Germany this month, and the markets and Asian grocers within 5 km of home (OpenStreetMap, asked once with home rounded to about 5 km); near an open one with something on the shopping list, a nudge.", "isOn", true, null));
        hobby.addView(button("Kitchen deck", 2, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, KitchenAct.class)); } }));
        hobby.addView(button("Library doctor", 2, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, MusicAct.class)); } }));
        hobby.addView(button("Game night", 2, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, GameNightAct.class)); } }));
        hobby.addView(button("Backlog roulette", 2, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, RouletteAct.class)); } }));
        // ---- One UI takeovers through Shizuku (shell rights, no root)
        LinearLayout tk = card("One UI takeovers", "With Shizuku running, TN-HUD switches parts of One UI off so its own take over: the status bar's icons and clock, the pull-down shade and quick settings (TN-HUD's panel opens from the whole status bar instead), notification pop-ups and the recents screen. They are set again after every restart once Shizuku is up, and \u201cGive everything back\u201d (or turning a switch off) returns them at once. With Shizuku the app switcher really closes apps, and data, airplane mode and NFC switch directly.");
        final TextView tkState = text("", 14, onSurfaceVar, false);
        tkState.setPadding(0, px(4), 0, px(8));
        tk.addView(tkState);
        final Runnable tkRefresh = new Runnable() { public void run() {
            tkState.setText(!Priv.available() ? "Shizuku: not running \u00b7 start it in the Shizuku app (wireless debugging), then come back"
                    : !Priv.granted() ? "Shizuku: running \u00b7 TN-HUD isn't allowed yet" : "Shizuku: ready \u00b7 shell access granted");
        } };
        onResumeHooks.add(tkRefresh);
        tkRefresh.run();
        tk.addView(button("Allow TN-HUD in Shizuku", 1, new View.OnClickListener() { public void onClick(View v) {
            if (!Priv.available()) { try { startActivity(getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api")); } catch (Throwable ignored) { } return; }
            Priv.request();
            v.postDelayed(tkRefresh, 1500);
        } }));
        tk.addView(switchItem("Status bar", "One UI's icons, clock and notification icons off: TN-HUD's status bar is the only one.", "tkBar", false, null));
        tk.addView(switchItem("Shade and quick settings", "Pulling down opens TN-HUD's panel only (needs the pull-down service on; if it stops, One UI's shade comes back).", "tkShade", false, null));
        tk.addView(switchItem("Notification pop-ups", "One UI's pop-ups off at the source; TN-HUD's notification cards take their place.", "tkPeek", false, null));
        tk.addView(switchItem("Recents screen", "Swipe up and hold does nothing; use TN-HUD's switcher (edge swipe or along the status bar).", "tkRecents", false, null));
        tk.addView(switchItem("Swipe up and hold \u2192 TN-HUD switcher", "Replaces One UI's recents gesture (recents is switched off with it). TN-HUD reads the touchscreen's raw coordinates through Shizuku to spot the gesture; nothing else. A quick swipe up still goes home.", "tkSwipe", false, null));
        tk.addView(button("Give everything back to One UI", 0, new View.OnClickListener() { public void onClick(View v) {
            sp.edit().putBoolean("tkBar", false).putBoolean("tkShade", false).putBoolean("tkPeek", false).putBoolean("tkRecents", false).putBoolean("tkSwipe", false).apply();
            Priv.release();
            recreate();
        } }));

        // ---- debloat: the list in assets/debloat.txt, kept off through Shizuku
        LinearLayout db = card("Debloat", "Telemetry, ad services, Bixby and AR apps switched off for your user (pm disable-user): nothing is removed from the system, Play Integrity is unaffected, and it survives restarts. The list is checked against the Universal Android Debloater's ratings. After a One UI update TN-HUD checks it through Shizuku and switches off whatever came back on. scripts/debloat.sh does the same over adb.");
        final TextView dbState = text("", 14, onSurfaceVar, false);
        dbState.setPadding(0, px(4), 0, px(8));
        db.addView(dbState);
        final Runnable dbRefresh = new Runnable() { public void run() {
            if (!Priv.ready()) { dbState.setText("Needs Shizuku (see One UI takeovers)"); return; }
            dbState.setText("Checking\u2026");
            new Thread(new Runnable() { public void run() {
                final java.util.List<java.util.List<String>> s = Debloat.state(SetWallpaper.this);
                dbState.post(new Runnable() { public void run() {
                    if (s == null) { dbState.setText("Shizuku didn't answer"); return; }
                    StringBuilder b = new StringBuilder(s.get(0).size() + " off \u00b7 " + s.get(1).size() + " on \u00b7 " + s.get(2).size() + " not on this phone");
                    for (String p : s.get(1)) b.append("\non: ").append(p);
                    dbState.setText(b);
                } });
            } }).start();
        } };
        onResumeHooks.add(dbRefresh);
        dbRefresh.run();
        db.addView(button("Switch the list off again", 1, new View.OnClickListener() { public void onClick(View v) {
            dbState.setText("Switching off\u2026");
            new Thread(new Runnable() { public void run() { Debloat.reapply(SetWallpaper.this); dbState.post(dbRefresh); } }).start();
        } }));
        db.addView(button("Restore all", 0, new View.OnClickListener() { public void onClick(View v) {
            dbState.setText("Switching on\u2026");
            new Thread(new Runnable() { public void run() { Debloat.restore(SetWallpaper.this); dbState.post(dbRefresh); } }).start();
        } }));

        // ---- what has been learnt (Learn): on the phone only
        LinearLayout lr = card("Learning", "TN-HUD learns from how you use the phone, on the phone only: which apps you open where and when, which now tiles you tap or turn away, your sleep window (quiet hours follow it), trips between home and work, the battery's drain by hour, which side your thumb taps, what short searches end in, and which apps' notifications you open or swipe away.");
        final TextView lrState = text("", 14, onSurfaceVar, false);
        lrState.setTypeface(MetroShade.mono(this));
        lrState.setPadding(0, px(4), 0, px(8));
        lr.addView(lrState);
        final Runnable lrRefresh = new Runnable() { public void run() { lrState.setText(Learn.summary(SetWallpaper.this)); } };
        onResumeHooks.add(lrRefresh);
        lrRefresh.run();
        world.addView(switchItem("Paths and climbing", "Walks, runs and rides are recorded as paths (GPS while you move, nothing sent anywhere), and the barometer counts the metres you climb. Kept 90 days.", "trOn", true, null));
        world.addView(switchItem("Clean paths", "Each path smoothed (a Kalman filter: GPS jumps ignored, the wobble taken out) and put on the streets and paths it went along (a hidden Markov model over OpenStreetMap’s streets), for true distances and the explorer’s cells. The streets are fetched once per 2 km square the path crosses: only the square is sent, not the path. Off the streets the smoothed path stays. Off: the raw GPS path.", "pcOn", true, null));
        world.addView(switchItem("Signal map", "Each minute with a good location, the mobile signal's strength is logged when you've moved 40 m (on the phone only, a year): search \u201csignal map\u201d for it kriged between the samples, and the best spot near you for a call.", "sgOn", true, null));
        world.addView(switchItem("Room sense", "At home, with the screen on, which room you're in from the Wi-Fi signals (k-nearest neighbours over the rooms you taught under search \u201croom sense\u201d): a room can open an app on unlock or start focus.", "rmOn", true, null));
        world.addView(switchItem("Summit log", "Peaks your recorded walks reach (within 50 m of OpenStreetMap's peaks, the peak finder's list) are logged with the date and the metres climbed, with a note after the walk; peaks passed within 400 m are near misses (search \u201csummits\u201d).", "smOn", true, null));
        world.addView(switchItem("Turn back by", "On a walk being recorded, after 45 minutes and 1 km out: when to turn round to be back before dusk the way you came, at your own pace (with the climbing back). A note 30 minutes before, and a long buzz when it's time.", "tbOn", true, null));
        world.addView(multiItem("Sky, body and money", "Rain from the DWD radar (Bright Sky), official warnings (DWD and NINA), planes overhead (OpenSky), daylight minutes, floors from the barometer, and spending read from payment notifications (on the phone only).", new String[]{"Rain arriving", "Official warnings", "Planes overhead", "Daylight minutes", "Floors", "Spending and subscriptions"}, new String[]{"skRain", "skWarn", "skPlanes", "bdDaylight", "bdFloors", "mnOn"}, null, null));
        world.addView(multiItem("Terrain and play", "The explorer map (streets from OpenStreetMap, once per area), nearby stories while you walk (Wikipedia, your position every 2 minutes while walking) and weekly gigs from your own numbers.", new String[]{"Explorer map", "Nearby stories", "Gigs", "Season and fog sea (Open-Meteo)", "Lock: yesterday's postcard until 11"}, new String[]{"exOn", "stOn", "ggOn", "seOn", "lkPostcard"}, null, null));
        world.addView(button("Open paths", 2, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, TracksAct.class)); } }));
        lr.addView(button("Open insights", 1, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, InsightAct.class)); } }));
        LinearLayout ai = card("On-device model", "Search \u201cask \u2026\u201d answered by a language model on this phone: llama.cpp in Termux, listening only on 127.0.0.1 with a key only TN-HUD has. Nothing you ask leaves the phone. Off until you switch it on; the model is downloaded once from Hugging Face (checked against its SHA-256), in a Termux session you can watch. It starts on the first question and stops itself after 10 minutes unused.");
        ai.addView(switchItem("Ask on this phone", "Needs Termux (F-Droid or GitHub build) with allow-external-apps, and the Termux commands permission.", "askOn", false, null));
        ai.addView(body("Model: " + Ask.MODELS[0][0] + " in 8 bits (" + Ask.MODELS[0][4] + ", " + Ask.MODELS[0][5] + "): small enough to run on the graphics chip and answer in a moment; it follows the assistant's fixed answer shapes well, and writes shorter, simpler free answers than bigger models. Download & set up fetches it and removes the older Qwen 2.5 files."));
        ai.addView(switchItem("Use the graphics chip", "Runs the model on the phone's graphics chip (OpenCL on Adreno): much quicker to read a request, and the main cores stay cool. Falls back to the CPU by itself when the chip can't. Download & set up once to install it in Termux.", "askGpu", true, new Runnable() { public void run() { Ask.stop(SetWallpaper.this); } }));
        final TextView aiState = body("");
        ai.addView(aiState);
        onResumeHooks.add(new Runnable() { public void run() {
            final String why = Ask.blocker(SetWallpaper.this);
            new Thread(new Runnable() { public void run() {
                final int hs = why == null ? Ask.health() : -2;
                runOnUiThread(new Runnable() { public void run() {
                    aiState.setText(why != null ? why : hs == 200 ? "Running: " + Ask.model(SetWallpaper.this)[0] + " is loaded." : hs > 0 ? "Loading the model\u2026" : "Not running: it starts on the first question.");
                } });
            } }).start();
        } });
        ai.addView(chipItem("Keep loaded", "How long the model stays in memory after the last question: longer answers at once, but holds about 1.8 GB. Always keeps it loaded (no start-up wait, ~45 s on the graphics chip), starts it again if Android stops it, and with Termux:Boot installed starts it when the phone starts.", "askIdle", 0, new int[]{0, 1, 2, 3}, new String[]{"10 min", "30 min", "2 h", "Always"}));
        ai.addView(chipItem("Learning", "The language for explain and the vocab cards.", "askLang", 0, new int[]{0, 1, 2, 3}, new String[]{"German", "Norwegian", "French", "Spanish"}));
        ai.addView(chipItem("Voice", "Speech recognition on the phone only (Android 12+); the language's model is downloaded by Android if missing.", "askVoice", 0, new int[]{0, 1, 2, 3}, new String[]{"Phone's", "English", "German", "Norwegian"}));
        ai.addView(assistantItem());
        ai.addView(switchItem("Ask's persona", "GHOST: Ask answers as a dry, quick netrunner construct riding along in your phone, a little street slang at most, plain whenever it's serious (health, money, safety). Off: a plain, concise assistant.", "askPersona", true, null));
        ai.addView(switchItem("Speak the answers", "When you asked by voice, the answer is read out, a little slower than usual.", "askSpeak", true, null));
        ai.addView(switchItem("Digest in words", "The lock screen's quiet notifications in one sentence. Starts the model when needed (memory and battery); secret notifications are left out, private ones by title only.", "askDigest", false, null));
        ai.addView(switchItem("Plans in messages", "A message that proposes a time (\u201cdinner Friday 7?\u201d) gets a chip in the pull-down that opens your calendar's new event, filled in. Nothing is added until you save it there.", "mindPlans", true, null));
        ai.addView(switchItem("Messages in English", "A message in another language gets an English line under it in the pull-down.", "mindTranslate", true, null));
        ai.addView(switchItem("Only urgent while you focus", "During focus or Do Not Disturb, message pop-ups wait while the model reads them; only urgent ones (\u201ccall me asap\u201d, \u201cI'm outside\u201d) come through, with three long buzzes. The rest come at the next break.", "mindUrgent", true, null));
        ai.addView(switchItem("Keep your promises", "A reply you send from TN-HUD that promises something (\u201cI'll send it tomorrow\u201d) is kept with that person and shown when they next get in touch.", "mindPromises", true, null));
        errands.addView(switchItem("Overdue nudge", "Once an evening, one notification when people in your dossier groups are past their usual rhythm of calls and messages (each person at most once a week).", "ndOn", true, null));
        errands.addView(switchItem("Gift ideas", "When someone writes that they want, need or would love something (\u201cI really need new running shoes\u201d), it goes on a gift list in their dossier; a week before their birthday you get the list. Tap an idea in the dossier to remove it.", "mindGifts", true, null));
        errands.addView(switchItem("Shopping list", "When someone asks you to buy or pick something up (\u201ccan you get milk?\u201d) or says it has run out, it goes on the shopping list (search \u201cshopping list\u201d). Stay a few minutes at a supermarket or grocer and a notification lists it; to know it's a shop, OpenStreetMap is asked once for that spot, only while the list has something on it.", "mindShopping", true, null));
        errands.addView(switchItem("Shops closed tomorrow", "On a Saturday or the day before a public holiday (your state's too), between 14:00 and 19:00, a nudge when the shopping list has something on it.", "shopClosed", true, null));
        errands.addView(switchItem("Bills and due dates", "A notification that looks like a bill (\u201cRechnung\u201d, \u201cdue\u201d, \u201cLastschrift\u201d\u2026) is read for payee, amount and due date. Two days before, a reminder; within a week, a countdown on the home clock tile. Secret and lock-hidden notifications are never read.", "mindBills", true, null));
        errands.addView(switchItem("Spending so far", "Payment notifications (Google Wallet, PayPal, your bank's card alerts) are read for amount and shop: today and this week on the home clock tile, the week by shop in Ask. The same payment told twice counts once.", "mindSpend", true, null));
        errands.addView(switchItem("Return deadlines", "A notification that an order was delivered starts the return window (as stated, else Amazon 30 days, Zalando 100, otherwise 14); three days before it closes, a reminder.", "mindReturns", true, null));
        ai.addView(body("As the assistant: set TN-HUD as the digital assistant app (Settings \u203a Apps \u203a Default apps \u203a Digital assistant app), or the side key's double press to open TN-HUD Ask; it starts listening at once."));
        ai.addView(body("University server (read-only, through eduVPN): Ask can check the GPU server (\u201cis the sweep done?\u201d, \u201chow much GPU is free?\u201d). The phone gets its own SSH key, made in Termux; its private half never leaves Termux. The server pins that key to a fixed list of read-only checks, and the phone pins the server's host key."));
        final TextView uniState = body("");
        ai.addView(uniState);
        onResumeHooks.add(new Runnable() { public void run() {
            String h = Uni.host(SetWallpaper.this);
            uniState.setText(h == null ? "Server address: not set (uni_host.txt in TN-HUD's app folder)." : "Server: " + h + (Prefs.of(SetWallpaper.this).getBoolean("uniKey", false) ? " \u00b7 phone key made" : " \u00b7 no phone key yet")
                    + (Uni.vpnUp(SetWallpaper.this) ? " \u00b7 VPN up" : " \u00b7 VPN down"));
        } });
        LinearLayout runi = row();
        runi.addView(button("Make the phone's key", 2, new View.OnClickListener() { public void onClick(View v) {
            uniState.setText("Making the key in Termux\u2026");
            Uni.setup(SetWallpaper.this, new Termux.Result() { public void on(final String out, String err, final int exit, final String e2) {
                runOnUiThread(new Runnable() { public void run() {
                    uniState.setText(e2 != null ? e2 : exit != 0 ? "Termux failed (exit " + exit + ")" : "Key made. Its public half is in TN-HUD's app folder (tnhud_uni.pub), to add on the server from a computer:\n" + out.trim());
                } });
            } });
        } }));
        runi.addView(button("eduVPN", 2, new View.OnClickListener() { public void onClick(View v) {
            Intent vi = Uni.vpnApp(SetWallpaper.this);
            if (vi != null) startActivity(vi); else { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=org.eduvpn.app"))); } catch (Throwable ignored) { } }
        } }));
        ai.addView(runi);
        LinearLayout rai = row();
        rai.addView(button("Download & set up", 1, new View.OnClickListener() { public void onClick(View v) {
            String why = Ask.blocker(SetWallpaper.this);
            if (why != null) { aiState.setText(why); return; }
            try { Ask.setup(SetWallpaper.this); } catch (Throwable t) { aiState.setText("Termux refused: " + Termux.SETUP); }
        } }));
        rai.addView(button("Stop", 2, new View.OnClickListener() { public void onClick(View v) {
            try { Ask.stop(SetWallpaper.this); aiState.setText("Stopped."); } catch (Throwable t) { aiState.setText("Termux refused: " + Termux.SETUP); }
        } }));
        rai.addView(button("Delete all", 2, new View.OnClickListener() { public void onClick(View v) {
            try { Ask.forget(SetWallpaper.this); } catch (Throwable t) { aiState.setText("Termux refused: " + Termux.SETUP); }
        } }));
        ai.addView(rai);
        ai.addView(body("Models on the phone (in Termux):"));
        final LinearLayout aiFiles = new LinearLayout(this);
        aiFiles.setOrientation(LinearLayout.VERTICAL);
        ai.addView(aiFiles);
        final Runnable[] listModels = new Runnable[1];
        listModels[0] = new Runnable() { public void run() {
            if (Ask.blocker(SetWallpaper.this) != null) { aiFiles.removeAllViews(); return; }
            try {
                Ask.installed(SetWallpaper.this, new Termux.Result() { public void on(final String out, String err, final int exit, final String e2) {
                    runOnUiThread(new Runnable() { public void run() {
                        aiFiles.removeAllViews();
                        if (e2 != null || exit != 0) { aiFiles.addView(body(e2 != null ? e2 : "Termux failed (exit " + exit + ")")); return; }
                        int n = 0;
                        for (String line : out.split("\n")) {
                            int sp1 = line.indexOf(' ');
                            if (sp1 < 1) continue;
                            final String f = line.substring(sp1 + 1).trim();
                            if (!Ask.modelFile(f)) continue;
                            long bytes; try { bytes = Long.parseLong(line.substring(0, sp1)); } catch (NumberFormatException x) { continue; }
                            String name = f;
                            for (String[] m : Ask.MODELS) { if (f.startsWith(m[1])) name = m[0]; else if (f.startsWith(m[6])) name = m[0] + " \u00b7 older, slower file (Download & set up replaces it)"; }
                            LinearLayout r = row();
                            TextView t = body(name + " \u00b7 " + String.format(java.util.Locale.UK, "%.1f GB", bytes / 1e9) + (f.endsWith(".part") ? " \u00b7 unfinished download" : "") + "\n" + f);
                            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
                            r.addView(button("Remove", 2, new View.OnClickListener() { public void onClick(View v) {
                                v.setEnabled(false);
                                Ask.remove(SetWallpaper.this, f, new Termux.Result() { public void on(String o2, String er2, final int x2, final String e3) {
                                    runOnUiThread(new Runnable() { public void run() {
                                        if (e3 != null || x2 != 0) aiState.setText(e3 != null ? e3 : "Termux failed (exit " + x2 + ")");
                                        listModels[0].run();
                                    } });
                                } });
                            } }));
                            aiFiles.addView(r); n++;
                        }
                        if (n == 0) aiFiles.addView(body("None."));
                    } });
                } });
            } catch (Throwable t) { aiFiles.removeAllViews(); aiFiles.addView(body("Termux refused: " + Termux.SETUP)); }
        } };
        onResumeHooks.add(listModels[0]);
        lr.addView(button("Model report card", 2, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(SetWallpaper.this, CardAct.class)); } }));
        sens.addView(switchItem("Pocket awareness", "Proximity covered and dark: pop-ups wait, the lock screen draws nothing and ignores touches.", "snPocket", true, null));
        sens.addView(switchItem("Ready when picked up", "Samsung's pick-up sensor: now and the apps for now are worked out before you unlock.", "snPickup", true, null));
        sens.addView(switchItem("Steadier taps", "When your hand shakes (cold, walking, tired), tiles take taps that land just beside them. The motion sensor runs only while a finger is on the screen.", "snTremor", true, null));
        final boolean teachOn = Features.teaching(this);
        lr.addView(button(teachOn ? "Teach mode: on" : "Teach mode for 7 days", 2, new View.OnClickListener() { public void onClick(View v) {
            sp.edit().putLong("lnTeachUntil", Features.teaching(SetWallpaper.this) ? 0 : System.currentTimeMillis() + 7 * 86400000L).remove("lnAskedDay").apply();
            ((TextView) v).setText(Features.teaching(SetWallpaper.this) ? "TEACH MODE: ON" : "TEACH MODE FOR 7 DAYS");
        } }));
        busy.addView(switchItem("Hold pop-ups while busy", "In a meeting or focus, walking, cycling, driving or with the phone face down, pop-ups that aren't messages, calls or important wait and come as one card at the next break.", "flHold", true, null));
        busy.addView(switchItem("Flip to quiet", "Face down on a table and still for 3 seconds: a short tick, and the ringer goes to vibrate (or Do Not Disturb comes on) until you pick it up. A ringer already quiet, or a Do Not Disturb you set, is left alone.", "flFlip", true, null));
        busy.addView(chipItem("When flipped", "Vibrate works on its own; Do Not Disturb needs Shizuku.", "flFlipMode", 0, new int[]{0, 1}, new String[]{"Vibrate", "Do Not Disturb"}));
        busy.addView(switchItem("Quiet at venues", "Staying at a cinema, theatre, concert hall, arts centre, place of worship or library switches the ringer to vibrate; leaving puts it back. OpenStreetMap is asked once per spot (its position only).", "vqOn", true, null));
        busy.addView(switchItem("Quiet routines", "Where and when you usually silence the phone (three times at the same place and hour), TN-HUD sets vibrate on arrival and sound again when you leave.", "lnAutoQuiet", false, null));
        busy.addView(switchItem("Scrolling nudges", "A card after 30 minutes in one app, or a burst of app switching (from Android's usage events).", "lnScroll", true, null));
        if (Health.available()) lr.addView(button(Health.granted(this) ? "Health Connect: allowed" : "Use sleep and steps from Health Connect", 2, new View.OnClickListener() { public void onClick(View v) {
            // Samsung Health writes sleep and steps to Health Connect when its sync is on; Android 14 asks like any permission
            try { requestPermissions(new String[]{Health.SLEEP, Health.STEPS, Health.ELEV}, 77); }
            catch (Throwable t) { try { startActivity(new Intent("android.health.connect.action.MANAGE_HEALTH_PERMISSIONS").putExtra("android.intent.extra.PACKAGE_NAME", getPackageName())); } catch (Throwable ignored) { } }
        } }));
        cards.addView(switchItem("Notifications learn from you", "The panel lists the apps whose notifications you open first; apps you nearly always swipe away stop popping up.", "lnNoteLearn", true, null));
        cards.addView(switchItem("Conversations across apps", "In the panel, one person writing in two apps (WhatsApp and SMS, say) shows as one thread.", "shPerson", true, null));
        phone.addView(switchItem("Caller context", "The call screen shows their last message, an event in the next week with their name in it, and when you last spoke; an unknown number is labelled from your own call history (declined or cut short three times: likely spam).", "clContext", true, null));
        lr.addView(button("Forget what was learnt", 2, new View.OnClickListener() { public void onClick(View v) {
            glass().message("Forget what was learnt", "Usage, tile feedback, sleep, trips, battery, reach, search and notification learning all start again from nothing. Your tiles, pins and settings stay.", new String[]{"Cancel", "Forget"}, new Glass.Pick() { public void on(int w) {
                if (w != 1) return;
                SharedPreferences.Editor e = sp.edit();
                String[] learnt = {"lnAB", "lnAcc", "lnBat", "lnBed", "lnWake", "lnSleepN", "lnOffAt", "lnDrain", "lnLeft", "lnTrip_", "lnNo_", "lnNx_", "lnTapX", "lnQ_", "mfUse", "mfLast",
                        "lnRq", "lnWords", "lnDocs", "lnPlaceNames", "lnHc", "lnScroll" + "Nudged", "lnSwitchNudged"};
                for (String k : sp.getAll().keySet()) for (String pre : learnt) if (k.startsWith(pre)) { e.remove(k); break; }   // only what was learnt, never a setting
                e.apply();
                Learn.ab = null; Morph.use = null; Habits.words = null; Habits.places = null;
                lrRefresh.run();
                Metro.toast(SetWallpaper.this, "Forgotten");
            } }).show();
        } }));

        LinearLayout cm = card("Start", "The default look: a live-tile start screen with sys \u00B7 start \u00B7 sky pivots, text tiles in each app's own colour, a letter-grid app list and a tile-style panel. Hold a tile to lift it and drag it to a new place; let go without moving for its menu (app shortcuts, size, unpin, pin a sky or sys tile to start).");
        look.addView(chipItem("App tiles", "Off: pivots hold no app tiles, and the notification feed shows the messaging apps' notifications instead. On: apps can be pinned and learnt as tiles again.", "msAppTiles", 0, new int[]{0, 1}, new String[]{"Off", "On"}));
        look.addView(chipItem("Tile colours", null, "msTileMode", 0, new int[]{0, 1, 2, 3}, new String[]{"Solid", "Outline", "Mono", "State"}));
        look.addView(chipItem("Tile palette", "Tokyo Night: each app's colour moved to the nearest Tokyo Night colour by hue, greys to slate or pale, so the tiles look like one set. App colours: each icon's own colour.", "msTilePal", 0, new int[]{0, 1}, new String[]{"Tokyo Night", "App colours"}));
        look.addView(chipItem("Tile shape", "Cut: a cut corner and a notch, an edge strip and a data tag. Square: plain squares.", "msTileStyle", 1, new int[]{1, 0}, new String[]{"Cut", "Square"}));
        look.addView(switchItem("Neon glow", "The cyberpunk layer: big type and the active pivot glow softly, the sys sheet has a neon edge.", "msCyber", true, null));
        look.addView(chipItem("Clock size", "The clocks on the home screen, lock screen, pull-down and wallpaper. Small leaves the time to your watch; the screen saver keeps its large clock.",
                "clockSize", 0, new int[]{0, 1, 2}, new String[]{"Small", "Medium", "Large"}));
        wrist.addView(switchItem("Time by touch", "With the screen off, press volume down twice quickly: the phone buzzes the time to the nearest quarter hour, a long pulse for each hour (1\u201312), then a short one per quarter. Needs Shizuku, to read the volume key while the screen is off (key codes only). Music keeps its volume.", "wtTouch", false, null));
        look.addView(chipItem("Accent", "The colour for the glow, active pivot, meters, the sys sheet's edge and the lock screen's highlights. Red glows hardest, amber softest.", "msAccent", 0, new int[]{0, 1, 2, 3}, new String[]{"Cyan", "Purple", "Amber", "Red"}));
        look.addView(switchItem("Compact", "Tighter tiles (rows 80 % as tall, smaller gaps) and shorter rows in the app list: more on one screen.", "msCompact", true, null));
        cm.addView(switchItem("Terrain behind the tiles", "The topographic map of where you are, faint behind start's tiles (fainter as you scroll), with its clouds, rain, fog and light moving.", "msTopoHome", true, null));
        cm.addView(switchItem("Ticker line", "One line under the header, changing every five seconds: the next event, rain, chats waiting, the charge, the condition, the sky. A tap opens what it shows.", "msTicker", true, null));
        cm.addView(chipItem("Home", "Timeline: the day on a vertical axis, in time order, with what is behind you above NOW and what is ahead below. Terminal: the phone as one line per thing, with a prompt that filters and asks. Dial: rings for the cell, the steps and the day, the next event in the centre, five sector tiles round it and the picked sector's deck below; circle the dial with one thumb to pick a sector, or its inner ring to scrub time. Classic: the pivots and their tiles as they were. The bar under the header chooses the view (NOW, WORLD, FOCUS, OPS), and each home shows that view its own way. Changing the home restarts the launcher.", "homeStyle", 0, new int[]{0, 1, 3, 2}, new String[]{"Timeline", "Terminal", "Dial", "Classic"}));
        cm.addView(chipItem("Map style", "Auto: contour on hilly ground, street on flat ground, blueprint when there is no terrain (the default). Contour: height lines. Street: roads and named trails (OpenStreetMap), so a flat city still has a map. Transit: rail, tram and subway lines with their stops. Blueprint: a latitude and longitude graticule with coordinates and a scale bar, nothing downloaded. All in one grey, behind start, on the lock screen and behind the paths.", "mapStyle", 4, new int[]{4, 0, 1, 2, 3}, new String[]{"Auto", "Contour", "Street", "Transit", "Blueprint"}));
        colour.addView(switchItem("Accent from the music", "While something plays, the accent takes the album art's colour (lifted to read on black).", "msArtAcc", true, null));
        colour.addView(switchItem("Accent follows the situation", "Violet in quiet hours at home, amber while saving battery, red on a low battery, teal while you are in another time zone than home's.", "msSituAcc", true, null));
        colour.addView(switchItem("Colour layers", "Colour carries a second reading on what never moves: the clocks' outline is the sun's height (blue night, purple twilight, orange golden hour, cyan day), the date is today's calendar (green free, orange heavy), the lock screen's day name and the clock tile's temperature are the temperature, and the status bar's battery turns yellow when it won't last until your bedtime.", "lyOn", true, null));
        colour.addView(switchItem("Day / night cycle", "The accent follows the sun: cyan by day with a softer glow, your accent's brighter night colour after dark (cyan turns magenta), blended through dusk and dawn.", "msCycle", true, null));
        look.addView(switchItem("Number-nerd clock", "The clock tile glitches for a moment when the time, read as a number, is prime, a palindrome, Fibonacci, a square, a power of two, 12:34, 03:14 or 13:37, and names it; its detail face says why (or factorises an ordinary minute).", "msNerdClock", true, null));
        look.addView(switchItem("Glitch FX", "Changing text decodes through glyphs: pivot names, settings pages, tiles as they arrive.", "msGlitch", true, null));
        cards.addView(switchItem("Notification cards", "New notifications drop in at the top of start as cards: tap opens, swipe up collects, swipe sideways clears.", "msShards", true, null));
        cards.addView(switchItem("Cards replace pop-ups", "While Android's own pop-ups are off (adb: settings put global heads_up_notifications_enabled 0), the TN-HUD pull-down service shows each notification that would have popped up as a card over any app, with quick replies on messages. Needs TN-HUD Link 6.", "popShards", true, null));
        sbar.addView(switchItem("HUD status bar", "TN-HUD's own status bar over One UI's (clock, notification squares in each app's colour, call / DND / ringer / VPN flags, network, battery cells). Takes no touches; hides while an app is fullscreen. Needs the TN-HUD pull-down service.", "sbOn", true, null));
        sbar.addView(switchItem("Status bar: live slot", "Between the count and the flags: a running timer, the next turn, the next bus at your stop, your walk, an event within 30 minutes, or your headphones\u2019 battery.", "sbLive", true, null));
        now.addView(switchItem("Spending tile", "Always on now: spent this week, today and this month, from your payment notifications; tap for the week by shop.", "nowSpend", true, null));
        now.addView(switchItem("Situation on now", "While something is happening (the next turn, a running timer, your walk or run, driving, a meeting), it leads the now page. Same rules as the situational lock screen.", "msSitu", true, null));
        now.addView(switchItem("Learn what you open", "TN-HUD counts which apps and tiles you open at which time, place and with which devices, to choose the apps and tiles on now and the app list\u2019s \u201cfor now\u201d row. Kept on the phone.", "msMorph", true, null));
        now.addView(switchItem("Morning briefing", "After the first unlock of the day, when it is before noon, for 90 minutes or until tapped: the day's temperature range, the first event, when to leave and the messages that came in overnight.", "dyBrief", true, null));
        now.addView(switchItem("Evening shutdown", "At home from 20:30 until tapped: tomorrow's first event, the to-dos still open, whether an alarm is set and the battery.", "dyShut", true, null));
        now.addView(switchItem("Mark guesses", "A tile now shows from a learnt guess rather than a rule gets a dashed accent edge; the shorter the dashes, the less sure the guess. Hold it for why. Every pivot's tiles stay at the same level.", "nwFade", true, null));
        now.addView(switchItem("Fade when now rearranges", "When now changes by itself while you look, it fades out and back in rearranged, rather than tiles gliding across one another.", "nwFadeMove", true, null));
        now.addView(switchItem("Put it back", "When now rearranges itself while you look, the line under the title offers \u201cput it back\u201d for ten seconds.", "nwUndo", true, null));
        cm.addView(text("App switcher: swipe sideways along the status bar (pull-down service on), or map it to a launcher gesture or glyph. Alarms and timers are Samsung Clock's: tap the clock tile for its alarms, or use the Timer tile.", 13, onSurfaceVar, false));
        cm.addView(chipItem("Switcher tile sizes", "By use: the app you used most today is the large tile, the rest smaller and dimmer. Recent: the same by when you last used it. Same: every app one wide tile.", "swSize", 0, new int[]{0, 1, 2}, new String[]{"By use", "Recent", "Same"}));
        cm.addView(switchItem("Switcher pairs", "Two open apps you hop between six times a day become one wide tile that opens them side by side.", "swPairs", true, null));
        phone.addView(switchItem("TN-HUD as the phone app", "Dialler (keypad with contact suggestions, recent calls, contacts) and the full call screen in the holo look: hold to accept or reject, mute, speaker / Bluetooth, keypad, hold, add, proximity screen-off. Spam and scam blocking stays with Samsung's Phone (it keeps the call-screening role, so calls it blocks never reach TN-HUD; set its spam protection to block rather than only label). Call recording and Bixby text call stay with Samsung's Phone. Off: Android asks which app; pick Phone to go back.", "tnDialer", false,
                new Runnable() { public void run() {
                    if (sp.getBoolean("tnDialer", false) && !DialerAct.isDefault(SetWallpaper.this)) { try { startActivityForResult(DialerAct.roleIntent(SetWallpaper.this), 44); } catch (Throwable ignored) { } }
                    else if (!sp.getBoolean("tnDialer", false) && DialerAct.isDefault(SetWallpaper.this)) {
                        try { startActivity(new Intent("android.settings.MANAGE_DEFAULT_APPS_SETTINGS")); } catch (Throwable t) { try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Throwable ignored) { } }
                    }
                } }));
        cards.addView(switchItem("Cards over fullscreen apps", "Off: games and videos that hide the status bar aren't interrupted.", "popFull", false, null));
        cm.addView(switchItem("Privacy alerts", "A slow red pulse around start while any app has the camera or the microphone open.", "msNetwatch", true, null));
        cm.addView(switchItem("Level", "A level and XP bar at the top of start, earned from steps and time away from the screen.", "msCred", true, null));
        cards.addView(switchItem("Notification feed", "Notifications in the panel as cards: swipe right to open, left to dismiss.", "msFixer", true, null));
        cards.addView(switchItem("Gig lines", "With the fixer feed and the on-device model on, each card gets a one-line gig in the feed's netrunner voice (\u201ccourier run, package inbound, 14:00 drop\u201d), its facts kept. Secret and lock-hidden notifications are never read.", "askGigs", true, null));
        phone.addView(switchItem("Holo call screen", "Incoming calls full screen in the tile look, with answer and decline bars. Asks for phone, call log and answer-calls access; needs the TN-HUD pull-down service.", "hcOn", false,
                new Runnable() { public void run() { if (sp.getBoolean("hcOn", false)) requestPermissions(new String[]{"android.permission.READ_PHONE_STATE", "android.permission.READ_CALL_LOG", "android.permission.ANSWER_PHONE_CALLS", "android.permission.READ_CONTACTS"}, 9); } }));
        // ---- the pager buzz: who is on it (tap for their dossier), and adding someone
        phone.addView(text("Pager buzz", 16, onSurface, true));
        phone.addView(body("Chosen people's messages and calls also buzz in their own pattern (their initial in Morse, a heartbeat, knocks), after the phone's own buzz. Never in silent mode or with Do Not Disturb on. Set it in a person's dossier: search for them, or add someone here."));
        final LinearLayout pgList = new LinearLayout(this);
        pgList.setOrientation(LinearLayout.VERTICAL);
        phone.addView(pgList);
        final Runnable pgRefresh = new Runnable() { public void run() {
            pgList.removeAllViews();
            for (final People.Person p : People.pager(SetWallpaper.this)) {
                TextView r = text(p.name + "  \u00b7  " + People.PATTERNS[Math.max(0, Math.min(People.PATTERNS.length - 1, p.pattern))], 15, onSurface, false);
                r.setPadding(0, px(10), 0, px(10));
                r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    People.open(SetWallpaper.this, android.provider.ContactsContract.Contacts.getLookupUri(0, p.key));
                } });
                pgList.addView(r);
            }
        } };
        onResumeHooks.add(pgRefresh);
        pgRefresh.run();
        phone.addView(button("Add someone\u2026", 1, new View.OnClickListener() { public void onClick(View v) {
            try { startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI), RC_PAGER); } catch (Throwable ignored) { }
        } }));
        cm.addView(switchItem("Widgets flip", "Android widgets on start turn over to their app's name now and then, like live tiles (never while you use them).", "msWidgetFlip", true, null));
        look.addView(switchItem("Reduce motion", "No sliding tiles, text decoding, tilt parallax or sliding pages; now's changes fade instead of moving. Also on whenever Android's animations are removed (Accessibility).", "msCalm", false,
                new Runnable() { public void run() { Metro.calm(SetWallpaper.this); } }));
        look.addView(switchItem("Morning boot", "The first unlock of the day opens start behind a second and a half of boot lines with the day's numbers: sleep, alarm, battery, weather, messages, the first event. A tap skips it; never with reduce motion.", "msBoot", true, null));
        feel.addView(switchItem("Haptics", "A light tick when you press a tile, a firmer one when the page changes.", "msHaptics", true, null));
        feel.addView(switchItem("Sounds", "Short synthesised UI sounds; pick one per event below, or turn single ones off. Quiet in silent and vibrate mode.", "msSound", false, null));
        String[] sndHelp = {"A tile, row or button press.", "Swiping between sys, start and sky.", "The sys sheet, actions, diagnostics or replay opening."};
        for (int e = 0; e < MetroFx.EVENTS.length; e++)             // each event: its own sound or off; picking one plays it
            feel.addView(pickItem("Sound: " + MetroFx.EVENTS[e].toLowerCase(Locale.getDefault()) + " \u00b7 " + sndHelp[e], "msSnd" + e, MetroFx.DEFAULTS[e], MetroFx.SOUNDS));
        if (sndPreview == null) {
            sndPreview = new SharedPreferences.OnSharedPreferenceChangeListener() {
                public void onSharedPreferenceChanged(SharedPreferences p, String k) {
                    if (k != null && k.startsWith("msSnd")) MetroFx.play(SetWallpaper.this, p.getInt(k, 0));
                }
            };
            sp.registerOnSharedPreferenceChangeListener(sndPreview);
        }
        cm.addView(switchItem("Freeze start", "No pinning, dragging, resizing or unpinning on the start, sky and sys pages; tiles still open and show their menus.", "msFrozen", false, null));
        LinearLayout cln = card("Home app", "Use the HUD as your home app: it owns the touches (no icons in the way), swipe left / right changes tabs, swipe up opens the app drawer with search, long-press for the menu. The lock screen stays the live wallpaper, so keep TN-HUD set as wallpaper too.");
        final TextView lnState = text("", 14, onSurfaceVar, true);
        cln.addView(lnState);
        onResumeHooks.add(new Runnable() { public void run() {
            Intent hi = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(hi, 0);
            boolean ours = ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
            lnState.setText(ours ? "\u2713 TN-HUD is your home app" : "Not the home app");
            lnState.setTextColor(ours ? primary : onSurfaceVar);
        } });
        LinearLayout rln = row();
        rln.addView(button("Choose home app", 1, new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS)); }
            catch (Exception e) { try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } catch (Exception ignored) { } }
        } }));
        cln.addView(rln);

        // ---- app drawer
        LinearLayout cdr = card("App drawer", "Swipe up (by default). It opens on a 4 x 2 grid of apps for this moment and an A\u2013Z strip down the right edge: slide your thumb along the letters to filter the list, slide left onto an app and lift to open it. Back clears the letter. Tap the search field for the keyboard; Enter opens the top match.");
        cdr.addView(switchItem("Keyboard when it opens", "Off: the drawer opens for the thumb, the keyboard comes up when you tap the search field.", "lnKeyboard", false, null));
        cdr.addView(chipItem("Order", "A\u2013Z under letters, or by group (Samsung, social & chat, camera & photos, work, music & video, maps & travel, money, games, news & reading, tools), A\u2013Z inside each. Hold an app \u203a Move to group\u2026 when a guess is wrong; hold a group's header to move it up or down, or hide it.", "lnOrder", 0, new int[]{0, 1}, new String[]{"A\u2013Z", "By group"}));
        cdr.addView(switchItem("Apps with news", "Apps with something new (a badge) float into one section at the top of the drawer; tap a badge to see what is new.", "lnNews", true, null));
        cdr.addView(switchItem("Frequent apps", "Top 5 at the start of the drawer, counted on this phone.", "lnFrequent", true, null));
        cdr.addView(switchItem("Search finds hidden apps", null, "lnSearchHidden", true, null));
        cdr.addView(switchItem("App list: icons only", "The app list shows the apps' own icons in a grid of five, no names (searching still lists names).", "msDrawerIcons", false, null));
        cdr.addView(switchItem("Item rarity", "The app list tints apps by how much you use them: common, uncommon, rare, epic, legendary.", "lnRarity", true, null));
        cdr.addView(switchItem("Badges", "Unread counts in the app drawer and on the shortcut row.", "lkBadges", true, null));
        LinearLayout rln2 = row();
        rln2.addView(button("Unhide all apps", 2, new View.OnClickListener() { public void onClick(View v) {
            SharedPreferences.Editor e = sp.edit();
            for (String k : sp.getAll().keySet()) if (k.startsWith("lh_")) e.remove(k);
            e.apply();
        } }));
        cdr.addView(rln2);
        divider(cdr);
        final TextView packState = text("", 14, onSurfaceVar, false);
        packState.setPadding(0, px(8), 0, px(4));
        cdr.addView(packState);
        final Runnable packPaint = new Runnable() { public void run() {
            String pk = sp.getString("lnIconPack", ""), name = null;
            for (String[] p : IconPacks.list(SetWallpaper.this)) if (p[1].equals(pk)) name = p[0];
            packState.setText("Icon pack: " + (pk.isEmpty() ? "none (apps' own icons)" : name == null ? pk + " (not installed)" : name)
                    + ". Frame and colour apply on top; long-press an app for \u201cIcon: keep the original\u201d.");
        } };
        onResumeHooks.add(packPaint);
        LinearLayout rpk = row();
        rpk.addView(button("Choose icon pack", 1, new View.OnClickListener() { public void onClick(View v) {
            final java.util.List<String[]> L = IconPacks.list(SetWallpaper.this);
            String[] names = new String[L.size() + 1];
            names[0] = "None";
            int cur = 0;
            String pk = sp.getString("lnIconPack", "");
            for (int i = 0; i < L.size(); i++) { names[i + 1] = L.get(i)[0]; if (L.get(i)[1].equals(pk)) cur = i + 1; }
            glass().list("Icon pack", names, cur, new Glass.Pick() { public void on(int w) {
                sp.edit().putString("lnIconPack", w == 0 ? "" : L.get(w - 1)[1]).apply();
                packPaint.run();
            } }).show();
        } }));
        cdr.addView(rpk);

        // ---- pull-down, quick toggles, tiles
        LinearLayout csh = card("Panel everywhere", "The HUD panel (notifications, toggles, media) over any app, and quick toggles that really switch.");
        final TextView shState = text("", 14, onSurfaceVar, false);
        shState.setPadding(0, px(4), 0, px(4));
        csh.addView(shState);
        LinearLayout rsh = row();
        rsh.addView(button("Accessibility settings", 1, new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception ignored) { }
        } }));
        csh.addView(rsh);
        csh.addView(switchItem("Status bar tap", "Tap the status bar in any app to open the HUD panel; swiping down still opens One UI's shade. Needs \u201cTN-HUD pull-down\u201d switched on in accessibility settings; it reads no screen content.", "shOn", true, null));
        csh.addView(chipItem("Panel side", "Where the HUD panel slides in from, in the launcher and over apps. Left and right also open with a swipe in from that edge, a little above the middle.", "shSide", 0, new int[]{0, 1, 2, 3}, new String[]{"Top", "Bottom", "Left", "Right"}));
        csh.addView(chipItem("Tap area", "Part of the status bar that opens the HUD panel.", "shEdge", 0, new int[]{0, 1, 2}, new String[]{"Left half", "Whole top", "Right half"}));
        csh.addView(switchItem("Show the tap area", "Tints it cyan, to check where it sits.", "shShow", false, null));
        divider(csh);
        final TextView wsState = text("", 14, onSurfaceVar, false);
        wsState.setPadding(0, px(8), 0, px(4));
        csh.addView(wsState);
        LinearLayout rws = row();
        rws.addView(button("Allow changing settings", 1, new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) { }
        } }));
        csh.addView(rws);
        final TextView ssState = text("", 14, onSurfaceVar, false);
        ssState.setPadding(0, px(8), 0, px(4));
        csh.addView(ssState);
        TextView adb = text(Toggles.ADB_GRANT, 12, onSurface, false);
        adb.setTypeface(MetroShade.mono(this));
        adb.setTextIsSelectable(true);
        csh.addView(adb);
        LinearLayout rss = row();
        rss.addView(button("Copy adb command", 2, new View.OnClickListener() { public void onClick(View v) {
            try {
                ((android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("adb", Toggles.ADB_GRANT));
                Metro.toast(SetWallpaper.this, "Copied");
            } catch (Throwable ignored) { }
        } }));
        csh.addView(rss);
        divider(csh);
        TextView tiles = text("Quick settings tiles: open Android's quick settings, tap the edit (pencil) button and drag in \u201cHUD panel\u201d and \u201cHUD launcher\u201d.", 14, onSurfaceVar, false);
        tiles.setPadding(0, px(8), 0, px(8));
        csh.addView(tiles);
        onResumeHooks.add(new Runnable() { public void run() {
            boolean on = ShadeService.instance != null;
            shState.setText(on ? "\u2713 TN-HUD pull-down is on" : "TN-HUD pull-down is off (accessibility settings \u203A installed apps). On Android 13+, a sideloaded app may first need App info \u203A \u22EE \u203A Allow restricted settings.");
            shState.setTextColor(on ? primary : onSurfaceVar);
            boolean w = Toggles.canWrite(SetWallpaper.this), sc = Toggles.canSecure(SetWallpaper.this);
            wsState.setText((w ? "\u2713 " : "") + "Auto-rotate, adaptive brightness and the brightness slider" + (w ? " are on." : " need \u201cModify system settings\u201d."));
            wsState.setTextColor(w ? primary : onSurfaceVar);
            ssState.setText((sc ? "\u2713 Battery saver and location toggles are on." : "Battery saver and location need a one-time grant from a computer (USB debugging on):"));
            ssState.setTextColor(sc ? primary : onSurfaceVar);
        } });

        // ---- gestures
        LinearLayout cgs = card("Gestures", "Swipes down from the top of start, and home pressed on start. Notifications and quick settings open Android's own panels where the phone allows it.");
        cgs.addView(text("NFC scenes", 16, onSurface, true));
        cgs.addView(body("Write a cheap NFC sticker and touch it to run a scene. Bedside: Do Not Disturb until the alarm, night mode and the alarm check (touch again in the morning to undo). Front door: what you usually carry that isn't with you, when to leave, open to-dos. Desk: 90 minutes of focus and the work tab (touch again to end). Search \u201cscene bed\u201d runs one without a tag."));
        for (int sc = 0; sc < Scenes.NAMES.length; sc++) {
            final String scn = Scenes.NAMES[sc];
            cgs.addView(button("Write " + Scenes.TITLES[sc].toLowerCase(Locale.getDefault()) + " tag", 1, new View.OnClickListener() { public void onClick(View v) {
                startActivity(new Intent(SetWallpaper.this, Scenes.Write.class).putExtra("scene", scn));
            } }));
        }
        for (int gi : new int[]{1, 2, 5}) cgs.addView(gestureItem(gi));   // the ones start uses: down left, down right, home

        // ---- glyphs (drawn on the HUD home, which start now covers): retired, not shown

        // ================================================================ lock
        page(host, "Lock screen", "Space weather, sky events and tiles");
        LinearLayout cl = card("Lock screen", "Aurora verdict, Kp trace, solar wind, X-ray flares and NOAA scales; ISS, Tiangong and Starlink-train passes; twilight, darkness, meteors, moon; time scales. Sky events need a city or live location (Places & weather).");
        cl.addView(switchItem("Topographic map", "The terrain around you as contour lines behind the lock screen: shaded by the Sun where it is, your height's line, the snow line, today's climb, cloud shadows drifting with the wind, valley fog, a light sweep at sunrise and sunset, a tilt parallax, your paths (the one recording draws itself), home, work and you. Elevation tiles from the AWS open data set (fetched once per area).", "lkTopo", true, null));
        cl.addView(chipItem("Map style", "Ridgelines: the terrain as stacked elevation profiles in the lower half, the clock on plain black. Contours: the map from above, fading in below the clock and tiles.", "lkTopoStyle", 1, new int[]{1, 0}, new String[]{"Ridgelines", "Contours"}));
        cl.addView(switchItem("The day's signature", "A faint flow field behind the lock screen, new every day and growing through it: the steps so far set its strands, the day's events how wild it turns, the wind its drift, the temperature its warmth.", "lkSignature", true, null));
        cl.addView(switchItem("Motion alert", "Flag movement after the phone has been still for 3 s.", "lockMotion", true, null));
        divider(cl);
        final TextView dataStatus = text("", 14, onSurfaceVar, false);
        dataStatus.setPadding(0, px(8), 0, px(4));
        cl.addView(dataStatus);
        onResumeHooks.add(new Runnable() { public void run() { dataStatus.setText(dataStatusText()); } });

        LinearLayout ct = card("Arrange tiles", "What the lock screen shows; the options follow the look you pick.");
        ct.addView(chipItem("Lock screen look", "Tiles: live tiles that change with the time of day (weather and sun by day, aurora, darkness and passes at night), the newest notifications flipping through a wide tile, unread squares per app and a big light clock. HUD: the animated ring and the options below.", "lkLook", 1, new int[]{1, 0}, new String[]{"Tiles", "HUD"}));
        final LinearLayout mBox = new LinearLayout(this), hBox = new LinearLayout(this);   // Tiles-look and HUD-look options; only the chosen look's show
        mBox.setOrientation(LinearLayout.VERTICAL); hBox.setOrientation(LinearLayout.VERTICAL);
        ct.addView(mBox); ct.addView(hBox);
        final Runnable lookVis = new Runnable() { public void run() { boolean m = sp.getInt("lkLook", 1) == 1; mBox.setVisibility(m ? View.VISIBLE : View.GONE); hBox.setVisibility(m ? View.GONE : View.VISIBLE); } };
        lookVis.run();
        if (lookPrefs == null) { lookPrefs = new SharedPreferences.OnSharedPreferenceChangeListener() { public void onSharedPreferenceChanged(SharedPreferences p, String k) { if ("lkLook".equals(k) && lookVisNow != null) lookVisNow.run(); } }; sp.registerOnSharedPreferenceChangeListener(lookPrefs); }
        lookVisNow = lookVis;
        subhead(mBox, "Notifications");
        mBox.addView(switchItem("Notification tile", "The newest notifications slide through a wide tile in each app's colour. Swipe it to step through, tap to open after unlocking, hold to dismiss.", "lkNotes", true, null));
        mBox.addView(switchItem("Show titles", "Off: the app name only, no sender, subject or message on the lock screen.", "lkNoteTitle", true, null));
        mBox.addView(switchItem("Show message text", "Two lines of the message under the sender. Anyone holding the phone can read them.", "lkNoteText", true, null));
        mBox.addView(switchItem("Messages only", "Only notifications you can reply to (chats, SMS).", "lkNoteMsgs", false, null));
        mBox.addView(chipItem("How many", null, "lkNoteN", 4, new int[]{1, 3, 4, 6}, new String[]{"1", "3", "4", "6"}));
        mBox.addView(switchItem("Quick replies", "The replies Android suggests for a message (the app's own and Android's smart replies) as chips; a tap asks for the unlock, then sends it through TN-HUD Link.", "lkReply", true, null));
        mBox.addView(switchItem("Notification cards", "A notification that comes in while the lock screen is up drops in as a card, types itself out, then settles into the notification tile.", "lkShard", true, null));
        mBox.addView(switchItem("Notification stack", "Every notification in one card stack: the newest important one on top; swipe sideways for the next or the last (it wraps round), the count shows where you are. The quiet ones are also summed up in one line on the right above your devices (tap it for the panel). Off: the card steps through them by itself.", "lkStack", true, null));
        mBox.addView(switchItem("Lyrics", "Under the playing track: the line being sung, typing itself out, and the next one, from LRCLIB (the track's title, artist, album and length are sent once per track).", "lkLyrics", true, null));
        mBox.addView(switchItem("Digest", "Every notification gets its own tile while there is room; notifications you can't reply to and that aren't urgent that don't fit share one card (\u201c6 from Shop, News\u201d) after the rest; tap it for the panel.", "lkDigest", true, null));
        mBox.addView(switchItem("Raise to peek", "Picking the phone up drops the newest notification in again for three seconds (Samsung's pick-up sensor).", "lkPeek", true, null));
        subhead(mBox, "Tiles and the status line");
        mBox.addView(switchItem("What to wear", "Mornings, the weather beside the clock says what to wear for the rest of your day (the coldest it gets with the wind, rain and from when).", "lkWear", true, null));
        mBox.addView(binItem());
        mBox.addView(switchItem("Status line", "Focus tab, Do Not Disturb and scheduled Termux jobs, in one line under the date; tap it for weather, then air quality and space weather. No alarm: Samsung Clock reports its bedtime reminder as the next alarm.", "lkDaemon", true, null));
        mBox.addView(text("Hold the status line for glyphs: draw a letter to open an app (C camera, M music, P phone, S messages, B browser, L maps, Z settings, O home). Playing music adds keys and a bar to scrub; swipe a notification up to dismiss it, down to snooze it for an hour.", 13, onSurfaceVar, false));
        mBox.addView(switchItem("Hike summary", "After a hike (3 km or 100 m climbed today) the status line shows the day's distance, climb and time.", "lkHike", true, null));
        mBox.addView(switchItem("Depth", "The day name, huge and faint behind the clock, and the \u201clocked\u201d word drift against each other as you tilt the phone (needs Motion alert, which runs the motion sensor on the lock screen).", "lkDepth", true, null));
        mBox.addView(switchItem("Tap a moment to open it", "A moment on the lock screen (departures, leave by, a dry window\u2026) opens its app or page after the unlock, as on now.", "lkTapOpen", true, null));
        mBox.addView(chipItem("Keep the lock screen on", "One UI turns an untouched lock screen off after about 10 s, whatever the screen timeout is. With the tile lock screen (and the TN-HUD pull-down service on), TN-HUD keeps it on this long after it wakes, and again after each touch on the tiles.", "lkAwake", 30, new int[]{0, 15, 30, 60}, new String[]{"System", "15 s", "30 s", "60 s"}));
        mBox.addView(switchItem("Touch the tiles", "Needs the TN-HUD pull-down service (Permissions): a transparent layer over the lock tiles takes taps, swipes and holds; the rest of the lock screen works as before.", "lkTouch", true, null));
        subhead(mBox, "Situations");
        mBox.addView(switchItem("Situational lock", "The lock screen becomes what the phone is doing: navigating (the next turn, full screen), driving (a car's Bluetooth: the track and the next event, no message text), listening on headphones (three huge bands for previous, play / pause and next, drag for volume), a meeting on now (its time left), late at home (a quiet clock and the one message that matters), and a dim, muted slate at night elsewhere. Nothing changes the ringer by itself.", "lkSitu", true, null));
        mBox.addView(multiItem("Situations", "Which moments change the lock screen.", new String[]{"Timer: big countdown", "At a stop: departures (EFA / Entur)", "Walking or running", "Listening: transport bands", "Late at home: ambient", "Night (23\u201306): dim, muted"}, new String[]{"lkSituTimer", "lkSituTransit", "lkSituMove", "lkSituListen", "lkSituAmbient", "lkSituNight"}, null, null));
        subhead(mBox, "If it is lost");
        mBox.addView(switchItem("Failed unlocks", "Counts failed PIN, pattern or password attempts (not fingerprint or face misses) and shows them on the lock screen, then once on start after you unlock. Needs TN-HUD as a device admin with the login-watch policy only; while it is active Android won't uninstall TN-HUD until you turn it off here.", "lkBreach", false,
                new Runnable() { public void run() {
                    boolean on = sp.getBoolean("lkBreach", false), act = BreachAdmin.active(SetWallpaper.this);
                    if (on && !act) {
                        try { startActivity(new android.content.Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, BreachAdmin.name(SetWallpaper.this))
                                .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Failed unlocks: TN-HUD counts failed unlock attempts. It can't see or change your PIN, and does nothing else.")); }
                        catch (Throwable ignored) { }
                    } else if (!on && act) {
                        try { ((android.app.admin.DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE)).removeActiveAdmin(BreachAdmin.name(SetWallpaper.this)); } catch (Throwable ignored) { }
                        sp.edit().remove("brN").remove("brPendN").apply();
                    }
                } }));
        mBox.addView(text("Owner card: hold the status line above the lock tiles to show it; any tap closes it.", 13, onSurfaceVar, false));
        String[][] owner = {{"lkOwnerName", "Owner name"}, {"lkOwnerIce", "Emergency contact (name and number)"}, {"lkOwnerNote", "If found (e.g. reward, email)"}};
        for (final String[] of : owner) {
            final EditText oe = outlinedField(mBox, of[1], sp.getString(of[0], ""));
            oe.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence a, int b, int c2, int d) { }
                public void onTextChanged(CharSequence a, int b, int c2, int d) { }
                public void afterTextChanged(android.text.Editable e) { sp.edit().putString(of[0], e.toString().trim()).apply(); }
            });
        }
        final LinearLayout plc = card("Places", "Home, work and the places you name: what each one changes and its Wi-Fi. Arrivals are noticed as they happen (Android\u2019s proximity alerts), whatever look you use.");
        devs.addView(switchItem("Device batteries", "Bluetooth devices with the phone (earbuds, watch, car) and their batteries, and where and when the usual ones were last seen. Kept on the phone only.", "dvOn", true, new Runnable() { public void run() {
            if (sp.getBoolean("dvOn", true) && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != 0) requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 61);
        } }));
        devs.addView(switchItem("Carry check", "A minute after you leave home Wi-Fi, TN-HUD looks for your usual devices (connected, or found in a short Bluetooth scan) and warns on the lock screen about any that aren't with you. Home is learnt from where the phone spends the night. Earbuds asleep in a closed case may not be found.", "dvCarry", true, new Runnable() { public void run() {
            if (sp.getBoolean("dvCarry", true) && (checkSelfPermission("android.permission.BLUETOOTH_SCAN") != 0 || checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != 0))
                requestPermissions(new String[]{"android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"}, 62);
        } }));
        {
            LinearLayout br = new LinearLayout(this);
            br.setOrientation(LinearLayout.HORIZONTAL);
            br.setPadding(px(16), 0, px(16), px(8));
            br.addView(button("This Wi-Fi is home", 2, new View.OnClickListener() { public void onClick(View v) {
                String s = Devices.ssid(SetWallpaper.this);
                if (s == null) { Metro.toast(SetWallpaper.this, Priv.ready() ? "Not on Wi-Fi" : "Android hides this Wi-Fi's name from TN-HUD (it can with a VPN on): start Shizuku, or use Home is here"); return; }
                sp.edit().putString("dvHome", s).apply();
                Metro.toast(SetWallpaper.this, "Home: " + s);
            } }));
            br.addView(button("What I carry…", 2, new View.OnClickListener() { public void onClick(View v) { carryPicker(); } }));
            devs.addView(br);
        }
        days.addView(switchItem("Side quests", "Every Saturday a named place within 1.5 km you've never been to (a caf\u00e9, park, viewpoint, museum, artwork, bookshop\u2026) becomes your quest; get within 60 m and it's unlocked on your map (search \u201cside quests\u201d). To find places, OpenStreetMap is asked once a week with your position rounded to about 100 m.", "sqOn", true, null));
        days.addView(switchItem("Trips and packing", "Your next trip in the calendar (multi-day events, flights, trains, hotels, \u201cto Oslo\u201d) gets a packing list from the nights, the forecast there, the plug and your past trips, and a brief from Wikivoyage told by the on-device model (search \u201ctrip\u201d). The day before, a nudge. Only the city's name and coordinates leave the phone (Open-Meteo, Wikivoyage, Nager.Date).", "trOn", true, null));
        cam.addView(switchItem("Postcards", "The day after a trip, its photos: pick one and the on-device model writes a few lines from the trip; send it as a postcard (the photo on card, a stamp and a postmark, saved to Pictures/TN-HUD) or as the photo with the text, with WhatsApp, Signal or anything else. Also Share \u203a Postcard in Samsung Gallery, or search \u201cpostcard\u201d.", "pcOn", true, null));
        cam.addView(switchItem("Fujifilm camera", "A film-simulation recipe for the light outside now and a light meter (search \u201cfilm recipe\u201d, \u201clight meter\u201d), a weekly photo assignment with the side quest, a note when Fujifilm puts out new X-T50 firmware, and the camera kit on trip packing lists when you've shot with it in the last 60 days.", "fjOn", true, null));
        cam.addView(switchItem("Where each photo was taken", "The camera has no GPS: when its JPEGs (DSCF\u2026) reach the phone, TN-HUD finds where you were at each shutter time from your paths and a light log of the phone's position (kept 60 days, on the phone only) and, after Android asks you once per batch, writes it into the photos, so Samsung Gallery shows them on its map. Photos that already have a position are left alone.", "gtOn", true, null));
        cam.addView(switchItem("Stars tonight", "On the Camera page: tonight's dark, moonless and clear hours, when the Milky Way's core is up, and the longest exposure before stars trail (NPF rule for the X-T50); a note from 15:00 when an hour or more is clear.", "fjAstro", true, null));
        days.addView(switchItem("Flight mode by itself", "On at take-off, off after landing, from the barometer: a plane's cabin climbs to about 2,000 m of pressure within minutes, and comes back down on landing. Only with a flight in an airline, travel or Wallet notification, or after take-off speed, so a cable car doesn't count. Switches with Shizuku; without it, a notification takes you to the setting. It is only switched off again if TN-HUD switched it on.", "afOn", true, null));
        days.addView(switchItem("Out of the window", "During a flight, a quiet notification names the town below and the cities, peaks and lakes to the left and right. The day before you fly, OpenStreetMap is asked once for what lies along the route (only that corridor, rounded to about 10 km, is sent); in the air the GPS does the rest, offline.", "wsOn", true, null));
        days.addView(switchItem("Jet-lag plan", "Before a trip 3 hours or more away in time, bed and the alarm move an hour a day towards it (up to 3 days; going east the smart alarm rings earlier). Once you're there, a morning note says when to get daylight and when to keep it dim, until your body clock has caught up.", "jlOn", true, null));
        days.addView(switchItem("Weekend plan", "Friday afternoon, a plan for Saturday and Sunday: a walk in the driest free hours, dinner somewhere open, and someone you haven't seen in a while to ask, with ADD, SWAP, GO and INVITE (search \u201cweekend\u201d). Your position, rounded to about 1 km, goes to Open-Meteo; places come from OpenStreetMap.", "wkOn", true, null));
        days.addView(switchItem("Week ahead", "Sunday from 17:00: the coming week's days, events (JOIN for Teams, Zoom and Meet links), weather, bins, bills, birthdays and trips, with one line on it (search \u201cweek ahead\u201d).", "waOn", true, null));
        days.addView(switchItem("Smart alarm", "When the morning needs more time (snow or ice, heavy rain, an early first event, or an RNV or DB disruption before you leave), TN-HUD rings up to 45 minutes before your alarm, which stays as it is (Clock, Sleep Cycle\u2026). The night before, a notification with UNDO.", "saOn", true, null));
        ears.addView(switchItem("Morning radio", "The first time Bluetooth headphones connect between 05:00 and 11:00, a one-minute briefing read aloud: weather and what to wear, your first event, bins, bills, trips, this week's side quest; written by the on-device model as a radio host when Ask is on. Music pauses for it; a press on the headphones stops it. Search \u201cradio\u201d to hear it now.", "radOn", true, null));
        ears.addView(switchItem("Messages in your ears", "With headphones on and the screen off, new messages are read out quietly (\u201cAnna on WhatsApp: running ten minutes late\u201d); music ducks under them, a press on the headphones stops it. Never secret or lock-hidden ones, not during Do Not Disturb, focus or a call.", "earOn", true, null));
        plc.addView(switchItem("Loud outside work", "When you leave work (more than 200 m from it), the ringer goes back to sound (not silent or vibrate; the volume stays as it is). Only on the way out: silencing the phone elsewhere still sticks.", "rgLoud", true, null));
        plc.addView(text("Home and work drive departures, leave-now, the carry check, loud outside work and place to-dos (\u201ckeys @home\u201d). Set them here (while you're there, or by address), or let TN-HUD learn them: home from the Wi-Fi the phone sleeps on, work from weekday hours. Being on a place's Wi-Fi counts as being there. Google's saved Home and Work can't be read by other apps.", 13, onSurfaceVar, false));
        final TextView placeState = text(Places.describe(this, "home") + "\n" + Places.describe(this, "work"), 13, onSurface, false);
        placeState.setPadding(px(16), px(4), px(16), px(4));
        plc.addView(placeState);
        final Runnable placeRefresh = new Runnable() { public void run() { placeState.setText(Places.describe(SetWallpaper.this, "home") + "\n" + Places.describe(SetWallpaper.this, "work")); } };
        {
            LinearLayout pr = new LinearLayout(this);
            pr.setOrientation(LinearLayout.HORIZONTAL);
            pr.setPadding(px(16), 0, px(16), px(8));
            for (final String w : new String[]{"home", "work"}) {
                final String cap = w.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + w.substring(1);
                pr.addView(button(cap + " is here", 2, new View.OnClickListener() { public void onClick(View v) {
                    Metro.toast(SetWallpaper.this, "Finding where you are\u2026");
                    Places.now(SetWallpaper.this, new Places.Got() { public void on(android.location.Location f) {
                        if (f == null) { Metro.toast(SetWallpaper.this, "No location fix: is location on? Or set it by address"); return; }
                        Places.set(SetWallpaper.this, w, f);
                        String s = Devices.ssid(SetWallpaper.this);              // this Wi-Fi is the place's too
                        if (s != null) sp.edit().putString("home".equals(w) ? "dvHome" : "plWifi_work", s).apply();
                        Metro.toast(SetWallpaper.this, cap + " set (\u00b1" + Math.round(f.getAccuracy()) + " m)" + (s == null ? "" : " \u00b7 Wi-Fi " + s));
                        placeRefresh.run();
                    } });
                } }));
                pr.addView(button(cap + " address\u2026", 2, new View.OnClickListener() { public void onClick(View v) { placeAddress(w, placeRefresh); } }));
            }
            pr.addView(button("Forget both", 2, new View.OnClickListener() { public void onClick(View v) {
                sp.edit().remove("pl_home").remove("pl_work").remove("plL_home").remove("plL_work").remove("plAcc_home").remove("plAcc_work")
                        .remove("plWifi_work").remove("plWN").remove("dvHome").remove("dvNights").apply();
                Metro.toast(SetWallpaper.this, "Home and work forgotten");
                placeRefresh.run();
            } }));
            android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            hsv.addView(pr);
            plc.addView(hsv);
            // ---- your places and what each does: tap one for its profile
            plc.addView(text("Places and profiles: tap a place to choose what changes there (ringer, Do Not Disturb, the start pivot, the lock look); it changes back when you leave. Name other places while you're there.", 13, onSurfaceVar, false));
            final LinearLayout spotBox = new LinearLayout(this); spotBox.setOrientation(LinearLayout.VERTICAL);
            plc.addView(spotBox);
            final Runnable[] spotFill = new Runnable[1];
            spotFill[0] = new Runnable() { public void run() {
                spotBox.removeAllViews();
                for (final String pl : Spots.places(SetWallpaper.this)) {
                    TextView t = text(pl.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + pl.substring(1) + " \u00b7 " + Spots.describe(SetWallpaper.this, pl), 14, onSurface, false);
                    t.setPadding(px(16), px(10), px(16), px(10));
                    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { profileDialog(pl, spotFill[0]); } });
                    spotBox.addView(t);
                }
            } };
            spotFill[0].run();
            LinearLayout sr = new LinearLayout(this); sr.setPadding(px(16), 0, px(16), px(8));
            sr.addView(button("A place here\u2026", 2, new View.OnClickListener() { public void onClick(View v) { placeHere(spotFill[0]); } }));
            plc.addView(sr);
            plc.addView(switchItem("Notice arrivals at once", "Android watches a 200 m circle round each place and wakes TN-HUD when you cross it, so a place's profile and the carry check don't wait for you to open the phone. State: " + Fences.state(this) + ".", "gfOn", true, new Runnable() { public void run() {
                Fences.arm(SetWallpaper.this);
                if (sp.getBoolean("gfOn", true) && checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") != 0) {
                    if (checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != 0) requestPermissions(new String[]{"android.permission.ACCESS_FINE_LOCATION"}, 63);
                    else requestPermissions(new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, 64);   // Android opens its page: choose "Allow all the time"
                }
            } }));
            final TextView cm0 = text(Commute.describe(this), 13, onSurfaceVar, false);
            cm0.setPadding(px(16), px(4), px(16), px(8));
            plc.addView(switchItem("Commute", "TN-HUD learns the stop you leave from and when, per weekday. On those mornings the lock screen shows its next departures before you leave, and a notification warns when they run late.", "cmOn", true, null));
            plc.addView(cm0);
        }
        lockPrev = new PreviewView(this, true);
        hBox.addView(previewFrame(lockPrev));
        final LinearLayout lockList = new LinearLayout(this);
        lockList.setOrientation(LinearLayout.VERTICAL);
        hBox.addView(lockList);
        fillLockList(lockList);
        LinearLayout rt = row();
        rt.addView(button("Reset tiles", 2, new View.OnClickListener() { public void onClick(View x) {
            SharedPreferences.Editor e = sp.edit().remove("lkOrder");
            for (int i = 0; i < HudRenderer.LK_DEF.length; i++) e.remove("lkOn_" + i);
            e.apply(); fillLockList(lockList); } }));
        hBox.addView(rt);
        divider(hBox);
        hBox.addView(multiItem("Panels", "What the HUD look shows on the lock screen.", new String[]{"Clock & weather header", "Tonight timeline", "Kp trace", "Solar wind panel", "Time scales", "Charging row"}, new String[]{"lkClock", "lkNight", "lkKp", "lkWind", "lkTime", "lkCharge"}, null, null));
        divider(hBox);
        hBox.addView(textSizeItem("textScaleLock", -1, new int[]{-1, 85, 100, 115, 125}, "Home"));

        // ---- alerts
        LinearLayout cal = card("Alerts", "Notifications, checked every 15 minutes in the background (needs a connection). Satellite alerts arrive about 10 minutes before the visible part of the pass; Android may delay them a few minutes to save battery.");
        Runnable job = new Runnable() { public void run() { Alerts.ensureJob(SetWallpaper.this); } };
        cal.addView(multiItem("Sky alerts", "Aurora GO at most once a night; storms G2 or stronger; visible passes only; fresh Starlink trains.", new String[]{"Aurora GO", "Geomagnetic storms", "ISS & Tiangong passes", "Starlink trains"}, new String[]{"alAurora", "alStorm", "alPass", "alStarlink"}, new boolean[]{false, false, false, false}, job));
        divider(cal);
        cal.addView(switchItem("Quiet hours", null, "alQuiet", true, null));
        cal.addView(chipItem("Quiet from", null, "alQuietFrom", 23, new int[]{21, 22, 23, 0}, new String[]{"21:00", "22:00", "23:00", "00:00"}));
        cal.addView(chipItem("Quiet until", null, "alQuietTo", 7, new int[]{5, 6, 7, 8}, new String[]{"05:00", "06:00", "07:00", "08:00"}));
        final TextView alNote = text("", 14, error, false);
        cal.addView(alNote);
        onResumeHooks.add(new Runnable() { public void run() {
            boolean need = Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0;
            alNote.setText(need ? "Notifications are not allowed: see Settings \u203a Permissions." : "");
            alNote.setVisibility(need ? View.VISIBLE : View.GONE);
        } });
        LinearLayout ra2 = row();
        ra2.addView(button("Send test alert", 2, new View.OnClickListener() { public void onClick(View v) {
            Alerts.notify(SetWallpaper.this, Alerts.N_TEST, "TN-HUD test alert", "Sky alerts will look like this.");
        } }));
        cal.addView(ra2);

        // ================================================================ screen saver
        page(host, "Screen saver", "A nightstand at night, a desk deck by day, while charging");
        LinearLayout c4b = card("TN-HUD screen saver", "While charging: at night (from two hours before your bedtime, or in a dark room) a dim, muted slate clock with the alarm, sleep, tomorrow and charging; by day the weather, what's next, notifications, music, today and the phone. The hills' skyline sits faintly behind, and the face shifts a little each minute against burn-in. Tap to brighten (then tap a notification or the music keys); swipe up to leave.");
        LinearLayout r4b = row();
        r4b.addView(button("Screen saver settings", 1, new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_DREAM_SETTINGS)); }
            catch (Exception e) { try { startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)); } catch (Exception ignored) { } }
        } }));
        c4b.addView(r4b);
        c4b.addView(body("Then pick \u201cTN-HUD\u201d. Samsung: Settings \u203a Display \u203a Screen saver."));
        c4b.addView(chipItem("Face", "Life: Conway's Game of Life where every notification drops a glider in its app's colour; tap to drop one yourself. Paths: Dijkstra, A* and greedy search racing over your own streets from home to a corner (tap for another). \u201cLife by day\u201d keeps the nightstand at night and in a dark room.", "dsFaceMode", 0, new int[]{0, 1, 2, 3, 4}, new String[]{"Nightstand & desk", "Life by day", "Life", "Paths by day", "Paths"}));
        divider(c4b);
        c4b.addView(multiItem("Night", "What the nightstand shows.", new String[]{"Alarm and the sleep you'd get", "Sleep debt this week", "Tomorrow: first event, leave-by, frost", "Charging: time to full, watts, heat", "Quiet: Do Not Disturb, missed calls, messages to answer (names only)"},
                new String[]{"dsAlarm", "dsDebt", "dsTomorrow", "dsCharge", "dsQuiet"}, null, null));
        c4b.addView(multiItem("Morning", "Before and for the alarm.", new String[]{"Wake light: the screen brightens warm over the 15 minutes before the alarm", "Don't forget: to-dos tied to a place and what you carry", "Sunday night: the week's sleep as a chart"},
                new String[]{"dsSunrise", "dsForget", "dsWeek"}, null, null));
        c4b.addView(multiItem("Sky at night", "Shown only when there is something to see.", new String[]{"Moon over the hills", "Aurora chance", "ISS passes", "Voyager 1's distance"},
                new String[]{"dsMoon", "dsAurora", "dsIss", "dsVoyager"}, new boolean[]{true, false, false, false}, null));
        c4b.addView(multiItem("Day", "What the desk deck shows.", new String[]{"Weather, rain and a dry window", "Next event and when to leave", "The newest notifications (lock-screen privacy)", "Music and its keys", "Today: steps, walked, screen time, unlocks", "Phone: charge, battery cycles and capacity, earbuds", "Waiting: parcels, renewals, tickets"},
                new String[]{"dsWeather", "dsNext", "dsFeed", "dsMedia", "dsToday", "dsPhone", "dsWaiting"}, null, null));
        c4b.addView(multiItem("Look", "Behind the face, and at night.", new String[]{"The hills' skyline behind", "Muted slate at night", "Black when face down or in a pocket"},
                new String[]{"dsSkyline", "dsRed", "dsPocket"}, null, null));

        // ================================================================ permissions
        page(host, "Permissions", "Everything is optional; modules show a hint when access is missing");
        LinearLayout pl = card("Location", "Weather for where you are, sky events (aurora, twilight, passes), paths and the terrain.");
        pl.addView(permRow("Approximate", "Live location for weather and sky events.", new String[]{P_COARSE}, P_COARSE, 3));
        pl.addView(permRow("Precise", "Paths, the explorer map and the peaks: where you walk, to about 10 m.", new String[]{P_FINE, P_COARSE}, P_FINE, 7));
        if (Build.VERSION.SDK_INT >= 29)
            pl.addView(permRow("All the time", "The wallpaper and screen saver run in the background. Android opens its own page for this one.",
                    new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, "android.permission.ACCESS_BACKGROUND_LOCATION", 4));
        // ---- companion: notification access lives in a separate app
        LinearLayout lk = card("Notification link", "Badges, track info from any player (Samsung Music too), media controls, the HUD notification panel and Do Not Disturb need notification access. Play Protect blocks that for sideloaded apps, so it lives in a tiny companion, TN-HUD Link, which only talks to this app (same signing key) and has no internet access.");
        final TextView lkState = text("", 14, onSurfaceVar, true);
        lk.addView(lkState);
        onResumeHooks.add(new Runnable() { public void run() {
            boolean inst = Link.installed(SetWallpaper.this);
            if (inst) Link.send(SetWallpaper.this, "refresh", null, 0);
            String st = !inst ? "TN-HUD Link not installed"
                    : Link.live() ? "\u2713 Linked \u00B7 last update " + ago(System.currentTimeMillis() - Link.at) + " ago"
                    : Link.at > 0 && !Link.access ? "Installed \u00B7 notification access not granted" : "Installed \u00B7 waiting for it to report";
            lkState.setText(st);
            lkState.setTextColor(Link.live() ? primary : inst ? error : onSurfaceVar);
        } });
        LinearLayout rlk = row();
        rlk.addView(button("Open TN-HUD Link", 1, new View.OnClickListener() { public void onClick(View v) {
            Intent i = getPackageManager().getLaunchIntentForPackage(Link.PKG);
            if (i != null) startActivity(i);
            else { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/v3rm1/tn-hud-android/releases"))); } catch (Exception ignored) { } }
        } }));
        lk.addView(rlk);
        lk.addView(body("Install: adb install TN-HUD-Link.apk from a computer, or through Shizuku. Installed from a browser or file manager, Android greys out notification access: App info \u203A \u22EE \u203A Allow restricted settings, then grant it in TN-HUD Link."));

        if (Build.VERSION.SDK_INT >= 33) {
            LinearLayout pn = card("Notifications", null);
            pn.addView(permRow("Notifications", "Sky alerts (aurora, storms, satellite passes).", new String[]{"android.permission.POST_NOTIFICATIONS"}, "android.permission.POST_NOTIFICATIONS", 8));
        }
        LinearLayout pd = card("Data on this phone", null);
        pd.addView(permRow("Calendar", "Calendar module and next-event tile.", new String[]{"android.permission.READ_CALENDAR"}, "android.permission.READ_CALENDAR", 6));
        pd.addView(permRow("Termux commands", "Launcher pop-up: \u201c$ command\u201d runs in Termux. Termux also needs allow-external-apps = true in ~/.termux/termux.properties.", new String[]{"com.termux.permission.RUN_COMMAND"}, "com.termux.permission.RUN_COMMAND", 10));
        pd.addView(permRow("Contacts", "The phone app, speed dial tiles and caller names.", new String[]{"android.permission.READ_CONTACTS"}, "android.permission.READ_CONTACTS", 9));
        if (Build.VERSION.SDK_INT >= 29)
            pd.addView(permRow("Physical activity", "Step count on the lock screen.", new String[]{"android.permission.ACTIVITY_RECOGNITION"}, "android.permission.ACTIVITY_RECOGNITION", 5));
        if (Build.VERSION.SDK_INT >= 31)
            pd.addView(permRow("Nearby devices", "Battery levels of connected Bluetooth devices.", new String[]{"android.permission.BLUETOOTH_CONNECT"}, "android.permission.BLUETOOTH_CONNECT", 1));
        LinearLayout ps = card("Always granted", "Internet and network state (weather, NOAA, CelesTrak) are install-time permissions and can't be switched off per app.");
        LinearLayout rs = row();
        rs.addView(button("System app settings", 2, new View.OnClickListener() { public void onClick(View v) { appSettings(); } }));
        ps.addView(rs);
        if (Build.VERSION.SDK_INT >= 33)
            ps.addView(body("Revoking from here restarts TN-HUD (the wallpaper reloads by itself): Android only removes an app's own permission when its process stops."));

        // ================================================================ about
        page(host, "About", "Appearance, privacy and credits");

        // ---- appearance

        // ---- backup
        LinearLayout cup = card("Updates", "New builds from GitHub (every push to main): what changed, then Android installs them after asking. TN-HUD Link and Icons are updated too when you use them. GitHub sees only your IP address.");
        final TextView upState = body(installedLine());
        cup.addView(upState);
        cup.addView(switchItem("Check for updates", "Every 6 hours: a notification when a new version is out, once per version. Tap it to see what changed and install.", "upAuto", true, new Runnable() { public void run() { Alerts.ensureJob(SetWallpaper.this); } }));
        final Updates.Info[] upInfo = new Updates.Info[1];
        final Updates.Progress upSay = new Updates.Progress() { public void on(final String st) {
            runOnUiThread(new Runnable() { public void run() { upState.setText(st); } });
        } };
        LinearLayout rup = row();
        rup.addView(button("Check now", 1, new View.OnClickListener() { public void onClick(View v) {
            upState.setText("Checking GitHub\u2026");
            new Thread(new Runnable() { public void run() {
                Updates.Info in = Updates.check(SetWallpaper.this);
                upInfo[0] = in;
                String s = Updates.summary(in);
                if (in != null && in.changes != null) s += "\n\nWhat's new:\n" + in.changes;
                upSay.on(s);
            } }).start();
        } }));
        rup.addView(button("Install", 2, new View.OnClickListener() { public void onClick(View v) {
            final Updates.Info in = upInfo[0];
            if (in == null || in.newer.isEmpty()) { upState.setText(in == null ? "Check first." : "Up to date."); return; }
            new Thread(new Runnable() { public void run() { Updates.install(SetWallpaper.this, in, upSay); } }).start();
        } }));
        cup.addView(rup);

        LinearLayout cb = card("Backup", "Save every setting (layouts, tile order, shortcuts, sizes, taps, alerts) to a file, or load one. Your city and location are left out, so a file is safe to share with friends.");
        cb.addView(switchItem("Include what TN-HUD learnt", "Places, trips, sleep, habits, the notification filter, Wi-Fi and cell maps, climbing and your recorded paths go into the backup too, so a new install keeps them. Off: settings only.", "bkLearnt", true, null));
        backupStatus = text("", 14, onSurfaceVar, false);
        cb.addView(backupStatus);
        LinearLayout rb = row();
        rb.addView(button("Export", 1, new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "tn-hud-settings.json");
            try { startActivityForResult(i, RC_EXPORT); } catch (Exception e) { backupStatus.setText("No file picker available."); }
        } }));
        rb.addView(button("Export encrypted", 2, new View.OnClickListener() { public void onClick(View v) {
            askPassword("Protect the backup", true, new Backup.Pass() { public void on(char[] pw) {
                backupPass = pw;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, "tn-hud-settings.tnhud");
                try { startActivityForResult(i, RC_EXPORT_ENC); } catch (Exception e) { backupStatus.setText("No file picker available."); }
            } });
        } }));
        rb.addView(button("Import", 2, new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            try { startActivityForResult(i, RC_IMPORT); } catch (Exception e) { backupStatus.setText("No file picker available."); }
        } }));
        rb.addView(button("Share", 2, new View.OnClickListener() { public void onClick(View v) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_TEXT, Backup.export(SetWallpaper.this, sp))
                        .putExtra(Intent.EXTRA_SUBJECT, "TN-HUD settings");
                startActivity(Intent.createChooser(i, "Share TN-HUD settings"));
            } catch (Exception e) { backupStatus.setText("Could not share: " + e.getMessage()); }
        } }));
        cb.addView(rb);

        // ---- diagnostics
        LinearLayout cdg = card("Diagnostics", null);
        final TextView dg = text("", 14, onSurfaceVar, false);
        dg.setTypeface(MetroShade.mono(this));
        dg.setTextIsSelectable(true);
        cdg.addView(dg);
        onResumeHooks.add(new Runnable() { public void run() { dg.setText(diagText()); } });
        LinearLayout rdg = row();
        rdg.addView(button("Refresh", 2, new View.OnClickListener() { public void onClick(View v) { dg.setText(diagText()); } }));
        rdg.addView(button("Copy report", 2, new View.OnClickListener() { public void onClick(View v) {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("TN-HUD diagnostics", diagText()));
            dg.setText(diagText() + "\n\nCopied.");
        } }));
        cdg.addView(rdg);

        // ---- about
        LinearLayout c7 = card("About & privacy", null);
        c7.addView(body("Network use, each only while something needs it: weather, rain, cloud, wind, freezing level and air quality from Open-Meteo (rounded coordinates or your city); departures and trips from Entur (Norway) and NVBW's EFA (Baden-W\u00fcrttemberg); terrain tiles for the map from the AWS open elevation data (once per tile); place names via Android\u2019s geocoder; the exchange rate from frankfurter.app while abroad; new versions from GitHub once a day (Updates); public holidays from Nager.Date (a country code and a year); Wikipedia's articles near you for the area scan (your position rounded to about 100 m); song lyrics from LRCLIB for the track playing on the lock screen (title, artist, album, length); the on-device model's file from Hugging Face, once, when you set it up; a word\u2019s meanings from the Free Dictionary API when you search \u201cdefine \u2026\u201d; space weather from NOAA SWPC and orbital elements from CelesTrak (these two receive only your IP address). Aurora, twilight, meteors, moon and satellite passes are computed on the phone. No analytics, no accounts."));
        c7.addView(body("On the phone only: calendar, contacts, call log, steps, sensors, GNSS, Bluetooth, Wi-Fi and cell towers seen, usage events, notifications (through TN-HUD Link), Health Connect, and Android\u2019s app-ops record (through Shizuku, for the privacy audit). What TN-HUD learns from them never leaves the phone; Settings \u203a Learning & model \u203a Learning shows it and can forget it."));
        c7.addView(body("On the home screen, taps work like widgets: clock \u2192 alarms, events \u2192 calendar, + \u2192 new event, search \u2192 Google; weather \u2192 weather app if switched on; battery / storage / diagnostics \u2192 settings, devices \u2192 Bluetooth, network \u2192 internet panel as set under Taps (off, tap or double tap). Chips switch views: UTC, DAY / WEEK / MONTH, NOW / 22:00 / PLANETS; the 24 h dial toggles Sun / Moon and the motion graphs 15 s / 60 s."));
        c7.addView(body("Credits: weather Open-Meteo.com (CC BY 4.0). Star data d3-celestial © Olaf Frohn (BSD-3-Clause), Hipparcos / Yale Bright Star. Font JetBrains Mono © The JetBrains Mono Project Authors (SIL OFL 1.1, licence bundled). Space weather: NOAA Space Weather Prediction Center (public domain). Orbital elements: CelesTrak. SGP4 after Vallado et al. (2006). Voyager distances: linear model calibrated to NASA/JPL figures."));

        tree0.tree(host);                                              // the cards, regrouped: a text-first root list and one page per group
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                insetTop = in.getSystemWindowInsetTop();
                for (LinearLayout c : pageCols) c.setPadding(px(16), insetTop, px(16), px(24) + in.getSystemWindowInsetBottom());
                for (Runnable r : barPlace) r.run();
                return in;
            }
        });
        onResumeHooks.add(new Runnable() { public void run() { deps.applyDeps(); } });   // services and Shizuku come and go
        if (prefL != null) sp.unregisterOnSharedPreferenceChangeListener(prefL);
        prefL = new SharedPreferences.OnSharedPreferenceChangeListener() {
            public void onSharedPreferenceChanged(SharedPreferences p, String k) {
                if (homePrev != null) homePrev.reload();
                if (lockPrev != null) lockPrev.reload();
                if (k != null && k.startsWith("mod_") && homeListV != null) fillHomeList(homeListV);
                if (k != null && deps.depKeys.contains(k)) deps.applyDeps();
                if (deps.lookPreview != null && k != null && (k.startsWith("ms") || k.startsWith("lk") || k.equals("redMode"))) deps.lookPreview.refresh();
            }
        };
        sp.registerOnSharedPreferenceChangeListener(prefL);
        sectionBars();
        setContentView(root);
        if (sp.getInt("uiTabV", 0) < 3) sp.edit().putInt("uiTab", 0).putInt("uiTabV", 3).apply();   // v157: the tree's root first
        String want = getIntent() == null ? null : getIntent().getStringExtra("group");   // a deep link: open this group's page
        if (want != null && tree0.group(want) > 0) sp.edit().putInt("uiTab", tree0.group(want)).apply();
        select(Math.max(0, Math.min(pageViews.size() - 1, sp.getInt("uiTab", 0))));
        for (Runnable r : onResumeHooks) r.run();
        final String wish = getIntent() == null ? null : getIntent().getStringExtra("ask");   // from search: a setting in plain words
        if (wish != null && !wish.trim().isEmpty()) root.post(new Runnable() { public void run() { tree0.askFind(wish.trim()); } });
    }

    // ------------------------------------------------------------------ arrange (v22)
    PreviewView homePrev, lockPrev;
    LinearLayout homeListV;
    int editView;
    SharedPreferences.OnSharedPreferenceChangeListener prefL;
    static final String[] CMOD_SUB = {"", "", "Battery, RAM, storage, diagnostics", "Star map, Moon, planets", "24 h dial, sensor lab",
            "Day / week / month", "Google search bar", "", "Samsung Notes and Keep shortcuts", "Media controls", "Hosted app widget (launcher only)"};

    void paintViewChips(TextView[] c) {
        for (int v = 0; v < 4; v++) {
            boolean on = v == editView;
            c[v].setText(on ? "✓ " + (v == 0 ? "Single" : "Tab " + v) : (v == 0 ? "Single" : "Tab " + v));
            c[v].setTextColor(on ? onSecC : onSurfaceVar);
            c[v].setBackground(ripple(shape(on ? secC : Color.TRANSPARENT, 0, outlineVar, on ? 0 : 1), 0, onSurface));
        }
    }

    static int[] ints(String csv) {
        if (csv == null || csv.isEmpty()) return null;
        String[] p = csv.split(",");
        int[] o = new int[p.length]; int n = 0;
        for (String q : p) try { o[n++] = Integer.parseInt(q.trim()); } catch (Exception ignored) { }
        return java.util.Arrays.copyOf(o, n);
    }

    static String csv(int[] a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length; i++) { if (i > 0) b.append(','); b.append(a[i]); }
        return b.toString();
    }

    void fillHomeList(final LinearLayout list) {
        list.removeAllViews();
        final int v = editView;
        int[] ord = HudRenderer.cleanOrder(ints(sp.getString("order_" + v, null)), HudRenderer.DEF_ORDER);
        for (final int m : ord) {
            boolean on = sp.getBoolean("mod_" + v + "_" + m, DEF_MODS[v][m]);
            View r = dragRow(MOD_NAME[m], on ? CMOD_SUB[m] : "Off in this view · turn on under Layout", on, null, m);
            list.addView(r);
        }
        reorderable(list, new Runnable() { public void run() {
            int[] o = new int[list.getChildCount()];
            for (int i = 0; i < o.length; i++) o[i] = (Integer) list.getChildAt(i).getTag();
            sp.edit().putString("order_" + v, csv(o)).apply();
        } });
    }

    void fillLockList(final LinearLayout list) {
        list.removeAllViews();
        int[] ord = HudRenderer.cleanOrder(ints(sp.getString("lkOrder", null)), HudRenderer.LK_DEF);
        for (final int id : ord) list.addView(dragRow(HudRenderer.LK_NAME[id], null, true, "lkOn_" + id, id));
        reorderable(list, new Runnable() { public void run() {
            int[] o = new int[list.getChildCount()];
            for (int i = 0; i < o.length; i++) o[i] = (Integer) list.getChildAt(i).getTag();
            sp.edit().putString("lkOrder", csv(o)).apply();
        } });
    }

    /** list row: [text][optional switch][drag handle]; tag = item id */
    View dragRow(String title, String sub, boolean enabled, String switchKey, int id) {
        LinearLayout r;
        if (switchKey != null) r = (LinearLayout) switchItem(title, sub, switchKey, switchKey.startsWith("lkOn_") ? HudRenderer.LK_ON_DEF[id] : true, null);
        else {
            r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(px(sub == null ? 56 : 64));
            r.setPadding(0, px(6), 0, px(6));
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
            tx.addView(text(title, 16, enabled ? onSurface : onSurfaceVar, false));
            if (sub != null && !sub.isEmpty()) tx.addView(text(sub, 14, onSurfaceVar, false));
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        r.setBackgroundColor(surf);
        TextView hd = text("≡", 24, onSurfaceVar, false);
        hd.setGravity(Gravity.CENTER);
        hd.setContentDescription("Drag to reorder " + title);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(px(48), px(48)); hl.leftMargin = px(8);
        r.addView(hd, hl);
        r.setTag(id);
        hd.setTag("handle");
        return r;
    }

    /** drag-and-drop reordering: the handle starts a platform drag; rows move live under the finger */
    void reorderable(final LinearLayout list, final Runnable save) {
        for (int i = 0; i < list.getChildCount(); i++) {
            final View row = list.getChildAt(i);
            View hd = row.findViewWithTag("handle");
            hd.setOnTouchListener(new View.OnTouchListener() {
                public boolean onTouch(View h, android.view.MotionEvent e) {
                    if (e.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) return false;
                    row.startDrag(null, new View.DragShadowBuilder(row), row, 0);   // = startDragAndDrop (API 24), same semantics
                    return true;
                }
            });
            // accessibility: custom actions to move up / down
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x7f0b0001, "Move up"));
                    info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x7f0b0002, "Move down"));
                }
                @Override public boolean performAccessibilityAction(View host, int action, Bundle args) {
                    if (action == 0x7f0b0001 || action == 0x7f0b0002) {
                        int i0 = list.indexOfChild(host), i1 = i0 + (action == 0x7f0b0001 ? -1 : 1);
                        if (i1 < 0 || i1 >= list.getChildCount()) return true;
                        list.removeView(host); list.addView(host, i1); save.run();
                        return true;
                    }
                    return super.performAccessibilityAction(host, action, args);
                }
            });
        }
        list.setOnDragListener(new View.OnDragListener() {
            public boolean onDrag(View v, android.view.DragEvent e) {
                Object st = e.getLocalState();
                if (!(st instanceof View) || ((View) st).getParent() != list) return false;
                View row = (View) st;
                switch (e.getAction()) {
                    case android.view.DragEvent.ACTION_DRAG_STARTED: row.setAlpha(0.25f); return true;
                    case android.view.DragEvent.ACTION_DRAG_LOCATION: {
                        float y = e.getY();
                        int target = list.getChildCount() - 1;
                        for (int i = 0; i < list.getChildCount(); i++) {
                            View c = list.getChildAt(i);
                            if (y < c.getTop() + c.getHeight() / 2f) { target = i; break; }
                        }
                        autoScroll(list, y);
                        int cur = list.indexOfChild(row);
                        if (target > cur) target--;
                        if (target != cur && target >= 0) { list.removeView(row); list.addView(row, target); }
                        return true;
                    }
                    case android.view.DragEvent.ACTION_DROP: return true;
                    case android.view.DragEvent.ACTION_DRAG_ENDED: row.setAlpha(1f); save.run(); return true;
                }
                return true;
            }
        });
    }

    /** scroll the page while a dragged row is near the top or bottom edge */
    void autoScroll(View list, float y) {
        View p = list;
        while (p != null && !(p instanceof ScrollView)) p = p.getParent() instanceof View ? (View) p.getParent() : null;
        if (p == null) return;
        int[] a = new int[2], b = new int[2];
        list.getLocationOnScreen(a); p.getLocationOnScreen(b);
        float ys = a[1] + y - b[1], edge = px(72);
        if (ys < edge) p.scrollBy(0, -px(12));
        else if (ys > p.getHeight() - edge) p.scrollBy(0, px(12));
    }

    View previewFrame(PreviewView pv) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(0, px(8), 0, px(12));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(200), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL);
        pv.setBackground(shape(0xFF000000, 16, outlineVar, 1));
        pv.setClipToOutline(true);
        f.addView(pv, lp);
        return f;
    }

    /** the real renderer drawing a scaled home or lock screen from the saved settings (sample data) */
    final class PreviewView extends View {
        final boolean lock;
        final HudRenderer r = new HudRenderer();
        final HudRenderer.Data d = new HudRenderer.Data();
        final float ratio;
        PreviewView(Context c, boolean lock) {
            super(c);
            this.lock = lock;
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(m);
            ratio = Math.max(m.heightPixels, m.widthPixels) / (float) Math.min(m.heightPixels, m.widthPixels);
            try { r.setClockTypeface(Typeface.createFromAsset(c.getAssets(), "JetBrainsMono-Regular.ttf")); } catch (Exception ignored) { }
            r.lockPainter = MetroLock.create(c);
            try {
                InputStream in = c.getAssets().open("stars.bin");
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close(); r.setStars(bo.toByteArray());
            } catch (Exception ignored) { }
            setContentDescription(lock ? "Lock screen preview" : "Home screen preview");
            reload();
        }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            setMeasuredDimension(w, Math.round(w * ratio));
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { if (w > 0 && h > 0) r.setSize(w, h); }
        void reload() {
            for (int v = 0; v < 4; v++) {
                for (int m = 0; m < HudRenderer.NMOD; m++) d.mods[v][m] = sp.getBoolean("mod_" + v + "_" + m, DEF_MODS[v][m]);
                d.order[v] = HudRenderer.cleanOrder(ints(sp.getString("order_" + v, null)), HudRenderer.DEF_ORDER);
            }
            d.lkOrder = HudRenderer.cleanOrder(ints(sp.getString("lkOrder", null)), HudRenderer.LK_DEF);
            for (int i = 0; i < d.lkOn.length; i++) d.lkOn[i] = sp.getBoolean("lkOn_" + i, HudRenderer.LK_ON_DEF[i]);
            d.lkClock = sp.getBoolean("lkClock", true); d.lkNight = sp.getBoolean("lkNight", true);
            d.metroLock = sp.getInt("lkLook", 1) == 1;
            float[] tsc = HudRenderer.textScales(sp.getInt("textScale", 0), sp.getInt("textScaleLock", -1), sp.getInt("textScaleDream", -1),
                    getResources().getConfiguration().fontScale);
            r.setTextScales(tsc[0], tsc[1]);
            d.lkKp = sp.getBoolean("lkKp", true); d.lkWind = sp.getBoolean("lkWind", true);
            d.lkTime = sp.getBoolean("lkTime", true); d.lkCharge = sp.getBoolean("lkCharge", true);
            d.calView = sp.getInt("calView", 0); d.skyMode = sp.getInt("skyMode", 0);
            d.virtualPages = true; d.noDock = sp.getBoolean("noDock", false);
            String[][] sc = Shortcuts.load(sp);
            d.scOn = sp.getBoolean("scOn", true); d.scN = sc.length;
            for (int i = 0; i < HudRenderer.Data.SCMAX; i++) { d.scLabel[i] = i < sc.length ? sc[i][1] : null; d.scOk[i] = i < sc.length; } d.h24 = android.text.format.DateFormat.is24HourFormat(getContext());
            d.wxCity = sp.getString("city", null);
            try { d.obsLat = Double.parseDouble(sp.getString("lat", "")); d.obsLon = Double.parseDouble(sp.getString("lon", "")); } catch (Exception e) { d.obsLat = Double.NaN; d.obsLon = Double.NaN; }
            d.swUpd = sp.getLong("swUpd", 0); d.kp = sp.getFloat("kp", Float.NaN); d.bz = sp.getFloat("bz", Float.NaN);
            d.swSpeed = sp.getFloat("swV", Float.NaN); d.xrFlux = sp.getFloat("xr", Float.NaN);
            d.scR = sp.getInt("scR", -1); d.scS = sp.getInt("scS", -1); d.scG = sp.getInt("scG", -1);
            if (!lock) {
                boolean split = sp.getBoolean("splitPages", true);
                if (editView == 0) { d.splitPages = false; d.page = 0; }
                else {
                    d.splitPages = split;
                    int[] vt = new int[3]; int nt = d.visibleTabs(vt), pg = 0;
                    for (int i = 0; i < nt; i++) if (vt[i] == editView - 1) pg = i;
                    d.page = pg; d.pages = Math.max(1, nt);
                }
            }
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            if (getWidth() == 0) return;
            d.wallMs = System.currentTimeMillis();
            try { r.draw(c, lock ? HudRenderer.LOCKED : HudRenderer.STATIC, 4000, 0, d); } catch (Throwable ignored) { }
            if (!lock && editView > 0 && !sp.getBoolean("splitPages", true)) {
                Paint pa = new Paint(Paint.ANTI_ALIAS_FLAG); pa.setColor(0xCC000000); c.drawRect(0, 0, getWidth(), getHeight(), pa);
                pa.setColor(0xFFC0CAF5); pa.setTextSize(12 * dp); pa.setTextAlign(Paint.Align.CENTER);
                c.drawText("Tabbed views are off", getWidth() / 2f, getHeight() / 2f, pa);
            }
        }
    }

    // ------------------------------------------------------------------ pages + navigation bar
    final ArrayList<View> pageViews = new ArrayList<View>();
    final SettingDeps deps = new SettingDeps(this);
    final SettingsTree tree0 = new SettingsTree(this);
    final ArrayList<LinearLayout> pageCols = new ArrayList<LinearLayout>();
    final ArrayList<View[]> navItems = new ArrayList<View[]>();
    int tab = -1;

    final ArrayList<FrameLayout> pageWraps = new ArrayList<FrameLayout>();
    final ArrayList<Runnable> barPlace = new ArrayList<Runnable>();     // re-place each page's bar (insets changed)
    final java.util.HashSet<Integer> barred = new java.util.HashSet<Integer>();
    int insetTop;

    /** scroll page pg so that y sits just under the status bar and, where the page has one, its section bar */
    void scrollUnderBar(int pg, int y) {
        int top = insetTop + (barred.contains(pg) ? px(BAR_H) : 0);
        ((ScrollView) pageViews.get(pg)).smoothScrollTo(0, Math.max(0, y - top));
    }

    static final int BAR_H = 44;

    /**
     * Each page with two or more sections gets a section bar: indexed tabs ("01 TILE LOOK") under the subtitle that
     * stick below the status bar once the page scrolls past them. The tab of the section on screen is lit (an accent
     * bar with a cut end) and kept in view; tap a tab to scroll to its section. A scrim covers the status bar while pinned.
     */
    void sectionBars() {
        barPlace.clear(); barred.clear();
        for (int pi = 0; pi < pageCols.size(); pi++) {
            final int page = pi;
            final ArrayList<Object[]> secs = new ArrayList<Object[]>();
            for (Object[] sct : sections) if ((Integer) sct[0] == page) secs.add(sct);
            if (secs.size() < 2) continue;                          // one section: nothing to jump between
            barred.add(page);
            final LinearLayout colP = pageCols.get(pi);
            final ScrollView sv = (ScrollView) pageViews.get(pi);
            final FrameLayout wrap = pageWraps.get(pi);
            final View hold = new View(this);                       // keeps the bar's place in the page
            colP.addView(hold, 2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(BAR_H) + px(10)));
            final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            final LinearLayout strip = new LinearLayout(this);
            strip.setGravity(Gravity.CENTER_VERTICAL);
            strip.setPadding(px(16), 0, px(16), 0);
            hs.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(BAR_H)));
            final boolean[] pinned = {false};
            final Drawable barBg = new Drawable() {                  // opaque, and a hairline with an accent tick once pinned
                final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override public void draw(Canvas c) {
                    android.graphics.Rect r = getBounds();
                    c.drawColor(surface);
                    if (!pinned[0]) return;
                    float y = r.bottom - Math.max(1, dp);
                    q.setStrokeWidth(Math.max(1, dp)); q.setColor(outlineVar); c.drawLine(r.left, y, r.right, y, q);
                }
                @Override public void setAlpha(int al) { }
                @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
                @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
            };
            hs.setBackground(barBg);
            final View scrim = new View(this);
            scrim.setBackgroundColor(surface);
            wrap.addView(hs, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(BAR_H), Gravity.TOP));
            wrap.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
            final TextView[] tabs = new TextView[secs.size()];
            final Typeface mono = MetroShade.mono(this);
            for (int i = 0; i < secs.size(); i++) {
                final View card0 = (View) secs.get(i)[2];
                String ix = String.format(Locale.US, "%02d", i + 1);
                android.text.SpannableString t = new android.text.SpannableString(ix + "  " + ((String) secs.get(i)[1]).toUpperCase(Locale.getDefault()));
                t.setSpan(new android.text.style.ForegroundColorSpan(primary), 0, ix.length(), 0);
                TextView tb = text("", 12, onSurfaceVar, false);
                tb.setText(t);
                tb.setTypeface(mono);
                tb.setLetterSpacing(0.08f);
                tb.setGravity(Gravity.CENTER_VERTICAL);
                tb.setPadding(px(10), 0, px(14), 0);
                tb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); scrollUnderBar(page, card0.getTop() - px(8)); } });
                tb.setContentDescription("Section " + secs.get(i)[1]);
                strip.addView(tb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(BAR_H)));
                tabs[i] = tb;
            }
            final int[] lit = {-1};
            final Runnable place = new Runnable() { public void run() {
                int sy = sv.getScrollY(), y = hold.getTop() - sy;
                boolean pin = y <= insetTop;
                hs.setTranslationY(Math.max(insetTop, y));
                scrim.getLayoutParams().height = insetTop; scrim.setVisibility(pin ? View.VISIBLE : View.GONE);
                if (pin != pinned[0]) { pinned[0] = pin; barBg.invalidateSelf(); }
                // the section on screen: the last one whose top has passed under the bar (the last one at the very end)
                int line = sy + insetTop + px(BAR_H) + px(24), on = 0;
                for (int i = 0; i < secs.size(); i++) if (((View) secs.get(i)[2]).getTop() <= line) on = i;
                if (!sv.canScrollVertically(1) && sy > 0) on = secs.size() - 1;
                if (on == lit[0]) return;
                lit[0] = on;
                for (int i = 0; i < tabs.length; i++) {
                    boolean a = i == on;
                    tabs[i].setTextColor(a ? onSurface : onSurfaceVar);
                    tabs[i].setBackground(a ? tabMark() : null);
                    tabs[i].setSelected(a);
                }
                final TextView at = tabs[on];
                hs.post(new Runnable() { public void run() { hs.smoothScrollTo(Math.max(0, at.getLeft() - px(40)), 0); } });
            } };
            sv.setOnScrollChangeListener(new View.OnScrollChangeListener() { public void onScrollChange(View v, int x, int y, int ox, int oy) { place.run(); } });
            colP.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { place.run(); } });
            barPlace.add(place);
            place.run();
        }
    }

    /** the lit tab's mark: an accent bar along its foot with the right end cut up, as the header's rule */
    Drawable tabMark() {
        return new Drawable() {
            final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            final android.graphics.Path p = new android.graphics.Path();
            @Override public void draw(Canvas c) {
                android.graphics.Rect r = getBounds();
                float h = 3 * dp, y = r.bottom - h - 2 * dp, x0 = r.left + 6 * dp, x1 = r.right - 6 * dp;
                p.reset(); p.moveTo(x0, y); p.lineTo(x1 - h, y); p.lineTo(x1, y + h); p.lineTo(x0, y + h); p.close();
                q.setStyle(Paint.Style.FILL); q.setColor(primary); c.drawPath(p, q);
                q.setColor(withAlpha(primary, 0.10f)); c.drawRect(x0, r.top + 6 * dp, x1, y, q);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** a label inside a card that opens a run of related rows: "// NOTIFICATIONS", mono, in the accent */
    void subhead(LinearLayout parent, String title) {
        TextView t = text("// " + title.toUpperCase(Locale.getDefault()), 11, primary, false);
        t.setTypeface(MetroShade.mono(this));
        t.setLetterSpacing(0.14f);
        t.setPadding(0, px(18), 0, px(4));
        parent.addView(t);
    }

    void page(FrameLayout host, String title, String subtitle) {
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setBackgroundColor(surface);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);
        MetroShade.fonts(this);
        LinearLayout hd = new LinearLayout(this);                 // breadcrumb, then the title: mono, upper case, an accent rule
        hd.setOrientation(LinearLayout.VERTICAL);
        hd.setPadding(0, px(28), 0, px(6));
        TextView crumb = text(title.isEmpty() ? "TN-HUD // SYSTEM" : "SETTINGS // " + title.toUpperCase(Locale.getDefault()), 11, primary, false);
        crumb.setTypeface(MetroShade.mono(this));
        crumb.setLetterSpacing(0.12f);
        hd.addView(crumb);
        TextView h = text(title.isEmpty() ? "SETTINGS" : title.toUpperCase(Locale.getDefault()), 34, onSurface, false);
        h.setTypeface(MetroShade.semi);
        h.setIncludeFontPadding(false);
        h.setLetterSpacing(0.04f);
        h.setPadding(0, px(6), 0, px(8));
        hd.addView(h);
        View rule = new View(this);
        rule.setBackground(tree0.cutRule());
        hd.addView(rule, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(8)));
        if (!title.isEmpty()) {                                    // a sub page: tap the breadcrumb (or go back) for the list
            hd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { select(0); } });
            crumb.setText("\u2039 " + crumb.getText());
        }
        col.addView(hd);
        TextView sub = text(subtitle, 13, onSurfaceVar, false);
        sub.setPadding(0, px(6), 0, px(18));
        col.addView(sub);
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.setVisibility(View.GONE);
        host.addView(wrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageViews.add(sv); pageCols.add(col); pageWraps.add(wrap);
    }

    void select(int k) {
        if (k == tab && pageWraps.get(k).getVisibility() == View.VISIBLE) { ((ScrollView) pageViews.get(k)).smoothScrollTo(0, 0); return; }
        final int dir = k >= tab ? 1 : -1;
        tab = k;
        sp.edit().putInt("uiTab", k).apply();
        for (int i = 0; i < pageWraps.size(); i++) pageWraps.get(i).setVisibility(i == k ? View.VISIBLE : View.GONE);
        if (k < pageViews.size() && !Metro.calm(this)) {           // the same pair as the pivots: parallax (the heading slower) and decode (not with reduce motion)
            final View pv = pageViews.get(k); ((ScrollView) pv).scrollTo(0, 0);
            android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(1.8f);
            pv.setTranslationX(dir * px(56)); pv.animate().translationX(0).setDuration(280).setInterpolator(dec).start();
            LinearLayout col = pageCols.get(k);
            for (int i = 0; i < Math.min(2, col.getChildCount()); i++) {
                View hv = col.getChildAt(i);
                hv.setTranslationX(-dir * px(28)); hv.animate().translationX(0).setDuration(320).setInterpolator(dec).start();
                if (hv instanceof TextView) Metro.decode((TextView) hv, ((TextView) hv).getText(), i * 60L);
            }
        }
        if (k == 0 && tree0.search != null) { tree0.search.setText(""); tree0.search.clearFocus(); }
    }

    /** M3 navigation bar destination: 64x32 dp active indicator with a 24 dp icon, 12 sp label */
    View navItem(String label, int icon, View.OnClickListener l) {
        LinearLayout it = new LinearLayout(this);
        it.setOrientation(LinearLayout.VERTICAL);
        it.setGravity(Gravity.CENTER);
        it.setPadding(0, px(10), 0, px(10));
        FrameLayout ind = new FrameLayout(this);
        NavIcon ic = new NavIcon(this, icon);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(px(24), px(24), Gravity.CENTER);
        ind.addView(ic, ilp);
        ind.setForeground(ripple(new ColorDrawable(Color.TRANSPARENT), 16, onSurface));
        it.addView(ind, new LinearLayout.LayoutParams(px(40), px(40)));
        TextView t = text(label.toLowerCase(Locale.getDefault()), 12, onSurfaceVar, false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        float avail = getResources().getDisplayMetrics().widthPixels / 6f - px(4);   // six destinations: shrink long labels to fit
        float w = t.getPaint().measureText(label);
        if (w > avail) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, t.getTextSize() * avail / w);
        t.setPadding(0, px(4), 0, 0);
        // labels under the icons: six pages are easier to find by name
        it.setContentDescription(label);
        it.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        it.setOnClickListener(l);
        it.setContentDescription(label);
        it.setFocusable(true);
        navItems.add(new View[]{ind, ic, t, it});
        return it;
    }

    /** hand-drawn 24 dp icons (outlined when inactive, filled when active, as M3 does): home, lock, dream, permissions, about, launcher */
    static final class NavIcon extends View {
        final int kind; int col, hole; boolean filled;
        final Paint pa = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path pt = new android.graphics.Path();
        NavIcon(Context c, int kind) { super(c); this.kind = kind; }
        void set(int col, boolean filled, int hole) { this.col = col; this.filled = filled; this.hole = hole; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float u = getWidth() / 24f;
            c.save(); c.scale(u, u);
            pa.setColor(col); pa.setStrokeWidth(2f); pa.setStrokeJoin(Paint.Join.ROUND); pa.setStrokeCap(Paint.Cap.ROUND);
            pa.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            pt.reset();
            if (kind == 0) {                                             // home
                pt.moveTo(4, 10.5f); pt.lineTo(12, 4); pt.lineTo(20, 10.5f); pt.lineTo(20, 20); pt.lineTo(14.5f, 20);
                pt.lineTo(14.5f, 14.5f); pt.lineTo(9.5f, 14.5f); pt.lineTo(9.5f, 20); pt.lineTo(4, 20); pt.close();
                c.drawPath(pt, pa);
            } else if (kind == 1) {                                      // lock
                pa.setStyle(Paint.Style.STROKE);
                pt.moveTo(8, 10.5f); pt.lineTo(8, 8); pt.arcTo(new RectF(8, 4, 16, 12), 180, 180); pt.lineTo(16, 10.5f);
                c.drawPath(pt, pa);
                pa.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                c.drawRoundRect(new RectF(5.5f, 10.5f, 18.5f, 20.5f), 2, 2, pa);
                if (!filled) { pa.setStyle(Paint.Style.FILL); c.drawCircle(12, 15.5f, 1.4f, pa); }
            } else if (kind == 2) {                                      // dream: crescent
                android.graphics.Path a = new android.graphics.Path(), b = new android.graphics.Path();
                a.addCircle(12, 12, 8, android.graphics.Path.Direction.CW);
                b.addCircle(16.5f, 8.5f, 7, android.graphics.Path.Direction.CW);
                a.op(b, android.graphics.Path.Op.DIFFERENCE);
                c.drawPath(a, pa);
            } else if (kind == 3) {                                      // permissions: shield with check
                pt.moveTo(12, 3); pt.lineTo(19.5f, 6); pt.lineTo(19.5f, 11.5f);
                pt.cubicTo(19.5f, 16.5f, 16, 19.8f, 12, 21); pt.cubicTo(8, 19.8f, 4.5f, 16.5f, 4.5f, 11.5f); pt.lineTo(4.5f, 6); pt.close();
                c.drawPath(pt, pa);
                pa.setColor(filled ? hole : col); pa.setStyle(Paint.Style.STROKE);
                android.graphics.Path ck = new android.graphics.Path();
                ck.moveTo(8.8f, 12); ck.lineTo(11.2f, 14.4f); ck.lineTo(15.4f, 9.8f);
                c.drawPath(ck, pa);
            } else if (kind == 5) {                                      // launcher: 2x2 app grid
                c.drawRoundRect(new RectF(4, 4, 10.5f, 10.5f), 1.5f, 1.5f, pa);
                c.drawRoundRect(new RectF(13.5f, 4, 20, 10.5f), 1.5f, 1.5f, pa);
                c.drawRoundRect(new RectF(4, 13.5f, 10.5f, 20), 1.5f, 1.5f, pa);
                c.drawRoundRect(new RectF(13.5f, 13.5f, 20, 20), 1.5f, 1.5f, pa);
            } else {                                                     // about: info
                c.drawCircle(12, 12, 9, pa);
                pa.setColor(filled ? hole : col);
                pa.setStyle(Paint.Style.STROKE);
                c.drawLine(12, 11, 12, 16.5f, pa);
                pa.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 7.8f, 1.3f, pa);
            }
            c.restore();
        }
    }

    /** M3 continuous-with-steps slider: 4 dp track (active primary / inactive secondary container), 20 dp handle, tick marks */
    View sliderItem(String headline, final String key, int def, final int min, final int max, final int step) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(8), 0, px(8));
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(text(headline, 16, onSurface, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView val = text("", 14, primary, true);
        top.addView(val);
        box.addView(top);
        final TextView sub = text("", 14, onSurfaceVar, false);
        box.addView(sub);
        final int[] cur = {Math.max(min, Math.min(max, sp.getInt(key, def)))};
        final Runnable label = new Runnable() { public void run() {
            val.setText(cur[0] + "%");
            sub.setText("Night brightness " + (100 - cur[0]) + "% of day");
        } };
        label.run();
        final View sl = new View(this) {
            final Paint pa = new Paint(Paint.ANTI_ALIAS_FLAG);
            float frac() { return (cur[0] - min) / (float) (max - min); }
            @Override protected void onDraw(Canvas c) {
                float pad = 12 * dp, w = getWidth() - 2 * pad, cy = getHeight() / 2f, x = pad + w * frac();
                pa.setStrokeCap(Paint.Cap.BUTT); pa.setStrokeWidth(6 * dp);
                pa.setColor(secC); c.drawLine(x, cy, pad + w, cy, pa);
                pa.setColor(primary); c.drawLine(pad, cy, x, cy, pa);
                pa.setStyle(Paint.Style.FILL);
                for (int v = min; v <= max; v += step) {
                    float tx = pad + w * (v - min) / (float) (max - min);
                    pa.setColor(v <= cur[0] ? onPrimary : onSurfaceVar); c.drawRect(tx - 0.6f * dp, cy - 3 * dp, tx + 0.6f * dp, cy + 3 * dp, pa);
                }
                pa.setColor(onSurface); c.drawRect(x - 5 * dp, cy - (isPressed() ? 14 : 12) * dp, x + 5 * dp, cy + (isPressed() ? 14 : 12) * dp, pa);
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                int a = e.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) { getParent().requestDisallowInterceptTouchEvent(true); setPressed(true); }
                float pad = 12 * dp, f = Math.max(0, Math.min(1, (e.getX() - pad) / (getWidth() - 2 * pad)));
                int v = min + Math.round(f * (max - min) / step) * step;
                if (v != cur[0]) { cur[0] = v; label.run(); invalidate(); }
                if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                    setPressed(false); invalidate(); sp.edit().putInt(key, cur[0]).apply();
                }
                return true;
            }
        };
        sl.setFocusable(true);
        sl.setContentDescription(headline);
        sl.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View h, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(h, info);
                info.setClassName("android.widget.SeekBar");
                info.setRangeInfo(android.view.accessibility.AccessibilityNodeInfo.RangeInfo.obtain(
                        android.view.accessibility.AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, min, max, cur[0]));
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            }
            @Override public boolean performAccessibilityAction(View h, int act, Bundle args) {
                int d = act == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? step
                        : act == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -step : 0;
                if (d == 0) return super.performAccessibilityAction(h, act, args);
                cur[0] = Math.max(min, Math.min(max, cur[0] + d)); label.run(); h.invalidate(); sp.edit().putInt(key, cur[0]).apply();
                return true;
            }
        });
        box.addView(sl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(44)));
        return box;
    }

    // ------------------------------------------------------------------ shortcuts (v30)
    void fillShortcuts(final LinearLayout list, final LinearLayout acts) {
        list.removeAllViews(); acts.removeAllViews();
        final String[][] e = Shortcuts.load(sp);
        for (int i = 0; i < e.length; i++) {
            final int idx = i;
            String app = Shortcuts.DIAL.equals(e[i][0]) ? "Phone (default dialer)" : appLabel(e[i][0], "Not installed: " + e[i][0]);
            View r = dragRow(e[i][1], app, true, null, i);
            LinearLayout rr = (LinearLayout) r;
            TextView del = text("✕", 18, onSurfaceVar, false);
            del.setGravity(Gravity.CENTER);
            del.setContentDescription("Remove " + e[i][1]);
            del.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 24, onSurface));
            del.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                ArrayList<String[]> l = new ArrayList<String[]>(java.util.Arrays.asList(Shortcuts.load(sp)));
                if (idx < l.size()) l.remove(idx);
                Shortcuts.save(sp, l); fillShortcuts(list, acts);
            } });
            rr.addView(del, rr.getChildCount() - 1, new LinearLayout.LayoutParams(px(48), px(48)));
            rr.setBackground(ripple(new ColorDrawable(surf), 8, onSurface));
            rr.setClickable(true);
            rr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { editShortcut(idx, list, acts); } });
            list.addView(r);
        }
        reorderable(list, new Runnable() { public void run() {
            String[][] cur = Shortcuts.load(sp);
            ArrayList<String[]> l = new ArrayList<String[]>();
            for (int i = 0; i < list.getChildCount(); i++) { int k = (Integer) list.getChildAt(i).getTag(); if (k < cur.length) l.add(cur[k]); }
            Shortcuts.save(sp, l); fillShortcuts(list, acts);
        } });
        if (e.length < HudRenderer.Data.SCMAX)
            acts.addView(button("Add shortcut", 1, new View.OnClickListener() { public void onClick(View v) { editShortcut(-1, list, acts); } }));
        acts.addView(button("Reset", 2, new View.OnClickListener() { public void onClick(View v) { sp.edit().remove(Shortcuts.KEY).apply(); fillShortcuts(list, acts); } }));
    }

    /** dialog: optional label + app list (phone first); slot -1 adds a new shortcut */
    void editShortcut(final int slot, final LinearLayout list, final LinearLayout acts) {
        final String[][] cur = Shortcuts.load(sp);
        final Glass g = glass();
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        final EditText lab = g.field(slot >= 0 && slot < cur.length ? cur[slot][1] : "");
        lab.setHint("LABEL (OPTIONAL, MAX 12)"); lab.setSingleLine(true);
        lab.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12), new android.text.InputFilter.AllCaps()});
        box.addView(g.padded(lab));
        Intent q = new Intent(Intent.ACTION_MAIN); q.addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> apps = getPackageManager().queryIntentActivities(q, 0);
        final ArrayList<String[]> items = new ArrayList<String[]>();
        items.add(new String[]{Shortcuts.DIAL, "Phone (default dialer)"});
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        for (android.content.pm.ResolveInfo ri : apps)
            if (seen.add(ri.activityInfo.packageName)) items.add(new String[]{ri.activityInfo.packageName, ri.loadLabel(getPackageManager()).toString()});
        java.util.Collections.sort(items.subList(1, items.size()), new java.util.Comparator<String[]>() {
            public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); }
        });
        final String curPkg = slot >= 0 && slot < cur.length ? cur[slot][0] : null;
        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        for (int k = 0; k < items.size(); k++) {
            final String[] it = items.get(k);
            boolean sel = it[0].equals(curPkg);
            LinearLayout row = g.row(k, it[1], sel ? "\u25a0" : "\u25a1", sel);
            row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                String l = lab.getText().toString().trim();
                boolean same = slot >= 0 && slot < cur.length && it[0].equals(cur[slot][0]);
                String label = l.isEmpty() || (!same && slot >= 0 && slot < cur.length && l.equals(cur[slot][1]))
                        ? (Shortcuts.DIAL.equals(it[0]) ? "PHONE" : Shortcuts.label(it[1])) : l;
                ArrayList<String[]> L = new ArrayList<String[]>(java.util.Arrays.asList(cur));
                String[] ent = {it[0], label};
                if (slot >= 0 && slot < L.size()) L.set(slot, ent); else if (L.size() < HudRenderer.Data.SCMAX) L.add(ent);
                Shortcuts.save(sp, L); fillShortcuts(list, acts); if (dlg[0] != null) dlg[0].dismiss();
            } });
            box.addView(row);
        }
        final boolean edit = slot >= 0 && slot < cur.length;
        dlg[0] = g.sheet(edit ? "Edit shortcut" : "Add shortcut", "PICK THE APP", box, edit ? new String[]{"Cancel", "Save label"} : null, new Glass.Pick() { public void on(int w) {
            if (w != 1) return;
            String l = lab.getText().toString().trim();
            ArrayList<String[]> L = new ArrayList<String[]>(java.util.Arrays.asList(cur));
            L.set(slot, new String[]{cur[slot][0], l.isEmpty() ? cur[slot][1] : l});
            Shortcuts.save(sp, L); fillShortcuts(list, acts);
        } });
        dlg[0].show();
    }



    /** launcher gesture row: name, current action; tap to pick an action (and an app for "Open an app…") */
    View gestureItem(final int gi) {
        final String g = Gestures.KEYS[gi];
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(px(56));
        r.setPadding(0, px(8), 0, px(8));
        r.addView(text(Gestures.NAMES[gi], 16, onSurface, false));
        final TextView v = text("", 14, primary, false);
        r.addView(v);
        if (Gestures.HINTS[gi] != null) r.addView(text(Gestures.HINTS[gi], 12, onSurfaceVar, false));
        final Runnable paint = new Runnable() { public void run() {
            int a = Gestures.get(sp, g);
            String s = Gestures.ACTION_NAMES[a];
            if (a == Gestures.OPEN_APP) {
                String k = Gestures.app(sp, g);
                s = "Open " + (k == null ? "(no app chosen)" : appLabel(k.substring(0, k.indexOf('/') > 0 ? k.indexOf('/') : k.length()), k));
            }
            v.setText(s);
        } };
        paint.run();
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View x) {
            glass().list(Gestures.NAMES[gi], Gestures.ACTION_NAMES, Gestures.get(sp, g), new Glass.Pick() {
                public void on(int w) {
                    if (w == Gestures.OPEN_APP) pickGestureApp("lg_" + g, paint);
                    else { sp.edit().putInt("lg_" + g, w).apply(); paint.run(); }
                }
            }).show();
        } });
        return r;
    }

    void pickGestureApp(final String key, final Runnable done) {
        android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        android.os.UserManager um = (android.os.UserManager) getSystemService(Context.USER_SERVICE);
        android.os.UserHandle me = android.os.Process.myUserHandle();
        final ArrayList<String[]> items = new ArrayList<String[]>();
        for (android.content.pm.LauncherActivityInfo i : la.getActivityList(null, me))
            items.add(new String[]{i.getComponentName().flattenToShortString() + "#" + um.getSerialNumberForUser(me), String.valueOf(i.getLabel())});
        java.util.Collections.sort(items, new java.util.Comparator<String[]>() { public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); } });
        String[] names = new String[items.size()];
        for (int i = 0; i < names.length; i++) names[i] = items.get(i)[1];
        glass().list("Open which app?", names, -1, new Glass.Pick() {
            public void on(int w) {
                sp.edit().putInt(key, Gestures.OPEN_APP).putString(key + "_app", items.get(w)[0]).apply();
                done.run();
            }
        }).show();
    }

    /** single-select chip row stored as an int pref */
    View chipItem(String headline, String supporting, final String key, final int def, final int[] val, final String[] lab) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(10), 0, px(6));
        box.addView(text(headline, 16, onSurface, false));
        if (supporting != null) box.addView(text(supporting, 14, onSurfaceVar, false));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] ch = new TextView[val.length];
        final Runnable paint = new Runnable() { public void run() {
            int cur = sp.getInt(key, def);
            for (int i = 0; i < ch.length; i++) {
                boolean on = val[i] == cur;
                ch[i].setText((on ? "\u25A0 " : "") + lab[i].toUpperCase(Locale.getDefault()));
                ch[i].setTextColor(on ? onPrimary : onSurfaceVar);
                ch[i].setBackground(ripple(new Glass.Cut(on ? primary : Color.TRANSPARENT, on ? 0 : outlineVar, px(6), Math.max(1, px(1)), 0, 0, 0), 0, onSurface));
                ch[i].setContentDescription(headline + ": " + lab[i] + (on ? ", selected" : ""));
            }
        } };
        for (int i = 0; i < val.length; i++) {
            final int v = val[i];
            ch[i] = text("", 12, onSurfaceVar, false);
            ch[i].setTypeface(MetroShade.mono(this)); ch[i].setLetterSpacing(0.06f);
            ch[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(32), 1f);
            lp.rightMargin = px(6); lp.topMargin = px(8); lp.bottomMargin = px(4);
            row.addView(ch[i], lp);
            ch[i].setOnClickListener(new View.OnClickListener() { public void onClick(View x) { sp.edit().putInt(key, v).apply(); paint.run(); } });
        }
        box.addView(row);
        paint.run();
        deps.reg(key, box, box);
        return box;
    }

    /** "Text size" list item with single-select chips; val 0 = Android's font size, -1 = same as the home screen */
    View textSizeItem(final String key, final int def, final int[] val, final String firstLabel) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(10), 0, px(6));
        box.addView(text("Text size", 16, onSurface, false));
        final TextView note = text("", 14, onSurfaceVar, false);
        box.addView(note);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] ch = new TextView[val.length];
        final Runnable paint = new Runnable() { public void run() {
            int cur = sp.getInt(key, def);
            for (int i = 0; i < ch.length; i++) {
                boolean on = val[i] == cur;
                String l = i == 0 ? firstLabel : val[i] + "%";
                ch[i].setText((on ? "\u25A0 " : "") + l.toUpperCase(Locale.getDefault()));
                ch[i].setTextColor(on ? onPrimary : onSurfaceVar);
                ch[i].setBackground(ripple(new Glass.Cut(on ? primary : Color.TRANSPARENT, on ? 0 : outlineVar, px(6), Math.max(1, px(1)), 0, 0, 0), 0, onSurface));
                ch[i].setContentDescription("Text size " + l + (on ? ", selected" : ""));
            }
            float sys = getResources().getConfiguration().fontScale;
            float[] t = HudRenderer.textScales(sp.getInt("textScale", 0), sp.getInt("textScaleLock", -1), sp.getInt("textScaleDream", -1), sys);
            int eff = Math.round(100 * (key.equals("textScale") ? t[0] : key.equals("textScaleLock") ? t[1] : t[2]));
            note.setText(cur == 0 ? "Follows Android's font size: " + eff + "%" + (sys > 1.25f || sys < 0.85f ? " (HUD limited to 85–125%)" : "")
                    : cur < 0 ? "Same as the home screen: " + eff + "%" : "Fixed at " + eff + "%");
        } };
        for (int i = 0; i < val.length; i++) {
            final int v = val[i];
            ch[i] = text("", 12, onSurfaceVar, false);
            ch[i].setTypeface(MetroShade.mono(this)); ch[i].setLetterSpacing(0.06f);
            ch[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(32), i == 0 ? 1.4f : 1f);
            lp.rightMargin = px(6); lp.topMargin = px(8); lp.bottomMargin = px(4);
            row.addView(ch[i], lp);
            ch[i].setOnClickListener(new View.OnClickListener() { public void onClick(View x) { sp.edit().putInt(key, v).apply(); paint.run(); } });
        }
        box.addView(row);
        paint.run();
        onResumeHooks.add(paint);                          // the home size can change on another tab
        TextView hint = text("Small text only (tiles, labels, readouts); the big numerals keep their size.", 12, onSurfaceVar, false);
        hint.setPadding(0, px(4), 0, 0);
        box.addView(hint);
        return box;
    }

    // ------------------------------------------------------------------ backup + diagnostics (v31)
    static final int RC_EXPORT = 9101, RC_IMPORT = 9102, RC_EXPORT_ENC = 9103, RC_PAGER = 9104;
    TextView backupStatus;
    char[] backupPass;                                             // the password for the encrypted export, until it is written

    /** a password, twice when it protects a new file */
    void askPassword(final String title, final boolean twice, final Backup.Pass then) {
        final LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(px(20), px(8), px(20), 0);
        final android.widget.EditText a = new android.widget.EditText(this), b = new android.widget.EditText(this);
        for (android.widget.EditText e : new android.widget.EditText[]{a, b}) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        a.setHint("password"); b.setHint("again");
        box.addView(a); if (twice) box.addView(b);
        new android.app.AlertDialog.Builder(this).setTitle(title).setView(box).setNegativeButton("Cancel", null)
                .setPositiveButton("OK", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                    String p = a.getText().toString();
                    if (p.length() < 8) { backupStatus.setText("A password of eight characters or more."); return; }
                    if (twice && !p.equals(b.getText().toString())) { backupStatus.setText("The two passwords differ."); return; }
                    then.on(p.toCharArray());
                } }).show();
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri u = data.getData();
        if (rc == RC_PAGER) { People.open(this, u); return; }
        try {
            if (rc == RC_EXPORT || rc == RC_EXPORT_ENC) {
                java.io.OutputStream o = getContentResolver().openOutputStream(u);
                String js = Backup.export(SetWallpaper.this, sp);
                if (rc == RC_EXPORT_ENC && backupPass != null) { js = Backup.seal(js, backupPass); java.util.Arrays.fill(backupPass, '\0'); backupPass = null; }
                o.write(js.getBytes("UTF-8")); o.close();
                if (backupStatus != null) backupStatus.setText(rc == RC_EXPORT_ENC ? "Saved, encrypted (AES-256-GCM). Without the password it can't be read, by anyone." : "Saved.");
            } else if (rc == RC_IMPORT) {
                InputStream in = getContentResolver().openInputStream(u);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                final String txt = bo.toString("UTF-8");
                if (Backup.sealed(txt)) {                          // an encrypted backup: its password first
                    askPassword("Backup password", false, new Backup.Pass() { public void on(char[] pw) {
                        try {
                            String js = Backup.open(txt, pw);
                            int k = Backup.apply(SetWallpaper.this, sp, js);
                            Alerts.ensureJob(SetWallpaper.this); build();
                            if (backupStatus != null) backupStatus.setText("Loaded " + k + " settings.");
                        } catch (Exception e) { if (backupStatus != null) backupStatus.setText("Wrong password, or not a TN-HUD backup."); }
                        finally { java.util.Arrays.fill(pw, '\0'); }
                    } });
                    return;
                }
                int k = Backup.apply(SetWallpaper.this, sp, txt);
                Alerts.ensureJob(this);
                build();
                if (backupStatus != null) backupStatus.setText("Loaded " + k + " settings.");
            }
        } catch (Exception e) {
            if (backupStatus != null) backupStatus.setText("Failed: " + e.getMessage());
        }
    }

    String diagText() {
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        String[][] src = {{"wx", "Weather    "}, {"sw", "NOAA SWPC  "}, {"tle", "CelesTrak  "}};
        for (String[] s0 : src) {
            long ok = sp.getLong("dg_" + s0[0] + "_ok", 0), tr = sp.getLong("dg_" + s0[0] + "_try", 0);
            String err = sp.getString("dg_" + s0[0] + "_err", null);
            b.append(s0[1]).append(ok == 0 ? "never ok" : "ok " + ago(now - ok) + " ago");
            if (err != null) b.append("\n           last try ").append(tr == 0 ? "?" : ago(now - tr) + " ago").append(": ").append(err);
            b.append('\n');
        }
        b.append("Location   ").append(sp.getString("dg_loc", "unknown")).append('\n');
        long pa = sp.getLong("dg_perfAt", 0);
        if (pa > 0) b.append(String.format(Locale.US, "Drawing    %.1f ms/frame, %.0f frames/h (%s ago)\n", sp.getFloat("dg_frameMs", 0), sp.getFloat("dg_framesH", 0), ago(now - pa)));
        else b.append("Drawing    no data yet (needs 5 min of HUD time)\n");
        boolean al = sp.getBoolean("alAurora", false) || sp.getBoolean("alStorm", false) || sp.getBoolean("alPass", false) || sp.getBoolean("alStarlink", false);
        b.append("Alerts     ").append(al ? "on" : "off");
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) b.append(" (notifications not allowed)");
        b.append('\n');
        b.append(Jank.report()).append('\n');
        try { b.append("Version    ").append(getPackageManager().getPackageInfo(getPackageName(), 0).versionName).append(" · Android ").append(Build.VERSION.RELEASE); }
        catch (Exception ignored) { }
        return b.toString();
    }

    // ------------------------------------------------------------------ permissions (v24)
    static final String P_COARSE = "android.permission.ACCESS_COARSE_LOCATION", P_FINE = "android.permission.ACCESS_FINE_LOCATION";

    boolean has(String p) { return checkSelfPermission(p) == 0; }

    /** row: headline, what it powers, live status; Allow (runtime dialog, or system page after "don't ask again") / Revoke */
    View permRow(String headline, String what, final String[] req, final String check, final int rc) {
        final LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(88));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        tx.addView(text(what, 14, onSurfaceVar, false));
        final TextView st = text("", 12, onSurfaceVar, true);
        st.setPadding(0, px(4), 0, 0);
        tx.addView(st);
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final FrameLayout slot = new FrameLayout(this);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.leftMargin = px(16);
        r.addView(slot, sl);
        onResumeHooks.add(new Runnable() { public void run() {
            boolean on = has(check);
            boolean blocked = !on && sp.getBoolean("asked_" + check, false) && !shouldShowRequestPermissionRationale(check);
            boolean needsCoarse = !on && check.endsWith("BACKGROUND_LOCATION") && !has(P_COARSE);
            st.setText(on ? "✓ Allowed" : needsCoarse ? "Needs approximate location first" : blocked ? "Denied · Allow opens system settings" : "Not allowed");
            st.setTextColor(on ? primary : blocked ? error : onSurfaceVar);
            slot.removeAllViews();
            if (!on) {
                slot.addView(button("Allow", 1, new View.OnClickListener() { public void onClick(View v) {
                    if (check.endsWith("BACKGROUND_LOCATION") && !has(P_COARSE)) { requestPermissions(new String[]{P_COARSE}, 3); return; }
                    boolean blk = sp.getBoolean("asked_" + check, false) && !shouldShowRequestPermissionRationale(check);
                    sp.edit().putBoolean("asked_" + check, true).apply();
                    if (blk) appSettings(); else requestPermissions(req, rc);
                } }));
            } else {
                slot.addView(button(Build.VERSION.SDK_INT >= 33 ? "Revoke" : "Manage", 2, new View.OnClickListener() { public void onClick(View v) {
                    if (Build.VERSION.SDK_INT >= 33) confirmRevoke(revokeSet(check)); else appSettings();
                } }));
            }
        } });
        return r;
    }

    /** revoking a location level also revokes the levels that depend on it */
    String[] revokeSet(String p) {
        if (p.equals(P_COARSE)) return new String[]{P_COARSE, P_FINE, "android.permission.ACCESS_BACKGROUND_LOCATION"};
        return new String[]{p};
    }

    void confirmRevoke(final String[] perms) {
        glass().message("Revoke access?", "TN-HUD will close and restart to apply this; the wallpaper reloads by itself.",
                new String[]{"Cancel", "Revoke"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                try {
                    java.util.List<String> l = new java.util.ArrayList<String>();
                    for (String p : perms) if (has(p)) l.add(p);
                    revokeSelfPermissionsOnKill(l);
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() {
                        finishAffinity();
                        android.os.Process.killProcess(android.os.Process.myPid());
                    } }, 400);
                } catch (Throwable e) { appSettings(); }
            }
        }).show();
    }

    Glass glass() { return new Glass(this, dark, null); }

    /** a setting with many choices: shows the current one, a tap opens the list */
    View pickItem(final String headline, final String key, final int def, final String[] names) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, px(10), 0, px(10));
        r.addView(text(headline, 16, onSurface, false));
        final TextView cur = text("", 14, primary, false);
        r.addView(cur);
        final Runnable paint = new Runnable() { public void run() { int v = sp.getInt(key, def); cur.setText(v >= 0 && v < names.length ? names[v] : names[0]); } };
        paint.run();
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 0, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            glass().list(headline, names, sp.getInt(key, def), new Glass.Pick() { public void on(int w) { sp.edit().putInt(key, w).apply(); paint.run(); } }).show();
        } });
        deps.reg(key, r, r);
        return r;
    }

    void appSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)));
        } catch (Exception ignored) { }
    }

    String dataStatusText() {
        long now = System.currentTimeMillis();
        long sw = sp.getLong("swUpd", 0);
        java.io.File tf = new java.io.File(getFilesDir(), "tle.txt");
        String a = sw == 0 ? "Space weather (NOAA): not fetched yet; it updates while the HUD is visible and online."
                : "Space weather (NOAA): updated " + ago(now - sw) + " ago.";
        String b = !tf.exists() ? "Orbit data (CelesTrak): not fetched yet; it downloads once a day."
                : "Orbit data (CelesTrak): " + ago(now - tf.lastModified()) + " old.";
        boolean loc = sp.contains("city") || sp.getBoolean("liveloc", false);
        String c = loc ? "Location for sky events: " + (sp.getBoolean("liveloc", false) ? "live" : sp.getString("city", "")) + "."
                : "Location for sky events: none; set a city in Places & weather.";
        return a + "\n" + b + "\n" + c;
    }

    static String ago(long ms) {
        long m = Math.max(0, ms / 60000);
        if (m < 1) return "under a minute";
        if (m < 60) return m + " min";
        if (m < 2880) return (m / 60) + " h";
        return (m / 1440) + " days";
    }

    // ------------------------------------------------------------------ components
    TextView text(String t, float spSize, int color, boolean medium) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(color); v.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize);
        MetroShade.fonts(this);                                      // the launcher's family, not the system's
        v.setTypeface(medium ? MetroShade.semi : MetroShade.regular);
        v.setLineSpacing(0, 1.15f);
        return v;
    }

    TextView body(String t) { TextView v = text(t, 14, onSurfaceVar, false); v.setPadding(0, px(6), 0, px(6)); return v; }

    Drawable shape(int fill, float radiusDp, int strokeCol, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(0);                   // Metro: square everything
        if (strokeDp > 0) g.setStroke(Math.max(1, px(strokeDp)), strokeCol);
        return g;
    }

    Drawable ripple(Drawable content, float radiusDp, int stateColor) {
        // Metro press: a flat tint while the finger is down, no ripple
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        Drawable.ConstantState cs = content.getConstantState();          // the pressed layer gets its own copy: one drawable in two
        Drawable under = cs != null ? cs.newDrawable().mutate() : content;   // states warned on every row and shared its bounds
        sl.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.LayerDrawable(new Drawable[]{under, new ColorDrawable(withAlpha(stateColor, 0.18f))}));
        sl.addState(new int[0], content);
        return sl;
    }

    /** M3 filled card with title (titleMedium) and optional supporting text */
    final java.util.ArrayList<Object[]> sections = new java.util.ArrayList<Object[]>();   // {page index, title, card} for the jump chips

    /** a section card in the launcher's look: black panel, a hairline edge with the top-right corner cut, an accent tick */
    android.graphics.drawable.Drawable cutCard() {
        return new android.graphics.drawable.Drawable() {
            final android.graphics.Paint q = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(android.graphics.Canvas c) {
                android.graphics.Rect r = getBounds();
                android.graphics.Path p = Metro.ncShape(new android.graphics.Path(), r.left + 1, r.top + 1, r.right - 1, r.bottom - 1, 14 * dp, 4 * dp, 28 * dp);
                q.setStyle(android.graphics.Paint.Style.FILL); q.setColor(surf); c.drawPath(p, q);
                q.setStyle(android.graphics.Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(outlineVar); c.drawPath(p, q);
                q.setStyle(android.graphics.Paint.Style.FILL); q.setColor(primary); c.drawRect(r.left + 1, r.top + 18 * dp, r.left + 1 + 2.5f * dp, r.top + 40 * dp, q);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    String installedLine() {
        int l = Updates.installed(this, Link.PKG), i = Updates.installed(this, Updates.ICONS);
        return "Installed: TN-HUD " + Updates.installed(this, getPackageName()) + (l >= 0 ? " \u00b7 Link " + l : "") + (i >= 0 ? " \u00b7 Icons " + i : "");
    }

    LinearLayout card(String title, String supporting) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(cutCard());
        sections.add(new Object[]{pageCols.size() - 1, title, c});
        c.setPadding(px(16), px(16), px(16), px(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(12);
        col.addView(c, lp);
        TextView ct0 = text(title.toUpperCase(Locale.getDefault()), 18, onSurface, true);
        ct0.setLetterSpacing(0.06f);
        c.addView(ct0);
        if (supporting != null) { TextView s2 = text(supporting, 14, onSurfaceVar, false); s2.setPadding(0, px(4), 0, px(8)); c.addView(s2); }
        return c;
    }

    void divider(LinearLayout parent) {
        View v = new View(this); v.setBackgroundColor(outlineVar);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1)));
        lp.topMargin = px(4); lp.bottomMargin = px(4);
        parent.addView(v, lp);
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(8), 0, px(4));
        return r;
    }

    /** kind 0 filled, 1 tonal, 2 outlined; 40 dp tall, fully rounded, labelLarge */
    /** mark the devices the carry check always expects (others are learnt from your departures) */
    void carryPicker() {
        Devices.load(this);
        try { Devices.refresh(this); } catch (Throwable ignored) { }    // names and kinds as Bluetooth reports them now
        final java.util.ArrayList<Devices.D> all = Devices.list();
        if (all.isEmpty()) { Metro.toast(this, "No Bluetooth devices seen yet"); return; }
        // one row per name: earbuds that use two Bluetooth addresses are one thing to carry
        final java.util.ArrayList<String> keys = new java.util.ArrayList<String>();
        final java.util.ArrayList<java.util.ArrayList<Devices.D>> groups = new java.util.ArrayList<java.util.ArrayList<Devices.D>>();
        for (Devices.D d : all) {
            String k = d.name == null ? d.addr : d.name;
            int i = keys.indexOf(k);
            if (i < 0) { keys.add(k); groups.add(new java.util.ArrayList<Devices.D>()); i = keys.size() - 1; }
            groups.get(i).add(d);
        }
        String[] names = new String[keys.size()]; final boolean[] on = new boolean[keys.size()];
        for (int i = 0; i < names.length; i++) {
            Devices.D d0 = groups.get(i).get(0);
            int kind = d0.kind; for (Devices.D d : groups.get(i)) if (d.kind != Devices.K_OTHER) kind = d.kind;
            names[i] = keys.get(i) + "  \u00b7  " + Devices.KIND[kind].toLowerCase(java.util.Locale.ROOT);
            for (Devices.D d : groups.get(i)) if (d.carry) on[i] = true;
        }
        glass().multi("What I carry", names, on, new String[]{"Cancel", "Save"}, new Glass.Multi() { public void on(boolean[] ch) {
            for (int i = 0; i < ch.length; i++) for (Devices.D d : groups.get(i)) d.carry = ch[i];
            Devices.save(SetWallpaper.this);
        } }).show();
    }

    TextView button(String label, int kind, View.OnClickListener l) {
        // the pop-ups' button: mono upper case on a cut-corner plate (0 filled, 1 tonal, 2 outlined)
        TextView b = text(label.toUpperCase(Locale.getDefault()), 12, kind == 0 ? onPrimary : kind == 1 ? onSecC : primary, false);
        b.setTypeface(MetroShade.mono(this));
        b.setLetterSpacing(0.1f);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(40)); b.setMinimumHeight(px(40));
        b.setPadding(px(16), 0, px(18), 0);
        int fill = kind == 0 ? primary : kind == 1 ? secC : Color.TRANSPARENT;
        b.setBackground(ripple(new Glass.Cut(fill, kind == 2 ? outlineVar : 0, px(8), Math.max(1, px(1)), 0, 0, 0), 0, kind == 0 ? onPrimary : onSurface));
        b.setClickable(true); b.setFocusable(true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(40));
        lp.topMargin = px(4); lp.bottomMargin = px(4);      // keeps a 48 dp touch row
        b.setLayoutParams(lp);
        return b;
    }

    /** M3 list item (56/72 dp) with trailing switch; the whole row toggles */
    View switchItem(String headline, String supporting, final String key, boolean def, final Runnable after) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(supporting == null ? 56 : 72));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        if (supporting != null) tx.addView(text(supporting, 14, onSurfaceVar, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final M3Switch sw = new M3Switch(this, sp.getBoolean(key, def));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(64), px(48)); sl.leftMargin = px(12);
        r.addView(sw, sl);
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = !sw.on; sw.set(on);
                sp.edit().putBoolean(key, on).apply();
                if (after != null) after.run();
                updateLocStatus();
            }
        });
        r.setContentDescription(headline);
        deps.reg(key, r, tx);
        return r;
    }

    /** several related switches as one row: "4 of 6 on"; tap for the list (the shared pop-up) */
    /** name the place you're at (its fix, and its Wi-Fi when on one) */
    void placeHere(final Runnable after) {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true); e.setHint("gym, cabin, mum's\u2026");
        e.setPadding(px(20), px(12), px(20), px(12));
        new android.app.AlertDialog.Builder(this).setTitle("Name this place").setView(e).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int b) {
                    final String n = Spots.clean(e.getText().toString());
                    if (n.isEmpty() || n.equals("home") || n.equals("work")) { Metro.toast(SetWallpaper.this, "Give it another name"); return; }
                    Metro.toast(SetWallpaper.this, "Finding where you are\u2026");
                    Places.now(SetWallpaper.this, new Places.Got() { public void on(android.location.Location f) {
                        if (f == null) { Metro.toast(SetWallpaper.this, "No location fix: is location on?"); return; }
                        String s = Devices.ssid(SetWallpaper.this);
                        if (s != null && (s.equals(Places.wifiOf(SetWallpaper.this, "home")) || s.equals(Places.wifiOf(SetWallpaper.this, "work")))) s = null;   // home's Wi-Fi stays home's
                        Spots.add(SetWallpaper.this, n, f, s);
                        Metro.toast(SetWallpaper.this, "Saved " + n + " (\u00b1" + Math.round(f.getAccuracy()) + " m)" + (s == null ? "" : " \u00b7 Wi-Fi " + s));
                        after.run();
                    } });
                } }).show();
    }

    /** a place's profile: each row cycles through its choices when tapped */
    void profileDialog(final String place, final Runnable after) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(px(20), px(8), px(20), px(8));
        final ArrayList<String> pivots = new ArrayList<String>(); pivots.add("");
        MetroStart ms = MetroStart.self;
        if (ms != null) for (String pn : ms.pivotNames) if (!"sys".equals(pn)) pivots.add(pn);
        final Object[][] rows = {
                {"Ringer", "Ringer", Spots.RINGER, new String[]{"leave as is", "learn what I choose here", "sound", "vibrate", "silent"}},
                {"Dnd", "Do Not Disturb", Spots.DND, new String[]{"leave as is", "on", "off"}},
                {"Pivot", "Open start on", pivots.toArray(new String[0]), null},
                {"Look", "Lock screen look", Spots.LOOK, new String[]{"leave as is", "tiles", "HUD"}}};
        for (final Object[] r : rows) {
            final TextView t = text("", 15, onSurface, false);
            t.setPadding(0, px(12), 0, px(12));
            final Runnable lab = new Runnable() { public void run() {
                String[] vals = (String[]) r[2], names = (String[]) r[3];
                String v = Spots.get(SetWallpaper.this, (String) r[0], place);
                int i = java.util.Arrays.asList(vals).indexOf(v); if (i < 0) i = 0;
                t.setText(r[1] + ": " + (names != null ? names[i] : vals[i].isEmpty() ? "leave as is" : vals[i]));
            } };
            lab.run();
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                String[] vals = (String[]) r[2];
                int i = java.util.Arrays.asList(vals).indexOf(Spots.get(SetWallpaper.this, (String) r[0], place));
                String nv = vals[(Math.max(0, i) + 1) % vals.length];
                sp.edit().putString("pf" + r[0] + "_" + place, nv).apply();
                lab.run();
            } });
            box.addView(t);
        }
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this).setTitle(place.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + place.substring(1)).setView(box)
                .setPositiveButton("Done", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) { after.run(); } });
        if (!"home".equals(place) && !"work".equals(place))
            b.setNeutralButton("Forget place", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) { Spots.remove(SetWallpaper.this, place); after.run(); } });
        b.show();
    }

    /** home or work from a typed address (Android's geocoder) */
    void placeAddress(final String which, final Runnable after) {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true); e.setHint("street, town");
        e.setPadding(px(20), px(12), px(20), px(12));
        new android.app.AlertDialog.Builder(this).setTitle(which.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + which.substring(1) + " address").setView(e)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Set", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int b) {
                    final String q = e.getText().toString().trim();
                    if (q.isEmpty()) return;
                    new Thread(new Runnable() { public void run() {
                        android.location.Address a = null;
                        try { java.util.List<android.location.Address> L = new android.location.Geocoder(SetWallpaper.this, java.util.Locale.getDefault()).getFromLocationName(q, 1); if (L != null && !L.isEmpty()) a = L.get(0); } catch (Throwable ignored) { }
                        final android.location.Address f = a;
                        runOnUiThread(new Runnable() { public void run() {
                            if (f == null) { Metro.toast(SetWallpaper.this, "Address not found"); return; }
                            Places.set(SetWallpaper.this, which, f.getLatitude(), f.getLongitude());
                            Metro.toast(SetWallpaper.this, "Set: " + (f.getMaxAddressLineIndex() >= 0 ? f.getAddressLine(0) : q));
                            after.run();
                        } });
                    } }).start();
                } }).show();
    }

    View multiItem(final String headline, String supporting, final String[] labels, final String[] keys, final boolean[] defs, final Runnable after) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        if (supporting != null) tx.addView(text(supporting, 14, onSurfaceVar, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView n = text("", 14, primary, false); n.setPadding(px(16), 0, 0, 0);
        final Runnable count = new Runnable() { public void run() {
            int k = 0; for (int i = 0; i < keys.length; i++) if (sp.getBoolean(keys[i], defs == null || defs[i])) k++;
            n.setText(k + " of " + keys.length + " \u203a");
        } };
        count.run();
        r.addView(n);
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            boolean[] on = new boolean[keys.length];
            for (int i = 0; i < keys.length; i++) on[i] = sp.getBoolean(keys[i], defs == null || defs[i]);
            glass().multi(headline, labels, on, new String[]{"Cancel", "Save"}, new Glass.Multi() { public void on(boolean[] c) {
                SharedPreferences.Editor e = sp.edit(); for (int i = 0; i < keys.length; i++) e.putBoolean(keys[i], c[i]); e.apply();
                count.run(); if (after != null) after.run();
            } }).show();
        } });
        r.setContentDescription(headline);
        deps.reg(keys[0], r, tx);
        return r;
    }

    /** list item for a runtime permission: trailing "Allowed" or a tonal Grant button */
    View permItem(String headline, String supporting, final String perm, final int rc) {
        final LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        tx.addView(text(supporting, 14, onSurfaceVar, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final FrameLayout slot = new FrameLayout(this);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.leftMargin = px(16);
        r.addView(slot, sl);
        onResumeHooks.add(new Runnable() {
            public void run() {
                slot.removeAllViews();
                if (checkSelfPermission(perm) == 0) {
                    TextView ok = text("✓ Allowed", 14, primary, true);
                    ok.setPadding(px(12), px(10), px(4), px(10));
                    slot.addView(ok);
                } else {
                    slot.addView(button("Grant", 1, new View.OnClickListener() {
                        public void onClick(View v) { requestPermissions(new String[]{perm}, rc); }
                    }));
                }
            }
        });
        return r;
    }

    /** variant requesting several permissions together (precise location must be requested with coarse): trailing "Allowed" or a tonal Grant button */
    View permItem(String headline, String supporting, final String perm, final int rc, final String[] req) {
        final LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        tx.addView(text(supporting, 14, onSurfaceVar, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final FrameLayout slot = new FrameLayout(this);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.leftMargin = px(16);
        r.addView(slot, sl);
        onResumeHooks.add(new Runnable() {
            public void run() {
                slot.removeAllViews();
                if (checkSelfPermission(perm) == 0) {
                    TextView ok = text("✓ Allowed", 14, primary, true);
                    ok.setPadding(px(12), px(10), px(4), px(10));
                    slot.addView(ok);
                } else {
                    slot.addView(button("Grant", 1, new View.OnClickListener() {
                        public void onClick(View v) { requestPermissions(req, rc); }
                    }));
                }
            }
        });
        return r;
    }

    /** M3 filter chip: 32 dp, 8 dp corners; selected = secondary container + check */
    View chip(final String label, final String key, boolean def) {
        final TextView c = text("", 14, onSurfaceVar, true);
        c.setGravity(Gravity.CENTER);
        c.setPadding(px(10), 0, px(12), 0);
        final boolean[] on = {sp.getBoolean(key, def)};
        final Runnable paint = new Runnable() {
            public void run() {
                c.setText(on[0] ? "✓ " + label : label);
                c.setTextColor(on[0] ? onSecC : onSurfaceVar);
                c.setBackground(ripple(shape(on[0] ? secC : Color.TRANSPARENT, 8, outlineVar, on[0] ? 0 : 1), 8, onSurface));
                c.setContentDescription(label + (on[0] ? ", selected" : ", not selected"));
            }
        };
        paint.run();
        c.setClickable(true);
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { on[0] = !on[0]; sp.edit().putBoolean(key, on[0]).apply(); paint.run(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(32), 1f);
        lp.rightMargin = px(8); lp.topMargin = px(8); lp.bottomMargin = px(8);
        c.setLayoutParams(lp);
        return c;
    }

    /** M3 outlined text field: 56 dp, 4 dp corners, label resting on the outline */
    EditText outlinedField(LinearLayout parent, String label, String value) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(0, px(8), 0, 0);
        final EditText e = new EditText(this);
        e.setText(value); e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setTextColor(onSurface); e.setHintTextColor(onSurfaceVar);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setHint("e.g. Sandefjord");
        e.setPadding(px(16), 0, px(16), 0);
        final GradientDrawable bg = (GradientDrawable) shape(Color.TRANSPARENT, 4, outline, 1);
        e.setBackground(bg);
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) { bg.setStroke(px(has ? 2 : 1), has ? primary : outline); }
        });
        f.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(56)));
        TextView lab = text(label, 12, primary, false);
        lab.setBackgroundColor(surf);
        lab.setPadding(px(4), 0, px(4), 0);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.leftMargin = px(12); ll.topMargin = -px(8);
        f.addView(lab, ll);
        parent.addView(f);
        return e;
    }

    /**
     * The settings switch, in the tiles' look: a plate with two corners cut (top left, bottom right). Off: a hairline
     * plate, a grey block at the left and OFF on the right. On: the plate tinted and edged in the accent with a faint
     * glow, the block at the right in the accent with two grip notches, ON on the left. 56 x 24 dp, 180 ms.
     */
    class M3Switch extends View {
        boolean on;
        float t;
        final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        final android.graphics.Path pa = new android.graphics.Path();

        M3Switch(Context c, boolean initial) {
            super(c); on = initial; t = initial ? 1 : 0; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            tp.setTypeface(MetroShade.mono(c)); tp.setTextSize(9 * dp); tp.setLetterSpacing(0.12f); tp.setTextAlign(Paint.Align.CENTER);
        }

        void set(boolean v) {
            on = v;
            ValueAnimator a = ValueAnimator.ofFloat(t, v ? 1 : 0);
            a.setDuration(180);
            a.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator an) { t = (Float) an.getAnimatedValue(); invalidate(); }
            });
            a.start();
        }

        /** a rectangle with its top-left and bottom-right corners cut by k */
        android.graphics.Path cut(float l, float tp0, float r, float b, float k) {
            pa.reset();
            pa.moveTo(l + k, tp0); pa.lineTo(r, tp0); pa.lineTo(r, b - k); pa.lineTo(r - k, b); pa.lineTo(l, b); pa.lineTo(l, tp0 + k); pa.close();
            return pa;
        }

        @Override protected void onDraw(Canvas c) {
            float w = 56 * dp, h = 24 * dp, x = (getWidth() - w) / 2, y = (getHeight() - h) / 2, k = 6 * dp, s1 = Math.max(1, dp);
            int edge = blend(outlineVar, primary, t);
            if (t > 0) {                                                  // the glow: two wider, fainter edges
                pt.setStyle(Paint.Style.STROKE);
                pt.setStrokeWidth(5 * dp); pt.setColor(withAlpha(primary, 0.10f * t)); c.drawPath(cut(x, y, x + w, y + h, k), pt);
                pt.setStrokeWidth(3 * dp); pt.setColor(withAlpha(primary, 0.18f * t)); c.drawPath(cut(x, y, x + w, y + h, k), pt);
            }
            pt.setStyle(Paint.Style.FILL); pt.setColor(withAlpha(primary, 0.16f * t)); c.drawPath(cut(x, y, x + w, y + h, k), pt);
            pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(s1 * 1.2f); pt.setColor(edge); c.drawPath(cut(x, y, x + w, y + h, k), pt);
            // the block: 22 x 16 dp, inset 4 dp, its own two cut corners
            float bw = 22 * dp, in = 4 * dp, bx = x + in + t * (w - 2 * in - bw), by = y + in, bh = h - 2 * in;
            pt.setStyle(Paint.Style.FILL); pt.setColor(blend(onSurfaceVar, primary, t));
            c.drawPath(cut(bx, by, bx + bw, by + bh, 3 * dp), pt);
            pt.setColor(surface);                                         // grip notches
            float gx = bx + bw / 2;
            c.drawRect(gx - 3 * dp, by + 4 * dp, gx - 3 * dp + s1 * 1.5f, by + bh - 4 * dp, pt);
            c.drawRect(gx + 2 * dp, by + 4 * dp, gx + 2 * dp + s1 * 1.5f, by + bh - 4 * dp, pt);
            // ON on the left (fading in), OFF on the right (fading out), in the free half of the plate
            float ty = y + h / 2 - (tp.descent() + tp.ascent()) / 2;
            if (t > 0.05f) { tp.setColor(withAlpha(primary, t)); c.drawText("ON", x + in + (w - 2 * in - bw) / 2, ty, tp); }
            if (t < 0.95f) { tp.setColor(withAlpha(onSurfaceVar, 1 - t)); c.drawText("OFF", x + w - in - (w - 2 * in - bw) / 2, ty, tp); }
        }
    }

    /** list item: which app opens when the weather is tapped */
    // ---- Ask as the phone's assistant: Android's digital assistant setting (you choose; TN-HUD can't take the role itself)
    View assistantItem() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(10), 0, px(10));
        r.addView(text("Ask as your assistant", 16, onSurface, false));
        String holder = android.provider.Settings.Secure.getString(getContentResolver(), "assistant");
        boolean ours = holder != null && holder.startsWith(getPackageName());
        r.addView(text(ours ? "On: holding the side key, your earbuds' assistant press and the Ask tile in quick settings open Ask, listening"
                : "Tap, then Digital assistant app \u203a TN-HUD: holding the side key and your earbuds' assistant press open Ask. Add the Ask tile to quick settings too.", 14, onSurfaceVar, false));
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            for (String a : new String[]{"android.settings.MANAGE_DEFAULT_APPS_SETTINGS", "android.settings.VOICE_INPUT_SETTINGS", android.provider.Settings.ACTION_SETTINGS}) {
                try { startActivity(new Intent(a)); return; } catch (Throwable ignored) { }
            }
        } });
        return r;
    }

    // ---- bin days (Bins): city, street, house number, looked up on Insert-IT's waste calendar
    View binItem() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(10), 0, px(10));
        r.addView(text("Bin days", 16, onSurface, false));
        final TextView sub = text(binLabel(), 14, onSurfaceVar, false);
        r.addView(sub);
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { binCity(sub); } });
        return r;
    }

    String binLabel() {
        if (!Bins.on(this)) return "Off \u00b7 the evening before a collection, which bins go out (Mannheim and other Insert-IT cities)";
        int n = Bins.dates(this).size();
        return sp.getString("binAddr", "") + " \u00b7 " + Bins.CITIES[Math.min(Bins.CITIES.length - 1, sp.getInt("binCity", 0))][0] + (n > 0 ? " \u00b7 " + n + " collections ahead" : "");
    }

    void binCity(final TextView sub) {
        final String[] names = new String[Bins.CITIES.length + 1];
        for (int i = 0; i < Bins.CITIES.length; i++) names[i] = Bins.CITIES[i][0];
        names[names.length - 1] = "Off";
        glass().list("Bin days \u00b7 city", names, Bins.on(this) ? sp.getInt("binCity", 0) : -1, new Glass.Pick() { public void on(int w) {
            if (w == names.length - 1) { Bins.off(SetWallpaper.this); sub.setText(binLabel()); return; }
            binAddress(w, sub);
        } }).show();
    }

    void binAddress(final int city, final TextView sub) {
        final Glass g = glass();
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        final EditText st = g.field(""), hn = g.field("");
        st.setHint("STREET (MANNHEIM: E.G. \u201cA 3\u201d OR \u201cSECKENHEIMER STR.\u201d)"); st.setSingleLine(true);
        hn.setHint("HOUSE NUMBER"); hn.setSingleLine(true);
        box.addView(g.padded(st)); box.addView(g.padded(hn));
        g.sheet("Bin days \u00b7 " + Bins.CITIES[city][0], box, new String[]{"Cancel", "Find"}, new Glass.Pick() { public void on(int w) {
            if (w != 1) return;
            final String street = st.getText().toString().trim(), num = hn.getText().toString().trim();
            if (street.isEmpty() || num.isEmpty()) { Metro.toast(SetWallpaper.this, "Street and house number"); return; }
            new Thread(new Runnable() { public void run() {
                try {
                    final ArrayList<String[]> S = Bins.streets(city, street);
                    runOnUiThread(new Runnable() { public void run() {
                        if (S.isEmpty()) { Metro.toast(SetWallpaper.this, "No street like \u201c" + street + "\u201d"); return; }
                        String[] exact = null;
                        for (String[] s : S) if (s[1].equalsIgnoreCase(street)) exact = s;
                        if (exact != null || S.size() == 1) { binNumber(city, exact != null ? exact : S.get(0), num, sub); return; }
                        String[] nm = new String[Math.min(S.size(), 40)];
                        for (int i = 0; i < nm.length; i++) nm[i] = S.get(i)[1];
                        glass().list("Which street?", nm, -1, new Glass.Pick() { public void on(int k) { binNumber(city, S.get(k), num, sub); } }).show();
                    } });
                } catch (final Throwable t) { runOnUiThread(new Runnable() { public void run() { Metro.toast(SetWallpaper.this, "Couldn't reach the waste calendar"); } }); }
            } }).start();
        } }).show();
    }

    void binNumber(final int city, final String[] street, final String num, final TextView sub) {
        new Thread(new Runnable() { public void run() {
            try {
                final ArrayList<String[]> H = Bins.locations(city, street[0], num);
                String[] pick = null;
                for (String[] h : H) if (h[1].equalsIgnoreCase(num)) pick = h;
                if (pick == null && H.size() == 1) pick = H.get(0);
                if (pick == null) {
                    runOnUiThread(new Runnable() { public void run() { Metro.toast(SetWallpaper.this, H.isEmpty() ? "No house " + num + " on " + street[1] : "More than one match: try the exact number"); } });
                    return;
                }
                Bins.set(SetWallpaper.this, city, Integer.parseInt(pick[0]), street[1] + " " + pick[1]);
                final boolean ok = Bins.refresh(SetWallpaper.this, true);
                runOnUiThread(new Runnable() { public void run() {
                    sub.setText(binLabel());
                    ArrayList<String[]> D = Bins.dates(SetWallpaper.this);
                    Metro.toast(SetWallpaper.this, !ok ? "Saved; the calendar comes later" : D.isEmpty() ? "No collections found" : "Next: " + D.get(0)[1] + " " + D.get(0)[0].substring(6) + "." + D.get(0)[0].substring(4, 6) + ".");
                } });
            } catch (Throwable t) { runOnUiThread(new Runnable() { public void run() { Metro.toast(SetWallpaper.this, "Couldn't reach the waste calendar"); } }); }
        } }).start();
    }

    View wxAppItem() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(10), 0, px(10));
        r.addView(text("Weather app", 16, onSurface, false));
        final TextView sub = text(appLabel(sp.getString("wxApp", null), "Samsung Weather (default)"), 14, onSurfaceVar, false);
        r.addView(sub);
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickApp(sub); } });
        return r;
    }

    String appLabel(String pkg, String def) {
        if (pkg == null) return def;
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString(); }
        catch (Exception e) { return def; }
    }

    /** M3 dialog: 28 dp corners, surface container high, headline, scrolling list, text button */
    void pickApp(final TextView sub) {
        Intent q = new Intent(Intent.ACTION_MAIN); q.addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> apps = getPackageManager().queryIntentActivities(q, 0);
        final ArrayList<String[]> items = new ArrayList<String[]>();
        items.add(new String[]{null, "Samsung Weather (default)"});
        for (android.content.pm.ResolveInfo ri : apps) items.add(new String[]{ri.activityInfo.packageName, ri.loadLabel(getPackageManager()).toString()});
        java.util.Collections.sort(items.subList(1, items.size()), new java.util.Comparator<String[]>() {
            public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); }
        });
        String cur = sp.getString("wxApp", null);
        String[] names = new String[items.size()]; int sel = 0;
        for (int i = 0; i < names.length; i++) { names[i] = items.get(i)[1]; if (cur == null ? items.get(i)[0] == null : cur.equals(items.get(i)[0])) sel = i; }
        glass().list("Open weather in", names, sel, new Glass.Pick() { public void on(int w) {
            String[] it = items.get(w);
            if (it[0] == null) sp.edit().remove("wxApp").apply(); else sp.edit().putString("wxApp", it[0]).apply();
            sub.setText(it[1]);
        } }).show();
    }

    // ------------------------------------------------------------------ actions
    void applyWallpaper() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(this, HudWallpaper.class));
        try { startActivity(i); } catch (Exception e) { startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)); }
    }

    void updateLocStatus() {
        if (locStatus == null) return;
        boolean fg = checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == 0;
        boolean bgp = Build.VERSION.SDK_INT < 29 || checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") == 0;
        if (!sp.getBoolean("liveloc", false)) { locStatus.setText("Live location off · using the saved city"); locStatus.setTextColor(onSurfaceVar); }
        else if (!fg) { locStatus.setText("Location not allowed"); locStatus.setTextColor(error); }
        else if (!bgp) { locStatus.setText("Allowed only while in use · set “all the time” in Permissions"); locStatus.setTextColor(error); }
        else { locStatus.setText("Live location ready"); locStatus.setTextColor(primary); }
    }

    void geocode(final String q) {
        if (q.length() == 0) return;
        cityStatus.setText("Searching…"); cityStatus.setTextColor(onSurfaceVar);
        new Thread(new Runnable() {
            public void run() {
                String msg; int colr;
                try {
                    URL u = new URL("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name="
                            + URLEncoder.encode(q, "UTF-8"));
                    JSONObject js = new JSONObject(get(u));
                    JSONArray r = js.optJSONArray("results");
                    if (r == null || r.length() == 0) { msg = "Not found: " + q; colr = error; }
                    else {
                        JSONObject o = r.getJSONObject(0);
                        String name = o.getString("name").toUpperCase(Locale.US);
                        double lat = o.getDouble("latitude"), lon = o.getDouble("longitude");
                        sp.edit().putString("cityQuery", q).putString("city", name)
                                .putString("lat", Double.toString(lat)).putString("lon", Double.toString(lon)).apply();
                        msg = String.format(Locale.US, "Saved: %s, %s (%.2f, %.2f)", name, o.optString("country_code", "?"), lat, lon);
                        colr = primary;
                    }
                } catch (Throwable e) { msg = "Lookup failed (" + e.getClass().getSimpleName() + ")"; colr = error; }
                final String m = msg; final int cc = colr;
                runOnUiThread(new Runnable() { public void run() { cityStatus.setText(m); cityStatus.setTextColor(cc); } });
            }
        }).start();
    }

    static String get(URL u) throws Exception {
        HttpURLConnection con = (HttpURLConnection) u.openConnection();
        con.setConnectTimeout(8000); con.setReadTimeout(8000);
        con.setRequestProperty("User-Agent", "TN-HUD-Live (Android live wallpaper)");
        try {
            InputStream in = con.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            Cost.net(bo.size());
            return bo.toString("UTF-8");
        } finally { con.disconnect(); }
    }
}
