package com.tokyonight.hud.live;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Insights: what TN-HUD has seen, in four pages along the top (PRIVACY, PLACES, PHONE, HABITS). Everything here is read
 * from the phone; the two things that change something (revoking an unused permission, deleting files) ask first.
 */
public class InsightAct extends Activity {
    LinearLayout col, tabs;
    int page;
    float dp;
    static final String[] PAGES = {"SETUP", "PRIVACY", "PLACES", "PHONE", "HABITS", "WEEK"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        Metro.loadAccent(Prefs.of(this));
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        page = getIntent().getIntExtra("page", 1);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        root.setPadding(px(16), px(28), px(16), 0);
        SubAppChrome.pad(root, 16, 8, 16, 8);
        TextView crumb = t("TN-HUD // INSIGHTS \u25be", 11, SubAppChrome.nightTint(this, Metro.ACCENT), MetroShade.mono(this));
        crumb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); SubAppChrome.showHubSwitcher(InsightAct.this); } });
        root.addView(crumb);
        tabs = new LinearLayout(this);                               // one title: the page you're on (swipe or tap bottom bar)
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(0, px(8), 0, px(10));
        title = t("", Metro.TITLE, Metro.TEXT, MetroShade.light); title.setSingleLine(true); Metro.shrinkable(title);
        title.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go((page + 1) % PAGES.length, 1); } });
        tabs.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView batBtn = button("BATTERY \u203a", new View.OnClickListener() { public void onClick(View v) { startActivity(new android.content.Intent(InsightAct.this, BatteryAct.class)); } });
        ((LinearLayout.LayoutParams) batBtn.getLayoutParams()).topMargin = 0;
        tabs.addView(batBtn);
        root.addView(tabs);
        rootView = root;
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(0, 0, 0, px(40));
        sv.addView(col);
        root.addView(SubAppChrome.withScrollJump(this, sv, false), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // Thumb-reachable bottom tab bar for all 6 Insights pages
        botBar = new LinearLayout(this);
        botBar.setOrientation(LinearLayout.HORIZONTAL);
        botBar.setPadding(0, px(8), 0, px(6));
        botTabs = new TextView[PAGES.length];
        for (int i = 0; i < PAGES.length; i++) {
            final int idx = i;
            TextView bt = t(PAGES[i], 8.5f, Metro.SUB, MetroShade.mono(this));
            bt.setGravity(Gravity.CENTER);
            bt.setPadding(px(2), px(8), px(2), px(8));
            bt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.haptic(v, MetroFx.TICK); go(idx, idx > page ? 1 : -1); } });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) blp.leftMargin = px(4);
            botBar.addView(bt, blp);
            botTabs[i] = bt;
        }
        root.addView(botBar);
        setContentView(root);
        show(page);
    }
    LinearLayout botBar;
    TextView[] botTabs;

    int px(float v) { return Math.round(v * dp); }

    TextView t(String s, float sz, int col0, Typeface tf) {
        TextView v = new TextView(this); v.setText(s); v.setTextColor(col0); v.setTypeface(tf);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sz); v.setLetterSpacing(tf == MetroShade.mono(this) ? 0.08f : 0);
        return v;
    }

    void head(String s) { TextView h = t(s.toUpperCase(Locale.getDefault()), 17, Metro.TEXT, MetroShade.semi); h.setLetterSpacing(0.05f); h.setPadding(0, px(18), 0, px(4)); col.addView(h); }
    void note(String s) { TextView n = t(s, 13, Metro.SUB, MetroShade.light); n.setPadding(0, 0, 0, px(6)); col.addView(n); }

    TextView row(String left, String right) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, px(7), 0, px(7));
        TextView a = t(left, 15, Metro.TEXT, MetroShade.regular); r.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView b = t(right, 11, Metro.SUB, MetroShade.mono(this)); b.setFontFeatureSettings("tnum"); b.setPadding(px(8), 0, 0, 0); r.addView(b);
        SubAppChrome.copyOnLongPress(r, this, left, left + ": " + right);
        col.addView(r);
        View hl = new View(this); hl.setBackgroundColor(Metro.LINE); col.addView(hl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1))));
        return b;
    }

    TextView button(String s, View.OnClickListener l) {
        TextView b = t(s.toUpperCase(Locale.getDefault()), 11, Metro.ACCENT, MetroShade.mono(this));
        b.setPadding(px(12), px(9), px(14), px(9));
        b.setBackground(new Glass.Cut(0, Metro.ACCENT, px(7), Math.max(1, px(1)), 0, 0, 0));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.topMargin = px(6);
        b.setLayoutParams(lp);
        return b;
    }

    TextView title; View rootView; PageSwipe sw;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (sw == null) sw = new PageSwipe(this, new PageSwipe.Pages() {
            public int page() { return page; } public int count() { return PAGES.length; } public void go(int p, int d) { InsightAct.this.go(p, d); } });
        return sw.onTouch(e, rootView) || super.dispatchTouchEvent(e);
    }

    void go(int k, int dir) { if (k != page) { show(k); PageSwipe.change(null, null, col, dir, dp); } }

    void show(int k) {
        page = k;
        if (botTabs != null) {
            int acc = SubAppChrome.nightTint(this, Metro.ACCENT);
            for (int i = 0; i < botTabs.length; i++) {
                boolean on = i == k;
                botTabs[i].setTextColor(on ? acc : Metro.DIM);
                botTabs[i].setBackground(Glass.tactileCut(on ? acc : Metro.LINE, px(4), Math.max(1, px(on ? 1.3f : 0.8f))));
            }
        }
        String nm = PAGES[k].toLowerCase(java.util.Locale.ROOT);
        if (title != null && !nm.contentEquals(title.getText())) { if (title.getText().length() == 0) title.setText(nm); else Metro.decode(title, nm, 0); }
        col.removeAllViews();
        final TextView wait = t("reading…", 13, Metro.SUB, MetroShade.light); col.addView(wait);
        new Thread(new Runnable() { public void run() {
            final Object data = load(k);
            runOnUiThread(new Runnable() { public void run() { if (page != k) return; col.removeAllViews(); fill(k, data); } });
        } }).start();
    }

    // ---- what each page reads (on a worker thread)
    Object load(int k) {
        try {
            if (k == 1) { Privacy.readAt = 0; ArrayList<Privacy.Access> a = Privacy.accesses(this); for (int i = 0; i < 40 && Privacy.readAt > 0 && Privacy.last == a; i++) Thread.sleep(150); return new Object[]{Privacy.last, Privacy.unused(this), Privacy.night(this)}; }
            if (k == 2) return Spots.byPlace(this);
            if (k == 5) return Report.week(this);
            if (k == 0) return Cost.share(this);                       // TN-HUD's own drain, to scale each feature's share
            if (k == 3) { Care.updatesAt = 0; Care.updates(this); Thread.sleep(800); return new Object[]{Care.updates, Care.bulky(), Care.dupLast, Care.screenshots(this), Cost.share(this)}; }   // duplicates: the last check, a new one behind
        } catch (Throwable ignored) { }
        return null;
    }

    @SuppressWarnings("unchecked")
    void fill(int k, Object data) {
        java.text.SimpleDateFormat when = new java.text.SimpleDateFormat("d MMM HH:mm", Locale.getDefault());
        if (k == 0) { setup(); features((String) data); return; }
        if (k == 5) {
            head("This week");
            note("The last seven days against the seven before, from what TN-HUD keeps on the phone.");
            ArrayList<String[]> R = data == null ? new ArrayList<String[]>() : (ArrayList<String[]>) data;
            if (R.isEmpty()) note("Still collecting: a few days of history first.");
            for (String[] r : R) row(r[0], (r[1] + (r[2].isEmpty() ? "" : " \u00b7 " + r[2])).toUpperCase(Locale.getDefault()));
            head("Battery");
            String fc = Report.forecast(this, HudBus.data);
            note(fc != null ? fc.toLowerCase(Locale.getDefault()) : HudBus.data != null && HudBus.data.charging ? "Charging." : "Still learning how fast it drains at each hour.");
            return;
        }
        if (k == 1) {
            Object[] o = (Object[]) data;
            if (!Priv.ready()) { note("Needs Shizuku: Android's record of which app used what is read through its shell."); }
            ArrayList<Privacy.Access> acc = o == null ? new ArrayList<Privacy.Access>() : (ArrayList<Privacy.Access>) o[0];
            LinearLayout pRow = new LinearLayout(this);
            pRow.setOrientation(LinearLayout.HORIZONTAL);
            pRow.addView(button("ACCESS AUDIT", new View.OnClickListener() { public void onClick(View v) { Guard.audit(InsightAct.this); } }));
            TextView pwBtn = button("BREACH CHECK", new View.OnClickListener() { public void onClick(View v) { Guard.pwned(InsightAct.this); } });
            ((LinearLayout.LayoutParams) pwBtn.getLayoutParams()).leftMargin = px(8);
            pRow.addView(pwBtn);
            col.addView(pRow);
            head("Background use, last 24 h");
            ArrayList<Privacy.Access> sn = Privacy.snooping(this);
            if (sn.isEmpty()) note("Nothing unexpected: no app used the camera, microphone or location in the background.");
            for (Privacy.Access a : sn) row(Privacy.label(this, a.pkg) + " · " + Privacy.opName(a.op), "BG " + when.format(new java.util.Date(a.at)));
            head("Recent access");
            note("When each app last used something sensitive, and how (Android keeps the last time per way).");
            int n = 0; java.util.Set<String> seen = new java.util.HashSet<String>();
            for (Privacy.Access a : acc) {
                if (a.pkg.startsWith("com.android.") || a.pkg.equals("android") || !seen.add(a.pkg + Privacy.opName(a.op))) continue;
                if (n++ >= 40) break;
                row(Privacy.label(this, a.pkg) + " · " + Privacy.opName(a.op), Privacy.stateName(a.state).toUpperCase(Locale.getDefault()) + " · " + when.format(new java.util.Date(a.at)));
            }
            head("Permissions not used in 60 days");
            ArrayList<Privacy.Unused> un = o == null ? new ArrayList<Privacy.Unused>() : (ArrayList<Privacy.Unused>) o[1];
            if (un.isEmpty()) note("None: every app has used what it holds.");
            for (final Privacy.Unused u : un) {
                final StringBuilder ps = new StringBuilder();
                for (String p : u.perms) ps.append(ps.length() > 0 ? ", " : "").append(p.replace("android.permission.", "").replace("ACCESS_", "").replace("READ_", "").toLowerCase(Locale.ROOT));
                row(u.label, ps.toString().toUpperCase(Locale.ROOT));
                if (Priv.ready()) col.addView(button("Revoke " + ps, new View.OnClickListener() { public void onClick(final View v) {
                    new Glass(InsightAct.this, true, null).message("Revoke for " + u.label, "Takes back " + ps + ". " + u.label + " asks again the next time it needs it.", new String[]{"Cancel", "Revoke"}, new Glass.Pick() { public void on(int w) {
                        if (w == 1) Privacy.revoke(u, new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { ((TextView) v).setText("REVOKED"); v.setEnabled(false); } }); } });
                    } }).show();
                } }));
            }
            head("Data at night (00:00–06:00, 7 nights)");
            ArrayList<Privacy.Night> ni = o == null ? new ArrayList<Privacy.Night>() : (ArrayList<Privacy.Night>) o[2];
            if (ni.isEmpty()) note("Nothing over a megabyte (needs usage access).");
            for (int i = 0; i < Math.min(10, ni.size()); i++) row(ni.get(i).label, Care.size(ni.get(i).bytes));
        } else if (k == 2) {
            head("Your places");
            ArrayList<Life.Stay> st = Life.stays(this);
            if (st.isEmpty()) note("Still learning: places appear after a few visits.");
            String[] dn = {"S", "M", "T", "W", "T", "F", "S"};
            for (Life.Stay s : st) {
                StringBuilder r = new StringBuilder();
                for (int i = 0; i < 7; i++) r.append(s.rhythm[i] > 0 ? dn[i] : "·");
                row(s.name, (s.minutes >= 120 ? s.minutes / 60 + " H" : s.minutes + " MIN") + " · " + s.visits + "× · " + r);
            }
            head("By place, last 7 days");
            @SuppressWarnings("unchecked") ArrayList<Spots.ByPlace> bps = data == null ? new ArrayList<Spots.ByPlace>() : (ArrayList<Spots.ByPlace>) data;
            if (bps.isEmpty()) note("Builds up as you move between home, work and the places you name.");
            for (Spots.ByPlace b : bps) {
                String nm = b.place.substring(0, 1).toUpperCase(Locale.getDefault()) + b.place.substring(1);
                row(nm + " \u00b7 " + (b.minutes >= 60 ? b.minutes / 60 + " h" : b.minutes + " min"),
                        (b.screen >= 60 ? b.screen / 60 + " H " + b.screen % 60 + " MIN" : b.screen + " MIN") + " SCREEN" + (Float.isNaN(b.drain) ? "" : String.format(Locale.US, " \u00b7 %.1f %%/H", b.drain)));
                if (!b.apps.isEmpty()) note(b.apps);
            }
            head("Commute");
            String from = Places.nowAt;
            Life.Commute cm = Life.commute(this, from != null ? from : "home");
            row("This week", cm.weekMinutes + " MIN · " + cm.trips + " TRIPS");
            if (cm.usualDep >= 0) row("Usually leave " + (from != null ? from : "home"), Learn.hm(cm.usualDep));
            if (cm.bestDep >= 0 && cm.saves >= 2) row("Quickest departure", Learn.hm(cm.bestDep) + " · SAVES ~" + cm.saves + " MIN");
            double[] pk = Life.parked();
            head("Car");
            if (pk == null) note("No parked car near you (it is saved when the car's Bluetooth disconnects).");
            else row("Parked " + Math.round(pk[3]) + " m away", when.format(new java.util.Date((long) pk[2])));
            String tr = Life.trip(this);
            if (tr != null) { head("Trip"); row("You're away", tr.toUpperCase(Locale.getDefault())); }
            int[] cr = Senses.crowd(this);
            if (cr != null) { head("Around you"); row("Wi-Fi networks", cr[0] + " · " + cr[1] + " PHONE HOTSPOTS"); }
            col.addView(button("Room sense", new View.OnClickListener() { public void onClick(View v) { startActivity(new android.content.Intent(InsightAct.this, RoomsAct.class)); } }));
        } else if (k == 3) {
            Object[] o = (Object[]) data;
            head("TN-HUD itself");
            note(Care.health(this));
            String share = o == null || o.length < 5 ? null : (String) o[4];
            if (share != null) row("Battery", share.toUpperCase(Locale.getDefault()));
            LinearLayout phRow = new LinearLayout(this);
            phRow.setOrientation(LinearLayout.HORIZONTAL);
            phRow.addView(button("Battery & thermal", new View.OnClickListener() { public void onClick(View v) { startActivity(new android.content.Intent(InsightAct.this, BatteryAct.class)); } }));
            TextView rcBtn = button("Report card", new View.OnClickListener() { public void onClick(View v) { startActivity(new android.content.Intent(InsightAct.this, CardAct.class)); } });
            ((LinearLayout.LayoutParams) rcBtn.getLayoutParams()).leftMargin = px(8);
            phRow.addView(rcBtn);
            col.addView(phRow);
            ArrayList<String[]> cs = Cost.today(this);
            if (!cs.isEmpty()) { head("Work per feature today"); note("CPU time of TN-HUD's own tasks today (the minute tasks and composing now)."); for (String[] x : cs) row(x[0], x[1] + " MS"); }
            ArrayList<String[]> nb = Cost.netToday(this);
            if (!nb.isEmpty()) { head("Downloads per feature today"); note("What each part of TN-HUD downloaded today, named by the code that asked."); for (String[] x : nb) row(x[0], Care.size(Long.parseLong(x[1]))); }
            head("Updated today");
            ArrayList<Care.Update> up = o == null ? new ArrayList<Care.Update>() : (ArrayList<Care.Update>) o[0];
            if (up.isEmpty()) note("No app updates in the last 24 h.");
            for (Care.Update u : up) row(u.label, u.added.isEmpty() ? "NO NEW PERMISSIONS" : "+" + android.text.TextUtils.join(", ", u.added).toLowerCase(Locale.ROOT));
            final ArrayList<Care.Item> bulk = o == null ? new ArrayList<Care.Item>() : (ArrayList<Care.Item>) o[1];
            head("Large files and old downloads");
            if (!Priv.ready()) note("Needs Shizuku to look through all of shared storage.");
            long tot = 0;
            for (Care.Item it : bulk) { tot += it.bytes; row(it.path.substring(it.path.lastIndexOf('/') + 1), it.what.toUpperCase(Locale.ROOT) + " · " + Care.size(it.bytes)); }
            if (!bulk.isEmpty()) deleteButton("Delete these " + bulk.size() + " (" + Care.size(tot) + ")", bulk);
            ArrayList<ArrayList<Care.Item>> dup = o == null || o[2] == null ? null : (ArrayList<ArrayList<Care.Item>>) o[2];
            head("Near-duplicate photos");
            Care.duplicatesSoon(this, new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { if (page == 3) show(3); } }); } });   // the page fills in when the check is done
            if (dup == null) { note(Care.dupBusy ? "Checking the last 3,000 photos for look-alikes\u2026 (the first time takes a while; after that only new photos are read)" : "Not checked yet."); dup = new ArrayList<ArrayList<Care.Item>>(); }
            final ArrayList<Care.Item> extra = new ArrayList<Care.Item>(); long db = 0;
            for (ArrayList<Care.Item> g : dup) for (int i = 1; i < g.size(); i++) { extra.add(g.get(i)); db += g.get(i).bytes; }
            if (dup.isEmpty() && o != null && o[2] != null) note("None found among the last 3,000 photos.");
            else { note(dup.size() + " groups of look-alike photos; keeping the newest of each frees " + Care.size(db) + "."); deleteButton("Keep the newest, delete " + extra.size(), extra); }
            Care.Shots sh = o == null ? null : (Care.Shots) o[3];
            head("Screenshots");
            if (sh == null || sh.byApp.isEmpty()) note("No screenshots.");
            else {
                ArrayList<java.util.Map.Entry<String, ArrayList<Care.Item>>> L = new ArrayList<java.util.Map.Entry<String, ArrayList<Care.Item>>>(sh.byApp.entrySet());
                java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, ArrayList<Care.Item>>>() { public int compare(java.util.Map.Entry<String, ArrayList<Care.Item>> a, java.util.Map.Entry<String, ArrayList<Care.Item>> b) { return b.getValue().size() - a.getValue().size(); } });
                for (int i = 0; i < Math.min(12, L.size()); i++) row(L.get(i).getKey(), L.get(i).getValue().size() + "");
                if (!sh.tickets.isEmpty()) row("Tickets and passes (kept)", sh.tickets.size() + "");
                if (!sh.old.isEmpty()) deleteButton("Delete " + sh.old.size() + " older than 60 days (" + Care.size(sh.oldBytes) + ")", sh.old);
            }
        } else {
            head("Quick checks today");
            note("The screen on for one app, then off again within 90 seconds.");
            Life.Loops lp = Life.loops(this);
            if (lp == null || lp.today.isEmpty()) note("None yet today.");
            else for (java.util.Map.Entry<String, Integer> e : lp.today.entrySet()) { Float u = lp.usual.get(e.getKey()); row(Privacy.label(this, e.getKey()), e.getValue() + "×" + (u != null ? String.format(Locale.US, " · USUALLY %.0f", u) : "")); }
            head("Focus");
            long[] fw = Life.nextFocus(this);
            if (fw == null) note("Still learning when you get long stretches without interruptions.");
            else row("Next good window", new java.text.SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(new java.util.Date(fw[0])).toUpperCase(Locale.getDefault()) + "–" + Learn.hm((int) ((fw[1] / 60000 + java.util.TimeZone.getDefault().getOffset(fw[1]) / 60000) % 1440)));
            Life.Load ld = Life.load(this);
            if (ld != null) { head("Meetings today"); row(ld.events + " events", String.format(Locale.US, "%.1f H · %d BACK-TO-BACK", ld.hours, ld.backToBack)); }
            head("What TN-HUD has learnt");
            note(Learn.summary(this));
        }
    }

    /** each feature's work today (Cost), its share of TN-HUD's battery use, and a switch where it has one */
    static final String[][] FEATURE_PREF = {{"paths and climbing", "trOn", "Paths"}, {"commute", "cmOn", "Commute"}, {"arrivals", "gfOn", "Arrivals at once"},
            {"explorer, stories, gigs", "exOn", "Explorer"}, {"Wi-Fi places", "flWifi", "Wi-Fi places"}, {"cell towers", "snCells", "Cell towers"}};

    void features(String share) {
        ArrayList<String[]> cs = Cost.today(this);
        if (cs.isEmpty()) return;
        head("Features and what they cost");
        float mah = Float.NaN;
        if (share != null) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9.]+) mAh").matcher(share); if (m.find()) try { mah = Float.parseFloat(m.group(1)); } catch (NumberFormatException ignored) { } }
        long tot = 0; for (String[] x : cs) tot += Long.parseLong(x[1]);
        note("CPU time of each of TN-HUD's own tasks today" + (Float.isNaN(mah) ? "" : ", and its share of TN-HUD's " + String.format(Locale.US, "%.1f mAh", mah) + " since the last charge") + ". Switch off what you don't use.");
        final android.content.SharedPreferences sp = Prefs.of(this);
        for (String[] x : cs) {
            long ms = Long.parseLong(x[1]);
            String cost = ms + " MS" + (Float.isNaN(mah) || tot == 0 ? "" : String.format(Locale.US, " \u00b7 ~%.1f MAH", mah * ms / tot));
            row(x[0], cost);
            for (final String[] fp : FEATURE_PREF) if (fp[0].equals(x[0])) {
                final boolean on = sp.getBoolean(fp[1], true);
                col.addView(button((on ? "Turn off " : "Turn on ") + fp[2], new View.OnClickListener() { public void onClick(View v) {
                    sp.edit().putBoolean(fp[1], !on).apply();
                    if (fp[1].equals("gfOn")) Fences.arm(InsightAct.this);
                    ((TextView) v).setText(on ? fp[2].toUpperCase(Locale.getDefault()) + " OFF" : fp[2].toUpperCase(Locale.getDefault()) + " ON"); v.setEnabled(false);
                } }));
            }
        }
    }

    /** what TN-HUD can use: each permission or service, whether it is there, and a way to it */
    void setup() {
        head("What TN-HUD can use");
        note("Everything is optional; each line says what it is for. Tap a missing one to set it up.");
        final android.content.pm.PackageManager pm = getPackageManager();
        boolean placesKnown = Places.place(this, "home") != null || Places.wifiOf(this, "home") != null;
        Object[][] L = {
                {"Shizuku", "takeovers, switches, privacy audit, debloat", Priv.ready(), Priv.available() ? null : pm.getLaunchIntentForPackage("moe.shizuku.privileged.api")},
                {"TN-HUD Link", "notifications, replies, media, badges", Link.installed(this) && Link.live(), Link.installed(this) ? pm.getLaunchIntentForPackage(Link.PKG) : null},
                {"Pull-down service", "the panel everywhere, the lock screen's touches", ShadeService.instance != null, new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)},
                {"Usage access", "screen time, habits, focus windows, night traffic", usage(), new android.content.Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)},
                {"Precise location", "places, trips, leave now, the map", has("android.permission.ACCESS_FINE_LOCATION"), app()},
                {"Location all the time", "arrivals, departures and paths while TN-HUD is closed", has("android.permission.ACCESS_BACKGROUND_LOCATION"), app()},
                {"Calendar", "events, meeting load, free slots, focus", has("android.permission.READ_CALENDAR"), app()},
                {"Contacts and call log", "starred contacts, missed calls, the dialler", has("android.permission.READ_CONTACTS") && has("android.permission.READ_CALL_LOG"), app()},
                {"Photos", "duplicate photos and screenshots", has("android.permission.READ_MEDIA_IMAGES"), app()},
                {"Physical activity", "steps, gait", has("android.permission.ACTIVITY_RECOGNITION"), app()},
                {"Health Connect", "sleep, steps and climbing from Samsung Health", Health.granted(this), new android.content.Intent(this, SetWallpaper.class).putExtra("group", "Ask & learning")},
                {"Do Not Disturb access", "focus and silent without Shizuku", ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).isNotificationPolicyAccessGranted(),
                        new android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)},
                {"Modify system settings", "auto-rotate and brightness without Shizuku", android.provider.Settings.System.canWrite(this),
                        new android.content.Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + getPackageName()))},
                {"Home known", "departures, leave-by, place profiles, the commute and the carry check", placesKnown,
                        new android.content.Intent(this, SetWallpaper.class).putExtra("group", "Places & outdoors")},
        };
        int okN = 0; for (Object[] r : L) if ((Boolean) r[2]) okN++;
        int score = Math.round(100f * okN / L.length);                 // the setup's health: what is ready out of what could be
        TextView sc = row("Setup health", score + " / 100 \u00b7 " + okN + " OF " + L.length + " READY");
        sc.setTextColor(score >= 80 ? Metro.GREEN : score >= 50 ? Metro.ORANGE : Metro.RED);
        if (Link.installed(this) && !Link.live()) note("TN-HUD Link is installed but not connected: open it and allow notification access.");
        for (final Object[] r : L) {
            boolean ok = (Boolean) r[2];
            TextView st = row((String) r[0], ok ? "READY" : "MISSING");
            st.setTextColor(ok ? Metro.GREEN : Metro.ORANGE);
            note((String) r[1]);
            if (!ok && r[3] != null) {
                final android.content.Intent i = (android.content.Intent) r[3];
                col.addView(button("Set up " + r[0], new View.OnClickListener() { public void onClick(View v) { try { startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { } } }));
            }
        }
    }

    boolean has(String p) { return checkSelfPermission(p) == 0; }

    android.content.Intent app() { return new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())); }

    boolean usage() {
        try { android.app.AppOpsManager ao = (android.app.AppOpsManager) getSystemService(APP_OPS_SERVICE); return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED; }
        catch (Throwable t) { return false; }
    }

    void deleteButton(String label, final ArrayList<Care.Item> L) {
        if (!Priv.ready()) return;
        col.addView(button(label, new View.OnClickListener() { public void onClick(final View v) {
            new Glass(InsightAct.this, true, null).message("Delete " + L.size() + " files", "They are removed from the phone for good (not to a bin).", new String[]{"Cancel", "Delete"}, new Glass.Pick() { public void on(int w) {
                if (w != 1) return;
                ((TextView) v).setText("DELETING…");
                new Thread(new Runnable() { public void run() {
                    final int n = Care.delete(InsightAct.this, L);
                    runOnUiThread(new Runnable() { public void run() { ((TextView) v).setText(n + " DELETED"); v.setEnabled(false); } });
                } }).start();
            } }).show();
        } }));
    }
}
