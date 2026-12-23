package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The notification panel in the launcher's Metro look (pref lnLook = 1), built by Shade in place of its own view,
 * so the launcher and ShadeService show the same thing: big clock + uptime, a matrix of quick-action cells
 * (Wi-Fi, BT, DND, red mode), a flat brightness bar and notifications grouped by app.
 * Drawn in the one home's style: a smaller clock (no dial: the panel is for switches and notifications), section heads
 * with a hairline under them, cut-corner cells, and each app's notifications in a cut-corner frame edged in its colour.
 */
final class MetroShade {
    static final int FG = Metro.TEXT, DIM = Metro.DIM, SUB = Metro.SUB, LINE = Metro.LINE, RED = Metro.RED;

    /** one font everywhere TN-HUD draws text (start, panel, sys sheet, lock, sheets, settings, data): JetBrains Mono, in four weights */
    static Typeface light, regular, semi;
    static Typeface condM, condS;
    static Typeface monoTf;
    /** data: JetBrains Mono Regular (the same font; digits are all one width) */
    static Typeface mono(Context c) { if (monoTf == null) monoTf = font(c, "JetBrainsMono-Regular.ttf"); return monoTf; }                     // the same JetBrains Mono faces, by weight (Light, Medium, SemiBold)

    final Context c;
    final Shade.Host host;
    static volatile boolean sysWanted;                             // the next open shows SYS unfolded (a drag right on start, the memory row)
    TextView sysHead, sysLine; View sysBody;
    boolean overApp;                                              // this panel is over another app (the overlay), not the home's: SYS remembers its fold for each

    /** SYS open or folded; its one line says the phone's state either way */
    void sysUnfold(boolean on) {
        if (sysBody == null) return;
        sysBody.setVisibility(on ? View.VISIBLE : View.GONE);
        sysHead.setText(on ? "// SYS \u25be" : "// SYS \u25b8");
        if (on && sysBody instanceof SysSheet) { ((SysSheet) sysBody).openedAt = android.os.SystemClock.uptimeMillis(); sysBody.invalidate(); }
    }
    final SharedPreferences sp;
    final Typeface mono;
    final float dp;
    final LinearLayout view, notes;
    final QuickGrid quick;
    final TextView clock, date, bat1, bat2, barVal;
    TextView nCount;                                              // how many notifications, beside the section head
    final SubAppChrome.VertLedBar bar;
    final HashSet<String> expanded = new HashSet<String>();

    static Typeface font(Context c, String f) {
        try { return Typeface.createFromAsset(c.getAssets(), f); } catch (Exception e) { return Typeface.DEFAULT; }
    }

    static void fonts(Context c) {
        if (light != null) return;
        light = font(c, "JetBrainsMono-Light.ttf"); regular = font(c, "JetBrainsMono-Regular.ttf"); semi = font(c, "JetBrainsMono-SemiBold.ttf");
        condM = font(c, "JetBrainsMono-Medium.ttf"); condS = font(c, "JetBrainsMono-SemiBold.ttf");
    }

    MetroShade(Context ctx, Shade.Host h, Typeface tf, boolean overlay, int topPad) {
        c = ctx; host = h; mono = tf; overApp = overlay;
        sp = Prefs.of(c);
        Metro.loadAccent(sp);
        dp = c.getResources().getDisplayMetrics().density;
        fonts(c);

        view = new LinearLayout(c);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setBackgroundColor(0xFF000000);                       // pure #000000 AMOLED black
        if (!overlay) Metro.insetPadding(view, px(16), topPad, px(16), 0); else view.setPadding(px(16), topPad, px(16), 0);
        view.setClickable(true);

        // ---- clock, date and uptime (left), battery (right)
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        clock = ctv("", 26, FG, light);                            // a size down: the panel is for the switches and the notifications
        left.addView(clock);
        date = tv("", 11, DIM);
        date.setPadding(0, px(4), 0, 0);
        left.addView(date);
        top.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout right = new LinearLayout(c);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        bat1 = tv("", 11, FG); bat2 = tv("", 11, DIM);
        View.OnClickListener openBat = new View.OnClickListener() { public void onClick(View v) {
            MetroFx.haptic(v, MetroFx.TICK);
            host.closeShade();
            try { c.startActivity(new Intent(c, BatteryAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
        } };
        bat1.setOnClickListener(openBat);
        bat2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MetroFx.haptic(v, MetroFx.TICK);
            if (Priv.ready()) {
                Bg.thread(new Runnable() { public void run() {
                    final String msg = BatteryGuard.toggleProtect80(c);
                    bat2.post(new Runnable() { public void run() { Metro.toast(c, msg); status(); } });
                } }).start();
            } else {
                openBat.onClick(v);
            }
        } });
        right.addView(bat1); right.addView(bat2);
        top.addView(right);
        view.addView(top);
        String am0 = ModeEngine.active(c);
        int pCol = am0 != null && !am0.isEmpty() ? SubAppChrome.nightTint(c, ModeEngine.colorOf(am0)) : SubAppChrome.nightTint(c, Metro.ACCENT);
        TextView prompt = tv("tn@" + android.os.Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-') + ":~$ panel --live"
                + (am0 != null && !am0.isEmpty() ? "  [\u25cf " + am0 + "]" : ""), 11, pCol);   // the sys sheet's prompt
        prompt.setPadding(0, px(6), 0, px(2));
        view.addView(prompt);

        // ---- SYS: the readouts the sys sheet had, folded to one line until opened (411: one panel, from the left)
        final MetroStart ms0 = MetroStart.self;
        if (ms0 != null) {
            LinearLayout shd = new LinearLayout(c);
            shd.setGravity(Gravity.CENTER_VERTICAL);
            sysHead = bold("// SYS \u25b8", 11, HomeData.ORANGE);
            sysHead.setLetterSpacing(0.14f);
            section(shd);
            shd.addView(sysHead, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            sysLine = tv("", 11, DIM);
            sysLine.setPadding(px(8), px(10), 0, px(10));
            shd.addView(sysLine);
            shd.setMinimumHeight(px(44));
            shd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); boolean on = sysBody.getVisibility() != View.VISIBLE; sysUnfold(on); sp.edit().putBoolean(overApp ? "sysFoldApp" : "sysFoldHome", on).apply(); } });
            view.addView(shd, lp(8));
            SysSheet ss = new SysSheet(ms0);
            ss.onAct = new Runnable() { public void run() { host.closeShade(); } };
            sysBody = ss;
            ss.setVisibility(View.GONE);
            view.addView(ss, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // ---- Asymmetric 76 / 24 Netrunner Signal Feed (left) + Scrollable Thumb Switchbank & Vertical LED Brightness (right)
        LinearLayout split = new LinearLayout(c);
        split.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams splitLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        splitLp.topMargin = px(8);

        // Left 76%: SIGNAL header + scrollable notification feed
        LinearLayout leftCol = new LinearLayout(c);
        leftCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nh = new LinearLayout(c);
        nh.setGravity(Gravity.CENTER_VERTICAL);
        TextView nl = bold("// SIGNAL", 11, HomeData.ORANGE);
        nl.setLetterSpacing(0.14f);
        nh.addView(nl);
        nCount = tv("", 11, DIM);
        nCount.setFontFeatureSettings("tnum");
        nCount.setPadding(px(6), 0, 0, 0);
        nh.addView(nCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        section(nh);
        TextView clear = bold("CLEAR", 10, RED);
        clear.setPadding(px(8), px(6), 0, px(2));
        clear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Link.send(c, "clear", null, 0); } });
        nh.addView(clear);
        leftCol.addView(nh);

        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        notes = new LinearLayout(c);
        notes.setOrientation(LinearLayout.VERTICAL);
        notes.setPadding(0, px(4), 0, px(16));
        sv.addView(notes);
        sv.setOnTouchListener(new View.OnTouchListener() {         // swipe up from the end of the list closes the panel
            float y0; int sy0; boolean end0;
            public boolean onTouch(View v, MotionEvent e) {
                ScrollView s = (ScrollView) v;
                boolean atEnd = s.getChildCount() == 0 || s.getScrollY() + s.getHeight() >= s.getChildAt(0).getHeight() - 2;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); sy0 = s.getScrollY(); end0 = atEnd; }
                else if (e.getActionMasked() == MotionEvent.ACTION_UP && end0 && atEnd && s.getScrollY() == sy0 && y0 - e.getRawY() > 140 * dp) { host.closeShade(); return true; }
                return false;
            }
        });
        leftCol.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        leftLp.rightMargin = px(10);
        split.addView(leftCol, leftLp);

        // Right 24%: scrollable notched switchbank + bottom vertical LED brightness rail
        LinearLayout rightCol = new LinearLayout(c);
        rightCol.setOrientation(LinearLayout.VERTICAL);

        ScrollView qsv = new ScrollView(c);
        qsv.setVerticalScrollBarEnabled(false);
        qsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        quick = new QuickGrid(c, 1, px(46), px(6));
        qsv.addView(quick, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rightCol.addView(qsv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView brtLbl = tv("BRT", 10, DIM);
        brtLbl.setLetterSpacing(0.14f);
        brtLbl.setGravity(Gravity.CENTER);
        brtLbl.setPadding(0, px(8), 0, px(3));
        rightCol.addView(brtLbl);

        bar = new SubAppChrome.VertLedBar(c);
        bar.l = new Metro.BarListener() { public void onBar(float v, boolean done) { brightness(v, done); } };
        rightCol.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(124)));

        barVal = tv("", 10, HomeData.CYAN);
        barVal.setFontFeatureSettings("tnum");
        barVal.setGravity(Gravity.CENTER);
        barVal.setPadding(0, px(4), 0, px(2));
        barVal.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (!Toggles.canWrite(c)) askWrite(); } });
        rightCol.addView(barVal);

        split.addView(rightCol, new LinearLayout.LayoutParams(px(86), ViewGroup.LayoutParams.MATCH_PARENT));
        view.addView(split, splitLp);

        // Pure-#000000 footer with 1-tap SYSTEM shade & SETTINGS access
        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setBackgroundColor(0xFF000000);
        TextView sysBtn = bold("SYSTEM \u25be", 10, DIM);
        sysBtn.setPadding(0, px(8), px(10), px(8));
        sysBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { host.closeShade(); Shade.statusBar(c, false); } });
        foot.addView(sysBtn);
        TextView hintTv = tv("swipe \u2194 dismiss \u00b7 \u2191 close", 10, DIM);
        hintTv.setGravity(Gravity.CENTER);
        foot.addView(hintTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView setBtn = bold("SETTINGS \u203a", 10, Metro.ACCENT);
        setBtn.setPadding(px(10), px(8), 0, px(8));
        setBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { c.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); } catch (Exception ignored) { }
        } });
        foot.addView(setBtn);
        view.addView(foot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(36)));

        final Runnable tick = new Runnable() { public void run() {
            if (view.isAttachedToWindow() && view.getVisibility() == View.VISIBLE) status();
            view.postDelayed(this, 20000);
        } };
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { view.removeCallbacks(tick); view.postDelayed(tick, 20000); }
            public void onViewDetachedFromWindow(View v) { view.removeCallbacks(tick); }
        });
    }

    /** a section's head: a hairline under it and a little room */
    void section(LinearLayout row) {
        row.setBackground(new Motion.Rule(LINE, Math.max(1, px(1))));
        row.setPadding(row.getPaddingLeft(), row.getPaddingTop(), row.getPaddingRight(), px(2));
    }


    /** a notification button that marks the message read ("Mark as read", "Als gelesen markieren", "Merk som lest", "Read") */
    static boolean markRead(String t) {
        String s = t == null ? "" : t.toLowerCase(Locale.ROOT).trim();
        return s.contains("mark as read") || s.equals("read") || s.contains("gelesen") || s.contains("som lest") || s.contains("marquer comme lu") || s.contains("segna come letto");
    }

    int px(float v) { return Math.round(v * dp); }

    LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = px(topDp);
        return l;
    }

    TextView tv(String s, float sp_, int col) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextColor(col); t.setTypeface(mono);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp_);
        return t;
    }

    TextView bold(String s, float sp_, int col) {
        TextView t = tv(s, sp_, col);
        t.setTypeface(mono, Typeface.BOLD);
        return t;
    }

    /** big light type sits tight: no extra font padding */
    TextView ctv(String s, float sp_, int col, Typeface tf) {
        TextView t = tv(s, sp_, col);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        if (decoding()) Metro.decode(t, s, decN++ * 30L);
        return t;
    }

    /** the panel decodes its text for a moment after it opens (HudLauncher sets decUntil) */
    static long decUntil; static int decN;
    static boolean decoding() { return android.os.SystemClock.uptimeMillis() < decUntil; }

    static String two(long v) { return v < 10 ? "0" + v : String.valueOf(v); }

    void status() {
        java.util.Date now = new java.util.Date();
        boolean h24 = android.text.format.DateFormat.is24HourFormat(c);
        String ck = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now);
        clock.setFontFeatureSettings("tnum");
        if (decoding()) Metro.decode(clock, ck, 0); else if (!ck.contentEquals(clock.getText())) clock.setText(ck);
        long up = android.os.SystemClock.elapsedRealtime() / 60000, d = up / 1440, hh = (up / 60) % 24, mm = up % 60;
        String u = d > 0 ? d + "d " + two(hh) + "h" : hh + "h " + two(mm) + "m";
        date.setText(new java.text.SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(now).toLowerCase(Locale.getDefault()) + " \u00b7 up " + u);
        try {
            Intent b = c.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return;
            int lvl = b.getIntExtra("level", -1), sc = b.getIntExtra("scale", 100);
            boolean plugged = b.getIntExtra("plugged", 0) != 0;
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(lvl < 0 ? "" : Math.round(100f * lvl / Math.max(1, sc)) + "%");
            android.os.BatteryManager bm = (android.os.BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            int cur = bm == null ? Integer.MIN_VALUE : bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            int mv = b.getIntExtra("voltage", 0);
            if (cur != Integer.MIN_VALUE && cur != 0) {
                int ma = Math.abs(cur) > 20000 ? cur / 1000 : cur;  // most devices report microamps, some milliamps
                int st = sb.length() + 1;
                if (plugged && mv > 0) {
                    float w = (mv / 1000f) * (Math.abs(ma) / 1000f);
                    sb.append(String.format(Locale.US, " +%.1fW", w));
                } else {
                    sb.append(" ").append((ma < 0 ? "\u2212" : "+") + Math.abs(ma) + " mA");
                }
                sb.setSpan(new android.text.style.ForegroundColorSpan(plugged ? Metro.GREEN : Metro.ORANGE), st, sb.length(), 0);
            }
            bat1.setFontFeatureSettings("tnum");
            bat1.setText(sb);
            int temp10 = b.getIntExtra("temperature", -1);
            float tempC = temp10 > 0 ? temp10 / 10f : Float.NaN;
            boolean cap80 = BatteryGuard.isProtect80(c);
            StringBuilder b2 = new StringBuilder(plugged ? "CHG" : "BAT");
            if (!Float.isNaN(tempC)) b2.append(" \u00b7 ").append(String.format(Locale.US, "%.1f\u00b0C", tempC));
            b2.append(cap80 ? " \u00b7 80% CAP" : " \u00b7 100%");
            bat2.setFontFeatureSettings("tnum");
            bat2.setText(b2.toString());
            bat2.setTextColor(!Float.isNaN(tempC) && tempC >= 39f ? HomeData.RED : !Float.isNaN(tempC) && tempC >= 37f ? HomeData.ORANGE : (cap80 ? HomeData.CYAN : DIM));
        } catch (Throwable ignored) { }
    }

    boolean wifiOn() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    boolean btOn() {
        try { android.bluetooth.BluetoothAdapter b = android.bluetooth.BluetoothAdapter.getDefaultAdapter(); return b != null && b.isEnabled(); }
        catch (Throwable t) { return false; }
    }

    void askWrite() {
        try {
            c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            host.closeShade();
        } catch (Exception ignored) { }
    }

    /** system brightness (needs "modify system settings"; without it a tap on the bar asks for it) */
    void brightness(float v, boolean done) {
        if (!Toggles.canWrite(c)) { if (done) askWrite(); fillBrightness(); return; }
        Toggles.setBrightness(c, Math.round(v * 255));
        barVal.setText(Math.round(v * 100) + "%");
        barVal.setTextColor(FG);
    }

    void fillBrightness() {
        bar.value = Math.max(0f, Math.min(1f, Toggles.brightness(c) / 255f));
        bar.invalidate();
        boolean w = Toggles.canWrite(c);
        barVal.setText(w ? Math.round(bar.value * 100) + "%" : "ALLOW");
        barVal.setTextColor(w ? FG : Metro.ACCENT);
    }

    View.OnClickListener panelIntent(final String action) {
        return new View.OnClickListener() { public void onClick(View v) {
            try { c.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); } catch (Exception e) { Shade.statusBar(c, true); }
        } };
    }


    /** A control matrix: cells in four columns, laid out in order, the hidden ones (View.GONE) skipped. Replaced a
     *  sideways-scrolling row of squares where four and a bit showed and the rest had to be found. */
    static final class QuickGrid extends ViewGroup {
        final int cols, cellH, gap;
        QuickGrid(Context c, int cols, int cellH, int gap) { super(c); this.cols = cols; this.cellH = cellH; this.gap = gap; }
        int shown() { int n = 0; for (int i = 0; i < getChildCount(); i++) if (getChildAt(i).getVisibility() != GONE) n++; return n; }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), cw = (w - (cols - 1) * gap) / cols;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() != GONE) v.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
            }
            int rows = (shown() + cols - 1) / cols;
            setMeasuredDimension(w, rows == 0 ? 0 : rows * cellH + (rows - 1) * gap);
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            int cw = (r - l - (cols - 1) * gap) / cols, k = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                int x = (k % cols) * (cw + gap), y = (k / cols) * (cellH + gap);
                v.layout(x, y, x + cw, y + cellH);
                k++;
            }
        }
    }

    /** the next cell's state readout (else ON / OFF from on); square() uses it once */
    String st;

    void square(int kind, String label, boolean on, View.OnClickListener l) { square(kind, null, label, on, l); }

    /** One cell of the matrix: the glyph and its state readout on top (SSID, ringer mode, ON / OFF), the name in mono caps
     *  below. On: filled in the accent with a cut corner (outline look: the accent edge); off: dark with a hairline.
     *  kind < 0: a text glyph instead of an icon. */
    void square(int kind, String glyph, String label, boolean on, View.OnClickListener l) {
        String state = st != null ? st : on ? "ON" : "OFF";
        st = null;
        boolean ol = Metro.outline(c);
        int idleFg = kind == Metro.I_RED ? RED : FG;
        int stroke = on ? Metro.ACCENT : (kind == Metro.I_RED ? RED : 0xFF1E2538);
        int fg = on ? Metro.BRIGHT : idleFg, labelFg = on ? Metro.ACCENT : fg;
        LinearLayout q = new LinearLayout(c);
        q.setOrientation(LinearLayout.VERTICAL);
        q.setPadding(px(8), px(6), px(8), px(6));
        q.setBackground(new Glass.Cut(0xFF000000, stroke, px(7), on ? Math.max(2, Math.round(1.6f * dp)) : Math.max(1, px(1)), on ? stroke : 0, px(5), px(12)));
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int is = px(16);
        if (kind >= 0) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(new Metro.Ico(kind, on ? Metro.ACCENT : fg, is));
            top.addView(iv, new LinearLayout.LayoutParams(is, is));
        } else {
            TextView g = new TextView(c);
            g.setText(glyph); g.setTextColor(on ? Metro.ACCENT : fg); g.setTypeface(semi); g.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14); g.setIncludeFontPadding(false);
            top.addView(g, new LinearLayout.LayoutParams(is + px(2), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        String stText = state.toUpperCase(Locale.getDefault()) + (on ? " \u25aa" : " \u25ab");
        TextView sv = ctv(stText, 10, on ? Metro.ACCENT : DIM, mono);
        sv.setSingleLine(true); Metro.shrinkable(sv); sv.setEllipsize(TextUtils.TruncateAt.END); sv.setGravity(Gravity.END); sv.setIncludeFontPadding(false);
        top.addView(sv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        q.addView(top);
        q.addView(new View(c), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView t = bold(label, 10, labelFg);
        t.setSingleLine(true); Metro.shrinkable(t); t.setEllipsize(TextUtils.TruncateAt.END); t.setIncludeFontPadding(false);
        q.addView(t);
        q.setContentDescription(label + ", " + state);
        final View.OnClickListener inner = l;
        q.setOnClickListener(new View.OnClickListener() { public void onClick(final View v) {
            if (inner == null) return;
            v.setAlpha(0.45f);                                       // asked: the radio takes a moment, the tile shows it is working
            v.postDelayed(new Runnable() { public void run() { v.setAlpha(1f); } }, 3500);
            inner.onClick(v);
        } });
        quick.addView(q);
    }

    /** all quick tiles stay visible inside the scrollable right-thumb switchbank */
    void foldQuick() { }

    // ---- replies in the panel: suggestions for this message as chips, then TYPE for a box with the keyboard
    String replyKey, replyDraft = "", sentKey; long sentAt;
    String shadeFilter = "";

    View replyRow(final int i) {
        final String key = Link.nKey[i];
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        if (key.equals(sentKey) && android.os.SystemClock.uptimeMillis() - sentAt < 4000) {
            TextView ok = ctv("\u21a9 SENT", 10, Metro.GREEN, mono);
            ok.setPadding(0, px(6), 0, px(2));
            col.addView(ok);
            return col;
        }
        LinearLayout chips = new LinearLayout(c);
        chips.setPadding(0, px(6), 0, px(2));
        String[] sug = Moments.replies(c, sp, i, null);
        for (int k = 0; k <= sug.length; k++) {
            final boolean type = k == sug.length;
            final String t = type ? null : sug[k];
            boolean hasDraft = type && !key.equals(replyKey) && ShadeExtras.hasDraft(key);
            TextView b = ctv(type ? (key.equals(replyKey) ? "\u2715 CLOSE" : (hasDraft ? "\u270e DRAFT" : "\u270e TYPE")) : t, type ? 10 : 13, type ? (hasDraft ? HomeData.ORANGE : DIM) : Metro.TEXT, type ? mono : regular);
            b.setSingleLine(true); Metro.shrinkable(b); b.setEllipsize(TextUtils.TruncateAt.END);
            b.setGravity(Gravity.CENTER);
            b.setPadding(px(10), px(6), px(12), px(6));
            b.setBackground(new Glass.Cut(0, type ? LINE : Metro.ACCENT, px(6), Math.max(1, px(1)), 0, 0, 0));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                MetroFx.both(v, MetroFx.TICK);
                if (type) { replyKey = key.equals(replyKey) ? null : key; String saved = ShadeExtras.getDraft(key); String hr = !saved.isEmpty() ? saved : Life.homeReply(c, i < Link.nText.length ? Link.nText[i] : null); replyDraft = hr == null ? "" : hr; fill(); return; }
                send(key, t);
            } });
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(32));
            bl.rightMargin = px(6);
            chips.addView(b, bl);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        col.addView(hs);
        if (key.equals(replyKey)) {                                // the box: a chip's text can be edited before sending
            LinearLayout r = new LinearLayout(c);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, px(6), 0, px(2));
            final android.widget.EditText e = new android.widget.EditText(c);
            e.setTypeface(regular); e.setTextColor(Metro.TEXT); e.setHintTextColor(DIM);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            e.setHint("reply to " + (i < Link.nTitle.length ? Link.nTitle[i] : ""));
            e.setText(replyDraft); e.setSelection(e.length());
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
            e.setMaxLines(4);
            e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
            e.setBackground(new Glass.Cut(0xFF000000, Metro.ACCENT, px(8), Math.max(1, px(1)), 0, 0, 0));
            e.setPadding(px(12), px(8), px(12), px(8));
            e.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
                public void onTextChanged(CharSequence s, int a, int b, int n) { }
                public void afterTextChanged(android.text.Editable s) { replyDraft = s.toString(); ShadeExtras.saveDraft(key, replyDraft); }
            });
            r.addView(e, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView go = ctv("SEND", 11, Metro.ACCENT, mono);
            go.setPadding(px(14), px(10), px(4), px(10));
            final Runnable sendIt = new Runnable() { public void run() {
                String t = e.getText().toString().trim();
                if (t.isEmpty()) return;
                ((android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(e.getWindowToken(), 0);
                send(key, t);
            } };
            go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { sendIt.run(); } });
            e.setOnEditorActionListener(new TextView.OnEditorActionListener() { public boolean onEditorAction(TextView v, int id, android.view.KeyEvent ev) { sendIt.run(); return true; } });
            r.addView(go);
            col.addView(r);
            e.post(new Runnable() { public void run() {
                e.requestFocus();
                ((android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(e, 0);
            } });
        }
        return col;
    }

    void send(String key, String text) {
        Link.reply(c, key, text);
        MetroFx.pattern(c, MetroFx.SENT);
        sentKey = key; sentAt = android.os.SystemClock.uptimeMillis();
        ShadeExtras.clearDraft(key);
        replyKey = null; replyDraft = "";
        fill();
        view.postDelayed(refill, 4200);                            // the SENT mark goes, the suggestions for the next message come
    }

    /** a long press on the square just added opens Android's own page for it */
    void hold(final String action) {
        if (quick.getChildCount() == 0) return;
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            v.performHapticFeedback(0);
            panelIntent(action).onClick(v);
            return true;
        } });
    }

    /** the Wi-Fi radio is on (connected or not) */
    boolean wifiEnabled() {
        try { android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE); return w != null ? w.isWifiEnabled() : wifiOn(); }
        catch (Throwable t) { return wifiOn(); }
    }

    /** a shell command through Shizuku, then the squares again */
    View.OnClickListener shell(final String cmd) {
        return new View.OnClickListener() { public void onClick(View v) {
            Priv.runAsync(cmd, new Runnable() { public void run() { view.postDelayed(refill, 600); view.postDelayed(refill, 1600); view.postDelayed(refill, 3200); } });   // radios take a second or more to settle
        } };
    }

    /** an action of the pull-down service after the panel has closed: -1 the app switcher, else a global action */
    View.OnClickListener global(final int action) {
        return new View.OnClickListener() { public void onClick(View v) {
            final ShadeService s = ShadeService.instance;
            if (s == null) { Metro.toast(c, "Needs the TN-HUD pull-down service (HUD settings \u203a Permissions)"); return; }
            host.closeShade();
            v.postDelayed(new Runnable() { public void run() { if (action < 0) s.showSwitcher(); else s.performGlobalAction(action); } }, 450);
        } };
    }

    final Runnable refill = new Runnable() { public void run() { fill(); } };
    void refillSoon() { view.removeCallbacks(refill); view.postDelayed(refill, 300); }

    void fill() {
        status();
        if (sysBody != null) {                                       // SYS: unfolded when asked for, else folded to its line
            sysUnfold(sysWanted || sp.getBoolean(overApp ? "sysFoldApp" : "sysFoldHome", false)); sysWanted = false;   // the fold you left on this surface comes back
            HudRenderer.Data d0 = HudBus.data;
            if (d0 != null) sysLine.setText(String.format(Locale.ROOT, "RAM %.0f%% \u00b7 CELL %d%%%s", d0.ramPct, d0.battery, d0.total > 0 ? String.format(Locale.ROOT, " \u00b7 %.0f G FREE", d0.free / 1073741824.0) : ""));
        }
        fillBrightness();
        quick.removeAllViews();
        // Wi-Fi and Bluetooth switch directly with Shizuku (svc as shell); without it, or on a long press, Android's own page
        final boolean wifi = wifiEnabled(), bt = btOn(), sh = Priv.ready();
        st = !wifi ? "OFF" : Devices.wifiNow != null ? Devices.wifiNow.replace("\"", "") : "NO NET";
        square(Metro.I_WIFI, "WI-FI", wifi, sh ? shell("svc wifi " + (wifi ? "disable" : "enable")) : panelIntent("android.settings.panel.action.WIFI"));
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { WifiSheet.show(c); return true; } });
        square(Metro.I_BT, "BT", bt, sh ? shell("svc bluetooth " + (bt ? "disable" : "enable")) : panelIntent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { BtSheet.show(c); return true; } });
        final boolean dndOn = Link.live() && Link.dnd > 1;
        square(Metro.I_MOON, "DND", dndOn, new View.OnClickListener() { public void onClick(View v) {
            if (Link.live()) { Link.send(c, "dnd", null, dndOn ? 1 : 2); refillSoon(); }
            else Metro.toast(c, "DND needs TN-HUD Link with notification access");
        } });
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { QuietSheet.show(c); return true; } });
        // ringer: sound -> vibrate -> silent (silent needs Do Not Disturb access, as Android asks)
        final android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        final int rm = am == null ? 2 : am.getRingerMode();
        st = rm == 2 ? "SOUND" : rm == 1 ? "VIBRATE" : "SILENT";
        square(-1, rm == 2 ? "\u266a" : rm == 1 ? "\u224b" : "\u00d8", "RINGER", rm != 2, new View.OnClickListener() { public void onClick(View v) {
            int next = rm == 2 ? 1 : rm == 1 ? 0 : 2;
            try { am.setRingerMode(next); }
            catch (SecurityException e) {
                Metro.toast(c, "Silent needs Do Not Disturb access for TN-HUD");
                try { c.startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); } catch (Throwable ignored) { }
            }
            refillSoon();
        } });
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { QuietSheet.show(c); return true; } });
        square(-1, "\u03df", "TORCH", Toggles.torchOn, new View.OnClickListener() { public void onClick(View v) { Toggles.torch(c); refillSoon(); } });
        quick.getChildAt(quick.getChildCount() - 1).setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { TorchSheet.show(c); return true; } });
        final boolean rot = Toggles.autoRotate(c);
        square(-1, "\u21bb", "ROTATE", rot, new View.OnClickListener() { public void onClick(View v) {
            if (Toggles.canWrite(c)) { Toggles.setAutoRotate(c, !rot); refillSoon(); }
            else if (Priv.ready()) shell("settings put system accelerometer_rotation " + (rot ? 0 : 1)).onClick(v);
            else try { c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); } catch (Throwable ignored) { }
        } });
        final boolean saver = Toggles.saver(c);
        square(-1, "\u25ae", "SAVER", saver, new View.OnClickListener() { public void onClick(View v) {
            if (Toggles.canSecure(c) && Toggles.setSaver(c, !saver)) refillSoon();
            else if (Priv.ready()) shell("cmd power set-mode " + (saver ? 0 : 1)).onClick(v);
            else panelIntent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS).onClick(v);
        } });
        hold(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS);
        final boolean loc = Toggles.location(c);
        square(-1, "\u2316", "LOCATION", loc, new View.OnClickListener() { public void onClick(View v) {
            if (Toggles.canSecure(c) && Toggles.setLocation(c, !loc)) refillSoon();
            else if (Priv.ready()) shell("cmd location set-location-enabled " + !loc).onClick(v);
            else panelIntent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS).onClick(v);
        } });
        hold(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS);
        // with Shizuku these switch directly (svc / cmd as shell); without, they open Android's own panel
        final boolean data = android.provider.Settings.Global.getInt(c.getContentResolver(), "mobile_data", 1) == 1;
        square(-1, "\u21c5", "DATA", data, Priv.ready() ? shell("svc data " + (data ? "disable" : "enable")) : panelIntent("android.settings.panel.action.INTERNET_CONNECTIVITY"));
        hold("android.settings.DATA_USAGE_SETTINGS");
        // Private DNS (an ad and tracker filter such as AdGuard DNS): off, or back to the hostname set before
        final String dnsHost = android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_specifier");
        final boolean dns = "hostname".equals(android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_mode"));
        if (dnsHost != null && !dnsHost.isEmpty()) {
            st = dns ? dnsHost.replaceFirst("^dns\\.", "").replaceFirst("\\..*$", "") : "OFF";
            square(-1, "\u29bf", "DNS", dns, new View.OnClickListener() { public void onClick(View v) {
                String to = dns ? "off" : "hostname";
                if (Toggles.canSecure(c)) { android.provider.Settings.Global.putString(c.getContentResolver(), "private_dns_mode", to); refillSoon(); }
                else if (Priv.ready()) shell("settings put global private_dns_mode " + to).onClick(v);
                else panelIntent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).onClick(v);
            } });
        }
        final boolean plane = android.provider.Settings.Global.getInt(c.getContentResolver(), "airplane_mode_on", 0) == 1;
        square(-1, "\u2708", "AIRPLANE", plane, Priv.ready() ? shell("cmd connectivity airplane-mode " + (plane ? "disable" : "enable")) : panelIntent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        st = "OPEN";
        square(-1, "\u25ce", "HOTSPOT", false, new View.OnClickListener() { public void onClick(View v) {
            try { c.startActivity(new Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); host.closeShade(); }
            catch (Throwable t) { panelIntent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).onClick(v); }
        } });
        boolean nfc0 = false;
        try { android.nfc.NfcAdapter na = android.nfc.NfcAdapter.getDefaultAdapter(c); nfc0 = na != null && na.isEnabled(); } catch (Throwable ignored) { }
        final boolean nfc = nfc0;
        square(-1, "\u2261", "NFC", nfc, Priv.ready() ? shell("svc nfc " + (nfc ? "disable" : "enable")) : panelIntent("android.settings.NFC_SETTINGS"));
        hold("android.settings.NFC_SETTINGS");
        final int red = sp.getInt("redMode", 0);
        square(Metro.I_RED, "RED MODE", red != 0, new View.OnClickListener() { public void onClick(View v) {
            if (red != 0) sp.edit().putInt("redModeLast", red).putInt("redMode", 0).apply();     // off; remembers the mode
            else sp.edit().putInt("redMode", sp.getInt("redModeLast", 3)).apply();               // back on (first time: always)
            fill();
        } });
        st = "RUN"; square(-1, "\u25a3", "SWITCHER", false, global(-1));
        st = "RUN"; square(-1, "\u25a2", "SCREENSHOT", false, global(9));      // GLOBAL_ACTION_TAKE_SCREENSHOT (the panel closes first)
        st = "RUN"; square(-1, "\u25a0", "LOCK", false, global(8));            // GLOBAL_ACTION_LOCK_SCREEN
        foldQuick();

        notes.removeAllViews();
        if (Link.mediaActive() && Link.mTitle != null && !Link.mTitle.isEmpty()) {
            LinearLayout mb = new LinearLayout(c);
            mb.setOrientation(LinearLayout.VERTICAL);
            mb.setBackgroundColor(0xFF000000);
            mb.setPadding(px(10), px(8), px(10), px(6));
            LinearLayout mr = new LinearLayout(c);
            mr.setGravity(Gravity.CENTER_VERTICAL);
            String mLine = Link.mTitle + (Link.mArtist != null && !Link.mArtist.isEmpty() ? "  \u00b7  " + Link.mArtist : "");
            TextView mt = ctv(mLine, 12, FG, mono);
            mt.setSingleLine(true); Metro.shrinkable(mt); mt.setEllipsize(TextUtils.TruncateAt.END);
            mr.addView(mt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            mr.addView(chip("\u25c4", new Runnable() { public void run() { Link.send(c, "media", "prev", 0); } }));
            mr.addView(chip(Link.mState == 3 ? "\u275a\u275a" : "\u25b6", new Runnable() { public void run() { Link.send(c, "media", "toggle", 0); refillSoon(); } }));
            mr.addView(chip("\u25ba", new Runnable() { public void run() { Link.send(c, "media", "next", 0); } }));
            mr.addView(chip("OUT", new Runnable() { public void run() { MediaOut.show(c); } }));
            int mCol = (Link.mPkg != null && !Link.mPkg.isEmpty()) ? MetroIcons.colour(c, Link.mPkg) : HomeData.CYAN;
            if (MetroIcons.lum(mCol) < 0.25f) mCol = HomeData.CYAN;
            int mAccent = SubAppChrome.nightTint(c, mCol);
            mb.setBackground(new Glass.Cut(0xFF000000, mAccent, px(6), Math.max(1, px(1)), mAccent, px(6), px(20)));
            mb.addView(mr);
            SubAppChrome.SegBar seg = new SubAppChrome.SegBar(c, 20, mAccent);
            float frac = Link.mDur > 0 ? Math.max(0.05f, Math.min(1f, Link.mPos / (float) Link.mDur)) : 0.35f;
            seg.set(frac, mAccent);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(8));
            plp.topMargin = px(7);
            mb.addView(seg, plp);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.bottomMargin = px(10);
            notes.addView(mb, mlp);
        }
        if (!Link.installed(c) || !Link.live()) {
            TextView m = ctv(!Link.installed(c) ? "Install TN-HUD Link to see notifications here. It holds notification access so this app doesn't have to (HUD settings \u203a Permissions)."
                    : "TN-HUD Link is installed but has no notification access, or hasn't reported yet.", 17, SUB, light);
            m.setLineSpacing(0, 1.2f);
            m.setPadding(0, px(16), 0, px(12));
            notes.addView(m);
            TextView open = bold("OPEN HUD SETTINGS \u203a", 11, Metro.ACCENT);
            open.setPadding(0, px(8), 0, px(8));
            open.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                host.closeShade();
                try { c.startActivity(new Intent(c, SetWallpaper.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
            } });
            notes.addView(open);
            return;
        }
        int n = Link.nKey.length, nShown = n;
        for (int i = 0; i < n; i++) if (Link.isPlayerCard(i)) nShown--;      // the player above is that card
        if (nCount != null) nCount.setText(nShown == 0 ? "" : "\u00b7 " + nShown);
        if (nShown == 0) { TextView m = ctv("all clear", 22, DIM, light); m.setPadding(0, px(16), 0, 0); notes.addView(m); return; }
        if (QuietDigest.ready(c)) {
            int[] qc = QuietDigest.counts(c);
            LinearLayout qbox = new LinearLayout(c);
            qbox.setOrientation(LinearLayout.VERTICAL);
            qbox.setBackground(new Motion.Frame(0xFF000000, HomeTimeline.withA(Metro.ACCENT, 0x99), Math.max(1, px(1)), px(8), px(6)));
            qbox.setPadding(px(12), px(10), px(12), px(10));
            StringBuilder qsb = new StringBuilder("WHILE QUIET ").append(QuietDigest.minutes(c)).append("M");
            if (qc[0] > 0) qsb.append(" \u00b7 ").append(qc[0]).append(" VIP");
            if (qc[1] > 0) qsb.append(" \u00b7 ").append(qc[1]).append(" CHAT");
            if (qc[2] > 0) qsb.append(" \u00b7 ").append(qc[2]).append(" OTHER");
            TextView qh = bold(qsb.toString(), 10, Metro.ACCENT);
            qh.setLetterSpacing(0.06f);
            qbox.addView(qh);
            LinearLayout qbtns = new LinearLayout(c);
            qbtns.setPadding(0, px(8), 0, 0);
            if (qc[1] + qc[2] > 0) {
                qbtns.addView(chip("CLEAR NON-VIP", new Runnable() { public void run() {
                    int cleared = QuietDigest.clearNonVip(c);
                    Metro.toast(c, "Cleared " + cleared + " non-VIP notifications");
                    fill();
                } }));
            }
            qbtns.addView(chip("DISMISS", new Runnable() { public void run() { QuietDigest.dismiss(c); fill(); } }));
            qbox.addView(qbtns);
            notes.addView(qbox, lp(10));
        }
        LinkedHashMap<String, ArrayList<Integer>> groups = new LinkedHashMap<String, ArrayList<Integer>>();   // newest app first
        final ArrayList<Integer> noise = new ArrayList<Integer>();   // likely noise (its words): folded at the bottom
        // a person writing in two apps (WhatsApp and SMS, say) is one thread: conversations are grouped by who, across apps
        HashMap<String, java.util.HashSet<String>> personApps = new HashMap<String, java.util.HashSet<String>>();
        boolean byPerson = sp.getBoolean("shPerson", true);
        if (byPerson) for (int i = 0; i < n; i++) {
            String who = person(i);
            if (who == null) continue;
            java.util.HashSet<String> s = personApps.get(who);
            if (s == null) { s = new java.util.HashSet<String>(); personApps.put(who, s); }
            s.add(i < Link.nPkg.length ? Link.nPkg[i] : "");
        }
        if (nShown >= 2 || !shadeFilter.isEmpty()) {
            LinearLayout fbar = new LinearLayout(c);
            fbar.setOrientation(LinearLayout.HORIZONTAL);
            fbar.setPadding(0, 0, 0, px(8));
            if (nShown >= 2) {
                fbar.addView(chip("GHOST DIGEST", new Runnable() { public void run() {
                    host.closeShade();
                    try { c.startActivity(AskAct.open(c, "text", "digest notifications").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                } }));
            }
            fbar.addView(chip("QR WALLET", new Runnable() { public void run() { QrWallet.show(c); } }));
            if (nShown >= 8 || !shadeFilter.isEmpty()) {
                fbar.addView(chip(shadeFilter.isEmpty() ? "FILTER (" + n + ")" : "\u00d7 " + shadeFilter.toUpperCase(Locale.getDefault()), new Runnable() { public void run() {
                    if (!shadeFilter.isEmpty()) { shadeFilter = ""; fill(); return; }
                    final android.widget.EditText et = new android.widget.EditText(c);
                    et.setHint("app, sender, or word\u2026"); et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM);
                    et.setTypeface(mono); et.setTextSize(14); et.setSingleLine(true); et.setBackground(null);
                    et.setPadding(px(14), px(8), px(14), px(8));
                    new Glass(c, true, null).sheet("Filter notifications", et, new String[]{"Cancel", "Filter"}, new Glass.Pick() {
                        public void on(int w0) { if (w0 == 1) { shadeFilter = et.getText().toString().trim(); fill(); } }
                    }).show();
                } }));
            }
            if (!shadeFilter.isEmpty()) {
                fbar.addView(chip("CLEAR MATCHING", new Runnable() { public void run() {
                    String fq = shadeFilter.toLowerCase(Locale.getDefault());
                    ArrayList<String> keys = new ArrayList<String>();
                    for (int i = 0; i < Link.nKey.length; i++) {
                        if (i < Link.nClear.length && !Link.nClear[i]) continue;
                        String hay = (Moments.str(Link.nApp, i) + " " + Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i)).toLowerCase(Locale.getDefault());
                        if (hay.contains(fq)) keys.add(Link.nKey[i]);
                    }
                    for (String k : keys) Link.send(c, "dismiss", k, 0);
                    shadeFilter = "";
                    Metro.toast(c, "Cleared " + keys.size() + " matching");
                    fill();
                } }));
            }
            notes.addView(fbar);
        }
        for (int i = 0; i < n; i++) {
            if (!shadeFilter.isEmpty()) {
                String hay = (Moments.str(Link.nApp, i) + " " + Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i)).toLowerCase(Locale.getDefault());
                if (!hay.contains(shadeFilter.toLowerCase(Locale.getDefault()))) continue;
            }
            if (Link.isPlayerCard(i)) continue;
            if (Habits.noise(c, i)) { noise.add(i); continue; }
            String p = i < Link.nPkg.length ? Link.nPkg[i] : "";
            String who = byPerson ? person(i) : null;
            if (who != null && personApps.get(who).size() >= 2) p = "\u0001" + who;
            ArrayList<Integer> g = groups.get(p);
            if (g == null) { g = new ArrayList<Integer>(); groups.put(p, g); }
            g.add(i);
        }
        java.text.DateFormat tf = android.text.format.DateFormat.getTimeFormat(c);
        ArrayList<Map.Entry<String, ArrayList<Integer>>> order = new ArrayList<Map.Entry<String, ArrayList<Integer>>>(groups.entrySet());
        if (sp.getBoolean("lnNoteLearn", true)) {                   // apps you open first, the ones you swipe away last (stable: newest within a level)
            final HashMap<String, Float> pr = new HashMap<String, Float>();
            for (Map.Entry<String, ArrayList<Integer>> e : order) {
                int f0 = e.getValue().get(0);
                boolean vip = Vip.is(c, Moments.str(Link.nTitle, f0));
                pr.put(e.getKey(), vip ? 2f : e.getKey().startsWith("\u0001") ? 1f : Math.round(Learn.notePriority(c, e.getKey()) * 4) / 4f);
            }
            java.util.Collections.sort(order, new java.util.Comparator<Map.Entry<String, ArrayList<Integer>>>() { public int compare(Map.Entry<String, ArrayList<Integer>> a, Map.Entry<String, ArrayList<Integer>> b) { return Float.compare(pr.get(b.getKey()), pr.get(a.getKey())); } });
        }
        for (Map.Entry<String, ArrayList<Integer>> e : order) {
            final String pkg = e.getKey();
            ArrayList<Integer> idx = e.getValue();
            int first = idx.get(0);
            String tKey = (first < Link.nPkg.length ? Link.nPkg[first] : "") + "|" + (first < Link.nTitle.length ? Link.nTitle[first] : "");
            if (Integrations.isThreadMuted(c, tKey)) continue;
            boolean thread = pkg.startsWith("\u0001");
            String app = thread ? Link.nTitle[first].replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim()
                    : first < Link.nApp.length && Link.nApp[first].length() > 0 ? Link.nApp[first] : pkg;
            if (thread) {                                             // which apps the person wrote in
                java.util.LinkedHashSet<String> via = new java.util.LinkedHashSet<String>();
                for (int i : idx) via.add(i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : Link.nPkg[i]);
                app = app + " \u00b7 " + TextUtils.join(" + ", via);
            }
            String colPkg = thread ? Link.nPkg[first] : pkg;
            int col = MetroIcons.colour(c, colPkg), head = MetroIcons.lum(col) > 0.3f ? col : SUB;   // the app's icon colour
            long latest = 0;
            for (int i : idx) if (i < Link.nWhen.length) latest = Math.max(latest, Link.nWhen[i]);

            LinearLayout g = new LinearLayout(c);
            boolean isVip0 = Vip.is(c, Moments.str(Link.nTitle, first));
            int priCol = isVip0 ? HomeData.ORANGE
                    : HomeData.comms(first) ? HomeData.CYAN
                    : (colPkg != null && (colPkg.indexOf("calendar") >= 0 || colPkg.indexOf("tasks") >= 0)) ? HomeData.VIOLET
                    : (colPkg != null && (colPkg.indexOf("revolut") >= 0 || colPkg.indexOf("bank") >= 0 || colPkg.indexOf("dhl") >= 0 || colPkg.indexOf("amazon") >= 0)) ? HomeData.GREEN
                    : Metro.LINE;
            View edgeBar = new View(c);
            int barCol = isVip0 ? HomeData.ORANGE : (MetroIcons.lum(col) > 0.22f ? col : priCol);
            edgeBar.setBackgroundColor(SubAppChrome.nightTint(c, barCol));
            LinearLayout.LayoutParams eblp = new LinearLayout.LayoutParams(Math.max(3, px(3)), ViewGroup.LayoutParams.MATCH_PARENT);
            eblp.rightMargin = px(8);
            g.addView(edgeBar, eblp);
            TextView tile = bold(Metro.sym(app), 11, MetroIcons.on(col));
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(new Motion.Frame(col, 0, 0, px(6), 0));
            g.addView(tile, new LinearLayout.LayoutParams(px(30), px(30)));
            LinearLayout body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            boolean isVip = Vip.is(c, Moments.str(Link.nTitle, first));
            TextView hd = bold((isVip ? "\u2605 VIP \u00b7 " : "") + app.toUpperCase(Locale.getDefault()) + (idx.size() > 1 ? " \u00b7 " + idx.size() : "")
                    + (latest > 0 ? " \u00b7 " + tf.format(new java.util.Date(latest)) : ""), 10, isVip ? Metro.ACCENT : head);
            hd.setLetterSpacing(0.06f);
            hd.setSingleLine(true); Metro.shrinkable(hd); hd.setEllipsize(TextUtils.TruncateAt.END);
            if (idx.size() >= 4) {
                LinearLayout hdrRow = new LinearLayout(c);
                hdrRow.setGravity(Gravity.CENTER_VERTICAL);
                hdrRow.addView(hd, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                final ArrayList<Integer> grpIdx = new ArrayList<Integer>(idx);
                final String grpName = app;
                TextView sumChip = chip("SUMMARISE", new Runnable() { public void run() {
                    StringBuilder sb = new StringBuilder("Summarise these " + grpIdx.size() + " notifications from " + grpName + ":\n");
                    for (int gi : grpIdx) sb.append("- ").append(Moments.str(Link.nTitle, gi)).append(": ").append(Moments.str(Link.nText, gi)).append('\n');
                    final String bundle = sb.toString();
                    host.closeShade();
                    if (Ask.on(c)) UnlockAct.run(c, new Runnable() { public void run() { c.startActivity(AskAct.open(c, "explain", bundle)); } });
                    else Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", bundle));
                } });
                sumChip.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
                    StringBuilder sb = new StringBuilder("Summarise these " + grpIdx.size() + " notifications from " + grpName + ":\n");
                    for (int gi : grpIdx) sb.append("- ").append(Moments.str(Link.nTitle, gi)).append(": ").append(Moments.str(Link.nText, gi)).append('\n');
                    final String bundle = sb.toString();
                    new Glass(c, true, null).list("Summarise with", grpName, new String[]{"Claude", "Gemini"}, -1, new Glass.Pick() { public void on(int w) {
                        host.closeShade();
                        Metro.toast(c, w == 0 ? Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", bundle) : Integrations.sendToAi(c, Integrations.PKG_GEMINI, "Gemini", bundle));
                    } }).show();
                    return true;
                } });
                hdrRow.addView(sumChip);
                body.addView(hdrRow);
            } else {
                body.addView(hd);
            }
            int shown = expanded.contains(pkg) ? idx.size() : Math.min(3, idx.size());
            for (int k = 0; k < shown; k++) body.addView(item(idx.get(k)));
            if (shown < idx.size()) {
                TextView more = bold("+" + (idx.size() - shown) + " MORE", 10, DIM);
                more.setPadding(0, px(4), px(16), px(4));
                more.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { expanded.add(pkg); fill(); } });
                body.addView(more);
            }
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); bl.leftMargin = px(10);
            g.addView(body, bl);
            g.setBackground(new Motion.Frame(0xFF000000, HomeTimeline.withA(head, 0x66), Math.max(1, px(1)), px(10), px(6)));   // pure #000000 AMOLED card with semantic border
            g.setPadding(px(10), px(10), px(10), px(8));
            notes.addView(g, lp(10));
        }
        if (!noise.isEmpty()) {
            final boolean open = expanded.contains("\u0000noise");
            TextView nh = bold("LIKELY NOISE \u00b7 " + noise.size() + (open ? "  \u25b4" : "  \u25be"), 10, DIM);
            nh.setLetterSpacing(0.06f);
            nh.setPadding(0, px(10), 0, px(6));
            nh.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (open) expanded.remove("\u0000noise"); else expanded.add("\u0000noise"); fill(); } });
            notes.addView(nh);
            if (open) for (int i : noise) { View it = item(i); it.setAlpha(0.6f); notes.addView(it); }
        }
    }

    TextView chip(String label, final Runnable r) {
        TextView b = ctv(label, 10, Metro.ACCENT, mono);
        b.setLetterSpacing(0.08f); b.setSingleLine(true); Metro.shrinkable(b); b.setGravity(Gravity.CENTER);
        b.setPadding(px(10), px(7), px(12), px(7));
        b.setBackground(new Glass.Cut(0, LINE, px(6), Math.max(1, px(1)), 0, 0, 0));
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); r.run(); } });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(32)); bl.rightMargin = px(6);
        b.setLayoutParams(bl);
        return b;
    }

    /** who a conversation notification is from (its title, lower case, without "(3 messages)"), or null when it isn't one */
    String person(int i) {
        boolean conv = (i < Link.nConv.length && Link.nConv[i]) || (i < Link.nReply.length && Link.nReply[i]);
        if (!conv || i >= Link.nTitle.length || Link.nTitle[i] == null) return null;
        String t = Link.nTitle[i].replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim().toLowerCase(Locale.getDefault());
        return t.length() < 2 ? null : t;
    }

    /** the swipe's meaning over a card being dragged: mono caps, right-aligned, on a black chip at the card's middle */
    static final class SwipeHint extends android.graphics.drawable.Drawable {
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        String text; int col;
        SwipeHint(Typeface tf, float size) { p.setTypeface(tf); p.setTextSize(size); p.setTextAlign(android.graphics.Paint.Align.RIGHT); }
        void set(String t, int c) { if (t == null ? text == null : t.equals(text) && c == col) return; text = t; col = c; invalidateSelf(); }
        @Override public void draw(android.graphics.Canvas c) {
            if (text == null) return;
            android.graphics.Rect b = getBounds();
            float w = p.measureText(text), pad = p.getTextSize() * 0.6f, y = b.exactCenterY() + p.getTextSize() * 0.35f, x = b.right - pad;
            p.setColor(0xE0000000);
            c.drawRect(x - w - pad, y - p.getTextSize() - pad * 0.5f, b.right, y + pad * 0.8f, p);
            p.setColor(col);
            c.drawText(text, x, y, p);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** true when the model's gig line only repeats the notification ("termux: termux", "android: wireless debugging
     *  connected" over a card titled so): without its "app:" lead, its words are all in the title and text */
    static boolean echoes(String gl, int i) {
        String body = ((i < Link.nTitle.length ? Link.nTitle[i] : "") + " " + (i < Link.nText.length ? Link.nText[i] : "") + " "
                + (i < Link.nPkg.length ? Link.nPkg[i] : "")).toLowerCase(Locale.ROOT);
        String g = gl.replaceFirst("^[^:]{1,24}:\\s*", "").replace("\u2026", "").toLowerCase(Locale.ROOT);
        for (String w : g.split("[^\\p{L}\\p{N}]+")) if (w.length() > 2 && !body.contains(w)) return false;
        return true;
    }

    /** one notification: semibold title, light text; tap opens, a sideways swipe dismisses */
    View item(final int i) {
        LinearLayout outer = new LinearLayout(c);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setBackgroundColor(0xFF000000);
        String nPkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        String nTi = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i] : "";
        String nTx = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
        boolean isVip = Vip.is(c, nTi);
        boolean isDm = i < Link.nReply.length && Link.nReply[i];
        boolean isMail = nPkg.equals("com.google.android.gm") || nPkg.contains("outlook") || nPkg.contains("mail");
        int railCol = isVip ? HomeData.YELLOW : isDm ? HomeData.GREEN : isMail ? HomeData.BLUE : (i < Link.nImp.length && Link.nImp[i] >= 4) ? HomeData.RED : LINE;
        View rail = new View(c);
        rail.setBackgroundColor(railCol);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(px(2), ViewGroup.LayoutParams.MATCH_PARENT);
        rlp.rightMargin = px(8); rlp.topMargin = px(3); rlp.bottomMargin = px(5);
        outer.addView(rail, rlp);
        LinearLayout item = new LinearLayout(c);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(0, px(2), 0, px(4));
        outer.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean fixer = sp.getBoolean("msFixer", true);
        if (fixer) {                                               // fixer feed: every notification is a gig
            // (the app and time are on the row above the card; a "CARD · app" line here only repeated them)
            String gl = Mind.gig(c, i);                            // the on-device model's gig line for it, when it says more than the card
            if (gl != null && !echoes(gl, i)) {
                TextView g2 = ctv("// " + gl, 11, Metro.ACCENT, mono);
                g2.setSingleLine(true); Metro.shrinkable(g2); g2.setEllipsize(TextUtils.TruncateAt.END); g2.setAlpha(0.8f);
                item.addView(g2);
            }
        }
        if (i < Link.nTitle.length && Link.nTitle[i].length() > 0) {
            TextView tt = ctv(Link.nTitle[i], 17, FG, semi);
            tt.setSingleLine(true); Metro.shrinkable(tt); tt.setEllipsize(TextUtils.TruncateAt.END);
            tt.setPadding(0, px(2), 0, px(1));
            item.addView(tt);
        }
        if (i < Link.nText.length && Link.nText[i].length() > 0) {
            TextView tx = ctv(Link.nText[i], 15, SUB, light);
            tx.setMaxLines(2); tx.setEllipsize(TextUtils.TruncateAt.END);
            tx.setLineSpacing(0, 1.15f);
            item.addView(tx);
        }
        if (i < Link.nThread.length && Link.nThread[i].length > 1) {   // the conversation so far: earlier messages, dim, above the reply
            LinearLayout th = new LinearLayout(c);
            th.setOrientation(LinearLayout.VERTICAL);
            th.setPadding(px(8), px(4), 0, px(2));
            th.setBackground(new Glass.Cut(0, 0, 0, Math.max(1, px(1)), LINE, 0, px(400)));
            for (int k = 0; k < Link.nThread[i].length - 1; k++) {
                String m = Link.nThread[i][k]; int s0 = m.indexOf('\u0001');
                TextView tl = ctv((s0 >= 0 ? m.substring(0, s0).toUpperCase(Locale.getDefault()) + "  " : "") + (s0 >= 0 ? m.substring(s0 + 1) : m), 13, DIM, light);
                tl.setMaxLines(2); tl.setEllipsize(TextUtils.TruncateAt.END);
                th.addView(tl);
            }
            item.addView(th, 1);                                   // under the title, before the newest message
        }
        final Mind.Info mi = Mind.of(i);                           // what the on-device model made of it: English, a plan
        if (mi != null && mi.english != null) {
            TextView en = ctv("EN \u00b7 " + mi.english, 13, Metro.ACCENT, light);
            en.setMaxLines(4); en.setEllipsize(TextUtils.TruncateAt.END);
            en.setPadding(0, px(3), 0, 0);
            item.addView(en);
        }
        if (mi != null && mi.plan != null) {
            LinearLayout pr = new LinearLayout(c);
            pr.setPadding(0, px(6), 0, px(2));
            TextView pc = chip(Mind.planLabel(mi), new Runnable() { public void run() { Mind.addPlan(c, mi); } });
            pc.setEllipsize(TextUtils.TruncateAt.END);
            pr.addView(pc);
            item.addView(pr);
        }
        if (HudFrame.isMissedCall(nPkg, nTi, nTx)) {
            LinearLayout mcr = new LinearLayout(c);
            mcr.setPadding(0, px(6), 0, px(2));
            final String whoCall = nTi;
            mcr.addView(chip("CALL BACK", new Runnable() { public void run() {
                host.closeShade();
                try { c.startActivity(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + Integrations.cleanPhone(whoCall))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable ignored) { }
            } }));
            mcr.addView(chip("TEXT BACK", new Runnable() { public void run() {
                host.closeShade();
                Metro.toast(c, Integrations.chatJump(c, true, whoCall + " I'll call you right back."));
            } }));
            item.addView(mcr);
        }
        final String otp = OtpHelper.extract(i < Link.nTitle.length ? Link.nTitle[i] : "", i < Link.nText.length ? Link.nText[i] : "");
        if (otp != null) {
            LinearLayout or = new LinearLayout(c);
            or.setPadding(0, px(6), 0, px(2));
            or.addView(chip("COPY " + otp, new Runnable() { public void run() { OtpHelper.copySensitive(c, otp); } }));
            item.addView(or);
        }
        final String[] extLink = LinkExtract.find(i < Link.nTitle.length ? Link.nTitle[i] : "", i < Link.nText.length ? Link.nText[i] : "");
        if (extLink != null) {
            LinearLayout lr = new LinearLayout(c);
            lr.setPadding(0, px(6), 0, px(2));
            lr.addView(chip(extLink[0], new Runnable() { public void run() {
                host.closeShade();
                try { c.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(extLink[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable ignored) { }
            } }));
            item.addView(lr);
        }
        final Object[] qd = i < Link.nText.length ? Quadrate.find(c, (i < Link.nTitle.length ? Link.nTitle[i] : "") + "\n" + Link.nText[i]) : null;
        if (qd != null) {                                          // a Mannheim Quadrate address: the map, or buzz guidance there
            LinearLayout qr = new LinearLayout(c);
            qr.setPadding(0, px(6), 0, px(2));
            qr.addView(chip(qd[0] + " \u00b7 MAP", new Runnable() { public void run() {
                try { c.startActivity(Quadrate.mapIntent(qd).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { Metro.toast(c, "No maps app"); } } }));
            TextView bz = chip("BUZZ ME THERE", new Runnable() { public void run() { Buzz.start(c, (Double) qd[1], (Double) qd[2], (String) qd[0]); Metro.toast(c, "Buzzing you to " + qd[0]); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.leftMargin = px(6);
            qr.addView(bz, lp);
            item.addView(qr);
        }
        if (i < Link.nReply.length && Link.nReply[i]) item.addView(replyRow(i));
        if (i < Link.nActT.length && Link.nActT[i].length > 0) {     // the app's own buttons: pause the VPN, close incognito tabs, mark as read
            LinearLayout acts = new LinearLayout(c);
            acts.setPadding(0, px(6), 0, px(2));
            for (int k = 0; k < Link.nActT[i].length; k++) {
                final PendingIntent api = k < Link.nActI[i].length ? Link.nActI[i][k] : null;
                if (api == null) continue;
                final boolean read = markRead(Link.nActT[i][k]);
                final String rkey = i < Link.nKey.length ? Link.nKey[i] : null;
                TextView b = ctv(Link.nActT[i][k].toUpperCase(Locale.getDefault()), 10, Metro.ACCENT, mono);
                b.setLetterSpacing(0.08f);
                b.setSingleLine(true); Metro.shrinkable(b); b.setEllipsize(TextUtils.TruncateAt.END);
                b.setGravity(Gravity.CENTER);
                b.setPadding(px(10), px(7), px(12), px(7));
                b.setBackground(new Glass.Cut(0, LINE, px(6), Math.max(1, px(1)), 0, 0, 0));
                b.setContentDescription(Link.nActT[i][k]);
                b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    MetroFx.both(v, MetroFx.TICK);
                    boolean act = false;
                    if (android.os.Build.VERSION.SDK_INT >= 31) act = api.isActivity();
                    try { Shade.sendPending(c, api); } catch (Throwable t) { Metro.toast(c, "That button no longer works"); }
                    if (read && rkey != null) v.postDelayed(new Runnable() { public void run() { Link.send(c, "dismiss", rkey, 0); refillSoon(); } }, 700);   // read: gone, as One UI does (some apps only update theirs)
                    if (act) host.closeShade(); else refillSoon();   // a screen of its own: the panel steps aside
                } });
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(32));
                bl.rightMargin = px(6);
                acts.addView(b, bl);
            }
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(acts);
            item.addView(hs);
        }
        // the fixer's "take the job / decline" shows only while the card is dragged, drawn over it, so a card is no
        // taller for it (a line under every card said the same thing)
        final SwipeHint hint = fixer ? new SwipeHint(mono, px(10)) : null;
        if (hint != null) item.setForeground(hint);
        item.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            PendingIntent pi = i < Link.nIntent.length ? Link.nIntent[i] : null;
            try {
                if (pi != null || Shade.clear(i)) Shade.open(c, Shade.pkg(i), Shade.clear(i), pi);
                else c.startActivity(c.getPackageManager().getLaunchIntentForPackage(Link.nPkg[i]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                Learn.noteOpen(c, Link.nPkg[i], i < Link.nWhen.length ? Link.nWhen[i] : System.currentTimeMillis());
                Habits.learnWords(c, Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i), true);
                if (i < Link.nClear.length && Link.nClear[i]) Link.send(c, "dismiss", Link.nKey[i], 0);
                host.closeShade();
            } catch (Throwable ignored) { }
        } });
        final boolean clearable = i < Link.nClear.length && Link.nClear[i];
        final LinearLayout itemF = item;
        item.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {   // hold: later at a place, quiet or not
            if (itemF.getTag() != null) { itemF.removeView((View) itemF.getTag()); itemF.setTag(null); return true; }
            MetroFx.both(v, MetroFx.TICK);
            final String pk = i < Link.nPkg.length ? Link.nPkg[i] : "", key = i < Link.nKey.length ? Link.nKey[i] : null;
            LinearLayout row = new LinearLayout(c); row.setPadding(0, px(6), 0, px(2));
            ArrayList<String> places = new ArrayList<String>();
            for (String w : new String[]{"home", "work"}) if (Places.place(c, w) != null || Places.wifiOf(c, w) != null) places.add(w);
            for (Spots.Spot s0 : Spots.all(c)) if (!places.contains(s0.name)) places.add(s0.name);
            for (final Object[] tm : Later.times(java.util.Calendar.getInstance())) row.addView(chip("\u23F1 " + tm[0], new Runnable() { public void run() {   // reply later: snoozed till then
                if (Later.snooze(c, i, (Integer) tm[1])) Metro.toast(c, "Back at " + Day.hm(System.currentTimeMillis() + (Integer) tm[1] * 60000L));
                refillSoon();
            } }));
            for (final String pl : places) row.addView(chip("@" + pl.toUpperCase(Locale.getDefault()), new Runnable() { public void run() {
                Later.add(c, pl, pk, i < Link.nApp.length ? Link.nApp[i] : "", Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                if (clearable && key != null) Link.send(c, "dismiss", key, 0);
                Metro.toast(c, "Back when you arrive at " + pl);
                refillSoon();
            } }));
            if (Ask.on(c)) row.addView(chip("EXPLAIN", new Runnable() { public void run() {   // translate and explain it, on this phone
                final String txt = (Moments.str(Link.nTitle, i) + "\n" + Moments.str(Link.nText, i)).trim();
                host.closeShade();
                UnlockAct.run(c, new Runnable() { public void run() { c.startActivity(AskAct.open(c, "explain", txt)); } });
            } }));
            final String noteTxt = (Moments.str(Link.nTitle, i) + "\n" + Moments.str(Link.nText, i)).trim();
            if (!noteTxt.isEmpty()) {
                row.addView(chip("CLAUDE", new Runnable() { public void run() {
                    host.closeShade();
                    Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", noteTxt));
                } }));
                row.addView(chip("GEMINI", new Runnable() { public void run() {
                    host.closeShade();
                    Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_GEMINI, "Gemini", noteTxt));
                } }));
                if (Vault.on(c)) row.addView(chip("DAILY", new Runnable() { public void run() {
                    Metro.toast(c, Integrations.appendDaily(c, noteTxt));
                } }));
            }
            final String vipWho = Moments.str(Link.nTitle, i);
            if (!vipWho.isEmpty()) {
                final boolean wasVip = Vip.is(c, vipWho);
                row.addView(chip(wasVip ? "UN-VIP" : "VIP", new Runnable() { public void run() {
                    boolean nowV = Vip.toggle(c, vipWho);
                    Metro.toast(c, nowV ? "Pinned as VIP: " + vipWho : "Removed VIP: " + vipWho);
                    refillSoon();
                } }));
            }
            final String mKey = pk + "|" + Moments.str(Link.nTitle, i);
            row.addView(chip("AT HOME", new Runnable() { public void run() {
                PlaceSnooze.snooze(c, "Home", key, Moments.str(Link.nApp, i), Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                Metro.toast(c, "Snoozed until you arrive at Home");
                refillSoon();
            } }));
            row.addView(chip("AT WORK", new Runnable() { public void run() {
                PlaceSnooze.snooze(c, "Work", key, Moments.str(Link.nApp, i), Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                Metro.toast(c, "Snoozed until you arrive at Work");
                refillSoon();
            } }));
            row.addView(chip("MUTE 1H", new Runnable() { public void run() {
                Integrations.muteThread(c, mKey, 60 * 60000L);
                if (clearable && key != null) Link.send(c, "dismiss", key, 0);
                Metro.toast(c, "Muted thread for 1 hour");
                refillSoon();
            } }));
            if (!clearable && Priv.ready() && !pk.isEmpty() && !pk.equals(c.getPackageName()) && !pk.startsWith("com.android.") && !pk.equals("android") && pk.matches("[A-Za-z0-9_.]+"))   // stuck: an app's "ongoing" one left behind (F-Droid's finished repo update, a task that never ended)
                row.addView(chip("STOP APP", new Runnable() { public void run() {
                    Priv.runAsync("am force-stop " + pk, null);       // stopping the app takes its notifications with it; it starts normally next time
                    Metro.toast(c, "Stopped " + (i < Link.nApp.length ? Link.nApp[i] : pk) + ": its stuck notification is gone");
                    refillSoon();
                } }));
            if (!pk.isEmpty()) {
                final boolean sl = ShadeExtras.isSilentLog(c, pk);
                row.addView(chip(sl ? "UNSILENCE" : "SILENT-LOG", new Runnable() { public void run() {
                    boolean nowOn = ShadeExtras.toggleSilentLog(c, pk);
                    Metro.toast(c, nowOn ? "Silent-Log on: no buzz/pop-up, kept in shade & history" : "Silent-Log off for " + pk);
                    refillSoon();
                } }));
            }
            final boolean q = Learn.quietSender(c, pk);
            row.addView(chip(q ? "NOT QUIET" : "QUIET", new Runnable() { public void run() {
                Learn.setQuiet(c, pk, !q);
                Metro.toast(c, q ? "This app's notifications arrive as usual again" : "This app's notifications arrive quietly: no pop-up, in the lock digest");
                refillSoon();
            } }));
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false); hs.addView(row);
            itemF.addView(hs); itemF.setTag(hs);
            return true;
        } });
        item.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; boolean drag, edge, crossed;
            final int slop = ViewConfiguration.get(c).getScaledTouchSlop();
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX(); y0 = e.getRawY(); drag = false; crossed = false;
                        edge = PageSwipe.isEdge(x0, c.getResources().getDisplayMetrics().widthPixels, dp);
                        return false;
                    case MotionEvent.ACTION_MOVE: {
                        if (edge) return false;
                        float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                        if (!drag && (clearable || (fixer && dx > 0)) && Math.abs(dx) > slop && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                            drag = true; v.getParent().requestDisallowInterceptTouchEvent(true); v.setPressed(false);
                        }
                        if (drag) {
                            if (fixer && !clearable) dx = Math.max(0, dx);
                            v.setTranslationX(dx); v.setAlpha(1 - Math.min(1f, Math.abs(dx) / Math.max(1f, v.getWidth())) * (fixer ? 0.5f : 1f));
                            boolean nowCross = Math.abs(dx) >= v.getWidth() * PageSwipe.DISMISS_FRAC;
                            if (nowCross != crossed) { crossed = nowCross; MetroFx.haptic(v, MetroFx.TICK); }
                            if (fixer) {                            // green for taking the gig, red for turning it down
                                int a = Math.min(0x40, Math.round(Math.abs(dx) / Math.max(1f, v.getWidth()) * 0x80));
                                v.setBackgroundColor((a << 24) | (dx > 0 ? 0x9ECE6A : 0xF7768E));
                                hint.set(dx > 0 ? "\u2192 TAKE THE JOB" : clearable ? "\u2190 DECLINE" : null, dx > 0 ? 0xFF9ECE6A : 0xFFF7768E);
                            }
                            return true;
                        }
                        return false;
                    }
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        if (!drag) return false;
                        float dx = e.getRawX() - x0;
                        if (e.getActionMasked() == MotionEvent.ACTION_UP && fixer && dx > v.getWidth() * PageSwipe.DISMISS_FRAC) {
                            v.animate().translationX(v.getWidth()).alpha(0).setDuration(140).start();
                            MetroFx.both(v, MetroFx.TICK);
                            v.performClick();                       // take the job: open it
                        } else if (e.getActionMasked() == MotionEvent.ACTION_UP && clearable && Math.abs(dx) > v.getWidth() * PageSwipe.DISMISS_FRAC) {
                            String dKey = i < Link.nKey.length ? Link.nKey[i] : null;
                            String dPkg = i < Link.nPkg.length ? Link.nPkg[i] : null;
                            String dWords = Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i);
                            v.animate().translationX(Math.signum(dx) * v.getWidth()).alpha(0).setDuration(140).start();
                            if (dKey != null) Link.send(c, "dismiss", dKey, 0);
                            Learn.noteDismiss(c, dPkg);
                            Habits.learnWords(c, dWords, false);
                        } else {
                            v.animate().translationX(0).alpha(1).setDuration(140).start();
                            if (fixer) { v.setBackgroundColor(0); hint.set(null, 0); }
                        }
                        drag = false; crossed = false;
                        return true;
                    }
                }
                return false;
            }
        });
        return outer;
    }
}
