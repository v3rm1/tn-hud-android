package com.tokyonight.hud.link;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads notifications and media sessions and pushes a compact state to TN-HUD Live (explicit broadcast,
 * signature permission). Debounced: bursts of notifications produce one update.
 */
public class LinkListener extends NotificationListenerService {
    static final String HUD = "com.tokyonight.hud.live", STATE = "com.tokyonight.hud.LINK_STATE", PERM = "com.tokyonight.hud.permission.LINK";
    static final int MAX_NOTES = 40;
    static LinkListener instance;
    static volatile long lastPushAt;
    static volatile int lastNoteCount;
    static volatile String lastMediaApp = "";
    /** reply actions of the notifications last pushed, by key */
    final Map<String, Notification.Action> replies = new HashMap<String, Notification.Action>();

    final Handler h = new Handler(Looper.getMainLooper());
    MediaSessionManager msm;
    MediaController media;
    final List<MediaController> allSessions = new ArrayList<MediaController>();
    String pinnedMediaPkg;
    final Runnable push = new Runnable() { public void run() { pushNow(); } };

    final MediaController.Callback mcb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { schedule(); }
        @Override public void onMetadataChanged(MediaMetadata m) { schedule(); }
        @Override public void onQueueChanged(List<android.media.session.MediaSession.QueueItem> q) { schedule(); }
        @Override public void onSessionDestroyed() { pickSession(null); schedule(); }
    };

    final MediaSessionManager.OnActiveSessionsChangedListener sessions = new MediaSessionManager.OnActiveSessionsChangedListener() {
        public void onActiveSessionsChanged(List<MediaController> l) { pickSession(l); schedule(); }
    };

    @Override public void onListenerConnected() {
        instance = this;
        try {
            msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            ComponentName me = new ComponentName(this, LinkListener.class);
            msm.addOnActiveSessionsChangedListener(sessions, me, h);
            pickSession(msm.getActiveSessions(me));
        } catch (Throwable ignored) { }
        schedule();
    }

    public void onListenerDisconnected() {                  // API 24+: no @Override against the API 23 jar
        instance = null;
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(sessions); } catch (Throwable ignored) { }
        if (media != null) try { media.unregisterCallback(mcb); } catch (Throwable ignored) { }
        media = null;
        Intent i = base(); i.putExtra("access", false);
        send(i);
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn, RankingMap rm) { schedule(); if (!ring(sbn, rm)) pop(sbn, rm); call(sbn); }

    // ---- ring: an incoming call or an alarm. Android opens its screen by itself only on the lock; in use it would be a pop-up, and
    //      TN-HUD can have those switched off: it opens the screen then (Ring). Once for each time it rings.
    static final String RING = "com.tokyonight.hud.LINK_RING"; static final int FSI_DENIED = 0x4000;      // Notification.FLAG_FSI_REQUESTED_BUT_DENIED, API 34
    final java.util.HashSet<String> rung = new java.util.HashSet<String>();

    /** true when it is one that rings, passed on now or before */
    boolean ring(StatusBarNotification sbn, RankingMap rm) {
        Notification n = sbn.getNotification(); String key = sbn.getKey(), pk = sbn.getPackageName(); boolean call = Notification.CATEGORY_CALL.equals(n.category);
        if (!call && !Notification.CATEGORY_ALARM.equals(n.category) || call && HUD.equals(pk) || getPackageName().equals(pk)) return false; if (rung.contains(key)) return true;
        Bundle x = n.extras; int type = x == null ? 0 : x.getInt("android.callType", 0); if (type == 2) return false;                      // CallStyle: 1 incoming, 2 going on, 3 screened
        boolean denied = (n.flags & FSI_DENIED) != 0; PendingIntent pi = n.fullScreenIntent != null ? n.fullScreenIntent : denied || type == 1 ? n.contentIntent : null; if (pi == null) return false;
        Ranking r = new Ranking(); if (rm != null && rm.getRanking(key, r)) { int imp = importance(r); if (!r.matchesInterruptionFilter() || imp >= 0 && imp < 4) return true; }
        rung.add(key); CharSequence t = x == null ? null : x.getCharSequence(Notification.EXTRA_TITLE), b = x == null ? null : x.getCharSequence(Notification.EXTRA_TEXT);
        ArrayList<String> at = new ArrayList<String>(); ArrayList<Parcelable> ai = new ArrayList<Parcelable>(); if (n.actions != null) for (Notification.Action a : n.actions) if (a != null && a.actionIntent != null && a.title != null && (a.getRemoteInputs() == null || a.getRemoteInputs().length == 0)) { at.add(clip(a.title.toString(), 24)); ai.add(a.actionIntent); }
        send(new Intent(RING).setComponent(new ComponentName(HUD, HUD + ".LinkRx")).putExtra("v", 1).putExtra("key", key).putExtra("pkg", pk).putExtra("app", label(pk, new HashMap<String, String>())).putExtra("title", t == null ? "" : clip(t.toString(), 120)).putExtra("text", b == null ? "" : clip(b.toString(), 300))
                .putExtra("when", sbn.getPostTime()).putExtra("clear", false).putExtra("intent", pi).putExtra("denied", denied).putExtra("call", call).putExtra("answer", x == null ? null : (Parcelable) x.getParcelable("android.answerIntent")).putExtra("decline", x == null ? null : (Parcelable) x.getParcelable("android.declineIntent"))
                .putExtra("actT", at.toArray(new String[0])).putExtra("actI", ai.toArray(new Parcelable[0]))); return true;
    }

    // ---- caller: the dialer's incoming-call notification names the caller the way the dialer does (contact name or
    //      number), whatever TN-HUD's own phone permissions are; sent to the holo call screen as LINK_CALL
    static final String CALL = "com.tokyonight.hud.LINK_CALL";

    static String person(Object pr, String what) {           // android.app.Person is API 28: read it by reflection
        try { Object v = pr.getClass().getMethod(what).invoke(pr); return v == null ? null : v.toString(); } catch (Throwable t) { return null; }
    }

    void call(StatusBarNotification sbn) {
        try {
            Notification n = sbn.getNotification();
            if (!Notification.CATEGORY_CALL.equals(n.category) || n.extras == null) return;
            Bundle x = n.extras;
            String name = null, num = null;
            Object pr = x.get("android.callPerson");             // CallStyle (Android 12+)
            if (pr == null) { Object l = x.get("android.people.list"); if (l instanceof java.util.List && !((java.util.List) l).isEmpty()) pr = ((java.util.List) l).get(0); }
            if (pr != null) { name = person(pr, "getName"); num = person(pr, "getUri"); }
            if (num == null) { String[] pp = x.getStringArray(Notification.EXTRA_PEOPLE); if (pp != null && pp.length > 0) num = pp[0]; }
            CharSequence t = x.getCharSequence(Notification.EXTRA_TITLE), b = x.getCharSequence(Notification.EXTRA_TEXT);
            if (name == null && t != null && (b == null || !t.toString().equalsIgnoreCase(b.toString()))) name = t.toString();
            if (num != null && num.startsWith("tel:")) num = android.net.Uri.decode(num.substring(4));
            else if (num != null && !num.matches("[+0-9 ()\\-]{4,}")) num = null;    // a contact URI, not a number
            if (num == null && name != null && name.matches("[+0-9 ()\\-]{4,}")) num = name;
            if (name == null && num == null) return;
            Intent i = new Intent(CALL).setComponent(new ComponentName(HUD, HUD + ".LinkRx"));
            i.putExtra("v", 1).putExtra("name", name).putExtra("number", num);
            send(i);
        } catch (Throwable ignored) { }
    }

    // ---- pop: a notification the system would show as a pop-up (heads-up) goes to TN-HUD at once, which shows it as
    //      its own pop-up. Which ones: Android's rules (Peek).
    static final String POP = "com.tokyonight.hud.LINK_POP";
    static final String GONE = "com.tokyonight.hud.LINK_GONE";
    final java.util.LinkedHashSet<String> alerted = new java.util.LinkedHashSet<String>();

    static int importance(Ranking r) {                      // Ranking.getImportance is API 24: not in the API 23 compile jar
        try { return (Integer) Ranking.class.getMethod("getImportance").invoke(r); } catch (Throwable t) { return -1; }
    }

    void pop(StatusBarNotification sbn, RankingMap rm) {
        try {
            Notification n = sbn.getNotification();
            String key = sbn.getKey(), pk = sbn.getPackageName();
            if (HUD.equals(pk) && Notification.CATEGORY_CALL.equals(n.category) || getPackageName().equals(pk)) return;      // (its calls have a screen; its timers and reminders pop up like any)
            if (!Peek.of(this, sbn, rm, alerted.contains(key))) return;
            if (System.currentTimeMillis() - sbn.getPostTime() > 15000) return;
            Bundle x = n.extras;
            CharSequence t = x == null ? null : x.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence b = x == null ? null : x.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (b == null && x != null) b = x.getCharSequence(Notification.EXTRA_TEXT);
            if (t == null && b == null) return;
            alerted.remove(key); alerted.add(key);
            while (alerted.size() > 300) { java.util.Iterator<String> it = alerted.iterator(); it.next(); it.remove(); }
            Notification.Action ra = replyAction(n);
            if (ra != null) replies.put(key, ra);
            ArrayList<String> sm = new ArrayList<String>();
            if (ra != null) {
                for (android.app.RemoteInput rin : ra.getRemoteInputs()) { CharSequence[] ch = rin.getChoices(); if (ch != null) for (CharSequence q : ch) if (q != null && sm.size() < 3) sm.add(clip(q.toString(), 40)); }
                if (rm != null && sm.size() < 3) try {
                    Ranking rk = new Ranking();
                    if (rm.getRanking(key, rk)) { Object o = Ranking.class.getMethod("getSmartReplies").invoke(rk); if (o instanceof java.util.List) for (Object q : (java.util.List<?>) o) if (q != null && sm.size() < 3 && !sm.contains(q.toString())) sm.add(clip(q.toString(), 40)); }
                } catch (Throwable ignored) { }
            }
            Intent i = new Intent(POP).setComponent(new ComponentName(HUD, HUD + ".LinkRx"));
            i.putExtra("v", 1).putExtra("key", key).putExtra("pkg", pk).putExtra("app", label(pk, new HashMap<String, String>()))
                    .putExtra("title", t == null ? "" : clip(t.toString(), 120)).putExtra("text", b == null ? "" : clip(b.toString(), 300))
                    .putExtra("when", n.when > 0 ? n.when : sbn.getPostTime()).putExtra("clear", sbn.isClearable()).putExtra("reply", ra != null)
                    .putExtra("intent", n.contentIntent).putExtra("smart", sm.toArray(new String[0]));
            ArrayList<String> at = new ArrayList<String>(); ArrayList<Parcelable> ai = new ArrayList<Parcelable>(); if (n.actions != null) for (Notification.Action a : n.actions) if (a != null && a.actionIntent != null && a.title != null && (a.getRemoteInputs() == null || a.getRemoteInputs().length == 0)) { at.add(clip(a.title.toString(), 24)); ai.add(a.actionIntent); }
            i.putExtra("full", b == null ? "" : clip(b.toString(), 2000)).putExtra("actT", at.toArray(new String[0])).putExtra("actI", ai.toArray(new Parcelable[0])).putExtra("auto", (n.flags & Notification.FLAG_AUTO_CANCEL) != 0).putExtra("stays", n.fullScreenIntent != null).putExtra("cat", n.category).putExtra("channel", n.getChannelId()).putExtra("pic", Peek.picture(this, n));
            if (x != null && x.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0) i.putExtra("prog", Math.round(100f * x.getInt(Notification.EXTRA_PROGRESS, 0) / x.getInt(Notification.EXTRA_PROGRESS_MAX, 0)));
            send(i);
        } catch (Throwable ignored) { }
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { rung.remove(sbn.getKey()); alerted.remove(sbn.getKey()); schedule(); }
    /** why it went, for what TN-HUD learns: tapped, swiped, cleared with the rest, or taken back by the app itself. What TN-HUD did itself it knows */
    @Override public void onNotificationRemoved(StatusBarNotification sbn, RankingMap m, int reason) {
        super.onNotificationRemoved(sbn, m, reason);
        if (sbn.isOngoing() || reason != REASON_CLICK && reason != REASON_CANCEL && reason != REASON_CANCEL_ALL && reason != REASON_APP_CANCEL) return;
        send(new Intent(GONE).setComponent(new ComponentName(HUD, HUD + ".LinkRx")).putExtra("v", 1).putExtra("pkg", sbn.getPackageName()).putExtra("when", sbn.getPostTime()).putExtra("why", reason));
    }
    @Override public void onInterruptionFilterChanged(int f) { schedule(); }

    /** what Android itself suggests doing with a notification (the way to an address in it, a call), two at most */
    private static void suggested(String key, Ranking rk, ArrayList<String> k, ArrayList<String> t, ArrayList<Parcelable> i) {
        if (android.os.Build.VERSION.SDK_INT < 29) return;
        int n = 0;
        for (Notification.Action a : rk.getSmartActions()) {
            if (n == 2) return;
            if (a == null || a.actionIntent == null || a.title == null || a.getRemoteInputs() != null && a.getRemoteInputs().length > 0) continue;
            k.add(key); t.add(clip(a.title.toString(), 32)); i.add(a.actionIntent); n++;
        }
    }

    /** prefer pinned session, else the playing session, else the first one */
    void pickSession(List<MediaController> l) {
        allSessions.clear();
        if (l != null) allSessions.addAll(l);
        MediaController pick = null;
        if (l != null) {
            if (pinnedMediaPkg != null) {
                for (MediaController c : l) {
                    if (pinnedMediaPkg.equals(c.getPackageName())) { pick = c; break; }
                }
            }
            if (pick == null) for (MediaController c : l) {
                PlaybackState s = c.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { pick = c; break; }
            }
            if (pick == null && !l.isEmpty()) pick = l.get(0);
        }
        if (media != null && (pick == null || !media.getSessionToken().equals(pick.getSessionToken()))) {
            try { media.unregisterCallback(mcb); } catch (Throwable ignored) { }
        }
        if (pick != null && (media == null || !media.getSessionToken().equals(pick.getSessionToken()))) pick.registerCallback(mcb, h);
        media = pick;
    }

    void pickMediaPkg(String pkg) {
        pinnedMediaPkg = pkg;
        try {
            if (msm != null) pickSession(msm.getActiveSessions(new ComponentName(this, LinkListener.class)));
        } catch (Throwable ignored) { }
        schedule();
    }

    void schedule() { h.removeCallbacks(push); h.postDelayed(push, 80); }
    void scheduleFast() { h.removeCallbacks(push); h.postDelayed(push, 40); }
    void refreshNow() { lastSentArtHash = 0; scheduleFast(); }

    Intent base() {
        Intent i = new Intent(STATE).setComponent(new ComponentName(HUD, HUD + ".LinkRx"));
        i.putExtra("v", 1).putExtra("at", System.currentTimeMillis()).putExtra("access", true);
        return i;
    }

    void send(Intent i) { try { sendBroadcast(i, PERM); } catch (Throwable ignored) { } }

    String label(String pkg, Map<String, String> cache) {
        String l = cache.get(pkg);
        if (l != null) return l;
        try { PackageManager pm = getPackageManager(); l = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); }
        catch (Exception e) { l = pkg; }
        cache.put(pkg, l);
        return l;
    }

    void pushNow() {
        Intent i = base();
        StatusBarNotification[] all;
        try { all = getActiveNotifications(); } catch (Throwable t) { all = null; }
        Map<String, Integer> badge = new HashMap<String, Integer>();
        Map<String, String> labels = new HashMap<String, String>();
        ArrayList<String> key = new ArrayList<String>(), pkg = new ArrayList<String>(), app = new ArrayList<String>(), title = new ArrayList<String>(), text = new ArrayList<String>();
        ArrayList<Long> when = new ArrayList<Long>();
        ArrayList<Boolean> clear = new ArrayList<Boolean>(), reply = new ArrayList<Boolean>();
        ArrayList<Integer> imp = new ArrayList<Integer>();
        ArrayList<Integer> vis = new ArrayList<Integer>(); ArrayList<String> pub = new ArrayList<String>();   // lock-screen visibility (channel override applied) and the public title          // importance (1 min .. 4 high), for the HUD status bar's severity block
        RankingMap rmap = null;
        try { rmap = getCurrentRanking(); } catch (Throwable ignored) { }
        replies.clear();
        ArrayList<PendingIntent> intent = new ArrayList<PendingIntent>();
        ArrayList<String> sub = new ArrayList<String>();             // the sub text: navigation puts "12 min · 4.2 km · 18:32" there
        ArrayList<Boolean> conv = new ArrayList<Boolean>(); ArrayList<Integer> rank = new ArrayList<Integer>();   // Android's own: a conversation, its rank
        ArrayList<Integer> smN = new ArrayList<Integer>(), thN = new ArrayList<Integer>();   // suggested replies; the conversation's last messages
        ArrayList<String> sgK = new ArrayList<String>(), sgT = new ArrayList<String>(); ArrayList<Parcelable> sgI = new ArrayList<Parcelable>();
        ArrayList<String> smT = new ArrayList<String>(), thT = new ArrayList<String>();
        ArrayList<Integer> actN = new ArrayList<Integer>();         // each notification's own buttons: count, then titles and intents flat
        ArrayList<String> actT = new ArrayList<String>();
        ArrayList<PendingIntent> actI = new ArrayList<PendingIntent>();
        ArrayList<Integer> prog = new ArrayList<Integer>(); ArrayList<Long> until = new ArrayList<Long>(); ArrayList<String> brief = new ArrayList<String>();   // progress in thousandths (-1 none, -2 no end known), what a countdown counts to, a live update's short text
        if (all != null) {
            java.util.Arrays.sort(all, new java.util.Comparator<StatusBarNotification>() {
                public int compare(StatusBarNotification a, StatusBarNotification b) { return Long.compare(b.getPostTime(), a.getPostTime()); }
            });
            for (StatusBarNotification s : all) {
                Notification n = s.getNotification();
                boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0 || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
                boolean summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
                Bundle x = n.extras;
                CharSequence t = x == null ? null : x.getCharSequence(Notification.EXTRA_TITLE);
                CharSequence b = x == null ? null : x.getCharSequence(Notification.EXTRA_BIG_TEXT);
                if (b == null && x != null) b = x.getCharSequence(Notification.EXTRA_TEXT);
                if (!ongoing && !summary) {
                    Integer c = badge.get(s.getPackageName());
                    badge.put(s.getPackageName(), (c == null ? 0 : c) + Math.max(1, n.number));
                }
                if (summary || key.size() >= MAX_NOTES || (t == null && b == null)) continue;
                key.add(s.getKey()); pkg.add(s.getPackageName()); app.add(label(s.getPackageName(), labels));
                title.add(t == null ? "" : clip(t.toString(), 120)); text.add(b == null ? "" : clip(b.toString(), 300));
                when.add(n.when > 0 ? n.when : s.getPostTime()); clear.add(s.isClearable()); intent.add(n.contentIntent);
                int im = -1;
                Ranking rk = new Ranking();
                if (rmap != null && rmap.getRanking(s.getKey(), rk)) im = importance(rk);
                if (im < 0) im = n.priority >= Notification.PRIORITY_HIGH ? 4 : n.priority == Notification.PRIORITY_DEFAULT ? 3 : n.priority == Notification.PRIORITY_LOW ? 2 : 1;
                imp.add(Math.min(4, im));
                int vz = n.visibility;
                try {                                               // API 26: the channel's lock-screen setting overrides, when stricter
                    Object ch = Ranking.class.getMethod("getChannel").invoke(rk);
                    int lv = ch == null ? -1000 : (Integer) ch.getClass().getMethod("getLockscreenVisibility").invoke(ch);
                    if (lv != -1000 && lv < vz) vz = lv;
                } catch (Throwable ignored) { }
                vis.add(vz);
                CharSequence pt = n.publicVersion == null || n.publicVersion.extras == null ? null : n.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE);
                pub.add(pt == null ? "" : clip(pt.toString(), 120));
                boolean cv = false; int rn = key.size();
                try { cv = (Boolean) Ranking.class.getMethod("isConversation").invoke(rk); } catch (Throwable ignored) { }   // API 30
                try { rn = rk.getRank(); } catch (Throwable ignored) { }
                conv.add(cv); rank.add(rn);
                CharSequence st = x == null ? null : x.getCharSequence(Notification.EXTRA_SUB_TEXT);
                CharSequence si = x == null ? null : x.getCharSequence(Notification.EXTRA_INFO_TEXT);
                sub.add(clip((st == null ? "" : st.toString()) + (si == null ? "" : " " + si), 120));
                int pg = -1; long un = 0; CharSequence bf = null;
                if (x != null) {
                    int pm = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0), pv = x.getInt(Notification.EXTRA_PROGRESS, 0);
                    if (x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)) pg = -2; else if (pm > 0) pg = Math.max(0, Math.min(1000, Math.round(pv * 1000f / pm)));
                    if (x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) && x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) && n.when > System.currentTimeMillis()) un = n.when;
                    bf = x.getCharSequence("android.shortCriticalText");                                        // API 36: the words of a live update's chip
                }
                prog.add(pg); until.add(un); brief.add(bf == null ? "" : clip(bf.toString(), 24));
                Notification.Action ra = replyAction(n);
                reply.add(ra != null);
                if (ra != null) replies.put(s.getKey(), ra);
                int na = 0;
                if (n.actions != null) {
                    ArrayList<Notification.Action> cands = new ArrayList<Notification.Action>();
                    for (Notification.Action a : n.actions) {
                        if (a == null || a.actionIntent == null || a.title == null || a == ra) continue;
                        android.app.RemoteInput[] ri = a.getRemoteInputs();
                        if (ri != null && ri.length > 0) continue;              // needs typed input: the reply box covers that
                        cands.add(a);
                    }
                    java.util.Collections.sort(cands, new java.util.Comparator<Notification.Action>() {
                        int prio(Notification.Action a) {
                            String t0 = a.title.toString().toLowerCase(java.util.Locale.ROOT);
                            if (t0.contains("read") || t0.contains("archive") || t0.contains("done")) return 0;
                            if (t0.contains("delete") || t0.contains("dismiss") || t0.contains("mute")) return 1;
                            return 2;
                        }
                        public int compare(Notification.Action a, Notification.Action b) { return Integer.compare(prio(a), prio(b)); }
                    });
                    for (Notification.Action a : cands) {
                        if (na >= 3) break;
                        actT.add(clip(a.title.toString(), 24)); actI.add(a.actionIntent); na++;
                    }
                }
                actN.add(na);
                java.util.LinkedHashSet<String> sm = new java.util.LinkedHashSet<String>();
                if (ra != null) for (android.app.RemoteInput r : ra.getRemoteInputs()) {
                    CharSequence[] ch = r.getChoices();
                    if (ch != null) for (CharSequence q : ch) if (q != null && sm.size() < 3) sm.add(clip(q.toString(), 40));
                }
                if (ra != null && sm.size() < 3) try {                     // Android's own suggestions (API 29 Ranking.getSmartReplies)
                    Object o = Ranking.class.getMethod("getSmartReplies").invoke(rk);
                    if (o instanceof java.util.List) for (Object q : (java.util.List<?>) o) if (q != null && sm.size() < 3) sm.add(clip(q.toString(), 40));
                } catch (Throwable ignored) { }
                smN.add(sm.size()); smT.addAll(sm); suggested(s.getKey(), rk, sgK, sgT, sgI);
                int nt = 0;
                try {
                    Parcelable[] ms = x == null ? null : x.getParcelableArray("android.messages");
                    if (ms != null) for (int q = Math.max(0, ms.length - 3); q < ms.length; q++) {
                        if (!(ms[q] instanceof Bundle)) continue;
                        Bundle mb = (Bundle) ms[q];
                        CharSequence tx = mb.getCharSequence("text"), who = mb.getCharSequence("sender");
                        if (who == null) { Object p = mb.get("sender_person"); if (p != null) try { who = (CharSequence) p.getClass().getMethod("getName").invoke(p); } catch (Throwable ignored) { } }
                        if (tx == null) continue;
                        thT.add((who == null ? "me" : clip(who.toString(), 24)) + "\u0001" + clip(tx.toString(), 140)); nt++;
                    }
                } catch (Throwable ignored) { }
                thN.add(nt);
            }
        }
        String[] bp = badge.keySet().toArray(new String[0]);
        int[] bn = new int[bp.length];
        for (int k = 0; k < bp.length; k++) bn[k] = badge.get(bp[k]);
        i.putExtra("bPkg", bp).putExtra("bN", bn);
        i.putExtra("nKey", key.toArray(new String[0])).putExtra("nPkg", pkg.toArray(new String[0])).putExtra("nApp", app.toArray(new String[0]))
                .putExtra("nTitle", title.toArray(new String[0])).putExtra("nText", text.toArray(new String[0]));
        long[] w = new long[when.size()]; boolean[] cl = new boolean[clear.size()], rp = new boolean[reply.size()]; int[] ip = new int[imp.size()];
        for (int k = 0; k < w.length; k++) { w[k] = when.get(k); cl[k] = clear.get(k); rp[k] = reply.get(k); ip[k] = imp.get(k); }
        i.putExtra("nImp", ip);
        int[] pgA = new int[prog.size()]; long[] unA = new long[until.size()]; for (int k = 0; k < pgA.length; k++) { pgA[k] = prog.get(k); unA[k] = until.get(k); }
        i.putExtra("nProg", pgA).putExtra("nUntil", unA).putExtra("nBrief", brief.toArray(new String[0]));
        int[] vz = new int[vis.size()]; for (int k = 0; k < vz.length; k++) vz[k] = vis.get(k);
        i.putExtra("nVis", vz).putExtra("nPub", pub.toArray(new String[0]));
        int[] an = new int[actN.size()]; for (int k = 0; k < an.length; k++) an[k] = actN.get(k);
        int[] sn = new int[smN.size()], tn = new int[thN.size()];
        for (int k = 0; k < sn.length; k++) sn[k] = smN.get(k);
        for (int k = 0; k < tn.length; k++) tn[k] = thN.get(k);
        boolean[] cvA = new boolean[conv.size()]; int[] rkA = new int[rank.size()];
        for (int k = 0; k < cvA.length; k++) { cvA[k] = conv.get(k); rkA[k] = rank.get(k); }
        i.putExtra("nConv", cvA).putExtra("nRank", rkA).putExtra("nSub", sub.toArray(new String[0]));
        i.putExtra("nSmN", sn).putExtra("nSmT", smT.toArray(new String[0])).putExtra("nThN", tn).putExtra("nThT", thT.toArray(new String[0]));
        i.putExtra("nActN", an).putExtra("nActT", actT.toArray(new String[0])).putExtra("nActI", actI.toArray(new Parcelable[0]));
        snoozed(i, labels); queue(i);
        i.putExtra("sgKey", sgK.toArray(new String[0])).putExtra("sgT", sgT.toArray(new String[0])).putExtra("sgI", sgI.toArray(new Parcelable[0]));
        i.putExtra("nWhen", w).putExtra("nClear", cl).putExtra("nReply", rp).putExtra("nIntent", intent.toArray(new Parcelable[0]));
        // media (active session + all active session packages for player switching)
        ArrayList<String> mAllPkg = new ArrayList<String>(), mAllApp = new ArrayList<String>();
        for (MediaController mc : allSessions) {
            String mp = mc.getPackageName();
            if (mp != null && !mAllPkg.contains(mp)) { mAllPkg.add(mp); mAllApp.add(label(mp, labels)); }
        }
        i.putExtra("mAllPkg", mAllPkg.toArray(new String[0])).putExtra("mAllApp", mAllApp.toArray(new String[0]));
        MediaController m = media;
        lastMediaApp = "";
        if (m != null) {
            MediaMetadata md = m.getMetadata();
            PlaybackState ps = m.getPlaybackState();
            String ma = label(m.getPackageName(), labels);
            lastMediaApp = ma;
            i.putExtra("mPkg", m.getPackageName()).putExtra("mApp", ma);
            if (md != null) {
                i.putExtra("mTitle", md.getString(MediaMetadata.METADATA_KEY_TITLE)).putExtra("mArtist", firstNonNull(md.getString(MediaMetadata.METADATA_KEY_ARTIST), md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)))
                        .putExtra("mAlbum", md.getString(MediaMetadata.METADATA_KEY_ALBUM)).putExtra("mDur", md.getLong(MediaMetadata.METADATA_KEY_DURATION));
                byte[] art = art(md);
                int artHash = art == null ? 0 : java.util.Arrays.hashCode(art);
                i.putExtra("mArtHash", artHash);
                if (art != null && artHash != lastSentArtHash) {
                    i.putExtra("mArt", art);
                    lastSentArtHash = artHash;
                } else if (art == null) {
                    lastSentArtHash = 0;
                }
            }
            if (ps != null) i.putExtra("mState", ps.getState()).putExtra("mPos", ps.getPosition()).putExtra("mPosAt", ps.getLastPositionUpdateTime()).putExtra("mSpeed", ps.getPlaybackSpeed());
        }
        try { i.putExtra("dnd", getCurrentInterruptionFilter()); } catch (Throwable ignored) { }
        lastPushAt = System.currentTimeMillis();
        lastNoteCount = key.size();
        send(i);
    }

    // ---- album art: scaled to 320 px and sent as JPEG; recompressed only when the player's bitmap changes
    android.graphics.Bitmap artSrc; byte[] artJpg; int lastSentArtHash;

    byte[] art(MediaMetadata md) {
        android.graphics.Bitmap b = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (b == null) { artSrc = null; artJpg = null; return null; }
        if (b == artSrc && artJpg != null) return artJpg;
        try {
            int w = b.getWidth(), h = b.getHeight(), m = Math.max(w, h);
            android.graphics.Bitmap s = m > 320 ? android.graphics.Bitmap.createScaledBitmap(b, Math.max(1, w * 320 / m), Math.max(1, h * 320 / m), true) : b;
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            s.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, o);
            if (s != b) s.recycle();
            artSrc = b; artJpg = o.toByteArray();
            return artJpg;
        } catch (Throwable t) { return null; }
    }

    static String firstNonNull(String a, String b) { return a != null ? a : b; }
    static String clip(String s, int n) { return s.length() > n ? s.substring(0, n) + "…" : s; }

    // ---- commands from the HUD
    void media(String what) {
        MediaController m = media;
        if (m == null) return;
        MediaController.TransportControls t = m.getTransportControls();
        PlaybackState s = m.getPlaybackState();
        if ("toggle".equals(what)) { if (s != null && s.getState() == PlaybackState.STATE_PLAYING) t.pause(); else t.play(); }
        else if ("next".equals(what)) t.skipToNext();
        else if ("prev".equals(what)) t.skipToPrevious();
        else if (what != null && what.startsWith("queue:")) {         // one of the songs that come next
            try { t.skipToQueueItem(Long.parseLong(what.substring(6))); } catch (NumberFormatException ignored) { }
        }
        else if (what != null && what.startsWith("seek:")) {          // the lock screen's scrub bar: a position in ms
            try { t.seekTo(Long.parseLong(what.substring(5))); } catch (NumberFormatException ignored) { }
        }
        schedule();
    }

    /** the first action carrying a free-text RemoteInput (messaging apps' "Reply") */
    static Notification.Action replyAction(Notification n) {
        if (n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            android.app.RemoteInput[] ri = a.getRemoteInputs();
            if (ri == null || a.actionIntent == null) continue;
            for (android.app.RemoteInput r : ri) if (r.getAllowFreeFormInput()) return a;
        }
        return null;
    }

    void reply(String key, String text) {
        Notification.Action a = key == null ? null : replies.get(key);
        if (a == null || text == null) return;
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked() && km.isKeyguardSecure()) return;   // never sends for a locked phone (TN-HUD asks for the unlock first)
        try {
            Intent fill = new Intent();
            Bundle res = new Bundle();
            for (android.app.RemoteInput r : a.getRemoteInputs()) res.putCharSequence(r.getResultKey(), text);
            android.app.RemoteInput.addResultsToIntent(a.getRemoteInputs(), fill, res);
            a.actionIntent.send(this, 0, fill);
        } catch (Throwable ignored) { }
        schedule();
    }

    /** back in so many minutes; Android keeps the notification, Link the time (Android doesn't tell it) */
    void snooze(String key, int minutes) {
        try { snoozeNotification(key, minutes * 60000L); }
        catch (Throwable t) { dismiss(key); return; }
        backAt().edit().putLong(key, System.currentTimeMillis() + minutes * 60000L).apply();
        schedule();
    }

    android.content.SharedPreferences backAt() { return getSharedPreferences("snoozed", MODE_PRIVATE); }

    /** what is snoozed and when it comes back (0: snoozed elsewhere, the time isn't known) */
    private void snoozed(Intent i, Map<String, String> labels) {
        StatusBarNotification[] all;
        try { all = getSnoozedNotifications(); } catch (Throwable t) { return; }
        if (all == null) return;
        ArrayList<String> key = new ArrayList<String>(), pkg = new ArrayList<String>(), app = new ArrayList<String>(), title = new ArrayList<String>(), text = new ArrayList<String>();
        ArrayList<PendingIntent> open = new ArrayList<PendingIntent>();
        android.content.SharedPreferences sp = backAt(); long[] at = new long[all.length];
        for (StatusBarNotification s : all) {
            Notification n = s.getNotification();
            if (n == null || n.extras == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), b = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            at[key.size()] = sp.getLong(s.getKey(), 0);
            key.add(s.getKey()); pkg.add(s.getPackageName()); app.add(label(s.getPackageName(), labels));
            title.add(t == null ? "" : clip(t.toString(), 80)); text.add(b == null ? "" : clip(b.toString(), 200)); open.add(n.contentIntent);
        }
        android.content.SharedPreferences.Editor e = null;           // back, or gone: its time with it (a fresh one may not be listed yet)
        for (Map.Entry<String, ?> x : sp.getAll().entrySet()) if (!key.contains(x.getKey()) && (Long) x.getValue() < System.currentTimeMillis()) { if (e == null) e = sp.edit(); e.remove(x.getKey()); }
        if (e != null) e.apply();
        i.putExtra("zKey", key.toArray(new String[0])).putExtra("zPkg", pkg.toArray(new String[0])).putExtra("zApp", app.toArray(new String[0])).putExtra("zTitle", title.toArray(new String[0]))
                .putExtra("zText", text.toArray(new String[0])).putExtra("zAt", java.util.Arrays.copyOf(at, key.size())).putExtra("zIntent", open.toArray(new Parcelable[0]));
    }

    /** the next songs of the player's queue, up to three, when it shares one */
    private void queue(Intent i) {
        MediaController m = media;
        if (m == null) return;
        try {
            List<android.media.session.MediaSession.QueueItem> q = m.getQueue();
            if (q == null || q.isEmpty()) return;
            PlaybackState ps = m.getPlaybackState(); MediaMetadata md = m.getMetadata();
            long[] id = new long[q.size()]; String[] name = new String[id.length];
            for (int k = 0; k < id.length; k++) { id[k] = q.get(k).getQueueId(); CharSequence t = q.get(k).getDescription().getTitle(); name[k] = t == null ? "" : clip(t.toString(), 60); }
            int from = Peek.next(id, name, ps == null ? -1 : ps.getActiveQueueItemId(), md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE));
            int n = from < 0 ? 0 : Math.min(3, id.length - from);
            i.putExtra("qId", java.util.Arrays.copyOfRange(id, Math.max(0, from), Math.max(0, from) + n)).putExtra("qTitle", java.util.Arrays.copyOfRange(name, Math.max(0, from), Math.max(0, from) + n));
        } catch (Throwable t) { android.util.Log.w("TN-HUD Link", "queue", t); }
    }

    void dismiss(String key) { try { if (key == null) cancelAllNotifications(); else cancelNotification(key); } catch (Throwable ignored) { } scheduleFast(); }

    /** atomically cancels all clearable notifications for one package */
    void cancelPkg(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) {
                if (pkg.equals(s.getPackageName()) && s.isClearable()) cancelNotification(s.getKey());
            }
        } catch (Throwable ignored) { }
        scheduleFast();
    }

    void dnd(int mode) { try { requestInterruptionFilter(mode); } catch (Throwable ignored) { } scheduleFast(); }
}
