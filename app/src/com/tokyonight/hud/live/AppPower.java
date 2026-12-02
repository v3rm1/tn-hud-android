package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Battery per app since the last full charge, for the app list: Android's own estimate (dumpsys batterystats
 * --charged, "Estimated power use (mAh)", read through Shizuku) as a share of the battery's capacity. Only apps
 * that took 3 % or more are named. Read at most every 30 minutes, on a worker thread; nothing leaves the phone.
 */
final class AppPower {
    static volatile HashMap<String, Float> pct = new HashMap<String, Float>();
    static volatile long at;
    static volatile boolean busy;

    static final Pattern CAP = Pattern.compile("Capacity: ([0-9.]+)");
    static final Pattern UID = Pattern.compile("UID (u([0-9]+)a([0-9]+)|[0-9]+): ([0-9.]+)");

    static void refresh(final Context c) {
        long now = System.currentTimeMillis();
        if (busy || now - at < 30 * 60000L || !Priv.ready()) return;
        at = now; busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                String o = Priv.run("dumpsys batterystats --charged 2>/dev/null | grep -E 'Capacity:|^ *UID [u0-9]'");
                if (o == null) return;
                Matcher m = CAP.matcher(o);
                double cap = m.find() ? Double.parseDouble(m.group(1)) : 0;
                if (cap <= 0) return;
                HashMap<String, Float> P = new HashMap<String, Float>();
                android.content.pm.PackageManager pm = c.getPackageManager();
                m = UID.matcher(o);
                while (m.find()) {
                    int uid = m.group(2) != null ? Integer.parseInt(m.group(2)) * 100000 + 10000 + Integer.parseInt(m.group(3)) : Integer.parseInt(m.group(1));
                    float share = (float) (Double.parseDouble(m.group(4)) / cap * 100);
                    String[] pk = pm.getPackagesForUid(uid);
                    if (pk == null) continue;
                    for (String s : pk) { Float was = P.get(s); P.put(s, Math.max(share, was == null ? 0 : was)); }
                }
                pct = P;
            } catch (Throwable ignored) {
            } finally { busy = false; }
        } }).start();
    }

    /** "6 % battery since charge", or null under 3 % or unknown */
    static String line(String pkg) {
        Float f = pct.get(pkg);
        return f == null || f < 3 ? null : String.format(Locale.US, "%.0f %% battery since charge", f);
    }
}
