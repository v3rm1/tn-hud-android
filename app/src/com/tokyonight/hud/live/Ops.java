package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The command centre's readouts: what the security, vitals and timeline tiles show, the conversations waiting, the data
 * used today, and the small marks other tiles carry (how old their data is, where you are and for how long, when the
 * battery runs out or is full). All from data TN-HUD already has; nothing here asks the network.
 *
 *   security   open issues, worst first: an app using the camera, microphone or location in the background today; on a
 *              Wi-Fi that is not home or work without a VPN; private DNS off; no screen lock; USB or wireless
 *              debugging on; a security patch older than 90 days. With none: SECURE, and what is in force.
 *   waiting    conversations in the notifications, oldest first, with how long each has waited
 *   data today bytes over Wi-Fi and mobile since midnight (NetworkStatsManager, needs usage access), read on a worker
 *              at most every 5 minutes
 *   sun        today's sunrise and sunset where you are (the Sun's altitude crossing -0.833°), once a day
 *   age        when a tile's data last came in (weather, space weather, notifications); "LIVE" under 2 minutes
 */
final class Ops {
    private Ops() { }

    // ---------------------------------------------------------------- security
    static final class Sec { final ArrayList<String> issues = new ArrayList<String>(), fine = new ArrayList<String>(); }
    static Sec sec; static long secAt;

    static Sec security(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (sec != null && now - secAt < 30000L) return sec;
        Sec s = new Sec();
        try {
            int sn = Privacy.snooping(c).size();
            if (sn > 0) s.issues.add(sn + (sn == 1 ? " APP" : " APPS") + " SENSING IN BACKGROUND");
        } catch (Throwable ignored) { }
        String at = null;
        try { at = Places.fix == null ? null : Places.at(c, Places.fix); } catch (Throwable ignored) { }
        if (d != null && "WIFI".equals(d.net) && !d.vpn && at == null) s.issues.add("OPEN WI-FI WITHOUT VPN");
        else if (d != null && d.vpn) s.fine.add("VPN ON");
        try {
            String mode = android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
            String host = android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_specifier");
            if ("hostname".equals(mode) && host != null) s.fine.add("DNS " + host.replaceFirst("^dns\\.", "").replaceFirst("\\..*$", "").toUpperCase(Locale.ROOT));
            else s.issues.add("PRIVATE DNS OFF");
        } catch (Throwable ignored) { }
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && !km.isDeviceSecure()) s.issues.add("NO SCREEN LOCK");
        } catch (Throwable ignored) { }
        try {
            boolean usb = android.provider.Settings.Global.getInt(c.getContentResolver(), "adb_enabled", 0) == 1;
            boolean wifi = android.provider.Settings.Global.getInt(c.getContentResolver(), "adb_wifi_enabled", 0) == 1;
            if (wifi) s.issues.add("WIRELESS DEBUGGING ON"); else if (usb) s.issues.add("USB DEBUGGING ON");
        } catch (Throwable ignored) { }
        try {
            String p = android.os.Build.VERSION.SECURITY_PATCH;     // "2026-11-01"
            java.util.Date pd = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(p);
            long days = (now - pd.getTime()) / 86400000L;
            if (days > 90) s.issues.add("PATCH " + days + " DAYS OLD"); else s.fine.add("PATCH " + p.substring(0, 7));
        } catch (Throwable ignored) { }
        sec = s; secAt = now;
        return s;
    }

    // ---------------------------------------------------------------- conversations waiting
    /** {name, how long it has waited ("2H", "25M")}, oldest first */
    private static ArrayList<String[]> waitC; private static long waitAt, waitLink = -1;   // kept while the notifications are the same, 30 s at most: asked on every frame of a State-coloured grid

    static synchronized ArrayList<String[]> waiting() {
        long t = System.currentTimeMillis();
        if (waitC != null && waitLink == Link.at && t - waitAt < 30000L) return waitC;
        ArrayList<String[]> w = waiting0();
        waitC = w; waitAt = t; waitLink = Link.at;
        return w;
    }

    private static ArrayList<String[]> waiting0() {
        ArrayList<long[]> idx = new ArrayList<long[]>();
        for (int i = 0; i < Link.nConv.length; i++) if (Link.nConv[i] && i < Link.nWhen.length && Link.nWhen[i] > 0) idx.add(new long[]{Link.nWhen[i], i});
        java.util.Collections.sort(idx, new java.util.Comparator<long[]>() { public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); } });
        ArrayList<String[]> out = new ArrayList<String[]>();
        long now = System.currentTimeMillis();
        for (long[] e : idx) {
            int i = (int) e[1];
            String who = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i].replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim() : "";
            if (who.isEmpty()) continue;
            out.add(new String[]{who.split(" ")[0].toUpperCase(Locale.getDefault()), age(e[0], now)});
        }
        return out;
    }

    // ---------------------------------------------------------------- data used today
    static volatile long[] netToday; static volatile long netAt; static volatile boolean netBusy;

    /** {Wi-Fi bytes, mobile bytes} since midnight, or null (no usage access yet, or still reading) */
    static long[] netToday(final Context c) {
        long now = System.currentTimeMillis();
        if (!netBusy && now - netAt > 5 * 60000L && android.os.Build.VERSION.SDK_INT >= 23) {
            netBusy = true; netAt = now;
            final Context ac = c.getApplicationContext();
            new Thread(new Runnable() { public void run() {
                try {
                    android.app.usage.NetworkStatsManager nm = (android.app.usage.NetworkStatsManager) ac.getSystemService(Context.NETWORK_STATS_SERVICE);
                    java.util.Calendar k = java.util.Calendar.getInstance();
                    k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
                    long from = k.getTimeInMillis(), to = System.currentTimeMillis();
                    long w = 0, m = 0;
                    try { android.app.usage.NetworkStats.Bucket b = nm.querySummaryForDevice(android.net.ConnectivityManager.TYPE_WIFI, null, from, to); w = b.getRxBytes() + b.getTxBytes(); } catch (Throwable ignored) { }
                    try { android.app.usage.NetworkStats.Bucket b = nm.querySummaryForDevice(android.net.ConnectivityManager.TYPE_MOBILE, null, from, to); m = b.getRxBytes() + b.getTxBytes(); } catch (Throwable ignored) { }
                    netToday = new long[]{w, m};
                } catch (Throwable ignored) { } finally { netBusy = false; }
            } }, "tnhud-netuse").start();
        }
        return netToday;
    }

    static String bytes(long b) {
        return b >= 1L << 30 ? String.format(Locale.US, "%.1f GB", b / 1073741824.0) : b >= 1L << 20 ? String.format(Locale.US, "%.0f MB", b / 1048576.0) : String.format(Locale.US, "%.0f KB", b / 1024.0);
    }

    // ---------------------------------------------------------------- the Sun today
    static long[] sun; static long sunDay; static double sunLat;

    /** {sunrise, sunset} today where you are (0 when it doesn't rise or set) */
    static long[] sun(HudRenderer.Data d) {
        if (d == null || Double.isNaN(d.obsLat)) return null;
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
        long day = k.getTimeInMillis();
        if (sun != null && sunDay == day && Math.abs(sunLat - d.obsLat) < 0.5) return sun;
        long rise = 0, set = 0;
        double prev = Double.NaN;
        for (long t = day; t <= day + 86400000L; t += 300000L) {
            double alt = Astro.pos(Astro.SUN, t, d.obsLat, d.obsLon)[0];
            if (!Double.isNaN(prev)) {
                if (prev < -0.833 && alt >= -0.833 && rise == 0) rise = t;
                if (prev >= -0.833 && alt < -0.833 && set == 0) set = t;
            }
            prev = alt;
        }
        sun = new long[]{rise, set}; sunDay = day; sunLat = d.obsLat;
        return sun;
    }

    // ---------------------------------------------------------------- where, the battery, and how old
    /** "@home 4h12 · 3.2 km on foot": where you are, how long since you got there, how far you walked or ran today */
    static String place(Context c) {
        StringBuilder b = new StringBuilder();
        String at = null;
        try { at = Places.fix == null ? null : Places.at(c, Places.fix); } catch (Throwable ignored) { }
        b.append(at != null ? "@" + at : Places.fix != null ? "@out" : "@--");
        long now = System.currentTimeMillis();
        if (at != null && at.equals(Places.arrived) && Places.arrivedAt > 0 && now - Places.arrivedAt < 7 * 86400000L) b.append(' ').append(dur(now - Places.arrivedAt));
        try {
            java.util.Calendar k = java.util.Calendar.getInstance();
            k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0);
            float km = 0;
            for (Tracker.Track t : Tracker.week(c, 0)) if (t.start >= k.getTimeInMillis() && !"RIDE".equals(t.kind)) km += t.km;   // on foot: a ride is a bike, bus or train
            if (km >= 0.1f) b.append(String.format(Locale.US, " · %.1f km on foot", km));
        } catch (Throwable ignored) { }
        return b.toString();
    }

    /** "battery empty ~02:40" / "full 22:15", or null */
    static String battery(Context c, HudRenderer.Data d) {
        if (d == null) return null;
        try {
            if (d.charging) return d.fullInMs > 0 ? "full " + Days.hm(System.currentTimeMillis() + d.fullInMs) : null;
            long u = Learn.batteryUntil(c, d);
            return u > 0 ? "empty ~" + (Day.sameDay(u, 0) ? "" : "tomorrow ") + Days.hm(u) : null;
        } catch (Throwable t) { return null; }
    }

    /** when a tile's data last came in, or 0 for tiles that are worked out on the spot */
    static long dataAt(int kind, HudRenderer.Data d) {
        if (d == null) return 0;
        switch (kind) {
            case MetroStart.K_WX: case MetroStart.K_RAIN: case MetroStart.K_DRY: case MetroStart.K_CLOUD: case MetroStart.K_WIND: case MetroStart.K_WARN:
                return d.wxUpd;
            case MetroStart.K_AURORA: case MetroStart.K_BZ: case MetroStart.K_XRAY:
                return d.swUpd;
            case MetroStart.K_FEED: case MetroStart.K_CHAT: case MetroStart.K_UNANS:
                return Link.at;
            default: return 0;
        }
    }

    /** a tile with nothing to report right now (its empty state): on the pivots you arrange, it takes a small square
     *  until it has something (Tile.collapsed); now leaves such tiles out by itself */
    static boolean empty(Context c, int kind) {
        try {
            switch (kind) {
                case MetroStart.K_WARN: return Sky.warns == null || Sky.warns.isEmpty();
                case MetroStart.K_UNANS: return Moments.unanswered(c) == null && waiting().isEmpty();
                case MetroStart.K_SNOOP: return Privacy.snooping(c).isEmpty();
                case MetroStart.K_RAIN: return Sky.rain == null;
                case MetroStart.K_UNUSUAL: return Learn.unusual(c) == null;
                default: return false;
            }
        } catch (Throwable t) { return false; }
    }

    /** the line under the ops pivot's name: "secure · 1.2 GB today · 2 chats waiting" */
    static String opsLine(Context c, HudRenderer.Data d) {
        Sec s = security(c, d);
        StringBuilder b = new StringBuilder(s.issues.isEmpty() ? "secure" : s.issues.size() + (s.issues.size() == 1 ? " open issue" : " open issues"));
        long[] nt = netToday(c);
        if (nt != null) b.append(" \u00b7 ").append(bytes(nt[0] + nt[1]).toLowerCase(Locale.ROOT)).append(" today");
        int w = waiting().size();
        if (w > 0) b.append(" \u00b7 ").append(w).append(w == 1 ? " chat waiting" : " chats waiting");
        return b.toString();
    }

    /** the line under the sky pivot's name: "mannheim · 4° light rain · kp 3" */
    static String skyLine(HudRenderer.Data d) {
        if (d == null) return "waiting for the HUD";
        StringBuilder b = new StringBuilder(d.wxCity != null ? d.wxCity.replace(" \u00B7 LIVE", "").toLowerCase(Locale.getDefault()) : "no location");
        if (!Float.isNaN(d.wxTemp)) b.append(" \u00b7 ").append(Math.round(d.wxTemp)).append('\u00b0');
        if (!Double.isNaN(d.kp)) b.append(String.format(Locale.US, " \u00b7 kp %.0f", d.kp));
        long[] rn = Sky.rain; long now = System.currentTimeMillis();
        if (rn != null) b.append(" \u00b7 ").append(rn[0] <= now + 60000L ? "raining" : "rain " + Days.hm(rn[0]));
        return b.toString();
    }

    static String age(long at, long now) {
        long s = Math.max(0, now - at) / 1000;
        return s < 120 ? "LIVE" : s < 3600 ? (s / 60) + "M" : s < 86400 ? (s / 3600) + "H" : (s / 86400) + "D";
    }

    /** every duration on the tiles in one form: "41m", "2h05", "3d04h" (in caps: "41M", "2H05"; Ops.DUR) */
    static String dur(long ms) { return min(Math.max(0, ms) / 60000); }

    static String min(long m) {
        if (m >= 1440) return (m / 1440) + "d" + ((m / 60) % 24 < 10 ? "0" : "") + (m / 60) % 24 + "h";
        return m >= 60 ? (m / 60) + "h" + (m % 60 < 10 ? "0" : "") + (m % 60) : m + "m";
    }

    static String MIN(long m) { return min(m).toUpperCase(Locale.ROOT); }
}
