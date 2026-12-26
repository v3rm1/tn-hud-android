package com.tokyonight.hud.live;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/** Ctl: both ends of the line, the real script (assets/tnhud.sh) against the real port, and a script's row */
public class CtlTest {
    static void is(String what, Object got, Object want) { if (!want.equals(got)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    static Process start(int port, String key, String... words) throws Exception {
        java.util.ArrayList<String> L = new java.util.ArrayList<String>(); L.add("bash"); L.add("app/assets/tnhud.sh"); L.addAll(java.util.Arrays.asList(words));
        ProcessBuilder b = new ProcessBuilder(L); b.environment().put("TNHUD_PORT", String.valueOf(port)); b.environment().put("TNHUD_KEY", key); b.redirectErrorStream(true);
        return b.start();
    }
    static String said(Process p) throws Exception {
        StringBuilder s = new StringBuilder(); BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8")); for (String l; (l = r.readLine()) != null; ) s.append(l).append('|');
        return p.waitFor() + " " + s;
    }

    public static void main(String[] a) throws Exception {
        Ctl.Line l = new Ctl.Line(0, "KEY", new Ctl.Desk() { public String ask(String[] w) throws Ctl.No {
            if (w[0].equals("bad")) throw new Ctl.No("why not");
            return w.length + ":" + String.join("+", w) + "\nsecond";
        } });
        is("words with spaces and umlauts", said(start(l.port(), "KEY", "put", "zwei Wörter", "it's \"so\"")), "0 3:put+zwei Wörter+it's \"so\"|second|");
        is("refused", said(start(l.port(), "KEY", "bad")), "1 why not|");
        is("no words: help", said(start(l.port(), "KEY")), "0 1:help|second|");
        is("a wrong key gets nothing", said(start(l.port(), "OTHER", "state")).startsWith("2 tnhud: no answer"), true);
        Process w = start(l.port(), "KEY", "wait", "arrive:*");
        for (int i = 0; i < 40 && w.isAlive(); i++) { Ctl.event("plugged"); if (i > 5) Ctl.event("arrive:home"); Thread.sleep(100); }
        is("waits for the one it wants", said(w), "0 arrive:home|");
        for (int i = 0; i < 20; i++) said(start(l.port(), "OTHER", "state"));
        is("twenty wrong ones shut the door", said(start(l.port(), "KEY", "state")).startsWith("2 "), true);
        l.close();
        is("nobody there", said(start(l.port(), "KEY", "state")).startsWith("2 tnhud: TN-HUD does not answer"), true);

        is("a pattern", Ctl.fits("song:*bach*", "song:J. S. Bach - Air"), true);
        is("a pattern's dots are dots", Ctl.fits("app:a.b", "app:axb"), false);

        Ctl.Put p = Ctl.put("put\tbackup\tBackup\t3 files\t--side\t90 %\t--color\tgreen\t--for\t30\t--tap\tbash b.sh".split("\t"), null, 1000000L, 9000000L);
        is("a row", p.name + "|" + p.title + "|" + p.sub + "|" + p.side + "|" + p.color + "|" + p.tap + "|" + p.at + "|" + p.until, "backup|Backup|3 files|90 %|green|bash b.sh|1000000|2800000");
        is("kept and read", Ctl.Put.read(p.keep()).keep(), p.keep());
        Ctl.Put q = Ctl.put("put\tbackup\tdone".split("\t"), p, 2000000L, 9000000L);
        is("told again it stays in its place", q.at + " " + q.until, "1000000 9000000");
        for (String bad : new String[]{"put\tx", "put\tx\ty\t--at\t25:00", "put\tx\ty\t--color\tpink", "put\tx\ty\t--side", "put\tx\ty\t--wat\t1", "put\tx\ty\t--for\tsoon"})
            try { Ctl.put(bad.split("\t"), null, 0, 1); is(bad, "taken", "refused"); } catch (Ctl.No no) { is(bad, no.getMessage().isEmpty(), false); }
        System.out.println("CtlTest ok");
    }
}
