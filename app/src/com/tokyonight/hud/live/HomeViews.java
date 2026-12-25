package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * The home's views, which replace the pivots: NOW (the day as a whole), WORLD (the weather, the sky, the way around),
 * FOCUS (what you have to do) and OPS (the phone, its security and who waits). The same three homes show them in their
 * own manner: the timeline as the items of that view in time order, the terminal as that view's rows, the dial as that
 * view's rings, hero, five tiles and decks (Prof). Each view keeps only what is relevant to it.
 */
final class HomeViews {
    private HomeViews() { }

    static final int NOW = 0, WORLD = 1, FOCUS = 2, OPS = 3;
    static final String[] NAMES = {"NOW", "WORLD", "FOCUS", "OPS"};

    static int of(Context c) { return Math.max(0, Math.min(3, Prefs.of(c).getInt("homeSector", NOW))); }

    // ================================================================ the timeline's items

    static ArrayList<HomeData.Item> items(final Context c, final MetroStart ms, HudRenderer.Data d, int view) {
        ArrayList<HomeData.Item> day = HomeData.day(c, ms, d);
        if (view == NOW) {                                        // a parcel's delivery window and active kitchen cues join the day
            ArrayList<HomeData.Item> pc, ck;
            try { pc = Parcels.items(c, ms); } catch (Throwable t) { pc = new ArrayList<HomeData.Item>(); }
            ck = HomeData.cookItems(c);
            if (pc.isEmpty() && ck.isEmpty()) return day;
            ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(day); L.addAll(pc); L.addAll(ck);
            java.util.Collections.sort(L, new java.util.Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } });
            return L;
        }
        long now = System.currentTimeMillis(), a = HomeData.dayStart();
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>();
        if (view == FOCUS) {
            for (HomeData.Item it : day) if (it.kind == HomeData.EVENT || it.kind == HomeData.TASK || it.kind == HomeData.BILL || it.kind == HomeData.PLAN || it.kind == HomeData.LEAVE) L.add(it);
            L.addAll(HomeData.cookItems(c));
            if (FocusTimer.running(c)) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.FOCUS; it.col = HomeData.VIOLET;
                it.at = FocusTimer.until(c); it.title = "focus ends"; it.sub = "tap to end it now";
                it.open = new Runnable() { public void run() { FocusTimer.finish(c, false); Metro.toast(c, "Focus off"); } };
                L.add(it);
            }
        } else if (view == OPS) {
            for (HomeData.Item it : day) if (it.kind == HomeData.CHAT || it.kind == HomeData.CALL) L.add(it);
            try {
                Ops.Sec s = Ops.security(c, d);
                int k = 0;
                for (String x : s.issues) {
                    HomeData.Item it = new HomeData.Item(); it.kind = HomeData.SEC; it.col = HomeData.RED; it.due = true;
                    it.at = now + 1000L * ++k; it.title = x; it.sub = "security"; it.open = new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)); } };
                    L.add(it);
                }
            } catch (Throwable ignored) { }
            for (Object[] o : Incidents.recent(c, 14)) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.LOG; it.col = Metro.DIM; it.at = (Long) o[0]; it.title = (String) o[1];
                L.add(it);
            }
        } else if (view == WORLD) {
            for (HomeData.Item it : day) if (it.kind == HomeData.SUN || it.kind == HomeData.RAIN) L.add(it);
            if (d != null && !Float.isNaN(d.wxTemp)) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.WX; it.col = HomeData.BLUE; it.at = now;
                it.title = Math.round(d.wxTemp) + "° " + HudRenderer.wmo(d.wxCode).toLowerCase(Locale.ROOT);
                it.sub = (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, "high %.0f° low %.0f°", d.wxHi, d.wxLo)) + (Float.isNaN(d.wxWind) ? "" : String.format(Locale.US, " · wind %.0f m/s", d.wxWind));
                L.add(it);
            }
            long[] sn = Ops.sun(d);
            if (sn != null && sn[1] > a && sn[1] < a + 86400000L) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.SUN; it.col = HomeData.YELLOW; it.at = sn[1] - 50 * 60000L; it.title = "golden hour"; L.add(it);
            }
            if (d != null && d.hrT != null && d.hrTemp != null) {                       // the hours ahead, every third one
                int shown = 0;
                for (int i = 0; i < d.hrT.length && shown < 5; i++) {
                    if (d.hrT[i] < now || (i % 3) != 0 || d.hrT[i] > a + 86400000L) continue;
                    HomeData.Item it = new HomeData.Item(); it.kind = HomeData.AURORA; it.col = HomeData.BLUE; it.at = d.hrT[i];
                    it.title = Math.round(d.hrTemp[i]) + "°"; it.sub = d.hrPop == null || i >= d.hrPop.length ? "" : "rain " + Math.round(d.hrPop[i]) + "%";
                    L.add(it); shown++;
                }
            }
            if (d != null && !Double.isNaN(d.kp) && d.kp >= 3) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.AURORA; it.col = HomeData.VIOLET; it.at = now + 2000;
                it.title = "aurora · kp " + Math.round(d.kp); it.sub = Double.isNaN(d.kpNeed) ? "" : "needs kp " + Math.round(d.kpNeed) + " here"; L.add(it);
            }
            if (d != null) for (int i = 0; i < 2; i++) {
                Sat.Pass p = d.pass[i];
                if (p == null || p.visStart < now - 600000L || p.visStart > a + 2 * 86400000L) continue;
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.PASS; it.col = HomeData.CYAN; it.at = p.visStart;
                it.title = (i == 0 ? "ISS" : "Tiangong") + " pass"; it.sub = "up to " + Math.round(p.maxEl) + "°"; L.add(it);
            }
            int n = 0;
            for (Transit.Dep dep : Transit.deps) {
                if (dep.at < now - 60000L || n >= 4) continue;
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.TRANSIT; it.col = HomeData.GREEN; it.at = dep.at;
                it.title = dep.line + " → " + dep.dest; it.sub = (dep.live ? "live" : dep.mode == null ? "" : dep.mode) + (dep.delay > 0 ? " · +" + dep.delay + " min" : ""); L.add(it); n++;
            }
            for (Object[] w : Sky.warns) {
                HomeData.Item it = new HomeData.Item(); it.kind = HomeData.WX; it.at = now; it.due = true;
                it.col = w.length > 2 && w[2] instanceof Integer && (Integer) w[2] >= 3 ? HomeData.RED : HomeData.ORANGE; it.title = String.valueOf(w[0]); it.sub = "weather warning"; L.add(it);
            }
        }
        Collections.sort(L, new Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } });
        return L;
    }

    // ================================================================ the terminal's rows

    static final java.util.Set<String> OPS_ONLY = new java.util.HashSet<String>(java.util.Arrays.asList("sec", "mem", "net", "log"));

    /** the terminal's rows for a view, with the age of what came from a fetch that has since failed or stopped */
    static ArrayList<HomeData.Row> rows(final Context c, final MetroStart ms, HudRenderer.Data d, int view) {
        ArrayList<HomeData.Row> R = rows0(c, ms, d, view);
        try { stale(c, R); } catch (Throwable ignored) { }
        Proof.details(R);
        try { R.addAll(0, Stage.rows(c, d)); } catch (Throwable ignored) { }   // what the phone is doing now leads, in every view
        return R;
    }

    static final String[][] FROM = {{"wx", "rain", "sky", "wind", "cloud"}, {"sw", "aurora"}};

    /** "45 min old" on a row whose source last fetched over 30 minutes ago (Diagnostics' dg_<src>_ok) */
    static void stale(Context c, ArrayList<HomeData.Row> R) {
        android.content.SharedPreferences sp = Prefs.of(c);
        long now = System.currentTimeMillis();
        for (String[] f : FROM) {
            long ok = sp.getLong("dg_" + f[0] + "_ok", 0);
            if (ok == 0 || now - ok < 30 * 60000L) continue;
            String age = Ops.dur(now - ok) + " old";
            for (HomeData.Row x : R) for (int i = 1; i < f.length; i++) if (x.key.equals(f[i])) {
                x.right = x.right == null || x.right.isEmpty() ? age : x.right + " \u00b7 " + age;
                x.detail.add(0, new Object[]{"last fetched " + Day.hm(ok) + (sp.getString("dg_" + f[0] + "_err", null) == null ? "" : ": " + sp.getString("dg_" + f[0] + "_err", "")), null});
            }
        }
    }

    /** compact 7-day mono meeting-load strip (M..S) from timed calendar events (pure Java, testable) */
    static String weekLoadBar(ArrayList<HomeData.Item> events, long monStartMs) {
        if (events == null) return "";
        long[] mins = new long[7];
        long wkEnd = monStartMs + 7 * 86400000L;
        boolean any = false;
        for (HomeData.Item e : events) {
            if (e.kind != HomeData.EVENT || e.allDay || e.end <= e.at) continue;
            if (e.end <= monStartMs || e.at >= wkEnd) continue;
            int d = (int) ((Math.max(e.at, monStartMs) - monStartMs) / 86400000L);
            if (d >= 0 && d < 7) {
                mins[d] += Math.max(1L, (Math.min(e.end, wkEnd) - Math.max(e.at, monStartMs)) / 60000L);
                any = true;
            }
        }
        if (!any) return "";
        char[] days = {'M', 'T', 'W', 'T', 'F', 'S', 'S'};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if (i > 0) b.append(' ');
            long m = mins[i];
            char lv = m == 0 ? '\u00b7' : m < 120 ? '\u2582' : m < 240 ? '\u2584' : m < 360 ? '\u2586' : '\u2588';
            b.append(days[i]).append(lv);
        }
        return b.toString();
    }

    static ArrayList<HomeData.Row> rows0(final Context c, final MetroStart ms, HudRenderer.Data d, int view) {
        ArrayList<HomeData.Row> all = HomeData.rows(c, ms, d);
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        if (view == NOW) {                                        // what matters now: the phone's own state (security, memory, network, log) is OPS's
            for (HomeData.Row x : all) if (!OPS_ONLY.contains(x.key)) R.add(x);
            try { HomeData.Row vr = Vault.row(c); if (vr != null && vr.alert) R.add(vr); } catch (Throwable ignored) { }   // the vault in NOW only when its sync stopped
            { HomeData.Row mn = Morning.row(c, d); if (mn != null) R.add(mn); }                         // 05:00 to 11:00, once: today at a glance
            { HomeData.Row tm = Tomorrow.row(c, d); if (tm != null) R.add(tm); }
            { HomeData.Row th = Threads.row(c); if (th != null) R.add(th); }                             // an event with a message and a task about it; ten minutes before, the brief
            { HomeData.Row pc = PcBus.row(c); if (pc != null) R.add(pc); }                                // the PC's answer to the last request, for six hours
            { HomeData.Row pw = PageWatch.row(c); if (pw != null) R.add(pw); }                            // a watched page: its number and where it is going
            { HomeData.Row us = Usual.row(c); if (us != null && R.size() < 6) R.add(us); }                // the app you open at this hour
            { HomeData.Row tr = Trial.row(c); if (tr != null) R.add(tr); }                              // which day of the trial today is
            R.addAll(Formula.rows(c, d));                                                              // your own sums
            R.addAll(Combine.rows(c, d));                                                              // pairs you kept, when their answer matters
            R.addAll(Smart.rows(c, d));                                                                 // battery forecast, baseline, the clipboard chip: only when they have something to say                        // from 19:00: what tomorrow looks like
            try {
                long now0 = System.currentTimeMillis();
                ArrayList<String> soon = new ArrayList<String>();
                for (String[] pf : Pantry.items(c)) {
                    if (pf.length < 3) continue;
                    int dl = Pantry.daysLeft(Long.parseLong(pf[2]), now0);
                    if (dl <= 1) soon.add(pf[0] + (dl <= 0 ? " (today)" : " (tomorrow)"));
                }
                for (String[] ff : Kitchen.cues(c)) {
                    if (ff.length < 4 || !"ferment".equals(ff[2])) continue;
                    long at = Long.parseLong(ff[1]);
                    if (at <= now0 + 86400000L) soon.add(ff[3] + (at <= now0 ? " (ready)" : " (due soon)"));
                }
                if (!soon.isEmpty()) {
                    HomeData.Row kr = new HomeData.Row("kitchen");
                    kr.value = "use soon \u00b7 " + soon.get(0) + (soon.size() > 1 ? " +" + (soon.size() - 1) : "");
                    kr.col = HomeData.ORANGE;
                    kr.open = new Runnable() { public void run() { try { c.startActivity(new Intent(c, KitchenAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { } } };
                    for (String s0 : soon) kr.detail.add(new Object[]{s0, kr.open});
                    R.add(kr);
                }
            } catch (Throwable ignored) { }
            return R;
        }
        long now = System.currentTimeMillis();
        if (view == FOCUS) {
            for (HomeData.Row x : all) if (x.key.equals("next") || x.key.equals("due") || x.key.equals("chats") || x.key.equals("screen")) R.add(x);
            HomeData.Row ft = new HomeData.Row("focus");
            boolean on = FocusTimer.running(c);
            String rec = on ? "" : FocusTimer.recentSummary(c);
            ft.value = on ? "until " + Day.hm(FocusTimer.until(c)) : (!rec.isEmpty() ? rec : "off");
            ft.col = on ? HomeData.VIOLET : (!rec.isEmpty() ? HomeData.GREEN : Metro.DIM);
            ft.right = on ? Ops.dur(FocusTimer.until(c) - now) : "";
            ft.detail.add(new Object[]{on ? "end focus now" : "start 25 minutes of focus", new Runnable() { public void run() { if (FocusTimer.running(c)) FocusTimer.finish(c, false); else FocusTimer.start(c, 25); } }});
            R.add(ft);
            try {
                java.util.Calendar wc = java.util.Calendar.getInstance();
                Days.midnight(wc);
                int dow = (wc.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7; // Mon=0..Sun=6
                wc.add(java.util.Calendar.DAY_OF_YEAR, -dow);
                String wbar = weekLoadBar(HomeData.events(c), wc.getTimeInMillis());
                if (!wbar.isEmpty()) {
                    HomeData.Row wr = new HomeData.Row("load");
                    wr.value = wbar; wr.col = HomeData.CYAN; wr.right = "WK HRS";
                    R.add(wr);
                }
            } catch (Throwable ignored) { }
            if (Vault.on(c)) {
                ArrayList<String> vt = Vault.todos(c);
                if (!vt.isEmpty()) {
                    HomeData.Row vr = new HomeData.Row("obsidian");
                    vr.value = vt.size() + " open in vault"; vr.col = HomeData.VIOLET;
                    vr.open = new Runnable() { public void run() { ObsidianSheet.show(c, "Todos.md"); } };
                    for (int vi = 0; vi < Math.min(6, vt.size()); vi++) {
                        final String task = vt.get(vi);
                        vr.detail.add(new Object[]{"[ ] " + task, new Runnable() { public void run() { Vault.done(c, task); Metro.toast(c, "Checked off: " + task); } }});
                    }
                    R.add(vr);
                }
            }
            return R;
        }
        if (view == OPS) {
            for (HomeData.Row x : all) if (x.key.equals("sec") || x.key.equals("chats") || x.key.equals("cell") || x.key.equals("mem") || x.key.equals("net") || x.key.equals("log")) R.add(x);
            try { HomeData.Row jb = Jobs.row(c, ms); if (jb != null) R.add(1, jb); } catch (Throwable ignored) { }
            try { R.add(Glances.row(c)); } catch (Throwable ignored) { }
            try { HomeData.Row vr = Vault.row(c); if (vr != null) R.add(vr); } catch (Throwable ignored) { }
            R.add(Jobs.speedRow());
            if (d != null && d.total > 0) {
                HomeData.Row st = new HomeData.Row("storage");
                st.value = String.format(Locale.US, "%.1f G free of %.0f", d.free / 1073741824.0, d.total / 1073741824.0); st.col = d.free < d.total * 0.1 ? HomeData.RED : Metro.TEXT; st.alert = d.free < d.total * 0.1;
                st.open = new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); } };
                R.add(st);
            }
            return R;
        }
        // WORLD
        if (d != null && !Float.isNaN(d.wxTemp)) {
            HomeData.Row sky = new HomeData.Row("sky");
            sky.value = Math.round(d.wxTemp) + "° " + HudRenderer.wmo(d.wxCode).toLowerCase(Locale.ROOT); sky.col = HomeData.BLUE;
            sky.right = Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, "%.0f/%.0f", d.wxHi, d.wxLo);
            if (d.hrT != null && d.hrTemp != null) for (int i = 0, k = 0; i < d.hrT.length && k < 8; i++) if (d.hrT[i] >= now) { sky.detail.add(new Object[]{Day.hm(d.hrT[i]) + "  " + Math.round(d.hrTemp[i]) + "°" + (d.hrPop == null || i >= d.hrPop.length ? "" : "  rain " + Math.round(d.hrPop[i]) + "%"), null}); k++; }
            R.add(sky);
            if (!Float.isNaN(d.wxWind)) { HomeData.Row wd = new HomeData.Row("wind"); wd.value = String.format(Locale.US, "%.0f m/s", d.wxWind) + (Float.isNaN(d.wxWindDir) ? "" : " from " + Math.round(d.wxWindDir) + "°"); wd.right = d.wxRh < 0 ? "" : d.wxRh + "% rh"; R.add(wd); }
            if (!Double.isNaN(d.cloud)) { HomeData.Row cl = new HomeData.Row("cloud"); cl.value = Math.round(d.cloud) + "%"; cl.col = Metro.TEXT; R.add(cl); }
        }
        for (HomeData.Row x : all) if (x.key.equals("rain")) R.add(x);
        long[] sn = Ops.sun(d);
        if (sn != null) { HomeData.Row su = new HomeData.Row("sun"); su.value = "rise " + Day.hm(sn[0]) + "  set " + Day.hm(sn[1]); su.col = HomeData.YELLOW; R.add(su); }
        String wcLine = WorldClock.line(c, now);
        if (!wcLine.isEmpty()) { HomeData.Row wc = new HomeData.Row("world"); wc.value = wcLine; wc.col = HomeData.CYAN; R.add(wc); }
        if (d != null && !Double.isNaN(d.kp)) { HomeData.Row ar = new HomeData.Row("aurora"); ar.value = "kp " + Math.round(d.kp) + (Double.isNaN(d.kpNeed) ? "" : " of " + Math.round(d.kpNeed) + " needed"); ar.col = d.kp >= d.kpNeed ? HomeData.VIOLET : Metro.DIM; R.add(ar); }
        if (d != null) {
            Sat.Pass p = d.pass[0] != null && d.pass[0].visStart > now ? d.pass[0] : d.pass[1];
            if (p != null && p.visStart > now) { HomeData.Row ps = new HomeData.Row("pass"); ps.value = (p == d.pass[0] ? "ISS " : "Tiangong ") + Day.hm(p.visStart); ps.right = Ops.dur(p.visStart - now); ps.col = HomeData.CYAN; R.add(ps); }
        }
        HomeData.Row tr = new HomeData.Row("transit");
        int n = 0;
        for (Transit.Dep dep : Transit.deps) { if (dep.at < now - 60000L) continue; if (n == 0) { tr.value = dep.line + " → " + dep.dest; tr.right = Ops.dur(dep.at - now); tr.col = HomeData.GREEN; } tr.detail.add(new Object[]{Day.hm(dep.at) + "  " + dep.line + " → " + dep.dest + (dep.delay > 0 ? "  +" + dep.delay : ""), null}); if (++n >= 6) break; }
        if (n == 0) { tr.value = "no departures near you"; tr.col = Metro.DIM; }
        R.add(tr);
        if (!Sky.warns.isEmpty()) { HomeData.Row w = new HomeData.Row("warn"); w.value = Sky.warns.size() + (Sky.warns.size() == 1 ? " warning" : " warnings"); w.col = HomeData.RED; w.alert = true; for (Object[] x : Sky.warns) w.detail.add(new Object[]{String.valueOf(x[0]), null}); R.add(w); }
        return R;
    }

    // ================================================================ the dial's profile

    /** what the dial shows for a view: three rings, the hero, five tiles and their decks */
    static final class Prof {
        final float[] ring = new float[3];
        final int[] ringCol = new int[3];
        final String[] ringTag = {"", "", ""};
        boolean scrub;                                            // the inner ring scrubs the day (NOW and FOCUS)
        String label = "", big = "--", sub = "";
        Runnable open;
        final String[] keys = new String[5], vals = new String[5], heads = new String[5];
        final int[] cols = new int[5], edges = new int[5];
        final String[][] ringRead = new String[3][];                 // a tap on a ring: {label, big, sub} for the centre
        final Runnable[] ringOpen = new Runnable[3];                 // a hold on a ring: its page
        void read(int i, String label, String big, String sub, Runnable open) { ringRead[i] = new String[]{label, big, sub}; ringOpen[i] = open; }
        final ArrayList<ArrayList<Object[]>> decks = new ArrayList<ArrayList<Object[]>>();
        Prof() { for (int i = 0; i < 5; i++) decks.add(new ArrayList<Object[]>()); }
        void add(int i, String text, Runnable open, Runnable clear) { decks.get(i).add(new Object[]{text, open, clear}); }
    }

    /** the cell ring's readout: the level, and when it is full or how long the charge lasts at the power drawn now */
    static void cellRead(Prof p, int i, final Context c, final MetroStart ms, HudRenderer.Data d) {
        String sub = "";
        if (d != null) {
            if (d.charging) sub = d.fullInMs > 0 ? "FULL IN " + Ops.dur(d.fullInMs).toUpperCase(Locale.ROOT) : "CHARGING";
            else {
                long e = HomeOne.emptyIn(c, d), now = System.currentTimeMillis();
                sub = e > 0 ? "~" + Ops.dur(e).toUpperCase(Locale.ROOT) + " LEFT" : "ON BATTERY";
                if (e > 0 && now + e < TimelineFill.bedtime(c, HomeData.dayStart())) sub = "PLUG IN BY " + Day.hm(now + e - 30 * 60000L);   // runs out before your usual bedtime
            }
        }
        p.read(i, "CELL", d == null ? "--" : d.battery + "%", sub, new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); } });
    }

    /** where your steps usually are by now (learnt per hour: pref stHr, 24 running averages of the count at each hour,
     *  stHrN how many days each has; the count is taken once an hour), between this hour's and the next's; -1 before
     *  five days of it */
    static float usualSteps(Context c, HudRenderer.Data d) {
        android.content.SharedPreferences sp = Prefs.of(c);
        java.util.Calendar k = java.util.Calendar.getInstance();
        int h = k.get(java.util.Calendar.HOUR_OF_DAY), mi = k.get(java.util.Calendar.MINUTE);
        float[] avg = new float[25]; int[] n = new int[25];
        String[] a = sp.getString("stHr", "").split(","), b = sp.getString("stHrN", "").split(",");
        for (int i = 0; i < 24; i++) { try { avg[i] = Float.parseFloat(a[i]); n[i] = Integer.parseInt(b[i]); } catch (Throwable ignored) { } }
        long mark = Days.day(System.currentTimeMillis()) * 24L + h;
        if (d != null && d.steps >= 0 && sp.getLong("stHrAt", -1) != mark && mi < 20) {   // this hour's count, early in the hour
            avg[h] = n[h] == 0 ? d.steps : avg[h] + (d.steps - avg[h]) / Math.min(n[h] + 1, 14);
            n[h]++;
            StringBuilder x = new StringBuilder(), y = new StringBuilder();
            for (int i = 0; i < 24; i++) { x.append(i > 0 ? "," : "").append(Math.round(avg[i])); y.append(i > 0 ? "," : "").append(n[i]); }
            sp.edit().putString("stHr", x.toString()).putString("stHrN", y.toString()).putLong("stHrAt", mark).apply();
        }
        if (n[h] < 5) return -1;
        float next = h < 23 && n[h + 1] >= 5 ? avg[h + 1] : avg[h];
        return avg[h] + (next - avg[h]) * mi / 60f;
    }

    // ================================================================ relevance: what leads the terminal's rows

    /** each row's moment (Compose's situational rule says how much it matters now) */
    static int kindOf(String key) {
        switch (key) {
            case "sec": return MetroStart.K_SEC; case "chats": return MetroStart.K_UNANS; case "next": return MetroStart.K_CAL;
            case "rain": return MetroStart.K_RAIN; case "due": return MetroStart.K_REMIND; case "cell": return MetroStart.K_BATT;
            case "steps": return MetroStart.K_STEPS; case "music": case "lyrics": return MetroStart.K_MUSIC;
            default: return -1;
        }
    }

    static final java.util.HashMap<Integer, Float> ruleC = new java.util.HashMap<Integer, Float>(); static long ruleAt;

    /** the rows in order of what matters now (pref hmRank): alerts first, then by the moment's rule now plus how often
     *  you open that row (learnt, hmTap_<key>), keeping their order where they tie (to a tenth) so rows don't hop */
    static ArrayList<HomeData.Row> rank(final Context c, MetroStart ms, HudRenderer.Data d, ArrayList<HomeData.Row> R) {
        final android.content.SharedPreferences sp = Prefs.of(c);
        if (!sp.getBoolean("hmRank", true) || R.size() < 2) return R;
        long now = System.currentTimeMillis();
        synchronized (ruleC) {
            if (now - ruleAt > 60000L && ms != null) {
                ruleC.clear(); ruleAt = now;
                String[] cx = Morph.ctx(c, d); int situ = ms.startSitu(d, now);
                for (HomeData.Row x : R) { int k = kindOf(x.key); if (k >= 0 && !ruleC.containsKey(k)) { try { ruleC.put(k, Compose.rule(c, k, d, situ, cx)); } catch (Throwable t) { ruleC.put(k, 0f); } } }
            }
        }
        final java.util.HashMap<String, Float> score = new java.util.HashMap<String, Float>();
        for (HomeData.Row x : R) {
            Float r; synchronized (ruleC) { r = x.score >= 0 ? Float.valueOf(x.score) : ruleC.get(kindOf(x.key)); }   // a moment carries its own score
            float use = Math.min(1f, sp.getFloat("hmTap_" + x.key, 0) / 10f);
            score.put(x.key, Math.round(((x.stage ? 10f : 0f) + (x.alert ? 2f : 0f) + (r == null ? 0.2f : r) + 0.3f * use) * 10) / 10f);
        }
        ArrayList<HomeData.Row> L = new ArrayList<HomeData.Row>(R);
        java.util.Collections.sort(L, new java.util.Comparator<HomeData.Row>() { public int compare(HomeData.Row a, HomeData.Row b) { return Float.compare(score.get(b.key), score.get(a.key)); } });   // stable
        return L;
    }

    /** why a row is where it is, in a few words: pinned, an alert, the moment's rule now, how often you open it */
    static String why(Context c, MetroStart ms, HudRenderer.Data d, HomeData.Row x) {
        android.content.SharedPreferences sp = Prefs.of(c);
        ArrayList<String> w = new ArrayList<String>();
        if (HomeMenu.set(sp, "hmPin_" + of(c)).contains(x.key)) w.add("pinned by you");
        if (x.alert) w.add("needs a look");
        Float r; synchronized (ruleC) { r = x.score >= 0 ? Float.valueOf(x.score) : ruleC.get(kindOf(x.key)); }
        if (x.reason != null && !x.reason.isEmpty()) w.add(x.reason + " (rule " + Math.round(x.score * 100) + " %)");
        else if (r != null && r >= 0.5f) w.add("fits the moment (" + Math.round(r * 100) + " %)");
        float use = sp.getFloat("hmTap_" + x.key, 0);
        if (use >= 1) w.add("opened about " + Math.round(use) + " times lately");
        if (w.isEmpty()) w.add(sp.getBoolean("hmRank", true) ? "a standing row, nothing pushes it up" : "a standing row");
        StringBuilder b = new StringBuilder();
        for (String s : w) { if (b.length() > 0) b.append(", "); b.append(s); }
        return b.toString();
    }

    /** a row opened: counted towards its place (a running count that halves over about two weeks) */
    static void tapped(Context c, String key) {
        android.content.SharedPreferences sp = Prefs.of(c);
        long now = System.currentTimeMillis(), at = sp.getLong("hmTapAt_" + key, now);
        float v = sp.getFloat("hmTap_" + key, 0) * (float) Math.pow(0.5, (now - at) / (14 * 86400000.0)) + 1;
        sp.edit().putFloat("hmTap_" + key, v).putLong("hmTapAt_" + key, now).apply();
    }

    static Runnable calendar(final Context c) {
        return new Runnable() { public void run() {
            try { c.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("content://com.android.calendar/time/" + System.currentTimeMillis())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable t) { Metro.toast(c, "No calendar app"); }
        } };
    }

    static Runnable app(final Context c, final String pkg) {
        return new Runnable() { public void run() {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) { Metro.toast(c, "Not installed"); return; }
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } };
    }

    static HomeData.Row row(ArrayList<HomeData.Row> R, String key) { for (HomeData.Row x : R) if (x.key.equals(key)) return x; return null; }

    static Prof prof(final Context c, final MetroStart ms, HudRenderer.Data d, int view) {
        Prof p = new Prof();
        long now = System.currentTimeMillis();
        if (view == WORLD) return world(p, d, now);
        if (view == OPS) return ops(p, c, ms, d);
        ArrayList<HomeData.Row> R = HomeData.rows(c, ms, d);
        ArrayList<HomeData.Item> E = HomeData.events(c);
        HomeData.Row sec = row(R, "sec"), chats = row(R, "chats"), due = row(R, "due"), next = row(R, "next");
        p.scrub = true;
        // NOW: Outer Month Horizon (MON), Mid Steps (STP), Inner 24h Day Ring (DAY)
        java.util.Calendar mk = java.util.Calendar.getInstance(); mk.setTimeInMillis(now);
        int dom = mk.get(java.util.Calendar.DAY_OF_MONTH), maxD = mk.getActualMaximum(java.util.Calendar.DAY_OF_MONTH);
        p.ring[0] = dom / (float) Math.max(1, maxD); p.ringCol[0] = HomeData.CYAN; p.ringTag[0] = "MON";
        p.ring[1] = d == null || d.steps < 0 ? 0 : Math.max(0, Math.min(1, d.steps / 10000f)); p.ringCol[1] = HomeData.GREEN; p.ringTag[1] = "STP";
        p.ring[2] = HomeDial.dayMinutes(now) / 1440f; p.ringCol[2] = 0xFF565F89; p.ringTag[2] = "DAY";
        p.read(0, "MONTH", dom + "/" + maxD, (maxD - dom) + " DAYS LEFT", calendar(c));
        if (d != null && d.steps >= 0) {
            float span = Math.max(0, Math.min(1, (HomeDial.dayMinutes(now) - 420) / 900f));
            int byNow = Math.round(10000 * span), diff = d.steps - byNow;
            float usual = usualSteps(c, d);
            p.read(1, "STEPS", String.valueOf(d.steps), usual > 0 ? "USUALLY " + Math.round(usual) + " BY NOW" : "OF 10000 \u00b7 " + (span <= 0 ? "DAY NOT STARTED" : diff >= 0 ? "AHEAD " + diff : "BEHIND " + (-diff)),
                    new Runnable() { public void run() { Actions.run(c, "paths"); } });
        } else p.read(1, "STEPS", "--", "NO STEP COUNT", null);
        {
            ArrayList<HomeData.Item> timed = new ArrayList<HomeData.Item>(); int left = 0;
            for (HomeData.Item e : E) if (!e.allDay) { timed.add(e); if (e.at > now) left++; }
            long free = 0, end = HomeData.dayStart() + 22 * 3600000L;
            if (now < end) for (long[] g : DayPlan.gaps(timed, now, end)) free += g[1] - g[0];
            p.read(2, "TODAY", Ops.dur(free).toUpperCase(Locale.ROOT), "FREE \u00b7 " + left + (left == 1 ? " EVENT" : " EVENTS") + " LEFT", calendar(c));
        }
        HomeData.Item hero = null;
        for (HomeData.Item e : E) if (e.at >= now) { hero = e; break; }
        p.label = hero == null ? "NOTHING NEXT" : hero.title.toUpperCase(Locale.getDefault()); p.big = hero == null ? "--:--" : Day.hm(hero.at); p.sub = hero == null ? "" : "IN " + Ops.dur(hero.at - now).toUpperCase(Locale.ROOT);
        p.open = hero == null ? null : hero.open;
        int[] ed = {HomeData.RED, HomeData.CYAN, HomeData.BLUE, HomeData.ORANGE, HomeData.VIOLET};
        for (int i = 0; i < 5; i++) p.edges[i] = ed[i];
        p.keys[0] = "SEC"; p.keys[1] = "CHATS"; p.keys[2] = "WORLD"; p.keys[3] = "DUE"; p.keys[4] = "SYS";
        if (sec != null) { for (Object[] ln : sec.detail) p.add(0, (String) ln[0], sec.open, null); if (sec.detail.isEmpty()) p.add(0, "nothing open: the phone is as set", null, null); }
        p.heads[0] = "SECURITY · " + (sec != null && sec.alert ? sec.value.toUpperCase(Locale.ROOT) : "SECURE");
        p.vals[0] = sec != null && sec.alert ? sec.detail.size() + " open" : "secure"; p.cols[0] = sec != null && sec.alert ? HomeData.RED : Metro.DIM;
        int nc = 0;
        if (chats != null) for (Object[] ln : chats.detail) { nc++; p.add(1, (String) ln[0], (Runnable) ln[1], ln.length > 2 ? (Runnable) ln[2] : null); }
        if (nc == 0) p.add(1, "nothing waiting", null, null);
        p.heads[1] = "CHATS · " + nc + " WAITING"; p.vals[1] = String.valueOf(nc); p.cols[1] = nc > 0 ? HomeData.CYAN : Metro.DIM;
        String temp = d == null || Float.isNaN(d.wxTemp) ? "--" : Math.round(d.wxTemp) + "°";
        String city = d == null || d.wxCity == null ? "" : d.wxCity.replace(" · LIVE", "");
        p.add(2, temp + (city.isEmpty() ? "" : "  " + city.toLowerCase(Locale.getDefault())), null, null);
        long[] rn = Sky.rain;
        boolean rainy = rn != null && rn[0] > 0 && rn[0] > now - 1800000L;
        p.add(2, rainy ? "rain " + Day.hm(rn[0]) + (rn[1] > rn[0] ? "-" + Day.hm(rn[1]) : "") + (rn[0] > now ? "  in " + Ops.dur(rn[0] - now) : "  now") : "no rain coming", null, null);
        long[] sn = Ops.sun(d);
        if (sn != null) { if (sn[0] > now) p.add(2, "sunrise " + Day.hm(sn[0]), null, null); if (sn[1] > now) p.add(2, "sunset " + Day.hm(sn[1]), null, null); }
        if (Sky.warns != null && !Sky.warns.isEmpty()) p.add(2, "weather warning in force", null, null);
        p.heads[2] = "WORLD · " + temp; p.vals[2] = temp + (rainy ? " rain" : ""); p.cols[2] = rainy ? HomeData.BLUE : Metro.TEXT;
        if (next != null) for (Object[] ln : next.detail) p.add(3, (String) ln[0], (Runnable) ln[1], null);
        if (due != null) for (Object[] ln : due.detail) p.add(3, (String) ln[0], (Runnable) ln[1], null);
        if (p.decks.get(3).isEmpty()) p.add(3, "nothing today", null, null);
        p.heads[3] = "DUE · " + (due == null || due.col == Metro.DIM ? "NOTHING" : due.value.toUpperCase(Locale.getDefault()));
        p.vals[3] = due != null && due.alert ? "due" : String.valueOf(E.size()); p.cols[3] = due != null && due.alert ? HomeData.RED : Metro.TEXT;
        for (String k : new String[]{"cell", "mem", "net", "steps", "log", "music"}) {
            HomeData.Row x = row(R, k);
            if (x != null) p.add(4, x.key + "  " + x.value + (x.right.isEmpty() ? "" : "  " + x.right), x.open, null);
        }
        p.heads[4] = "SYS · CELL " + (d == null ? "--" : d.battery + "%"); p.vals[4] = d == null ? "--" : d.battery + "%"; p.cols[4] = d != null && d.battery <= 15 && !d.charging ? HomeData.RED : Metro.TEXT;
        if (view == FOCUS) return focus(p, c, ms, d, now, E, R);
        return p;
    }

    /** WORLD: the temperature in today's range, the cloud, the sun's day; the weather as the hero; rain, wind, sun, aurora, transit */
    static Prof world(Prof p, HudRenderer.Data d, long now) {
        p.scrub = false;
        float t = d == null ? Float.NaN : d.wxTemp, hi = d == null ? Float.NaN : d.wxHi, lo = d == null ? Float.NaN : d.wxLo;
        p.ring[0] = Float.isNaN(t) || Float.isNaN(hi) || hi <= lo ? 0.5f : Math.max(0, Math.min(1, (t - lo) / (hi - lo))); p.ringCol[0] = HomeData.YELLOW; p.ringTag[0] = "AZM";
        p.ring[1] = d == null || Double.isNaN(d.cloud) ? 0 : (float) Math.max(0, Math.min(1, d.cloud / 100.0)); p.ringCol[1] = HomeData.BLUE; p.ringTag[1] = "RDR";
        long[] sn = Ops.sun(d);
        p.ring[2] = sn == null || now < sn[0] || now > sn[1] ? 0 : (float) (now - sn[0]) / Math.max(1, sn[1] - sn[0]); p.ringCol[2] = HomeData.GREEN; p.ringTag[2] = "TRN";
        p.read(0, "TEMPERATURE", Float.isNaN(t) ? "--" : Math.round(t) + "\u00b0", Float.isNaN(hi) ? "" : "TODAY " + Math.round(lo) + "\u00b0 TO " + Math.round(hi) + "\u00b0", null);
        p.read(1, "CLOUD", d == null || Double.isNaN(d.cloud) ? "--" : Math.round(d.cloud) + "%", d == null || d.wxRh < 0 ? "" : "HUMIDITY " + d.wxRh + "%", null);
        p.read(2, "DAYLIGHT", sn == null ? "--" : now < sn[0] ? Day.hm(sn[0]) : now < sn[1] ? Ops.dur(sn[1] - now).toUpperCase(Locale.ROOT) : "SET",
                sn == null ? "NO POSITION YET" : now < sn[0] ? "SUNRISE" : now < sn[1] ? "LEFT \u00b7 SUNSET " + Day.hm(sn[1]) : "SUNRISE " + Day.hm(sn[0] + 86400000L), null);
        p.label = d == null ? "" : HudRenderer.wmo(d.wxCode); p.big = Float.isNaN(t) ? "--" : Math.round(t) + "°";
        p.sub = Float.isNaN(hi) ? "" : String.format(Locale.US, "H %.0f° L %.0f°", hi, lo);
        p.keys[0] = "RAIN"; p.keys[1] = "WIND"; p.keys[2] = "SUN"; p.keys[3] = "AURORA"; p.keys[4] = "TRANSIT";
        p.edges[0] = HomeData.BLUE; p.edges[1] = HomeData.CYAN; p.edges[2] = HomeData.YELLOW; p.edges[3] = HomeData.VIOLET; p.edges[4] = HomeData.GREEN;
        long[] rn = Sky.rain;
        boolean rainy = rn != null && rn[0] > 0 && rn[0] > now - 1800000L;
        p.vals[0] = rainy ? Day.hm(rn[0]) : "dry"; p.cols[0] = rainy ? HomeData.BLUE : Metro.DIM; p.heads[0] = "RAIN · " + (rainy ? "FROM " + Day.hm(rn[0]) : "NONE COMING");
        if (d != null && d.hrT != null && d.hrTemp != null) for (int i = 0, k = 0; i < d.hrT.length && k < 6; i++) if (d.hrT[i] >= now - 1800000L) { p.add(0, Day.hm(d.hrT[i]) + "  " + Math.round(d.hrTemp[i]) + "°" + (d.hrPop == null || i >= d.hrPop.length ? "" : "  rain " + Math.round(d.hrPop[i]) + "%"), null, null); k++; }
        if (p.decks.get(0).isEmpty()) p.add(0, "no hourly forecast yet", null, null);
        p.vals[1] = d == null || Float.isNaN(d.wxWind) ? "--" : String.format(Locale.US, "%.0f m/s", d.wxWind); p.cols[1] = Metro.TEXT; p.heads[1] = "WIND";
        if (d != null) {
            if (!Float.isNaN(d.wxWind)) p.add(1, String.format(Locale.US, "wind %.0f m/s", d.wxWind) + (Float.isNaN(d.wxWindDir) ? "" : " from " + Math.round(d.wxWindDir) + "°"), null, null);
            if (d.wxRh >= 0) p.add(1, "humidity " + d.wxRh + "%", null, null);
            if (!Double.isNaN(d.cloud)) p.add(1, "cloud " + Math.round(d.cloud) + "%", null, null);
            if (!Float.isNaN(d.freezeM)) p.add(1, "freezing level " + Math.round(d.freezeM) + " m", null, null);
        }
        if (p.decks.get(1).isEmpty()) p.add(1, "no wind data yet", null, null);
        p.vals[2] = sn == null ? "--" : now < sn[0] ? Day.hm(sn[0]) : now < sn[1] ? Day.hm(sn[1]) : "set"; p.cols[2] = HomeData.YELLOW; p.heads[2] = "SUN";
        if (sn != null) { p.add(2, "sunrise " + Day.hm(sn[0]), null, null); p.add(2, "sunset " + Day.hm(sn[1]), null, null); p.add(2, "golden hour " + Day.hm(sn[1] - 50 * 60000L), null, null); p.add(2, "daylight " + Ops.dur(sn[1] - sn[0]), null, null); }
        else p.add(2, "no position yet", null, null);
        p.vals[3] = d == null || Double.isNaN(d.kp) ? "--" : "kp " + Math.round(d.kp); p.cols[3] = d != null && !Double.isNaN(d.kp) && d.kp >= d.kpNeed ? HomeData.VIOLET : Metro.DIM; p.heads[3] = "AURORA AND THE SKY";
        if (d != null) {
            if (!Double.isNaN(d.kp)) p.add(3, "kp " + Math.round(d.kp) + (Double.isNaN(d.kpNeed) ? "" : " of " + Math.round(d.kpNeed) + " needed here") + (Double.isNaN(d.bz) ? "" : String.format(Locale.US, "  bz %.0f", d.bz)), null, null);
            for (int i = 0; i < 2; i++) { Sat.Pass ps = d.pass[i]; if (ps != null && ps.visStart > now) p.add(3, (i == 0 ? "ISS " : "Tiangong ") + Day.hm(ps.visStart) + "  up to " + Math.round(ps.maxEl) + "°", null, null); }
        }
        if (p.decks.get(3).isEmpty()) p.add(3, "nothing in the sky tonight", null, null);
        int n = 0;
        for (Transit.Dep dep : Transit.deps) { if (dep.at < now - 60000L) continue; if (n == 0) p.vals[4] = Day.hm(dep.at); p.add(4, Day.hm(dep.at) + "  " + dep.line + " → " + dep.dest + (dep.delay > 0 ? "  +" + dep.delay : ""), null, null); if (++n >= 6) break; }
        if (n == 0) { p.vals[4] = "--"; p.add(4, "no departures near you", null, null); }
        p.cols[4] = n == 0 ? Metro.DIM : HomeData.GREEN; p.heads[4] = "TRANSIT · NEAREST STOP";
        return p;
    }

    /** FOCUS: the day's tasks and events as rings, the next event as the hero; events, tasks, bills, the focus timer and chats */
    static Prof focus(Prof p, final Context c, final MetroStart ms, HudRenderer.Data d, long now, ArrayList<HomeData.Item> E, ArrayList<HomeData.Row> R) {
        p.scrub = false;                                              // FOCUS owns execution rings (no duplicate 24h day ring)
        for (int i = 0; i < 5; i++) p.decks.get(i).clear();
        ArrayList<String[]> G = Tasks.all(c);
        int done = 0; for (String[] g : G) if ("1".equals(g[0])) done++;
        int vaultOpen = Vault.on(c) ? Vault.todos(c).size() : 0;
        int totTasks = G.size() + vaultOpen;
        p.ring[0] = totTasks == 0 ? 0 : done / (float) totTasks; p.ringCol[0] = HomeData.VIOLET; p.ringTag[0] = "WK7";
        boolean fOn = FocusTimer.running(c);
        Long fTodayMs = FocusTimer.perDay(FocusTimer.sessions(c)).get(Days.day(now));
        int fMin = fTodayMs == null ? 0 : (int) (fTodayMs / 60000L);
        long fPlanMs = Math.max(1, Prefs.num(Prefs.of(c), "ftPlan", 25)) * 60000L;
        p.ring[1] = fOn ? Math.max(0.05f, Math.min(1f, (FocusTimer.until(c) - now) / (float) fPlanMs))
                : Math.max(0f, Math.min(1f, fMin / 120f));
        p.ringCol[1] = HomeData.CYAN; p.ringTag[1] = "FOC";
        p.ring[2] = totTasks == 0 ? 0 : done / (float) totTasks; p.ringCol[2] = HomeData.GREEN; p.ringTag[2] = "TSK";
        p.read(0, "WEEKLY", FocusTimer.streak(FocusTimer.perDay(FocusTimer.sessions(c)), Days.day(now)) + "D STREAK", "MON-SUN FOCUS CADENCE", null);
        p.read(1, "FOCUS", fOn ? Ops.dur(Math.max(60000L, FocusTimer.until(c) - now)).toUpperCase(Locale.ROOT) : fMin + " MIN", fOn ? "SESSION LEFT" : "OF 120 MIN GOAL", null);
        p.read(2, "TASKS", done + "/" + totTasks, (totTasks - done) + " OPEN", app(c, "com.google.android.apps.tasks"));
        p.keys[0] = "EVENTS"; p.keys[1] = "TASKS"; p.keys[2] = "BILLS"; p.keys[3] = "FOCUS"; p.keys[4] = "CHATS";
        p.edges[0] = HomeData.ORANGE; p.edges[1] = HomeData.CYAN; p.edges[2] = HomeData.RED; p.edges[3] = HomeData.VIOLET; p.edges[4] = HomeData.GREEN;
        for (HomeData.Item e : E) p.add(0, Day.hm(e.at) + "  " + e.title, e.open, null);
        if (E.isEmpty()) p.add(0, "no events today", null, null);
        p.vals[0] = String.valueOf(E.size()); p.cols[0] = Metro.TEXT; p.heads[0] = "EVENTS · " + E.size() + " TODAY";
        int open = 0;
        for (int i = 0; i < G.size(); i++) {
            final int gi = i; String[] g = G.get(i);
            boolean dn = "1".equals(g[0]); if (!dn) open++;
            p.add(1, (dn ? "[x] " : "[ ] ") + g[2], new Runnable() { public void run() { Tasks.toggle(c, gi); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); } }, null);
        }
        if (G.isEmpty()) p.add(1, "no tasks: add one in a pinned task tile", null, null);
        p.vals[1] = String.valueOf(open); p.cols[1] = open > 0 ? HomeData.CYAN : Metro.DIM; p.heads[1] = "TASKS · " + open + " OPEN";
        int today = Days.day(now), nb = 0;
        for (String[] b : Bills.list(c)) { try { if (Integer.parseInt(b[0]) == today) { nb++; p.add(2, "pay " + b[1] + " " + b[2], null, null); } } catch (NumberFormatException ignored) { } }
        if (nb == 0) p.add(2, "no bills today", null, null);
        p.vals[2] = String.valueOf(nb); p.cols[2] = nb > 0 ? HomeData.RED : Metro.DIM; p.heads[2] = "BILLS · " + nb + " DUE TODAY";
        boolean on = FocusTimer.running(c);
        p.add(3, on ? "focus until " + Day.hm(FocusTimer.until(c)) + "  (tap to end)" : "start 25 minutes of focus", new Runnable() { public void run() { if (FocusTimer.running(c)) FocusTimer.finish(c, false); else FocusTimer.start(c, 25); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); } }, null);
        p.vals[3] = on ? Ops.dur(FocusTimer.until(c) - now) : "off"; p.cols[3] = on ? HomeData.VIOLET : Metro.DIM; p.heads[3] = "FOCUS";
        HomeData.Row chats = row(R, "chats");
        int nc = 0;
        if (chats != null) for (Object[] ln : chats.detail) { nc++; p.add(4, (String) ln[0], (Runnable) ln[1], ln.length > 2 ? (Runnable) ln[2] : null); }
        if (nc == 0) p.add(4, "nothing waiting", null, null);
        p.vals[4] = String.valueOf(nc); p.cols[4] = nc > 0 ? HomeData.GREEN : Metro.DIM; p.heads[4] = "CHATS · " + nc + " WAITING";
        return p;
    }

    /** OPS: the cell, the memory and the storage as rings, the condition as the hero; security, network, memory, cell, log */
    static Prof ops(Prof p, final Context c, final MetroStart ms, HudRenderer.Data d) {
        p.scrub = false;
        p.ring[0] = d == null ? 0 : Math.max(0, Math.min(1, d.battery / 100f)); p.ringCol[0] = HudFrame.TEAL; p.ringTag[0] = "BAT";
        p.ring[1] = d == null ? 0 : Math.max(0, Math.min(1, d.ramPct / 100f)); p.ringCol[1] = d != null && d.ramPct > 85 ? HomeData.RED : HomeData.BLUE; p.ringTag[1] = "RAM";
        p.ring[2] = d == null || d.total <= 0 ? 0 : Math.max(0, Math.min(1, 1f - d.free / (float) d.total)); p.ringCol[2] = HomeData.VIOLET; p.ringTag[2] = "DSK";
        cellRead(p, 0, c, ms, d);
        p.read(1, "MEMORY", d == null ? "--" : String.format(Locale.US, "%.0f%%", d.ramPct), d == null || d.ramAvail < 0 ? "" : String.format(Locale.US, "%.1f G FREE", d.ramAvail / 1073741824.0),
                new Runnable() { public void run() { if (ms != null) ms.openSys(); } });
        p.read(2, "STORAGE", d == null || d.total <= 0 ? "--" : Math.round(100 * (1 - d.free / (double) d.total)) + "%", d == null || d.total <= 0 ? "" : String.format(Locale.US, "%.1f G FREE", d.free / 1073741824.0),
                new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); } });
        Condition.State s = Condition.of(c, d);
        p.label = "CONDITION"; p.big = String.valueOf(s.level); p.sub = Condition.WORD[s.level];
        p.open = new Runnable() { public void run() { if (ms != null) ms.showCondition(); } };
        p.keys[0] = "SEC"; p.keys[1] = "NET"; p.keys[2] = "MEM"; p.keys[3] = "CELL"; p.keys[4] = "LOG";
        p.edges[0] = HomeData.RED; p.edges[1] = HomeData.CYAN; p.edges[2] = HomeData.BLUE; p.edges[3] = HomeData.GREEN; p.edges[4] = Metro.DIM;
        int issues = 0;
        try {                                                     // the issues as the dock's sec row has them: a tap opens where it is fixed, a swipe left marks it known for 30 days, with an undo
            Ops.Sec sec = Ops.security(c, d); issues = sec.issues.size();
            for (final String x : sec.issues) {
                p.add(0, x, new Runnable() { public void run() { Ops.fix(ms, c, x); } }, new Runnable() { public void run() { Ops.ackWithUndo(ms, c, x); } });
                if (x.contains("SENSING IN BACKGROUND")) try { for (Privacy.Access a : Privacy.snooping(c)) p.add(0, "  " + a.pkg + " " + (a.op == null ? "" : a.op.toLowerCase(Locale.ROOT).replace('_', ' ')), null, null); } catch (Throwable ignored) { }   // which apps, under their one issue
            }
            if (!sec.fine.isEmpty()) p.add(0, "ok: " + android.text.TextUtils.join(" · ", sec.fine).toLowerCase(Locale.ROOT), null, null);   // what is in force, one line
        } catch (Throwable ignored) { }
        p.vals[0] = issues == 0 ? "secure" : issues + " open"; p.cols[0] = issues == 0 ? Metro.DIM : HomeData.RED; p.heads[0] = "SECURITY · " + (issues == 0 ? "SECURE" : issues + " OPEN");
        if (d != null) {
            p.vals[1] = d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT); p.cols[1] = "OFFLINE".equals(d.net) ? HomeData.RED : Metro.TEXT;
            p.add(1, (d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT)) + (d.vpn ? "  vpn on" : "  vpn off"), null, null);
            p.add(1, "down " + HomeData.rate(d.rxBps) + "  up " + HomeData.rate(d.txBps), null, null);
            p.vals[2] = String.format(Locale.US, "%.0f%%", d.ramPct); p.cols[2] = d.ramPct > 85 ? HomeData.RED : Metro.TEXT;
            p.add(2, String.format(Locale.US, "memory %.0f%%", d.ramPct) + (d.ramAvail >= 0 ? String.format(Locale.US, "  %.1f G free", d.ramAvail / 1073741824.0) : ""), new Runnable() { public void run() { if (ms != null) ms.openSys(); } }, null);
            if (d.total > 0) p.add(2, String.format(Locale.US, "storage %.1f G free of %.0f", d.free / 1073741824.0, d.total / 1073741824.0), null, null);
            p.vals[3] = d.battery + "%"; p.cols[3] = d.battery <= 15 && !d.charging ? HomeData.RED : Metro.TEXT;
            p.add(3, "cell " + d.battery + "%" + (d.charging ? " charging" : ""), null, null);
            if (!Float.isNaN(d.pwrW)) p.add(3, String.format(Locale.US, "power %.1f W %s", d.pwrW, d.pwrIn ? "in" : "out"), null, null);
            if (!Float.isNaN(d.tempC)) p.add(3, String.format(Locale.US, "temperature %.0f°", d.tempC), null, null);
            if (d.charging && d.fullInMs > 0) p.add(3, "full in " + Ops.dur(d.fullInMs), null, null);
        } else { p.vals[1] = "--"; p.vals[2] = "--"; p.vals[3] = "--"; }
        p.heads[1] = "NETWORK"; p.heads[2] = "MEMORY AND STORAGE"; p.heads[3] = "CELL AND HEAT";
        for (String ln : Incidents.lines(c, 8)) p.add(4, ln, null, null);
        p.vals[4] = String.valueOf(Incidents.today(c)); p.cols[4] = Metro.DIM; p.heads[4] = "LOG · TODAY";
        for (int i = 0; i < 5; i++) if (p.decks.get(i).isEmpty()) p.add(i, "nothing to show", null, null);
        return p;
    }

    // ================================================================ the bar

    /** how many things in a view want a look, for its number on the bar */
    static int badge(Context c, HudRenderer.Data d, int view) {
        long now = System.currentTimeMillis();
        try {
            if (view == NOW) return Ops.waiting().size();
            if (view == WORLD) { long[] rn = Sky.rain; return Sky.warns.size() + (rn != null && rn[0] > 0 && rn[0] - now < 3600000L && rn[1] > now ? 1 : 0); }
            if (view == FOCUS) {
                int n = 0, today = Days.day(now);
                for (String[] g : Tasks.all(c)) { if ("1".equals(g[0])) continue; long dl = 0; try { dl = Long.parseLong(g[1]); } catch (NumberFormatException ignored) { } if (dl > 0 && dl - now < 3600000L) n++; }
                for (String[] b : Bills.list(c)) { try { if (Integer.parseInt(b[0]) == today) n++; } catch (NumberFormatException ignored) { } }
                return n;
            }
            return Ops.security(c, d).issues.size();              // background sensing is already one of the issues
        } catch (Throwable t) { return 0; }
    }
}
