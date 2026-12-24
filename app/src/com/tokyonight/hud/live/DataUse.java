package com.tokyonight.hud.live;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/** When a large download is fine: map data waits for Wi-Fi and for a journey to end; what is stored shows meanwhile. */
final class DataUse {
    private DataUse() { }

    static volatile boolean last; static volatile long at = -60000L;

    /** a network that isn't paid by volume is up. A VPN is passed over: it calls itself metered even on Wi-Fi */
    static boolean unmetered(Context c) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - at < 10000) return last;                         // the terrain asks for every point
        boolean ok = false;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && !nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) ok = true;
            }
        } catch (RuntimeException e) { ok = false; }
        last = ok; at = now;
        return ok;
    }

    /** whether new map areas may be downloaded: not on mobile data, and not in a car, bus or train (a new area every minute) */
    static boolean mayMap(Context c) {
        int m = Habits.mode();
        return m != Habits.M_CAR && m != Habits.M_TRANSIT && unmetered(c);
    }
}
