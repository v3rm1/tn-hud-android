package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The hold menus of start, out of MetroStart: a tile's menu (why it is there, more or less of it, size, stack, the
 * kind's own actions), the add-a-tile menu, the app picker and a pivot's menu. They act on start through ms.
 */
final class TileMenus {
    final MetroStart ms;

    TileMenus(MetroStart ms) { this.ms = ms; }

    void tileMenu(final MetroStart.Tile t0) {
        final MetroStart.Tile t = t0.orig != null ? t0.orig : t0;            // auto-arranged: act on the saved tile
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (ms.page == ms.P_START && t.kind != ms.K_SITU) {                // "now": steer the rules, nothing to arrange
            final String key = Morph.key(t);
            final HudLauncher.App na = t.kind == ms.K_APP ? ms.app(t.key) : null;
            if (na != null) for (final Object[] sc : na.work ? new ArrayList<Object[]>() : ms.l.shortcuts(na)) { items.add("\u203A " + sc[0]); acts.add(new Runnable() { public void run() { ms.l.startShortcut(sc[1]); } }); }
            final MetroStart.Tile tn = t0;
            String wh0 = Compose.whyOf(key);
            if (wh0 != null && !wh0.isEmpty()) { final String w0 = wh0; items.add("Why: " + wh0 + (t0.conf < 0.9f ? " (a guess)" : "")); acts.add(new Runnable() { public void run() { Metro.toast(ms.l, w0); } }); }
            items.add("Not now"); acts.add(new Runnable() { public void run() { ms.awayTile(tn); } });   // off now here for three hours
            if (ms.nowTiles.indexOf(t0) == 0) { items.add("Peek an hour ahead"); acts.add(new Runnable() { public void run() { ms.peek(); } }); }
            items.add("More of this here"); acts.add(new Runnable() { public void run() { Learn.tileYes(ms.l, key, 3); Morph.record(ms.l, key); ms.recomposeNow(); } });
            items.add("Less of this here"); acts.add(new Runnable() { public void run() { Morph.record(ms.l, "-" + key); Morph.record(ms.l, "-" + key); Learn.tileNo(ms.l, key, 3); ms.recomposeNow(); } });   // counts against it in this context
            final boolean pin = Compose.set(ms.sp, "nwPin").contains(key);
            items.add(pin ? "Let the moment decide" : "Always here"); acts.add(new Runnable() { public void run() { Compose.toggle(ms.sp, "nwPin", key, !pin); ms.recomposeNow(); } });
            if (t.kind == ms.K_ROUTINE) { items.add("No thanks"); acts.add(new Runnable() { public void run() { ms.sp.edit().putBoolean("lnAutoQuietAsked", true).apply(); ms.recomposeNow(); } }); }
            items.add("Never here"); acts.add(new Runnable() { public void run() { Compose.toggle(ms.sp, "nwHide", key, true); Compose.toggle(ms.sp, "nwPin", key, false); ms.recomposeNow(); } });
            if (!Compose.set(ms.sp, "nwHide").isEmpty()) { items.add("Bring back hidden tiles"); acts.add(new Runnable() { public void run() { ms.sp.edit().remove("nwHide").apply(); ms.recomposeNow(); } }); }
            if (na != null) { items.add("App info"); acts.add(new Runnable() { public void run() { try { ms.l.la.startAppDetailsActivity(na.cn, na.user, null, null); } catch (Throwable ignored) { } } }); }
            ms.l.glass().list(na != null ? na.label : ms.kindName(t.kind), items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
            return;
        }
        if (!ms.frozen() && t0.kind != ms.K_SITU && !t0.guest) {           // stacks: put this tile on another, take one out, undo
            final ArrayList<MetroStart.Tile> L0 = ms.cur();
            items.add("Stack onto\u2026"); acts.add(new Runnable() { public void run() { ms.stackOnto(t, L0); } });
            if (t.stack != null && !t.stack.isEmpty()) {
                final int fi = t.face % t.faces();
                if (fi > 0) { final MetroStart.Tile top = t.stack.get(fi - 1); items.add("Take out \u201c" + ms.tileName(top) + "\u201d"); acts.add(new Runnable() { public void run() {
                    t.stack.remove(top); if (t.stack.isEmpty()) t.stack = null; t.face = 0; L0.add(Math.max(0, L0.indexOf(t)) + 1, top); ms.saveCur(); ms.refresh();
                } }); }
                items.add("Unstack all"); acts.add(new Runnable() { public void run() {
                    int at = L0.indexOf(t); L0.addAll(at + 1, t.stack); t.stack = null; t.face = 0; ms.saveCur(); ms.refresh();
                } });
            }
        }
        if (t0.guest && !ms.frozen()) { items.add("Pin here"); acts.add(new Runnable() { public void run() { ms.tiles.add(0, new MetroStart.Tile(t0.kind, t0.size, t0.key)); ms.save(); ms.morph(); } }); }
        final HudLauncher.App a = t.kind == ms.K_APP ? ms.app(t.key) : null;
        if (a != null) {
            for (final Object[] sc : a.work ? new ArrayList<Object[]>() : ms.l.shortcuts(a)) {   // the app's own short menu
                items.add("\u203A " + sc[0]); acts.add(new Runnable() { public void run() { ms.l.startShortcut(sc[1]); } });
            }
            items.add("Open " + a.label); acts.add(new Runnable() { public void run() { ms.l.launch(a); } });
            items.add("App info"); acts.add(new Runnable() { public void run() { try { ms.l.la.startAppDetailsActivity(a.cn, a.user, null, null); } catch (Throwable ignored) { } } });
        }
        final boolean ro = ms.frozen();
        if (ro) {
            items.add("Unfreeze start"); acts.add(new Runnable() { public void run() { ms.sp.edit().putBoolean("msFrozen", false).apply(); ms.refresh(); } });
            String head = a != null ? a.label : ms.kindName(t.kind);
            ms.l.glass().list(head, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
            return;
        }
        if (ms.isOwn(ms.page) && !t0.guest) {
            final String fk = ms.pivotName(ms.page) + "\t" + Morph.key(t);
            final boolean fl = Compose.set(ms.sp, "pvFlex").contains(fk);
            items.add(fl ? "Keep this in place" : "Let this move with the moment"); acts.add(new Runnable() { public void run() {
                Compose.toggle(ms.sp, "pvFlex", fk, !fl);
                if (!fl) Metro.toast(ms.l, "It trades places with the flexible tiles next to it");
                if (ms.grid != null) ms.grid.downAt = 0;
                ms.recompose();
            } });
        }
        if (ms.page != ms.P_START && t.kind >= ms.K_WIND && t.kind != ms.K_WIDGET) {
            items.add("Pin to start"); acts.add(new Runnable() { public void run() {
                ms.tiles.add(new MetroStart.Tile(t.kind, t.size, null)); ms.save(); Metro.toast(ms.l, "Pinned to start");
            } });
        }
        if (t.kind == ms.K_MUSIC && Link.mPkg != null) {
            items.add("Open player"); acts.add(new Runnable() { public void run() { ms.openPkg(Link.mPkg); } });
        }
        if (t.kind == ms.K_SHELL) {
            items.add("Command\u2026"); acts.add(new Runnable() { public void run() { ms.shellMenu(t); } });
            items.add("Schedule\u2026 (" + TermuxKit.TRIGGERS[TermuxKit.trigger(ms.sp, ms.shellCmd(t))] + ")"); acts.add(new Runnable() { public void run() { ms.scheduleMenu(t); } });
            items.add("Open full output"); acts.add(new Runnable() { public void run() { TermuxKit.show(ms.l, "$ shell", TermuxKit.out.containsKey(ms.shellCmd(t)) ? TermuxKit.out.get(ms.shellCmd(t)) : "nothing yet"); } });
        }
        if (t.kind == ms.K_GIGS) {
            items.add("New task\u2026"); acts.add(new Runnable() { public void run() { ms.addGig(); } });
            items.add("Clear done tasks"); acts.add(new Runnable() { public void run() {
                ArrayList<String[]> G = ms.gigs(), K = new ArrayList<String[]>(); for (String[] g : G) if (!"1".equals(g[0])) K.add(g); ms.saveGigs(K); ms.grid.invalidate();
            } });
        }
        if (t.kind == ms.K_PLACE) { items.add("Set place\u2026"); acts.add(new Runnable() { public void run() { ms.setPlace(t); } }); }
        if (t.kind == ms.K_CONTACT) {
            items.add("Message"); acts.add(new Runnable() { public void run() { ms.message(t); } });
            items.add("Dossier"); acts.add(new Runnable() { public void run() {
                android.net.Uri u = People.byNumber(ms.l, ms.contact(t)[1]);
                if (u != null) People.open(ms.l, u); else Metro.toast(ms.l, "Not in your contacts");
            } });
            items.add("Edit contact"); acts.add(new Runnable() { public void run() { ms.editContact(t); } });
            items.add("Change contact\u2026"); acts.add(new Runnable() { public void run() { ms.pickContact(t); } });
        }
        if (t.kind == ms.K_COUNT) {
            items.add("\u2212 1"); acts.add(new Runnable() { public void run() { ms.count(t, -1); } });
            items.add("Reset to 0"); acts.add(new Runnable() { public void run() { ms.count(t, Integer.MIN_VALUE); } });
            items.add("Rename\u2026"); acts.add(new Runnable() { public void run() {
                ms.askText("counter name", ms.counter(t)[0], new MetroStart.NameCb() { public void on(String n) { t.key = ms.enc(n + "|" + ms.counter(t)[1]); ms.saveCur(); ms.grid.invalidate(); } });
            } });
        }
        if (t.kind == ms.K_CHECK) {
            items.add("Add item\u2026"); acts.add(new Runnable() { public void run() { ms.addCheck(t); } });
            items.add("Speak a to-do"); acts.add(new Runnable() { public void run() { ms.speak(t, false); } });
            items.add("Speak a note to Samsung Notes"); acts.add(new Runnable() { public void run() { ms.speak(t, true); } });
            items.add("Copy the list to Samsung Notes"); acts.add(new Runnable() { public void run() {
                StringBuilder b = new StringBuilder();
                for (String[] x : ms.checks(t)) if (!x[1].trim().isEmpty()) b.append("1".equals(x[0]) ? "\u2611 " : "\u2610 ").append(x[1].trim()).append('\n');
                ms.toNotes(ms.l, "To do", b.toString().trim());
            } });
            items.add("Clear done"); acts.add(new Runnable() { public void run() {
                ArrayList<String[]> L = ms.checks(t), K = new ArrayList<String[]>(); for (String[] x : L) if (!"1".equals(x[0])) K.add(x); ms.saveChecks(t, K);
            } });
        }
        if (t.kind == ms.K_TIMER) {
            for (final int m : new int[]{1, 3, 5, 10, 15, 25, 45, 60}) { items.add("Set " + m + " min"); acts.add(new Runnable() { public void run() { t.key = String.valueOf(m); ms.saveCur(); ms.grid.invalidate(); } }); }
        }
        if (t.kind == ms.K_FEED) {                                    // the card under the finger: later, or its sender's dossier
            int ci = -1;
            for (float[] row : ms.grid.faces.feedRows) if (ms.grid.dy0 >= row[0] && ms.grid.dy0 < row[1]) ci = (int) row[2];
            if (ci >= 0 && ci < Link.nKey.length) {
                final int i = ci;
                final String who = People.msgSender(i), head = who != null ? who : Moments.str(Link.nTitle, i);
                for (final Object[] tm : Later.times(java.util.Calendar.getInstance())) {
                    items.add("Later: " + head + " \u00b7 " + tm[0].toString().toLowerCase(Locale.getDefault()));
                    acts.add(new Runnable() { public void run() {
                        if (Later.snooze(ms.l, i, (Integer) tm[1])) Metro.toast(ms.l, "Back at " + Day.hm(System.currentTimeMillis() + (Integer) tm[1] * 60000L));
                        ms.grid.invalidate();
                    } });
                }
                if (Places.place(ms.l, "home") != null || Places.wifiOf(ms.l, "home") != null) {
                    items.add("Later: " + head + " \u00b7 when home"); acts.add(new Runnable() { public void run() {
                        Later.add(ms.l, "home", Moments.str(Link.nPkg, i), Moments.str(Link.nApp, i), Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                        if (i < Link.nClear.length && Link.nClear[i]) Link.send(ms.l, "dismiss", Link.nKey[i], 0);
                        Metro.toast(ms.l, "Back when you get home");
                    } });
                }
                if (who != null) { items.add("Dossier: " + who); acts.add(new Runnable() { public void run() {
                    android.net.Uri u = People.byName(ms.l, who);
                    if (u != null) People.open(ms.l, u); else Metro.toast(ms.l, who + " isn't in your contacts");
                } }); }
            }
            items.add("Clear all notifications"); acts.add(new Runnable() { public void run() { Link.send(ms.l, "clear", null, 0); ms.grid.invalidate(); } });
        }
        if (t.kind == ms.K_WIDGET) {                                   // the widget's look, and moving it (it can't be dragged)
            final int lk = MetroWidgets.look(t);
            for (int i = 0; i < MetroWidgets.LOOKS.length; i++) if (i != lk) {
                final int li = i;
                items.add("Look: " + MetroWidgets.LOOKS[i]); acts.add(new Runnable() { public void run() { t.key = MetroWidgets.id(t) + ":" + li; ms.saveCur(); ms.refresh(); } });
            }
            final ArrayList<MetroStart.Tile> L = ms.cur();
            final int at = L.indexOf(t);
            if (at > 0) { items.add("Move earlier"); acts.add(new Runnable() { public void run() { L.remove(t); L.add(at - 1, t); ms.saveCur(); ms.refresh(); } }); }
            if (at >= 0 && at < L.size() - 1) { items.add("Move later"); acts.add(new Runnable() { public void run() { L.remove(t); L.add(at + 1, t); ms.saveCur(); ms.refresh(); } }); }
        }
        int[] allowed = t.kind == ms.K_WIDGET || t.kind == ms.K_FEED || t.kind == ms.K_SHELL || t.kind == ms.K_GIGS ? new int[]{ms.S_MEDIUM, ms.S_WIDE, ms.S_LARGE}
                : t.kind == ms.K_APP || t.kind >= ms.K_WIND || t.kind == ms.K_PHOTOS ? new int[]{ms.S_SMALL, ms.S_MEDIUM, ms.S_WIDE}
                : t.kind == ms.K_CAL || t.kind == ms.K_MUSIC ? new int[]{ms.S_MEDIUM, ms.S_WIDE}
                : t.kind == ms.K_SYS ? new int[]{ms.S_SMALL} : new int[]{ms.S_WIDE};
        String[] nm = {"Size: small", "Size: medium", "Size: wide", "Size: large"};
        for (final int z : allowed) if (z != t.size) {
            items.add(nm[z]); acts.add(new Runnable() { public void run() { t.size = z; ms.saveCur(); ms.refresh(); } });
        }
        if (ms.page != ms.P_SYS) { items.add("Unpin"); acts.add(new Runnable() { public void run() { if (t.kind == ms.K_WIDGET) ms.widgets.remove(t); ms.cur().remove(t); ms.saveCur(); ms.refresh(); } }); }
        String head = a != null ? a.label : ms.kindName(t.kind);
        ms.l.glass().list(head, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    void addMenu() {
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Integer> kinds = new ArrayList<Integer>();
        items.add("App\u2026"); kinds.add(ms.K_APP);
        items.add("Android widget\u2026"); kinds.add(ms.K_WIDGET);
        for (int k = ms.K_CLOCK; k < ms.K_ADD; k++) if (k != ms.K_APP && !ms.has(k)) { items.add(ms.KIND_NAME[k]); kinds.add(k); }
        for (int k : ms.WIDGETS) if (ms.multi(k) || !ms.has(k)) { items.add(ms.kindName(k)); kinds.add(k); }    // controls, the sky and sys tiles, as widgets
        ms.l.glass().list("Pin a tile", items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            int k = kinds.get(w);
            if (k == ms.K_APP) { pickApp(); return; }
            if (k == ms.K_WIDGET) { ms.l.pickWidget(true); return; }
            if (k == ms.K_CONTACT) { ms.pickContact(null); return; }
            if (k == ms.K_COUNT) { ms.askText("counter name", "", new MetroStart.NameCb() { public void on(String n) { ms.cur().add(new MetroStart.Tile(ms.K_COUNT, ms.S_SMALL, ms.enc(n + "|0"))); ms.saveCur(); ms.refresh(); } }); return; }
            if (k == ms.K_CHECK) { ms.askText("first item", "", new MetroStart.NameCb() { public void on(String n) { ms.cur().add(new MetroStart.Tile(ms.K_CHECK, ms.S_WIDE, ms.enc("0|" + n))); ms.saveCur(); ms.refresh(); } }); return; }
            if (k == ms.K_DEPART || k == ms.K_DEVS) { ms.cur().add(new MetroStart.Tile(k, k == ms.K_DEPART ? ms.S_WIDE : ms.S_MEDIUM, null)); ms.saveCur(); ms.refresh(); return; }
            if (k == ms.K_FTIMER) { ms.cur().add(0, new MetroStart.Tile(ms.K_FTIMER, ms.S_WIDE, "25")); ms.saveCur(); ms.refresh(); return; }
            if (k == ms.K_TIMER || k == ms.K_RINGER || k == ms.K_NETW) { ms.cur().add(new MetroStart.Tile(k, k == ms.K_NETW ? ms.S_MEDIUM : ms.S_SMALL, k == ms.K_TIMER ? "5" : null)); ms.saveCur(); ms.refresh(); return; }
            ms.cur().add(new MetroStart.Tile(k, k == ms.K_MAP ? ms.S_MEDIUM : k == ms.K_SHELL || k == ms.K_FEED || k == ms.K_GIGS || k == ms.K_THREAT || k == ms.K_PLACE ? (k == ms.K_THREAT || k == ms.K_PLACE ? ms.S_MEDIUM : ms.S_WIDE) : k == ms.K_SYS || k >= ms.K_WIND ? (k == ms.K_WX || k == ms.K_NET ? ms.S_WIDE : ms.S_SMALL) : k == ms.K_CAL || k == ms.K_MUSIC ? ms.S_MEDIUM : ms.S_WIDE, null));
            ms.saveCur(); ms.refresh();
        } }).show();
    }

    void pickApp() {
        final ArrayList<HudLauncher.App> L = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : ms.l.apps) if (!ms.l.hidden(a)) L.add(a);
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = L.get(i).label + (L.get(i).work ? " (work)" : "");
        ms.l.glass().list("Pin an app", names, -1, new Glass.Pick() { public void on(int w) {
            String key = L.get(w).key;
            if (ms.page == ms.P_START) { ms.pin(key); return; }
            for (MetroStart.Tile t : ms.cur()) if (t.kind == ms.K_APP && key.equals(t.key)) return;   // on sky or your own pivot: pin it there
            ms.cur().add(new MetroStart.Tile(ms.K_APP, ms.S_SMALL, key)); ms.saveCur(); ms.refresh();
        } }).show();
    }

    void startMenu() {
        final boolean ro = ms.frozen();
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (ms.editable()) { items.add("Pin a tile\u2026"); acts.add(new Runnable() { public void run() { addMenu(); } }); }
        if (ms.page == ms.P_START) { items.add("What was here"); acts.add(new Runnable() { public void run() { ms.showPrevious(); } }); }
        if (false) {                                               // (start's tabs: "now" has none)
            items.add("New tab\u2026"); acts.add(new Runnable() { public void run() {
                ms.askName("new tab", "", new MetroStart.NameCb() { public void on(String n) { ms.tabNames.add(n); ms.savePivots(); ms.switchTab(ms.tabNames.size() - 1); } });
            } });
            items.add("Rename tab \u201c" + ms.tabNames.get(ms.tab) + "\u201d\u2026"); acts.add(new Runnable() { public void run() {
                ms.askName("rename tab", ms.tabNames.get(ms.tab), new MetroStart.NameCb() { public void on(String n) { ms.tabNames.set(ms.tab, n); ms.savePivots(); ms.paintTabs(); } });
            } });
            if (ms.tabNames.size() > 1) { items.add("Remove tab \u201c" + ms.tabNames.get(ms.tab) + "\u201d"); acts.add(new Runnable() { public void run() { ms.removeTab(); } }); }
            if (ms.tab > 0) { items.add("Move tab left"); acts.add(new Runnable() { public void run() { ms.moveTab(-1); } }); }
            if (ms.tab < ms.tabNames.size() - 1) { items.add("Move tab right"); acts.add(new Runnable() { public void run() { ms.moveTab(1); } }); }
            items.add("Tab colours\u2026"); acts.add(new Runnable() { public void run() { ms.tabTheme(); } });
            items.add("Tab rules\u2026 (opens by itself, focus)"); acts.add(new Runnable() { public void run() { ms.tabRules(); } });
        }
        {                                                          // pivots of your own, after sky (allowed while frozen too)
            items.add("Add a pivot\u2026"); acts.add(new Runnable() { public void run() { ms.addPivot(); } });
            if (ms.page > ms.P_START + 1) { items.add("Move pivot left"); acts.add(new Runnable() { public void run() { ms.movePivot(-1); } }); }
            if (ms.page > ms.P_START && ms.page < ms.lastPage()) { items.add("Move pivot right"); acts.add(new Runnable() { public void run() { ms.movePivot(1); } }); }
            if (ms.isOwn(ms.page)) { items.add("Rename pivot \u201c" + ms.pivotName(ms.page) + "\u201d\u2026"); acts.add(new Runnable() { public void run() { ms.renamePivot(); } }); }
            items.add("Refresh this pivot"); acts.add(new Runnable() { public void run() { ms.refreshPivot(); } });
            if (ms.isOwn(ms.page)) { items.add("Remove pivot \u201c" + ms.pivotName(ms.page) + "\u201d"); acts.add(new Runnable() { public void run() {
                String n = ms.pivotName(ms.page);
                ms.setPage(ms.P_START);
                ms.pivotNames.remove(n); ms.extraTiles.remove(n);
                ms.sp.edit().remove("msPv_" + n).apply();
                ms.savePivots(); ms.fillHeader(); ms.glowPivots(); ms.hintText();
            } }); }
        }
        String[] modes = {"Tile colours: solid", "Tile colours: outline", "Tile colours: mono"};
        for (int m = 0; m < 3; m++) {
            final int mm = m;
            items.add((ms.sp.getInt("msTileMode", 0) == m ? "\u2713 " : "") + modes[m]);
            acts.add(new Runnable() { public void run() { ms.sp.edit().putInt("msTileMode", mm).apply(); ms.grid.invalidate(); } });
        }
        items.add(ro ? "Unfreeze start (allow edits)" : "Freeze start (no edits)");
        acts.add(new Runnable() { public void run() { ms.sp.edit().putBoolean("msFrozen", !ro).apply(); ms.refresh(); } });
        items.add("HUD settings"); acts.add(new Runnable() { public void run() { ms.l.openSettings(); } });
        ms.l.glass().list(ms.pivotName(ms.page), items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

}
