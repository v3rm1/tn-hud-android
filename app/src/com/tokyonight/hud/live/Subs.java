package com.tokyonight.hud.live;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;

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

    /** the active notifications of one of TN-HUD's own entries: {"title · text", PendingIntent or null} */
    static java.util.ArrayList<Object[]> list(Context c, String className) {
        java.util.ArrayList<Object[]> out = new java.util.ArrayList<Object[]>();
        String entry = className.substring(className.lastIndexOf('.') + 1);
        try {
            for (StatusBarNotification s : ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).getActiveNotifications()) {
                Notification n = s.getNotification();
                if (n == null || (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE | Notification.FLAG_GROUP_SUMMARY)) != 0) continue;
                String sub = n.extras == null ? null : n.extras.getString(KEY);
                if (sub == null || sub.isEmpty()) sub = MAIN;
                if (!sub.equals(entry)) continue;
                CharSequence t = n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TEXT);
                out.add(new Object[]{(t == null ? "" : t) + (x == null || x.length() == 0 ? "" : " \u00b7 " + x), n.contentIntent});
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** clear one of TN-HUD's own entries' notifications */
    static void clear(Context c, String className) {
        String entry = className.substring(className.lastIndexOf('.') + 1);
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            for (StatusBarNotification s : nm.getActiveNotifications()) {
                Notification n = s.getNotification();
                if (n == null || (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE | Notification.FLAG_GROUP_SUMMARY)) != 0) continue;
                String sub = n.extras == null ? null : n.extras.getString(KEY);
                if (sub == null || sub.isEmpty()) sub = MAIN;
                if (sub.equals(entry)) nm.cancel(s.getTag(), s.getId());
            }
        } catch (Throwable ignored) { }
    }

    private static final HashMap<String, Integer> counts = new HashMap<String, Integer>();
    private static long at, linkAt = -1;

    /** how many of TN-HUD's own notifications this entry (a component class name) has: not the ongoing ones, not a summary */
    static synchronized int badge(Context c, String className) {
        long now = System.currentTimeMillis();
        if (now - at > 1500 || linkAt != Link.at) {
            at = now; linkAt = Link.at; counts.clear();
            try {
                StatusBarNotification[] a = ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).getActiveNotifications();
                for (StatusBarNotification s : a) {
                    Notification n = s.getNotification();
                    if (n == null || (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE | Notification.FLAG_GROUP_SUMMARY)) != 0) continue;
                    String sub = n.extras == null ? null : n.extras.getString(KEY);
                    if (sub == null || sub.isEmpty()) sub = MAIN;
                    Integer k = counts.get(sub); counts.put(sub, k == null ? 1 : k + 1);
                }
            } catch (Throwable ignored) { }
        }
        int i = className.lastIndexOf('.');
        Integer n = counts.get(i >= 0 ? className.substring(i + 1) : className);
        return n == null ? 0 : n;
    }
}
