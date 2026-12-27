package com.tokyonight.hud.live;

import android.content.Context;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.provider.CallLog;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.TreeSet;

/**
 * People: a contact's dossier (DossierAct) and the pager buzz.
 *
 *   dossier   what the phone knows about one contact, read on demand: the last call and the calls in 90 days, a missed
 *             call not returned, the last message and the unread ones (from notifications, TN-HUD Link), how often you
 *             are usually in touch and whether that is overdue, the birthday, and the next calendar events with them
 *             (they are invited, or their first name is in the title)
 *   channels  how often you are in touch over each channel in 90 days: calls (and who starts them) and each messaging
 *             app (the days they wrote), with a 12-week strip of the days in touch; then every contact detail
 *   messages  a small log of who messaged when, kept from the notifications as they arrive (files/people.tsv: name
 *             and app, last time, the days in the last year); nothing else of the message is kept
 *   pager     chosen people get their own vibration pattern when their message or call arrives, after the phone's
 *             own buzz, so you know who it is without looking (pref pgPeople: lookup key, name, numbers, pattern;
 *             never in silent mode or with Do Not Disturb on)
 */
final class People {
    private People() { }

    // ---------------------------------------------------------------- the pager's patterns
    static final String[] PATTERNS = {"Off", "Morse initial", "Heartbeat", "Three taps", "Long", "Rising", "Knock knock"};

    static final String[][] MORSE = {{"A", ".-"}, {"B", "-..."}, {"C", "-.-."}, {"D", "-.."}, {"E", "."}, {"F", "..-."}, {"G", "--."},
            {"H", "...."}, {"I", ".."}, {"J", ".---"}, {"K", "-.-"}, {"L", ".-.."}, {"M", "--"}, {"N", "-."}, {"O", "---"}, {"P", ".--."},
            {"Q", "--.-"}, {"R", ".-."}, {"S", "..."}, {"T", "-"}, {"U", "..-"}, {"V", "...-"}, {"W", ".--"}, {"X", "-..-"}, {"Y", "-.--"},
            {"Z", "--.."}, {"\u00c6", ".-.-"}, {"\u00d8", "---."}, {"\u00c5", ".--.-"}, {"\u00c4", ".-.-"}, {"\u00d6", "---."}, {"\u00dc", "..--"}};

    static String morse(String name) {
        String s = name == null ? "" : name.trim();
        if (s.isEmpty()) return null;
        String c = s.substring(0, 1).toUpperCase(Locale.ROOT);
        for (String[] m : MORSE) if (m[0].equals(c)) return m[1];
        return null;
    }

    /** {times, amplitudes} for a pattern; Morse initial falls back to a heartbeat for a letter Morse has no code for */
    static long[][] wave(int kind, String name) {
        if (kind == 1) {
            String m = morse(name);
            if (m != null) {
                long[] t = new long[1 + 2 * m.length()];
                for (int i = 0; i < m.length(); i++) { t[1 + 2 * i] = m.charAt(i) == '.' ? 70 : 220; t[2 + 2 * i] = 90; }
                t[t.length - 1] = 0;
                return new long[][]{t, amps(t.length)};
            }
            kind = 2;
        }
        switch (kind) {
            case 2: return new long[][]{{0, 60, 110, 140}, {0, 200, 0, 255}};                              // heartbeat: lub-dub
            case 3: return new long[][]{{0, 40, 80, 40, 80, 40}, {0, 255, 0, 255, 0, 255}};                // three taps
            case 4: return new long[][]{{0, 700}, {0, 220}};                                              // one long
            case 5: return new long[][]{{0, 60, 50, 60, 50, 60, 50, 120}, {0, 70, 0, 130, 0, 190, 0, 255}};  // rising
            case 6: return new long[][]{{0, 35, 90, 35, 350, 35, 90, 35}, {0, 255, 0, 255, 0, 255, 0, 255}};  // knock knock, knock knock
            default: return null;
        }
    }

    static long[] amps(int n) { long[] a = new long[n]; for (int i = 1; i < n; i += 2) a[i] = 255; return a; }

    static void play(Context c, int kind, String name) {
        long[][] w = wave(kind, name);
        if (w == null) return;
        int[] a = new int[w[1].length];
        for (int i = 0; i < a.length; i++) a[i] = (int) w[1][i];
        MetroFx.wave(c, w[0], a);
    }

    // ---------------------------------------------------------------- who is on the pager
    static final class Person {
        String key, name; String[] nums; int pattern;
        String enc() { return key + "\t" + name + "\t" + join(nums) + "\t" + pattern; }
    }

    static String join(String[] a) { StringBuilder b = new StringBuilder(); for (String s : a) { if (b.length() > 0) b.append(','); b.append(s); } return b.toString(); }

    static ArrayList<Person> pager(Context c) {
        ArrayList<Person> L = new ArrayList<Person>();
        for (String line : Prefs.of(c).getString("pgPeople", "").split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 4 || f[0].isEmpty()) continue;
            Person p = new Person(); p.key = f[0]; p.name = f[1]; p.nums = f[2].isEmpty() ? new String[0] : f[2].split(",");
            try { p.pattern = Integer.parseInt(f[3]); } catch (NumberFormatException e) { continue; }
            L.add(p);
        }
        return L;
    }

    static Person pagerOf(Context c, String lookupKey) {
        for (Person p : pager(c)) if (p.key.equals(lookupKey)) return p;
        return null;
    }

    /** sets (or with pattern 0 removes) a person's pattern */
    static void setPager(Context c, String lookupKey, String name, String[] nums, int pattern) {
        StringBuilder b = new StringBuilder();
        boolean put = false;
        for (Person p : pager(c)) {
            if (p.key.equals(lookupKey)) { if (pattern > 0) { p.name = name; p.nums = nums; p.pattern = pattern; b.append(p.enc()).append('\n'); } put = true; continue; }
            b.append(p.enc()).append('\n');
        }
        if (!put && pattern > 0) { Person p = new Person(); p.key = lookupKey; p.name = name; p.nums = nums; p.pattern = pattern; b.append(p.enc()).append('\n'); }
        Prefs.of(c).edit().putString("pgPeople", b.toString().trim()).apply();
    }

    /** the last 8 digits: how numbers are compared (a country code or a leading 0 make no difference) */
    static String numKey(String n) {
        if (n == null) return "";
        String d = n.replaceAll("[^0-9]", "");
        return d.length() > 8 ? d.substring(d.length() - 8) : d;
    }

    /** a message's sender as a messaging app shows it: "Anna", "Family: Anna", "Anna (2 messages)" */
    static String sender(String title) {
        if (title == null) return null;
        String s = title.trim();
        int colon = s.lastIndexOf(": ");
        if (colon > 0) s = s.substring(colon + 2);
        s = s.replaceAll("\\s*\\(\\d+[^)]*\\)$", "").replaceAll("\\s*[\u00b7\u2022]\\s*\\d+.*$", "").trim();
        return s.isEmpty() ? null : s;
    }

    /** the person among L the sender is: the full name, or the first name when only one of them has it */
    static Person match(ArrayList<Person> L, String who, String num) {
        String nk = numKey(num);
        if (nk.length() >= 6) for (Person p : L) for (String n : p.nums) if (n.equals(nk)) return p;
        if (who == null) return null;
        for (Person p : L) if (p.name.equalsIgnoreCase(who)) return p;
        Person one = null;
        for (Person p : L) {
            String first = p.name.split("\\s+")[0];
            if (first.length() >= 2 && first.equalsIgnoreCase(who)) { if (one != null) return null; one = p; }
        }
        return one;
    }

    static boolean mayBuzz(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getRingerMode() == AudioManager.RINGER_MODE_SILENT) return false;
        return Link.dnd <= 1;                                       // 1: every notification gets through (0: unknown)
    }

    // ---------------------------------------------------------------- arriving messages (LinkRx, after Link.update)
    static final HashMap<String, Long> seen = new HashMap<String, Long>();
    static boolean primed;
    static android.os.Handler main;                             // made on first use (not in tests, which have no Looper)

    static void onLink(final Context c) {
        long now = System.currentTimeMillis();
        ArrayList<Person> L = pager(c);
        HashSet<String> buzzed = new HashSet<String>(), keys = new HashSet<String>();
        boolean logged = false;
        HashMap<String, Long> fresh = new HashMap<String, Long>();
        for (int k = 0; k < Link.nKey.length; k++) {
            String key = Link.nKey[k]; keys.add(key);
            long when = k < Link.nWhen.length ? Link.nWhen[k] : 0;
            Long was = seen.put(key, when);
            boolean newer = was == null || when > was;
            if (!newer || when <= 0) continue;
            fresh.put(key, when);
            String who = msgSender(k);
            if (who == null) continue;
            String app = k < Link.nApp.length ? Link.nApp[k] : "";
            logged |= log(c, who, app, when);
            if (!primed || now - when > 120000L) continue;           // not new: posted before TN-HUD started, or old
            try { Bonds.arrived(c, who); } catch (Throwable ignored) { }   // what you wanted to remember about them
            final Person p = match(L, who, null);
            if (p == null || !buzzed.add(p.key)) continue;
            if (main == null) main = new android.os.Handler(android.os.Looper.getMainLooper());
            main.postDelayed(new Runnable() { public void run() { if (mayBuzz(c)) play(c, p.pattern, p.name); } }, 900);   // after the phone's own buzz
        }
        seen.keySet().retainAll(keys);
        try { Bonds.pulse(c, fresh); } catch (Throwable ignored) { }   // whose turn it is
        primed = true;
        if (logged) save(c);
    }

    /** the sender of notification k when it is a message (a conversation, a message thread or a reply button); null otherwise */
    static String msgSender(int k) {
        if ("com.tokyonight.hud.live".equals(k < Link.nPkg.length ? Link.nPkg[k] : "")) return null;
        String[] th = k < Link.nThread.length ? Link.nThread[k] : null;
        boolean conv = k < Link.nConv.length && Link.nConv[k], reply = k < Link.nReply.length && Link.nReply[k];
        if (th != null && th.length > 0) {
            String last = th[th.length - 1];
            int cut = last.indexOf('\u0001');
            String who = cut > 0 ? last.substring(0, cut) : null;
            if (who != null && !who.equals("me")) return sender(who);
            if (who != null) return null;                           // the last message is your own
        }
        if (!conv && !reply) return null;
        return sender(k < Link.nTitle.length ? Link.nTitle[k] : null);
    }

    static final HashMap<String, Long> callBuzz = new HashMap<String, Long>();

    /** an incoming call (TN-HUD Link's call notification, or TN-HUD as the phone app): the caller's pattern, once */
    static void call(Context c, String name, String number) {
        try {
            Person p = match(pager(c), sender(name), number);
            if (p == null) return;
            long now = System.currentTimeMillis();
            Long last = callBuzz.get(p.key);
            if (last != null && now - last < 30000L) return;
            callBuzz.put(p.key, now);
            if (mayBuzz(c)) play(c, p.pattern, p.name);
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- the message log
    static final class Seen { long last; String app; TreeSet<Integer> days = new TreeSet<Integer>(); }
    static HashMap<String, Seen> msgs;

    static synchronized HashMap<String, Seen> msgs(Context c) {
        if (msgs != null) return msgs;
        msgs = new HashMap<String, Seen>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(new java.io.File(c.getFilesDir(), "people.tsv")), "UTF-8"));
            for (String line; (line = r.readLine()) != null; ) {
                String[] f = line.split("\t", -1);
                if (f.length < 4) continue;
                Seen s = new Seen(); s.last = Long.parseLong(f[1]); s.app = f[2];
                for (String d : f[3].split(",")) if (!d.isEmpty()) s.days.add(Integer.parseInt(d));
                msgs.put(f[0].indexOf('\u0001') >= 0 ? f[0] : f[0] + "\u0001" + f[2], s);   // v221 kept one entry per name
            }
            r.close();
        } catch (Throwable ignored) { }
        return msgs;
    }


    static synchronized boolean log(Context c, String who, String app, long when) {
        HashMap<String, Seen> M = msgs(c);
        String k = who.toLowerCase(Locale.ROOT) + "\u0001" + (app == null ? "" : app);
        Seen s = M.get(k);
        if (s == null) { if (M.size() > 600) return false; s = new Seen(); M.put(k, s); }
        android.content.SharedPreferences p = Prefs.of(c);
        if (p.getLong("pplSince", 0) == 0) p.edit().putLong("pplSince", when).apply();
        if (when > s.last) { s.last = when; s.app = app; }
        s.days.add(Days.day(when));
        int old = Days.day(System.currentTimeMillis()) - 366;
        while (!s.days.isEmpty() && s.days.first() < old) s.days.pollFirst();
        return true;
    }

    static synchronized void save(Context c) {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Seen> e : msgs(c).entrySet()) {
            Seen s = e.getValue();
            b.append(e.getKey().replace('\t', ' ')).append('\t').append(s.last).append('\t').append(s.app == null ? "" : s.app.replace('\t', ' ')).append('\t');
            boolean first = true;
            for (int d : s.days) { if (!first) b.append(','); b.append(d); first = false; }
            b.append('\n');
        }
        try {
            java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(c.getFilesDir(), "people.tsv"));
            o.write(b.toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    /** the message log's entries for a contact, by app: by full name, else by first name */
    static synchronized HashMap<String, Seen> seenOf(Context c, String name) {
        HashMap<String, Seen> out = new HashMap<String, Seen>();
        for (String n : new String[]{name.toLowerCase(Locale.ROOT), name.split("\\s+")[0].toLowerCase(Locale.ROOT)}) {
            for (java.util.Map.Entry<String, Seen> e : msgs(c).entrySet()) {
                int cut = e.getKey().indexOf('\u0001');
                if (cut > 0 && e.getKey().substring(0, cut).equals(n)) out.put(e.getKey().substring(cut + 1), e.getValue());
            }
            if (!out.isEmpty()) break;
        }
        return out;
    }

    // ---------------------------------------------------------------- the dossier
    static final class Dossier {
        long id; String key, name; boolean starred; Uri lookup;
        ArrayList<String> nums = new ArrayList<String>(), emails = new ArrayList<String>();
        String primary;
        ArrayList<String[]> rows = new ArrayList<String[]>();       // {label, value, "1" to stand out}
        ArrayList<String[]> chan = new ArrayList<String[]>();       // {channel, value, share of the busiest 0..1}
        ArrayList<String[]> details = new ArrayList<String[]>();    // {label, value, what a tap opens (or "")}
        int[] weeks = new int[12];                                  // days in touch per week, oldest first
        String since;                                               // messages counted from
        int n90, out90, in90; long sec90; TreeSet<Integer> callDays = new TreeSet<Integer>();
        ArrayList<String[]> gifts = new ArrayList<String[]>();       // {idea, day said} (Gifts)
        ArrayList<String> rems = new ArrayList<String>();           // what to remember with them (Bonds)
        String note = "";
        android.graphics.Bitmap photo;
    }

    /** the contact a lookup or contact URI names; null when it can't be read */
    static Dossier dossier(Context c, Uri u) {
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null;
        android.content.ContentResolver cr = c.getContentResolver();
        Dossier d = new Dossier();
        Cursor q = null;
        try {
            Uri cu = u.toString().contains("/lookup/") ? ContactsContract.Contacts.lookupContact(cr, u) : u;
            if (cu != null && cu.toString().contains("/raw_contacts/")) {                // another app's raw contact: its contact
                Cursor rq = cr.query(cu, new String[]{ContactsContract.RawContacts.CONTACT_ID}, null, null, null);
                try {
                    cu = rq != null && rq.moveToFirst() ? android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, rq.getLong(0)) : null;
                } finally {
                    if (rq != null) rq.close();
                }
            } else if (cu != null && cu.toString().contains("/data/")) {                  // a number or address row: its contact
                Cursor rq = cr.query(cu, new String[]{ContactsContract.Data.CONTACT_ID}, null, null, null);
                try {
                    cu = rq != null && rq.moveToFirst() ? android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, rq.getLong(0)) : null;
                } finally {
                    if (rq != null) rq.close();
                }
            }
            if (cu == null) return null;
            q = cr.query(cu, new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.STARRED}, null, null, null);
            if (q == null || !q.moveToFirst()) return null;
            d.id = q.getLong(0); d.key = q.getString(1); d.name = q.getString(2); d.starred = q.getInt(3) == 1;
            d.lookup = ContactsContract.Contacts.getLookupUri(d.id, d.key);
            if (d.name == null) d.name = "?";
        } catch (Throwable t) { return null; } finally { if (q != null) q.close(); }
        try {
            java.io.InputStream in = ContactsContract.Contacts.openContactPhotoInputStream(cr, android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, d.id), true);
            if (in != null) { d.photo = android.graphics.BitmapFactory.decodeStream(in); in.close(); }
        } catch (Throwable ignored) { }
        String bday = null;
        try {
            q = cr.query(ContactsContract.Data.CONTENT_URI, new String[]{ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1, ContactsContract.Data.DATA2, ContactsContract.Data.DATA3,
                            ContactsContract.Data.DATA4, ContactsContract.Data.IS_PRIMARY},
                    ContactsContract.Data.CONTACT_ID + "=?", new String[]{String.valueOf(d.id)}, ContactsContract.Data.IS_PRIMARY + " DESC");
            HashSet<String> nk = new HashSet<String>(), seenD = new HashSet<String>();
            android.content.res.Resources res = c.getResources();
            while (q != null && q.moveToNext()) {
                String mt = q.getString(0), v = q.getString(1), lab = q.getString(3);
                int type = q.isNull(2) ? 0 : q.getInt(2);
                if (v == null || v.trim().isEmpty()) continue;
                String[] det = null;
                if (ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE.equals(mt)) {
                    if (!nk.add(numKey(v))) continue;
                    d.nums.add(v);
                    det = new String[]{String.valueOf(ContactsContract.CommonDataKinds.Phone.getTypeLabel(res, type, lab)), v, "tel:" + Uri.encode(v)};
                } else if (ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE.equals(mt)) {
                    d.emails.add(v.toLowerCase(Locale.ROOT));
                    det = new String[]{"EMAIL \u00b7 " + ContactsContract.CommonDataKinds.Email.getTypeLabel(res, type, lab), v, "mailto:" + v};
                } else if (ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE.equals(mt)) {
                    if (type == ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY) bday = v;
                    else det = new String[]{type == ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY ? "ANNIVERSARY" : lab != null ? lab : "DATE", v, ""};
                } else if (ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE.equals(mt)) {
                    det = new String[]{"ADDRESS \u00b7 " + ContactsContract.CommonDataKinds.StructuredPostal.getTypeLabel(res, type, lab), v.replace('\n', ' '), "geo:0,0?q=" + Uri.encode(v.replace('\n', ' '))};
                } else if (ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE.equals(mt)) {
                    String title = q.getString(4);
                    det = new String[]{"WORK", (title != null && !title.isEmpty() ? title + " \u00b7 " : "") + v, ""};
                } else if (ContactsContract.CommonDataKinds.Website.CONTENT_ITEM_TYPE.equals(mt)) {
                    det = new String[]{"WEBSITE", v, v.matches("(?i)^https?://.*") ? v : "https://" + v};
                } else if (ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE.equals(mt)) {
                    det = new String[]{"NICKNAME", v, ""};
                } else if (ContactsContract.CommonDataKinds.Relation.CONTENT_ITEM_TYPE.equals(mt)) {
                    det = new String[]{String.valueOf(ContactsContract.CommonDataKinds.Relation.getTypeLabel(res, type, lab)), v, ""};
                } else if (ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE.equals(mt)) {
                    det = new String[]{"NOTE", v.replace('\n', ' '), ""};
                }
                if (det != null && seenD.add(det[0] + det[1])) { det[0] = det[0].toUpperCase(Locale.getDefault()); d.details.add(det); }
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        long now = System.currentTimeMillis();
        TreeSet<Integer> days = new TreeSet<Integer>();
        calls(c, d, now, days);
        HashMap<String, Seen> byApp = seenOf(c, d.name);
        Seen last = null;
        for (Seen s : byApp.values()) { days.addAll(s.days); if (last == null || s.last > last.last) last = s; }
        if (last != null) d.rows.add(new String[]{"LAST MESSAGE", ago(now - last.last) + (last.app == null || last.app.isEmpty() ? "" : " \u00b7 " + last.app), ""});
        unread(d);
        String[] pl = Bonds.pulseLines(Bonds.pulseOf(c, d.name), now);
        if (pl != null) {
            if (!pl[0].isEmpty()) d.rows.add(new String[]{"PULSE", pl[0], ""});
            if (pl[1] != null) d.rows.add(new String[]{pl[0].isEmpty() ? "PULSE" : "", pl[1], pl[2]});
        }
        d.rems = Bonds.forKey(c, d.key);
        d.gifts = Gifts.of(c, d.key);
        d.note = Bonds.note(c, d.key);
        channels(c, d, byApp, Days.day(now));
        weeks(d, days, Days.day(now));
        String rh = rhythm(days, Days.day(now));
        if (rh != null) d.rows.add(new String[]{"RHYTHM", rh, rh.startsWith("OVERDUE") ? "1" : ""});
        if (bday != null) { String b = birthday(bday, Calendar.getInstance()); if (b != null) d.rows.add(new String[]{"BIRTHDAY", b, b.startsWith("TODAY") ? "1" : ""}); }
        events(c, d, now);
        if (d.rows.isEmpty()) d.rows.add(new String[]{"NO TRACE", "no calls, messages or plans with them yet", ""});
        return d;
    }

    /** each channel in 90 days: calls (how many, how long, who starts them), then each app by the days they wrote */
    static void channels(Context c, Dossier d, HashMap<String, Seen> byApp, int today) {
        ArrayList<Object[]> ch = new ArrayList<Object[]>();         // {label, days, value}
        if (d.n90 > 0 || !d.callDays.isEmpty()) {
            int cd = 0; for (int x : d.callDays) if (today - x < 90) cd++;
            int started = d.out90 + d.in90;
            ch.add(new Object[]{"CALLS", cd, d.n90 + (d.n90 == 1 ? " call" : " calls") + (d.sec90 > 0 ? " \u00b7 " + mins(d.sec90) : "")
                    + (started >= 3 ? " \u00b7 you start " + Math.round(100f * d.out90 / started) + " %" : "")});
        }
        for (java.util.Map.Entry<String, Seen> e : byApp.entrySet()) {
            int n = 0; for (int x : e.getValue().days) if (today - x < 90) n++;
            if (n == 0) continue;
            String app = e.getKey().isEmpty() ? "MESSAGES" : e.getKey().toUpperCase(Locale.getDefault());
            ch.add(new Object[]{app, n, n + (n == 1 ? " day they wrote" : " days they wrote") + " \u00b7 last " + ago(System.currentTimeMillis() - e.getValue().last)});
        }
        java.util.Collections.sort(ch, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return (Integer) b[1] - (Integer) a[1]; } });
        int max = 1; for (Object[] o : ch) max = Math.max(max, (Integer) o[1]);
        for (Object[] o : ch) d.chan.add(new String[]{(String) o[0], (String) o[2], String.valueOf((Integer) o[1] / (float) max)});
        long since = Prefs.of(c).getLong("pplSince", 0);
        if (since > 0) d.since = new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(since));
    }

    /** the days in touch per week over 12 weeks, oldest first */
    static void weeks(Dossier d, TreeSet<Integer> days, int today) {
        for (int x : days) { int w = (today - x) / 7; if (w >= 0 && w < 12) d.weeks[11 - w]++; }
    }

    static void calls(Context c, Dossier d, long now, TreeSet<Integer> days) {
        if (d.nums.isEmpty() || c.checkSelfPermission("android.permission.READ_CALL_LOG") != 0) return;
        HashSet<String> keys = new HashSet<String>();
        for (String n : d.nums) keys.add(numKey(n));
        HashMap<String, Integer> used = new HashMap<String, Integer>();
        long lastAt = 0, lastDur = 0; int lastType = 0, n90 = 0; long sec90 = 0; long missedAt = 0; boolean answeredSince = false;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                    CallLog.Calls.DATE + ">?", new String[]{String.valueOf(now - 366 * 86400000L)}, CallLog.Calls.DATE + " DESC");
            while (q != null && q.moveToNext()) {
                String num = q.getString(0);
                if (!keys.contains(numKey(num))) continue;
                int type = q.getInt(1); long at = q.getLong(2), dur = q.getLong(3);
                Integer u = used.get(num); used.put(num, u == null ? 1 : u + 1);
                if (lastAt == 0) { lastAt = at; lastType = type; lastDur = dur; }
                if (type == CallLog.Calls.MISSED_TYPE) { if (missedAt == 0 && !answeredSince) missedAt = at; }
                else if (missedAt == 0) answeredSince = true;
                if (now - at < 90 * 86400000L && dur > 0) { n90++; sec90 += dur; if (type == CallLog.Calls.OUTGOING_TYPE) d.out90++; else if (type == CallLog.Calls.INCOMING_TYPE) d.in90++; }
                if (dur > 0 || type == CallLog.Calls.OUTGOING_TYPE) { days.add(Days.day(at)); d.callDays.add(Days.day(at)); }
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        int best = -1; String bn = null;
        for (String n : d.nums) {
            Integer u = null;
            for (java.util.Map.Entry<String, Integer> e : used.entrySet()) if (numKey(e.getKey()).equals(numKey(n))) u = e.getValue();
            if (u != null && u > best) { best = u; bn = n; }
        }
        d.primary = bn != null ? bn : d.nums.get(0);
        if (lastAt > 0) {
            String kind = lastType == CallLog.Calls.OUTGOING_TYPE ? "you called" : lastType == CallLog.Calls.MISSED_TYPE ? "missed" : lastType == CallLog.Calls.INCOMING_TYPE ? "they called" : "call";
            d.rows.add(new String[]{"LAST CALL", ago(now - lastAt) + " \u00b7 " + kind + (lastDur > 0 ? " \u00b7 " + mins(lastDur) : ""), ""});
        }
        if (missedAt > 0) d.rows.add(new String[]{"MISSED CALL", "not returned \u00b7 " + ago(now - missedAt), "1"});
        d.n90 = n90; d.sec90 = sec90;
    }

    /** when and how often you are in touch with many contacts at once (the contacts tab's sorting, the group tile): for each
     *  contact id {last day of a call or message, the usual gap in days (0 under 4 days in touch), days since}; ids with no
     *  trace are left out. One pass over the year's call log, plus the messages TN-HUD saw. nums: id to its numbers; names: id to name. */
    static HashMap<Long, int[]> touch(Context c, HashMap<Long, ArrayList<String>> nums, HashMap<Long, String> names) {
        HashMap<Long, int[]> out = new HashMap<Long, int[]>();
        HashMap<String, Long> byNum = new HashMap<String, Long>();
        for (java.util.Map.Entry<Long, ArrayList<String>> e : nums.entrySet()) for (String n : e.getValue()) byNum.put(numKey(n), e.getKey());
        HashMap<Long, TreeSet<Integer>> days = new HashMap<Long, TreeSet<Integer>>();
        long now = System.currentTimeMillis();
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) {
            Cursor q = null;
            try {
                q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                        CallLog.Calls.DATE + ">?", new String[]{String.valueOf(now - 366 * 86400000L)}, null);
                while (q != null && q.moveToNext()) {
                    String num = q.getString(0);
                    if (num == null) continue;
                    Long id = byNum.get(numKey(num));
                    if (id == null || (q.getLong(3) <= 0 && q.getInt(1) != CallLog.Calls.OUTGOING_TYPE)) continue;
                    TreeSet<Integer> s = days.get(id); if (s == null) { s = new TreeSet<Integer>(); days.put(id, s); }
                    s.add(Days.day(q.getLong(2)));
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        for (java.util.Map.Entry<Long, String> e : names.entrySet()) {
            if (e.getValue() == null) continue;
            for (Seen s : seenOf(c, e.getValue()).values()) {
                TreeSet<Integer> t = days.get(e.getKey()); if (t == null) { t = new TreeSet<Integer>(); days.put(e.getKey(), t); }
                t.addAll(s.days);
            }
        }
        int today = Days.day(now);
        for (java.util.Map.Entry<Long, TreeSet<Integer>> e : days.entrySet()) {
            TreeSet<Integer> t = e.getValue();
            if (t.isEmpty()) continue;
            int last = t.last(), usual = 0;
            if (t.size() >= 4) {
                Integer[] a = t.toArray(new Integer[0]);
                int[] gaps = new int[a.length - 1];
                for (int i = 1; i < a.length; i++) gaps[i - 1] = a[i] - a[i - 1];
                Arrays.sort(gaps);
                usual = Math.max(1, gaps[gaps.length / 2]);
            }
            out.put(e.getKey(), new int[]{last, usual, today - last});
        }
        return out;
    }

    /** overdue: usually in touch every few days, and it has been much longer than that */
    static boolean overdue(int[] t) { return t != null && t[1] > 0 && t[2] > Math.max(2 * t[1], t[1] + 7); }

    static String mins(long sec) { return sec < 60 ? sec + " s" : sec < 3600 ? sec / 60 + " min" : sec / 3600 + " h " + (sec / 60) % 60 + " min"; }

    /** their unread messages now: how many and the newest */
    static void unread(Dossier d) {
        int n = 0; String newest = null, app = null; long at = 0;
        String first = d.name.split("\\s+")[0];
        for (int k = 0; k < Link.nKey.length; k++) {
            String who = msgSender(k);
            if (who == null || !(who.equalsIgnoreCase(d.name) || who.equalsIgnoreCase(first))) continue;
            String[] th = k < Link.nThread.length ? Link.nThread[k] : null;
            int m = 0;
            if (th != null) for (String x : th) if (!x.startsWith("me\u0001")) m++;
            n += Math.max(1, m);
            long w = k < Link.nWhen.length ? Link.nWhen[k] : 0;
            if (w >= at) {
                at = w; app = k < Link.nApp.length ? Link.nApp[k] : "";
                String last = th != null && th.length > 0 ? th[th.length - 1] : null;
                newest = last != null && last.indexOf('\u0001') >= 0 ? last.substring(last.indexOf('\u0001') + 1) : (k < Link.nText.length ? Link.nText[k] : "");
            }
        }
        if (n > 0) d.rows.add(new String[]{"UNREAD \u00b7 " + n + (app == null || app.isEmpty() ? "" : " IN " + app.toUpperCase(Locale.getDefault())), "\u201c" + newest + "\u201d", "1"});
    }

    /** how often you are in touch, from the days with a call or message: "every ~9 days · last 3 days ago"; OVERDUE
     *  when the gap now is past twice the usual (and a week more than it); null with fewer than 4 days in touch */
    static String rhythm(TreeSet<Integer> days, int today) {
        if (days.size() < 4) return null;
        Integer[] a = days.toArray(new Integer[0]);
        int[] gaps = new int[a.length - 1];
        for (int i = 1; i < a.length; i++) gaps[i - 1] = a[i] - a[i - 1];
        Arrays.sort(gaps);
        int med = Math.max(1, gaps[gaps.length / 2]), since = today - a[a.length - 1];
        String last = since == 0 ? "today" : since == 1 ? "yesterday" : since + " days ago";
        String usual = med == 1 ? "almost daily" : "every ~" + med + " days";
        if (since > Math.max(2 * med, med + 7)) return "OVERDUE \u00b7 usually " + usual + ", last " + last;
        return usual + " \u00b7 last " + last;
    }

    /** "14 Mar · in 102 days · turns 34" from "1992-03-14" or "--03-14"; TODAY first on the day */
    static String birthday(String v, Calendar now) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4}|-)-?(\\d{2})-(\\d{2})").matcher(v.trim());
        if (!m.find()) return null;
        int mo = Integer.parseInt(m.group(2)) - 1, dd = Integer.parseInt(m.group(3));
        int yr = m.group(1).length() == 4 ? Integer.parseInt(m.group(1)) : 0;
        Calendar t = (Calendar) now.clone();
        Days.midnight(t);
        Calendar b = (Calendar) t.clone(); b.set(Calendar.MONTH, mo); b.set(Calendar.DAY_OF_MONTH, dd);
        if (b.before(t)) b.add(Calendar.YEAR, 1);
        int in = (int) Math.round((b.getTimeInMillis() - t.getTimeInMillis()) / 86400000.0);
        String date = dd + " " + new java.text.DateFormatSymbols(Locale.UK).getShortMonths()[mo];
        String age = yr > 1900 ? " \u00b7 turns " + (b.get(Calendar.YEAR) - yr) : "";
        return in == 0 ? "TODAY" + age : date + " \u00b7 " + (in == 1 ? "tomorrow" : "in " + in + " days") + age;
    }

    /** no other contact has this first name (as the first word of their name) */
    static boolean firstNameUnique(Context c, String first, long id) {
        Cursor q = null;
        try {
            q = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{ContactsContract.Contacts._ID},
                    ContactsContract.Contacts._ID + "!=? AND (" + ContactsContract.Contacts.DISPLAY_NAME + " LIKE ? ESCAPE '\\' OR " + ContactsContract.Contacts.DISPLAY_NAME + " = ? COLLATE NOCASE)",
                    new String[]{String.valueOf(id), first.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + " %", first}, null);
            return q == null || !q.moveToFirst();
        } catch (Throwable t) { return false; } finally { if (q != null) q.close(); }
    }

    /** the next events with them in 60 days: they are invited, or their first name is in the title */
    static void events(Context c, Dossier d, long now) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return;
        android.content.ContentResolver cr = c.getContentResolver();
        HashSet<Long> invited = new HashSet<Long>();
        Cursor q = null;
        if (!d.emails.isEmpty()) try {
            StringBuilder in = new StringBuilder();
            for (int i = 0; i < d.emails.size(); i++) in.append(i == 0 ? "?" : ",?");
            q = cr.query(android.provider.CalendarContract.Attendees.CONTENT_URI, new String[]{android.provider.CalendarContract.Attendees.EVENT_ID},
                    "lower(" + android.provider.CalendarContract.Attendees.ATTENDEE_EMAIL + ") IN (" + in + ")", d.emails.toArray(new String[0]), null);
            while (q != null && q.moveToNext()) invited.add(q.getLong(0));
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); q = null; }
        // the title names them: the first and the last name both (any order), or the first name alone when no other contact
        // shares it ("Maria Sendecka's birthday" is not Maria Elena Perruzza's)
        String[] parts = d.name.trim().split("\\s+");
        String first = parts[0], last = parts.length > 1 ? parts[parts.length - 1] : null;
        java.util.regex.Pattern named = null, namedLast = null;
        if (last != null && last.length() >= 2 && !last.equalsIgnoreCase(first)) {
            named = java.util.regex.Pattern.compile("(?iu)(?<![\\p{L}])" + java.util.regex.Pattern.quote(first) + "(?![\\p{L}])");
            namedLast = java.util.regex.Pattern.compile("(?iu)(?<![\\p{L}])" + java.util.regex.Pattern.quote(last) + "(?![\\p{L}])");
        } else if (first.length() >= 3 && firstNameUnique(c, first, d.id)) {
            named = java.util.regex.Pattern.compile("(?iu)(?<![\\p{L}])" + java.util.regex.Pattern.quote(first) + "(?![\\p{L}])");
        }
        int n = 0;
        try {
            Uri.Builder b = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(b, now); android.content.ContentUris.appendId(b, now + 60 * 86400000L);
            q = cr.query(b.build(), new String[]{android.provider.CalendarContract.Instances.EVENT_ID, android.provider.CalendarContract.Instances.TITLE,
                    android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK), hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK);
            while (q != null && q.moveToNext() && n < 3) {
                String title = q.getString(1) == null ? "" : q.getString(1);
                if (!invited.contains(q.getLong(0)) && (named == null || !named.matcher(title).find() || (namedLast != null && !namedLast.matcher(title).find()))) continue;
                java.util.Date at = new java.util.Date(q.getLong(2));
                d.rows.add(new String[]{n == 0 ? "NEXT TOGETHER" : "", day.format(at) + (q.getInt(3) == 1 ? "" : " " + hm.format(at)) + " \u00b7 " + title, ""});
                n++;
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
    }

    static String ago(long ms) {
        long m = ms / 60000;
        if (m < 2) return "just now";
        if (m < 60) return m + " min ago";
        if (m < 24 * 60) return m / 60 + " h ago";
        long d = m / (24 * 60);
        if (d < 2) return "yesterday";
        if (d < 14) return d + " days ago";
        if (d < 60) return d / 7 + " weeks ago";
        return d / 30 + " months ago";
    }

    /** the contact a number belongs to: {id, lookup key, display name}; null when none (or no contacts access).
     *  The one phone-number lookup: the dialler, the call screen, speed dial and the dossier use it. */
    static String[] byNumberRow(Context c, String number) {
        if (number == null || number.isEmpty() || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                    new String[]{ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY, ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            return q != null && q.moveToFirst() ? new String[]{String.valueOf(q.getLong(0)), q.getString(1), q.getString(2)} : null;
        } catch (Throwable t) { return null; } finally { if (q != null) q.close(); }
    }

    /** the contact with this number, as a lookup URI; null when none */
    static Uri byNumber(Context c, String number) {
        String[] r = byNumberRow(c, number);
        return r == null ? null : ContactsContract.Contacts.getLookupUri(Long.parseLong(r[0]), r[1]);
    }

    /** the contact id for a number, or -1 */
    static long idOf(Context c, String number) { String[] r = byNumberRow(c, number); return r == null ? -1 : Long.parseLong(r[0]); }

    /** the display name for a number, or null */
    static String nameOf(Context c, String number) { String[] r = byNumberRow(c, number); return r == null ? null : r[2]; }

    /** the contact with exactly this name, as a lookup URI; null when none */
    static Uri byName(Context c, String name) {
        if (name == null || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY},
                    ContactsContract.Contacts.DISPLAY_NAME + " = ? COLLATE NOCASE", new String[]{name}, null);
            return q != null && q.moveToFirst() ? ContactsContract.Contacts.getLookupUri(q.getLong(0), q.getString(1)) : null;
        } catch (Throwable t) { return null; } finally { if (q != null) q.close(); }
    }

    /** {lookup key, name} of the contact best matching q (name or first name prefix, most contacted first) */
    static String[] person(Context c, String q) {
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null;
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.Contacts.LOOKUP_KEY, android.provider.ContactsContract.Contacts.DISPLAY_NAME},
                    android.provider.ContactsContract.Contacts.DISPLAY_NAME + " LIKE ? OR " + android.provider.ContactsContract.Contacts.DISPLAY_NAME + " LIKE ?",
                    new String[]{q + "%", "% " + q + "%"}, android.provider.ContactsContract.Contacts.TIMES_CONTACTED + " DESC");
            return k != null && k.moveToFirst() ? new String[]{k.getString(0), k.getString(1)} : null;
        } catch (Throwable t) { return null; } finally { if (k != null) k.close(); }
    }

    static void open(Context c, Uri u) {
        if (u == null) return;
        c.startActivity(new android.content.Intent(c, DossierAct.class).putExtra("uri", u.toString()).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
