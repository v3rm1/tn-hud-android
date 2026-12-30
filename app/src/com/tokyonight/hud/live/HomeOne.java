package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;

/**
 * The one home: the ring of the day, and below it the day's thread (Threaded, DayThread), from now at its top to bedtime at the foot:
 *   HomeDial      the ring of the day, with the time and the view's line in it
 *   HomeNow       what is happening: a track, a charge that won't last, a route, someone who just wrote
 *   facts         what is out of the ordinary, in one line
 *   HomeTimeline  the rest of the day, in a window of its own; a tap on the bright view's name swaps the thread for the terminal: all the figures (HomeRows), and stays so
 *   needs         up to three figures that need you
 * The thread is brighter beside what matters now. ms.homeView is the timeline; its refresh refreshes the others (HomeTimeline.peers).
 * Also here: the short commands typed to Ask.
 */
final class HomeOne {
    private HomeOne() { }

    static View make(final MetroStart ms) {
        final HomeDial dial = new HomeDial(ms);
        final HomeNow now = new HomeNow(ms);
        final HomeTimeline tl = new HomeTimeline(ms);
        final HomeThread box = new HomeThread(ms, dial); box.day = tl;      // the ring, then the thread
        box.addView(dial, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(now, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final HomeClean.Rows facts = new HomeClean.Rows(ms, true), needs = new HomeClean.Rows(ms, false);
        box.addView(facts, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(ms.l);                      // the timeline's window
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setNestedScrollingEnabled(true);                        // at either end the page scrolls on
        sv.setVerticalFadingEdgeEnabled(true); sv.setFadingEdgeLength(ms.px(28)); sv.setFillViewport(true);      // it is told its window's height (Figure stands in what is left)
        sv.addView(tl, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tl.own = sv;
        sv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int a, int b, int c, int e, int a0, int b0, int c0, int e0) { if (e - b != e0 - b0) tl.post(new Runnable() { public void run() { tl.refresh(true); } }); } });      // the rows bid for the room there is
        int screen = ms.l.getResources().getDisplayMetrics().heightPixels;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(ms.px(240), Math.round(screen * 0.34f)));
        slp.topMargin = ms.px(6);
        box.addView(sv, slp);

        final HomeRows term = new HomeRows(ms); term.dl = dial; term.now = now;      // all the figures, in a window in the same place
        final ScrollView tsv = new ScrollView(ms.l);
        tsv.setVerticalScrollBarEnabled(false); tsv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        tsv.setNestedScrollingEnabled(true); tsv.setVerticalFadingEdgeEnabled(true); tsv.setFadingEdgeLength(ms.px(28));
        tsv.addView(term, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, slp.height);
        tlp.topMargin = ms.px(6);
        box.addView(tsv, box.indexOfChild(sv) + 1, tlp);
        term.termWin = tsv; term.timeWin = sv;
        ms.term = term;
        facts.term = needs.term = term; term.facts = facts; term.needs = needs;
        box.addView(needs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        term.home = box; term.setTerm(term.wanted());   // the thread or the terminal, as chosen

        // the window (the day's, or the figures') takes what the screen has left, so everything fits without scrolling
        final LinearLayout.LayoutParams wl = slp;
        // measured from what the page overflows by (whatever else the page holds above or below), so nothing is left to scroll
        final boolean[] hooked = {false};
        final View.OnLayoutChangeListener fit = new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            ScrollView page = ms.scroll;
            final ScrollView win = term.termOn ? tsv : sv;
            if (page == null || page.getChildCount() == 0 || win.getHeight() == 0) return;
            if (!hooked[0]) { hooked[0] = true; page.addOnLayoutChangeListener(this); }   // the page's own height changes too (the keyboard, the bars)
            int over = page.getChildAt(0).getHeight() - (page.getHeight() - page.getPaddingTop() - page.getPaddingBottom());
            int h = Math.max(ms.px(120), win.getHeight() - over);
            if (Math.abs(h - win.getHeight()) > 1) {
                wl.height = h; tlp.height = h;                     // both windows keep one height, so switching doesn't jump
                win.post(new Runnable() { public void run() { sv.setLayoutParams(wl); tsv.setLayoutParams(tlp); if (ms.scroll != null) ms.scroll.scrollTo(0, 0); } });
            }
        } };
        box.addOnLayoutChangeListener(fit);
        dial.scrubL = new HomeDial.Scrub() { public void at(long dayMs, int day) { tl.scrubTo(dayMs, day); term.at(dayMs, day); }
            public void leave(Depart.In in, long at) { term.leave(in, at); }
            public void lend(ArrayList<HomeData.Row> rows) { term.lend(rows); } };
        box.beside = new Threaded.Beside() { public void read(DayThread.Marks m) {
            long due = tl.plain.untilNext(); box.thread.tight = due < 0 ? 0.12f : DayThread.pull(due); box.beatFrom = now.now.track == null ? -1 : now.getTop() + now.now.track.centerY();
            now.now.beside(m, now.getTop(), now.getSd(), DayThread.hour(System.currentTimeMillis()));
            View win = term.termWin.getVisibility() == View.VISIBLE ? tsv : sv;
            DayThread.Marks in = new DayThread.Marks();
            if (win == sv) tl.plain.beside(in, sv.getTop() - sv.getScrollY()); else term.beside(in, tsv.getTop() - tsv.getScrollY());
            for (float[] k : in.at) m.add(Math.max(win.getTop(), k[0]), Math.min(win.getBottom(), k[1]), k[2], k[3]);
            for (DayThread.Tree k : in.trees) { k.top = win.getTop(); k.foot = win.getBottom(); m.trees.add(k); } if (needs.getVisibility() == View.VISIBLE) needs.beside(m, needs.getTop());
        } };
        View.OnScrollChangeListener moved = new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int x, int y, int ox, int oy) { box.tug(oy - y); }
        };
        sv.setOnScrollChangeListener(moved);
        tsv.setOnScrollChangeListener(moved);
        tl.peers = new HomeView[]{dial, now, term};
        ms.homeView = tl;
        return box;
    }

    // ================================================================ the chips' numbers

    /** the hourly forecast's index nearest t (within 45 minutes), or -1 */
    static int hourAt(HudRenderer.Data d, long t) {
        if (d == null || d.hrT == null || d.hrTemp == null) return -1;
        int best = -1; long bd = 45 * 60000L;
        for (int k = 0; k < d.hrT.length && k < d.hrTemp.length; k++) { long df = Math.abs(d.hrT[k] - t); if (df < bd) { bd = df; best = k; } }
        return best;
    }

    static int popAt(HudRenderer.Data d, long t) {
        int i = hourAt(d, t);
        return i < 0 || d.hrPop == null || i >= d.hrPop.length ? -1 : Math.round(d.hrPop[i]);
    }

    // ================================================================ the dock while scrubbing

    /** the dock's rows for a time t (ms) on the day `day` from today: what is on or next, the weather then, the cell by
     *  then (from the power drawn now and the charge left), when to leave, the free gap around it, the tasks due */
    static ArrayList<HomeData.Row> rowsAt(Context c, MetroStart ms, HudRenderer.Data d, long t, int day) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        long now = System.currentTimeMillis(), a = HomeData.dayAt(day);
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        try { for (HomeData.Item e : day == 0 ? HomeData.events(c) : HomeData.eventsOn(c, a)) if (!e.allDay) ev.add(e); } catch (Throwable ignored) { }
        // on, then next
        HomeData.Item on = null, next = null;
        for (HomeData.Item e : ev) {
            if (on == null && e.at <= t && e.end > t) on = e;
            else if (next == null && e.at > t) next = e;
        }
        if (on != null) {
            HomeData.Row r = new HomeData.Row("on"); r.value = on.title; r.right = "until " + Day.hm(on.end); r.col = HomeData.ORANGE; r.open = on.open;
            R.add(r);
        }
        HomeData.Row nx = new HomeData.Row("next");
        if (next != null) { nx.value = Day.hm(next.at) + " " + next.title; nx.right = "in " + Ops.dur(next.at - t); nx.open = next.open; }
        else nx.value = "nothing after";
        R.add(nx);
        // the weather then
        int i = hourAt(d, t);
        if (i >= 0) {
            HomeData.Row r = new HomeData.Row("wx");
            int pop = popAt(d, t);
            r.value = Math.round(d.hrTemp[i]) + "°" + (pop >= 20 ? " · rain " + pop + " %" : " · dry");
            R.add(r);
        }
        // the cell by then
        if (d != null && t > now) {
            String v = null, right = ""; int low = 100;
            if (d.charging) { if (d.fullInMs > 0) v = t >= now + d.fullInMs ? "full by then" : "~" + Math.round(d.battery + (100 - d.battery) * (t - now) / (float) d.fullInMs) + "% by then"; }
            else {
                long empty = emptyIn(c, d);
                if (empty > 0) {
                    int pct = Math.max(0, Math.round(d.battery * (1 - (t - now) / (float) empty)));
                    v = pct == 0 ? "flat by then" : "~" + pct + "% by then"; low = pct;
                    right = (pct - d.battery) + "";
                }
            }
            if (v != null) {
                HomeData.Row r = new HomeData.Row("cell"); r.value = v; r.right = right.replace('-', '−'); r.sure = Sure.FORECAST;
                r.col = low <= 15 ? HomeData.RED : low <= 30 ? HomeData.ORANGE : Metro.TEXT; r.alert = low <= 15;
                R.add(r);
            }
        }
        // when to leave: the timeline's leave-by lines (today's)
        if (day == 0 && ms != null && ms.homeView instanceof HomeTimeline) {
            for (HomeData.Item it : ((HomeTimeline) ms.homeView).items) if (it.kind == HomeData.LEAVE && it.at >= t - 90 * 60000L) {
                HomeData.Row r = new HomeData.Row("leave"); r.value = it.title; r.right = Day.hm(it.at); r.col = HomeData.ORANGE; r.open = it.open;
                R.add(r);
                break;
            }
        }
        // the free gap around it
        try {
            long from = Math.max(a + 7 * 3600000L, day == 0 ? Math.min(now, t) : a), to = a + 22 * 3600000L;
            HomeData.Row r = new HomeData.Row("free");
            for (long[] g : DayPlan.gaps(ev, from, to)) if (g[0] <= t && g[1] > t) { r.value = Day.hm(g[0]) + "-" + Day.hm(g[1]); r.right = Ops.dur(g[1] - g[0]); break; }
            if (r.value.isEmpty()) r.value = on != null ? "busy" : "outside the day";
            r.col = on != null ? Metro.SUB : HomeData.GREEN;
            R.add(r);
        } catch (Throwable ignored) { }
        // the tasks due that day
        try {
            int due = 0;
            for (String[] g : Tasks.all(c)) {
                if ("1".equals(g[0])) continue;
                long dl = 0; try { dl = Long.parseLong(g[1]); } catch (NumberFormatException ignored) { }
                if (dl >= a && dl < a + 86400000L) due++;
            }
            if (due > 0) { HomeData.Row r = new HomeData.Row("due"); r.value = due + (due == 1 ? " task" : " tasks") + " that day"; R.add(r); }
        } catch (Throwable ignored) { }
        return R;
    }

    /** how long the charge left lasts at the power drawn now (ms), from the charge counter at a nominal 3.85 V; -1 unknown */
    static long emptyIn(Context c, HudRenderer.Data d) {
        if (d == null || Float.isNaN(d.pwrW) || d.pwrW < 0.05f) return -1;
        try {
            android.os.BatteryManager bm = (android.os.BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            long uah = bm == null ? 0 : bm.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            if (uah <= 0 || uah == Long.MIN_VALUE) return -1;
            double wh = uah / 1e6 * 3.85;
            return Math.round(wh / d.pwrW * 3600000.0);
        } catch (Throwable t) { return -1; }
    }

    // ================================================================ replies from the timeline

    /** a chat card tapped: the suggested replies (as the pull-down's chips), type one, or open it */
    static void replySheet(final MetroStart ms, final int j) {
        final Context c = ms.l;
        if (j >= Link.nKey.length) return;
        final String key = Link.nKey[j];
        String who = People.msgSender(j);
        if (who == null) who = j < Link.nTitle.length ? Link.nTitle[j] : "reply";
        final String name = who;
        String[] sug0 = null;
        try { sug0 = Moments.replies(c, Prefs.of(c), j, null); } catch (Throwable ignored) { }
        final String[] sug = sug0 == null ? new String[0] : sug0;
        String[] items = new String[sug.length + 2];
        System.arraycopy(sug, 0, items, 0, sug.length);
        items[sug.length] = "Type a reply\u2026"; items[sug.length + 1] = "Open it";
        new Glass(c, true, null).list(name, "REPLY", items, -1, new Glass.Pick() { public void on(int w) {
            if (w < 0) return;
            if (w < sug.length) send(c, key, sug[w]);
            else if (w == sug.length) type(c, key, name);
            else for (int k = 0; k < Link.nKey.length; k++) if (Link.nKey[k].equals(key)) { ms.openNote(k); break; }
        } }).show();
    }

    static void send(Context c, String key, String text) {
        Link.reply(c, key, text);
        MetroFx.pattern(c, MetroFx.SENT);
        Metro.toast(c, "Sent");
    }

    static void type(final Context c, final String key, String name) {
        final android.widget.EditText et = new android.widget.EditText(c);
        et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM); et.setHint("reply");
        et.setTypeface(MetroShade.mono(c)); et.setTextSize(14);
        et.setPadding(Math.round(18 * c.getResources().getDisplayMetrics().density), 0, Math.round(18 * c.getResources().getDisplayMetrics().density), 0);
        et.setBackground(null);
        android.app.Dialog d = new Glass(c, true, null).sheet("Reply to " + name, et, new String[]{"Send", "Later\u2026", "Cancel"}, new Glass.Pick() { public void on(int w) {
            String t = et.getText().toString().trim();
            if (t.isEmpty()) return;
            if (w == 0) send(c, key, t);
            else if (w == 1) SendLater.of(c, key, t, null);
        } });
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        et.requestFocus();
    }

    // ================================================================ the dock's own commands

    /** free, next, leave, cell: answered at once from the phone's own figures, no model; null when q isn't one
     *  (mix <mood> is handled by the dock, as it takes a while) */
    static String command(MetroStart ms, String q) {
        Context c = ms.l;
        String w = q.trim().toLowerCase(java.util.Locale.ROOT);
        long now = System.currentTimeMillis(), a = HomeData.dayStart(), end = a + 22 * 3600000L;
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item e : HomeData.events(c)) if (!e.allDay) ev.add(e);
        StringBuilder b = new StringBuilder();
        if (w.equals("help") || w.equals("?")) {
            HomeDial.showGuide();
            if (ms.homeView != null) ms.homeView.invalidate();
            for (String[] g : DialGuide.GUIDE) b.append(g[0].isEmpty() ? "" : g[0] + ": ").append(g[1]).append('\n');
            b.append("sums     cell at 22:00   steps to 10000 / free   margin = next - now - way (a row)\n");
            b.append("rows     hold: why it is here, pin, hide, snooze\ncommands free  next  leave  cell  doctor  trim  db [stn]  food <q>  recipe [q]  cook <q>  syn <w>  etym <w>  wiki <q>  netinfo  light  dof  nd  sunpath  npf  tl  dns  travel  awake  sleep  focus  timer  alarm  tz  dl  float  cal +  claude  gem  daily  obs  mail  drive  wa  tg  routines  history  (pipe: cmd1 | cmd2)");
        } else if (w.equals("free")) {
            long sum = 0;
            if (now < end) for (long[] g : DayPlan.gaps(ev, now, end)) {
                b.append(Day.hm(g[0])).append('-').append(Day.hm(g[1])).append("  ").append(Ops.dur(g[1] - g[0])).append('\n');
                sum += g[1] - g[0];
            }
            b.append(sum == 0 ? "no free time left before 22:00" : "# " + Ops.dur(sum) + " free until 22:00");
        } else if (w.equals("next")) {
            int n = 0;
            for (HomeData.Item e : ev) if (e.end > now && n < 3) {
                b.append(Day.hm(e.at)).append("  ").append(e.title).append(e.at > now ? "  in " + Ops.dur(e.at - now) : "  on now").append('\n');
                n++;
            }
            if (n == 0) b.append("nothing more today");
        } else if (w.equals("leave")) {
            try {
                for (HomeData.Item it : HomeData.day(c, ms, HudBus.data)) if (it.kind == HomeData.LEAVE && it.at > now - 600000L) b.append(Day.hm(it.at)).append("  ").append(it.title).append(it.sub.isEmpty() ? "" : "  " + it.sub).append('\n');
            } catch (Throwable ignored) { }
            if (b.length() == 0) b.append("nowhere to be: no event with a place to leave for");
        } else if (w.equals("cell")) {
            HudRenderer.Data d = HudBus.data;
            if (d == null) return "no reading yet";
            b.append(d.battery).append('%').append(d.charging ? " charging" : "");
            if (d.charging && d.fullInMs > 0) b.append("\nfull in ").append(Ops.dur(d.fullInMs)).append(" (").append(Day.hm(now + d.fullInMs)).append(')');
            else if (!d.charging) {
                long e = emptyIn(c, d);
                if (e > 0) {
                    b.append("\n~").append(Ops.dur(e)).append(" left at ").append(String.format(java.util.Locale.US, "%.1f W", d.pwrW)).append(" (flat around ").append(Day.hm(now + e)).append(')');
                    if (now + e < Learn.bedtime(c, a)) b.append("\nplug in by ").append(Day.hm(now + e - 30 * 60000L)).append(": it won't last to your usual bedtime");
                }
            }
        } else if (w.equals("macros")) {
            return Macro.list(c);
        } else if (w.startsWith("macro ") && w.length() > 6) {
            String arg = q.trim().substring(6).trim();
            if ("stop".equalsIgnoreCase(arg) || "cancel".equalsIgnoreCase(arg)) { Macro.cancel = true; return "Stopped macro."; }
            return Macro.run(c, arg);
        } else if (w.equals("focus") || w.startsWith("focus ")) {
            String arg = w.length() > 5 ? w.substring(6).trim() : "";
            if ("off".equals(arg) || "stop".equals(arg)) { FocusTimer.finish(c, false); return "Focus off."; }
            if (arg.isEmpty()) { FocusTimer.presets(ms); return "Focus presets open."; }
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,3})(?:\\s*\\+\\s*(\\d{1,2}))?$").matcher(arg);
            if (m.find()) {
                int wm = Integer.parseInt(m.group(1)), bm = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
                boolean ok = FocusTimer.startCycle(c, wm, bm);
                return ok ? (bm > 0 ? "Focus " + wm + " + " + bm + " min cycle started." : "Focus " + wm + " min started.") : "Needs Do Not Disturb access.";
            }
            return "Usage: focus 25  or  focus 25+5  or  focus off";
        } else if (w.equals("slots") || w.startsWith("slots ")) {
            return Integrations.freeSlots(c, w.length() > 5 ? q.trim().substring(6).trim() : "");
        } else if (w.equals("claude") || w.startsWith("claude ")) {
            return Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", w.length() > 6 ? q.trim().substring(7).trim() : "");
        } else if (w.equals("gem") || w.startsWith("gem ") || w.equals("gemini") || w.startsWith("gemini ")) {
            int sp = q.trim().indexOf(' ');
            return Integrations.sendToAi(c, Integrations.PKG_GEMINI, "Gemini", sp > 0 ? q.trim().substring(sp + 1).trim() : "");
        } else if (w.startsWith("daily ") && w.length() > 6) {
            return Integrations.appendDaily(c, q.trim().substring(6).trim());
        } else if (w.equals("lastlink")) {
            return NoteExtract.lastLink(c);
        } else if (w.equals("lastaddr")) {
            return NoteExtract.lastAddr(c);
        } else if (w.startsWith("obs read ") && w.length() > 9) {
            ObsidianSheet.show(c, q.trim().substring(9).trim());
            return "Opened preview.";
        } else if (w.equals("obs") || w.startsWith("obs ")) {
            return Integrations.openObsidian(c, w.length() > 3 ? q.trim().substring(4).trim() : "");
        } else if (w.startsWith("mail ") && w.length() > 5) {
            return Integrations.gmailCompose(c, q.trim().substring(5).trim());
        } else if (w.equals("drive") || w.startsWith("drive ")) {
            return Integrations.drive(c, w.length() > 5 ? q.trim().substring(6).trim() : "");
        } else if (w.startsWith("wa ") && w.length() > 3) {
            return Integrations.chatJump(c, true, q.trim().substring(3).trim());
        } else if (w.startsWith("tg ") && w.length() > 3) {
            return Integrations.chatJump(c, false, q.trim().substring(3).trim());
        } else if (w.equals("dns") || w.startsWith("dns ")) {
            return DnsSwitch.dock(c, w.length() > 3 ? q.trim().substring(4).trim() : "");
        } else if (w.equals("travel")) {
            return TravelMode.toggle(c);
        } else if (w.equals("awake") || w.startsWith("awake ")) {
            return AwakeTimer.dock(c, w.length() > 5 ? q.trim().substring(6).trim() : "");
        } else if (w.equals("sleep") || w.startsWith("sleep ")) {
            return SleepFade.dock(c, w.length() > 5 ? q.trim().substring(6).trim() : "");
        } else if (w.equals("dof") || w.startsWith("dof ")) {
            return PhotoTools.dof(w.length() > 3 ? q.trim().substring(4).trim() : "");
        } else if (w.equals("nd") || w.startsWith("nd ")) {
            return PhotoTools.nd(c, w.length() > 2 ? q.trim().substring(3).trim() : "");
        } else if (w.equals("sunpath") || w.startsWith("sunpath ")) {
            return PhotoTools.sunpath(c, w.length() > 7 ? q.trim().substring(8).trim() : "");
        } else if (w.equals("npf") || w.startsWith("npf ")) {
            return PhotoTools.npf(w.length() > 3 ? q.trim().substring(4).trim() : "");
        } else if (w.equals("tl") || w.startsWith("tl ")) {
            return PhotoTools.timelapse(w.length() > 2 ? q.trim().substring(3).trim() : "");
        } else if (w.equals("recipe") || w.startsWith("recipe ")) {
            return RecipeVault.dockRecipe(c, w.length() > 6 ? q.trim().substring(7).trim() : "");
        } else if (w.equals("cook") || w.startsWith("cook ")) {
            return RecipeVault.dockCook(c, w.length() > 4 ? q.trim().substring(5).trim() : "");
        } else if (w.equals("doctor")) {
            return Doctor.report(c);
        } else if (w.equals("power")) {
            PowerSheet.show(ms.l);
            return "Power & System sheet open.";
        } else if (w.equals("mode") || w.startsWith("mode ")) {
            String arg = w.length() > 4 ? q.trim().substring(5).trim().toUpperCase(java.util.Locale.ROOT) : "";
            if (arg.isEmpty()) { ModeEngine.showSheet(ms.l); return "HUD Modes open."; }
            if ("OFF".equals(arg) || "CLEAR".equals(arg) || "NORMAL".equals(arg)) return ModeEngine.clear(c);
            for (String id : ModeEngine.IDS) if (id.contains(arg)) return ModeEngine.apply(c, id);
            return "Unknown mode. Try: deep work, commute, home evening, photo walk, travel, nightstand, off.";
        } else if (w.equals("inbox")) {
            c.startActivity(new android.content.Intent(c, InboxAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening Unified Inbox.";
        } else if (w.equals("photo") || w.equals("xt50")) {
            c.startActivity(new android.content.Intent(c, FujiAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening X-T50 Field Deck.";
        } else if (w.equals("brief")) {
            c.startActivity(new android.content.Intent(c, BriefAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening Daily Brief.";
        } else if (w.equals("bat") || w.equals("battery")) {
            c.startActivity(new android.content.Intent(c, BatteryAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening Battery & Thermal.";
        } else if (w.equals("pad") || w.equals("scratch")) {
            ScratchSheet.show(ms.l);
            return "Scratchpad open.";
        } else if (w.equals("paper") || w.startsWith("paper ")) {
            final String arg = w.length() > 5 ? q.trim().substring(6).trim() : "";
            if (arg.isEmpty()) return "Usage: paper <arxiv-id | doi | url>";
            return PaperCapture.capture(c, arg);
        } else if (w.equals("snapshot") || w.startsWith("snapshot ")) {
            String arg = w.length() > 8 ? q.trim().substring(9).trim().toLowerCase(java.util.Locale.ROOT) : "";
            if ("export".equals(arg)) return SnapshotSync.exportSnapshot(c);
            if ("restore".equals(arg)) return SnapshotSync.restoreSnapshot(c);
            SnapshotSync.showSheet(ms.l);
            return "Vault Config Snapshot open.";
        } else if (w.equals("clip") || w.equals("clip clear")) {
            if (w.equals("clip clear")) { ClipVault.clearUnpinned(c); return "Cleared unpinned clipboard entries."; }
            ClipVault.capture(c);
            java.util.ArrayList<ClipVault.Entry> ce = ClipVault.list(c);
            if (ce.isEmpty()) return "Clipboard vault empty.";
            StringBuilder cb = new StringBuilder();
            for (int i = 0; i < Math.min(8, ce.size()); i++) {
                ClipVault.Entry e = ce.get(i);
                if (i > 0) cb.append('\n');
                cb.append(e.pinned ? "\u2605 " : "\u00b7 ").append(e.preview());
            }
            return cb.toString();
        } else if (w.equals("routines")) {
            c.startActivity(new android.content.Intent(c, RoutinesAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening Routines.";
        } else if (w.equals("history") || w.equals("notifications")) {
            c.startActivity(new android.content.Intent(c, NoteHistoryAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening Notification history.";
        } else if (w.startsWith("float ") && w.length() > 6) {
            return FloatWin.openByName(ms.l, q.trim().substring(6).trim());
        } else if (w.startsWith("timer ") && w.length() > 6) {
            return WorldClock.setTimer(c, q.trim().substring(6).trim());
        } else if (w.startsWith("alarm ") && w.length() > 6) {
            return WorldClock.setAlarm(c, q.trim().substring(6).trim());
        } else if (w.equals("tz") || w.startsWith("tz ")) {
            return WorldClock.manage(c, w.length() > 2 ? q.trim().substring(3).trim() : "");
        } else if (w.equals("dl") || w.startsWith("dl ")) {
            String arg = w.length() > 2 ? q.trim().substring(3).trim() : "";
            if ("open".equalsIgnoreCase(arg)) { Downloads.openMyFiles(c); return "Opening My Files."; }
            return Downloads.dockSummary(c, arg);
        } else if (w.startsWith("cal + ") && w.length() > 6) {
            return EventSheet.quickAdd(c, q.trim().substring(6).trim());
        } else if (w.startsWith("cal ") && w.length() > 4) {
            String needle = w.substring(4).trim();
            HudRenderer.Data d = HudBus.data;
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale.UK);
            int hits = 0;
            if (d != null && d.evT != null) {
                for (int i = 0; i < d.evN && i < d.evT.length && hits < 8; i++) {
                    if (d.evE[i] < now || d.evT[i] == null) continue;
                    if (d.evT[i].toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                        b.append(df.format(new java.util.Date(d.evB[i]))).append("  ").append(d.evT[i]).append('\n');
                        hits++;
                    }
                }
            }
            if (hits == 0) b.append("no upcoming events matching ").append(needle);
        } else if (w.startsWith("who ") && w.length() > 4) {
            String needle = q.trim().substring(4).trim().toLowerCase(java.util.Locale.ROOT);
            int hits = 0;
            try {
                android.database.Cursor cur = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                        null, null, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC");
                if (cur != null) {
                    try {
                        while (cur.moveToNext() && hits < 6) {
                            String nm = cur.getString(0), num = cur.getString(1);
                            if (nm != null && nm.toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                                b.append(nm).append("  ").append(num == null ? "" : num).append('\n');
                                hits++;
                            }
                        }
                    } finally { cur.close(); }
                }
            } catch (Throwable ignored) { }
            if (hits == 0) b.append("no contact matching ").append(needle);
        } else if (w.equals("snips")) {
            return KbSnip.list(c);
        } else if (w.startsWith("snip ") && w.length() > 5) {
            String rest = q.trim().substring(5).trim();
            int sp = rest.indexOf(' ');
            return sp > 0 ? KbSnip.put(c, rest.substring(0, sp), rest.substring(sp + 1)) : "Usage: snip <key> <text>";
        } else if (w.startsWith("unsnip ") && w.length() > 7) {
            return KbSnip.remove(c, q.trim().substring(7).trim());
        } else return null;
        return b.toString().trim();
    }
}
