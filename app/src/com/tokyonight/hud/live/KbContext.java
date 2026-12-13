package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Address;
import android.location.Geocoder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Context chips for TnKeyboard: smart replies from the active chat app's notification, plus ETA, leave-by,
 * free calendar windows, and home address loaded off the main thread and cached for 90 seconds.
 */
final class KbContext {
    private KbContext() { }

    static volatile ArrayList<String[]> ctx = new ArrayList<String[]>();
    static volatile long ctxAt;
    static volatile boolean ctxBusy;

    static ArrayList<String> smartReplies(Context c, SharedPreferences sp, String pkg) {
        ArrayList<String> out = new ArrayList<String>();
        try {
            if (pkg == null) return out;
            int best = -1; long at = -1;
            for (int i = 0; i < Link.nKey.length; i++) if (pkg.equals(i < Link.nPkg.length ? Link.nPkg[i] : null) && i < Link.nReply.length && Link.nReply[i]) {
                long w = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                if (w >= at) { at = w; best = i; }
            }
            if (best >= 0) for (String r : Moments.replies(c, sp, best, null)) out.add(r);
        } catch (Throwable ignored) { }
        return out;
    }

    static void load(final TnKeyboard kb) {
        long now = System.currentTimeMillis();
        if (ctxBusy || now - ctxAt < 90000L) return;
        ctxBusy = true; ctxAt = now;
        final Context c = kb.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            ArrayList<String[]> out = new ArrayList<String[]>();
            try {
                long t = System.currentTimeMillis();
                long[] eta = Moments.navEta();
                if (eta != null) out.add(new String[]{"ETA", "I'll be there in " + eta[1] + " min (" + Day.hm(eta[0]) + ")"});
                else {
                    Moments.Leave lv = Moments.leave(c, HudBus.data, false);
                    if (lv != null && lv.by > t - 5 * 60000L) out.add(new String[]{"LEAVE", "I'm leaving at " + Day.hm(lv.by)});
                }
            } catch (Throwable ignored) { }
            try { String f = freeTimes(c); if (f != null) out.add(new String[]{"FREE", f}); } catch (Throwable ignored) { }
            try { String a = homeAddress(c); if (a != null && !a.isEmpty()) out.add(new String[]{"HOME", a}); } catch (Throwable ignored) { }
            ctx = out; ctxAt = System.currentTimeMillis();
            kb.h.post(new Runnable() { public void run() { kb.refreshStrip(); } });
            ctxBusy = false;
        } }, "tnhud-kb-context").start();
    }

    static String freeTimes(Context c) {
        long now = System.currentTimeMillis(), day0 = HomeData.dayStart();
        ArrayList<HomeData.Item> today = HomeData.day(c, MetroStart.self, HudBus.data);
        ArrayList<HomeData.Item> tom = HomeData.dayOff(c, 1);
        StringBuilder b = new StringBuilder();
        String t1 = gapText(today, now, day0 + 22 * 3600000L), t2 = gapText(tom, day0 + 86400000L + 8 * 3600000L - 5 * 60000L, day0 + 86400000L + 20 * 3600000L);
        if (t1 != null) b.append("today ").append(t1);
        if (t2 != null) b.append(b.length() > 0 ? " and " : "").append("tomorrow ").append(t2);
        return b.length() == 0 ? null : "I'm free " + b;
    }

    static String gapText(ArrayList<HomeData.Item> L, long from, long to) {
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) if (it.kind == HomeData.EVENT && !it.allDay && it.end > it.at) ev.add(it);
        if (from >= to) return null;
        StringBuilder b = new StringBuilder(); int n = 0;
        for (long[] g : DayPlan.gaps(ev, from, to)) {
            if (g[1] - g[0] < 45 * 60000L || n >= 2) continue;
            b.append(n > 0 ? ", " : "").append(Day.hm(g[0])).append("-").append(Day.hm(g[1])); n++;
        }
        return n == 0 ? null : b.toString();
    }

    static String homeAddress(Context c) {
        double[] h0 = Places.place(c, "home");
        if (h0 == null) return null;
        SharedPreferences p = Prefs.of(c);
        String key = String.format(Locale.ROOT, "%.4f,%.4f", h0[0], h0[1]), have = Prefs.str(p, "kbHomeAddr", "");
        if (have.startsWith(key + "|")) return have.substring(key.length() + 1);
        try {
            List<Address> L = new Geocoder(c, Locale.getDefault()).getFromLocation(h0[0], h0[1], 1);
            if (L == null || L.isEmpty()) return null;
            String a = L.get(0).getAddressLine(0);
            if (a != null) p.edit().putString("kbHomeAddr", key + "|" + a).apply();
            return a;
        } catch (Throwable t) { return null; }
    }
}
