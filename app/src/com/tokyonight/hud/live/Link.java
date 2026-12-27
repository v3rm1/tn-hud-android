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
    static int[] nProg = new int[0]; static long[] nUntil = new long[0]; static String[] nBrief = new String[0];   // Link 18+: progress in thousandths (-1 none, -2 no end known), what it counts down to, a live update's short text (Live)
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
    static int[] nVis = new int[0];                                       // the visibility on the lock screen: 1 public, 0 private, -1 secret (Link 14+)
    static String[] nPub = new String[0];                                 // a private notification's public title, when it has one
    static int[] nImp = new int[0];                                       // importance 1 min .. 4 high (TN-HUD Link 8+)
    static PendingIntent[] nIntent = new PendingIntent[0];
    // Link 22+: what is snoozed, when it comes back (0: not known) and what opens it; the next songs of the player's queue
    static String[] zKey = new String[0], zPkg = zKey, zApp = zKey, zTitle = zKey, zText = zKey, qTitle = zKey; static long[] zAt = new long[0], qId = new long[0]; static PendingIntent[] zIntent = new PendingIntent[0];

    /** what Android suggests doing with notifications: the key it is for, the words, what it does (Link 16.5+) */
    static String[] sgKey = new String[0], sgWord = sgKey; static PendingIntent[] sgDoes = new PendingIntent[0];

    private static void suggested(Intent i) {
        String[] k = orEmpty(i.getStringArrayExtra("sgKey")), t = orEmpty(i.getStringArrayExtra("sgT")); Parcelable[] o = i.getParcelableArrayExtra("sgI");
        int n = o != null && o.length == k.length && t.length == k.length ? k.length : 0; PendingIntent[] pi = new PendingIntent[n]; for (int j = 0; j < n; j++) pi[j] = (PendingIntent) o[j];
        sgKey = n == 0 ? new String[0] : k; sgWord = t; sgDoes = pi;
    }

    private static void later(Intent i) {
        suggested(i);
        String[] k = orEmpty(i.getStringArrayExtra("zKey")), p = orEmpty(i.getStringArrayExtra("zPkg")), a = orEmpty(i.getStringArrayExtra("zApp")), t = orEmpty(i.getStringArrayExtra("zTitle")), x = orEmpty(i.getStringArrayExtra("zText"));
        long[] w = i.getLongArrayExtra("zAt"); Parcelable[] o = i.getParcelableArrayExtra("zIntent"); int n = k.length;
        if (w == null || o == null || p.length != n || a.length != n || t.length != n || x.length != n || w.length != n || o.length != n) { k = p = a = t = x = new String[0]; w = new long[0]; n = 0; }
        PendingIntent[] pi = new PendingIntent[n]; for (int j = 0; j < n; j++) pi[j] = (PendingIntent) o[j];
        zKey = k; zPkg = p; zApp = a; zTitle = t; zText = x; zAt = w; zIntent = pi;
        String[] q = orEmpty(i.getStringArrayExtra("qTitle")); long[] id = i.getLongArrayExtra("qId"); boolean ok = id != null && id.length == q.length;
        qTitle = ok ? q : new String[0]; qId = ok ? id : new long[0];
    }
    static String mPkg, mApp, mTitle, mArtist, mAlbum;
    static String[] mAllPkg = new String[0], mAllApp = new String[0];
    static int mState;                       // PlaybackState constants: 3 playing, 2 paused
    static long mPos, mPosAt, mDur; static float mSpeed = 1f;
    static volatile android.graphics.Bitmap mArt;     // album art of the active session (TN-HUD Link 3+), null if none
    static byte[] mArtBytes;
    static int mArtHash;
    static int dnd;                          // NotificationListenerService interruption filter (1 = all)

    private static final java.util.List<Listener> listeners = new java.util.ArrayList<Listener>();
    private static final HashMap<String, Long> recentDismissed = new HashMap<String, Long>();
    private static android.os.Handler mainH;
    private static final Runnable fireListeners = new Runnable() {
        public void run() {
            Listener[] ls;
            synchronized (Link.class) { ls = listeners.toArray(new Listener[0]); }
            for (Listener l : ls) try { l.onLink(); } catch (Throwable ignored) { }
        }
    };

    private static android.os.Handler mainHandler() {
        if (mainH == null) {
            android.os.Looper lo = android.os.Looper.getMainLooper();
            if (lo != null) mainH = new android.os.Handler(lo);
        }
        return mainH;
    }

    static synchronized void listen(Listener l, boolean add) { if (add) { if (!listeners.contains(l)) listeners.add(l); } else listeners.remove(l); }

    static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(PKG, 0); return true; } catch (Exception e) { return false; }
    }

    static boolean live() { return access && at > 0 && System.currentTimeMillis() - at < 6 * 3600000L; }

    static int badge(String pkg) {
        if (pkg == null || !live()) return 0;
        synchronized (badges) { Integer n = badges.get(pkg); return n == null ? 0 : n; }
    }

    /** pure: is a notification (its package and title) the playing track's own card, which the player already shows */
    static boolean isPlayerCard(boolean active, String mediaPkg, String mediaTitle, String pkg, String title) {
        if (!active || mediaPkg == null || mediaTitle == null || pkg == null || title == null || !pkg.equals(mediaPkg)) return false;
        String a = mediaTitle.trim(), b = title.trim();
        return !a.isEmpty() && (b.equals(a) || b.startsWith(a) || a.startsWith(b));
    }

    /** notification i is the card of the track the player (SIGNAL) shows */
    static boolean isPlayerCard(int i) {
        return i >= 0 && i < nPkg.length && i < nTitle.length && isPlayerCard(mediaActive(), mPkg, mTitle, nPkg[i], nTitle[i]);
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
            final String[] oldKeys = nKey;
            nKey = orEmpty(i.getStringArrayExtra("nKey")); nPkg = orEmpty(i.getStringArrayExtra("nPkg")); nApp = orEmpty(i.getStringArrayExtra("nApp"));
            nTitle = orEmpty(i.getStringArrayExtra("nTitle")); nText = orEmpty(i.getStringArrayExtra("nText"));
            try {                                                    // a new message from someone on your VIP list: its own feel in the pocket
                if (oldKeys.length > 0 && Devices.app != null) {
                    java.util.HashSet<String> had = new java.util.HashSet<String>(java.util.Arrays.asList(oldKeys));
                    for (int k = 0; k < nKey.length && k < nTitle.length; k++) if (!had.contains(nKey[k]) && Vip.is(Devices.app, nTitle[k])) { MetroFx.pattern(Devices.app, MetroFx.VIP); break; }
                }
            } catch (Throwable e) { Incidents.fail(Devices.app, "vip haptic", e); }
            long[] w = i.getLongArrayExtra("nWhen"); nWhen = w == null ? new long[0] : w; int[] pg = i.getIntArrayExtra("nProg"); nProg = pg == null ? new int[0] : pg; long[] un = i.getLongArrayExtra("nUntil"); nUntil = un == null ? new long[0] : un; nBrief = orEmpty(i.getStringArrayExtra("nBrief"));
            boolean[] cl = i.getBooleanArrayExtra("nClear"); nClear = cl == null ? new boolean[0] : cl;
            boolean[] rp = i.getBooleanArrayExtra("nReply"); nReply = rp == null ? new boolean[0] : rp;   // absent from Link v1
            int[] ip = i.getIntArrayExtra("nImp"); nImp = ip == null ? new int[0] : ip;
            int[] vs = i.getIntArrayExtra("nVis"); nVis = vs == null ? new int[0] : vs;
            nPub = orEmpty(i.getStringArrayExtra("nPub"));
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
            later(i);
            mPkg = i.getStringExtra("mPkg"); mApp = i.getStringExtra("mApp"); mTitle = i.getStringExtra("mTitle");
            mAllPkg = orEmpty(i.getStringArrayExtra("mAllPkg")); mAllApp = orEmpty(i.getStringArrayExtra("mAllApp"));
            mArtist = i.getStringExtra("mArtist"); mAlbum = i.getStringExtra("mAlbum");
            mState = i.getIntExtra("mState", 0); mPos = i.getLongExtra("mPos", 0); mPosAt = i.getLongExtra("mPosAt", 0);
            mDur = i.getLongExtra("mDur", 0); mSpeed = i.getFloatExtra("mSpeed", 1f);
            byte[] art = i.getByteArrayExtra("mArt");              // TN-HUD Link 3+: album art as JPEG (delta-skipped when mArtHash unchanged)
            int artHash = i.getIntExtra("mArtHash", 0);
            if (art != null) {
                if (mArtBytes == null || !java.util.Arrays.equals(art, mArtBytes)) {
                    mArtBytes = art; mArtHash = artHash != 0 ? artHash : java.util.Arrays.hashCode(art);
                    try { mArt = android.graphics.BitmapFactory.decodeByteArray(art, 0, art.length); } catch (Throwable t) { mArt = null; }
                }
            } else if (!i.hasExtra("mArtHash") || artHash == 0 || artHash != mArtHash) {
                mArtBytes = null; mArt = null; mArtHash = 0;
            }
            dnd = i.getIntExtra("dnd", 1);
            pruneRecentDismissed();
        } else {
            synchronized (badges) { badges.clear(); }
            later(new Intent());
            nActT = new String[0][]; nActI = new PendingIntent[0][];
            nKey = new String[0]; nPkg = nKey; nApp = nKey; nTitle = nKey; nText = nKey; nPub = nKey; nVis = new int[0]; nWhen = new long[0]; nProg = new int[0]; nUntil = new long[0]; nBrief = nKey; nClear = new boolean[0]; nReply = nClear; nIntent = new PendingIntent[0];
            mTitle = null; mPkg = null; mArt = null; mArtBytes = null; mArtHash = 0; mAllPkg = new String[0]; mAllApp = new String[0];
        }
        changedCoalesced();
    }

    /** coalesced listener dispatch (40 ms) for background Link bursts so rapid storms trigger one UI pass */
    static void changedCoalesced() {
        android.os.Handler h = mainHandler();
        if (h == null) { fireListeners.run(); return; }
        h.removeCallbacks(fireListeners);
        h.postDelayed(fireListeners, 40L);
    }

    /** immediate listener dispatch (main thread) for user-initiated clears/dismisses */
    static void changed() {
        android.os.Handler h = mainHandler();
        if (h == null) { fireListeners.run(); return; }
        h.removeCallbacks(fireListeners);
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) fireListeners.run();
        else h.post(fireListeners);
    }

    static String[] orEmpty(String[] a) { return a == null ? new String[0] : a; }

    // ---------------------------------------------------------------- the lock screen's view of a notification
    //  As Android's own lock screen: a secret notification shows nothing, a private one only its public version (or
    //  "new notification") when the system is set to hide sensitive content. One UI's "show notifications on the lock
    //  screen" switch is not followed: TN-HUD's lock screen replaces One UI's, which is often switched off so the two
    //  don't both show. What is shown has its sign-in codes masked.
    static volatile long sysAt; static volatile boolean sysHide;

    static void sys(Context c) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - sysAt < 30000 && sysAt != 0) return;
        sysAt = now;
        try { sysHide = android.provider.Settings.Secure.getInt(c.getContentResolver(), "lock_screen_allow_private_notifications", 1) == 0; } catch (Throwable t) { sysHide = false; }
    }

    /** true when the lock screen must not show this notification's content */
    static boolean hiddenOnLock(Context c, int i) {
        if (c != null) sys(c);
        int v = i >= 0 && i < nVis.length ? nVis[i] : 0;          // an older Link sends none: treated as private
        return v < 0 || (v == 0 && sysHide);
    }

    static String lockTitle(Context c, int i) {
        if (i < 0 || i >= nTitle.length) return "";
        if (hiddenOnLock(c, i)) { int v = i < nVis.length ? nVis[i] : 0; return v >= 0 && i < nPub.length && !nPub[i].isEmpty() ? nPub[i] : "new notification"; }
        return mask(nTitle[i]);
    }

    static String lockText(Context c, int i) {
        if (i < 0 || i >= nText.length || nText[i] == null) return "";
        return hiddenOnLock(c, i) ? "" : mask(nText[i]);
    }

    static final java.util.regex.Pattern CODE_WORDS = java.util.regex.Pattern.compile("(?i)(code|kode|otp|passcode|password|passord|pin\\b|verif|bekreft|best\u00e4tig|sicherheit|login|sign.?in|anmeld|engangs|einmal|tan\\b)");
    static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("\\b(?:[A-Z]{1,3}-)?\\d(?:[ -]?\\d){3,7}\\b");

    /** a message that talks about a code has its 4 to 8 digit codes masked */
    static String mask(String s) {
        if (s == null || s.isEmpty() || !CODE_WORDS.matcher(s).find()) return s;
        return CODE.matcher(s).replaceAll("\u2022\u2022\u2022\u2022\u2022\u2022");
    }


    static void pickMedia(Context c, String pkg) { send(c, "media_pick", pkg, 0); }

    static void rebind(Context c) { send(c, "rebind", null, 0); }

    static void send(Context c, String cmd, String key, int mode) { send(c, cmd, key, mode, null); }

    /** inline reply through the notification's own reply action (Link v2+) */
    static void reply(Context c, String key, String text) {
        send(c, "reply", key, 0, text);
        Asked.replied(c, key);
        try { Bonds.replied(c, key); } catch (Throwable ignored) { }
        try { Mind.sent(c, key, text); } catch (Throwable ignored) { }   // a promise in it is kept with the person
    }

    static void send(Context c, String cmd, String key, int mode, String text) {
        if (("dismiss".equals(cmd) || "snooze".equals(cmd)) && key != null) {
            optimisticDismiss(key);
        } else if ("clear".equals(cmd) || "clear_all".equals(cmd) || "clearAll".equals(cmd)) {
            optimisticClearAll();
        }
        try {
            Intent i = new Intent(CMD).setComponent(new ComponentName(PKG, PKG + ".LinkCmdRx")).putExtra("cmd", cmd);
            if (key != null) i.putExtra("key", key);
            if (text != null) i.putExtra("text", text);
            i.putExtra("mode", mode);
            c.sendBroadcast(i, PERM);
        } catch (Throwable ignored) { }
    }

    /** immediately removes a dismissed/snoozed notification from all Link arrays + badges across launcher, shade, lock & inbox */
    static void optimisticDismiss(String key) {
        if (key == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        synchronized (recentDismissed) { recentDismissed.put(key, now); }
        java.util.HashSet<Integer> drop = new java.util.HashSet<Integer>();
        for (int i = 0; i < nKey.length; i++) if (key.equals(nKey[i])) drop.add(i);
        if (!drop.isEmpty()) {
            removeIndices(drop, true);
            changed();
        }
    }

    static void optimisticClearAll() {
        long now = android.os.SystemClock.uptimeMillis();
        java.util.HashSet<Integer> drop = new java.util.HashSet<Integer>();
        synchronized (recentDismissed) {
            for (int i = 0; i < nKey.length; i++) {
                if (i < nClear.length && nClear[i]) {
                    drop.add(i);
                    recentDismissed.put(nKey[i], now);
                }
            }
        }
        if (!drop.isEmpty()) {
            removeIndices(drop, true);
            changed();
        }
    }

    static void optimisticCancelPkg(String pkg) {
        if (pkg == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        java.util.HashSet<Integer> drop = new java.util.HashSet<Integer>();
        synchronized (recentDismissed) {
            for (int i = 0; i < nKey.length && i < nPkg.length; i++) {
                if (pkg.equals(nPkg[i]) && (i >= nClear.length || nClear[i])) {
                    drop.add(i);
                    recentDismissed.put(nKey[i], now);
                }
            }
        }
        synchronized (badges) { badges.remove(pkg); }
        if (!drop.isEmpty()) removeIndices(drop, false);
        changed();
    }

    /** suppresses stale in-flight Link broadcasts from briefly resurrecting a just-dismissed notification (3s window) */
    private static void pruneRecentDismissed() {
        long now = android.os.SystemClock.uptimeMillis();
        java.util.HashSet<Integer> drop = new java.util.HashSet<Integer>();
        synchronized (recentDismissed) {
            if (recentDismissed.isEmpty()) return;
            java.util.Iterator<Map.Entry<String, Long>> it = recentDismissed.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue() > 3000L) it.remove();
            }
            if (recentDismissed.isEmpty()) return;
            for (int i = 0; i < nKey.length; i++) {
                if (recentDismissed.containsKey(nKey[i])) drop.add(i);
            }
        }
        if (!drop.isEmpty()) removeIndices(drop, true);
    }

    private static void removeIndices(java.util.HashSet<Integer> drop, boolean updateBadges) {
        int n = nKey.length, keep = n - drop.size();
        if (keep < 0) keep = 0;
        if (updateBadges) {
            synchronized (badges) {
                for (int idx : drop) {
                    if (idx >= 0 && idx < nPkg.length && nPkg[idx] != null) {
                        Integer cur = badges.get(nPkg[idx]);
                        if (cur != null) {
                            if (cur <= 1) badges.remove(nPkg[idx]);
                            else badges.put(nPkg[idx], cur - 1);
                        }
                    }
                }
            }
        }
        String[] k2 = new String[keep], p2 = new String[keep], a2 = new String[keep], ti2 = new String[keep], tx2 = new String[keep];
        String[] pub2 = new String[keep], sub2 = new String[keep];
        long[] w2 = new long[keep], un2 = new long[keep]; int[] pg2 = new int[keep]; String[] bf2 = new String[keep];
        boolean[] cl2 = new boolean[keep], rp2 = new boolean[keep], cv2 = new boolean[keep];
        int[] imp2 = new int[keep], vis2 = new int[keep], rk2 = new int[keep];
        String[][] sm2 = new String[keep][], th2 = new String[keep][], at2 = new String[keep][];
        PendingIntent[][] ai2 = new PendingIntent[keep][];
        PendingIntent[] in2 = new PendingIntent[keep];
        int j = 0;
        for (int i = 0; i < n && j < keep; i++) {
            if (drop.contains(i)) continue;
            k2[j] = nKey[i];
            p2[j] = i < nPkg.length ? nPkg[i] : "";
            a2[j] = i < nApp.length ? nApp[i] : "";
            ti2[j] = i < nTitle.length ? nTitle[i] : "";
            tx2[j] = i < nText.length ? nText[i] : "";
            pub2[j] = i < nPub.length ? nPub[i] : "";
            sub2[j] = i < nSub.length ? nSub[i] : "";
            w2[j] = i < nWhen.length ? nWhen[i] : 0L; un2[j] = i < nUntil.length ? nUntil[i] : 0L; pg2[j] = i < nProg.length ? nProg[i] : -1; bf2[j] = i < nBrief.length ? nBrief[i] : "";
            cl2[j] = i < nClear.length && nClear[i];
            rp2[j] = i < nReply.length && nReply[i];
            cv2[j] = i < nConv.length && nConv[i];
            imp2[j] = i < nImp.length ? nImp[i] : 3;
            vis2[j] = i < nVis.length ? nVis[i] : 0;
            rk2[j] = i < nRank.length ? nRank[i] : 0;
            sm2[j] = i < nSmart.length ? nSmart[i] : new String[0];
            th2[j] = i < nThread.length ? nThread[i] : new String[0];
            at2[j] = i < nActT.length ? nActT[i] : new String[0];
            ai2[j] = i < nActI.length ? nActI[i] : new PendingIntent[0];
            in2[j] = i < nIntent.length ? nIntent[i] : null;
            j++;
        }
        nKey = k2; nPkg = p2; nApp = a2; nTitle = ti2; nText = tx2; nPub = pub2; nSub = sub2;
        nWhen = w2; nUntil = un2; nProg = pg2; nBrief = bf2; nClear = cl2; nReply = rp2; nConv = cv2; nImp = imp2; nVis = vis2; nRank = rk2;
        nSmart = sm2; nThread = th2; nActT = at2; nActI = ai2; nIntent = in2;
    }
}
