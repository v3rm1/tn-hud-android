package com.tokyonight.hud.live;

import android.app.Notification;


/**
 * TN-HUD's own notifications by the sub-app they belong to. All of them come from one package, so the app list's badge
 * (Link.badge, by package) showed the same count on every TN-HUD entry. Alerts.notify tags each notification with the
 * entry its caller belongs to (the caller's class: Kitchen, Pantry and Shopping are the Kitchen app, Fuji, Geotag and
 * Postcard the Camera app, Bonds, Gifts and Buzz the Dossier, Caller and InCall the Dialler; anything else is TN-HUD's
 * own entry, Settings); the app list counts the active notifications with its entry's tag.
 */
final class Subs {
    private Subs() { }

    static final String KEY = "tnSub", MAIN = "SetWallpaper";

    /** the entry (its component's class name after the package) the class of a notification's caller belongs to */
    static String of(String cls) {
        int i = cls.lastIndexOf('.'); if (i >= 0) cls = cls.substring(i + 1);
        int d = cls.indexOf('$'); if (d >= 0) cls = cls.substring(0, d);
        switch (cls) {
            case "Kitchen": case "KitchenAct": case "Pantry": case "Shopping": case "SharedList": case "InSeason": case "Ferment": case "FermentAct": case "Dinner": return "Kitchen";
            case "InCall": case "Caller": case "CallAct": case "DialerAct": return "DialerAct";
            case "Bonds": case "Gifts": case "Buzz": case "Nudge": case "BuzzAct": case "People": case "DossierAct": return "DossierAct";
            case "Fuji": case "FujiAct": case "Geotag": case "GeotagAct": case "Postcard": case "PostcardAct": return "FujiAct";
            default: return MAIN;
        }
    }

    /** the notification for the entry of whoever called (the first frame outside Alerts and Subs) */
    static Notification tag(Notification n, StackTraceElement[] st) {
        String sub = MAIN;
        for (StackTraceElement e : st) {
            String c = e.getClassName();
            if (c.endsWith(".Alerts") || c.endsWith(".Subs") || c.startsWith("java.") || c.startsWith("android.")) continue;
            sub = of(c); break;
        }
        return tag(n, sub);
    }

    static Notification tag(Notification n, String sub) {
        try { if (n.extras != null) n.extras.putString(KEY, sub); } catch (Throwable ignored) { }
        return n;
    }

}
