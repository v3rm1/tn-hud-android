package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * What you decide about a home row or card yourself, on top of the home's own ranking: holding a terminal row or a
 * timeline card opens a menu with why it is there (an alert, the moment's rule now, how often you open it), and lets
 * you pin it to the top of this view, hide it from this view, or snooze it until a time (in an hour, tonight,
 * tomorrow morning) or until its value changes. Pins and hides are per view (hmPin_<view>, hmHide_<view>: keys,
 * comma-separated); a snooze is per key (hmSnz_<key>: until when, or -1 with hmSnzV_<key> the value it had).
 */
final class HomeMenu {
    private HomeMenu() { }

    static final String[] SNOOZE = {"in an hour", "until tonight (18:00)", "until tomorrow morning (07:00)", "until it changes"};

    static java.util.Set<String> set(SharedPreferences sp, String k) {
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>();
        for (String x : sp.getString(k, "").split(",")) if (!x.isEmpty()) s.add(x);
        return s;
    }

    static void put(SharedPreferences sp, String k, java.util.Set<String> s) {
        StringBuilder b = new StringBuilder();
        for (String x : s) { if (b.length() > 0) b.append(','); b.append(x); }
        sp.edit().putString(k, b.toString()).apply();
    }

    /** snoozed now: a time not yet passed, or a value that hasn't changed (a changed one wakes it and clears it) */
    static boolean snoozed(SharedPreferences sp, String key, String value) {
        long u = sp.getLong("hmSnz_" + key, 0);
        if (u == 0) return false;
        if (u > 0) { if (System.currentTimeMillis() < u) return true; }
        else if (value != null && value.equals(sp.getString("hmSnzV_" + key, null))) return true;
        sp.edit().remove("hmSnz_" + key).remove("hmSnzV_" + key).apply();
        return false;
    }

    /** the rows after your own say: hidden and snoozed ones out, pinned ones first (in the order pinned) */
    static ArrayList<HomeData.Row> arrange(Context c, int view, ArrayList<HomeData.Row> R) {
        SharedPreferences sp = Prefs.of(c);
        java.util.Set<String> pin = set(sp, "hmPin_" + view), hide = set(sp, "hmHide_" + view);
        ArrayList<HomeData.Row> top = new ArrayList<HomeData.Row>(), rest = new ArrayList<HomeData.Row>(), stage = new ArrayList<HomeData.Row>();
        for (HomeData.Row x : R) {
            if (x.stage) { stage.add(x); continue; }                                       // what the phone is doing now: always first
            if (hide.contains(x.key) || (!x.alert && snoozed(sp, x.key, x.value))) continue;   // an alert breaks through a snooze
            (pin.contains(x.key) ? top : rest).add(x);
        }
        if (top.size() > 1) {
            final ArrayList<String> order = new ArrayList<String>(pin);
            java.util.Collections.sort(top, new java.util.Comparator<HomeData.Row>() { public int compare(HomeData.Row a, HomeData.Row b) { return order.indexOf(a.key) - order.indexOf(b.key); } });
        }
        top.addAll(rest);
        stage.addAll(top);
        return stage;
    }

    /** timeline cards snoozed by hand are left out */
    static ArrayList<HomeData.Item> arrangeItems(Context c, ArrayList<HomeData.Item> L) {
        SharedPreferences sp = Prefs.of(c);
        ArrayList<HomeData.Item> out = null;
        for (int i = 0; i < L.size(); i++) {
            HomeData.Item it = L.get(i);
            boolean gone = snoozed(sp, "it:" + HomeSeen.key(it), it.sub);
            if (gone && out == null) { out = new ArrayList<HomeData.Item>(L.subList(0, i)); }
            else if (!gone && out != null) out.add(it);
        }
        return out == null ? L : out;
    }

    static long until(int which) {
        Calendar k = Calendar.getInstance();
        switch (which) {
            case 0: return System.currentTimeMillis() + 3600000L;
            case 1: k.set(Calendar.HOUR_OF_DAY, 18); k.set(Calendar.MINUTE, 0); if (k.getTimeInMillis() <= System.currentTimeMillis()) k.add(Calendar.DAY_OF_MONTH, 1); return k.getTimeInMillis();
            case 2: k.add(Calendar.DAY_OF_MONTH, 1); k.set(Calendar.HOUR_OF_DAY, 7); k.set(Calendar.MINUTE, 0); return k.getTimeInMillis();
            default: return -1;
        }
    }

    static void snooze(SharedPreferences sp, String key, String value, int which) {
        long u = until(which);
        SharedPreferences.Editor e = sp.edit().putLong("hmSnz_" + key, u);
        if (u < 0) e.putString("hmSnzV_" + key, value == null ? "" : value);
        e.apply();
    }

    /** hold on a terminal row */
    static void row(final MetroStart ms, final HomeView owner, final HomeData.Row x, final int view) {
        final SharedPreferences sp = Prefs.of(ms.l);
        final java.util.Set<String> pin = set(sp, "hmPin_" + view), hide = set(sp, "hmHide_" + view);
        final boolean pinned = pin.contains(x.key);
        final int nHid = hide.size();
        final String vn = HomeViews.NAMES[view].toLowerCase(Locale.ROOT), record = Proof.line(x.key);
        final ArrayList<String> items = new ArrayList<String>(); final ArrayList<Runnable> does = new ArrayList<Runnable>();
        items.add(x.open != null ? "open" : "open (nothing to open)"); does.add(x.open);
        items.add((pinned ? "unpin from the top of " : "pin to the top of ") + vn);
        does.add(new Runnable() { public void run() {
            if (pinned) pin.remove(x.key); else pin.add(x.key);
            put(sp, "hmPin_" + view, pin);
            Undo.offer(ms, pinned ? x.key + " unpinned" : x.key + " pinned", new Runnable() { public void run() {
                java.util.Set<String> p = set(sp, "hmPin_" + view); if (pinned) p.add(x.key); else p.remove(x.key); put(sp, "hmPin_" + view, p); owner.refresh(true); } });
            owner.refresh(true);
        } });
        items.add("hide from " + vn);
        does.add(new Runnable() { public void run() {
            hide.add(x.key); put(sp, "hmHide_" + view, hide);
            Undo.offer(ms, x.key + " hidden from " + vn, new Runnable() { public void run() {
                java.util.Set<String> h = set(sp, "hmHide_" + view); h.remove(x.key); put(sp, "hmHide_" + view, h); owner.refresh(true); } });
            owner.refresh(true);
        } });
        if (!x.alert && !x.stage) {
            final boolean off = Adapt.unliked(ms.l, x.key);
            items.add(off ? "it may come up here again" : "not like this here");
            does.add(new Runnable() { public void run() { unlike(ms, owner, x, off ? -1 : 1); } });
        }
        final int norm = x.key.equals("steps") ? Norm.STEPS : x.key.equals("cell") ? Norm.CHARGE : x.key.equals("screen") ? Norm.SCREEN : x.key.equals("spend") || x.key.equals("spent") ? Norm.SPENT : -1;
        if (norm >= 0) { items.add(0, "is this normal?"); does.add(0, new Runnable() { public void run() { ms.l.startActivity(new android.content.Intent(ms.l, KnownAct.class).putExtra("which", KnownAct.NORMAL).putExtra("figure", norm)); } }); }
        items.add("snooze\u2026"); does.add(new Runnable() { public void run() { snoozeMenu(ms, owner, x.key, x.value, x.key); } });
        final boolean carried = Carry.has(ms.l, view, x.key);
        items.add(carried ? "stop carrying it over apps" : "carry it over your apps");
        does.add(new Runnable() { public void run() { if (carried) Carry.drop(ms.l, view + ":" + x.key); else Carry.add(ms.l, view, x); } });
        if (nHid > 0) { items.add("hidden rows (" + nHid + ")\u2026"); does.add(new Runnable() { public void run() { hiddenMenu(ms, owner, view); } }); }
        if (record != null) {
            items.add("its forecasts: " + record);
            does.add(new Runnable() { public void run() { ms.l.glass().message(x.label(), record.substring(0, 1).toUpperCase(Locale.ROOT) + record.substring(1)
                    + ". A forecast that keeps coming true gets a firmer line under it; one that is wrong half the time turns to dots.", new String[]{"OK"}, null).show(); } });
        }
        ms.l.glass().list(x.key + " \u00b7 " + HomeViews.why(ms.l, ms, HudBus.data, x), "WHY IT IS HERE", items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            if (w >= 0 && does.get(w) != null) does.get(w).run();
        } }).show();
    }

    /** a row pushed down at this place and in this phase of the day, or that taken back */
    static void unlike(final MetroStart ms, final HomeView owner, final HomeData.Row x, final int by) {
        Adapt.unlike(ms.l, x.key, by);
        owner.refresh(true);
        Undo.offer(ms, x.label() + (by > 0 ? " stays down here" : " may come up here"), new Runnable() { public void run() { Adapt.unlike(ms.l, x.key, -by); owner.refresh(true); } });
    }

    /** the rows hidden from this view, one list: a pick brings that row back (with an undo to hide it again) */
    static void hiddenMenu(final MetroStart ms, final HomeView owner, final int view) {
        final SharedPreferences sp = Prefs.of(ms.l);
        final ArrayList<String> keys = new ArrayList<String>(set(sp, "hmHide_" + view));
        if (keys.isEmpty()) { Metro.toast(ms.l, "Nothing hidden"); return; }
        java.util.Collections.sort(keys);
        ms.l.glass().list("hidden from " + HomeViews.NAMES[view].toLowerCase(Locale.ROOT) + " \u00b7 pick one to bring it back", "HIDDEN ROWS", keys.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            final String k = keys.get(w);
            java.util.Set<String> h = set(sp, "hmHide_" + view); h.remove(k); put(sp, "hmHide_" + view, h);
            Undo.offer(ms, k + " is back", new Runnable() { public void run() {
                java.util.Set<String> h2 = set(sp, "hmHide_" + view); h2.add(k); put(sp, "hmHide_" + view, h2); owner.refresh(true); } });
            owner.refresh(true);
        } }).show();
    }

    /** hold on a timeline card */
    static void card(final MetroStart ms, final HomeView owner, final HomeData.Item it) {
        if (it.kind == HomeData.GUESS) { if (it.at > System.currentTimeMillis()) Ghosts.event(ms.l, it); return; }
        String why = it.kind == HomeData.MOMENT ? (it.sub.isEmpty() ? "a moment worth it now" : it.sub)
                : it.id != 0 ? "on your calendar" : it.due || it.deadline > 0 ? "a task that is due" : "part of your day";
        String[] items = {it.open != null ? "open" : "open (nothing to open)", "snooze…"};
        ms.l.glass().list(it.title + " · " + why, "WHY IT IS HERE", items, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) { if (it.open != null) it.open.run(); }
            else snoozeMenu(ms, owner, "it:" + HomeSeen.key(it), it.sub, it.title);
        } }).show();
    }

    static void snoozeMenu(final MetroStart ms, final HomeView owner, final String key, final String value, final String name) {
        final SharedPreferences sp = Prefs.of(ms.l);
        ms.l.glass().list("snooze " + name, "SNOOZE", SNOOZE, -1, new Glass.Pick() { public void on(int w) {
            snooze(sp, key, value, w);
            owner.refresh(true);
            Undo.offer(ms, name + " snoozed " + SNOOZE[w].replace(" (18:00)", "").replace(" (07:00)", ""), new Runnable() { public void run() {
                sp.edit().remove("hmSnz_" + key).remove("hmSnzV_" + key).apply(); owner.refresh(true); } });
        } }).show();
    }
}
