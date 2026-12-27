package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Standing contracts, in plain words: "on the train, only VIPs and delays get through, and tell me what you held at the end",
 * "for 2 hours, only calls get through", "at work, only Anna gets through". While its condition holds (a place, a way of
 * travelling, a meeting, the night, or a time limit) Flow holds every pop-up the contract does not allow; the held ones come back as
 * one card when it ends (Flow.release). One contract at a time; "contract off" ends it, "contract" shows it. Notifications still
 * arrive in the shade: only the pop-ups wait. parse, holds and allow are pure (ContractTest).
 */
final class Contract {
    private Contract() { }

    static final class K {
        String cond = "ALWAYS"; long until; boolean vip, calls;
        final ArrayList<String> words = new ArrayList<String>(), senders = new ArrayList<String>();
        String text = "";
    }

    static final Pattern P = Pattern.compile("^(?:please )?(on|during|while|in|at|when|for|until) (.+?),? (?:only|just) (.+?) (?:(?:can|may|should) )?(?:get|gets|come|comes|pass)(?: through| in)?(?:,? ?and (?:tell|show|give|brief|summari[sz]e)(?: me)?(?: .*)?)?$");

    static String condOf(String w) {
        String s = w.toLowerCase(Locale.ROOT);
        if (s.matches(".*\\b(?:train|bus|tram|transit|commute|commuting|metro|subway)\\b.*")) return "TRANSIT";
        if (s.matches(".*\\b(?:driv\\w*|car|the road)\\b.*")) return "DRIVING";
        if (s.matches(".*\\b(?:meetings?|calls? with|the call)\\b.*")) return "MEETING";
        if (s.matches(".*\\b(?:work|the office|office)\\b.*")) return "WORK";
        if (s.matches(".*\\bhome\\b.*")) return "HOME";
        if (s.matches(".*\\b(?:night|bed|sleep|asleep)\\b.*")) return "NIGHT";
        if (s.matches(".*\\b(?:walk\\w*|run\\w*|jog\\w*)\\b.*")) return "WALKING";
        return null;
    }

    /** the contract a line states, or null; now is for "for 2 hours" and "until 18:00" */
    static K parse(String q, long now) {
        if (q == null) return null;
        Matcher m = P.matcher(q.trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", ""));
        if (!m.matches()) return null;
        K k = new K(); k.text = q.trim();
        String prep = m.group(1), w = m.group(2).trim();
        if (prep.equals("for") && w.matches("\\d+ ?(?:hours?|h|hrs?|minutes?|mins?|m)")) {
            Matcher d = Pattern.compile("(\\d+) ?([a-z]+)").matcher(w); d.matches();
            k.until = now + Integer.parseInt(d.group(1)) * (d.group(2).startsWith("h") ? 3600000L : 60000L);
        } else if (prep.equals("until") && w.matches("\\d{1,2}(?::\\d{2})?")) {
            String[] f = w.split(":");
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(now);
            c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(f[0]));
            c.set(Calendar.MINUTE, f.length > 1 ? Integer.parseInt(f[1]) : 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_YEAR, 1);
            k.until = c.getTimeInMillis();
        } else {
            String cd = condOf(w);
            if (cd == null) return null;
            k.cond = cd;
        }
        for (String t : m.group(3).split(",| and | or | & ")) {
            String s = t.trim().replaceAll("^(?:the|my|any|all)\\s+", "");
            if (s.isEmpty()) continue;
            if (s.matches("vips?|starred(?: people| contacts)?|people who matter|favou?rites?|important people")) k.vip = true;
            else if (s.matches("calls?|phone calls?|ringing")) k.calls = true;
            else if (s.matches("delays?|disruptions?|cancell?ations?|changes?")) {
                for (String x : new String[]{"delay", "delayed", "cancel", "cancelled", "canceled", "disruption", "versp\u00e4tung", "ausfall"}) k.words.add(x);
            }
            else if (s.matches("urgent(?: things| messages| stuff)?")) { k.words.add("urgent"); k.words.add("asap"); }
            else if (s.startsWith("from ")) k.senders.add(s.substring(5).trim());
            else if (s.matches("[a-z\u00e4\u00f6\u00fc\u00df]{2,20}(?: [a-z\u00e4\u00f6\u00fc\u00df]{2,20})?") && !s.matches("everything|anything|stuff|things|messages?|notifications?")) k.senders.add(s);
        }
        return k.vip || k.calls || !k.words.isEmpty() || !k.senders.isEmpty() ? k : null;
    }

    /** does the condition hold, given the phone's readings (mode: Habits.M_*; place "home", "work" or other) */
    static boolean holds(String cond, int mode, boolean meeting, String place, int hour) {
        if (cond.equals("ALWAYS")) return true;
        if (cond.equals("TRANSIT")) return mode == 4;
        if (cond.equals("DRIVING")) return mode == 3;
        if (cond.equals("WALKING")) return mode == 1 || mode == 2;
        if (cond.equals("MEETING")) return meeting;
        if (cond.equals("WORK")) return "work".equals(place);
        if (cond.equals("HOME")) return "home".equals(place);
        if (cond.equals("NIGHT")) return hour >= 22 || hour < 6;
        return false;
    }

    /** may this pop-up through? Alarms and urgent ones always do */
    static boolean allow(K k, boolean vip, boolean call, boolean urgent, String sender, String text) {
        if (urgent) return true;
        if (k.vip && vip) return true;
        if (k.calls && call) return true;
        String s = sender == null ? "" : sender.toLowerCase(Locale.ROOT), t = (text == null ? "" : text).toLowerCase(Locale.ROOT);
        for (String x : k.senders) if (s.contains(x)) return true;
        for (String x : k.words) if (t.contains(x) || s.contains(x)) return true;
        return false;
    }

    static String join(ArrayList<String> L) { StringBuilder b = new StringBuilder(); for (String s : L) { if (b.length() > 0) b.append(';'); b.append(s); } return b.toString(); }

    static String encode(K k) {
        return k.cond + "|" + k.until + "|" + (k.vip ? 1 : 0) + (k.calls ? 1 : 0) + "|" + join(k.words) + "|" + join(k.senders) + "|" + k.text.replace('|', '/').replace('\n', ' ');
    }

    static K decode(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] f = s.split("\\|", -1);
        if (f.length < 6) return null;
        try {
            K k = new K(); k.cond = f[0]; k.until = Long.parseLong(f[1]); k.vip = f[2].charAt(0) == '1'; k.calls = f[2].charAt(1) == '1';
            for (String x : f[3].split(";")) if (!x.isEmpty()) k.words.add(x);
            for (String x : f[4].split(";")) if (!x.isEmpty()) k.senders.add(x);
            k.text = f[5];
            return k;
        } catch (RuntimeException bad) { return null; }
    }

    static String describe(K k) {
        ArrayList<String> a = new ArrayList<String>();
        if (k.vip) a.add("VIPs");
        if (k.calls) a.add("calls");
        if (!k.words.isEmpty()) a.add(k.words.contains("delay") ? "delays" : k.words.get(0));
        for (String s : k.senders) a.add(s);
        StringBuilder b = new StringBuilder();
        for (String s : a) { if (b.length() > 0) b.append(", "); b.append(s); }
        return "only " + b + " get through" + (k.cond.equals("ALWAYS") ? "" : " while " + k.cond.toLowerCase(Locale.ROOT)) + (k.until > 0 ? " until " + Tomorrow.hm(k.until) : "");
    }

    // ---------------------------------------------------------------------------------------------- the phone (glue)

    static K current(Context c) {
        K k = decode(Prefs.str(c, "ctActive", ""));
        if (k != null && k.until > 0 && System.currentTimeMillis() > k.until) { Prefs.of(c).edit().remove("ctActive").apply(); return null; }
        return k;
    }

    /** the contract exists and its condition holds now */
    static boolean active(Context c) {
        K k = current(c);
        if (k == null) return false;
        HudRenderer.Data d = HudBus.data;
        String place = null;
        try { place = Places.at(c, Places.fix); } catch (Throwable e) { place = null; }
        return holds(k.cond, Habits.mode(), d != null && Situ.meeting(d, System.currentTimeMillis()) >= 0, place, Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
    }

    /** from Flow.hold: may this pop-up through the active contract? */
    static boolean allows(Context c, Intent i) {
        K k = current(c);
        if (k == null) return true;
        String pkg = i.getStringExtra("pkg") == null ? "" : i.getStringExtra("pkg");
        boolean call = pkg.contains("dialer") || pkg.contains("incallui") || pkg.contains("telecom");
        String title = i.getStringExtra("title");
        boolean vip = false;
        try { vip = title != null && Vip.is(c, title); } catch (Throwable e) { vip = false; }
        return allow(k, vip, call, i.getBooleanExtra("tnUrgent", false) || i.getBooleanExtra("tnhudAlarm", false), title, i.getStringExtra("text"));
    }

    static boolean is(String l) {
        return l != null && l.trim().toLowerCase(Locale.ROOT).matches("^(?:contract off|end (?:the |my )?contract|cancel (?:the |my )?contract|drop (?:the |my )?contract|contract|my contract|contracts|standing contract)[.!?]*$");
    }

    static void run(Context c, String q, Extra.Out o) {
        String l = q.trim().toLowerCase(Locale.ROOT);
        if (l.matches("^(?:contract off|end (?:the |my )?contract|cancel (?:the |my )?contract|drop (?:the |my )?contract)[.!]*$")) {
            boolean had = current(c) != null; Prefs.of(c).edit().remove("ctActive").apply();
            o.text(had ? "Contract ended. What it held comes back as one card." : "No contract is running."); return;
        }
        if (is(l)) {
            K k = current(c);
            o.text(k == null ? "No contract. Say: on the train, only VIPs and delays get through" : "\"" + k.text + "\"\n" + describe(k) + "\nnow " + (active(c) ? "holding" : "waiting for its condition") + "; " + Flow.held.size() + " held so far");
            return;
        }
        K k = parse(q, System.currentTimeMillis());
        if (k == null) { o.text("Nothing to work out."); return; }
        Prefs.of(c).edit().putString("ctActive", encode(k)).apply();
        o.text("Contract set: " + describe(k) + ".\nPop-ups it does not allow wait, and come back as one card when it ends. Say \"contract off\" to end it.");
    }
}
