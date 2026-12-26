package com.tokyonight.hud.link;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Which notifications come down as a pop-up, by Android's own rules for its own (peeks), and the picture one brings. */
final class Peek {
    private Peek() { }
    static final long DAY = 86400000L;

    /** pure: important enough, let through by Do Not Disturb, not a player, not told to be silent within its group, not an update that asks to alert only once, not from yesterday */
    static boolean peeks(int importance, boolean passes, boolean noPeek, boolean suspended, boolean player, boolean summary, boolean children, boolean mutedInGroup, boolean againButOnce, long age, boolean running) {
        return importance >= 4 && passes && !noPeek && !suspended && !player && !(summary && children) && !mutedInGroup && !againButOnce && (age < DAY || running);
    }

    static boolean of(NotificationListenerService s, StatusBarNotification sbn, NotificationListenerService.RankingMap rm, boolean seen) {
        Notification n = sbn.getNotification(); Bundle x = n.extras; NotificationListenerService.Ranking r = new NotificationListenerService.Ranking(); boolean known = rm != null && rm.getRanking(sbn.getKey(), r), summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
        int imp = known ? r.getImportance() : n.priority >= Notification.PRIORITY_HIGH ? 4 : 3, group = n.getGroupAlertBehavior(); boolean kids = false;
        if (summary) { StatusBarNotification[] all = s.getActiveNotifications(); if (all != null) for (StatusBarNotification o : all) if (o.getGroupKey().equals(sbn.getGroupKey()) && (o.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) == 0) kids = true; }
        boolean muted = n.getGroup() != null && (summary ? group == Notification.GROUP_ALERT_CHILDREN : group == Notification.GROUP_ALERT_SUMMARY), once = seen && (n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0, running = n.fullScreenIntent != null || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        return peeks(imp, !known || r.matchesInterruptionFilter(), known && (r.getSuppressedVisualEffects() & android.app.NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK) != 0, known && android.os.Build.VERSION.SDK_INT >= 28 && r.isSuspended(), x != null && x.containsKey(Notification.EXTRA_MEDIA_SESSION), summary, kids, muted, once, n.when > 0 && x != null && x.getBoolean(Notification.EXTRA_SHOW_WHEN, false) ? System.currentTimeMillis() - n.when : 0, running);
    }

    /** the picture it brings (a photo message, a screenshot), small enough for a broadcast, or null */
    static byte[] picture(Context c, Notification n) {
        try {
            Bundle x = n.extras; if (x == null) return null; Object p = x.get(Notification.EXTRA_PICTURE); Bitmap b = p instanceof Bitmap ? (Bitmap) p : null;
            if (b == null) { Object i = x.get("android.pictureIcon"); if (i instanceof android.graphics.drawable.Icon) { android.graphics.drawable.Drawable d = ((android.graphics.drawable.Icon) i).loadDrawable(c); if (d instanceof android.graphics.drawable.BitmapDrawable) b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap(); } }
            if (b == null) { Parcelable[] ms = x.getParcelableArray(Notification.EXTRA_MESSAGES); if (ms != null && ms.length > 0 && ms[ms.length - 1] instanceof Bundle) { Bundle m = (Bundle) ms[ms.length - 1]; android.net.Uri u = m.getParcelable("uri"); String t = m.getString("type"); if (u != null && t != null && t.startsWith("image/")) b = read(c, u); } }
            if (b == null || b.getWidth() < 2) return null; if (b.getConfig() == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false); float k = Math.min(1, 640f / Math.max(b.getWidth(), b.getHeight())); if (k < 1) b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            for (int q = 80; q >= 40; q -= 20) { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, q, o); if (o.size() < 150000) return o.toByteArray(); } return null;
        } catch (Throwable t) { android.util.Log.w("tnhud", "picture of a pop-up", t); return null; }                  // (a picture that can't be read is left out, the pop-up comes all the same)
    }
    private static Bitmap read(Context c, android.net.Uri u) throws java.io.IOException {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; java.io.InputStream a = c.getContentResolver().openInputStream(u); try { BitmapFactory.decodeStream(a, null, o); } finally { if (a != null) a.close(); }
        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / 640))); o.inJustDecodeBounds = false; a = c.getContentResolver().openInputStream(u); try { return BitmapFactory.decodeStream(a, null, o); } finally { if (a != null) a.close(); }
    }

    /** where the queue goes on after the song that plays: by the player's own mark, else by its title; -1 when it can't be told */
    static int next(long[] id, String[] title, long active, String playing) {
        for (int k = 0; k < id.length; k++) if (active >= 0 && id[k] == active) return k + 1;
        for (int k = 0; k < id.length; k++) if (playing != null && playing.equals(title[k])) return k + 1;
        return -1;
    }
}
