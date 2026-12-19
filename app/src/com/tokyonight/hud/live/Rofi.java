package com.tokyonight.hud.live;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/**
 * Rofi-style launcher pop-up: a frosted-glass prompt over the HUD with up to eight live results.
 *   empty            -> most-used apps
 *   text             -> apps by name
 *   = expr / arithmetic -> calculator (result copied on Enter)
 *   $ command        -> runs in Termux, output shown in the pop-up
 * Plain text also finds app shortcuts and Android settings pages, after the apps.
 * Enter or a tap runs the highlighted (top) row; with no match, Enter searches the web.
 * Opened by the launcher gesture set to the command line.
 */
final class Rofi {
    static final int MAX = 8;

    /** rows other than apps, commands and contacts */
    static final class Row {
        static final int CALC = 0, TERM = 1, SETTING = 2, SHORTCUT = 3, INFO = 4, ALLOW_TERMUX = 5, SNIPPET = 6, WEB = 7, CONTACT = 8, EVENT = 9, CONVERT = 10, PAGE = 11, ACTION = 12;
        final int kind; final String label, sub, arg; final Object ref;
        Row(int kind, String label, String sub, String arg, Object ref) { this.kind = kind; this.label = label; this.sub = sub; this.arg = arg; this.ref = ref; }
    }

    /** Android settings pages reachable by name */
    static final String[][] SETTINGS = {
            {"Wi-Fi settings", android.provider.Settings.ACTION_WIFI_SETTINGS}, {"Bluetooth settings", android.provider.Settings.ACTION_BLUETOOTH_SETTINGS},
            {"Mobile network", android.provider.Settings.ACTION_DATA_ROAMING_SETTINGS}, {"Display", android.provider.Settings.ACTION_DISPLAY_SETTINGS},
            {"Sound", android.provider.Settings.ACTION_SOUND_SETTINGS}, {"Battery", Intent.ACTION_POWER_USAGE_SUMMARY},
            {"Apps", android.provider.Settings.ACTION_APPLICATION_SETTINGS}, {"Storage", android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS},
            {"Location", android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS}, {"Security", android.provider.Settings.ACTION_SECURITY_SETTINGS},
            {"Privacy", "android.settings.PRIVACY_SETTINGS"}, {"Notifications", "android.settings.NOTIFICATION_SETTINGS"},
            {"Accessibility", android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS}, {"Date & time", android.provider.Settings.ACTION_DATE_SETTINGS},
            {"Language & keyboard", android.provider.Settings.ACTION_LOCALE_SETTINGS}, {"Developer options", android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS},
            {"About phone", android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS}, {"NFC", android.provider.Settings.ACTION_NFC_SETTINGS},
            {"Hotspot & tethering", "android.settings.TETHER_SETTINGS"}, {"VPN", "android.settings.VPN_SETTINGS"},
            {"Default apps", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"}, {"Do not disturb", "android.settings.ZEN_MODE_SETTINGS"},
            {"Wallpaper", Intent.ACTION_SET_WALLPAPER}, {"Accounts", android.provider.Settings.ACTION_SYNC_SETTINGS},
            {"Data usage", "android.settings.DATA_USAGE_SETTINGS"}, {"Night light", "android.settings.NIGHT_DISPLAY_SETTINGS"},
    };

    java.util.List<Object[]> shortcuts;                            // loaded on the first plain-text query
    ArrayList<String> termOut;                                     // last "$" output, shown until the line changes
    String termFor;

    final HudLauncher l;
    final Glass g;
    final Dialog d;
    final EditText in;
    final LinearLayout res;
    final ArrayList<Object> rows = new ArrayList<Object>();

    Rofi(HudLauncher launcher, String initial) {
        l = launcher;
        g = l.glass();
        LinearLayout box = new LinearLayout(l);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout prompt = new LinearLayout(l);
        prompt.setGravity(Gravity.CENTER_VERTICAL);
        prompt.setPadding(g.px(18), g.px(4), g.px(18), g.px(6));
        TextView ps = g.text("❯", 18, g.ok);
        ps.setPadding(0, 0, g.px(10), 0);
        prompt.addView(ps);
        in = new EditText(l);
        in.setTypeface(l.mono); in.setTextColor(g.fg); in.setHintTextColor(g.dim);
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        in.setHint("run · > for commands");
        in.setSingleLine(true); Metro.shrinkable(in);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_FILTER);
        in.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        in.setBackground(null);
        in.setPadding(0, g.px(8), 0, g.px(8));
        prompt.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView clr = g.text("\u00d7", 18, g.dim);
        clr.setGravity(Gravity.CENTER);
        clr.setPadding(g.px(10), g.px(4), g.px(4), g.px(4));
        clr.setVisibility(View.GONE);
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { in.setText(""); in.requestFocus(); } });
        prompt.addView(clr);
        box.addView(prompt);
        View rule = new View(l); rule.setBackgroundColor(g.rule);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, g.px(0.75f)));
        rl.setMargins(g.px(18), 0, g.px(18), g.px(4));
        box.addView(rule, rl);
        res = new LinearLayout(l);
        res.setOrientation(LinearLayout.VERTICAL);
        res.setPadding(g.px(8), 0, g.px(8), 0);
        android.widget.ScrollView sv = new android.widget.ScrollView(l) {
            @Override protected void onMeasure(int w, int h) {
                int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.42f);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(res);
        box.addView(sv);

        d = g.sheet("cmd://palette", box, null, null);
        if (d.getWindow() != null) {
            WindowManager.LayoutParams lp = d.getWindow().getAttributes();
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;   // high on the screen, clear of the keyboard
            lp.y = Math.round(l.getResources().getDisplayMetrics().heightPixels * 0.12f);
            d.getWindow().setAttributes(lp);
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        }
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface x) { if (l.rofi == Rofi.this) l.rofi = null; }
        });

        in.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { clr.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE); refresh(); }
        });
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
                if (ev != null && ev.getAction() != KeyEvent.ACTION_DOWN) return true;
                if (!rows.isEmpty()) pick(rows.get(0));
                return true;
            }
        });
        in.setText(initial);
        in.setSelection(in.length());
    }

    void show() {
        l.rofi = this;
        d.show();
        in.requestFocus();
        refresh();
    }

    String raw() { return in.getText().toString(); }

    /** run the "$ command" line straight away (from the drawer's search field) */
    void runTerm() {
        for (Object o : rows) if (o instanceof Row && ((Row) o).kind == Row.TERM) { pickRow((Row) o); return; }
    }

    void refresh() {
        rows.clear();
        String raw = raw().trim();
        if (termOut != null && !raw.equals(termFor)) termOut = null;
        if (raw.startsWith("$")) { term(raw.substring(1).trim()); render(); return; }
        if (raw.startsWith("=")) { calc(raw.substring(1), true); render(); return; }
        if (Calc.looksLike(raw)) calc(raw, false);
        String q = HudLauncher.norm(raw);
        apps(q);
        for (Row x : Search.rows(l, raw, false, new Runnable() { public void run() {   // one search: contacts, events, units, money, pages
            in.post(new Runnable() { public void run() { if (d.isShowing()) refresh(); } }); } })) {
            if (rows.size() >= MAX - 1) break;
            if (x.kind != Row.CALC) rows.add(x);                     // the calculator row is already there
        }
        if (!q.isEmpty()) more(q);
        if (!raw.isEmpty() && rows.size() < MAX) rows.add(new Row(Row.WEB, "search the web", raw, raw, null));
        render();
    }

    void calc(String expr, boolean explicit) {
        try {
            String v = Calc.format(Calc.eval(expr));
            rows.add(new Row(Row.CALC, "= " + v, "enter copies", v, null));
        } catch (Exception e) {
            if (explicit) rows.add(new Row(Row.INFO, expr.trim().isEmpty() ? "= expression, e.g. = 2*pi*4" : "= ?", e.getMessage(), null, null));
        }
    }

    void term(String cmd) {
        if (!Termux.installed(l)) { rows.add(new Row(Row.INFO, "Termux isn't installed", "F-Droid or GitHub build", null, null)); return; }
        if (!Termux.allowed(l)) { rows.add(new Row(Row.ALLOW_TERMUX, "\u203A allow running Termux commands", null, null, null)); return; }
        String[] exact = TermuxKit.byName(cmd);
        if (!cmd.isEmpty()) {
            if (exact != null && !"session".equals(exact[3]) && !exact[2].isEmpty()) rows.add(new Row(Row.TERM, "$ " + cmd, exact[1] + " \u00b7 enter runs it", exact[2], null));
            else if (exact == null) rows.add(new Row(Row.TERM, "$ " + cmd, "enter runs in Termux", cmd, null));
        }
        for (String[] sn : TermuxKit.SNIPPETS) {                    // ready-made: weather, ip, speed, fortune, breach, matrix...
            if (rows.size() >= MAX) break;
            if (cmd.isEmpty() || (sn[0].startsWith(cmd) && (exact == null || "session".equals(sn[3]) || sn[2].isEmpty() || sn != exact)))
                rows.add(new Row(Row.SNIPPET, "$ " + sn[0], sn[1] + ("session".equals(sn[3]) ? " \u00b7 opens Termux" : ""), sn[0], null));
        }
    }

    /** app shortcuts and settings pages after the apps, up to MAX rows in all */
    void more(String q) {
        if (shortcuts == null) shortcuts = l.allShortcuts();
        final ArrayList<Object[]> sc = new ArrayList<Object[]>();
        for (Object[] s : shortcuts) {
            int a = HudLauncher.score((String) s[0], q), b = HudLauncher.score(s[2] + " " + s[0], q);
            int best = Math.max(a, b);
            if (best >= 2) sc.add(new Object[]{best, s});
        }
        Collections.sort(sc, new Comparator<Object[]>() { public int compare(Object[] x, Object[] y) { return (Integer) y[0] - (Integer) x[0]; } });
        for (int k = 0; k < sc.size() && rows.size() < MAX - 1; k++) {
            Object[] s = (Object[]) sc.get(k)[1];
            rows.add(new Row(Row.SHORTCUT, (String) s[0], (String) s[2], null, s[1]));
        }
        for (String[] st : SETTINGS) {
            if (rows.size() >= MAX) break;
            if (HudLauncher.score(st[0], q) >= 2) rows.add(new Row(Row.SETTING, st[0], "settings", st[1], null));
        }
    }

    void apps(String q) {
        final long now = System.currentTimeMillis();
        ArrayList<HudLauncher.App> m = new ArrayList<HudLauncher.App>();
        final java.util.HashMap<HudLauncher.App, Integer> sc = new java.util.HashMap<HudLauncher.App, Integer>();
        for (HudLauncher.App a : l.apps) {
            if (l.hidden(a)) continue;
            int s = q.isEmpty() ? (a.now(now) > 0.05f ? 1 : 0) : HudLauncher.score(a.label, q);
            if (s > 0) { m.add(a); sc.put(a, s); }
        }
        Collections.sort(m, new Comparator<HudLauncher.App>() {
            public int compare(HudLauncher.App x, HudLauncher.App y) {
                int c = sc.get(y) - sc.get(x);
                return c != 0 ? c : Float.compare(y.now(now), x.now(now));
            }
        });
        rows.addAll(m.subList(0, Math.min(q.isEmpty() ? MAX : 5, m.size())));
    }

    void render() {
        res.removeAllViews();
        if (termOut != null) {
            for (String line : termOut) {
                TextView t = g.text(line, 12, line.startsWith("!") ? 0xFFF7768E : g.fg);
                t.setPadding(g.px(14), 0, g.px(14), 0);
                t.setTextIsSelectable(true);
                res.addView(t);
            }
            res.addView(spacer());
            return;
        }
        if (rows.isEmpty()) {
            String raw = raw().trim();
            TextView t = g.text("no recent apps yet", 13, g.dim);
            t.setPadding(g.px(14), g.px(12), g.px(14), g.px(14));
            res.addView(t);
            return;
        }
        for (int i = 0; i < rows.size(); i++) {
            final Object o = rows.get(i);
            TextView t = g.text(label(o, i == 0), 16, i == 0 ? g.accent : g.fg);
            t.setSingleLine(true); Metro.shrinkable(t); t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(g.px(14), g.px(11), g.px(14), g.px(11));
            t.setMinHeight(g.px(44)); t.setGravity(Gravity.CENTER_VERTICAL);
            t.setBackground(i == 0 ? g.selBg() : g.pressBg(0));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pick(o); } });
            res.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        res.addView(spacer());
    }

    View spacer() { View v = new View(l); v.setMinimumHeight(g.px(6)); return v; }

    CharSequence label(Object o, boolean top) {
        if (o instanceof Row) {
            Row r = (Row) o;
            String tag; int tCol;
            switch (r.kind) {
                case Row.CALC: case Row.CONVERT: tag = "CALC "; tCol = HomeData.VIOLET; break;
                case Row.TERM: case Row.SNIPPET: case Row.ALLOW_TERMUX: tag = "CMD  "; tCol = HomeData.GREEN; break;
                case Row.SETTING: tag = "SET  "; tCol = HomeData.YELLOW; break;
                case Row.SHORTCUT: tag = "CUT  "; tCol = HomeData.CYAN; break;
                case Row.WEB: tag = "WEB  "; tCol = HomeData.BLUE; break;
                case Row.CONTACT: tag = "WHO  "; tCol = HomeData.VIOLET; break;
                case Row.EVENT: tag = "CAL  "; tCol = HomeData.ORANGE; break;
                case Row.PAGE: tag = "PAGE "; tCol = HomeData.CYAN; break;
                case Row.ACTION: tag = "ACT  "; tCol = HomeData.GREEN; break;
                default: tag = "INFO "; tCol = g.dim; break;
            }
            String tail = r.sub == null ? "" : "   " + r.sub;
            android.text.SpannableString ss = new android.text.SpannableString(tag + r.label + tail);
            ss.setSpan(new android.text.style.ForegroundColorSpan(tCol), 0, tag.length(), 0);
            ss.setSpan(new android.text.style.RelativeSizeSpan(0.76f), 0, tag.length(), 0);
            if (!tail.isEmpty()) {
                int s0 = tag.length() + r.label.length();
                ss.setSpan(new android.text.style.ForegroundColorSpan(g.dim), s0, ss.length(), 0);
                ss.setSpan(new android.text.style.RelativeSizeSpan(0.8f), s0, ss.length(), 0);
            }
            return ss;
        }
        if (o instanceof HudLauncher.App) {
            String tag = "APP  ", nm = ((HudLauncher.App) o).label;
            android.text.SpannableString ss = new android.text.SpannableString(tag + nm);
            ss.setSpan(new android.text.style.ForegroundColorSpan(HomeData.CYAN), 0, tag.length(), 0);
            ss.setSpan(new android.text.style.RelativeSizeSpan(0.76f), 0, tag.length(), 0);
            return ss;
        }
        return String.valueOf(o);
    }

    void pickRow(final Row r) {
        switch (r.kind) {
            case Row.CALC:
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) l.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("result", r.arg));
                    l.toast("Copied " + r.arg);
                } catch (Throwable ignored) { }
                d.dismiss();
                return;
            case Row.SNIPPET: {
                String[] sn = TermuxKit.byName(r.arg);
                if (sn == null) return;
                if ("session".equals(sn[3])) { try { TermuxKit.run(l, sn, null); } catch (Throwable t) { l.toast("Termux refused: allow-external-apps"); } d.dismiss(); return; }
                if (sn[2].isEmpty()) { d.dismiss(); TermuxKit.runAndShow(l, sn); return; }   // "scripts": install the starter scripts
                in.setText("$ " + sn[0]); in.setSelection(in.getText().length());
                refresh(); runTerm();
                return;
            }
            case Row.TERM: {
                final String line = raw().trim();
                termFor = line;
                termOut = new ArrayList<String>();
                termOut.add("running\u2026");
                render();
                try {
                    Termux.run(l, r.arg, new Termux.Result() {
                        public void on(String out, String err, int exit, String msg) {
                            termFor = line;
                            termOut = new ArrayList<String>();
                            if (msg != null) termOut.add("! " + msg);
                            for (String s : (out + (err.isEmpty() ? "" : "\n" + err)).split("\n")) if (termOut.size() < 200) termOut.add(s);
                            while (!termOut.isEmpty() && termOut.get(termOut.size() - 1).isEmpty()) termOut.remove(termOut.size() - 1);
                            termOut.add("[exit " + exit + "]");
                            if (d.isShowing()) render();
                        }
                    });
                } catch (Throwable t) {
                    termOut = new ArrayList<String>();
                    termOut.add("! Termux refused the command.");
                    termOut.add("! " + Termux.SETUP);
                    render();
                }
                return;
            }
            case Row.ALLOW_TERMUX: l.requestPermissions(new String[]{Termux.PERM}, HudLauncher.RC_TERMUX); return;
            case Row.SETTING:
                d.dismiss();
                try { l.startActivity(new Intent(r.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception e) { try { l.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { } }
                return;
            case Row.SHORTCUT: d.dismiss(); l.startShortcut(r.ref); return;
            case Row.CONTACT: case Row.EVENT: case Row.CONVERT: case Row.PAGE: case Row.ACTION:
                d.dismiss(); Search.run(l, r); return;
            case Row.WEB:
                d.dismiss();
                try { l.startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, r.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
                return;
            default:
        }
    }

    void pick(Object o) {
        if (o instanceof Row) { pickRow((Row) o); return; }
        if (o instanceof HudLauncher.App) { d.dismiss(); l.launch((HudLauncher.App) o); }
    }
}
