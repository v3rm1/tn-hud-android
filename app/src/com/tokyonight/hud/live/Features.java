package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * One shared picture of the moment for every learner, and the learners' confidence:
 *
 *   features     the context as named facts, worked out once a minute: part of day, weekday or weekend, the place,
 *                moving how, Bluetooth devices, charging, headphones, quiet hours, a heavy meeting day, short sleep,
 *                in a pocket, a busy place. Every open is counted against each of them (Morph, "X" + feature), so
 *                the apps for now draw on all of them at once (naive-Bayes style), not only the time and place
 *   confidence   how much a guess rests on: the opens seen in its context (a dozen is "sure"); now tiles below 40 %
 *                draw a little dimmer and say how sure they are in their "why"
 *   teach mode   for seven days (pref lnTeachUntil), one short question a day on now: name this place, is this
 *                device your car, when do you go to bed, which app comes first in the morning
 */
final class Features {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }
    static volatile ArrayList<String> now = new ArrayList<String>(); static volatile long nowAt;

    static ArrayList<String> current(Context c) {
        if (System.currentTimeMillis() - nowAt < 60000L) return now;
        nowAt = System.currentTimeMillis();
        ArrayList<String> f = new ArrayList<String>();
        Calendar k = Calendar.getInstance();
        int hr = k.get(Calendar.HOUR_OF_DAY), dw = k.get(Calendar.DAY_OF_WEEK);
        f.add("T" + (hr < 6 ? "n" : hr < 10 ? "m" : hr < 17 ? "d" : hr < 22 ? "e" : "l"));
        f.add(dw == Calendar.SATURDAY || dw == Calendar.SUNDAY ? "Wend" : "Wday");
        String pid = Places.placeId(c); if (pid != null) f.add("P" + pid);
        f.add("M" + Habits.mode());
        f.addAll(Senses.btContexts());
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.charging) f.add("Cchg");
        if (Situ.headphones()) f.add("Hphones");
        if (Compose.quiet) f.add("Qquiet");
        if (Senses.inPocket()) f.add("Kpocket");
        try { Life.Load L = Life.load(c); if (L != null && L.hours >= 4) f.add("Lheavy"); } catch (Throwable ignored) { }
        int[] cr = Senses.crowd(c); if (cr != null && cr[1] >= 8) f.add("Rbusy");
        now = f;
        return f;
    }

    /** an open counted against every feature now */
    static void record(Context c, String key, float t) {
        for (String x : current(c)) Morph.bump("X" + x, key, t);
    }

    /** 0..1: how much the features together point at key (the mean of its share under each feature that has data) */
    static float evidence(Context c, String key) {
        float s = 0; int n = 0;
        for (String x : current(c)) {
            float tot = Morph.total("X" + x);
            if (tot < 3) continue;
            s += Math.min(1, Morph.count("X" + x, key) / tot * 4); n++;
        }
        return n == 0 ? 0 : s / n;
    }

    /** 0..1: how much has been seen in this context (a dozen opens is sure) */
    static float confidence(String[] cx) { return Math.min(1, Morph.total(cx[0]) / 12f); }

    // ================================================================ teach mode
    static boolean teaching(Context c) { return sp(c).getLong("lnTeachUntil", 0) > System.currentTimeMillis(); }

    /** today's question ({kind, text}), or null when answered today, not teaching, or nothing to ask */
    static String[] question(Context c) {
        if (!teaching(c)) return null;
        SharedPreferences p = sp(c);
        int day = (int) (System.currentTimeMillis() / 86400000L);
        if (p.getInt("lnAskedDay", -1) == day) return null;
        android.location.Location f = Places.fix;
        Habits.Place pl = f == null ? null : Habits.at(c, f);
        if (pl != null && Places.nowAt == null && !p.getBoolean("lnAskPlace_" + Habits.id(pl), false)) return new String[]{"place", "What is this place?"};
        try { for (Devices.D dv : Devices.connected()) if (dv.kind != Devices.K_CAR && !p.getBoolean("lnAskDev_" + dv.name, false)) return new String[]{"device:" + dv.name, "Is " + dv.name + " your car?"}; } catch (Throwable ignored) { }
        if (Learn.sleep(c, System.currentTimeMillis()) == null && !p.getBoolean("lnAskBed", false)) return new String[]{"bed", "When do you usually go to bed?"};
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hr >= 5 && hr < 11 && !p.getBoolean("lnAskMorning", false)) return new String[]{"morning", "Which app do you open first in the morning?"};
        return null;
    }

    /** the answer options for a question */
    static String[] options(Context c, String kind, ArrayList<String> apps) {
        if (kind.equals("place")) return new String[]{"Home", "Work", "Gym", "Shop", "Friends", "Something else"};
        if (kind.startsWith("device:")) return new String[]{"Yes, my car", "No"};
        if (kind.equals("bed")) return new String[]{"21:30", "22:00", "22:30", "23:00", "23:30", "00:00", "00:30", "01:00"};
        return apps.toArray(new String[0]);
    }

    static void answer(Context c, String kind, String a, ArrayList<String> appKeys, int which) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor e = p.edit().putInt("lnAskedDay", (int) (System.currentTimeMillis() / 86400000L));
        android.location.Location f = Places.fix;
        if (kind.equals("place")) {
            Habits.Place pl = f == null ? null : Habits.at(c, f);
            if (a.equals("Home") || a.equals("Work")) { if (f != null) Places.set(c, a.toLowerCase(Locale.ROOT), f); }
            else if (pl != null && !a.equals("Something else")) {               // the place's name, ahead of the geocoder's
                String names = p.getString("lnPlaceNames", "");
                e.putString("lnPlaceNames", Habits.id(pl) + "|" + a + (names.isEmpty() ? "" : "\n" + names));
                pl.name = a; Habits.places = null;
            }
            if (pl != null) e.putBoolean("lnAskPlace_" + Habits.id(pl), true);
        } else if (kind.startsWith("device:")) {
            String n = kind.substring(7);
            e.putBoolean("lnAskDev_" + n, true);
            if (which == 0) try { for (Devices.D dv : Devices.list()) if (dv.name.equals(n)) { dv.kind = Devices.K_CAR; Devices.save(c); } } catch (Throwable ignored) { }
        } else if (kind.equals("bed")) {
            String[] hm = a.split(":"); int m = Integer.parseInt(hm[0]) * 60 + Integer.parseInt(hm[1]); if (m < 12 * 60) m += 24 * 60;
            e.putBoolean("lnAskBed", true).putFloat("lnBedw", m).putFloat("lnBedW", m + 30).putFloat("lnWakew", m + 8 * 60 - 24 * 60).putFloat("lnWakeW", m + 8 * 60 + 30 - 24 * 60)
                    .putInt("lnSleepNw", 5).putInt("lnSleepNW", 5);
        } else if (kind.equals("morning") && which >= 0 && which < appKeys.size()) {
            e.putBoolean("lnAskMorning", true);
            Morph.load(p);
            synchronized (Morph.class) { for (int i = 0; i < 5; i++) for (String cx : Morph.ctx(c, HudBus.data)) Morph.bump(cx, "a:" + appKeys.get(which), Morph.today()); }
            Morph.save(p);
        }
        e.apply();
    }
}
