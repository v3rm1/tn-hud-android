package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * S24 Ultra Battery & Thermal Telemetry Deck: live percentage, voltage, current (mA), wattage (W),
 * battery temperature (°C) with >40°C thermal alert, charging ETA, and Shizuku 80% Charge Guard
 * (Samsung protect_battery global setting toggle).
 */
public class BatteryAct extends Activity implements App.FullBleed {
    private float dp;
    private Typeface mono;
    private TextView pctTv, powerTv, tempTv, stateTv, guardTv;
    private SubAppChrome.SegBar batBar;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() { public void run() { refresh(); h.postDelayed(this, 2000L); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 16, 14, 16, 12);

        root.addView(SubAppChrome.header(this, "BATTERY & THERMAL", HomeData.GREEN,
                chip("POWER", HomeData.CYAN, new Runnable() { public void run() { PowerSheet.show(BatteryAct.this); } })));

        TextView sub = tv("LIVE HARDWARE TELEMETRY  \u00b7  2 S REFRESH", 9f, Metro.DIM);
        sub.setLetterSpacing(0.14f);
        sub.setPadding(0, Math.round(2 * dp), 0, Math.round(10 * dp));
        root.addView(sub);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout heroBox = new LinearLayout(this);
        heroBox.setOrientation(LinearLayout.VERTICAL);
        pctTv = tv("--%", 34, Metro.TEXT);
        pctTv.setFontFeatureSettings("tnum");
        pctTv.setLetterSpacing(-0.02f);
        heroBox.addView(pctTv);
        batBar = new SubAppChrome.SegBar(this, 20, HomeData.GREEN);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = Math.round(8 * dp);
        heroBox.addView(batBar, blp);
        View heroCard = card("CHARGE LEVEL", HomeData.GREEN, heroBox);
        heroCard.setBackground(SubAppChrome.brackets(HomeData.GREEN, 9 * dp, Math.max(1.2f, 1.3f * dp)));
        body.addView(heroCard);

        powerTv = tv("-- W  \u00b7  -- mA  \u00b7  -- V", 13, HomeData.CYAN);
        powerTv.setFontFeatureSettings("tnum");
        View pCard = card("POWER DRAW / INPUT", HomeData.CYAN, powerTv);
        pCard.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            try {
                String val = pctTv.getText() + " · " + powerTv.getText();
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Power", val));
                ClipVault.add(BatteryAct.this, val, false);
                MetroFx.haptic(v, MetroFx.TICK);
                Metro.toast(BatteryAct.this, "Copied power telemetry");
            } catch (Throwable ignored) { }
            return true;
        } });
        body.addView(pCard);

        tempTv = tv("-- \u00b0C", 18, HomeData.ORANGE);
        tempTv.setFontFeatureSettings("tnum");
        View tCard = card("THERMAL", HomeData.ORANGE, tempTv);
        tCard.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            try {
                String val = pctTv.getText() + " · " + tempTv.getText() + " · " + powerTv.getText();
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("Battery", val));
                ClipVault.add(BatteryAct.this, val, false);
                MetroFx.haptic(v, MetroFx.TICK);
                Metro.toast(BatteryAct.this, "Copied telemetry");
            } catch (Throwable ignored) { }
            return true;
        } });
        body.addView(tCard);

        stateTv = tv("--", 11.5f, Metro.SUB);
        stateTv.setFontFeatureSettings("tnum");
        body.addView(card("STATUS & HEALTH", HomeData.BLUE, stateTv));

        // 80% Charge Guard card
        LinearLayout gBox = new LinearLayout(this);
        gBox.setOrientation(LinearLayout.VERTICAL);
        guardTv = tv("Checking protect_battery\u2026", 11.5f, Metro.TEXT);
        gBox.addView(guardTv);
        LinearLayout gRow = new LinearLayout(this);
        gRow.setOrientation(LinearLayout.HORIZONTAL);
        gRow.setPadding(0, Math.round(10 * dp), 0, 0);
        gRow.addView(chip("ENABLE 80% CAP", HomeData.GREEN, new Runnable() { public void run() { setProtect(1); } }));
        gRow.addView(chip("DISABLE (100%)", HomeData.ORANGE, new Runnable() { public void run() { setProtect(0); } }));
        gBox.addView(gRow);
        body.addView(card("SAMSUNG 80% CHARGE GUARD (SHIZUKU)", HomeData.VIOLET, gBox));

        // Smart Overnight & Thermal Guardian card
        LinearLayout sgBox = new LinearLayout(this);
        sgBox.setOrientation(LinearLayout.VERTICAL);
        final TextView sgTv = tv("", 10.5f, Metro.SUB);
        sgBox.addView(sgTv);
        LinearLayout sgRow = new LinearLayout(this);
        sgRow.setOrientation(LinearLayout.HORIZONTAL);
        sgRow.setPadding(0, Math.round(10 * dp), 0, 0);
        final Runnable updSg = new Runnable() { public void run() {
            boolean ov = Prefs.of(BatteryAct.this).getBoolean("batOvernight", false);
            boolean ac = Prefs.of(BatteryAct.this).getBoolean("batAutoCool", false);
            sgTv.setText("Overnight 80\u2192100% (45m pre-alarm): " + (ov ? "ON" : "OFF") + "\nAuto-cool 60 Hz at 41\u00b0C: " + (ac ? "ON" : "OFF"));
        } };
        updSg.run();
        sgRow.addView(chip("OVERNIGHT TOP-UP", HomeData.CYAN, new Runnable() { public void run() {
            boolean n = !Prefs.of(BatteryAct.this).getBoolean("batOvernight", false);
            Prefs.of(BatteryAct.this).edit().putBoolean("batOvernight", n).apply();
            updSg.run();
            Metro.toast(BatteryAct.this, n ? "Overnight 80\u2192100% top-up ON" : "Overnight top-up OFF");
        } }));
        sgRow.addView(chip("AUTO-COOL 41\u00b0C", HomeData.ORANGE, new Runnable() { public void run() {
            boolean n = !Prefs.of(BatteryAct.this).getBoolean("batAutoCool", false);
            Prefs.of(BatteryAct.this).edit().putBoolean("batAutoCool", n).apply();
            updSg.run();
            Metro.toast(BatteryAct.this, n ? "Auto-cool 60 Hz at 41\u00b0C ON" : "Auto-cool OFF");
        } }));
        sgBox.addView(sgRow);
        body.addView(card("SMART GUARDIAN (SHIZUKU)", HomeData.CYAN, sgBox));

        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        Motion.stagger(body);
        refresh();
    }

    @Override protected void onResume() { super.onResume(); h.removeCallbacks(tick); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    private void setProtect(final int val) {
        if (!Priv.ready()) { Metro.toast(this, "Shizuku not connected"); return; }
        new Thread(new Runnable() { public void run() {
            Priv.run("settings put global protect_battery " + val);
            runOnUiThread(new Runnable() { public void run() {
                Metro.toast(BatteryAct.this, val == 1 ? "80% Charge Guard ON" : "Charge Guard OFF (100%)");
                refresh();
            } });
        } }, "bat-protect").start();
    }

    private void refresh() {
        Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bi == null) return;
        int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scl = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int pct = scl > 0 ? Math.round(lvl * 100f / scl) : -1;
        int mv = bi.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        float volts = mv / 1000f;
        float tempC = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int plugged = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        int health = bi.getIntExtra(BatteryManager.EXTRA_HEALTH, -1);
        boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;

        float ma = 0f;
        try {
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            if (bm != null) ma = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000f;
        } catch (Throwable ignored) { }
        float watts = Math.abs(volts * ma / 1000f);

        int pCol = charging ? HomeData.CYAN : pct <= 15 ? HomeData.RED : HomeData.GREEN;
        pctTv.setText((pct < 0 ? "--" : pct) + "%" + (charging ? "  \u26a1 CHARGING" : ""));
        pctTv.setTextColor(pCol);
        if (batBar != null && pct >= 0) batBar.set(pct / 100f, pCol);

        powerTv.setText(String.format(Locale.US, "%.2f W  \u00b7  %+.0f mA  \u00b7  %.2f V", watts, ma, volts));

        boolean hot = tempC >= 40.0f;
        tempTv.setText(String.format(Locale.US, "%.1f \u00b0C%s", tempC, hot ? "  \u00b7  THERMAL WARNING" : tempC >= 36f ? "  \u00b7  WARM" : "  \u00b7  COOL"));
        tempTv.setTextColor(hot ? HomeData.RED : tempC >= 36f ? HomeData.ORANGE : HomeData.GREEN);

        String plugStr = plugged == BatteryManager.BATTERY_PLUGGED_AC ? "AC Fast"
                : plugged == BatteryManager.BATTERY_PLUGGED_USB ? "USB"
                : plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS ? "Wireless" : "On battery";
        String hlStr = health == BatteryManager.BATTERY_HEALTH_GOOD ? "Good"
                : health == BatteryManager.BATTERY_HEALTH_OVERHEAT ? "Overheat"
                : health == BatteryManager.BATTERY_HEALTH_COLD ? "Cold" : "OK";
        long fullMs = HudBus.data != null ? HudBus.data.fullInMs : 0L;
        String eta = charging ? LockHome.chargeEta(pct, true, watts, fullMs, System.currentTimeMillis()) : "";
        stateTv.setText("Source: " + plugStr + "  \u00b7  Health: " + hlStr + (eta.isEmpty() ? "" : "\n" + eta));

        int pb = -1;
        try { pb = Settings.Global.getInt(getContentResolver(), "protect_battery", -1); } catch (Throwable ignored) { }
        guardTv.setText(pb == 1 ? "ACTIVE (capped at 80% / Maximum protection)" : pb == 0 ? "OFF (charges to 100%)" : "State: " + pb + " (tap below via Shizuku)");
        guardTv.setTextColor(pb == 1 ? HomeData.GREEN : Metro.SUB);
    }

    private View card(String title, int col, View content) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(new Glass.Cut(0xFF000000, HomeTimeline.withA(col, 0x99), Math.round(7 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        box.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(10 * dp);
        box.setLayoutParams(lp);
        TextView h = tv(title, 9f, col);
        h.setLetterSpacing(0.14f);
        h.setPadding(0, 0, 0, Math.round(6 * dp));
        box.addView(h);
        box.addView(content);
        SubAppChrome.foldCard(this, h, title, content);
        return box;
    }

    private TextView chip(String label, int col, final Runnable tap) {
        TextView t = tv(label, 9.5f, col);
        t.setPadding(Math.round(9 * dp), Math.round(6 * dp), Math.round(9 * dp), Math.round(6 * dp));
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(8 * dp);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    private TextView tv(String s, float sp, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(mono);
        return t;
    }
}
