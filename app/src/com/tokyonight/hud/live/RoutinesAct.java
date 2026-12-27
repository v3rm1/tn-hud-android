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
        sub0.setText(Calm.say("AUTOMATION & PRIVACY MATRIX"));
        sub0.setTextSize(10f); sub0.setTextColor(Metro.DIM); sub0.setTypeface(mono);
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

        samsung();
        addSection("AUTOMATIC MODES");
        addToggle("Flip-to-quiet ledger", "Log missed alerts while face-down", sp.getBoolean("flLedger", true),
                new Runnable() { public void run() { sp.edit().putBoolean("flLedger", !sp.getBoolean("flLedger", true)).apply(); rebuild(); } });
        addToggle("Venue quiet", "Silence automatically at cinemas, theatres, libraries", sp.getBoolean("vqOn", true),
                new Runnable() { public void run() { sp.edit().putBoolean("vqOn", !sp.getBoolean("vqOn", true)).apply(); rebuild(); } });
        addToggle("Auto-flight mode", "Detect take-off & landing from barometer + speed", sp.getBoolean("afOn", true),
                new Runnable() { public void run() { sp.edit().putBoolean("afOn", !sp.getBoolean("afOn", true)).apply(); rebuild(); } });
        addToggle("Smart wake alarm", "Wake earlier on heavy rain, snow or early events", sp.getBoolean("saOn", true),
                new Runnable() { public void run() { sp.edit().putBoolean("saOn", !sp.getBoolean("saOn", true)).apply(); rebuild(); } });
        addToggle("Morning GHOST brief", "Notify 07:00-09:30 with 1-tap daily brief + inbox triage", sp.getBoolean("ghostAutoMorn", false),
                new Runnable() { public void run() { sp.edit().putBoolean("ghostAutoMorn", !sp.getBoolean("ghostAutoMorn", false)).apply(); rebuild(); } });
        addToggle("Nightly GHOST distill (22:00)", "Notify at 22:00 to distil today's Chronicle to Journal.md", sp.getBoolean("ghostAutoNight", false),
                new Runnable() { public void run() { sp.edit().putBoolean("ghostAutoNight", !sp.getBoolean("ghostAutoNight", false)).apply(); rebuild(); } });
        addToggle("Desk lift-to-glance", "3s ultra-dim time + VIP peek when lifting phone flat off a desk", sp.getBoolean("deskGlance", false),
                new Runnable() { public void run() { sp.edit().putBoolean("deskGlance", !sp.getBoolean("deskGlance", false)).apply(); rebuild(); } });
        addToggle("Auto-mute social apps", "Mute media volume on Instagram, Reddit, Threads, TikTok, X; restore on exit", AppRules.socialAutoMuteOn(this),
                new Runnable() { public void run() { Metro.toast(RoutinesAct.this, AppRules.toggleSocialAutoMute(RoutinesAct.this)); rebuild(); } });
        addToggle("Auto-rotate media & maps", "Allow landscape in YouTube, Gallery, Photos, Maps & video; restore on exit", AppRules.mediaAutoRotateOn(this),
                new Runnable() { public void run() { Metro.toast(RoutinesAct.this, AppRules.toggleMediaAutoRotate(RoutinesAct.this)); rebuild(); } });
        addRow("Battery Protect 80%/100% (Shizuku)", BatteryGuard.summary(this) + " (tap to switch)",
                BatteryGuard.isProtect80(this) ? HomeData.CYAN : HomeData.ORANGE,
                new Runnable() { public void run() {
                    Bg.thread(new Runnable() { public void run() {
                        final String msg = BatteryGuard.toggleProtect80(RoutinesAct.this);
                        runOnUiThread(new Runnable() { public void run() { Metro.toast(RoutinesAct.this, msg); rebuild(); } });
                    } }).start();
                } });
        addToggle("Charging thermal guard (>39\u00b0C)", "Alert if battery reaches 39\u00b0C while charging", sp.getBoolean(BatteryGuard.PREF_THERMAL, true),
                new Runnable() { public void run() { sp.edit().putBoolean(BatteryGuard.PREF_THERMAL, !sp.getBoolean(BatteryGuard.PREF_THERMAL, true)).apply(); rebuild(); } });
        addToggle("Galaxy Watch 6 BT bridge", "Serve telemetry, GHOST voice, Obsidian notes & Kill Switch to TN-HUD Deck", sp.getBoolean(WatchServer.PREF_ON, true),
                new Runnable() { public void run() {
                    boolean next = !sp.getBoolean(WatchServer.PREF_ON, true);
                    sp.edit().putBoolean(WatchServer.PREF_ON, next).apply();
                    if (next) WatchServer.start(RoutinesAct.this); else WatchServer.stop();
                    rebuild();
                } });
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
                    Bg.thread(new Runnable() { public void run() {
                        final String res = Care.trimCaches();
                        runOnUiThread(new Runnable() { public void run() { Metro.toast(RoutinesAct.this, res); } });
                    } }).start();
                } });
        addRow("Samsung Debloat (Shizuku)", "Disable Samsung bloatware, Bixby, AR, ads & telemetry (keeps Clock, Notes, Weather)", HomeData.ORANGE,
                new Runnable() { public void run() {
                    if (!Priv.ready()) { Metro.toast(RoutinesAct.this, "Needs Shizuku running"); return; }
                    new Glass(RoutinesAct.this, true, null).list("Samsung Debloat", "USER 0 · REVERSIBLE",
                            new String[]{"Disable all bloatware (" + Debloat.list(RoutinesAct.this).size() + " pkgs)", "Check current status", "Restore all disabled packages"}, -1,
                            new Glass.Pick() { public void on(int w) {
                                Bg.thread(new Runnable() { public void run() {
                                    final String msg;
                                    if (w == 0) {
                                        int n = Debloat.reapply(RoutinesAct.this);
                                        msg = n < 0 ? "Debloat failed (Shizuku offline)" : (n == 0 ? "All listed bloatware already disabled" : "Disabled " + n + " bloatware packages");
                                    } else if (w == 1) {
                                        java.util.List<java.util.List<String>> st = Debloat.state(RoutinesAct.this);
                                        msg = st == null ? "Shizuku offline" : (st.get(0).size() + " off · " + st.get(1).size() + " on · " + st.get(2).size() + " not installed");
                                    } else {
                                        Debloat.restore(RoutinesAct.this);
                                        msg = "Restored all packages on the debloat list";
                                    }
                                    runOnUiThread(new Runnable() { public void run() { Metro.toast(RoutinesAct.this, msg); } });
                                } }).start();
                            } }).show();
                } });

        addSection("PRIVACY SENSOR MATRIX");
        LinearLayout pTop = new LinearLayout(this);
        pTop.setOrientation(LinearLayout.HORIZONTAL);
        pTop.setPadding(0, Math.round(8 * dp), 0, Math.round(8 * dp));
        final boolean killOn = PrivacyShield.socialKilled(this);
        final boolean adOn = PrivacyShield.adShieldOn(this);
        pTop.addView(matrixChip(killOn ? "KILL SWITCH: ON" : "KILL SWITCH: OFF", killOn ? HomeData.RED : Metro.DIM, new Runnable() {
            public void run() {
                Bg.thread(new Runnable() { public void run() {
                    final String msg = killOn ? PrivacyShield.restoreSocial(RoutinesAct.this) : PrivacyShield.killSocial(RoutinesAct.this);
                    runOnUiThread(new Runnable() { public void run() { Metro.toast(RoutinesAct.this, msg); rebuild(); } });
                } }).start();
            }
        }));
        pTop.addView(matrixChip(adOn ? "AD SHIELD: ON" : "AD SHIELD: OFF", adOn ? HomeData.GREEN : Metro.DIM, new Runnable() {
            public void run() {
                Bg.thread(new Runnable() { public void run() {
                    final String msg = PrivacyShield.adShield(RoutinesAct.this, !adOn, null);
                    runOnUiThread(new Runnable() { public void run() { Metro.toast(RoutinesAct.this, msg); rebuild(); } });
                } }).start();
            }
        }));
        body.addView(pTop);
        ArrayList<String[]> mApps = PrivacyShield.matrixApps(this);
        if (mApps.isEmpty()) {
            addDim("No tracked social apps installed. Tap + ADD APP below to add any app.");
        } else {
            for (final String[] ap : mApps) {
                int mask = PrivacyShield.sensorMask(this, ap[0]);
                LinearLayout mRow = new LinearLayout(this);
                mRow.setOrientation(LinearLayout.HORIZONTAL);
                mRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
                mRow.setPadding(0, Math.round(7 * dp), 0, Math.round(7 * dp));
                TextView nm = tv(ap[1], 13, Metro.TEXT);
                nm.setSingleLine(true);
                mRow.addView(nm, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                boolean cam = (mask & PrivacyShield.BIT_CAM) != 0;
                boolean mic = (mask & PrivacyShield.BIT_MIC) != 0;
                boolean loc = (mask & PrivacyShield.BIT_LOC) != 0;
                mRow.addView(matrixChip("CAM", cam ? HomeData.RED : Metro.DIM, new Runnable() {
                    public void run() { Metro.toast(RoutinesAct.this, PrivacyShield.toggleSensor(RoutinesAct.this, ap[0], ap[1], PrivacyShield.BIT_CAM)); rebuild(); }
                }));
                mRow.addView(matrixChip("MIC", mic ? HomeData.RED : Metro.DIM, new Runnable() {
                    public void run() { Metro.toast(RoutinesAct.this, PrivacyShield.toggleSensor(RoutinesAct.this, ap[0], ap[1], PrivacyShield.BIT_MIC)); rebuild(); }
                }));
                mRow.addView(matrixChip("LOC", loc ? HomeData.RED : Metro.DIM, new Runnable() {
                    public void run() { Metro.toast(RoutinesAct.this, PrivacyShield.toggleSensor(RoutinesAct.this, ap[0], ap[1], PrivacyShield.BIT_LOC)); rebuild(); }
                }));
                mRow.addView(matrixChip("15M", HomeData.CYAN, new Runnable() {
                    public void run() { Metro.toast(RoutinesAct.this, PrivacyShield.tempGrantAllSensors(RoutinesAct.this, ap[0], ap[1], 15)); }
                }));
                body.addView(mRow);
            }
        }
        addRow("+ ADD APP TO MATRIX", "Pick any installed app to enforce CAM / MIC / LOC sensor blocks", HomeData.CYAN, new Runnable() {
            public void run() { pickMatrixApp(); }
        });

        addSection("FIREWALL & STANDBY (SHIZUKU)");
        String fwRaw = sp.getString("fwApps", "");
        boolean hasFw = false;
        for (String ln : fwRaw.split("\n")) {
            int sep = ln.indexOf('|');
            if (sep <= 0) continue;
            final String fpkg = ln.substring(0, sep).trim(), flbl = ln.substring(sep + 1).trim();
            if (fpkg.isEmpty() || !PrivacyShield.SAFE_PKG.matcher(fpkg).matches()) continue;
            hasFw = true;
            final boolean netCut = sp.getBoolean("fwNet_" + fpkg, false);
            final boolean bgRes = sp.getBoolean("fwBg_" + fpkg, false);
            LinearLayout fRow = new LinearLayout(this);
            fRow.setOrientation(LinearLayout.HORIZONTAL);
            fRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
            fRow.setPadding(0, Math.round(7 * dp), 0, Math.round(7 * dp));
            TextView fnm = tv(flbl, 13, Metro.TEXT);
            fnm.setSingleLine(true);
            fRow.addView(fnm, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            fRow.addView(matrixChip(netCut ? "NET CUT" : "NET OK", netCut ? HomeData.RED : Metro.DIM, new Runnable() {
                public void run() {
                    if (!Priv.ready()) { Metro.toast(RoutinesAct.this, "Needs Shizuku"); return; }
                    boolean next = !netCut;
                    sp.edit().putBoolean("fwNet_" + fpkg, next).apply();
                    Priv.runAsync("cmd connectivity set-package-networking-enabled " + fpkg + (next ? " false" : " true"), null);
                    Metro.toast(RoutinesAct.this, flbl + (next ? ": network blocked" : ": network restored"));
                    rebuild();
                }
            }));
            fRow.addView(matrixChip(bgRes ? "BG RESTR" : "BG ACT", bgRes ? HomeData.ORANGE : Metro.DIM, new Runnable() {
                public void run() {
                    if (!Priv.ready()) { Metro.toast(RoutinesAct.this, "Needs Shizuku"); return; }
                    boolean next = !bgRes;
                    sp.edit().putBoolean("fwBg_" + fpkg, next).apply();
                    Priv.runAsync("am set-standby-bucket " + fpkg + (next ? " restricted" : " active"), null);
                    Metro.toast(RoutinesAct.this, flbl + (next ? ": standby restricted" : ": standby active"));
                    rebuild();
                }
            }));
            body.addView(fRow);
        }
        if (!hasFw) addDim("No firewalled apps yet. Tap + ADD APP below to cut network or restrict standby.");
        addRow("+ ADD APP TO FIREWALL", "Pick any installed app for 1-tap NET CUT & BG RESTRICT", HomeData.ORANGE, new Runnable() {
            public void run() { pickAppFor("fw"); }
        });

        addSection("COLD STORAGE (SHIZUKU FREEZER)");
        ArrayList<String[]> frozen = ColdStorage.list(this);
        if (frozen.isEmpty()) {
            addDim("Quarantine rarely used battery-hog apps here. Tapping thaws & launches, then auto-refreezes in 10m.");
        } else {
            for (final String[] fr : frozen) {
                LinearLayout cRow = new LinearLayout(this);
                cRow.setOrientation(LinearLayout.HORIZONTAL);
                cRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
                cRow.setPadding(0, Math.round(7 * dp), 0, Math.round(7 * dp));
                TextView cnm = tv(fr[1], 13, HomeData.CYAN);
                cnm.setSingleLine(true);
                cRow.addView(cnm, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                cRow.addView(matrixChip("THAW & OPEN", HomeData.GREEN, new Runnable() {
                    public void run() { ColdStorage.launchThawed(RoutinesAct.this, fr[0], fr[1]); }
                }));
                cRow.addView(matrixChip("REMOVE", HomeData.RED, new Runnable() {
                    public void run() { Metro.toast(RoutinesAct.this, ColdStorage.removeAndThaw(RoutinesAct.this, fr[0], fr[1])); rebuild(); }
                }));
                body.addView(cRow);
            }
        }
        addRow("+ FREEZE APP IN COLD STORAGE", "Disable a battery-hog app until you explicitly thaw & open it", HomeData.CYAN, new Runnable() {
            public void run() { pickAppFor("cold"); }
        });

        addSection("SCHEDULED WINDOWS");
        final ArrayList<ScheduleRule.Rule> sch = ScheduleRule.all(this);
        for (int i = 0; i < sch.size(); i++) {
            final int idx = i;
            ScheduleRule.Rule r = sch.get(i);
            String days = "12345".equals(r.days) ? "Mon-Fri" : "1234567".equals(r.days) ? "Daily" : r.days;
            addRow(r.name + ", " + (r.on ? "on" : "off"),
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
            addDim("No per-app rules. Hold an app's name, \"settings of this app\", App rules.");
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

    /** what Samsung's routines may set off, chosen here; when and where is set there */
    private void samsung() {
        addSection("For Samsung's routines");
        final ArrayList<String[]> L = Offer.all(this);
        addDim(L.isEmpty() ? "Offer an action here, then choose it in a Samsung routine: Then, Apps, Open an app or do an app action, TN-HUD Live."
                : "In a Samsung routine: Then, Apps, Open an app or do an app action, TN-HUD Live.");
        addDim("Or tell Ask: make a routine: on weekdays at 22:30 if I'm at home, wind down");
        for (final String[] f : L) addRow(f[1], "tap to try it or take it away", Metro.ACCENT, new Runnable() { public void run() {
            new Glass(RoutinesAct.this, true, null).list(f[1], new String[]{"try it now", "take it away"}, -1, new Glass.Pick() { public void on(int w) {
                if (w == 0) startActivity(Offer.intent(RoutinesAct.this, f[0])); else { Offer.drop(RoutinesAct.this, f[0]); rebuild(); }
            } }).show();
        } });
        addRow("Offer an action", "one of TN-HUD's, a macro, a plug-in, or in your own words", Metro.TEXT, new Runnable() { public void run() { offer(); } });
        final android.content.Intent s = Offer.samsung(this);
        if (Offer.off(this)) addRow("Samsung's routines are switched off", "TN-HUD's debloat list did that; tap to switch them on (Shizuku)", HomeData.ORANGE, new Runnable() { public void run() {
            Offer.on(RoutinesAct.this, new Runnable() { public void run() { Metro.toast(RoutinesAct.this, "Samsung's routines are on"); rebuild(); } });
        } });
        else if (s != null) addRow("Open Samsung's routines", "times, places and conditions are set there", Metro.TEXT, new Runnable() { public void run() { startActivity(s); } });
    }

    private void offer() {
        final ArrayList<String> names = new ArrayList<String>();
        names.add("in your own words\u2026");
        for (PlugIn.Plug p : PlugIn.all(this)) names.add("plug-in " + p.words);
        for (String m : Macro.names(this)) names.add("macro " + m);
        for (Actions.A a : Actions.ALL) if (a.kind == Actions.DO) names.add(a.title);
        new Glass(this, true, null).list("Offer an action", names.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { if (w == 0) words(); else offered(names.get(w)); } }).show();
    }

    private void words() {
        final Glass g = new Glass(this, true, null); final android.widget.EditText e = g.field("");
        e.setHint("tell my pc good night");
        g.sheet("What should it do?", g.padded(e), new String[]{"Cancel", "Offer"}, new Glass.Pick() { public void on(int w) { if (w == 1 && e.getText().toString().trim().length() > 1) offered(e.getText().toString().trim()); } }).show();
    }
    private void offered(String words) { Metro.toast(this, Offer.offer(this, words)); rebuild(); }

    private void addSection(String name) { SubAppChrome.section(this, body, name); }

    private void addToggle(String title, String sub, boolean on, final Runnable click) {
        addRow(title + ", " + (on ? "on" : "off"), sub, on ? Metro.ACCENT : Metro.DIM, click);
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

    private TextView matrixChip(String label, int col, final Runnable onTap) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTypeface(mono);
        t.setTextSize(10f);
        int tinted = SubAppChrome.nightTint(this, col);
        t.setTextColor(tinted);
        t.setPadding(Math.round(8 * dp), Math.round(5 * dp), Math.round(8 * dp), Math.round(5 * dp));
        t.setBackground(Glass.tactileCut(col == Metro.DIM ? Metro.LINE : tinted, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); onTap.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Math.round(5 * dp);
        t.setLayoutParams(lp);
        return t;
    }

    private void pickMatrixApp() {
        PackageManager pm = getPackageManager();
        android.content.Intent main = new android.content.Intent(android.content.Intent.ACTION_MAIN, null);
        main.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> ri = pm.queryIntentActivities(main, 0);
        final ArrayList<String[]> choices = new ArrayList<String[]>();
        java.util.HashSet<String> existing = new java.util.HashSet<String>();
        for (String[] a : PrivacyShield.matrixApps(this)) existing.add(a[0]);
        for (android.content.pm.ResolveInfo r : ri) {
            String pkg = r.activityInfo.packageName;
            if (existing.contains(pkg) || !NetCut.safe(pkg)) continue;
            existing.add(pkg);
            CharSequence l = r.loadLabel(pm);
            choices.add(new String[]{pkg, l == null ? pkg : l.toString()});
        }
        java.util.Collections.sort(choices, new java.util.Comparator<String[]>() {
            public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); }
        });
        if (choices.isEmpty()) { Metro.toast(this, "No additional apps available"); return; }
        String[] labels = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) labels[i] = choices.get(i)[1];
        new Glass(this, true, null).list("Add to Privacy Matrix", "SENSORS", labels, -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0 || w >= choices.size()) return;
                String[] pick = choices.get(w);
                if (PrivacyShield.addMatrixApp(RoutinesAct.this, pick[0], pick[1])) {
                    if (Priv.ready()) Priv.runAsync(PrivacyShield.sensorMaskCmd(pick[0], PrivacyShield.BIT_CAM | PrivacyShield.BIT_MIC | PrivacyShield.BIT_LOC, true), null);
                    Metro.toast(RoutinesAct.this, "Added " + pick[1] + " (CAM/MIC/LOC blocked)");
                    rebuild();
                }
            }
        }).show();
    }

    private void pickAppFor(final String target) {
        PackageManager pm = getPackageManager();
        android.content.Intent main = new android.content.Intent(android.content.Intent.ACTION_MAIN, null);
        main.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> ri = pm.queryIntentActivities(main, 0);
        final ArrayList<String[]> choices = new ArrayList<String[]>();
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        for (android.content.pm.ResolveInfo r : ri) {
            String pkg = r.activityInfo.packageName;
            if (!seen.add(pkg) || !NetCut.safe(pkg) || !PrivacyShield.SAFE_PKG.matcher(pkg).matches()) continue;
            CharSequence l = r.loadLabel(pm);
            choices.add(new String[]{pkg, l == null ? pkg : l.toString()});
        }
        java.util.Collections.sort(choices, new java.util.Comparator<String[]>() {
            public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); }
        });
        if (choices.isEmpty()) { Metro.toast(this, "No eligible apps found"); return; }
        String[] labels = new String[choices.size()];
        for (int i = 0; i < choices.size(); i++) labels[i] = choices.get(i)[1];
        String title = "fw".equals(target) ? "Add to Firewall" : "Freeze in Cold Storage";
        new Glass(this, true, null).list(title, "SHIZUKU", labels, -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0 || w >= choices.size()) return;
                String[] pick = choices.get(w);
                if ("fw".equals(target)) {
                    String raw = Prefs.of(RoutinesAct.this).getString("fwApps", "");
                    if (raw.indexOf(pick[0] + "|") < 0) {
                        Prefs.of(RoutinesAct.this).edit().putString("fwApps", (raw.isEmpty() ? "" : raw + "\n") + pick[0] + "|" + pick[1].replace('|', ' ')).apply();
                    }
                    Metro.toast(RoutinesAct.this, "Added " + pick[1] + " to Firewall board");
                } else {
                    Metro.toast(RoutinesAct.this, ColdStorage.addAndFreeze(RoutinesAct.this, pick[0], pick[1]));
                }
                rebuild();
            }
        }).show();
    }

    private TextView tv(String s, float sp, int col) { return Cyber.text(this, s, sp, col, mono); }
}
