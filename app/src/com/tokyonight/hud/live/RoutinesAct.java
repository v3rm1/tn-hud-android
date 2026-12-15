package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Routines Control Board: one pure-black dashboard uniting TN-HUD's automatic rules — built-in toggles
 * (flip-to-quiet ledger, venue quiet, auto-flight, smart alarm, quiet timer), place profiles (Spots),
 * per-app rules (AppRules), and custom triggers (Trigger).
 */
public class RoutinesAct extends Activity {
    private LinearLayout body;
    private float dp;
    private Typeface mono;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        dp = getResources().getDisplayMetrics().density;
        Metro.loadAccent(Prefs.of(this));
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        SubAppChrome.pad(body, 16, 12, 16, 24);
        sv.addView(body);
        setContentView(sv);
        rebuild();
    }

    @Override protected void onResume() {
        super.onResume();
        if (body != null) rebuild();
    }

    private void rebuild() {
        body.removeAllViews();
        final SharedPreferences sp = Prefs.of(this);

        body.addView(SubAppChrome.header(this, "ROUTINES", HomeData.VIOLET, null));
        TextView sub0 = new TextView(this);
        sub0.setText("AUTOMATION CONTROL BOARD");
        sub0.setTextSize(9f); sub0.setLetterSpacing(0.14f); sub0.setTextColor(Metro.DIM); sub0.setTypeface(mono);
        sub0.setPadding(0, Math.round(2 * dp), 0, Math.round(10 * dp));
        body.addView(sub0);
        if (!Priv.ready()) {
            addRow("SHIZUKU OFFLINE \u00b7 TAP TO ATTACH", "Needed for Travel mode, Stay awake, and per-app Hz rules", HomeData.ORANGE,
                    new Runnable() { public void run() {
                        try { Priv.attach(); } catch (Throwable ignored) { }
                        Metro.toast(RoutinesAct.this, Priv.ready() ? "Shizuku attached" : "Open Shizuku app to start service");
                        rebuild();
                    } });
        }

        addSection("AUTOMATIC MODES");
        addToggle("Flip-to-quiet ledger", "Log missed alerts while face-down", sp.getBoolean("flLedger", true),
                new Runnable() { public void run() { sp.edit().putBoolean("flLedger", !sp.getBoolean("flLedger", true)).apply(); rebuild(); } });
        addToggle("Venue quiet", "Silence automatically at cinemas, theatres, libraries", sp.getBoolean("vqOn", true),
                new Runnable() { public void run() { sp.edit().putBoolean("vqOn", !sp.getBoolean("vqOn", true)).apply(); rebuild(); } });
        addToggle("Auto-flight mode", "Detect take-off & landing from barometer + speed", sp.getBoolean("afOn", true),
                new Runnable() { public void run() { sp.edit().putBoolean("afOn", !sp.getBoolean("afOn", true)).apply(); rebuild(); } });
        addToggle("Smart wake alarm", "Wake earlier on heavy rain, snow or early events", sp.getBoolean("saOn", true),
                new Runnable() { public void run() { sp.edit().putBoolean("saOn", !sp.getBoolean("saOn", true)).apply(); rebuild(); } });
        addRow("Quiet timer", QuietSheet.active(this) ? "ACTIVE · until " + Day.hm(QuietSheet.until(this)) : "OFF · tap to start",
                QuietSheet.active(this) ? Metro.ACCENT : Metro.DIM,
                new Runnable() { public void run() { QuietSheet.show(RoutinesAct.this); } });
        addRow("Travel mode (Shizuku)", TravelMode.active(this) ? "ON · DNS off · 60 Hz · Battery Saver (tap to restore)" : "OFF · tap for captive-portal + battery travel preset",
                TravelMode.active(this) ? HomeData.ORANGE : Metro.DIM,
                new Runnable() { public void run() { Metro.toast(RoutinesAct.this, TravelMode.toggle(RoutinesAct.this)); rebuild(); } });
        addRow("Stay awake (Shizuku)", AwakeTimer.active(this) ? "ACTIVE · until " + Day.hm(AwakeTimer.until(this)) + " (tap to restore)" : "OFF · tap to keep screen awake 10 min",
                AwakeTimer.active(this) ? HomeData.CYAN : Metro.DIM,
                new Runnable() { public void run() {
                    String msg = AwakeTimer.active(RoutinesAct.this) ? AwakeTimer.stop(RoutinesAct.this) : AwakeTimer.start(RoutinesAct.this, 10);
                    Metro.toast(RoutinesAct.this, msg);
                    rebuild();
                } });
        addRow("Trim app caches (Shizuku)", "Reclaim stale Android caches safely (pm trim-caches)", Metro.SUB,
                new Runnable() { public void run() {
                    Metro.toast(RoutinesAct.this, "Trimming caches\u2026");
                    new Thread(new Runnable() { public void run() {
                        final String res = Care.trimCaches();
                        runOnUiThread(new Runnable() { public void run() { Metro.toast(RoutinesAct.this, res); } });
                    } }).start();
                } });

        addSection("SCHEDULED WINDOWS");
        final ArrayList<ScheduleRule.Rule> sch = ScheduleRule.all(this);
        for (int i = 0; i < sch.size(); i++) {
            final int idx = i;
            ScheduleRule.Rule r = sch.get(i);
            String days = "12345".equals(r.days) ? "Mon-Fri" : "1234567".equals(r.days) ? "Daily" : r.days;
            addRow(r.name + "  [" + (r.on ? "ON" : "OFF") + "]",
                    ScheduleRule.hm(r.startMin) + "-" + ScheduleRule.hm(r.endMin) + " · " + days + " · " + r.mode.toUpperCase(Locale.ROOT) + "  (tap: toggle)",
                    r.on ? Metro.ACCENT : Metro.DIM,
                    new Runnable() { public void run() {
                        sch.get(idx).on = !sch.get(idx).on;
                        ScheduleRule.save(RoutinesAct.this, sch);
                        rebuild();
                    } });
        }
        addRow("+ ADD SCHEDULE WINDOW", "Deep work (09:00-11:30), Afternoon focus (14:00-16:00), or Evening quiet (22:30-07:00)", Metro.TEXT,
                new Runnable() { public void run() {
                    String[] presets = {
                        "Deep work · 09:00-11:30 (Mon-Fri, Focus)",
                        "Afternoon focus · 14:00-16:00 (Mon-Fri, Focus)",
                        "Evening quiet · 22:30-07:00 (Daily, Quiet)",
                        "Clear all scheduled windows"
                    };
                    new Glass(RoutinesAct.this, true, null).list("Schedule window", "ADD", presets, -1, new Glass.Pick() { public void on(int w) {
                        ArrayList<ScheduleRule.Rule> cur = ScheduleRule.all(RoutinesAct.this);
                        if (w == 3) { cur.clear(); ScheduleRule.save(RoutinesAct.this, cur); rebuild(); return; }
                        ScheduleRule.Rule nr = new ScheduleRule.Rule(); nr.on = true;
                        if (w == 0) { nr.name = "Deep work"; nr.startMin = 540; nr.endMin = 690; nr.mode = "focus"; nr.days = "12345"; }
                        else if (w == 1) { nr.name = "Afternoon focus"; nr.startMin = 840; nr.endMin = 960; nr.mode = "focus"; nr.days = "12345"; }
                        else { nr.name = "Evening quiet"; nr.startMin = 1350; nr.endMin = 420; nr.mode = "quiet"; nr.days = "1234567"; }
                        cur.add(nr); ScheduleRule.save(RoutinesAct.this, cur); rebuild();
                    } }).show();
                } });

        addSection("PLACE PROFILES");
        ArrayList<String> places = Spots.places(this);
        if (places.isEmpty()) {
            addDim("No saved places yet. Save one from the map or Ask (\"this is home\").");
        } else {
            for (String pl : places) {
                String desc = Spots.describe(this, pl);
                addRow(pl.toUpperCase(Locale.ROOT), desc.isEmpty() ? "saved spot · no auto profile yet" : desc, Metro.TEXT, null);
            }
        }

        addSection("PER-APP RULES");
        String arRaw = Prefs.str(this, AppRules.LIST, "").trim();
        if (arRaw.isEmpty()) {
            addDim("No per-app rules. Long-press any app in the drawer > App rules.");
        } else {
            PackageManager pm = getPackageManager();
            for (String pkg : arRaw.split(",")) {
                final String p = pkg.trim();
                if (p.isEmpty()) continue;
                AppRules.Rule r = AppRules.get(this, p);
                if (r.empty()) continue;
                String lbl = p;
                try { lbl = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(); } catch (Throwable ignored) { }
                addRow(lbl, AppRules.summary(r) + "  (tap to clear)", Metro.ACCENT, new Runnable() {
                    public void run() {
                        AppRules.save(RoutinesAct.this, p, new AppRules.Rule());
                        Metro.toast(RoutinesAct.this, "Cleared rule for " + p);
                        rebuild();
                    }
                });
            }
        }

        addSection("CUSTOM TRIGGERS");
        ArrayList<String[]> rules = Trigger.rules(this);
        if (rules.isEmpty()) {
            body.addView(SubAppChrome.emptyCard(this, "NO CUSTOM TRIGGERS",
                    "Compile plain-English automations with GHOST (e.g. \"automate when I close Instagram, social kill switch\").",
                    HomeData.CYAN, "ADD VIA GHOST", new Runnable() { public void run() {
                        startActivity(AskAct.open(RoutinesAct.this, "text", ""));
                    } }));
        } else {
            for (int i = 0; i < rules.size(); i++) {
                final int idx = i + 1;
                String[] r = rules.get(i);
                addRow("WHEN " + Trigger.say(r[0]).toUpperCase(Locale.ROOT),
                        "RUN " + Trigger.title(this, r[1]) + "  (tap to remove)", Metro.TEXT,
                        new Runnable() { public void run() { Trigger.remove(RoutinesAct.this, idx); rebuild(); } });
            }
        }
    }

    private void addHead(String top, String title) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView t1 = tv(top, 11, Metro.ACCENT);
        row.addView(t1, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView set = tv("SET", 11, Metro.DIM);
        set.setPadding(Math.round(12 * dp), 0, 0, 0);
        set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { SetWallpaper.openGroup(RoutinesAct.this, "System"); } });
        row.addView(set);
        body.addView(row);
        TextView t2 = tv(title, 20, Metro.TEXT);
        t2.setPadding(0, Math.round(4 * dp), 0, Math.round(14 * dp));
        body.addView(t2);
    }

    private void addSection(String name) {
        TextView t = tv(name, 11, Metro.ACCENT);
        t.setPadding(0, Math.round(18 * dp), 0, Math.round(6 * dp));
        body.addView(t);
        View line = new View(this);
        line.setBackgroundColor(0x33FFFFFF);
        body.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp))));
    }

    private void addToggle(String title, String sub, boolean on, final Runnable click) {
        addRow(title + "  [" + (on ? "ON" : "OFF") + "]", sub, on ? Metro.ACCENT : Metro.DIM, click);
    }

    private void addRow(String title, String sub, int titleCol, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Math.round(10 * dp), 0, Math.round(10 * dp));
        row.addView(tv(title, 13, titleCol));
        if (sub != null && !sub.isEmpty()) row.addView(tv(sub, 11, Metro.DIM));
        if (click != null) row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { click.run(); } });
        body.addView(row);
    }

    private void addDim(String msg) {
        TextView t = tv(msg, 12, Metro.DIM);
        t.setPadding(0, Math.round(8 * dp), 0, Math.round(6 * dp));
        body.addView(t);
    }

    private TextView tv(String s, float spSz, int col) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(mono);
        t.setTextSize(spSz);
        t.setTextColor(col);
        return t;
    }
}
