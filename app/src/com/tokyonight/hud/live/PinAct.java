package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Bundle;
import android.os.UserManager;

/** "Add to home screen" from another app: where it goes (among the apps, or also as one of the shortcuts under the home). Nothing is added before a line is tapped */
public class PinAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LauncherApps.PinItemRequest r = null;
        try { r = ((LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE)).getPinItemRequest(getIntent()); }
        catch (Throwable t) { Incidents.fail(this, "a pin request", t); }
        ShortcutInfo s = r == null || !r.isValid() || r.getRequestType() != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT ? null : r.getShortcutInfo();
        if (s == null) { finish(); return; }
        ask(r, s);
    }

    private void ask(final LauncherApps.PinItemRequest r, final ShortcutInfo s) {
        final MetroStart m = MetroStart.self;
        final String[] items = new String[m == null ? 1 : 1 + MetroStart.TRAY.length];
        items[0] = "add it to the apps";
        for (int i = 1; i < items.length; i++) { HudLauncher.App a = m.app(m.tray(i - 1)); items[i] = a == null ? "and under the home" : "and under the home, instead of " + a.label; }
        Dialog d = new Glass(this, true, null).list(Pins.name(s), "from " + from(s), items, -1, new Glass.Pick() { public void on(int w) { add(r, s, w - 1); } });
        d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { finish(); } });
        d.show();
    }

    private String from(ShortcutInfo s) {
        try { return String.valueOf(getPackageManager().getApplicationInfo(s.getPackage(), 0).loadLabel(getPackageManager())); }
        catch (android.content.pm.PackageManager.NameNotFoundException other) { return s.getPackage(); }   // an app of the work profile
    }

    private void add(LauncherApps.PinItemRequest r, ShortcutInfo s, int slot) {
        boolean ok = false;
        try { ok = r.isValid() && r.accept(); } catch (Throwable t) { Incidents.fail(this, "adding to the home screen", t); }
        if (!ok) { Metro.toast(this, "It could not be added"); return; }
        if (slot >= 0) Prefs.of(this).edit().putString(MetroStart.TRAY[slot], Pins.key(s.getPackage(), s.getId(), ((UserManager) getSystemService(USER_SERVICE)).getSerialNumberForUser(s.getUserHandle()))).apply();
        MetroStart m = MetroStart.self;
        if (m != null) { m.l.loadApps(); m.fillTray(); }
        Metro.toast(this, Pins.name(s) + " is among the apps");
    }
}
