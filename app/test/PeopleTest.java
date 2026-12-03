package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The people features' logic, with no device: the pager's matching and patterns, the dossier's rhythm, birthday and
 * weeks in touch, the escape call's words, reply later's times, the conversation pulse, reconnect and drift, and the
 * social battery. Run by test.sh. Exits 1 on any failure.
 */
public class PeopleTest {
    static int fails;

    static void check(String what, boolean ok, Object got) {
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got));
        if (!ok) fails++;
    }


    public static void main(String[] a) throws Exception {
        // ---- people: the pager's matching and patterns, the dossier's rhythm and birthday
        check("people: sender from a group title", "Anna".equals(People.sender("Family: Anna")), People.sender("Family: Anna"));
        check("people: sender drops a message count", "Anna Berg".equals(People.sender("Anna Berg (3 messages)")), People.sender("Anna Berg (3 messages)"));
        check("people: number key", "41234567".equals(People.numKey("+47 412 34 567")) && "41234567".equals(People.numKey("41234567")), People.numKey("+47 412 34 567"));
        java.util.ArrayList<People.Person> pl = new java.util.ArrayList<People.Person>();
        People.Person pa = new People.Person(); pa.key = "a"; pa.name = "Anna Berg"; pa.nums = new String[]{"41234567"}; pa.pattern = 1; pl.add(pa);
        People.Person pb = new People.Person(); pb.key = "b"; pb.name = "Ola Nordmann"; pb.nums = new String[0]; pb.pattern = 2; pl.add(pb);
        check("people: match by full name", People.match(pl, "anna berg", null) == pa, "");
        check("people: match by first name", People.match(pl, "Ola", null) == pb, "");
        check("people: match by number", People.match(pl, null, "+4741234567") == pa, "");
        check("people: no match", People.match(pl, "Kari", "99999999") == null, "");
        People.Person pc = new People.Person(); pc.key = "c"; pc.name = "Anna Lund"; pc.nums = new String[0]; pl.add(pc);
        check("people: an ambiguous first name matches no one", People.match(pl, "Anna", null) == null, "");
        check("people: morse initial", ".-".equals(People.morse("anna")) && "---.".equals(People.morse("\u00d8yvind")) && People.morse("\u5f20") == null, People.morse("anna"));
        long[][] w = People.wave(1, "Anna");
        check("people: morse A is short then long", w[0].length == 5 && w[0][1] == 70 && w[0][3] == 220, java.util.Arrays.toString(w[0]));
        check("people: morse falls back to a heartbeat", People.wave(1, "\u5f20")[0].length == 4 && People.wave(0, "x") == null, "");
        for (int k = 1; k < People.PATTERNS.length; k++) { long[][] q = People.wave(k, "Bo"); check("people: pattern " + k + " times and strengths match", q != null && q[0].length == q[1].length, k); }
        java.util.TreeSet<Integer> dd = new java.util.TreeSet<Integer>(java.util.Arrays.asList(100, 107, 114, 121, 128));
        check("people: rhythm weekly", "every ~7 days \u00b7 last 2 days ago".equals(People.rhythm(dd, 130)), People.rhythm(dd, 130));
        check("people: rhythm overdue", People.rhythm(dd, 150).startsWith("OVERDUE"), People.rhythm(dd, 150));
        check("people: rhythm needs 4 days", People.rhythm(new java.util.TreeSet<Integer>(java.util.Arrays.asList(1, 2, 3)), 5) == null, "");
        java.util.Calendar today = java.util.Calendar.getInstance(); today.set(2026, java.util.Calendar.DECEMBER, 2, 10, 0);
        check("people: birthday ahead with age", "14 Mar \u00b7 in 102 days \u00b7 turns 34".equals(People.birthday("1993-03-14", today)), People.birthday("1993-03-14", today));
        check("people: birthday without a year", "3 Dec \u00b7 tomorrow".equals(People.birthday("--12-03", today)), People.birthday("--12-03", today));
        check("people: birthday today", "TODAY \u00b7 turns 40".equals(People.birthday("1986-12-02", today)), People.birthday("1986-12-02", today));

        // ---- escape call, reply later, the dossier's weeks
        Object[] es = EscapeAct.parse("5");
        check("escape: 5 minutes", es != null && (Integer) es[0] == 300 && es[1] == null, es == null ? null : es[0]);
        es = EscapeAct.parse("30 s mum");
        check("escape: 30 s from Mum", es != null && (Integer) es[0] == 30 && "Mum".equals(es[1]), es == null ? null : es[0] + " " + es[1]);
        es = EscapeAct.parse("");
        check("escape: no time is 1 minute", es != null && (Integer) es[0] == 60, es == null ? null : es[0]);
        es = EscapeAct.parse("anna");
        check("escape: a name alone", es != null && (Integer) es[0] == 60 && "Anna".equals(es[1]), es == null ? null : es[1]);
        check("escape: too short", EscapeAct.parse("2 s") == null, "");
        java.util.Calendar ltAt = java.util.Calendar.getInstance(); ltAt.set(2026, 11, 2, 14, 30);
        java.util.ArrayList<Object[]> lt = Later.times(ltAt);
        check("later: afternoon offers 1 h, 19:00, tomorrow", lt.size() == 3 && "19:00".equals(lt.get(1)[0]) && (Integer) lt.get(1)[1] == 270 && (Integer) lt.get(2)[1] == 18 * 60 + 30, lt.size());
        ltAt.set(java.util.Calendar.HOUR_OF_DAY, 22);
        lt = Later.times(ltAt);
        check("later: late evening offers 1 h and tomorrow", lt.size() == 2 && (Integer) lt.get(1)[1] == 10 * 60 + 30, lt.size());
        People.Dossier pd = new People.Dossier();
        People.weeks(pd, new java.util.TreeSet<Integer>(java.util.Arrays.asList(100, 99, 93, 10)), 100);
        check("people: weeks in touch, newest last", pd.weeks[11] == 2 && pd.weeks[10] == 1 && pd.weeks[0] == 0, java.util.Arrays.toString(pd.weeks));

        // ---- bonds: the pulse, overdue, drift
        long H = 3600000L;
        Bonds.Pulse pu = new Bonds.Pulse();
        Bonds.theirs(pu, 1000L); Bonds.mine(pu, 1000L + 20 * 60000L); Bonds.theirs(pu, 1000L + 20 * 60000L + 2 * H);
        check("pulse: my 20 min and their 2 h", pu.mine.get(0) == 20 * 60000L && pu.theirs.get(0) == 2 * H && pu.pending > 0, pu.mine + " " + pu.theirs);
        String[] pls = Bonds.pulseLines(pu, pu.pending + 26 * H);
        check("pulse: lines and a long wait", pls != null && pls[0].equals("you answer in ~20 min \u00b7 they answer in ~2 h") && pls[1].startsWith("your turn") && "1".equals(pls[2]), pls == null ? null : pls[0] + " / " + pls[1]);
        java.util.TreeSet<Integer> od = new java.util.TreeSet<Integer>(java.util.Arrays.asList(100, 107, 114, 121, 128));
        check("reconnect: overdue after 3 weeks of a weekly rhythm", Bonds.overdue(od, 150) > 0 && Bonds.overdue(od, 132) == 0, Bonds.overdue(od, 150));
        Bonds.Who wa = new Bonds.Who(); wa.name = "Anna Berg"; wa.days.addAll(java.util.Arrays.asList(195, 196, 197, 198));
        Bonds.Who wb = new Bonds.Who(); wb.name = "Ola Nordmann"; for (int x2 = 140; x2 < 193; x2 += 2) wb.days.add(x2);
        String[] dr = Bonds.drift(java.util.Arrays.asList(wa, wb), 200);
        check("reconnect: drift more and less", "Anna".equals(dr[0]) && "Ola".equals(dr[1]), dr[0] + " / " + dr[1]);

        // ---- social battery
        check("social: usual week reads 60 %", Social.battery(600, 600) == 60, Social.battery(600, 600));
        check("social: 60 % heavier is empty", Social.battery(960, 600) == 0, Social.battery(960, 600));
        check("social: a quiet week fills it", Social.battery(360, 600) == 100 && Social.battery(0, 0) == 100, Social.battery(360, 600));
        check("social: a third heavier is low", Social.battery(800, 600) <= 35, Social.battery(800, 600));


        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
