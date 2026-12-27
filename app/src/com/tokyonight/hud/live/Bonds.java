package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.provider.CallLog;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.TreeSet;

/**
 * What TN-HUD keeps between you and the people you know, beside the dossier (People):
 *
 *   reminders  "remind ask about the job @anna" (search): shown when Anna's message arrives (a TN-HUD notification),
 *              on the call screen when she calls, on her feed cards and in her dossier until marked done
 *              (pref pmRem: lookup key, name, text, when)
 *   notes      free text per person, in the dossier (pref pmNote_<lookup key>)
 *   pulse      per conversation, from message notifications: when their message came in and you hadn't answered
 *              (your turn), how long you usually take (until you reply, or open or clear their notification) and
 *              how long they take after you (files/people_pulse.tsv; times only)
 *   reconnect  once a day, the person you are most overdue with by your usual rhythm (calls and messages); on
 *              Sunday evening, who you were in touch with more or less this week than usual
 * All of it stays on the phone.
 */
final class Bonds {
    private Bonds() { }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ---------------------------------------------------------------- reminders
    static ArrayList<String[]> reminders(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("pmRem", "").split("\n")) { String[] f = ln.split("\t", -1); if (f.length >= 4 && !f[0].isEmpty()) L.add(f); }
        return L;
    }

    static void saveRem(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\t').append(f[3]).append('\n');
        sp(c).edit().putString("pmRem", b.toString().trim()).apply();
    }

    static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim(); }

    static void remind(Context c, String key, String name, String text) {
        ArrayList<String[]> L = reminders(c);
        L.add(new String[]{clean(key), clean(name), clean(text), String.valueOf(System.currentTimeMillis())});
        while (L.size() > 60) L.remove(0);
        saveRem(c, L);
    }

    static void done(Context c, String key, String text) {
        ArrayList<String[]> L = reminders(c), K = new ArrayList<String[]>();
        boolean gone = false;
        for (String[] f : L) { if (!gone && f[0].equals(key) && f[2].equals(text)) { gone = true; continue; } K.add(f); }
        saveRem(c, K);
    }

    static ArrayList<String> forKey(Context c, String key) {
        ArrayList<String> out = new ArrayList<String>();
        for (String[] f : reminders(c)) if (f[0].equals(key)) out.add(f[2]);
        return out;
    }

    /** {lookup key, name, text} of the reminders for a sender's name (full, or first when only one person has it) */
    static ArrayList<String[]> forName(Context c, String who) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (who == null) return out;
        ArrayList<String[]> L = reminders(c);
        for (String[] f : L) if (f[1].equalsIgnoreCase(who)) out.add(f);
        if (!out.isEmpty()) return out;
        String key = null;
        for (String[] f : L) if (f[1].split("\\s+")[0].equalsIgnoreCase(who)) { if (key != null && !key.equals(f[0])) return new ArrayList<String[]>(); key = f[0]; out.add(f); }
        return out;
    }

    static final HashMap<String, Long> told = new HashMap<String, Long>();

    /** a message from who just arrived: their reminders as a notification (at most every 30 minutes) */
    static void arrived(Context c, String who) {
        ArrayList<String[]> R = forName(c, who);
        if (R.isEmpty()) return;
        String key = R.get(0)[0];
        Long last = told.get(key);
        long now = System.currentTimeMillis();
        if (last != null && now - last < 30 * 60000L) return;
        told.put(key, now);
        StringBuilder b = new StringBuilder();
        for (String[] f : R) { if (b.length() > 0) b.append(" · "); b.append(f[2]); }
        android.content.Intent open = new android.content.Intent(c, DossierAct.class).putExtra("uri", ContactsContract.Contacts.getLookupUri(0, key).toString());
        Alerts.notify(c, 7800 + (key.hashCode() & 63), R.get(0)[1] + " · remember", b.toString(), open);
    }

    /** the call screen's line for a caller with reminders; null when none */
    static String callLine(Context c, String name) {
        ArrayList<String[]> R = forName(c, name);
        if (R.isEmpty()) return null;
        return "REMEMBER · " + R.get(0)[2].toUpperCase(Locale.getDefault()) + (R.size() > 1 ? " (+" + (R.size() - 1) + ")" : "");
    }

    // ---------------------------------------------------------------- notes
    static String note(Context c, String key) { return sp(c).getString("pmNote_" + key, ""); }
    static void setNote(Context c, String key, String text) { sp(c).edit().putString("pmNote_" + key, text == null ? "" : text.trim()).apply(); }

    // ---------------------------------------------------------------- pulse
    static final class Pulse { long pending, lastMe; ArrayList<Long> mine = new ArrayList<Long>(), theirs = new ArrayList<Long>(); }
    static HashMap<String, Pulse> pulses;

    static synchronized HashMap<String, Pulse> pulses(Context c) {
        if (pulses != null) return pulses;
        pulses = new HashMap<String, Pulse>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(new java.io.File(c.getFilesDir(), "people_pulse.tsv")), "UTF-8"));
            for (String ln; (ln = r.readLine()) != null; ) {
                String[] f = ln.split("\t", -1);
                if (f.length < 5) continue;
                Pulse p = new Pulse(); p.pending = Long.parseLong(f[1]); p.lastMe = Long.parseLong(f[2]);
                for (String x : f[3].split(",")) if (!x.isEmpty()) p.mine.add(Long.parseLong(x));
                for (String x : f[4].split(",")) if (!x.isEmpty()) p.theirs.add(Long.parseLong(x));
                pulses.put(f[0], p);
            }
            r.close();
        } catch (Throwable ignored) { }
        return pulses;
    }

    static synchronized void savePulse(Context c) {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Pulse> e : pulses(c).entrySet()) {
            Pulse p = e.getValue();
            b.append(e.getKey().replace('\t', ' ')).append('\t').append(p.pending).append('\t').append(p.lastMe).append('\t').append(csv(p.mine)).append('\t').append(csv(p.theirs)).append('\n');
        }
        try {
            java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(c.getFilesDir(), "people_pulse.tsv"));
            o.write(b.toString().getBytes("UTF-8"));
            o.close();
        } catch (Throwable e) {
            Incidents.fail(c, "Bonds write", e);
        }
    }

    static String csv(ArrayList<Long> L) { StringBuilder b = new StringBuilder(); for (Long x : L) { if (b.length() > 0) b.append(','); b.append(x); } return b.toString(); }

    static void add(ArrayList<Long> L, long v) { if (v <= 0 || v > 14 * 86400000L) return; L.add(v); while (L.size() > 30) L.remove(0); }

    /** their message came in at when */
    static boolean theirs(Pulse p, long when) {
        boolean ch = false;
        if (p.lastMe > 0 && when > p.lastMe) { add(p.theirs, when - p.lastMe); p.lastMe = 0; ch = true; }
        if (p.pending == 0) { p.pending = when; ch = true; }
        return ch;
    }

    /** you answered (or opened their conversation) at now */
    static boolean mine(Pulse p, long now) {
        if (p.pending == 0) return false;
        add(p.mine, now - p.pending); p.pending = 0; p.lastMe = now;
        return true;
    }

    /** the person a conversation notification is with, whoever wrote last; null when not a conversation */
    static String partner(int k) {
        if ("com.tokyonight.hud.live".equals(k < Link.nPkg.length ? Link.nPkg[k] : "")) return null;
        String[] th = k < Link.nThread.length ? Link.nThread[k] : null;
        boolean conv = k < Link.nConv.length && Link.nConv[k], reply = k < Link.nReply.length && Link.nReply[k];
        if (th != null) for (int i = th.length - 1; i >= 0; i--) {
            int cut = th[i].indexOf('\u0001');
            if (cut > 0 && !th[i].startsWith("me\u0001")) return People.sender(th[i].substring(0, cut));
        }
        if (!conv && !reply) return null;
        return People.sender(k < Link.nTitle.length ? Link.nTitle[k] : null);
    }

    static boolean lastIsMe(int k) {
        String[] th = k < Link.nThread.length ? Link.nThread[k] : null;
        return th != null && th.length > 0 && th[th.length - 1].startsWith("me\u0001");
    }

    /** from People.onLink: every conversation's turn */
    static synchronized void pulse(Context c, HashMap<String, Long> newer) {
        HashMap<String, Pulse> P = pulses(c);
        long now = System.currentTimeMillis();
        boolean ch = false;
        java.util.HashSet<String> present = new java.util.HashSet<String>();
        for (int k = 0; k < Link.nKey.length; k++) {
            String who = partner(k);
            if (who == null) continue;
            String n = who.toLowerCase(Locale.ROOT);
            present.add(n);
            Pulse p = P.get(n);
            if (lastIsMe(k)) { if (p != null) ch |= mine(p, now); continue; }
            Long when = newer.get(Link.nKey[k]);
            if (when == null) continue;
            if (p == null) { if (P.size() > 300) continue; p = new Pulse(); P.put(n, p); }
            ch |= theirs(p, when);
        }
        for (java.util.Map.Entry<String, Pulse> e : P.entrySet()) if (e.getValue().pending > 0 && !present.contains(e.getKey())) ch |= mine(e.getValue(), now);
        if (ch) savePulse(c);
    }

    /** you replied from TN-HUD (a reply chip) to notification key */
    static synchronized void replied(Context c, String key) {
        for (int k = 0; k < Link.nKey.length; k++) if (Link.nKey[k].equals(key)) {
            String who = partner(k);
            Pulse p = who == null ? null : pulses(c).get(who.toLowerCase(Locale.ROOT));
            if (p != null && mine(p, System.currentTimeMillis())) savePulse(c);
        }
    }

    static Pulse pulseOf(Context c, String name) {
        HashMap<String, Pulse> P = pulses(c);
        Pulse p = P.get(name.toLowerCase(Locale.ROOT));
        return p != null ? p : P.get(name.split("\\s+")[0].toLowerCase(Locale.ROOT));
    }

    static long median(ArrayList<Long> L) {
        if (L.isEmpty()) return -1;
        Long[] a = L.toArray(new Long[0]); Arrays.sort(a);
        return a[a.length / 2];
    }

    static String span(long ms) {
        long m = ms / 60000;
        return m < 1 ? "a minute" : m < 60 ? m + " min" : m < 48 * 60 ? (m + 30) / 60 + " h" : (m + 720) / 1440 + " days";
    }

    /** {line, waiting line or null, "1" when the wait is long}: "you answer in ~12 min · they in ~2 h" */
    static String[] pulseLines(Pulse p, long now) {
        if (p == null) return null;
        long my = median(p.mine), th = median(p.theirs);
        String a = (my > 0 ? "you answer in ~" + span(my) : "") + (my > 0 && th > 0 ? " · " : "") + (th > 0 ? "they answer in ~" + span(th) : "");
        String w = null; boolean long_ = false;
        if (p.pending > 0) {
            long waited = now - p.pending;
            w = "your turn · waiting " + span(waited);
            long_ = waited > Math.max(86400000L, my > 0 ? 3 * my : 0);
        } else if (p.lastMe > 0) w = "their turn · " + span(now - p.lastMe);
        if (a.isEmpty() && w == null) return null;
        return new String[]{a, w, long_ ? "1" : ""};
    }

    // ---------------------------------------------------------------- reconnect and drift
    static final class Pick { String key, name, line1, line2; boolean drift, holiday; }
    static volatile Pick pick; static volatile int pickDay = -1; static volatile boolean picking;

    /** today's suggestion (Sunday from 16:00: the week's drift), worked out in the background; null until then or when none */
    static Pick pick(final Context c) {
        final int today = Days.day(System.currentTimeMillis());
        Calendar k = Calendar.getInstance();
        final boolean sunday = k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && k.get(Calendar.HOUR_OF_DAY) >= 16;
        int want = today * 2 + (sunday ? 1 : 0);
        if (pickDay == want) return pick;
        if (picking) return pick;
        picking = true;
        Bg.thread(new Runnable() { public void run() {
            try { pick = compute(c, today, sunday); } catch (Throwable t) { pick = null; }
            pickDay = today * 2 + (sunday ? 1 : 0);
            picking = false;
        } }).start();
        return null;
    }

    static boolean doneToday(Context c) { return sp(c).getInt("rcDone", -1) == Days.day(System.currentTimeMillis()); }
    static void markDone(Context c, Pick p) {
        SharedPreferences.Editor e = sp(c).edit().putInt("rcDone", Days.day(System.currentTimeMillis()));
        if (p != null && p.key != null) e.putInt("rcShown_" + p.key, Days.day(System.currentTimeMillis()));
        e.apply();
    }

    static final class Who { String key, name, cc; boolean starred; TreeSet<Integer> days = new TreeSet<Integer>(); }

    /** everyone you were in touch with in the last year: by contact, the days of calls and messages */
    static HashMap<String, Who> touch(Context c) {
        HashMap<String, Who> W = new HashMap<String, Who>();
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return W;
        HashMap<String, String> byNum = new HashMap<String, String>(), byName = new HashMap<String, String>();
        HashMap<String, Integer> firsts = new HashMap<String, Integer>();
        Cursor q = null;
        try {
            q = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.STARRED}, null, null, null);
            while (q != null && q.moveToNext()) {
                String key = q.getString(1), name = q.getString(2);
                if (key == null || name == null) continue;
                byNum.put(People.numKey(q.getString(0)), key);
                if (!W.containsKey(key)) {
                    Who w = new Who(); w.key = key; w.name = name; w.starred = q.getInt(3) == 1; W.put(key, w);
                    byName.put(name.toLowerCase(Locale.ROOT), key);
                    String f = name.split("\\s+")[0].toLowerCase(Locale.ROOT);
                    firsts.put(f, firsts.containsKey(f) ? -1 : 1);
                    if (firsts.get(f) == 1) byName.put("\u0002" + f, key);
                }
                Who w0 = W.get(key);
                if (w0.cc == null) w0.cc = Holidays.country(q.getString(0));   // "+91…": where they live, for their holidays
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        long now = System.currentTimeMillis();
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) try {
            q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                    CallLog.Calls.DATE + ">?", new String[]{String.valueOf(now - 366 * 86400000L)}, null);
            while (q != null && q.moveToNext()) {
                String key = byNum.get(People.numKey(q.getString(0)));
                if (key == null || (q.getLong(3) <= 0 && q.getInt(1) != CallLog.Calls.OUTGOING_TYPE)) continue;
                W.get(key).days.add(Days.day(q.getLong(2)));
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        synchronized (People.class) {
            for (java.util.Map.Entry<String, People.Seen> e : People.msgs(c).entrySet()) {
                int cut = e.getKey().indexOf('\u0001');
                String n = cut > 0 ? e.getKey().substring(0, cut) : e.getKey();
                String key = byName.get(n);
                if (key == null && firsts.containsKey(n) && firsts.get(n) == 1) key = byName.get("\u0002" + n);
                if (key != null) W.get(key).days.addAll(e.getValue().days);
            }
        }
        return W;
    }

    /** how overdue: the gap now over the usual gap, weighted by how much you are in touch; 0 when not overdue.
     *  Requires real ongoing contact (at least 8 distinct contact days, median gap >= 3d clamped, last contact <= 90d)
     *  so a brief burst with a rarely-contacted person months ago never dominates close friends. */
    static double overdue(TreeSet<Integer> days, int today) {
        if (days.size() < 5) return 0;
        Integer[] a = days.toArray(new Integer[0]);
        if (a[a.length - 1] - a[0] < 14) return 0;                // ignore brief bursts with rarely-contacted people
        int[] g = new int[a.length - 1];
        for (int i = 1; i < a.length; i++) g[i - 1] = a[i] - a[i - 1];
        Arrays.sort(g);
        int med = Math.max(3, g[g.length / 2]), since = today - a[a.length - 1];
        if (since <= Math.max(2 * med, med + 7) || since > 90) return 0;
        return Math.min(6.0, since / (double) med) * Math.log(1 + days.size());
    }

    /** {more, less}: who you were in touch with on 2 days more than your usual week, and who 1.5 days less */
    static String[] drift(java.util.Collection<Who> W, int today) {
        ArrayList<Object[]> more = new ArrayList<Object[]>(), less = new ArrayList<Object[]>();
        for (Who w : W) {
            int now = 0, before = 0;
            for (int d : w.days) { int ago = today - d; if (ago >= 0 && ago < 7) now++; else if (ago >= 7 && ago < 63) before++; }
            float usual = before / 8f, delta = now - usual;
            String first = w.name.split("\\s+")[0];
            if (delta >= 2) more.add(new Object[]{first, delta});
            else if (usual >= 2 && -delta >= 1.5f) less.add(new Object[]{first, -delta});
        }
        java.util.Comparator<Object[]> big = new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Float.compare((Float) b[1], (Float) a[1]); } };
        java.util.Collections.sort(more, big); java.util.Collections.sort(less, big);
        return new String[]{names(more), names(less)};
    }

    static String names(ArrayList<Object[]> L) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < 3; i++) { if (b.length() > 0) b.append(", "); b.append(L.get(i)[0]); }
        return b.length() == 0 ? null : b.toString();
    }

    /** the person most in touch with you whose country (not yours) has a public holiday today; once a year each */
    static Pick holidayAbroad(Context c, HashMap<String, Who> W, int today) {
        String home = Holidays.home(c);
        Calendar k = Calendar.getInstance();
        Who best = null; Holidays.Day bh = null; double bs = 0;
        for (Who w : W.values()) {
            if (w.cc == null || w.cc.equals(home) || w.days.size() < 4 || today - sp(c).getInt("rcHol_" + w.key, -1000) < 300) continue;
            Holidays.Day h = Holidays.on(c, w.cc, k);
            if (h == null) continue;
            double s = w.days.size() * (w.starred ? 1.5 : 1);
            if (s > bs) { bs = s; best = w; bh = h; }
        }
        if (best == null) return null;
        sp(c).edit().putInt("rcHol_" + best.key, today).apply();
        Pick p = new Pick(); p.key = best.key; p.name = best.name; p.holiday = true;
        p.line1 = (bh.name + " \u00b7 " + Holidays.countryName(best.cc)).toUpperCase(Locale.getDefault());
        String r = People.rhythm(best.days, today);
        int cut = r == null ? -1 : r.indexOf(", last ");
        p.line2 = r == null || cut < 0 ? "SAY HELLO" : ("SAY HELLO \u00b7 LAST " + r.substring(cut + 7)).toUpperCase(Locale.getDefault());
        return p;
    }

    static Pick compute(Context c, int today, boolean sunday) {
        HashMap<String, Who> W = touch(c);
        if (sunday) {
            String[] d = drift(W.values(), today);
            if (d[0] != null || d[1] != null) {
                Pick p = new Pick(); p.drift = true; p.name = "PEOPLE";
                p.line1 = d[0] == null ? "NO ONE MORE THAN USUAL" : "MORE · " + d[0].toUpperCase(Locale.getDefault());
                p.line2 = d[1] == null ? "NO ONE LESS THAN USUAL" : "LESS · " + d[1].toUpperCase(Locale.getDefault());
                return p;
            }
        }
        Pick hp = holidayAbroad(c, W, today);                           // a public holiday where someone you're in touch with lives
        if (hp != null) return hp;
        Who best = null; double bs = 0;
        for (Who w : W.values()) {
            if (today - sp(c).getInt("rcShown_" + w.key, -100) < 21) continue;   // 3-week cooldown per person
            double s = overdue(w.days, today) * (w.starred ? 2.0 : 1);
            if (s > bs) { bs = s; best = w; }
        }
        if (best != null) sp(c).edit().putInt("rcShown_" + best.key, today).apply();
        if (best == null) return null;
        Pick p = new Pick(); p.key = best.key; p.name = best.name;
        String r = People.rhythm(best.days, today);
        int cut = r == null ? -1 : r.indexOf(", last ");
        p.line1 = r == null ? "" : (cut > 0 ? r.substring(0, cut) : r).replace("OVERDUE · ", "").toUpperCase(Locale.getDefault());
        p.line2 = r == null || cut < 0 ? "" : ("LAST " + r.substring(cut + 7)).toUpperCase(Locale.getDefault());
        return p;
    }
}
