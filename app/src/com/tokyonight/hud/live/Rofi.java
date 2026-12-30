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
 * The search bar: a line to type in at the foot of the home, just above the keyboard, and nothing else until something is typed. What is
 * found hangs off the thread over it, the best next to the bar.
 *   text                 apps by name, people, events, pages, shortcuts, Android's settings, the web
 *   file x               files by name
 *   hidden               the apps you hid; held, one can be shown again
 *   = expr / arithmetic  calculator (result copied on Enter)
 *   $ command            runs in Termux, output shown over the bar
 * Enter or a tap runs the best one. Under it stands what can be done with it at once (Ways); held, another one shows its own. Rofi is what it began as, a launcher of that name.
 */
final class Rofi {
    static final int MAX = 8;

    /** rows other than apps, commands and contacts */
    static final class Row {
        static final int CALC = 0, TERM = 1, SETTING = 2, SHORTCUT = 3, INFO = 4, ALLOW_TERMUX = 5, SNIPPET = 6, WEB = 7, CONTACT = 8, EVENT = 9, CONVERT = 10, PAGE = 11, ACTION = 12, FILE = 13, FILES = 14;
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

    private volatile java.util.List<Object[]> shortcuts;           // loaded on the first plain-text query, by the worker
    ArrayList<String> termOut;                                     // last "$" output, shown until the line changes
    String termFor;

    final HudLauncher l;
    private final float dp;
    final Dialog d;
    final EditText in;
    final LinearLayout res;
    final ArrayList<Object> rows = new ArrayList<Object>();

    Rofi(HudLauncher launcher, String initial) {
        l = launcher; dp = l.getResources().getDisplayMetrics().density; MetroShade.fonts(l);
        android.widget.FrameLayout all = new android.widget.FrameLayout(l); all.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); } });
        res = new LinearLayout(l); res.setOrientation(LinearLayout.VERTICAL);
        final android.widget.ScrollView sv = new android.widget.ScrollView(l); sv.setVerticalScrollBarEnabled(false); sv.addView(res);
        // the best in sight
        res.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int a, int b, int c, int e, int a0, int b0, int c0, int e0) {
                if (e != e0) sv.post(new Runnable() { public void run() { sv.scrollTo(0, res.getHeight()); } });
            }
        });
        final Threaded box = new Threaded(l); box.setBackgroundColor(0xFF000000); box.setClickable(true); box.setPadding(px(LEFT), px(10), px(20), px(10));
        box.beside = new Threaded.Beside() { public void read(DayThread.Marks m) {   // a leaf to each thing found
            if (termOut != null || rows.isEmpty()) return;
            DayThread.Tree t = new DayThread.Tree(0, 30 * dp, (LEFT - 8) * dp, Metro.SUB); t.top = sv.getTop(); t.foot = sv.getBottom();
            for (int i = 0; i < res.getChildCount(); i++) {
                View v = res.getChildAt(i);
                if (v.getHeight() > 0 && "leaf".equals(v.getTag())) t.at.add(sv.getTop() + (v.getTop() + v.getBottom()) / 2f - sv.getScrollY());
            }
            if (t.at.isEmpty()) return; t.from = t.at.get(0) - 20 * dp; m.trees.add(t);
        } };
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));   // (it gives way to the bar when there is little room)
        in = new EditText(l);
        in.setTypeface(MetroShade.light); in.setTextColor(Metro.TEXT); in.setHintTextColor(Metro.DIM);
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        in.setHint("search");
        in.setSingleLine(true); Metro.shrinkable(in);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_FILTER);
        in.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        in.setBackground(new Motion.Rule(Metro.ACCENT, Math.max(1, px(1)))); in.setPadding(0, px(8), 0, px(8)); in.setMinHeight(px(52));
        box.addView(in, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        all.addView(box, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        d = new Dialog(l, android.R.style.Theme_Translucent_NoTitleBar); d.setContentView(all); android.view.Window w = d.getWindow();
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.7f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (android.os.Build.VERSION.SDK_INT >= 30) {              // the bar's black goes down behind the gesture bar, the bar itself stands on the keyboard
            w.setDecorFitsSystemWindows(false);
            all.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() { public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets i) {
                android.graphics.Insets b = i.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.ime());
                v.setPadding(0, b.top, 0, 0);
                box.setPadding(px(LEFT), px(10), px(20), px(10) + b.bottom);
                return i;
            } });
        }
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface x) { if (l.rofi == Rofi.this) l.rofi = null; l.splitFrom = null; }
        });

        in.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { refresh(); }
        });
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
                if (ev != null && ev.getAction() != KeyEvent.ACTION_DOWN) return true;
                enter();
                return true;
            }
        });
        in.setText(initial);
        in.setSelection(in.length());
    }

    private static final int LEFT = 60;                            // dp: the names' left edge, the room of the thread and its leaves
    private int px(float v) { return Math.round(v * dp); }

    /** for picking the app to open beside this one */
    Rofi beside(String app) { in.setHint("beside " + app); return this; }

    void show() {
        l.rofi = this;
        d.show();
        in.requestFocus();
        if (!Keep.out(l, "ahead")) ahead = Wont.ahead(l);
        if (!ahead.isEmpty()) Keep.shown(l, "ahead");
        refresh(); gather();
    }

    String raw() { return in.getText().toString(); }

    void runTerm() {
        for (Object o : rows) if (o instanceof Row && ((Row) o).kind == Row.TERM) { pickRow((Row) o); return; }
    }

    /** something that takes a moment has arrived */
    private final Runnable again = new Runnable() { public void run() { in.post(new Runnable() { public void run() { askedFor = null; if (d.isShowing()) refresh(); } }); } };
    private final Runnable filesCame = new Runnable() { public void run() { in.post(new Runnable() { public void run() { if (d.isShowing()) refresh(); } }); } };
    // what the phone takes its time to read (people, events, shortcuts, what can be done with one) is read by a worker; the apps stand at once
    private final Bg.Newest looking = new Bg.Newest("tnhud-search"), asking = new Bg.Newest("tnhud-ways");
    private String askedFor, foundFor, enterFor; private ArrayList<Row> found = new ArrayList<Row>(), further = new ArrayList<Row>();

    private void look(final String raw, final String q) {
        if (raw.equals(askedFor)) return; askedFor = raw;
        final ArrayList<HudLauncher.App> A = shortcuts == null ? new ArrayList<HudLauncher.App>(l.apps) : null;
        looking.ask(new Runnable() { public void run() {
            if (shortcuts == null && A != null) shortcuts = l.allShortcuts(A);
            final ArrayList<Row> f = Search.rows(l, raw, false, again), m = q.isEmpty() ? new ArrayList<Row>() : more(q);
            in.post(new Runnable() { public void run() {
                if (!raw.equals(raw().trim())) return;
                found = f; further = m; foundFor = raw;
                if (!d.isShowing()) return;
                refresh();
                if (raw.equals(enterFor)) { enterFor = null; if (!rows.isEmpty()) pick(rows.get(0)); }
            } });
        } });
    }
    /** those found for the letters before that still fit, until the new ones are read (pure) */
    static ArrayList<Row> still(ArrayList<Row> had, String raw) {
        ArrayList<Row> r = new ArrayList<Row>(); String w = raw.toLowerCase(java.util.Locale.ROOT);
        for (Row x : had) if ((x.kind == Row.CONTACT || x.kind == Row.EVENT || x.kind == Row.PAGE || x.kind == Row.SHORTCUT || x.kind == Row.SETTING) && x.label != null && x.label.toLowerCase(java.util.Locale.ROOT).contains(w)) r.add(x);
        return r;
    }
    /** Enter: the best one; when no app fits and the rest is still being read, the best of that once it is there */
    private void enter() {
        String raw = raw().trim(); if (rows.isEmpty() || raw.isEmpty()) return; Object o = rows.get(0);
        boolean sure = o instanceof HudLauncher.App || o instanceof Row && ((Row) o).kind == Row.CALC || raw.startsWith("$") || raw.startsWith("=");
        String own = Found.lead(l, HudLauncher.norm(raw)); if (own != null && Found.at(rows, own) < 0) sure = false;                      // what you usually mean is still being read
        if (!sure && !raw.equals(foundFor)) { enterFor = raw; return; }
        pick(o);
    }
    // ---- nothing typed: three or four words that split everything on the phone (Halves)
    private static final int PART = 90, REST = 91, BACK = 92; private static final int[] HUES = {Metro.ACCENT, HomeData.VIOLET, HomeData.ORANGE, HomeData.GREEN};
    private static final java.util.HashMap<String, Integer> sorts = new java.util.HashMap<String, Integer>();                     // Android's sort of each app, asked once
    private ArrayList<Halves.Thing> every, left; private final ArrayList<Object[]> steps = new ArrayList<Object[]>(); private final ArrayList<String> path = new ArrayList<String>(); private ArrayList<Halves.Part> parts = new ArrayList<Halves.Part>();
    /** everything that can be found so, with how much it is wanted here and now; read by a worker as the bar comes up */
    private void gather() {
        if (l.splitFrom != null || !Prefs.of(l).getBoolean("sbHalves", true)) return;
        final ArrayList<HudLauncher.App> A = new ArrayList<HudLauncher.App>(l.apps); Bg.run(new Runnable() { public void run() {
            final ArrayList<Halves.Thing> T = new ArrayList<Halves.Thing>(); long now = System.currentTimeMillis(); android.content.SharedPreferences sp = Prefs.of(l);
            try {
                for (HudLauncher.App a : A) {
                    if (l.hidden(a) || a.cn == null) continue; String pkg = a.cn.getPackageName(); Integer s; synchronized (sorts) { s = sorts.get(pkg); } if (s == null) { try { s = l.getPackageManager().getApplicationInfo(pkg, 0).category; } catch (android.content.pm.PackageManager.NameNotFoundException e) { s = -1; } synchronized (sorts) { sorts.put(pkg, s); } }
                    T.add(new Halves.Thing(a.label, 0.1 + a.now(now) + 2 * Wont.wanted(l, Wont.key(a)), a, Halves.tags(a.label + " " + pkg.replace('.', ' '), s)));
                }
                for (Actions.A a : Actions.ALL) { Row r = new Row(Row.PAGE, a.title, a.sub, a.id, null); T.add(new Halves.Thing(a.title, 0.05 + Actions.use(sp, a.id) + 2 * Wont.wanted(l, Wont.key(r)), r, Halves.tags(a.title + " " + a.words, -1))); }
                for (String[] s : SETTINGS) { Row r = new Row(Row.SETTING, s[0], "settings", s[1], null); java.util.HashSet<String> t = Halves.tags(s[0], -1); t.clear(); t.add("switch"); T.add(new Halves.Thing(s[0], 0.05 + 2 * Wont.wanted(l, Wont.key(r)), r, t)); }
                ArrayList<Bonds.Who> W = new ArrayList<Bonds.Who>(); int today = Days.day(now); for (Bonds.Who w : Bonds.touch(l).values()) if (w.days.size() >= 3 || w.starred) W.add(w); final int from = today - 60;
                java.util.Collections.sort(W, new Comparator<Bonds.Who>() { public int compare(Bonds.Who x, Bonds.Who y) { return y.days.tailSet(from).size() - x.days.tailSet(from).size(); } });
                for (Bonds.Who w : W.subList(0, Math.min(15, W.size()))) { Row r = new Row(Row.CONTACT, w.name, "contact", android.provider.ContactsContract.Contacts.getLookupUri(0, w.key).toString(), null); T.add(new Halves.Thing(w.name, 0.1 + 0.05 * w.days.tailSet(from).size(), r, new java.util.HashSet<String>(java.util.Collections.singleton("reach")))); }
            } catch (RuntimeException e) { Incidents.fail(l, "find by words", e); }
            in.post(new Runnable() { public void run() { every = left = T; if (d.isShowing() && raw().trim().isEmpty()) refresh(); } });
        } });
    }
    private void halves() {
        if (left == null || left.isEmpty()) return; boolean few = left.size() <= Halves.FEW; parts = new ArrayList<Halves.Part>();
        if (!few) parts = Halves.split(left, new java.util.HashSet<String>(path));
        for (Halves.Thing t : Halves.best(left, few ? Halves.FEW : 3)) { String k = Found.key(t.what); boolean had = false; for (Object o : rows) had |= o == t.what || k != null && k.equals(Found.key(o)); if (!had && (few || t.worth > 0.3 && rows.size() < 3)) rows.add(t.what); }
        for (int i = 0; i < parts.size(); i++) rows.add(new Row(PART, Halves.name(parts.get(i).word), String.valueOf(parts.get(i).has.size()), null, parts.get(i)));
        if (!few && !Halves.others(left, parts).isEmpty()) rows.add(new Row(REST, "something else", null, null, null));
        if (!steps.isEmpty()) rows.add(new Row(BACK, "one step back", null, null, null));
    }
    /** a word tapped, or a way back; false: a thing itself */
    @SuppressWarnings("unchecked")
    private boolean split(Object o) {
        if (!(o instanceof Row) || ((Row) o).kind < PART) return false; Row r = (Row) o; MetroFx.both(res, MetroFx.TICK);
        if (r.kind == BACK) { Object[] s = steps.remove(steps.size() - 1); left = (ArrayList<Halves.Thing>) s[0]; while (path.size() > (Integer) s[1]) path.remove(path.size() - 1); }
        else { steps.add(new Object[]{left, path.size()}); if (r.kind == REST) { ArrayList<Halves.Thing> rest = Halves.others(left, parts); for (Halves.Part p : parts) path.add(p.word); left = rest; } else { Halves.Part p = (Halves.Part) r.ref; path.add(p.word); left = p.has; } }
        refresh(); return true;
    }

    private ArrayList<Object> ahead = new ArrayList<Object>();     // what you usually look for here, before anything is typed
    private Object held; private String heldFor = ""; private String waysOf = ""; private boolean waysRead; private Options.Opts ways = new Options.Opts();      // the one held; what can be done with the one that shows it

    void refresh() {
        rows.clear();
        String raw = raw().trim(); if (!raw.equals(heldFor)) { held = null; heldFor = raw; }
        if (termOut != null && !raw.equals(termFor)) termOut = null;
        if (raw.isEmpty()) { if (l.splitFrom == null && termOut == null) { if (steps.isEmpty()) rows.addAll(ahead); halves(); } render(); return; }
        if (!steps.isEmpty()) { steps.clear(); path.clear(); left = every; }
        if (raw.startsWith("$")) { term(raw.substring(1).trim()); render(); return; }
        if (raw.startsWith("=")) { calc(raw.substring(1), true); render(); return; }
        if (Calc.looksLike(raw)) calc(raw, false);
        String q = HudLauncher.norm(raw);
        apps(q);
        look(raw, q);
        boolean here = raw.equals(foundFor);
        for (Row x : here ? found : still(found, raw)) {   // one search: contacts, events, units, money, pages
            if (rows.size() >= MAX - 1) break;
            if (x.kind != Row.CALC) rows.add(x);                     // the calculator row is already there
        }
        for (Row x : here ? further : still(further, raw)) if (rows.size() < (x.kind == Row.SHORTCUT ? MAX - 1 : MAX)) rows.add(x);
        ArrayList<Row> fl = new ArrayList<Row>();
        boolean only = raw.toLowerCase(java.util.Locale.ROOT).startsWith("file ");
        Files.rows(l, raw, filesCame, fl);
        if (only) rows.clear();
        for (Row x : fl) if (rows.size() < MAX) rows.add(x);
        if (!raw.isEmpty() && rows.size() < MAX) rows.add(new Row(Row.WEB, "search the web", raw, raw, null));
        int own = Found.at(rows, Found.lead(l, q)); if (own > 0 && !(rows.get(0) instanceof Row && ((Row) rows.get(0)).kind == Row.CALC)) rows.add(0, rows.remove(own));      // what you mean by these letters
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

    /** app shortcuts and settings pages, which stand after the apps; on the worker */
    private ArrayList<Row> more(String q) {
        ArrayList<Row> rows = new ArrayList<Row>(); java.util.List<Object[]> shortcuts = this.shortcuts; if (shortcuts == null) return rows;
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
        return rows;
    }

    void apps(String q) {
        final long now = System.currentTimeMillis();
        ArrayList<HudLauncher.App> m = new ArrayList<HudLauncher.App>();
        final java.util.HashMap<HudLauncher.App, Integer> sc = new java.util.HashMap<HudLauncher.App, Integer>();
        for (HudLauncher.App a : l.apps) {
            boolean hid = l.hidden(a); if (hid != q.equals("hidden")) continue;
            int s = hid ? 1 : HudLauncher.score(a.label, q);
            if (s > 0) { m.add(a); sc.put(a, s); }
        }
        Collections.sort(m, new Comparator<HudLauncher.App>() {
            public int compare(HudLauncher.App x, HudLauncher.App y) {
                int c = sc.get(y) - sc.get(x);
                return c != 0 ? c : Float.compare(y.now(now), x.now(now));
            }
        });
        rows.addAll(m.subList(0, Math.min(q.equals("hidden") ? MAX : 5, m.size())));
    }

    void render() {
        res.removeAllViews();
        if (termOut != null) {
            for (String s : termOut) { TextView t = line(s, 13, s.startsWith("!") ? HomeData.RED : Metro.TEXT); t.setTypeface(MetroShade.mono(l)); t.setTextIsSelectable(true); res.addView(t); }
            return;
        }
        Object shows = held != null ? held : rows.isEmpty() ? null : rows.get(0);
        for (int i = rows.size() - 1; i >= 0; i--) {              // the best stands next to the bar
            final Object o = rows.get(i);
            final boolean word = o instanceof Row && ((Row) o).kind == PART; int hue = 0; if (word) for (int k = 0; k < parts.size(); k++) if (parts.get(k) == ((Row) o).ref) hue = HUES[k % HUES.length];
            TextView t = line(words(o), word ? 22 : 17, word ? hue : o instanceof Row && ((Row) o).kind > PART ? Metro.SUB : i == 0 ? Metro.ACCENT : o instanceof Row && ((Row) o).kind == Row.INFO ? Metro.SUB : Metro.TEXT);
            t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setMinHeight(px(48)); t.setGravity(Gravity.CENTER_VERTICAL); t.setTag("leaf"); if (word) t.setTypeface(MetroShade.light);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pick(o); } });
            if (!(o instanceof Row) || ((Row) o).kind < PART) t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { held = o; render(); return true; } });
            res.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (o == shows) waysLine(o);
        }
    }
    /** what can be done with one, in a line of words under it that can be slid along */
    private void waysLine(final Object o) {
        final String k = o instanceof HudLauncher.App ? "a" + ((HudLauncher.App) o).key : o instanceof Row ? ((Row) o).kind + ((Row) o).label + ((Row) o).arg : "";
        if (!k.equals(waysOf)) {
            waysOf = k; ways = new Options.Opts(); waysRead = false;
            asking.ask(new Runnable() { public void run() {
                final Options.Opts w = Ways.of(l, o);
                in.post(new Runnable() { public void run() { if (!k.equals(waysOf)) return; ways = w; waysRead = true; if (d.isShowing() && termOut == null && !rows.isEmpty()) render(); } });
            } });
        }
        if (ways.size() == 0 && (waysRead || !Ways.any(o))) return;                          // (while they are read, their line stands empty: nothing jumps)
        LinearLayout L = new LinearLayout(l);
        android.widget.HorizontalScrollView s = new android.widget.HorizontalScrollView(l);
        s.setHorizontalScrollBarEnabled(false);
        s.addView(L);
        for (int i = 0; i < ways.size(); i++) {
            final Runnable r = ways.does.get(i);
            TextView t = line(ways.word.get(i), 15, i == 0 ? HomeData.CYAN : Metro.SUB);
            t.setSingleLine(true);
            t.setMaxWidth(px(240));
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setMinHeight(px(44));
            t.setMinWidth(px(44));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(0, 0, px(24), 0);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); d.dismiss(); r.run(); } }); L.addView(t);
        }
        s.setMinimumHeight(px(44)); res.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
    private TextView line(CharSequence s, float sp, int col) {
        TextView t = new TextView(l);
        t.setText(s);
        t.setTextColor(col);
        t.setTypeface(MetroShade.regular);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    /** its name, and smaller what it is */
    private static CharSequence words(Object o) {
        if (o instanceof HudLauncher.App) { HudLauncher.App a = (HudLauncher.App) o; return a.work ? words(new Row(Row.INFO, a.label, "work", null, null)) : a.label; }
        Row r = (Row) o; if (r.sub == null || r.sub.isEmpty()) return r.label;
        android.text.SpannableString s = new android.text.SpannableString(r.label + "   " + r.sub); int a = r.label.length();
        s.setSpan(new android.text.style.ForegroundColorSpan(Metro.DIM), a, s.length(), 0); s.setSpan(new android.text.style.RelativeSizeSpan(0.8f), a, s.length(), 0); return s;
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
            case Row.FILE: d.dismiss(); Files.open(l, (Files.Found) r.ref); return;
            case Row.FILES: d.dismiss(); Files.allow(l); return;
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
        if (split(o)) return;
        Wont.searched(l, o); Found.chosen(l, HudLauncher.norm(raw().trim()), o);
        if (raw().trim().isEmpty() && ahead.contains(o)) { Keep.used(l, "ahead"); String k = Wont.key(o); if (k != null) Rue.took("K" + k, o instanceof HudLauncher.App ? ((HudLauncher.App) o).label : ((Row) o).label); }
        if (o instanceof Row) { pickRow((Row) o); return; }
        if (o instanceof HudLauncher.App) { l.typed = HudLauncher.norm(raw().trim()); d.dismiss(); l.launch((HudLauncher.App) o); }
    }
}
