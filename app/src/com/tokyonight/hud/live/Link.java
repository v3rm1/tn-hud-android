package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Parcelable;

import java.util.HashMap;
import java.util.Map;

/**
 * Last state pushed by the optional companion app (TN-HUD Link, which holds notification access):
 * badges per package, recent notifications, the active media session, Do Not Disturb.
 * Kept in memory (same process as the wallpaper and the launcher); listeners are told on the main thread.
 */
final class Link {
    static final String PKG = "com.tokyonight.hud.link", CMD = "com.tokyonight.hud.LINK_CMD", PERM = "com.tokyonight.hud.permission.LINK";

    interface Listener { void onLink(); }

    static volatile long at;                  // wall time of the last push, 0 = never
    static volatile boolean access;
    static final Map<String, Integer> badges = new HashMap<String, Integer>();
    static String[] nKey = new String[0], nPkg = new String[0], nApp = new String[0], nTitle = new String[0], nText = new String[0];
    static long[] nWhen = new long[0];
    static boolean[] nClear = new boolean[0], nReply = new boolean[0];
    static boolean[] nConv = new boolean[0]; static int[] nRank = new int[0]; static String[] nSub = new String[0];   // Android's conversation flag and ranking
    static String[][] nSmart = new String[0][], nThread = new String[0][];   // suggested replies; last messages ("who\u0001text")

    /** a flat list cut into n runs by counts */
    static String[][] nest(int n, int[] cnt, String[] flat) {
        String[][] o = new String[n][];
        int pos = 0;
        for (int k = 0; k < n; k++) {
            int c = cnt != null && k < cnt.length ? Math.max(0, cnt[k]) : 0;
            if (pos + c > flat.length) c = Math.max(0, flat.length - pos);
            o[k] = java.util.Arrays.copyOfRange(flat, pos, pos + c);
            pos += c;
        }
        return o;
    }

    static String[][] nActT = new String[0][]; static PendingIntent[][] nActI = new PendingIntent[0][];   // each notification's own buttons   // nReply: has an inline-reply action
    static int[] nImp = new int[0];                                       // importance 1 min .. 4 high (TN-HUD Link 8+)
    static PendingIntent[] nIntent = new PendingIntent[0];
    static String mPkg, mApp, mTitle, mArtist, mAlbum;
    static int mState;                       // PlaybackState constants: 3 playing, 2 paused
    static long mPos, mPosAt, mDur; static float mSpeed = 1f;
    static volatile android.graphics.Bitmap mArt;     // album art of the active session (TN-HUD Link 3+), null if none
    static byte[] mArtBytes;
    static int dnd;                          // NotificationListenerService interruption filter (1 = all)

    private static final java.util.List<Listener> listeners = new java.util.ArrayList<Listener>();

    static synchronized void listen(Listener l, boolean add) { if (add) { if (!listeners.contains(l)) listeners.add(l); } else listeners.remove(l); }

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(PKG, 0); return true; } catch (Exception e) { return false; }
    }

    static boolean live() { return access && at > 0 && System.currentTimeMillis() - at < 6 * 3600000L; }

    static int badge(String pkg) {
        if (pkg == null || !live()) return 0;
        synchronized (badges) { Integer n = badges.get(pkg); return n == null ? 0 : n; }
    }

    static boolean mediaActive() { return live() && mTitle != null && (mState == 3 || mState == 2 || mState == 6); }

    /** called by LinkRx on the main thread */
    static void update(Intent i) {
        at = i.getLongExtra("at", System.currentTimeMillis());
        access = i.getBooleanExtra("access", false);
        if (access) {
            String[] bp = i.getStringArrayExtra("bPkg"); int[] bn = i.getIntArrayExtra("bN");
            synchronized (badges) {
                badges.clear();
                if (bp != null && bn != null) for (int k = 0; k < bp.length && k < bn.length; k++) badges.put(bp[k], bn[k]);
            }
            nKey = orEmpty(i.getStringArrayExtra("nKey")); nPkg = orEmpty(i.getStringArrayExtra("nPkg")); nApp = orEmpty(i.getStringArrayExtra("nApp"));
            nTitle = orEmpty(i.getStringArrayExtra("nTitle")); nText = orEmpty(i.getStringArrayExtra("nText"));
            long[] w = i.getLongArrayExtra("nWhen"); nWhen = w == null ? new long[0] : w;
            boolean[] cl = i.getBooleanArrayExtra("nClear"); nClear = cl == null ? new boolean[0] : cl;
            boolean[] rp = i.getBooleanArrayExtra("nReply"); nReply = rp == null ? new boolean[0] : rp;   // absent from Link v1
            int[] ip = i.getIntArrayExtra("nImp"); nImp = ip == null ? new int[0] : ip;
            int[] an = i.getIntArrayExtra("nActN");                 // the notifications' own buttons (Link v10+)
            String[] at = orEmpty(i.getStringArrayExtra("nActT"));
            Parcelable[] ai = i.getParcelableArrayExtra("nActI");
            int nn = nKey.length, pos = 0;
            String[][] T = new String[nn][]; PendingIntent[][] P = new PendingIntent[nn][];
            for (int k = 0; k < nn; k++) {
                int c = an != null && k < an.length ? an[k] : 0;
                T[k] = new String[0]; P[k] = new PendingIntent[0];
                if (c <= 0 || ai == null || pos + c > at.length || pos + c > ai.length) { pos += Math.max(0, c); continue; }
                T[k] = new String[c]; P[k] = new PendingIntent[c];
                for (int q = 0; q < c; q++) { T[k][q] = at[pos + q]; P[k][q] = ai[pos + q] instanceof PendingIntent ? (PendingIntent) ai[pos + q] : null; }
                pos += c;
            }
            nActT = T; nActI = P;
            boolean[] cv = i.getBooleanArrayExtra("nConv"); nConv = cv == null ? new boolean[0] : cv;   // Link v12+
            int[] rk = i.getIntArrayExtra("nRank"); nRank = rk == null ? new int[0] : rk;
            nSub = orEmpty(i.getStringArrayExtra("nSub"));             // Link v13+
            nSmart = nest(nn, i.getIntArrayExtra("nSmN"), orEmpty(i.getStringArrayExtra("nSmT")));    // Link v11+
            nThread = nest(nn, i.getIntArrayExtra("nThN"), orEmpty(i.getStringArrayExtra("nThT")));
            Parcelable[] pi = i.getParcelableArrayExtra("nIntent");
            nIntent = new PendingIntent[pi == null ? 0 : pi.length];
            for (int k = 0; k < nIntent.length; k++) nIntent[k] = pi[k] instanceof PendingIntent ? (PendingIntent) pi[k] : null;
            mPkg = i.getStringExtra("mPkg"); mApp = i.getStringExtra("mApp"); mTitle = i.getStringExtra("mTitle");
            mArtist = i.getStringExtra("mArtist"); mAlbum = i.getStringExtra("mAlbum");
            mState = i.getIntExtra("mState", 0); mPos = i.getLongExtra("mPos", 0); mPosAt = i.getLongExtra("mPosAt", 0);
            mDur = i.getLongExtra("mDur", 0); mSpeed = i.getFloatExtra("mSpeed", 1f);
            byte[] art = i.getByteArrayExtra("mArt");              // TN-HUD Link 3+: album art as JPEG
            if (art == null) { mArtBytes = null; mArt = null; }
            else if (mArtBytes == null || !java.util.Arrays.equals(art, mArtBytes)) {
                mArtBytes = art;
                try { mArt = android.graphics.BitmapFactory.decodeByteArray(art, 0, art.length); } catch (Throwable t) { mArt = null; }
            }
            dnd = i.getIntExtra("dnd", 1);
        } else {
            synchronized (badges) { badges.clear(); }
            nActT = new String[0][]; nActI = new PendingIntent[0][];
            nKey = new String[0]; nPkg = nKey; nApp = nKey; nTitle = nKey; nText = nKey; nWhen = new long[0]; nClear = new boolean[0]; nReply = nClear; nIntent = new PendingIntent[0];
            mTitle = null; mPkg = null; mArt = null; mArtBytes = null;
        }
        Listener[] ls;
        synchronized (Link.class) { ls = listeners.toArray(new Listener[0]); }
        for (Listener l : ls) try { l.onLink(); } catch (Throwable ignored) { }
    }

    static String[] orEmpty(String[] a) { return a == null ? new String[0] : a; }

    static void send(Context c, String cmd, String key, int mode) { send(c, cmd, key, mode, null); }

    /** inline reply through the notification's own reply action (Link v2+) */
    static void reply(Context c, String key, String text) { send(c, "reply", key, 0, text); }

    static void send(Context c, String cmd, String key, int mode, String text) {
        try {
            Intent i = new Intent(CMD).setComponent(new ComponentName(PKG, PKG + ".LinkCmdRx")).putExtra("cmd", cmd);
            if (key != null) i.putExtra("key", key);
            if (text != null) i.putExtra("text", text);
            i.putExtra("mode", mode);
            c.sendBroadcast(i, PERM);
        } catch (Throwable ignored) { }
    }
}
