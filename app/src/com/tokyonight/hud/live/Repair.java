package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;

/**
 * "Fix it": looks over what TN-HUD depends on (notification access, accessibility, usage access, calendar and location, Termux and
 * the vault queue, the incident log) and acts. What is safe it does at once (write the waiting vault captures); what needs you
 * (a permission) it names and offers as one plate that opens the right settings page. plan() is pure (RepairTest).
 */
final class Repair {
    private Repair() { }

    static boolean is(String l) {
        return l != null && l.matches("^(?:fix it|fix this|fix tn-?hud|fix yourself|diagnose(?: yourself| tn-?hud| the phone| it)?|self[- ]?repair|what'?s wrong(?: with (?:you|tn-?hud|it))?|is (?:everything|tn-?hud) (?:ok|okay|working|fine)|health check|repair)[?.! ]*$");
    }

    /** one finding: what is wrong, and the settings action that fixes it (null: nothing to open) */
    static final class Fix { final String problem, action; Fix(String problem, String action) { this.problem = problem; this.action = action; } }

    /** from the facts to the findings, in the order they matter */
    static ArrayList<Fix> plan(boolean listener, boolean access, boolean usage, boolean calendar, boolean location, boolean termuxInstalled, boolean termuxAllowed, int vaultWaiting, int incidents) {
        ArrayList<Fix> F = new ArrayList<Fix>();
        if (!listener) F.add(new Fix("notification access is off: no notifications, no rows from messages", "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
        if (!access) F.add(new Fix("the accessibility service is off: no lock screen layer, shade, volume chord or macros", "android.settings.ACCESSIBILITY_SETTINGS"));
        if (!usage) F.add(new Fix("usage access is off: no battery causes, usual app or replay apps", "android.settings.USAGE_ACCESS_SETTINGS"));
        if (!calendar) F.add(new Fix("calendar permission is off: no events, no leave-by, no morning card", "app"));
        if (!location) F.add(new Fix("location permission is off: no places, transit stops or arrivals", "app"));
        if (termuxInstalled && !termuxAllowed) F.add(new Fix("Termux is installed but TN-HUD may not run commands in it: " + Termux.SETUP, null));
        if (!termuxInstalled && vaultWaiting > 0) F.add(new Fix(vaultWaiting + " captures wait for Termux, which is not installed", null));
        if (incidents >= 5) F.add(new Fix(incidents + " failures logged in the last hour (see the sys sheet's log)", null));
        return F;
    }

    static void run(final Context c, Extra.Out o) {
        boolean listener = false, access = ShadeService.instance != null, usage = false, cal, loc;
        try {
            String en = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            listener = en != null && en.contains(c.getPackageName());
        } catch (Throwable e) {
            listener = false;
        }
        try {
            android.app.AppOpsManager ao = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            usage = ao != null && ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable e) { usage = false; }
        cal = c.checkSelfPermission("android.permission.READ_CALENDAR") == 0;
        loc = c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0;
        int waiting = Vault.waiting(c);
        ArrayList<String> inc = Incidents.lines(c, 8);
        ArrayList<Fix> F = plan(listener, access, usage, cal, loc, Termux.installed(c), Termux.allowed(c), waiting, inc.size());
        StringBuilder b = new StringBuilder();
        if (waiting > 0 && Vault.on(c)) { Vault.flush(c); b.append("done: wrote ").append(waiting).append(" waiting captures to the vault\n"); }
        if (F.isEmpty()) b.append(inc.isEmpty() ? "Everything TN-HUD needs is on, and nothing has failed lately." : "Permissions are all on. Recent failures:");
        for (Fix f : F) b.append("\u2022 ").append(f.problem).append('\n');
        if (F.isEmpty() && !inc.isEmpty()) for (int i = 0; i < inc.size() && i < 3; i++) b.append('\n').append(inc.get(i));
        o.text(b.toString().trim());
        for (final Fix f : F) {
            if (f.action == null) continue;
            o.plate("OPEN SETTINGS", new Runnable() { public void run() {
                try {
                    Intent i = f.action.equals("app") ? new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + c.getPackageName())) : new Intent(f.action);
                    c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable e) { Incidents.fail(c, "repair open", e); }
            } });
            break;
        }
    }
}
