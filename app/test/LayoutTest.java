package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Layout checks that need no device: the switcher's grid (sizes by rank, nothing overlapping, nothing past the
 * columns) and the settings tree (every card built in SetWallpaper belongs to exactly one group, and every card a
 * group names is built, so none falls into "More"). The settings check reads the source, as SetWallpaper is an
 * activity. Run by test.sh from the repository root. Exits 1 on any failure.
 */
public class LayoutTest {
    static int fails;

    static void check(String what, boolean ok, Object got) {
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got));
        if (!ok) fails++;
    }

    /** true when no two packed spans share a cell and all lie within cols */
    static String overlap(int[][] sp, int[][] at, int cols) {
        HashSet<String> cells = new HashSet<String>();
        for (int i = 0; i < sp.length; i++) {
            if (at[i] == null) return "span " + i + " not placed";
            if (at[i][0] < 0 || at[i][0] + Math.min(cols, sp[i][0]) > cols) return "span " + i + " past the columns";
            for (int y = at[i][1]; y < at[i][1] + sp[i][1]; y++)
                for (int x = at[i][0]; x < at[i][0] + Math.min(cols, sp[i][0]); x++)
                    if (!cells.add(x + "," + y)) return "cell " + x + "," + y + " twice";
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        // ---- the switcher's grid
        for (int n = 0; n <= 9; n++) for (int pairAt = -1; pairAt < n; pairAt++) for (int eq = 0; eq < 2; eq++) {
            boolean[] pair = new boolean[n];
            if (pairAt >= 0) pair[pairAt] = true;
            int[][] sp = Switcher.spans(pair, eq == 1), at = Switcher.pack(sp, Switcher.COLS);
            String bad = overlap(sp, at, Switcher.COLS);
            if (bad != null) { check("switcher: " + n + " apps, pair at " + pairAt + (eq == 1 ? ", equal" : "") + " packs cleanly", false, bad); continue; }
            int rows = 0; for (int i = 0; i < n; i++) rows = Math.max(rows, at[i][1] + sp[i][1]);
            if (rows != at[n][0]) check("switcher: rows reported for " + n + " apps", false, at[n][0] + " vs " + rows);
        }
        check("switcher: every size and pair position packs without overlap", fails == 0, fails);
        int[][] sp = Switcher.spans(new boolean[]{false, false, false, false, false, false, false, false}, false);
        check("switcher: hottest 4 x 2", sp[0][0] == 4 && sp[0][1] == 2, sp[0][0] + "x" + sp[0][1]);
        check("switcher: next two 2 x 2", sp[1][0] == 2 && sp[1][1] == 2 && sp[2][0] == 2 && sp[2][1] == 2, sp[1][0] + "x" + sp[1][1]);
        check("switcher: then 2 x 1, last 1 x 1", sp[3][1] == 1 && sp[3][0] == 2 && sp[7][0] == 1 && sp[7][1] == 1, sp[7][0] + "x" + sp[7][1]);
        int[][] at = Switcher.pack(sp, Switcher.COLS);
        check("switcher: hottest at the top left", at[0][0] == 0 && at[0][1] == 0, at[0][0] + "," + at[0][1]);
        check("switcher: 8 apps in 7 rows (2 + 2 + 2 + 1)", at[8][0] == 7, at[8][0]);
        int[][] eq = Switcher.spans(new boolean[]{false, true, false}, true);
        check("switcher: equal sizes are 2 x 1, a pair 4 x 1", eq[0][0] == 2 && eq[0][1] == 1 && eq[1][0] == 4 && eq[2][0] == 2, eq[1][0]);

        // ---- the settings tree
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();   // java.nio.file is not in the android-23 jar
        for (String fn : new String[]{"SetWallpaper", "SettingsTree"}) {                // the cards, and the groups' TREE
            java.io.FileInputStream in = new java.io.FileInputStream("app/src/com/tokyonight/hud/live/" + fn + ".java");
            byte[] buf = new byte[65536]; for (int r; (r = in.read(buf)) > 0; ) bo.write(buf, 0, r);
            in.close();
        }
        String src = new String(bo.toByteArray(), "UTF-8");
        ArrayList<String> built = new ArrayList<String>();
        Matcher m = Pattern.compile("\\bcard\\(\"([^\"]+)\"").matcher(src);
        while (m.find()) built.add(m.group(1));
        int t0 = src.indexOf("static final String[][] TREE"), t1 = src.indexOf("};", t0);
        ArrayList<String> named = new ArrayList<String>();
        HashSet<String> groups = new HashSet<String>();
        Matcher row = Pattern.compile("\\{([^{}]+)\\}").matcher(src.substring(t0, t1));
        while (row.find()) {
            Matcher q = Pattern.compile("\"([^\"]+)\"").matcher(row.group(1));
            ArrayList<String> f = new ArrayList<String>();
            while (q.find()) f.add(q.group(1));
            if (f.size() < 3) { check("settings: group " + f + " has a card", false, f); continue; }
            check("settings: group " + f.get(0) + " named once", groups.add(f.get(0)), f.get(0));
            named.addAll(f.subList(2, f.size()));
        }
        check("settings: 13 groups", groups.size() == 13, groups.size());
        for (String c : built) {
            int k = 0; for (String n : named) if (n.equals(c)) k++;
            check("settings: card \"" + c + "\" in exactly one group", k == 1, k);
        }
        for (String n : named) check("settings: group card \"" + n + "\" is built", built.contains(n), "missing");
        HashSet<String> once = new HashSet<String>();
        for (String c : built) check("settings: card title \"" + c + "\" unique", once.add(c), "twice");

        // ---- the feed's label for a weather app's card
        check("feed: weather now", "Now".equals(TileFaces.weatherWhen("Weather com.sec.android.daemonapp", "Groos | 6\u00b0 Fair", "High 10\u00b0 | Low 3\u00b0")), "");
        check("feed: weather tomorrow", "Tomorrow".equals(TileFaces.weatherWhen("Weather", "Tomorrow", "Groos | Generally clear. Highs 7 to 9\u00b0C")), "");
        check("feed: weather warning", "Warning".equals(TileFaces.weatherWhen("Yr", "Yellow warning", "Wind")) == false
                && "Warning".equals(TileFaces.weatherWhen("Weather", "Yellow warning", "Strong wind")), "");
        check("feed: other apps unlabelled", TileFaces.weatherWhen("Messages com.google.android.apps.messaging", "Anna", "see you tomorrow at 5\u00b0") == null, "");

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

        // ---- plan with: the range words, the slots, the message
        java.util.Calendar wed = java.util.Calendar.getInstance(); wed.set(2026, 11, 2, 10, 0, 0); wed.set(java.util.Calendar.MILLISECOND, 0);   // a Wednesday
        check("plan: saturday is 3 days on", java.util.Arrays.equals(Plan.range("saturday", wed), new int[]{3, 1}), java.util.Arrays.toString(Plan.range("saturday", wed)));
        check("plan: weekend from Wednesday", java.util.Arrays.equals(Plan.range("weekend", wed), new int[]{3, 2}), java.util.Arrays.toString(Plan.range("weekend", wed)));
        check("plan: next week starts Monday", java.util.Arrays.equals(Plan.range("next week", wed), new int[]{5, 7}), java.util.Arrays.toString(Plan.range("next week", wed)));
        check("plan: a surname is not a time", Plan.range("berg", wed) == null && Plan.range("", wed)[1] == 7, "");
        java.util.Calendar sat = (java.util.Calendar) wed.clone(); sat.add(java.util.Calendar.DAY_OF_YEAR, 3); sat.set(java.util.Calendar.HOUR_OF_DAY, 0);
        long s0 = sat.getTimeInMillis(), H = 3600000L;
        java.util.ArrayList<long[]> busy = new java.util.ArrayList<long[]>();
        busy.add(new long[]{s0 + 12 * H, s0 + 17 * H});                // Saturday 12-17 taken
        java.util.ArrayList<Long> ps = Plan.slots(busy, s0, s0 + 2 * 24 * H, wed.getTimeInMillis(), 8 * 60, 23 * 60, 3);
        boolean clear = ps.size() == 3;
        for (long t : ps) { if (t < s0 + 17 * H && t + 2 * H > s0 + 12 * H) clear = false; }
        check("plan: three slots around the busy afternoon", clear, ps.size());
        boolean apart = true; for (int i = 1; i < ps.size(); i++) if (ps.get(i) - ps.get(i - 1) < 3 * H) apart = false;
        check("plan: slots 3 h apart", apart, "");
        java.util.ArrayList<Long> one = new java.util.ArrayList<Long>(); one.add(s0 + 14 * H); one.add(s0 + 24 * H + 12 * H);
        check("plan: the message", "Free to meet? I could do Sat 14:00 or Sun 12:00.".equals(Plan.message(one, wed.getTimeInMillis())), Plan.message(one, wed.getTimeInMillis()));
        // ---- chronicle: day words
        int td = Chronicle.dayOf(wed);
        check("chronicle: yesterday", Chronicle.parseDay("yesterday", wed) == td - 1, Chronicle.parseDay("yesterday", wed));
        check("chronicle: 3 days ago", Chronicle.parseDay("3 days ago", wed) == td - 3, "");
        check("chronicle: 1 dec", Chronicle.parseDay("1 dec", wed) == td - 1, Chronicle.parseDay("1 dec", wed) - td);
        check("chronicle: 25 dec is last year's", Chronicle.parseDay("25 dec", wed) == td - 365 + 23, Chronicle.parseDay("25 dec", wed) - td);
        check("chronicle: no future, no nonsense", Chronicle.parseDay("2030-01-01", wed) == Integer.MIN_VALUE && Chronicle.parseDay("one", wed) == Integer.MIN_VALUE, "");
        // ---- bonds: the pulse, overdue, drift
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

        // ---- wear, sigils, year in pixels
        boolean[][] sg = Sigil.rings("Anna Berg"), sg2 = Sigil.rings("anna berg ");
        boolean same = true; int lit0 = 0, lit1 = 0;
        for (int kk = 0; kk < 3; kk++) for (int ii = 0; ii < 12; ii++) if (sg[kk][ii] != sg2[kk][ii]) same = false;
        for (int ii = 0; ii < 12; ii++) { if (sg[0][ii]) lit0++; if (sg[1][ii]) lit1++; }
        check("sigil: the same for the same name, rings 4 to 9 lit", same && lit0 >= 4 && lit0 <= 9 && lit1 >= 4 && lit1 <= 9, lit0 + "/" + lit1);
        check("sigil: initials", "AB".equals(Sigil.initials("Anna Berg")) && "AL".equals(Sigil.initials("Anna Maria Lund")) && "O".equals(Sigil.initials("Ola")) && "".equals(Sigil.initials("+47")), Sigil.initials("Anna Maria Lund"));
        check("sigil: names, not numbers", Sigil.named("Anna") && !Sigil.named("+47 412 34 567") && !Sigil.named("private number"), "");
        float[] yv = new float[365]; for (int i = 0; i < 365; i++) yv[i] = i % 7 == 0 ? 0 : i % 10 + 1;
        float[] yq = YearAct.cuts(yv);
        check("year: five shades, low to high", YearAct.shade(1, yq) == 1 && YearAct.shade(10, yq) == 5 && yq[0] <= yq[3], java.util.Arrays.toString(yq));

        // ---- focus log
        java.util.HashMap<Integer, Long> fd = new java.util.HashMap<Integer, Long>();
        fd.put(100, 30L); fd.put(99, 50L); fd.put(98, 10L); fd.put(97, 40L);
        check("focus: streak up to today", FocusTimer.streak(fd, 100) == 2, FocusTimer.streak(fd, 100));
        check("focus: streak counts from yesterday when today has none yet", FocusTimer.streak(fd, 101) == 2, FocusTimer.streak(fd, 101));
        check("focus: no streak after a gap", FocusTimer.streak(fd, 103) == 0, FocusTimer.streak(fd, 103));
        java.util.ArrayList<long[]> fs = new java.util.ArrayList<long[]>();
        long d0 = Chronicle.start(100) + 9 * 3600000L;
        fs.add(new long[]{d0, d0 + 25 * 60000L, 25, 0}); fs.add(new long[]{d0 + 3600000L, d0 + 3600000L + 50 * 60000L, 50, 2});
        check("focus: minutes per day", FocusTimer.perDay(fs).get(100) == 75L, FocusTimer.perDay(fs).get(100));
        check("focus: minutes are 5 to 180", FocusTimer.minutes("2") == 5 && FocusTimer.minutes("500") == 180 && FocusTimer.minutes("x") == 25, FocusTimer.minutes("2"));

        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
