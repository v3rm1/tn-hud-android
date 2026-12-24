package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Unified Auto-Mode Engine: atomically switches Home view, Lock privacy, Focus/Quiet/Travel presets,
 * refresh rate (via Shizuku), and AOD nightstand face under a single named mode.
 */
final class ModeEngine {
    private ModeEngine() { }

    static final String[] IDS = {"DEEP WORK", "COMMUTE", "HOME EVENING", "PHOTO WALK", "TRAVEL", "NIGHTSTAND"};
    static final String[] SUBS = {
            "FOCUS · 50M · PRIVATE",
            "NOW · 120HZ · LIVE",
            "NOW · OPEN · CALM",
            "WORLD · 120HZ · XT50",
            "60HZ · DNS OFF · SAVER",
            "OPS · 60HZ · DND"
    };
    static final int[] COLS = {
            HomeData.VIOLET, HomeData.CYAN, HomeData.GREEN,
            HomeData.ORANGE, HomeData.BLUE, HomeData.RED
    };

    static String active(Context c) {
        if (c == null) return "";
        return Prefs.of(c).getString("activeMode", "");
    }

    static int colorOf(String id) {
        for (int i = 0; i < IDS.length; i++) if (IDS[i].equals(id)) return COLS[i];
        return Metro.ACCENT;
    }

    static String apply(final Context c, final String mode) {
        if (c == null) return "";
        SharedPreferences sp = Prefs.of(c);
        if (mode == null || mode.isEmpty() || mode.equals(active(c))) {
            return clear(c);
        }
        sp.edit().putString("activeMode", mode).apply();
        if ("DEEP WORK".equals(mode)) {
            sp.edit().putInt("homeSector", HomeViews.FOCUS).putBoolean("lkPrivate", true).apply();
            if (!FocusTimer.running(c)) FocusTimer.start(c, 50);
            setHzAsync(120);
        } else if ("COMMUTE".equals(mode)) {
            sp.edit().putInt("homeSector", HomeViews.NOW).putBoolean("lkPrivate", false).apply();
            if (TravelMode.active(c)) toggleTravelAsync(c);
            setHzAsync(120);
        } else if ("HOME EVENING".equals(mode)) {
            sp.edit().putInt("homeSector", HomeViews.NOW).putBoolean("lkPrivate", false).apply();
            if (TravelMode.active(c)) toggleTravelAsync(c);
        } else if ("PHOTO WALK".equals(mode)) {
            sp.edit().putInt("homeSector", HomeViews.WORLD).putBoolean("lkPrivate", false).apply();
            setHzAsync(120);
        } else if ("TRAVEL".equals(mode)) {
            sp.edit().putInt("homeSector", HomeViews.NOW).apply();
            if (!TravelMode.active(c)) toggleTravelAsync(c);
        } else if ("NIGHTSTAND".equals(mode)) {
            sp.edit().putInt("homeSector", HomeViews.OPS).putInt("drFace", 0).apply();
            setHzAsync(60);
            if (Priv.ready()) {
                Bg.thread(new Runnable() { public void run() { Priv.run("cmd notification set_dnd priority"); } }, "mode-dnd").start();
            }
        }
        return "Mode: " + mode;
    }

    static String clear(final Context c) {
        if (c == null) return "";
        SharedPreferences sp = Prefs.of(c);
        String was = sp.getString("activeMode", "");
        sp.edit().putString("activeMode", "").putBoolean("lkPrivate", false).apply();
        if ("TRAVEL".equals(was) && TravelMode.active(c)) toggleTravelAsync(c);
        if ("NIGHTSTAND".equals(was) && Priv.ready()) {
            Bg.thread(new Runnable() { public void run() {
                Priv.run("cmd notification set_dnd off && settings put system peak_refresh_rate 120.0 && settings put system min_refresh_rate 24.0");
            } }, "mode-clear").start();
        }
        return was.isEmpty() ? "Mode already off" : "Mode cleared (" + was + ")";
    }

    private static void setHzAsync(final int hz) {
        if (!Priv.ready()) return;
        Bg.thread(new Runnable() { public void run() {
            String max = hz <= 60 ? "60.0" : "120.0";
            String min = hz <= 60 ? "60.0" : "24.0";
            Priv.run("settings put system peak_refresh_rate " + max + " && settings put system min_refresh_rate " + min);
        } }, "mode-hz").start();
    }

    private static void toggleTravelAsync(final Context c) {
        Bg.thread(new Runnable() { public void run() { TravelMode.toggle(c); } }, "mode-travel").start();
    }

    static void showSheet(final Context c) {
        if (c == null) return;
        final Glass g = new Glass(c, true, null);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(g.px(14), g.px(6), g.px(14), g.px(8));

        final String cur = active(c);
        final boolean autoOn = Prefs.bool(Prefs.of(c), "modeAuto", false);
        TextView st = g.text((cur.isEmpty() ? "NO ACTIVE MODE" : "ACTIVE: " + cur) + "  \u00b7  AUTO: " + (autoOn ? "ON" : "OFF"),
                10, cur.isEmpty() ? Metro.SUB : colorOf(cur));
        st.setPadding(g.px(4), 0, g.px(4), g.px(10));
        body.addView(st);

        final android.app.Dialog[] ref = new android.app.Dialog[1];
        for (int i = 0; i < IDS.length; i += 2) {
            LinearLayout r = new LinearLayout(c);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = 0; j < 2 && i + j < IDS.length; j++) {
                final int idx = i + j;
                final String id = IDS[idx];
                boolean on = id.equals(cur);
                int col = COLS[idx];
                LinearLayout card = new LinearLayout(c);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setPadding(g.px(12), g.px(10), g.px(12), g.px(10));
                card.setBackground(Glass.tactileCut(on ? col : Metro.LINE, g.px(Glass.CUT), on ? Math.max(2, g.px(1.6f)) : Math.max(1, g.px(1f))));
                TextView t1 = g.text((on ? "\u25aa " : "") + id, 11, on ? col : Metro.TEXT);
                t1.setLetterSpacing(0.06f);
                TextView t2 = g.text(SUBS[idx], 9, Metro.SUB);
                t2.setPadding(0, g.px(2), 0, 0);
                card.addView(t1);
                card.addView(t2);
                card.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    v.performHapticFeedback(1);
                    if (ref[0] != null) try { ref[0].dismiss(); } catch (Throwable ignored) { }
                    Metro.toast(c, apply(c, id));
                } });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (j == 0) lp.rightMargin = g.px(8);
                r.addView(card, lp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = g.px(8);
            body.addView(r, rlp);
        }

        String autoBtn = autoOn ? "Auto: ON" : "Auto: OFF";
        String[] btns = cur.isEmpty() ? new String[]{autoBtn, "Close"} : new String[]{autoBtn, "Clear mode", "Close"};
        ref[0] = g.sheet("HUD Modes", "AUTO // MODE", body, btns, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) {
                    boolean next = !autoOn;
                    Prefs.of(c).edit().putBoolean("modeAuto", next).apply();
                    Metro.toast(c, next ? "Auto-mode triggers enabled" : "Auto-mode triggers paused");
                } else if (!cur.isEmpty() && w == 1) {
                    Metro.toast(c, clear(c));
                }
            }
        });
        ref[0].show();
    }

    /** the mode the readings ask for, or "" */
    static String want(boolean charging, int hm, boolean weekday, String place, boolean camBt, boolean earBt) {
        if (charging && (hm >= 22 * 60 + 30 || hm < 6 * 60)) return "NIGHTSTAND";
        if (camBt) return "PHOTO WALK";
        if (earBt && !"home".equalsIgnoreCase(place)) return "COMMUTE";
        if ("work".equalsIgnoreCase(place) && weekday && hm >= 8 * 60 && hm < 17 * 60) return "DEEP WORK";
        if ("home".equalsIgnoreCase(place) && hm >= 18 * 60 && hm < 22 * 60 + 30) return "HOME EVENING";
        return "";
    }

    private static String candW = ""; private static long candAt;
    static final long HOLD_MS = 90000L;

    /** a wanted mode (or none) is acted on after it has been asked for 90 seconds running: earbuds dropping out, a Wi-Fi blip or a place fix flipping do not change the mode */
    static synchronized String settle(String want, String cur, long t) {
        if (want.equals(cur)) { candW = want; candAt = t; return want; }
        if (!want.equals(candW)) { candW = want; candAt = t; }
        return t - candAt >= HOLD_MS ? want : cur;
    }

    /** battery-free automatic mode evaluation (BT earbuds/camera, night charging, work/home place) */
    static void autoEvaluate(Context c, boolean charging, String place) {
        if (c == null || !Prefs.bool(Prefs.of(c), "modeAuto", false)) return;
        SharedPreferences sp = Prefs.of(c);
        String cur = active(c);
        String autoSet = sp.getString("modeAutoSet", "");
        // do not override a manually chosen mode
        if (!cur.isEmpty() && !cur.equals(autoSet)) return;

        java.util.Calendar cal = java.util.Calendar.getInstance();
        int hm = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE);
        int dow = cal.get(java.util.Calendar.DAY_OF_WEEK);
        boolean weekday = dow >= java.util.Calendar.MONDAY && dow <= java.util.Calendar.FRIDAY;
        boolean camBt = false, earBt = false;
        try {
            for (Devices.D dv : Devices.connected()) {
                String nm = dv.name == null ? "" : dv.name.toUpperCase(java.util.Locale.ROOT);
                if (nm.contains("X-T50") || nm.contains("FUJI")) camBt = true;
                if (Devices.ears(dv)) earBt = true;
            }
        } catch (Throwable bad) { camBt = false; earBt = false; }
        String want = settle(want(charging, hm, weekday, place, camBt, earBt), cur, android.os.SystemClock.uptimeMillis());

        if (want.isEmpty()) {
            if (!autoSet.isEmpty() && autoSet.equals(cur)) {
                sp.edit().putString("modeAutoSet", "").apply();
                clear(c);
            }
        } else if (!want.equals(cur)) {
            sp.edit().putString("modeAutoSet", want).apply();
            apply(c, want);
        }
    }
}
