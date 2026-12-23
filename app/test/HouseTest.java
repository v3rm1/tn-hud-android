package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Bins: the Insert-IT calendar parsed and named; Wear: the layer and the umbrella */
public class HouseTest {
    static int fail;
    static void ok(boolean b, String what) { if (!b) { fail++; System.out.println("FAIL " + what); } }

    static void permute(int[] a, int k, java.util.ArrayList<int[]> out) {
        if (k == a.length) { out.add(a.clone()); return; }
        for (int i = k; i < a.length; i++) { int t = a[k]; a[k] = a[i]; a[i] = t; permute(a, k + 1, out); t = a[k]; a[k] = a[i]; a[i] = t; }
    }

    static int sh(String cmd) throws Exception {
        Process p = new ProcessBuilder("bash", "-c", cmd).redirectErrorStream(true).start();
        java.io.InputStream in = p.getInputStream(); byte[] buf = new byte[4096]; while (in.read(buf) > 0) { }
        return p.waitFor();
    }

    public static void main(String[] a) {
        String ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261208\r\nSUMMARY:Leerung: Wertstoff\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261210\r\nSUMMARY:Leerung: Papier\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261211\r\nSUMMARY:Leerung: Restmüll (14-täglich)\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261212\r\nSUMMARY:Leerung: Bio\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        ArrayList<String> L = Bins.parse(ics);
        ok(L.size() == 4, "four collections " + L);
        ok(L.get(0).equals("20261208\tyellow"), L.get(0));
        ok(L.get(1).equals("20261210\tpaper"), L.get(1));
        ok(L.get(2).equals("20261211\tgeneral waste"), L.get(2));
        ok(L.get(3).equals("20261212\torganic"), L.get(3));
        ok(Bins.kind("Grünschnitt").equals("garden waste"), "garden");
        ok(Bins.kind("Altpapier").equals("paper"), "Altpapier");
        ok(Bins.kind("Sondermüll").equals("Sondermüll"), "unknown kept");

        long now = 1_800_000_000_000L;
        ok(Wear.pick(-8, 0, 0, now).equals("warm coat, hat, gloves"), "cold " + Wear.pick(-8, 0, 0, now));
        ok(Wear.pick(6, 0, 0, now).equals("coat"), "6 still " + Wear.pick(6, 0, 0, now));
        ok(Wear.pick(9, 30, 0, now).equals("coat"), "9 windy " + Wear.pick(9, 30, 0, now));
        ok(Wear.pick(12, 0, 0, now).equals("jacket"), "12 " + Wear.pick(12, 0, 0, now));
        ok(Wear.pick(27, 0, 0, now).equals("t-shirt"), "27 " + Wear.pick(27, 0, 0, now));
        ok(Wear.pick(12, 0, now + 1800000L, now).equals("jacket · umbrella"), "rain soon " + Wear.pick(12, 0, now + 1800000L, now));
        ok(Wear.pick(12, 0, now + 5 * 3600000L, now).startsWith("jacket · umbrella after "), "rain later " + Wear.pick(12, 0, now + 5 * 3600000L, now));
        ok(Spend.match("Sie haben 12,50 \u20ac bei REWE bezahlt"), "rewe paid");
        ok(Spend.match("Payment of \u20ac4.20 to Starbucks"), "wallet");
        ok(Spend.match("Kortkj\u00f8p 249,00 kr REMA 1000"), "nok card");
        ok(!Spend.match("Your parcel is on its way"), "no amount");
        ok(!Spend.match("50% off everything this weekend"), "offer without currency");
        ok(Spend.money(2300, "EUR").equals("\u20ac23"), Spend.money(2300, "EUR"));
        ok(Spend.money(450, "EUR").equals("\u20ac4.50"), Spend.money(450, "EUR"));
        ok(Spend.money(24900, "NOK").equals("249 nok"), Spend.money(24900, "NOK"));
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(2026, 11, 6, 15, 0);   // a Sunday
        java.util.Calendar w = java.util.Calendar.getInstance(); w.setTimeInMillis(Spend.weekStart(k.getTimeInMillis()));
        ok(w.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.MONDAY && w.get(java.util.Calendar.DAY_OF_MONTH) == 30, "week from Monday 30 Nov " + w.getTime());
        {   // Analyse: a C major chord, an A minor chord, a click track at 120 and at 90 beats a minute
            int sr = 11025; short[] cm = new short[sr * 8], am = new short[sr * 8], ck = new short[sr * 20], ck2 = new short[sr * 20];
            double[] cf = {261.63, 329.63, 392.0}, af = {220.0, 261.63, 329.63};
            for (int i = 0; i < cm.length; i++) { double t = i / (double) sr, v = 0, wv = 0; for (double f : cf) v += Math.sin(2 * Math.PI * f * t) + 0.5 * Math.sin(4 * Math.PI * f * t); for (double f : af) wv += Math.sin(2 * Math.PI * f * t) + 0.5 * Math.sin(4 * Math.PI * f * t); cm[i] = (short) (v * 3000); am[i] = (short) (wv * 3000); }
            for (int i = 0; i < ck.length; i++) {
                double t = i / (double) sr, p1 = t % 0.5, p2 = t % (60 / 90.0);
                ck[i] = (short) (Math.sin(2 * Math.PI * 1500 * t) * Math.exp(-p1 * 60) * 12000 + (Math.random() - 0.5) * 300);
                ck2[i] = (short) (Math.sin(2 * Math.PI * 1500 * t) * Math.exp(-p2 * 60) * 12000 + (Math.random() - 0.5) * 300);
            }
            Analyse.Result r1 = Analyse.of(cm, sr), r2 = Analyse.of(am, sr);
            ok(r1.tonic == 0 && r1.major, "key of a C major chord: " + Analyse.name(r1.tonic, r1.major));
            ok(r2.tonic == 9 && !r2.major, "key of an A minor chord: " + Analyse.name(r2.tonic, r2.major));
            double b1 = Analyse.tempo(ck, sr), b2 = Analyse.tempo(ck2, sr);
            ok(Math.abs(b1 - 120) < 3, "tempo of 120: " + b1);
            ok(Math.abs(b2 - 90) < 3, "tempo of 90: " + b2);
            ok(Analyse.camelot(0, true).equals("8B") && Analyse.camelot(9, false).equals("8A") && Analyse.camelot(0, false).equals("5A"), "camelot");
            ok(Analyse.compatible("8B", "9B") && Analyse.compatible("8B", "7B") && Analyse.compatible("8B", "8A") && !Analyse.compatible("8B", "10B") && Analyse.compatible("1A", "12A") && !Analyse.compatible("8B", "9A"), "wheel");
            ok(Analyse.tempoNear(120, 125) && Analyse.tempoNear(120, 61) && !Analyse.tempoNear(120, 100), "tempo near");
        }
        {   // Crashes: the event log's lines of the last day grouped by app
            long nowC = 1780000000000L;
            String log = "1779999000.123  1000  1000 I am_crash: [0,4321,com.example.app,952680005,java.lang.NullPointerException,boom,Foo.java,12]\n"
                    + "1779999500.000  1000  1000 I am_crash: [0,4322,com.example.app,952680005,java.lang.IllegalStateException,x,Foo.java,40]\n"
                    + "1779990000.000  1000  1000 I am_anr: [0,999,com.other,952680005,Input dispatching timed out]\n"
                    + "1700000000.000  1000  1000 I am_crash: [0,1,com.old,1,java.lang.Error,old,Old.java,1]\n"
                    + "garbage line\n";
            java.util.ArrayList<Crashes.App> ca = Crashes.parse(log, nowC, null);
            ok(ca.size() == 2 && ca.get(0).pkg.equals("com.example.app") && ca.get(0).crashes == 2 && ca.get(0).last.equals("IllegalStateException"), "crash group " + ca.size());
            ok(ca.get(1).pkg.equals("com.other") && ca.get(1).anrs == 1 && ca.get(1).last.equals("not responding"), "anr group");
        }
        {
            KbTools.Hit h1 = KbTools.hit("so it is =12*7"), h2 = KbTools.hit("run 5 km in miles"), h3 = KbTools.hit("bake at 180 c to f"), h4 = KbTools.hit("add 2 cups to ml"), h5 = KbTools.hit("250 g in oz"), h6 = KbTools.hit("hello there");
            ok(h1 != null && h1.text.equals("84") && h1.replace == 5, h1 == null ? "calc none" : h1.text + "/" + h1.replace);
            ok(h2 != null && h2.text.equals("3.107 miles"), h2 == null ? "km none" : h2.text);
            ok(h3 != null && h3.text.equals("356 f"), h3 == null ? "temp none" : h3.text);
            ok(h4 != null && h4.text.equals("480 ml"), h4 == null ? "cups none" : h4.text);
            ok(h5 != null && h5.text.equals("8.818 oz"), h5 == null ? "oz none" : h5.text);
            ok(h6 == null && KbTools.hit("5 km in kg") == null, "no false hits");
        }
        ok(NoteAsk.pattern("what did I write about the sourdough starter").equals("sourdough|starter"), NoteAsk.pattern("what did I write about the sourdough starter"));
        ok(NoteAsk.pattern("the and of").isEmpty() && NoteAsk.pattern("Dentist; rm -rf").equals("dentist"), "note pattern is safe: " + NoteAsk.pattern("Dentist; rm -rf"));
        ok(NewEvent.quarter(1780000000000L + 6 * 60000L) % (15 * 60000L) == 0 && Math.abs(NewEvent.quarter(1780000000000L + 8 * 60000L) - (1780000000000L + 8 * 60000L)) <= 7.5 * 60000L, "new event rounds to the quarter hour");
        {   // SideBox: which hours, which departures, where the ticks go
            long sbNow = 1780000000000L, sbH = 3600000L;
            long[] hr = new long[24]; for (int i = 0; i < 24; i++) hr[i] = sbNow - 30 * 60000L - 5 * sbH + i * sbH;
            int[] sbw = SideBox.hours(hr, 24, sbNow, 12);
            ok(sbw != null && sbw[0] == 5 && sbw[1] == 12, sbw == null ? "no hours" : "hours from " + sbw[0] + " n " + sbw[1]);
            ok(SideBox.hours(hr, 8, sbNow, 12) == null && SideBox.hours(null, 0, sbNow, 12) == null, "too few hours");
            long[] at = {sbNow - 5 * 60000L, sbNow + 3 * 60000L, sbNow + 20 * 60000L, sbNow + 50 * 60000L, sbNow - 90000L};
            int[] sn = SideBox.soon(at, sbNow, 5);
            ok(java.util.Arrays.equals(sn, new int[]{1, 2}) || java.util.Arrays.equals(sn, new int[]{1, 2, 4}), "soon " + java.util.Arrays.toString(sn));
            ok(Math.abs(SideBox.along(sbNow + SideBox.AHEAD / 2, sbNow, 100f) - 50f) < 0.01f && SideBox.along(sbNow - 5, sbNow, 100f) == 0f && SideBox.along(sbNow + 2 * SideBox.AHEAD, sbNow, 100f) == 100f, "along");
            ok(SideBox.nearest(new float[]{10, 50, 90}, 60) == 1 && SideBox.nearest(new float[0], 5) == -1, "nearest");
        }
        {   // Setlist: the wheel, the tempo, the path
            ok(Setlist.keyCost("8B", "8B") == 0 && Setlist.keyCost("8B", "9B") == 1 && Setlist.keyCost("8B", "8A") == 1 && Setlist.keyCost("1A", "12A") == 1 && Setlist.keyCost("8B", "2B") == 6, "key cost");
            ok(Setlist.tempoCost(120, 120) < 0.01 && Setlist.tempoCost(120, 60) < 0.01 && Math.abs(Setlist.tempoCost(100, 106) - 1) < 0.05, "tempo cost");
            java.util.ArrayList<Setlist.Item> pool = new java.util.ArrayList<Setlist.Item>();
            String[] cams = {"8B", "3A", "9B", "1B", "8A", "10B", "4A", "9A"}; double[] bp = {120, 90, 124, 128, 118, 126, 95, 121};
            for (int i = 0; i < cams.length; i++) pool.add(new Setlist.Item(i, cams[i], bp[i], "a" + (i % 3), 200000L + i * 1000L));
            java.util.ArrayList<Setlist.Item> pa = Setlist.order(pool, 0);
            java.util.ArrayList<Setlist.Item> naive = new java.util.ArrayList<Setlist.Item>(pool);
            ok(pa.size() == pool.size() && Setlist.total(pa) <= Setlist.total(naive) + 1e-9 && pa.get(0).id == 0, "order is a path no worse than the given order: " + Setlist.total(pa) + " vs " + Setlist.total(naive));
            java.util.ArrayList<Setlist.Item> ch = Setlist.chain(pool, 0, 4);
            ok(ch.size() == 4 && ch.get(0).id == 0, "chain of four");
            java.util.ArrayList<Setlist.Item> ar = Setlist.arc(pool);
            boolean up = true; for (int i = 1; i < ar.size(); i++) if (Setlist.folded(ar.get(i).bpm) + 4.01 < Setlist.folded(ar.get(i - 1).bpm)) up = false;
            ok(ar.size() == pool.size() && up, "arc rises in tempo");
            java.util.ArrayList<Setlist.Item> pk = Setlist.pick(pool, 800000L, new java.util.Random(7));
            long sum = 0; for (Setlist.Item it : pk) sum += it.dur;
            ok(sum >= 740000L && sum <= 890000L, "pick fills the time: " + sum);
            ok(Setlist.median(java.util.Arrays.asList(110f, 120f, 100f)) == 110f && Setlist.median(new java.util.ArrayList<Float>()) == 0f, "median");
            ok(Setlist.near(112, 112, 0.06) && Setlist.near(112, 56, 0.06) && Setlist.near(112, 224, 0.06) && !Setlist.near(112, 90, 0.06), "near cadence");
        }
        {   // Macro: a tap, a swipe and a long press from getevent lines
            Macro.Rec r = new Macro.Rec(1000, 2000, 500, 1000);
            String[] tap = {"EV_ABS ABS_MT_SLOT 00000000", "EV_ABS ABS_MT_TRACKING_ID 00000001", "EV_ABS ABS_MT_POSITION_X 000000c8", "EV_ABS ABS_MT_POSITION_Y 000001f4", "EV_SYN SYN_REPORT 00000000"};
            for (String ln : tap) r.line(ln, 1000);
            r.line("EV_ABS ABS_MT_TRACKING_ID ffffffff", 1090); r.line("EV_SYN SYN_REPORT 00000000", 1090);
            String[] sw = {"EV_ABS ABS_MT_TRACKING_ID 00000002", "EV_ABS ABS_MT_POSITION_X 00000064", "EV_ABS ABS_MT_POSITION_Y 000003e8", "EV_SYN SYN_REPORT 00000000"};
            for (String ln : sw) r.line(ln, 3000);
            r.line("EV_ABS ABS_MT_POSITION_X 000000c8", 3100); r.line("EV_ABS ABS_MT_POSITION_Y 00000190", 3200); r.line("EV_SYN SYN_REPORT 00000000", 3200);
            r.line("EV_ABS ABS_MT_TRACKING_ID ffffffff", 3300); r.line("EV_SYN SYN_REPORT 00000000", 3300);
            for (String ln : new String[]{"EV_ABS ABS_MT_TRACKING_ID 00000003", "EV_ABS ABS_MT_POSITION_X 0000012c", "EV_ABS ABS_MT_POSITION_Y 000001f4", "EV_SYN SYN_REPORT 00000000"}) r.line(ln, 9000);
            r.line("EV_ABS ABS_MT_TRACKING_ID ffffffff", 9800); r.line("EV_SYN SYN_REPORT 00000000", 9800);
            ok(r.steps.size() == 3, "macro steps " + r.steps.size());
            Macro.Step a1 = r.steps.get(0), a2 = r.steps.get(1), a3 = r.steps.get(2);
            ok(a1.kind.equals("tap") && a1.x1 == 100 && a1.y1 == 250 && a1.delay == 0, "tap scaled " + a1.kind + a1.x1 + "," + a1.y1);
            ok(a2.kind.equals("swipe") && a2.x1 == 50 && a2.y1 == 500 && a2.x2 == 100 && a2.y2 == 200 && a2.delay == 1910, "swipe " + a2.x1 + "," + a2.y1 + ">" + a2.x2 + "," + a2.y2 + " delay " + a2.delay);
            ok(a3.kind.equals("swipe") && a3.x1 == a3.x2 && a3.dur >= 600 && a3.delay == 5000, "long press " + a3.kind + " " + a3.dur + " delay " + a3.delay);
            r.trim(10000, 5000);
            ok(r.steps.size() == 2, "the last five seconds are cut: " + r.steps.size());
            java.util.ArrayList<Macro.Step> back = Macro.decode(Macro.encode(r.steps));
            ok(back.size() == 2 && back.get(1).x2 == 100, "macro encode and decode");
            ok(Macro.clean("Bedtime  Routine!").equals("bedtime routine"), "macro name");
        }
        {   // Typing: speed, streak, report
            ok(Typing.wpm(60, 120000L) == 30.0 && Typing.wpm(10, 5000L) == 0, "wpm");
            java.util.TreeMap<Long, long[]> d = new java.util.TreeMap<Long, long[]>();
            d.put(100L, new long[]{50, 300, 120000L}); d.put(99L, new long[]{40, 250, 100000L}); d.put(98L, new long[]{0, 0, 0}); d.put(97L, new long[]{30, 200, 60000L});
            ok(Typing.streak(d, 100L) == 2 && Typing.streak(d, 101L) == 2 && Typing.streak(d, 103L) == 0, "streak " + Typing.streak(d, 100L));
            String rep = Typing.report(d, 100L, 812, java.util.Arrays.asList("meeting (40)", "tomorrow (22)"));
            ok(rep.contains("Today: 50 words, 25 a minute") && rep.contains("Streak: 2 days") && rep.contains("learnt 812 words") && rep.contains("meeting (40)"), rep);
        }
        {   // Dict: prefixes without accents, typos
            Dict dd = new Dict(java.util.Arrays.asList("the", "to", "they", "there", "then", "hello", "help", "world", "\u017c\u00f3\u0142\u0107", "\u017c\u00f3\u0142w", "zolza", "ko\u015b\u0107", "stra\u00dfe", "i"));
            ok(dd.complete("th", 3).equals(java.util.Arrays.asList("the", "they", "there")) && dd.complete("TH", 2).size() == 2 && dd.complete("the", 3).equals(java.util.Arrays.asList("they", "there", "then")), "complete " + dd.complete("th", 3));
            ok(dd.complete("zol", 3).equals(java.util.Arrays.asList("\u017c\u00f3\u0142\u0107", "\u017c\u00f3\u0142w", "zolza")) && dd.complete("kos", 2).equals(java.util.Arrays.asList("ko\u015b\u0107")) && dd.complete("strasse", 2).equals(java.util.Arrays.asList("stra\u00dfe")), "accents ignored " + dd.complete("zol", 3));
            ok(Dict.fold("\u0141\u00f3d\u017a").equals("lodz") && Dict.fold("Stra\u00dfe").equals("strasse"), "fold");
            ok(Dict.distance("helo", "hello", 2) == 1 && Dict.distance("teh", "the", 2) == 1 && Dict.distance("abc", "xyz", 2) == 3, "distance");
            ok(dd.correct("helo", 3).equals(java.util.Arrays.asList("hello", "help")) && dd.correct("teh", 2).contains("the") && dd.correct("hello", 2).isEmpty() && dd.correct("qqqq", 2).isEmpty(), "correct " + dd.correct("helo", 3));
            ok(dd.has("Hello") && !dd.has("helo"), "has");
        }
        ok(Dict.cased("hello", "He").equals("Hello") && Dict.cased("hello", "HE").equals("HELLO") && Dict.cased("hello", "he").equals("hello") && Dict.cased("hello", "H").equals("Hello"), "cased");
        ok(Dict.lastWord("see you ").equals("you") && Dict.lastWord("zażółć gęślą ").equals("gęślą") && Dict.lastWord("Hello, ").isEmpty() && Dict.lastWord("12 ").isEmpty(), "last word");
        {   // Emoji: the tabs and the recent list
            boolean allOk = true;
            for (int i = 1; i <= 7; i++) { java.util.ArrayList<String> el = Emoji.tab(i); java.util.HashSet<String> eu = new java.util.HashSet<String>(el); if (el.size() < 20 || eu.size() != el.size()) allOk = false; }
            ok(allOk && Emoji.TAB.length == 8 && Emoji.faces().get(0).equals("\ud83d\ude00") && Emoji.cp(0x1F44D).equals("\ud83d\udc4d"), "emoji tabs");
            java.util.ArrayList<String> er = Emoji.recent(new java.util.ArrayList<String>(java.util.Arrays.asList("a", "b", "c")), "c", 3);
            ok(er.equals(java.util.Arrays.asList("c", "a", "b")) && Emoji.recent(er, "d", 3).equals(java.util.Arrays.asList("d", "c", "a")), "recent emoji " + er);
        }
        {   // SkyTint: the colours round the day
            int noon = SkyTint.colour(60, true, 0), night = SkyTint.colour(-30, true, 0), dawn = SkyTint.colour(-4, true, 0), dusk = SkyTint.colour(0, false, 0), grey = SkyTint.colour(60, true, 100);
            ok(noon == 0xFF7DCFFF && night == 0xFFBB9AF7 && dawn == 0xFFF7768E && dusk == 0xFFE0AF68, "sky key colours " + Integer.toHexString(noon) + " " + Integer.toHexString(night) + " " + Integer.toHexString(dawn) + " " + Integer.toHexString(dusk));
            ok(SkyTint.distance(grey, 0xFFA9B1D6) < SkyTint.distance(noon, 0xFFA9B1D6) && SkyTint.colour(-30, true, 100) == night, "overcast greys the day, not the night");
            int mid = SkyTint.colour(10.5, true, 0);
            ok(SkyTint.distance(mid, 0xFF73DACA) > 0 && SkyTint.distance(mid, 0xFF7DCFFF) > 0 && SkyTint.distance(mid, 0xFF73DACA) < 40, "blended between key colours");
            ok(SkyTint.distance(0xFF102030, 0xFF102030) == 0 && SkyTint.distance(0xFF000000, 0xFF010101) == 3, "distance");
        }
        {   // Flip: the ledger's grouping
            java.util.ArrayList<String[]> fl = new java.util.ArrayList<String[]>();
            fl.add(new String[]{"1", "WhatsApp", "Anna", "hi"}); fl.add(new String[]{"2", "Gmail", "Bill", "x"}); fl.add(new String[]{"3", "WhatsApp", "Ben", "yo"}); fl.add(new String[]{"4", "Signal", "C", "z"}); fl.add(new String[]{"5", "Slack", "D", "w"}); fl.add(new String[]{"6", "WhatsApp", "E", "v"});
            ok(Flip.say(Flip.group(fl)).startsWith("3 whatsapp, 1 ") && Flip.say(Flip.group(fl)).endsWith("+1"), Flip.say(Flip.group(fl)));
            ok(Flip.dur(90 * 60000L).equals("1 h 30") && Flip.dur(20 * 60000L).equals("20 min") && Flip.dur(30000L).equals("1 min"), "dur");
        }
        {   // ZoomData: minutes per day, split over midnight; the grid's Monday
            long g = ZoomData.gridStart(1780000000000L), DAYMS = 86400000L;
            ok(ZoomData.weekStart(g) == g && ZoomData.daysBetween(g, g + 3 * DAYMS) == 3 && ZoomData.daysIn(1780000000000L) >= 28, "grid start is a week start");
            long[] bb = {g + 10 * 3600000L, g + 23 * 3600000L, g + DAYMS + 9 * 3600000L}, ee = {g + 11 * 3600000L + 30 * 60000L, g + DAYMS + 2 * 3600000L, g + DAYMS + 10 * 3600000L};
            boolean[] al = {false, false, true}; String[] tt = {"standup", "night shift", "holiday"};
            ZoomData.Day[] dd = ZoomData.compute(bb, ee, al, tt, 3, g, 7);
            ok(dd[0].minutes == 90 + 60 && dd[1].minutes == 120 && dd[0].events == 2 && dd[1].events == 2 && dd[1].all == 1 && dd[2].events == 0, "minutes " + dd[0].minutes + "/" + dd[1].minutes);
            ok(dd[0].titles.size() == 2 && dd[0].titles.get(0).equals("standup") && ZoomData.heat(dd[2]) == 0f && ZoomData.heat(dd[0]) > ZoomData.heat(dd[1]) && ZoomData.heat(dd[1]) >= 0.12f, "titles and heat");
        }
        ok(Feel.kind("com.whatsapp") == 0 && Feel.kind("com.google.android.gm") == 1 && Feel.kind("de.dhl.paket") == 4 && Feel.kind("com.instagram.android") == 5 && Feel.kind("com.example.unknown") == -1, "feel kinds");
        ok(NoteLog.secretish("Your code", "G-123456 is your verification code") && !NoteLog.secretish("Anna", "see you at 6"), "notelog secretish");
        ok(ShareAct.items("- milk\n2. eggs\n\n\u2022 bread \n").toString().equals("[milk, eggs, bread]"), "share items " + ShareAct.items("- milk\n2. eggs\n\n\u2022 bread \n"));
        ok(NetCut.safe("com.spotify.music") && !NetCut.safe("com.tokyonight.hud.live") && !NetCut.safe("moe.shizuku.privileged.api") && !NetCut.safe("a b"), "netcut safe");
        ok("big".equals(Display.profile("big text")) && "calm".equals(Display.profile("animations off")) && "normal".equals(Display.profile("default text")) && Display.profile("hello") == null, "display profiles");
        java.util.ArrayList<double[]> geq = HeadEq.parseGraphic("GraphicEQ: 20 -3.0; 100 2.0; 1000 0.0; 10000 6.0; 20000 -20.0");
        float[] hg = HeadEq.gains(geq);
        ok(geq.size() == 5 && hg.length == HeadEq.BANDS.length + 1, "graphic eq parse");
        ok(Math.abs(hg[6] - 2f) < 0.01f && Math.abs(hg[16]) < 0.01f && hg[hg.length - 2] < 6f && hg[hg.length - 2] > -12.01f, "eq bands " + java.util.Arrays.toString(hg));
        ok(hg[hg.length - 1] <= -5.9f && hg[hg.length - 1] >= -6.1f, "preamp takes the loudest boost off " + hg[hg.length - 1]);
        String idx = "- [Sony WH-1000XM4](./oratory1990/over-ear/Sony%20WH-1000XM4) by oratory1990 on over-ear\n- [Samsung Galaxy Buds2 Pro](./crinacle/711%20in-ear/Samsung%20Galaxy%20Buds2%20Pro) by crinacle on 711 in-ear\n- [Samsung Galaxy Buds2](./Rtings/in-ear/Samsung%20Galaxy%20Buds2) by Rtings on in-ear\n";
        String[] mh = HeadEq.match(idx, "Galaxy Buds2 Pro");
        ok(mh != null && mh[0].equals("Samsung Galaxy Buds2 Pro"), mh == null ? "no match" : mh[0]);
        ok(HeadEq.match(idx, "JBL Flip 6") == null, "no profile for an unrelated speaker");
        ok(HeadEq.url("crinacle/711%20in-ear/1Custom%20SA02").endsWith("/1Custom%20SA02/1Custom%20SA02%20GraphicEQ.txt"), HeadEq.url("crinacle/711%20in-ear/1Custom%20SA02"));
        ok(Trigger.matches("bt:buds", "bt:galaxy buds2 pro") && !Trigger.matches("bt:buds", "btoff:galaxy buds2 pro") && Trigger.matches("plugged", "plugged") && !Trigger.matches("plugged", "unplugged"), "trigger match");
        ok(Trigger.event("i plug in").equals("plugged") && Trigger.event("my buds disconnect").equals("btoff:buds") && Trigger.event("i get back to home").equals("arrive:home"), "trigger events");
        ok(Digest.first("  hello \n  world  ").equals("hello world"), "digest first");
        java.util.HashMap<String, Long>[] spSh = Spend.newShops(); long[] by = new long[7];
        by[1] = 2300; Spend.addShop(spSh[1], "REWE", 1800); Spend.addShop(spSh[1], "dm", 500); Spend.addShop(spSh[1], "REWE", 0);
        by[3] = 450; Spend.addShop(spSh[3], "Bakery", 450);
        String[] nt = Spend.notes(by, spSh, "EUR");
        ok(nt[0].equals("none") && nt[1].equals("\u20ac23 \u00b7 REWE +1") && nt[3].equals("\u20ac4.50 \u00b7 Bakery"), java.util.Arrays.toString(nt));
        ok(Returns.window("Amazon.de", 0) == 30 && Returns.window("Zalando", 0) == 100 && Returns.window("Otto", 0) == 14 && Returns.window("Otto", 30) == 30, "windows");
        ok(Returns.WORDS.matcher("Ihr Paket wurde zugestellt").find(), "zugestellt");
        ok(((Integer) Moods.parse("romantic dinner")[0]) == Moods.DINNER, "dinner");
        ok("italian".equals(Moods.parse("italian tonight")[1]), "cuisine");
        ok(((Integer) Moods.parse("I want a quiet evening")[0]) == Moods.QUIET, "quiet");
        ok(((Integer) Moods.parse("maybe a walk by the river")[0]) == Moods.WALK, "walk");
        ok(((Integer) Moods.parse("somewhere to read with coffee")[0]) == Moods.COFFEE, "coffee");
        ok(Moods.parse("battery level") == null, "not a mood");
        java.util.Calendar sat = java.util.Calendar.getInstance(); sat.set(2026, 11, 5, 20, 0);    // Saturday 20:00
        java.util.Calendar sun = java.util.Calendar.getInstance(); sun.set(2026, 11, 6, 12, 0);    // Sunday noon
        java.util.Calendar late = java.util.Calendar.getInstance(); late.set(2026, 11, 6, 0, 30);  // Sunday 00:30
        ok(Moods.open("Mo-Sa 17:00-23:00", sat) == 1, "open Sat evening");
        ok(Moods.open("Mo-Sa 17:00-23:00", sun) == -1, "closed Sunday");
        ok(Moods.open("Mo-Fr 08:00-18:00; Sa 09:00-14:00", sat) == -1, "Sat closed by 20:00");
        ok(Moods.open("Tu-Su 18:00-01:00", late) == 1, "past midnight, Saturday's late hours");
        ok(Moods.open("Mo-Su 11:30-14:30,17:30-22:30", sat) == 1, "two spans");
        ok(Moods.open("Mo-Su 11:30-14:30,17:30-20:30", sat) == -1, "closing within the hour");
        ok(Moods.open("24/7", sun) == 1, "24/7");
        ok(Moods.open("", sun) == 0 && Moods.open("Mo-Fr 10:00-18:00; PH off", sun) == -1, "unknown and holiday rule");
        ok(Moods.open("sunrise-sunset", sun) == 0, "unreadable is unknown");
        ok(Moods.until("Mo-Sa 17:00-23:00", sat).equals("until 23:00"), Moods.until("Mo-Sa 17:00-23:00", sat));
        ok("G".equals(Trips.plug("GB")) && "C/F".equals(Trips.plug("NO")) && "J".equals(Trips.plug("CH")) && "A/B".equals(Trips.plug("US")), "plugs");
        java.util.ArrayList<String> P = Trips.rules(3, new double[]{-2, 4, 70}, "NO", "DE", false);
        ok(P.contains("warm coat") && P.contains("umbrella or rain jacket") && P.contains("ID card") && !P.contains("passport") && !P.toString().contains("adapter"), "Oslo winter " + P);
        ok(P.contains("4\u00d7 underwear"), "underwear for 4 days " + P);
        P = Trips.rules(5, new double[]{18, 29, 10}, "GB", "DE", true);
        ok(P.contains("passport") && P.contains("plug adapter (type G)") && P.contains("swimwear") && P.contains("laptop & charger") && P.contains("laundry bag"), "London summer work " + P);
        java.util.regex.Matcher tm = Trips.TO.matcher("Flight to Oslo (SK4712) ");
        ok(tm.find() && tm.group(1).equals("Oslo"), "to Oslo");
        tm = Trips.TO.matcher("ICE nach Berlin Hbf ");
        ok(tm.find() && tm.group(1).startsWith("Berlin"), "nach Berlin");
        ok("https://teams.microsoft.com/l/meetup-join/19%3ameeting_abc/0?context=x".equals(WeekAhead.join("Join: https://teams.microsoft.com/l/meetup-join/19%3ameeting_abc/0?context=x  more text")), "teams link");
        ok("https://uia.zoom.us/j/123456".equals(WeekAhead.join("<a href=\"https://uia.zoom.us/j/123456\">")), "zoom link");
        ok(WeekAhead.join("Room 3.1, https://example.com/x") == null, "no meeting link");
        ok(SmartAlarm.level(73, 1, 80) == 2 && SmartAlarm.level(61, -1, 60) == 2 && SmartAlarm.level(65, 6, 90) == 1 && SmartAlarm.level(65, 6, 40) == 0 && SmartAlarm.level(3, 4, 0) == 0, "alarm weather levels");
        ok(Ears.shorten("Running ten minutes late").equals("Running ten minutes late"), "short message as is");
        String longMsg = "Hey! I wanted to tell you that the meeting tomorrow moved to the big room on the third floor. Also bring the slides. And the printouts for everyone, please, thanks a lot. See you there at nine sharp, and do not forget the coffee for the team either.";
        ok(Ears.shorten(longMsg).endsWith("\u2026 and more.") && Ears.shorten(longMsg).length() < 200, "long message cut " + Ears.shorten(longMsg));
        ok(Fuji.light(3, 30).equals(Fuji.OVERCAST) && Fuji.light(0, 4).equals(Fuji.GOLDEN) && Fuji.light(3, 4).equals(Fuji.OVERCAST) && Fuji.light(61, 20).equals(Fuji.RAIN)
                && Fuji.light(45, 20).equals(Fuji.FOG) && Fuji.light(73, 20).equals(Fuji.SNOW) && Fuji.light(0, -3).equals(Fuji.BLUE) && Fuji.light(0, -12).equals(Fuji.NIGHT), "light");
        for (String lt : new String[]{Fuji.SUNNY, Fuji.PARTLY, Fuji.OVERCAST, Fuji.RAIN, Fuji.FOG, Fuji.SNOW, Fuji.GOLDEN, Fuji.BLUE, Fuji.NIGHT}) {
            java.util.ArrayList<String[]> R = Fuji.recipes(lt);
            ok(R.size() == Fuji.RECIPES.length && (R.get(0)[1].equals(lt) || lt.equals(Fuji.PARTLY) && R.get(0)[1].equals(Fuji.PARTLY)), "a recipe for " + lt);
        }
        for (String[] r : Fuji.RECIPES) ok(r.length % 2 == 1 && r.length >= 21, "recipe pairs " + r[0]);
        ok(Math.abs(Fuji.ev100(2560) - 10) < 0.01, "EV100 of 2560 lux " + Fuji.ev100(2560));
        ok(Fuji.speed(Fuji.shutter(15, 16, 100, 0)).equals("1/125"), "sunny 16 " + Fuji.speed(Fuji.shutter(15, 16, 100, 0)));
        ok(Fuji.speed(1 / 250.0).equals("1/250") && Fuji.speed(2.4).equals("2.5\u2033") && Fuji.speed(80).equals("1\u203220\u2033") && Fuji.speed(0.4).equals("0.4\u2033"), "speeds " + Fuji.speed(2.4) + " " + Fuji.speed(80) + " " + Fuji.speed(0.4));
        String fw = "<div class=\"accordion-item open\"> <a class=\"accordion-title\" href=\"javascript:;\">\n\t\tVer.1.32\t</a> <div class=\"accordion-content\"> <p>The firmware update Ver.1.32 from Ver.1.31 incorporates the following issues:</p> <ol><li><p>A firmware bug is fixed.</p></li></ol> </div></div>"
                + "<small class=\"post-list__date\">01.15.2026</small> <span class=\"post-list__title\">X-T50 Firmware Update Ver.1.32</span>";
        String[] f = Fuji.parseFirmware(fw);
        ok(f != null && f[0].equals("1.32") && f[1].equals("01.15.2026") && f[2].endsWith("A firmware bug is fixed."), "firmware " + java.util.Arrays.toString(f));
        ok(Fuji.theme().length() > 2, "theme");
        // where each photo was taken
        java.util.ArrayList<double[]> hist = new java.util.ArrayList<double[]>();
        hist.add(new double[]{1000000, 49.0, 8.0, 100}); hist.add(new double[]{1000000 + 20 * 60000L, 49.1, 8.2, 120});
        double[] at = Geotag.locate(hist, 1000000 + 5 * 60000L);
        ok(at != null && Math.abs(at[0] - 49.025) < 1e-9 && Math.abs(at[1] - 8.05) < 1e-9 && Math.abs(at[2] - 105) < 1e-9, "geotag interpolates " + java.util.Arrays.toString(at));
        hist.clear(); hist.add(new double[]{0, 49.0, 8.0, Double.NaN}); hist.add(new double[]{4 * 3600000L, 49.0005, 8.0005, Double.NaN});
        at = Geotag.locate(hist, 2 * 3600000L);
        ok(at != null && at[0] == 49.0, "geotag: stayed put for 4 h");
        hist.clear(); hist.add(new double[]{0, 49.0, 8.0, 0}); hist.add(new double[]{4 * 3600000L, 50.0, 9.0, 0});
        ok(Geotag.locate(hist, 2 * 3600000L) == null, "geotag: moved far in a gap, no guess");
        ok(Geotag.locate(hist, 8 * 60000L) != null && Geotag.locate(hist, 12 * 60000L) == null, "geotag: nearest within 10 min");
        java.util.TimeZone ber = java.util.TimeZone.getTimeZone("Europe/Berlin");
        ok(Geotag.takenAt("2026:12:05 14:00:00", "+01:00", ber) == 1796475600000L, "takenAt with offset " + Geotag.takenAt("2026:12:05 14:00:00", "+01:00", ber));
        ok(Geotag.takenAt("2026:07:05 14:00:00", null, ber) == 1783252800000L, "takenAt in summer time " + Geotag.takenAt("2026:07:05 14:00:00", null, ber));
        ok(Geotag.takenAt("garbage", null, ber) == -1, "takenAt garbage");
        ok(Geotag.dms(49.5).equals("49/1,30/1,0/1000") && Geotag.dms(-8.4669).equals("8/1,28/1,840/1000"), "dms " + Geotag.dms(49.5) + " " + Geotag.dms(-8.4669));
        // stars tonight (Mannheim)
        long t0 = 1765386000000L;                                     // 2025-12-10 17:00 UTC
        long[] ct = new long[30]; float[] clear = new float[30], cloudy = new float[30];
        for (int i = 0; i < 30; i++) { ct[i] = t0 + i * 3600000L; cloudy[i] = 90; }
        double[] wd = Fuji.astro(t0, 49.49, 8.47, ct, clear);
        System.out.println("  astro Dec clear " + java.util.Arrays.toString(wd));
        ok(wd[0] > 0 && wd[6] == 1 && wd[0] >= t0 && wd[1] - wd[0] >= 3600000, "astro: a dark December evening before moonrise");
        double[] wc = Fuji.astro(t0, 49.49, 8.47, ct, cloudy);
        ok(wc[0] == 0 && (wc[7] == 3 || wc[7] == 2), "astro: cloudy night has no window " + java.util.Arrays.toString(wc));
        double[] ws = Fuji.astro(1782064800000L, 49.49, 8.47, null, null);  // 2026-06-21 18:00 UTC
        System.out.println("  astro June " + java.util.Arrays.toString(ws));
        ok(ws[6] == 0, "astro: no full darkness at midsummer in Mannheim");
        ok(Math.abs(Fuji.npf(16, 2.8) - 11.83) < 0.05, "NPF 16 mm f/2.8 " + Fuji.npf(16, 2.8));
        // flight mode by itself: a 90-minute flight, Mannheim (100 m) to Oslo (200 m)
        AutoFlight.State fs = new AutoFlight.State();
        int up = -1, down = -1; long T = 0;
        float[] prof = new float[130];
        for (int i = 0; i < 130; i++) prof[i] = i < 10 ? 100 : i < 25 ? 100 + (i - 10) * 130 : i < 85 ? 2050 : i < 105 ? 2050 - (i - 85) * 93 : 200;
        for (int i = 0; i < 130; i++) { int e = fs.feed(T + i * 60000L, prof[i], i == 11 ? 250 : 0, false, false); if (e > 0 && up < 0) up = i; if (e < 0 && down < 0) down = i; }
        ok(up >= 14 && up <= 16 && down >= 104 && down <= 110, "flight: take-off at " + up + ", landing at " + down);
        AutoFlight.State cable = new AutoFlight.State();
        int cup = 0; for (int i = 0; i < 40; i++) cup += Math.max(0, cable.feed(i * 60000L, i < 10 ? 700 : Math.min(2900, 700 + (i - 10) * 220), 25, false, false));
        ok(cup == 0, "flight: a cable car up the Zugspitze isn't one");
        AutoFlight.State hold = new AutoFlight.State();
        int hu = 0, hd = 0; for (int i = 0; i < 80; i++) { int e = hold.feed(i * 60000L, i < 5 ? 100 : i < 20 ? 100 + (i - 5) * 130 : 2050, 0, true, false); if (e > 0) hu++; if (e < 0) hd++; }
        ok(hu == 1 && hd == 0, "flight: cruising isn't landing");
        // jet lag: Mannheim to Tokyo (+8 h) and to New York (-6 h)
        ok(JetLag.preDays(8) == 3 && JetLag.preDays(3) == 2 && JetLag.preDays(2.5f) == 0, "jet lag: days of shifting");
        ok(JetLag.shiftMin(8, 2) == -60 && JetLag.shiftMin(8, 0) == -180 && JetLag.shiftMin(8, 3) == 0 && JetLag.shiftMin(-6, 0) == 180, "jet lag: shifts");
        ok(java.util.Arrays.equals(JetLag.light(8, 420, 3, 0), new int[]{540, 840, 420, 540}), "jet lag: Tokyo day 1 " + java.util.Arrays.toString(JetLag.light(8, 420, 3, 0)));
        ok(java.util.Arrays.equals(JetLag.light(-6, 420, 3, 0), new int[]{1200, 1380, -1, -1}), "jet lag: New York day 1 " + java.util.Arrays.toString(JetLag.light(-6, 420, 3, 0)));
        ok(JetLag.light(8, 420, 3, 5) == null && JetLag.way(10) == -14, "jet lag: caught up; 10 h east goes west round");
        // out of the window: Mannheim to Oslo
        java.util.ArrayList<double[]> R = Below.route(49.49, 8.47, 59.91, 10.75);
        double gapMax = 0; for (int i = 1; i < R.size(); i++) gapMax = Math.max(gapMax, Below.km(R.get(i - 1)[0], R.get(i - 1)[1], R.get(i)[0], R.get(i)[1]));
        double[] last = R.get(R.size() - 1);
        ok(R.size() >= 19 && R.size() <= 22 && gapMax <= 60.5 && Math.abs(last[0] - 59.91) < 1e-6 && Math.abs(last[1] - 10.75) < 1e-6, "below: route " + R.size() + " points, " + gapMax + " km apart");
        java.util.ArrayList<Below.Sight> S = new java.util.ArrayList<Below.Sight>();
        Below.Sight ci = new Below.Sight(); ci.kind = "city"; ci.name = "Hamburg"; ci.lat = 53.55; ci.lon = 10.0; ci.rank = 80; S.add(ci);
        Below.Sight lk = new Below.Sight(); lk.kind = "lake"; lk.name = "Schweriner See"; lk.lat = 53.7; lk.lon = 11.0; lk.rank = 35; S.add(lk);
        String[] v = Below.view(S, 53.6, 10.05, 0);                  // flying north over Hamburg: the lake is to the right
        ok(v[0] != null && v[0].startsWith("Hamburg") && v[1] == null && v[2] != null && v[2].startsWith("Schweriner See"), "below: " + java.util.Arrays.toString(v));
        // buzz guidance
        ok(Buzz.side(0, 300) == -1 && Buzz.side(0, 60) == 1 && Buzz.side(0, 180) == 2 && Buzz.side(350, 10) == 0, "buzz: sides");
        double[] g1 = Buzz.coords("geo:49.4875,8.466?q=49.4875,8.466(Wasserturm)"), g2 = Buzz.coords("https://www.google.com/maps/place/Wasserturm/@49.4840,8.4757,17z/data=!3d49.4842!4d8.4759"),
                g3 = Buzz.coords("Wasserturm\n49.4875, 8.4660"), g4 = Buzz.coords("https://maps.app.goo.gl/abc", true);
        ok(g1 != null && g1[0] == 49.4875 && g2 != null && g2[1] == 8.4757 && g3 != null && g3[1] == 8.466 && g4 == null, "buzz: coordinates");
        // turn back by
        ok(TurnBack.backMin(120, 600, 100) == 77 && TurnBack.backMin(60, 0, 0) == 66, "turn back: " + TurnBack.backMin(120, 600, 100));
        java.util.ArrayList<double[]> hk = new java.util.ArrayList<double[]>();
        double[] hs = {100, 101, 104, 110, 108, 120, 118, 115, 90};
        for (double h : hs) hk.add(new double[]{0, 0, 0, h});
        float[] cl = TurnBack.climb(hk);
        ok(Math.abs(cl[0] - 20) < 0.01 && Math.abs(cl[1] - 30) < 0.01, "turn back: climb " + cl[0] + " up, " + cl[1] + " down");
        // summits: a path over the Königstuhl (568 m) and past the Kohlhof
        java.util.ArrayList<double[]> sp = new java.util.ArrayList<double[]>();
        for (int i = 0; i <= 40; i++) sp.add(new double[]{i * 60000L, 49.3900 + i * 0.0002, 8.7250 + i * 0.0001, 300 + i * 6});
        java.util.LinkedHashMap<Integer, Float> sh = Summits.closest(sp, new double[][]{{49.3940, 8.7270}, {49.3960, 8.7310}, {49.4100, 8.7400}});
        ok(sh.size() == 2 && sh.get(0) < 1 && sh.get(1) > 50 && sh.get(1) < 400 && !sh.containsKey(2), "summits: " + sh);
        ok(Summits.ord(1).equals("1st") && Summits.ord(12).equals("12th") && Summits.ord(23).equals("23rd"), "summits: ordinals");
        // sun and moon lines: Mannheim, midsummer and midwinter sunrise azimuths, and a line-up found where the Sun rises
        java.util.Calendar mk = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Berlin"));
        mk.clear(); mk.set(2026, java.util.Calendar.JUNE, 21);
        double[] jun = Align.riseSet(Astro.SUN, mk.getTimeInMillis(), 49.49, 8.47);
        mk.clear(); mk.set(2026, java.util.Calendar.DECEMBER, 21);
        double[] dec = Align.riseSet(Astro.SUN, mk.getTimeInMillis(), 49.49, 8.47);
        ok(Math.abs(jun[1] - 50) < 2 && Math.abs(dec[1] - 128) < 2 && jun[0] > 0 && dec[2] > dec[0], "align: sunrise azimuths " + jun[1] + ", " + dec[1]);
        mk.clear(); mk.set(2026, java.util.Calendar.MARCH, 1);
        double[] mar = Align.riseSet(Astro.SUN, mk.getTimeInMillis(), 49.49, 8.47);
        mk.clear(); mk.set(2026, java.util.Calendar.FEBRUARY, 20);
        java.util.ArrayList<double[]> au = Align.lineUps(Astro.SUN, 49.49, 8.47, mar[1], -0.833, mk.getTimeInMillis(), 20);
        boolean hitMar = false; for (double[] u : au) if (u[1] == 1 && Math.abs(u[0] - mar[0]) < 3 * 86400000L) hitMar = true;
        ok(hitMar, "align: the Sun rises behind 1 March's sunrise point around then (" + au.size() + ")");
        ok(Math.abs(Align.off(359, 1) + 2) < 1e-9 && Math.abs(Align.off(10, 350) - 20) < 1e-9, "align: offsets");
        // Quadrate
        java.util.HashMap<String, double[]> qm = Quadrate.parse("Q7\t12\t49.4870\t8.4600\nQ7\t\t49.4872\t8.4605\nN2\t1-10\t49.4880\t8.4650\nP7\t18\t49.4860\t8.4700\n");
        Object[] qa = Quadrate.find(qm, "Meet at Q7 12 at 7?"), qb = Quadrate.find(qm, "im Büro N2, 4"), qc = Quadrate.find(qm, "A5 10 km stau"), qe = Quadrate.find(qm, "Q7 99");
        ok(qa != null && "Q7 12".equals(qa[0]) && qb != null && "N2 4".equals(qb[0]) && qc == null && qe == null, "quadrate: " + (qa == null ? null : qa[0]) + ", " + (qb == null ? null : qb[0]));
        ok(Quadrate.find(qm, "Q712") == null && Quadrate.find(qm, "Q7 12b") != null && Quadrate.BLOCK.matcher("q7").find(), "quadrate: forms");
        // v318: kitchen
        // (Recipe.fromHtml reads JSON with Android's org.json, a stub off the phone: not run here)
        ok(Recipe.LD.matcher("<script type=\"application/ld+json\">{}</script>").find(), "recipe: the JSON-LD block is found");
        ok(Recipe.isoMin("PT1H30M") == 90 && Recipe.isoMin("P0DT0H45M") == 45 && Recipe.isoMin("PT90M") == 90 && Recipe.isoMin("soon") == 0, "recipe: ISO durations");
        java.util.ArrayList<Object[]> rtm = Recipe.timers("Simmer for 20-25 minutes, then rest 5 min. Preheat to 200 C.");
        ok(rtm.size() == 2 && (Double) rtm.get(0)[0] == 25 && (Double) rtm.get(1)[0] == 5, "recipe: timers in a step, a range's upper end");
        ok((Double) Recipe.timers("1 Stunde gehen lassen").get(0)[0] == 60 && (Double) Recipe.timers("Bake for an hour").get(0)[0] == 60
                && (Double) Recipe.timers("Bei 180 Grad 30 Min. backen").get(0)[0] == 30 && Recipe.timers("wait a minute, stir").isEmpty(), "recipe: German, an hour, not a minute");
        ok(Recipe.scale("1 1/2 cups flour", 2).equals("3 cups flour") && Recipe.scale("250 g Mehl", 0.5).equals("125 g Mehl") && Recipe.scale("½ TL Salz", 2).equals("1 TL Salz")
                && Recipe.scale("2-3 cloves garlic", 2).equals("4–6 cloves garlic") && Recipe.scale("Salt to taste", 2).equals("Salt to taste") && Recipe.scale("1 egg", 1.5).equals("1½ egg"),
                "recipe: scaling (" + Recipe.scale("1 egg", 1.5) + ")");
        ok(Recipe.item("2 large cloves garlic, minced").equals("garlic") && Recipe.item("250 g Mehl (Type 550)").equals("Mehl") && Recipe.item("1 EL Olivenöl").equals("Olivenöl")
                && Recipe.item("3 eggs").equals("eggs") && Recipe.item("1 can (400 g) chopped tomatoes").equals("chopped tomatoes"), "recipe: shopping names (" + Recipe.item("1 can (400 g) chopped tomatoes") + ")");
        Recipe r3 = new Recipe(); r3.name = "Soup"; r3.totalMin = 60; r3.steps.add("Chop the onions."); r3.steps.add("Simmer 30 minutes."); r3.steps.add("Season.");
        int[] sm = Recipe.stepMinutes(r3);
        ok(sm[0] == 15 && sm[1] == 30 && sm[2] == 15, "recipe: untimed steps share the rest of the total");
        java.util.ArrayList<Recipe> dl = new java.util.ArrayList<Recipe>(); dl.add(r3);
        java.util.ArrayList<Object[]> pl = Dinner.plan(dl, 10_000_000L);
        ok(pl.size() == 3 && (Long) pl.get(0)[0] == 10_000_000L - 60 * 60000L && (Long) pl.get(2)[0] == 10_000_000L - 15 * 60000L, "dinner: worked back from serving");
        ok(Math.abs(Ferment.hours(6, 24, 16) - 12) < 1e-9 && Ferment.hours(8, 0, 30) == 8 && Ferment.timeline(0, 0, 24).size() == 2, "ferment: twice as long 8 degrees cooler");
        java.util.Calendar decK = java.util.Calendar.getInstance(); decK.set(2026, 11, 7);
        ok(InSeason.line(decK).contains("kale") && InSeason.isNew("asparagus", 3) && !InSeason.isNew("kale", 11), "in season: December, new in April");
        // v318: tags
        try {
            byte[] jpg = {(byte) 0xFF, (byte) 0xD8, 1, 2, 3};
            java.util.HashMap<String, String> ta = new java.util.HashMap<String, String>(); ta.put("artist", "Ärzte");
            java.io.ByteArrayOutputStream o1 = new java.io.ByteArrayOutputStream();
            ok(Tags.rewrite(new java.io.ByteArrayInputStream("AUDIOAUDIOAUDIO".getBytes("UTF-8")), o1, "x.mp3", ta, jpg), "tags: mp3 without a tag");
            java.util.Map<String, String> rd = Tags.read(o1.toByteArray(), "x.mp3");
            ok("Ärzte".equals(rd.get("artist")) && "1".equals(rd.get("cover")) && new String(o1.toByteArray(), "UTF-8").endsWith("AUDIOAUDIOAUDIO"), "tags: id3 written, audio kept " + rd);
            java.util.HashMap<String, String> tb = new java.util.HashMap<String, String>(); tb.put("artist", "Y");
            java.io.ByteArrayOutputStream fr = new java.io.ByteArrayOutputStream();
            for (String[] fx : new String[][]{{"TIT2", "Old"}, {"TPE1", "X"}}) {
                byte[] body = new byte[1 + fx[1].length()]; body[0] = 3; System.arraycopy(fx[1].getBytes("UTF-8"), 0, body, 1, fx[1].length());
                fr.write(fx[0].getBytes("ISO-8859-1")); byte[] sz = new byte[4]; Tags.putSyncsafe(sz, 0, body.length); fr.write(sz); fr.write(0); fr.write(0); fr.write(body);
            }
            byte[] v4 = new byte[10 + fr.size() + 20];
            v4[0] = 'I'; v4[1] = 'D'; v4[2] = '3'; v4[3] = 4; Tags.putSyncsafe(v4, 6, fr.size() + 20);
            System.arraycopy(fr.toByteArray(), 0, v4, 10, fr.size());
            java.io.ByteArrayOutputStream in4 = new java.io.ByteArrayOutputStream(); in4.write(v4); in4.write("MPEG".getBytes("UTF-8"));
            java.io.ByteArrayOutputStream o2 = new java.io.ByteArrayOutputStream();
            Tags.rewrite(new java.io.ByteArrayInputStream(in4.toByteArray()), o2, "y.mp3", tb, null);
            java.util.Map<String, String> r2 = Tags.read(o2.toByteArray(), "y.mp3");
            ok("Y".equals(r2.get("artist")) && "Old".equals(r2.get("title")) && o2.toByteArray()[3] == 4 && new String(o2.toByteArray(), "UTF-8").endsWith("MPEG"), "tags: id3v2.4 kept, one frame changed " + r2);
            java.io.ByteArrayOutputStream vc = new java.io.ByteArrayOutputStream();
            Tags.le32(vc, 1); vc.write('v'); Tags.le32(vc, 3);
            for (String s0 : new String[]{"ARTIST=Old", "TITLE=T", "ALBUMARTIST=AA"}) { Tags.le32(vc, s0.length()); vc.write(s0.getBytes("UTF-8")); }
            java.io.ByteArrayOutputStream fl = new java.io.ByteArrayOutputStream();
            fl.write("fLaC".getBytes("ISO-8859-1")); fl.write(Tags.block(0, new byte[34]));
            byte[] vb = Tags.block(4, vc.toByteArray()); vb[0] |= (byte) 0x80; fl.write(vb); fl.write("FRAMES".getBytes("UTF-8"));
            java.io.ByteArrayOutputStream o3 = new java.io.ByteArrayOutputStream();
            java.util.HashMap<String, String> tc = new java.util.HashMap<String, String>(); tc.put("artist", "New");
            Tags.rewrite(new java.io.ByteArrayInputStream(fl.toByteArray()), o3, "z.flac", tc, jpg);
            byte[] f3 = o3.toByteArray();
            java.util.Map<String, String> r3m = Tags.read(f3, "z.flac");
            ok("New".equals(r3m.get("artist")) && "T".equals(r3m.get("title")) && "AA".equals(r3m.get("albumartist")) && "1".equals(r3m.get("cover"))
                    && (f3[4] & 0x7f) == 0 && new String(f3, "ISO-8859-1").endsWith("FRAMES"), "tags: flac comment and picture " + r3m);
            ok(!Tags.rewrite(new java.io.ByteArrayInputStream(new byte[20]), new java.io.ByteArrayOutputStream(), "a.m4a", ta, null), "tags: m4a left alone");
        } catch (Exception e) { ok(false, "tags: " + e); }
        // v318: music library
        ok(MusicLib.key("The Beatles").equals(MusicLib.key("Beatles")) && MusicLib.key("AC/DC").equals(MusicLib.key("Ac/Dc")) && MusicLib.key("Simon & Garfunkel").equals(MusicLib.key("Simon and Garfunkel"))
                && MusicLib.key("Beyoncé").equals(MusicLib.key("Beyonce")), "music: one artist's spellings");
        String[] ft = MusicLib.feat("Calvin Harris feat. Rihanna"), ft2 = MusicLib.feat("Daft Punk (ft. Pharrell)");
        ok(ft != null && ft[0].equals("Calvin Harris") && ft[1].equals("Rihanna") && ft2 != null && ft2[0].equals("Daft Punk") && ft2[1].equals("Pharrell")
                && MusicLib.feat("Nick Cave with the Bad Seeds") == null && MusicLib.feat("Taylor Swift") == null && MusicLib.feat("Within Temptation") == null, "music: feat. in the artist");
        java.util.ArrayList<MusicLib.Track> lib = new java.util.ArrayList<MusicLib.Track>();
        String[][] tr = {{"The Beatles", "Help", "Help!", "1", "1", "200000", "5"}, {"Beatles", "Yesterday", "Help!", "1", "2", "150000", "5"}, {"The Beatles", "Ticket", "Help!", "1", "4", "180000", "5"},
                {"The Beatles", "Act", "Help!", "1", "5", "170000", "5"}, {"The Beatles", "Help", "Help!", "1", "1", "201000", "4"}, {"Queen", "Help", "Help!", "1", "2001", "260000", "5"},
                {"Queen", "Song", "Other", "2", "2003", "100000", "5"}, {"Queen", "Song 2", "Other", "2", "2001", "100000", "5"}, {"Queen", "Song 3", "Other", "2", "2004", "100000", "5"}};
        long tid = 1;
        for (String[] x : tr) { MusicLib.Track t = new MusicLib.Track(); t.id = tid++; t.artist = x[0]; t.title = x[1]; t.album = x[2]; t.albumId = Long.parseLong(x[3]); t.track = Integer.parseInt(x[4]); t.dur = Long.parseLong(x[5]); t.size = Long.parseLong(x[6]); lib.add(t); }
        java.util.LinkedHashMap<String, java.util.LinkedHashMap<String, Integer>> va = MusicLib.variants(lib);
        ok(va.size() == 1 && "The Beatles".equals(MusicLib.commonest(va.values().iterator().next())), "music: spelling groups");
        java.util.ArrayList<java.util.ArrayList<MusicLib.Track>> du = MusicLib.duplicates(lib);
        ok(du.size() == 1 && du.get(0).size() == 2 && du.get(0).get(0).size == 5, "music: duplicates, the bigger file kept");
        java.util.LinkedHashMap<String, java.util.ArrayList<String>> gp = MusicLib.gaps(lib);
        ok(gp.size() == 2 && gp.get("Help! · The Beatles").contains("3") && gp.get("Other · Queen").contains("2-2"), "music: gaps " + gp);
        // v318: rewind
        ok(Plays.counts(200000, 100000, "A") && !Plays.counts(200000, 90000, "A") && Plays.counts(600000, 240000, "A") && !Plays.counts(20000, 20000, "A") && !Plays.counts(200000, 200000, " "),
                "rewind: what counts as a play");
        long day = 86400000L, now0 = 400 * day;
        java.util.ArrayList<String[]> PL = new java.util.ArrayList<String[]>();
        PL.add(new String[]{String.valueOf(now0 - 50 * day), "p", "Old Band", "x", "Old LP", "200000", "200000"});
        for (int i = 0; i < 3; i++) PL.add(new String[]{String.valueOf(now0 - (5 + i) * day), "p", "New Band", "t" + i, "New LP", "200000", "180000"});
        PL.add(new String[]{String.valueOf(now0 - 2 * day), "p", "Old Band", "x", "Old LP", "200000", "200000"});
        Plays.Stats st = Plays.stats(PL, now0 - 30 * day, now0);
        ok(st.plays == 4 && "New Band".equals(st.artists.get(0)[0]) && st.newArtists.contains("New Band") && !st.newArtists.contains("Old Band"), "rewind: stats and new names");
        java.util.ArrayList<MusicLib.Track> lib2 = new java.util.ArrayList<MusicLib.Track>();
        for (int al = 1; al <= 2; al++) for (int i = 1; i <= 4; i++) { MusicLib.Track t = new MusicLib.Track(); t.id = al * 10 + i; t.albumId = al; t.track = i; t.artist = al == 1 ? "New Band" : "Lost Band"; t.album = al == 1 ? "New LP" : "Lost LP"; t.title = "t" + i; lib2.add(t); }
        java.util.ArrayList<Object[]> rd2 = Plays.rediscover(PL, lib2, now0);
        ok(rd2.size() == 1 && "Lost LP".equals(rd2.get(0)[0]) && (Long) rd2.get(0)[2] == 21L, "rewind: albums not heard since the log began");
        // v318: games
        String coll = "<items><item objecttype=\"thing\" objectid=\"13\" subtype=\"boardgame\"><name sortindex=\"1\">Catan</name><yearpublished>1995</yearpublished>"
                + "<stats minplayers=\"3\" maxplayers=\"4\" minplaytime=\"60\" maxplaytime=\"120\" playingtime=\"120\"><rating value=\"7\"></rating></stats><numplays>4</numplays></item>"
                + "<item objecttype=\"thing\" objectid=\"822\" subtype=\"boardgame\"><name sortindex=\"1\">Carcassonne</name><stats minplayers=\"2\" maxplayers=\"5\" minplaytime=\"30\" maxplaytime=\"45\" playingtime=\"45\"><rating value=\"N/A\"></rating></stats><numplays>0</numplays></item></items>";
        java.util.ArrayList<Bgg.Game> bg = Bgg.collection(coll);
        java.util.HashMap<String, Bgg.Game> bby = new java.util.HashMap<String, Bgg.Game>(); for (Bgg.Game g : bg) bby.put(g.id, g);
        Bgg.things("<items><item type=\"boardgame\" id=\"13\"><poll-summary name=\"suggested_numplayers\"><result name=\"bestwith\" value=\"Best with 4 players\"/><result name=\"recommmendedwith\" value=\"Recommended with 3&ndash;4 players\"/></poll-summary>"
                + "<statistics><ratings><averageweight value=\"2.3\"/></ratings></statistics></item><item type=\"boardgame\" id=\"822\"><poll-summary name=\"suggested_numplayers\"><result name=\"bestwith\" value=\"Best with 2 players\"/>"
                + "<result name=\"recommmendedwith\" value=\"Recommended with 2–5 players\"/></poll-summary></item></items>", bby);
        ok(bg.size() == 2 && bg.get(0).minP == 3 && bg.get(0).maxT == 120 && bg.get(0).best.equals("4") && bg.get(0).rec.equals("3-4") && Math.abs(bg.get(0).weight - 2.3) < 1e-9
                && bg.get(1).rating == 0 && bg.get(1).rec.equals("2-5"), "bgg: collection and polls");
        ok(Bgg.counts("Best with 5+ players").equals("5-99") && Bgg.counts("Recommended with 2, 4 players").equals("2,4") && Bgg.in("2,4", 4) && !Bgg.in("2,4", 3), "bgg: player counts");
        java.util.ArrayList<Bgg.Game> f4 = Bgg.fit(bg, 4, 120), f2 = Bgg.fit(bg, 2, 60);
        ok(f4.size() == 2 && f4.get(0).name.equals("Catan") && f2.size() == 1 && f2.get(0).name.equals("Carcassonne") && Bgg.fit(bg, 4, 20).isEmpty(), "bgg: what fits");
        java.util.Calendar ev = java.util.Calendar.getInstance(); ev.set(2026, 11, 7, 20, 0, 0); ev.set(java.util.Calendar.MILLISECOND, 0);
        long n20 = ev.getTimeInMillis();
        java.util.ArrayList<long[]> busy = new java.util.ArrayList<long[]>(); busy.add(new long[]{n20 + 3600000L, n20 + 5400000L});
        ok(Steam.freeMinutes(n20, n20 + 3 * 3600000L, busy) == 150 && Steam.freeMinutes(n20 - 5 * 3600000L, n20 + 3 * 3600000L, new java.util.ArrayList<long[]>()) == 300, "steam: free tonight");
        java.util.ArrayList<Steam.Game> sg = new java.util.ArrayList<Steam.Game>();
        String[][] sgs = {{"Epic", "500", "100", "600"}, {"Short", "0", "0", "300"}, {"Done", "900", "100", "600"}};
        for (String[] x : sgs) { Steam.Game g = new Steam.Game(); g.name = x[0]; g.playMin = Integer.parseInt(x[1]); g.last = Long.parseLong(x[2]); g.ttbMin = Integer.parseInt(x[3]); sg.add(g); }
        java.util.ArrayList<Steam.Game> rk = Steam.ranked(sg, 150, 200 * 86400L);
        ok(rk.get(0).name.equals("Epic") && rk.get(2).name.equals("Done") && Steam.why(rk.get(0), 150, 200 * 86400L).startsWith("FINISH IT TONIGHT"), "steam: finish it tonight first");
        // v319: groceries
        ok(Pantry.shelf("Hackfleisch gemischt") == 1 && Pantry.shelf("fresh basil") == 5 && Pantry.shelf("Vollmilch") == 7 && Pantry.shelf("Basmati rice") == 365 && Pantry.shelf("Kerzen") == 14, "pantry: shelf lives");
        ok(Pantry.tripPos(0, 5) == 0 && Pantry.tripPos(4, 5) == 1 && Pantry.tripPos(0, 1) == 0.5, "aisle: place in the trip");
        java.util.HashMap<String, double[]> ord = Pantry.parseOrder("bananas\t0.100\t3\nmilk\t0.900\t3\nbread\t0.500\t2\n");
        java.util.ArrayList<String[]> sl = new java.util.ArrayList<String[]>();
        for (String it : new String[]{"milk", "candles", "bread", "bananas"}) sl.add(new String[]{it, "", "0"});
        java.util.ArrayList<String[]> so = Pantry.sorted(sl, ord);
        ok(so.get(0)[0].equals("bananas") && so.get(1)[0].equals("bread") && so.get(2)[0].equals("milk") && so.get(3)[0].equals("candles"), "aisle: the list in the shop's order");
        java.util.ArrayList<String> pn = new java.util.ArrayList<String>(); pn.add(Pantry.norm("Lentils")); pn.add(Pantry.norm("Zwiebeln"));
        ok(Pantry.have("1 1/2 cups red lentils", pn) && Pantry.have("2 Zwiebeln, gewürfelt", pn) && !Pantry.have("200 g spinach", pn) && Pantry.staple("Salt and pepper") && !Pantry.staple("2 red peppers"), "cook: what you have");
        Recipe ra = new Recipe(); ra.name = "Dal"; ra.ingredients.add("1 cup lentils"); ra.ingredients.add("1 onion"); ra.ingredients.add("salt");
        Recipe rb = new Recipe(); rb.name = "Saag"; rb.ingredients.add("500 g spinach"); rb.ingredients.add("1 onion"); rb.ingredients.add("200 g paneer");
        java.util.ArrayList<Recipe> rr = new java.util.ArrayList<Recipe>(); rr.add(rb); rr.add(ra);
        long nowP = 100 * 86400000L;
        java.util.ArrayList<String[]> pan = new java.util.ArrayList<String[]>();
        pan.add(new String[]{"lentils", "0", String.valueOf(nowP + 300 * 86400000L), ""}); pan.add(new String[]{"onions", "0", String.valueOf(nowP + 20 * 86400000L), ""});
        pan.add(new String[]{"spinach", "0", String.valueOf(nowP), ""});
        java.util.ArrayList<Object[]> ck = Pantry.cook(rr, pan, nowP);
        ok(((Recipe) ck.get(0)[0]).name.equals("Dal") && ((java.util.ArrayList<?>) ck.get(0)[1]).isEmpty() && ((java.util.ArrayList<?>) ck.get(1)[1]).size() == 1 && (Integer) ck.get(1)[2] == 1, "cook: fewest missing first, due-soon counted");
        java.util.ArrayList<String> items = new java.util.ArrayList<String>(); for (String it : new String[]{"milk", "2 eggs", "bread", "coriander"}) items.add(it);
        ok(SharedList.got("Got milk and eggs!", items).toString().equals("[milk, 2 eggs]"), "shared list: got " + SharedList.got("Got milk and eggs!", items));
        ok(SharedList.got("Got everything, but no bread", items).toString().equals("[milk, 2 eggs, coriander]") && SharedList.got("on my way", items).isEmpty()
                && SharedList.got("Couldn't get coriander. Got everything else", items).toString().equals("[milk, 2 eggs, bread]"), "shared list: all but, nothing, negation " + SharedList.got("Got everything, but no bread", items));
        // v319: guests
        Recipe rg = new Recipe(); rg.name = "Pad thai"; rg.ingredients.add("200 g rice noodles"); rg.ingredients.add("2 tbsp fish sauce"); rg.ingredients.add("50 g peanuts"); rg.ingredients.add("2 eggs");
        ok(Guests.clash(rg, 1, "", "").contains("fish") && Guests.clash(rg, 2, "", "").contains("dairy, eggs or honey") && Guests.clash(rg, 3, "", "").isEmpty(), "guests: diets " + Guests.clash(rg, 1, "", ""));
        ok(Guests.clash(rg, 0, "peanuts", "").contains("allergy: peanuts") && Guests.clash(rg, 0, "", "coriander").isEmpty() && Guests.clash(rg, 0, "egg", "").contains("allergy: eggs"),
                "guests: allergies " + Guests.clash(rg, 0, "peanuts", ""));
        Recipe rp = new Recipe(); rp.name = "Pasta"; rp.ingredients.add("400 g Spaghetti"); rp.ingredients.add("Parmesan");
        ok(Guests.clash(rp, 0, "gluten", "").contains("allergy: Spaghetti") && Guests.clash(rp, 0, "lactose", "").contains("allergy: Parmesan"), "guests: allergens behind names " + Guests.clash(rp, 0, "gluten", ""));
        // v319: isochrones
        java.util.ArrayList<Iso.Stop> ist = new java.util.ArrayList<Iso.Stop>();
        Iso.Stop sx1 = new Iso.Stop(); sx1.name = "Far"; sx1.lat = 49.53; sx1.lon = 8.47; sx1.min = 10; ist.add(sx1);
        Iso.Field fld = Iso.field(49.49, 8.47, ist, 45, 80);
        int[] oc = Iso.cell(fld, 49.49, 8.47), fc = Iso.cell(fld, 49.53, 8.47);
        ok(oc != null && fld.at(oc[0], oc[1]) < 1.5 && fc != null && Math.abs(fld.at(fc[0], fc[1]) - 10) < 3 && fld.via[fc[1] * fld.n + fc[0]] == 0, "iso: walk near, ride far (" + (fc == null ? "-" : fld.at(fc[0], fc[1])) + ")");
        java.util.ArrayList<float[]> ring = Iso.contour(fld, 15);
        double rmin = 1e9, rmax = 0; float ocx = oc[0] + 0.5f, ocy = oc[1] + 0.5f;
        for (float[] sgm : ring) { double d = Math.hypot(sgm[0] - ocx, sgm[1] - ocy); if (d < 25) { rmin = Math.min(rmin, d); rmax = Math.max(rmax, d); } }
        double cellM = (fld.lat0 - fld.lat1) * 110540.0 / fld.n;
        ok(!ring.isEmpty() && Math.abs(rmin * cellM - 15 * Iso.WALK) < 2 * cellM && Math.abs(rmax * cellM - 15 * Iso.WALK) < 2 * cellM, "iso: the 15 minute walk is a circle of 960 m (" + Math.round(rmin * cellM) + "-" + Math.round(rmax * cellM) + ")");
        Iso.Field sq = new Iso.Field(); sq.n = 2; sq.t = new float[]{10, 20, 20, 10};
        ok(Iso.contour(sq, 15).size() == 2, "iso: a saddle gives two segments");
        // v319: rooms
        java.util.ArrayList<Rooms.Sample> rs = new java.util.ArrayList<Rooms.Sample>();
        java.util.Random rng = new java.util.Random(3);
        String[] rooms = {"kitchen", "desk", "bedroom"}; int[][] base = {{-40, -70, -80}, {-75, -45, -70}, {-80, -72, -42}};
        for (int r = 0; r < 3; r++) for (int i = 0; i < 4; i++) { Rooms.Sample smp = new Rooms.Sample(); smp.room = rooms[r]; for (int ai = 0; ai < 3; ai++) smp.ap.put("ap" + ai, base[r][ai] + rng.nextInt(7) - 3); rs.add(smp); }
        java.util.HashMap<String, Integer> probe = new java.util.HashMap<String, Integer>(); probe.put("ap0", -74); probe.put("ap1", -47); probe.put("ap2", -69);
        Object[] cls = Rooms.classify(rs, probe, -1);
        Object[] cc = Rooms.crossCheck(rs);
        ok("desk".equals(cls[0]) && (Integer) cls[1] == 3 && (Integer) cc[0] == 12 && (Integer) cc[1] == 12, "rooms: kNN and leave-one-out");
        java.util.HashMap<String, Integer> ra1 = new java.util.HashMap<String, Integer>(), ra2 = new java.util.HashMap<String, Integer>(); ra1.put("a", -50); ra2.put("b", -50);
        ok(Math.abs(Rooms.distance(ra1, ra2) - 50) < 1e-9, "rooms: an unheard AP counts as -100");
        // v319: kriging
        double[][] Aeq = {{2, 1, 5}, {1, 3, 10}};
        double[] sol = Signal.solve(Aeq, 2);
        ok(Math.abs(sol[0] - 1) < 1e-9 && Math.abs(sol[1] - 3) < 1e-9, "kriging: the linear solve");
        java.util.ArrayList<double[]> kp = new java.util.ArrayList<double[]>();
        java.util.Random kr = new java.util.Random(5);
        for (int i = 0; i < 150; i++) { double xx = kr.nextDouble() * 2000 - 1000, yy = kr.nextDouble() * 2000 - 1000; kp.add(new double[]{xx, yy, -80 - xx / 40.0 + kr.nextGaussian()}); }
        double[][] kpa = kp.toArray(new double[0][]);
        double[] vg = Signal.variogram(kpa);
        double[] at0 = Signal.krige(kpa, 0, 0, vg, 12), atS = Signal.krige(kpa, kpa[0][0], kpa[0][1], vg, 12), far = Signal.krige(kpa, 5000, 5000, vg, 12);
        ok(Math.abs(at0[0] + 80) < 2 && Math.abs(atS[0] - kpa[0][2]) < 2 && far[1] > at0[1], "kriging: a slope recovered, more doubt far away (" + String.format(java.util.Locale.ROOT, "%.1f, var %.1f vs %.1f", at0[0], at0[1], far[1]) + ")");
        ok(Signal.compass(0, 100).equals("N") && Signal.compass(100, -100).equals("SE"), "signal: compass");
        // v319: max square
        java.util.HashSet<Long> cells = new java.util.HashSet<Long>();
        for (long yy = 0; yy < 5; yy++) for (long xx = 0; xx < 5; xx++) if (!(xx == 4 && yy == 4)) cells.add(Squares.key(xx + 100, yy + 37000));
        for (long xx = 0; xx < 10; xx++) cells.add(Squares.key(xx + 100, 37010));
        long[] mx = Squares.max(cells);
        ok(mx[0] == 4 && mx[1] == 100 && mx[2] == 37000, "squares: the largest full square " + java.util.Arrays.toString(mx));
        java.util.ArrayList<long[]> nx = Squares.next(cells, mx);
        ok(nx.get(0)[0] == 1 && nx.get(0)[1] == 100 && nx.get(0)[2] == 37000, "squares: one cell to 5 x 5 " + java.util.Arrays.toString(nx.get(0)));
        ok(Squares.cluster(cells).size() == 9, "squares: cluster " + Squares.cluster(cells).size());
        // v319: errands
        java.util.Random er = new java.util.Random(11);
        boolean exactOk = true;
        for (int trial = 0; trial < 20; trial++) {
            int kinds = 4, per = 2, n = 1 + kinds * per;
            int[] kindOf = new int[n]; kindOf[0] = -1;
            double[][] pos = new double[n][2];
            for (int vv = 1; vv < n; vv++) { kindOf[vv] = (vv - 1) / per; pos[vv][0] = er.nextDouble() * 1000; pos[vv][1] = er.nextDouble() * 1000; }
            double[][] tt = new double[n][n];
            for (int ia = 0; ia < n; ia++) for (int ib = 0; ib < n; ib++) tt[ia][ib] = Math.hypot(pos[ia][0] - pos[ib][0], pos[ia][1] - pos[ib][1]) / 80;
            final int closedNode = 1 + er.nextInt(n - 1);
            Errands.Open op = new Errands.Open() { public boolean ok(int node, double minute) { return node != closedNode || minute > 30; } };
            double[] ex = Errands.solveExact(kindOf, kinds, tt, op, true);
            double brute = Double.MAX_VALUE;
            int[] perm = {0, 1, 2, 3};
            java.util.ArrayList<int[]> perms = new java.util.ArrayList<int[]>();
            permute(perm, 0, perms);
            for (int[] pm : perms) for (int br = 0; br < 16; br++) {
                int[] order = new int[kinds];
                for (int i2 = 0; i2 < kinds; i2++) order[i2] = 1 + pm[i2] * per + ((br >> i2) & 1);
                double[] cst = Errands.cost(order, tt, op, true);
                if (cst[1] == 0) brute = Math.min(brute, cst[0]);
            }
            if (ex == null ? brute != Double.MAX_VALUE : Math.abs(ex[kinds] - brute) > 1e-6) exactOk = false;
            double[] an = Errands.solveAnneal(kindOf, kinds, tt, op, true, new java.util.Random(trial));
            if (an != null && an[kinds] < brute - 1e-6) exactOk = false;
        }
        ok(exactOk, "errands: the DP matches brute force over orders and branches; annealing never beats it");
        // v320: palettes
        float[] hv = new float[3]; Palette.hsv(0xFF00FF00, hv);
        ok(Math.abs(hv[0] - 120) < 0.01f && hv[1] == 1 && hv[2] == 1, "hsv: green");
        ok(Palette.nearest(0xFF1DB954) == 0xFF9ECE6A, "tile palette: Spotify green to green");
        ok(Palette.nearest(0xFFE53935) == 0xFFF7768E, "tile palette: red to red");
        ok(Palette.nearest(0xFF1A73E8) == 0xFF7AA2F7, "tile palette: Google blue to blue");
        ok(Palette.nearest(0xFF0B1E4A) == Palette.DEEP, "tile palette: a near-black navy to the deep blue");
        ok(Palette.nearest(0xFFF0F0F0) == Palette.PALE && Palette.nearest(0xFF303030) == Palette.SLATE, "tile palette: greys to pale and slate");
        ok(Palette.alpha(0xFF123456, 0x80) == 0x80123456, "alpha");
        ok(Osm.timeout("[out:json][timeout:60];node;out;") == 60 && Osm.timeout("node;out;") == 25, "overpass: read timeout from the query");
        // v322: caches and download counts
        java.util.HashMap<String, Object> cm = new java.util.HashMap<String, Object>();
        cm.put("a", "300\tx"); cm.put("b", "100\ty"); cm.put("c", "200\tz"); cm.put("d", "old");
        ok(Cache.oldest(cm, 2).equals(java.util.Arrays.asList("d", "b")), "cache: the oldest go first (no time counts as oldest)");
        Cost.net(1234); Cost.net(66);
        ok(Long.valueOf(1300).equals(Cost.pending.get("\u0001HouseTest")), "downloads: counted for the class that asked");
        // v323: clean paths
        java.util.Random kpr = new java.util.Random(7);
        int kpn = 80; double[][] kraw = new double[kpn][];
        double rawErr = 0, smErr = 0;
        for (int i = 0; i < kpn; i++) { double tx = i * 4 * 1.4; kraw[i] = new double[]{i * 4000L, tx + kpr.nextGaussian() * 8, kpr.nextGaussian() * 8}; }
        kraw[40][2] += 200;                                         // a GPS jump
        double[][] smo = PathClean.smooth(kraw, 1.0);
        for (int i = 5; i < kpn - 5; i++) { double tx = i * 4 * 1.4; if (i != 40) rawErr += Math.hypot(kraw[i][1] - tx, kraw[i][2]); smErr += Math.hypot(smo[i][0] - tx, smo[i][1]); }
        ok(smErr < rawErr * 0.5, "clean paths: the Kalman smoother halves the GPS error (" + Math.round(smErr) + " vs " + Math.round(rawErr) + ")");
        ok(Math.abs(smo[40][1]) < 15, "clean paths: a 200 m jump is ignored (" + Math.round(smo[40][1]) + " m)");
        double[] inv3 = PathClean.inv(new double[]{2, 0, 1, 0, 1, 0, 1, 0, 1}, 3), id3 = PathClean.mul(new double[]{2, 0, 1, 0, 1, 0, 1, 0, 1}, inv3, 3, 3, 3);
        ok(Math.abs(id3[0] - 1) < 1e-9 && Math.abs(id3[2]) < 1e-9 && Math.abs(id3[8] - 1) < 1e-9, "clean paths: matrix inverse");
        PathClean.Graph pg = new PathClean.Graph();                 // two parallel streets 40 m apart, joined at both ends
        pg.way(new double[][]{{0, 0}, {100, 0}, {200, 0}, {300, 0}, {400, 0}});
        pg.way(new double[][]{{0, 40}, {200, 40}, {400, 40}});
        pg.way(new double[][]{{0, 0}, {0, 40}}); pg.way(new double[][]{{400, 0}, {400, 40}});
        int mn2 = 100; double[][] wsm = new double[mn2][]; double[] wt = new double[mn2];
        for (int i = 0; i < mn2; i++) { wsm[i] = new double[]{50 + i * 3.0, 12 + kpr.nextGaussian() * 6}; wt[i] = i * 3000; }   // along the lower street (away from the ends), drifting toward the upper
        java.util.ArrayList<double[]> mp = PathClean.match(pg, wsm, wt);
        boolean onLower = true; for (double[] q : mp) if (Math.abs(q[2]) > 0.5) onLower = false;
        ok(onLower, "clean paths: matched to the street it went along, not the parallel one");
        ok(Math.abs(PathClean.length(mp) - (wsm[mn2 - 1][0] - 50)) < 20, "clean paths: the matched length is the street's (" + Math.round(PathClean.length(mp)) + " m)");
        java.util.ArrayList<double[]> mp2 = PathClean.match(pg, new double[][]{{50, 2}, {150, 3}, {600, 300}, {700, 300}}, new double[]{0, 60000, 120000, 180000});
        ok(mp2.size() >= 3 && Math.abs(mp2.get(mp2.size() - 1)[1] - 700) < 1, "clean paths: off the streets the smoothed points stay");
        ok(Shopping.said("milk", "can you get milk and eggs?", "") && Shopping.said("eggs", "can you get milk and eggs?", "")
                && Shopping.said("coffee", "Wir haben keinen Kaffee mehr, kannst du welchen kaufen?", "We have no coffee left, can you buy some?")
                && Shopping.said("oat milk", "we're out of oat milk", ""), "shopping: things a message asks for go on the list");
        ok(!Shopping.said("milk", "see you at the station at 7", "") && !Shopping.said("bread", "can you get the kids at 4?", "")
                && !Shopping.said("kids", "can you get the kids at 4?", "") && !Shopping.said("dinner", "dinner was great, thanks!", "")
                && !Shopping.said("train tickets", "can you get tickets?", ""), "shopping: nothing the message doesn't ask for or name, and no people");
        ok(Shopping.norm("2 tomatoes.").equals("tomatoes") && Shopping.norm("some milk").equals("milk") && Shopping.norm("noch Kaffee").equals("Kaffee")
                && Shopping.key("Tomatoes").equals(Shopping.key("tomato")) && Shopping.key("Eggs").equals(Shopping.key("egg")),
                "shopping: amounts and articles dropped, plurals matched");
        // the day planned: a task's length from its text, the quarter hours, and the terminal's "since you last looked"
        ok(DayPlan.length("call mum") == 30 * 60000L && DayPlan.length("tax forms 1.5h") == 90 * 60000L && DayPlan.length("run 45 min") == 45 * 60000L
                && DayPlan.length("read 2 hours") == 2 * 3600000L && DayPlan.length("buy 2 kg rice") == 30 * 60000L, "task length from its text");
        ok(DayPlan.roundUp(15 * 60000L) == 15 * 60000L && DayPlan.roundUp(15 * 60000L + 1) == 30 * 60000L, "round up to the quarter hour");
        ok(MetroLock.delta("3 chats", "5 chats").equals("+2") && MetroLock.delta("82 %", "70 %").equals("\u221212") && MetroLock.delta("idle", "busy").equals("new")
                && MetroLock.delta("3 chats", "3 chats") == null && MetroLock.delta(null, "3") == null, "since you last looked");
        ok(Ask.clean("Six minutes, then cold water. Stay frosty, runner.", null).equals("Six minutes, then cold water."), "ask: sign-off cut");
        ok(Ask.clean("Stay sharp.", null).equals("Stay sharp."), "ask: a sign-off alone is kept");
        ok(Ask.json("```json\n{\"intent\":\"shop\"}\n```").equals("{\"intent\":\"shop\"}") && Ask.json("{\"a\":1}").equals("{\"a\":1}")
                && Ask.json("Sure: {\"x\":2} done").equals("{\"x\":2}"), "ask: JSON out of a fence");
        ok(Brain.refersBack("add those") && Brain.refersBack("and tomorrow?") && !Brain.refersBack("timer 10 minutes"), "ask: follow-ups");
        String[] ch = AskAct.steps("timer 10 minutes then play something calm, and then open peak finder");
        ok(ch != null && ch.length == 3 && ch[0].equals("timer 10 minutes") && ch[2].equals("open peak finder"), "chain: three steps");
        ok(AskAct.steps("what then?") == null && AskAct.steps("call anna then") == null && AskAct.steps("set a timer") == null, "chain: not a chain");
        ok(Actions.match("peak finder").id.equals("peak") && Actions.match("the fuji page").id.equals("fuji") && Actions.match("radio").id.equals("radio")
                && Actions.match("zzzz") == null, "registry: names");
        java.util.HashSet<String> ids = new java.util.HashSet<String>();
        for (Actions.A x : Actions.ALL) ok(ids.add(x.id), "registry: one id once: " + x.id);
        ok(Ask.clean("Done. The grid will still be there at seven.", "Sleep. The grid will still be there at seven.").equals("Done."), "ask: quip not twice");
        // Parcels: the carrier, the tracking number and the delivery window from a notification's text
        ok("dhl".equals(Parcels.carrier("com.dhl.exp.dhlmobile", "anything")), "dhl by package");
        ok("dpd".equals(Parcels.carrier("com.google.android.gm", "Ihr DPD Paket kommt heute")), "dpd named in a mail");
        ok(Parcels.carrier("com.google.android.gm", "Lunch on Friday?") == null, "not a shipment");
        ok(Parcels.carrier("com.google.android.gm", "UPS meeting notes") == null, "a carrier named without a shipment");
        ok("JJD000390012345678".equals(Parcels.track("Sendung JJD000390012345678 ist unterwegs")), "dhl JJD");
        ok("1Z999AA10123456784".equals(Parcels.track("Your package 1Z999AA10123456784 shipped")), "ups 1Z");
        long pbase = new java.util.GregorianCalendar(2026, 11, 11, 8, 0).getTimeInMillis();
        long[] pw = Parcels.window("Zustellung heute zwischen 10:00 und 12:30", pbase);
        ok(pw != null && pw[1] - pw[0] == 150 * 60000L && pw[0] - pbase == 2 * 3600000L, "window today");
        long[] w2 = Parcels.window("Delivery tomorrow 9.30 - 13.30", pbase);
        ok(w2 != null && w2[0] - pbase == 24 * 3600000L + 90 * 60000L, "window tomorrow");
        ok(Parcels.window("Order 12345 confirmed", pbase) == null, "no window");
        ok(Parcels.track("Your DHL parcel 123456789012 is on its way", "dhl") != null, "digits near the carrier");
        ok(Parcels.track("Order 98765432109876 confirmed. Questions? Call us.  Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor incididunt ut labore et dolore magna aliqua, ut enim ad minim veniam. Shipping with DHL", "dhl") == null, "digits far from the carrier");
        ok(Parcels.DONE.matcher("Ihr Paket wurde zugestellt").find(), "delivered (de)");
        // Vault: the shell that TN-HUD hands Termux appends text as data (quotes, $, backticks stay text) and ticks a to-do
        try {
            java.io.File root = java.nio.file.Files.createTempDirectory("vault").toFile();
            String nasty = "it's $HOME `id` \"q\" \\ done";
            sh(Vault.appendCmd(root.getPath(), "Notes.md", "- " + nasty));
            sh(Vault.appendCmd(root.getPath(), "Todos.md", "- [ ] buy milk \u2795 2026-12-11\n- [ ] call Ann \u2795 2026-12-11"));
            sh(Vault.doneCmd(root.getPath(), "call Ann", "2026-12-12"));
            String notes = new String(java.nio.file.Files.readAllBytes(new java.io.File(root, "phone/Notes.md").toPath()), "UTF-8");
            String todos = new String(java.nio.file.Files.readAllBytes(new java.io.File(root, "phone/Todos.md").toPath()), "UTF-8");
            ok(notes.equals("- " + nasty + "\n"), "note kept as text: " + notes);
            ok(todos.equals("- [ ] buy milk \u2795 2026-12-11\n- [x] call Ann \u2795 2026-12-11 \u2705 2026-12-12\n"), "todo ticked: " + todos);
            ok(sh(Vault.appendCmd(root.getPath() + "/missing", "Notes.md", "x")) == 2, "no vault: exit 2");
        } catch (Exception e) { ok(false, "vault shell: " + e); }
        // Guard: Termux's per-file and per-device alerts are one issue each; a repeated text counts once; old ones drop (413)
        {
            long gNow = System.currentTimeMillis(), old = gNow - 4 * 86400000L;
            String gEv = gNow + "|changed in Termux: /data/data/com.termux/files/home/.ssh/config\n" + gNow + "|changed in Termux: /data/data/com.termux/files/home/.bashrc\n"
                    + gNow + "|removed in Termux: /data/data/com.termux/files/home/.termux/boot/obsyncd\n" + gNow + "|changed in Termux: /data/data/com.termux/files/home/.ssh/id\n"
                    + gNow + "|changed in Termux: /data/data/com.termux/files/home/.ssh/known_hosts.old\n" + gNow + "|new device on your Wi-Fi: 192.168.0.9\n" + gNow + "|new devices on your Wi-Fi: pixel-7, 192.168.0.9\n"
                    + gNow + "|Maps gained location\n" + gNow + "|Maps gained location\n" + old + "|github.com is signed by X now (was Y)\n";
            java.util.ArrayList<String> g = Guard.grouped(gEv, gNow);
            ok(g.size() == 3, "grouped into 3: " + g);
            ok(g.contains("MAPS GAINED LOCATION"), "single kept: " + g);
            ok(g.contains("FILES CHANGED IN TERMUX: ~/.ssh/config, ~/.bashrc, ~/.termux/boot/obsyncd +1"), "files grouped: " + g);
            ok(g.contains("NEW DEVICES ON YOUR WI-FI: 192.168.0.9, PIXEL-7"), "devices grouped: " + g);
        }
        {                                                         // the moments wired as dock rows (413): one key each, a plain row from the rule's reason
            java.util.HashSet<String> keys = new java.util.HashSet<String>();
            for (int momK : HomeData.MOMENT_ROWS) ok(keys.add(MetroStart.kindName(momK).toLowerCase(java.util.Locale.ROOT).replace(' ', '-')), "moment key unique: " + MetroStart.kindName(momK));
            ok(HomeData.plain(new HomeData.Row("x"), MetroStart.K_SUBS, 0.6f, "") == null, "no reason: no row");
            HomeData.Row pr = HomeData.plain(new HomeData.Row("x"), MetroStart.K_DELAY, 0.95f, "your connection is running late");
            ok(pr != null && pr.alert && "delay".equals(pr.label()) && pr.value.startsWith("your connection"), "plain row: " + (pr == null ? null : pr.label() + " " + pr.value));
            ok(HomeData.momentMin(MetroStart.K_RINGER) > 0.4f, "silencing at night alone isn't a row");
        }
        try {                                                     // Guard.TAMPER: known_hosts, histories and TN-HUD's own files aren't watched
            java.io.File home = java.nio.file.Files.createTempDirectory("tx").toFile();
            String env = "export HOME='" + home.getPath() + "' PREFIX='" + home.getPath() + "/usr'; mkdir -p ~/.ssh ~/.termux/boot; echo a > ~/.bashrc; echo k > ~/.ssh/known_hosts; echo m > ~/.termux/boot/tnhud-model.sh; ";
            String out = home.getPath() + "/out.txt";
            ok(sh(env + "(" + Guard.TAMPER + ") > " + out) == 0, "tamper baseline runs");
            sh(env.replace("echo a > ~/.bashrc; ", "") + "echo k2 >> ~/.ssh/known_hosts; echo m2 > ~/.termux/boot/tnhud-model.sh; echo h > ~/.bash_history; (" + Guard.TAMPER + ") > " + out);
            String o1 = new String(java.nio.file.Files.readAllBytes(new java.io.File(out).toPath()), "UTF-8");
            ok(!o1.contains("ALERT"), "self-changing files not flagged: " + o1);
            sh(env.replace("echo a > ~/.bashrc; ", "") + "echo evil >> ~/.bashrc; (" + Guard.TAMPER + ") > " + out);
            String o2 = new String(java.nio.file.Files.readAllBytes(new java.io.File(out).toPath()), "UTF-8");
            ok(o2.contains("ALERT: changed in Termux: " + home.getPath() + "/.bashrc") && o2.split("ALERT").length == 2, "a real change flagged once: " + o2);
            ok(sh("bash -n -c \"$(cat <<'EOF'\n" + Guard.LAN + "\nEOF\n)\" && bash -n -c \"$(cat <<'EOF'\n" + Guard.CERTS + "\nEOF\n)\"") == 0, "LAN and CERTS parse");
        } catch (Exception e) { ok(false, "tamper shell: " + e); }
        {                                                         // DialSky, KbTools date/tz math, KbSnip, SideBox power buffer, TimelineSwipe (437)
            DialSky.Snap sn = DialSky.at(null, 1797163200000L);
            ok(sn != null && !sn.phase.isEmpty() && DialSky.phaseOf(-20, true).equals("NIGHT") && DialSky.phaseOf(-10, true).equals("DAWN")
                    && DialSky.phaseOf(-3, false).equals("BLUE HR") && DialSky.phaseOf(3, false).equals("GOLDEN") && DialSky.phaseOf(25, true).equals("DAY"), "DialSky phases");
            ok(DialSky.timeForAngle(1000L, 180f) == 1000L + 12 * 3600000L, "DialSky timeForAngle");
            KbTools.Hit dm = KbTools.hit("today + 14d", 1797163200000L);
            ok(dm != null && dm.text.contains("27 Dec 2026"), "KbTools date math: " + (dm == null ? null : dm.text));
            KbTools.Hit zm = KbTools.hit("18:00 cet to est", 1797163200000L);
            ok(zm != null && zm.text.equals("12:00 EST"), "KbTools tz math: " + (zm == null ? null : zm.text));
            java.util.ArrayList<String[]> cs = new java.util.ArrayList<String[]>();
            cs.add(new String[]{"mail", "me@example.com"});
            KbTools.Hit s1 = KbSnip.match(cs, "hi ;mail", 1797163200000L);
            KbTools.Hit s2 = KbSnip.match(cs, ";shrug", 1797163200000L);
            ok(s1 != null && s1.replace == 5 && s1.text.equals("me@example.com") && s2 != null && s2.text.contains("\u30c4"), "KbSnip match");
            SideBox.pwrN = 0;
            SideBox.recordPower(3.2f, false, 100000L); SideBox.recordPower(4.1f, true, 200000L);
            ok(SideBox.pwrN == 2 && SideBox.pwrBuf[0] > 3f && SideBox.pwrBuf[1] < -4f, "SideBox power buffer");
            HomeData.Item evSw = new HomeData.Item(); evSw.kind = HomeData.EVENT; evSw.loc = "https://meet.jit.si/demo";
            ok("JOIN".equals(TimelineSwipe.label(evSw, false)) && "https://meet.jit.si/demo".equals(TimelineSwipe.meetingUrl(evSw)), "TimelineSwipe join");
            HomeData.Item tk = new HomeData.Item(); tk.kind = HomeData.TASK;
            ok("DEFER +1H".equals(TimelineSwipe.label(tk, false)) && "TOMORROW".equals(TimelineSwipe.label(tk, true)), "TimelineSwipe task");
            HomeData.Item ckSw = new HomeData.Item(); ckSw.kind = HomeData.COOK;
            ok("+5 MIN".equals(TimelineSwipe.label(ckSw, false)), "TimelineSwipe cook");
            KbTools.Hit pct1 = KbTools.hit("=240 - 15%"), pct2 = KbTools.hit("=86 + 10%"), sp1 = KbTools.hit("=120 / 4 each");
            ok(pct1 != null && "204".equals(pct1.text) && pct2 != null && "94.6".equals(pct2.text) && sp1 != null && "30 each".equals(sp1.text), "KbTools pct/split: " + (pct1 == null ? null : pct1.text) + " / " + (pct2 == null ? null : pct2.text) + " / " + (sp1 == null ? null : sp1.text));
            ok(AppCap.bar(15, 30).contains("15/30 MIN") && AppCap.bar(45, 30).startsWith("[\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588\u2588]"), "AppCap bar: " + AppCap.bar(15, 30));
            ok("TN".equals(IconStyle.monogram("Tokyo Night")) && "SP".equals(IconStyle.monogram("Spotify")), "IconStyle monogram");
            ok(LiveIcons.kindOf("com.google.android.calendar") == LiveIcons.CALENDAR && LiveIcons.kindOf("com.sec.android.app.clockpackage") == LiveIcons.CLOCK
                    && LiveIcons.kindOf("com.android.settings") == LiveIcons.SETTINGS && LiveIcons.kindOf("com.whatsapp") == LiveIcons.NONE, "LiveIcons kindOf");
            AppRules.Rule r1 = AppRules.parse("60,1,40");
            ok(r1.hz == 60 && r1.rot == 1 && r1.vol == 40 && "60,1,40".equals(r1.encode()) && AppRules.summary(r1).contains("60 Hz"), "AppRules parse/summary: " + AppRules.summary(r1));
            ok("MED".equals(VolumeRail.labelOf(android.media.AudioManager.STREAM_MUSIC)) && "ALM".equals(VolumeRail.labelOf(android.media.AudioManager.STREAM_ALARM)), "VolumeRail labels");
            ok("7dcfff".equals(ThemeSync.hex6(0xFF7DCFFF)) && ThemeSync.monetJson(0xFF7DCFFF).contains("7dcfff"), "ThemeSync monetJson");
            ok(TorchSheet.SOS_MS.length == 18, "TorchSheet SOS pattern");
            ok("https://example.com/p?id=42".equals(CleanUrl.cleanOne("https://example.com/p?utm_source=x&id=42&fbclid=abc")), "CleanUrl strip: " + CleanUrl.cleanOne("https://example.com/p?utm_source=x&id=42&fbclid=abc"));
            ok("https://example.com/a".equals(CleanUrl.extractAndClean("Read https://example.com/a?si=xyz.")), "CleanUrl extract");
            ok(WorldClock.formatOne("Tokyo", 1797163200000L).startsWith("TOKYO "), "WorldClock formatOne");
            ok("2.0 MB".equals(Downloads.humanSize(2 * 1024 * 1024L)) && "512 KB".equals(Downloads.humanSize(512 * 1024L)), "Downloads humanSize");
            ok(EventSheet.QUICK_ADD.matcher("Dentist 15:30").find() && EventSheet.QUICK_ADD.matcher("Lunch 12:00 45m").find(), "EventSheet quickAdd regex");
            ok("CAMERA".equals(AppInspectAct.shortPerm("android.permission.CAMERA")), "AppInspectAct shortPerm");
            LeftBox.Data wlb = new LeftBox.Data(); wlb.kind = LeftBox.WORLD; wlb.wind = new float[]{4.6f};
            ok("WIND 5 M/S".equals(DialSide.worldSub(wlb, -1)) && "RAIN CHANCE".equals(DialSide.worldSub(wlb, 0)), "DialSide worldSub: " + DialSide.worldSub(wlb, -1));
            ok("com.whatsapp".equals(PrivacySheet.parseCameraClient("Client package name: com.whatsapp")), "PrivacySheet parse");
            ok("482910".equals(OtpHelper.extract("Bank", "Your verification code is 482910")) && "123456".equals(OtpHelper.extract("OTP", "Use 123-456 to verify")) && OtpHelper.extract("Hello", "Meet at 1400") == null, "OtpHelper extract");
            ok("5 GHz".equals(WifiSheet.bandOf(5180)) && "6 GHz".equals(WifiSheet.bandOf(6115)) && "192.168.1.5".equals(WifiSheet.ipOf(0x0501A8C0)), "WifiSheet helpers");
            java.util.ArrayList<HomeData.Item> mgl = new java.util.ArrayList<HomeData.Item>();
            HomeData.Item mgi = new HomeData.Item(); mgi.kind = HomeData.EVENT; mgi.at = 1000000L; mgi.end = 4600000L; mgi.loc = "https://meet.jit.si/test"; mgl.add(mgi);
            ok(MeetingGuard.imminent(mgl, 940000L) == mgi && MeetingGuard.imminent(mgl, 500000L) == null, "MeetingGuard imminent");
            ok("491761234567".equals(Integrations.cleanPhone("+49 176 123-4567")) && "491761234567".equals(Integrations.cleanPhone("0049 176 1234567")), "Integrations cleanPhone");
            ok(Integrations.buildObsidianUri("Daily/2026-12-13.md").startsWith("obsidian://open?vault=") && Integrations.buildObsidianUri("paper").startsWith("obsidian://search?query="), "Integrations obsidian uri");
            ok("mailto:a@b.com".equals(Integrations.buildMailtoUri("a@b.com", "")) && Integrations.buildMailtoUri("a@b.com", "hi").contains("?subject="), "Integrations mailto");
            ok("my-paper-notes".equals(Integrations.slugOf("My Paper Notes!")), "Integrations slugOf");
            String[] dl1 = LinkExtract.find("Doc", "See https://docs.google.com/document/d/123/edit"), dl2 = LinkExtract.find("Call", "Join https://meet.google.com/abc-defg-hij");
            ok(dl1 != null && "OPEN DOC".equals(dl1[0]) && dl2 != null && "JOIN".equals(dl2[0]), "LinkExtract find");
            ok("anna".equals(Vip.norm("Anna (2 messages)")), "Vip norm");
            String[] tf1 = TrackLink.find("Flight LH123 to Oslo", ""), tf2 = TrackLink.find("ICE 71 Mannheim", "");
            ok(tf1 != null && tf1[1].contains("LH123") && tf2 != null && tf2[0].contains("ICE 71"), "TrackLink find");
            ScheduleRule.Rule sr1 = ScheduleRule.parse("Deep work|540|690|focus|12345|1");
            ok(sr1 != null && ScheduleRule.matches(sr1, 1, 600) && !ScheduleRule.matches(sr1, 6, 600), "ScheduleRule match");
            ok("focus".equals(HomeTerminal.cmdsForView(HomeViews.FOCUS)[0]) && "tz".equals(HomeTerminal.cmdsForView(HomeViews.WORLD)[0]), "HomeTerminal cmdsForView");
            ok("BUSY".equals(LockHome.maskRow("next", "Dentist", true)) && "LOCKED MESSAGES".equals(LockHome.maskRow("chats", "Anna: hi", true)) && "Dentist".equals(LockHome.maskRow("next", "Dentist", false)), "LockHome maskRow");
            ok(HudFrame.viewCol(HomeViews.FOCUS) == HomeData.VIOLET && HudFrame.cmdChipCol("claude hi") == HomeData.VIOLET && HudFrame.cmdChipCol("slots") == HomeData.ORANGE, "HudFrame hues");
            ok(CalColor.nearest(0xFF88CC44) == HomeData.GREEN && CalColor.nearest(0xFF4477EE) == HomeData.BLUE && CalColor.nearest(0) == HomeData.ORANGE, "CalColor nearest");
            ok(HudFrame.groupCol(0) == HomeData.GREEN && HudFrame.isMissedCall("com.android.dialer", "Missed call", "Anna"), "HudFrame group/missed");
            ok("Seckenheimer Str. 12".equals(NoteExtract.findAddress("Meet at Seckenheimer Str. 12 tonight")) || NoteExtract.findAddress("Meet at Hauptstraße 42") != null, "NoteExtract addr");
            ok(DialRings.strokeWidth(1f, 0, 0, 2000L, 1000L) > DialRings.strokeWidth(1f, 1, 0, 2000L, 1000L), "DialRings expand");
            ok(Math.abs(DialRings.bearing(49.0, 8.0, 50.0, 8.0) - 0f) < 1f && Math.abs(DialRings.bearing(49.0, 8.0, 49.0, 9.0) - 90f) < 2f, "DialRings bearing");
            ok(VolumeRail.displayPct5(1, 15) == 5 && VolumeRail.displayPct5(2, 15) == 15 && VolumeRail.nextIndex(10, 100, 1) == 15, "VolumeRail 5% steps");
            java.util.TimeZone tz0 = java.util.TimeZone.getDefault();
            long locDay = HomeData.dayStart();
            long yestUtcB = locDay - 86400000L + tz0.getOffset(locDay - 86400000L);
            long yestUtcE = locDay + tz0.getOffset(locDay);
            ok(!HomeData.allDayMatches(yestUtcB, yestUtcE, locDay), "HomeData excludes yesterday all-day UTC event");
            ok(AppCap.isDefaultDoomscroll("com.instagram.android") && AppCap.isDefaultDoomscroll("com.reddit.frontpage") && AppCap.isDefaultDoomscroll("xyz.blueskyweb.app") && AppCap.isDefaultDoomscroll("com.instagram.barcelona") && !AppCap.isDefaultDoomscroll("com.android.settings"), "AppCap doomscroll defaults");
            ok("12:34".equals(DbRail.hhmm("2026-12-14T12:34:00+01:00")) && "+5m PL 4->7!".equals(DbRail.statusTag(300, "7", "4")) && "OK PL 2".equals(DbRail.statusTag(0, "2", "2")), "DbRail format");
            ok(FoodLookup.isBarcode("4008400404127") && !FoodLookup.isBarcode("oat milk") && "ULTRA-PROCESSED".equals(FoodLookup.novaLabel(4)), "FoodLookup helpers");
            String[] dp1 = DockPipe.splitPipe("slots | wa Alex");
            ok(dp1 != null && "slots".equals(dp1[0]) && "wa Alex".equals(dp1[1]) && DockPipe.splitPipe("slots") == null, "DockPipe split");
            float[] orb0 = LockHome.orbitPx(0L, 1f), orb1 = LockHome.orbitPx(15 * 60000L, 1f);
            ok(Math.abs(orb1[0]) <= 2f && Math.abs(orb1[1]) <= 2f && (orb0[0] != orb1[0] || orb0[1] != orb1[1]), "LockHome orbitPx");
            ok(LiveIcons.readable(0xFF1A1E28, LiveIcons.CLOCK) == HomeData.CYAN && LiveIcons.readable(0xFF22252A, LiveIcons.SETTINGS) == Metro.ACCENT, "LiveIcons readable contrast");
            String[] dm1 = KbSmart.domainChips(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
            ok(dm1 != null && "https://".equals(dm1[0]) && KbSmart.lastTwoWords("guten morgen ")[1].equals("morgen"), "KbSmart helpers");
            ShadeExtras.saveDraft("k1", "on my way");
            ok("on my way".equals(ShadeExtras.getDraft("k1")) && ShadeExtras.hasDraft("k1"), "ShadeExtras draft");
            ShadeExtras.clearDraft("k1");
            ok(!ShadeExtras.hasDraft("k1"), "ShadeExtras clear");
            String eta1 = LockHome.chargeEta(50, true, 25.0f, 3600000L, 1780000000000L);
            ok(eta1.contains("25.0W") && eta1.contains("80%") && eta1.contains("100%"), "LockHome chargeEta");
            ok(HomeTimeline.isZeroGap(100000L, 100000L) && !HomeTimeline.isZeroGap(100000L, 300000L), "HomeTimeline isZeroGap");
            ok(DnsSwitch.commandFor("adguard").contains("dns.adguard-dns.com") && DnsSwitch.commandFor("off").contains("off"), "DnsSwitch commandFor");
            ok(SPenSheet.isRemoteApp("com.sec.android.app.camera") && !SPenSheet.isRemoteApp("com.android.settings"), "SPenSheet isRemoteApp");
            ok("From Latin robustus.".equals(WordLookup.extractEtymology("English\nEtymology\nFrom Latin robustus.\n\nAdjective\nStrong.")), "WordLookup extractEtymology");
            ok(PlaceSnooze.encodeLine("Home", "Mail", "Bill", "Pay today").startsWith("Home\tMail\t"), "PlaceSnooze encodeLine");
            ok(TravelMode.shellCommand(true, "opportunistic").contains("low_power 1") && TravelMode.shellCommand(false, "hostname").contains("private_dns_mode hostname"), "TravelMode shellCommand");
            ok(AwakeTimer.parseMinutes("15m") == 15 && AwakeTimer.parseMinutes("") == 10 && AwakeTimer.parseMinutes("bad") == -1, "AwakeTimer parseMinutes");
            ok(SleepFade.fadeVol(10, 60000L) == 5 && SleepFade.fadeVol(10, 180000L) == 10 && SleepFade.fadeVol(10, 0L) == 0, "SleepFade fadeVol");
            ok(NetInfo.format("1.2.3.4", "Frankfurt", "DE", "Mullvad", "39351", 42).contains("1.2.3.4") && NetInfo.format("1.2.3.4", "Frankfurt", "DE", "Mullvad", "39351", 42).contains("AS39351"), "NetInfo format");
            ok("LDAC \u00b7 96 kHz".equals(BtSheet.parseCodec("mCodecType = CODEC_TYPE_LDAC\nmSampleRate = 96000")), "BtSheet parseCodec");
            ok(EventSheet.isVenueChange("Office A", "Cafe B") && !EventSheet.isVenueChange("https://meet.google.com/x", "Office A"), "EventSheet isVenueChange");
            String[] ml = LinkExtract.find("Notion", "Click https://www.notion.so/login/magic?token=abc123");
            ok(ml != null && "SIGN IN".equals(ml[0]), "LinkExtract magic link");
            ok("RESTRICTED (45)".equals(AppInspectAct.bucketLabel("45")) && "ACTIVE (10)".equals(AppInspectAct.bucketLabel("10")), "AppInspectAct bucketLabel");
            java.util.ArrayList<HomeData.Item> wEv = new java.util.ArrayList<HomeData.Item>();
            HomeData.Item we1 = new HomeData.Item(); we1.kind = HomeData.EVENT; we1.at = 1000000L; we1.end = 1000000L + 3 * 3600000L; wEv.add(we1);
            ok(HomeViews.weekLoadBar(wEv, 0L).startsWith("M\u2584"), "HomeViews weekLoadBar");
            ok(PhotoTools.dof("23 8").contains("HYPERFOCAL") && PhotoTools.dof("23 11").contains("diffraction"), "PhotoTools dof");
            ok(Math.abs(PhotoTools.parseShutterSec("1/125") - 0.008) < 0.0001 && PhotoTools.npf("16 1.4").contains("PINPOINT") && PhotoTools.timelapse("24 15 4").contains("360 frames"), "PhotoTools nd/npf/tl");
            ok(PhotoTools.sunsetVerdict(15, 40, 50).startsWith("FIERY") && PhotoTools.solarAzEl(1780000000000L, 49.49, 8.47)[0] >= 0, "PhotoTools light/sun");
            ok("GALAXY S24 ULTRA".equals(ExifFrameAct.cleanModel("samsung", "SM-S928B")) && "FUJIFILM X-T50".equals(ExifFrameAct.cleanModel("FUJIFILM", "X-T50")), "ExifFrameAct cleanModel");
            ok("1/500s".equals(ExifFrameAct.formatShutter("0.002")) && "23mm".equals(ExifFrameAct.formatFocal("23/1", "35")) && "CLASSIC NEG".equals(ExifFrameAct.detectFujiSim("Shot with Classic Neg")), "ExifFrameAct helpers");
            Recipe rv = RecipeVault.fromText("---\ntitle: Miso Ramen\nservings: 2\ncook: 20\n---\n## Ingredients\n- 2 cups broth\n- 1 tbsp miso\n## Steps\n1. Bake at 350F for 20 min.\n", "ramen");
            ok(rv != null && "Miso Ramen".equals(rv.name) && rv.cookMin == 20 && rv.ingredients.size() == 2 && rv.steps.size() == 1, "RecipeVault fromText");
            ok(RecipeVault.toMarkdown(rv).contains("## Ingredients") && RecipeVault.toMetric("Bake at 350F with 1 cup water").contains("175\u00b0C") && RecipeVault.toMetric("1 cup").contains("240 ml"), "RecipeVault md & metric");
            java.util.ArrayList<String> rpn = new java.util.ArrayList<String>(); rpn.add("broth");
            int[] rpm = RecipeVault.pantryMatch(rv, rpn);
            ok(rpm[0] == 1 && rpm[1] == 2 && RecipeVault.matches(rv, "miso", true), "RecipeVault pantryMatch & filter");
            ok(Doctor.row("SHIZUKU", true, "connected").startsWith("[OK]") && Doctor.row("LINK", false, "stale").startsWith("[!!]"), "Doctor row");
            ok("ALARM IN 42M".equals(LockHome.preAlarmTag(1000000L + 42 * 60000L, 1000000L)) && LockHome.preAlarmTag(1000000L + 120 * 60000L, 1000000L).isEmpty(), "LockHome preAlarmTag");
        }
        System.out.println(fail == 0 ? "HouseTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
