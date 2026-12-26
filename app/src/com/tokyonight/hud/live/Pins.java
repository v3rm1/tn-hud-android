package com.tokyonight.hud.live;

import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.UserHandle;

import java.util.ArrayList;
import java.util.List;

/**
 * What other apps put on the home screen ("Add to home screen" in a browser, a chat, a playlist): each stands among the apps
 * under its own name, can be one of the three shortcuts under the home, and opens what it stands for. Android keeps the list
 * for the launcher; PinAct is where the other app's request is answered. key() and without() are pure (PinsTest).
 */
final class Pins {
    private Pins() { }

    /** in the form of an app's key (package/something#user), which Learn and the settings take apart */
    static String key(String pkg, String id, long user) { return pkg + "/!" + Integer.toHexString(id.hashCode()) + id.length() + "#" + user; }

    static List<String> without(List<String> ids, String id) { ArrayList<String> r = new ArrayList<String>(ids); r.remove(id); return r; }

    static String name(ShortcutInfo s) {
        CharSequence a = s.getShortLabel(), b = s.getLongLabel();
        return a != null && a.length() > 0 ? a.toString() : b != null && b.length() > 0 ? b.toString() : s.getPackage();
    }

    private static List<ShortcutInfo> of(HudLauncher l, String pkg, UserHandle u) {
        LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
        if (pkg != null) q.setPackage(pkg);
        List<ShortcutInfo> L = l.la.getShortcuts(q, u);
        return L == null ? new ArrayList<ShortcutInfo>() : L;
    }

    /** one user's, as entries of the app list; own: that user's apps */
    static ArrayList<HudLauncher.App> load(HudLauncher l, UserHandle u, long serial, boolean work, List<LauncherActivityInfo> own) {
        ArrayList<HudLauncher.App> out = new ArrayList<HudLauncher.App>();
        try {
            if (!l.la.hasShortcutHostPermission()) return out;         // TN-HUD is not the home app now
            for (ShortcutInfo s : of(l, null, u)) {
                if (!s.isEnabled()) continue;
                LauncherActivityInfo in = null;
                for (LauncherActivityInfo i : own) if (i.getComponentName().getPackageName().equals(s.getPackage()) && (in == null || i.getComponentName().equals(s.getActivity()))) in = i;
                if (in == null) continue;
                HudLauncher.App a = new HudLauncher.App();
                a.pin = s; a.info = in; a.cn = in.getComponentName(); a.user = u; a.work = work; a.label = name(s);
                a.key = key(s.getPackage(), s.getId(), serial);
                out.add(a);
            }
        } catch (Throwable t) { Incidents.fail(l, "pinned shortcuts", t); }
        return out;
    }

    static void remove(HudLauncher l, HudLauncher.App a) {
        try {
            String pkg = a.pin.getPackage(); ArrayList<String> ids = new ArrayList<String>();
            for (ShortcutInfo s : of(l, pkg, a.user)) ids.add(s.getId());
            l.la.pinShortcuts(pkg, without(ids, a.pin.getId()), a.user);
            android.content.SharedPreferences.Editor e = l.sp.edit();
            for (String k : new String[]{"ln_", "lh_", "lo_", "lc_", "lf_", "lt_", "gt_"}) e.remove(k + a.key);
            for (String k : MetroStart.TRAY) if (a.key.equals(l.sp.getString(k, ""))) e.remove(k);   // its place under the home goes back to the usual app
            e.apply();
        } catch (Throwable t) { Incidents.fail(l, "removing a pinned shortcut", t); l.toast("It could not be removed"); }
        l.loadApps();
    }

    static void menu(final HudLauncher l, final HudLauncher.App a) {
        final boolean hid = l.hidden(a);
        l.glass().list(a.label, "from " + a.info.getLabel(), new String[]{"Open", "Rename", hid ? "Unhide" : "Hide from the list", "Remove"}, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) l.launch(a);
            else if (w == 1) l.rename(a);
            else if (w == 2) { l.sp.edit().putBoolean("lh_" + a.key, !hid).apply(); l.filter(); }
            else remove(l, a);
        } }).show();
    }
}
