package com.tokyonight.hud.live;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pure-#000000 Tokyo Night Shizuku Power & System Control Sheet.
 * Replaces One UI's power menu with Lock, Screen-Off, 60/120 Hz toggle, Travel Mode,
 * Trim Caches, Force-Rebind Link, Restart SystemUI, and Reboot (with confirm guard).
 */
final class PowerSheet {
    private PowerSheet() { }

    static void show(final Context c) {
        if (c == null) return;
        final Glass g = new Glass(c, true, null);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(g.px(14), g.px(6), g.px(14), g.px(8));

        boolean shiz = Priv.ready();
        TextView st = g.text(shiz ? "SHIZUKU ONLINE  \u00b7  SYSTEM CONTROLS READY" : "SHIZUKU OFFLINE  \u00b7  LOCK & LINK ONLY", 10, shiz ? HomeData.GREEN : HomeData.ORANGE);
        st.setPadding(g.px(4), 0, g.px(4), g.px(10));
        body.addView(st);

        final android.app.Dialog[] ref = new android.app.Dialog[1];

        // Row 1: Quick power (LOCK + SCREEN OFF)
        LinearLayout r1 = row(c);
        r1.addView(tile(c, g, "LOCK", "LOCK NOW", Metro.ACCENT, new Runnable() { public void run() {
            dismiss(ref[0]);
            if (c instanceof AccessibilityService) {
                try { ((AccessibilityService) c).performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN); return; } catch (Throwable ignored) { }
            }
            runShiz(c, "input keyevent 26", "Locked");
        } }), wt(g, true));
        r1.addView(tile(c, g, "SLEEP", "SCREEN OFF", HomeData.BLUE, new Runnable() { public void run() {
            dismiss(ref[0]);
            runShiz(c, "input keyevent 223", "Screen off");
        } }), wt(g, false));
        body.addView(r1, rowLp(g));

        // Row 2: Display Hz + Travel Mode
        float curHz = 120f;
        try { curHz = Settings.System.getFloat(c.getContentResolver(), "peak_refresh_rate", 120f); } catch (Throwable ignored) { }
        final boolean is60 = curHz <= 65f;
        final boolean trv = TravelMode.active(c);
        LinearLayout r2 = row(c);
        r2.addView(tile(c, g, is60 ? "120 HZ" : "60 HZ", is60 ? "NOW 60 HZ" : "NOW 120 HZ", HomeData.CYAN, new Runnable() { public void run() {
            dismiss(ref[0]);
            final String hz = is60 ? "120.0" : "60.0";
            runShiz(c, "settings put system peak_refresh_rate " + hz + " && settings put system min_refresh_rate " + (is60 ? "24.0" : "60.0"), "Display " + (is60 ? "120 Hz" : "60 Hz"));
        } }), wt(g, true));
        r2.addView(tile(c, g, trv ? "TRAVEL OFF" : "TRAVEL ON", trv ? "RESTORE" : "60HZ\u00b7SAVER", trv ? HomeData.ORANGE : HomeData.VIOLET, new Runnable() { public void run() {
            dismiss(ref[0]);
            new Thread(new Runnable() { public void run() {
                final String msg = TravelMode.toggle(c);
                Metro.toast(c, msg);
            } }, "power-travel").start();
        } }), wt(g, false));
        body.addView(r2, rowLp(g));

        // Row 3: Maintenance (TRIM CACHES + REBIND LINK)
        LinearLayout r3 = row(c);
        r3.addView(tile(c, g, "TRIM CACHE", "PM TRIM", HomeData.GREEN, new Runnable() { public void run() {
            dismiss(ref[0]);
            Metro.toast(c, "Trimming app caches\u2026");
            new Thread(new Runnable() { public void run() {
                final String msg = Care.trimCaches();
                Metro.toast(c, msg);
            } }, "power-trim").start();
        } }), wt(g, true));
        r3.addView(tile(c, g, "REBIND LINK", "SYNC BRIDGE", Metro.ACCENT, new Runnable() { public void run() {
            dismiss(ref[0]);
            Link.rebind(c);
            Metro.toast(c, "Link rebind & sync requested");
        } }), wt(g, false));
        body.addView(r3, rowLp(g));

        // Row 3b: Privacy Kill Switch + Ad Shield
        final boolean socKill = PrivacyShield.socialKilled(c);
        final boolean adOn = PrivacyShield.adShieldOn(c);
        LinearLayout r3b = row(c);
        r3b.addView(tile(c, g, socKill ? "SOCIAL RESTORE" : "SOCIAL KILL", socKill ? "LOCKED DOWN" : "STRIP TRACKING", socKill ? HomeData.GREEN : HomeData.RED, new Runnable() { public void run() {
            dismiss(ref[0]);
            new Thread(new Runnable() { public void run() {
                Metro.toast(c, socKill ? PrivacyShield.restoreSocial(c) : PrivacyShield.killSocial(c));
            } }, "power-priv").start();
        } }), wt(g, true));
        r3b.addView(tile(c, g, adOn ? "AD SHIELD OFF" : "AD SHIELD ON", adOn ? "DNS + NO ADS" : "BLOCK ADS", adOn ? HomeData.CYAN : HomeData.VIOLET, new Runnable() { public void run() {
            dismiss(ref[0]);
            new Thread(new Runnable() { public void run() {
                Metro.toast(c, PrivacyShield.adShield(c, !adOn, null));
            } }, "power-ads").start();
        } }), wt(g, false));
        body.addView(r3b, rowLp(g));

        // Row 4: Destructive Shizuku actions (RESTART UI + REBOOT with confirm)
        LinearLayout r4 = row(c);
        r4.addView(tile(c, g, "RESTART UI", "SYSTEMUI", HomeData.ORANGE, new Runnable() { public void run() {
            dismiss(ref[0]);
            confirm(c, "Restart SystemUI", "Reload One UI SystemUI via Shizuku?", "RESTART", new Runnable() {
                public void run() { runShiz(c, "pkill -f com.android.systemui", "SystemUI restarting"); }
            });
        } }), wt(g, true));
        r4.addView(tile(c, g, "REBOOT", "POWER CYCLE", HomeData.RED, new Runnable() { public void run() {
            dismiss(ref[0]);
            confirm(c, "Reboot Device", "Reboot the phone now via Shizuku?", "REBOOT", new Runnable() {
                public void run() { runShiz(c, "svc power reboot", "Rebooting\u2026"); }
            });
        } }), wt(g, false));
        body.addView(r4, rowLp(g));

        ref[0] = g.sheet("Power & System", "OPS // POWER", body, new String[]{"Scratchpad", "Close"}, new Glass.Pick() {
            public void on(int w) { if (w == 0) ScratchSheet.show(c); }
        });
        ref[0].show();
    }

    private static void confirm(Context c, String title, String msg, String okLabel, final Runnable go) {
        new Glass(c, true, null).message(title, msg, new String[]{"Cancel", okLabel}, new Glass.Pick() {
            public void on(int w) { if (w == 1) go.run(); }
        }).show();
    }

    private static void runShiz(final Context c, final String cmd, final String okToast) {
        if (!Priv.ready()) { Metro.toast(c, "Shizuku not connected"); return; }
        new Thread(new Runnable() { public void run() {
            String out = Priv.run(cmd);
            Metro.toast(c, out == null ? "Shizuku command failed" : okToast);
        } }, "power-sh").start();
    }

    private static void dismiss(android.app.Dialog d) { if (d != null) try { d.dismiss(); } catch (Throwable ignored) { } }

    private static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private static LinearLayout.LayoutParams rowLp(Glass g) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = g.px(8);
        return lp;
    }

    private static LinearLayout.LayoutParams wt(Glass g, boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (left) lp.rightMargin = g.px(8);
        return lp;
    }

    private static View tile(Context c, Glass g, String title, String sub, int col, final Runnable tap) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(g.px(12), g.px(11), g.px(12), g.px(11));
        b.setBackground(Glass.tactileCut(col, g.px(Glass.CUT), Math.max(1, g.px(1.2f))));
        TextView t1 = g.text(title, 12, col);
        t1.setLetterSpacing(0.08f);
        TextView t2 = g.text(sub, 9, Metro.SUB);
        t2.setPadding(0, g.px(2), 0, 0);
        b.addView(t1);
        b.addView(t2);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return b;
    }
}
