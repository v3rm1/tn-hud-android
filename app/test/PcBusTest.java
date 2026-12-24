package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/** PcBus (request, results) and TimeTravel (question, date, command) */
public class PcBusTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("run on pc", PcBus.parse("run on my pc: git pull"), "git pull");
        is("ask my pc", PcBus.parse("ask my pc to run make build"), "make build");
        is("pc run", PcBus.parse("pc run uptime"), "uptime");
        is("not a pc request", PcBus.parse("run a marathon"), "null");
        is("send is the handoff, not a run", PcBus.parse("send this to my pc"), "null");
        is("status", PcBus.isStatus("what did my pc say") && PcBus.isStatus("pc"), true);
        is("line", PcBus.line("2026-12-24 10:30", "k3f9", "git pull\nrm x"), "- 2026-12-24 10:30 RUN k3f9 git pull rm x");
        String from = "- 2026-12-24 10:40 RESULT a1 exit 0\n  | Already up to date.\n  | two\n- 2026-12-24 10:41 RESULT b2 exit 126\n  | not allowed: add it\nnoise\n";
        ArrayList<PcBus.Res> R = PcBus.results(from);
        is("two results", R.size(), 2);
        is("first output", R.get(0).out.toString(), "Already up to date.\ntwo");
        is("second exit", R.get(1).exit, 126);
        is("show failed", PcBus.show(R.get(1)).startsWith("failed (exit 126) \u00b7 2026-12-24 10:41"), true);
        is("show done", PcBus.show(R.get(0)).startsWith("done"), true);
        is("id is short", PcBus.id(1_700_000_000_000L).length() <= 4, true);
        // time travel
        Calendar k = Calendar.getInstance(); k.set(2026, 11, 24, 12, 0, 0); k.set(Calendar.MILLISECOND, 0);
        long now = k.getTimeInMillis();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); long today = k.getTimeInMillis();
        is("date iso", TimeTravel.date(TimeTravel.dateOf("2026-12-01", now)), "2026-12-01");
        is("date 1 dec", TimeTravel.date(TimeTravel.dateOf("1 december", now)), "2026-12-01");
        is("date dec 1st", TimeTravel.date(TimeTravel.dateOf("dec 1st", now)), "2026-12-01");
        is("date later month is last year", TimeTravel.date(TimeTravel.dateOf("5 jan", now)), "2026-01-05");
        is("date future month is last year", TimeTravel.date(TimeTravel.dateOf("30 dec", now)), "2025-12-30");
        is("yesterday", TimeTravel.dateOf("yesterday", now), today - 86400000L);
        is("3 days ago", TimeTravel.dateOf("3 days ago", now), today - 3 * 86400000L);
        is("last tuesday", TimeTravel.date(TimeTravel.dateOf("last tuesday", now)), "2026-12-22");
        is("thursday means a week ago", TimeTravel.date(TimeTravel.dateOf("thursday", now)), "2026-12-17");
        is("nonsense", TimeTravel.dateOf("whenever", now), -1L);
        TimeTravel.Q q = TimeTravel.parse("what was on my todo list on 1 december", now);
        is("asof todos", q == null ? "null" : q.kind + " " + q.file + " " + TimeTravel.date(q.day), "asof Todos.md 2026-12-01");
        q = TimeTravel.parse("what did my notes look like last tuesday", now);
        is("asof notes", q == null ? "null" : q.kind + " " + q.file + " " + TimeTravel.date(q.day), "asof Notes.md 2026-12-22");
        q = TimeTravel.parse("what changed in my todos since monday", now);
        is("since", q == null ? "null" : q.kind + " " + q.file + " " + TimeTravel.date(q.day), "since Todos.md 2026-12-21");
        q = TimeTravel.parse("what changed since yesterday", now);
        is("since all", q == null ? "null" : q.kind + " [" + q.file + "]", "since []");
        is("not a question", TimeTravel.parse("what is the weather on monday", now), "null");
        String cmd = TimeTravel.command("/vault", TimeTravel.parse("what was on my todo list on 1 december", now));
        is("asof command", cmd.contains("git rev-list -1 --before='2026-12-02 00:00' HEAD") && cmd.contains("phone/Todos.md") && cmd.startsWith("cd '/vault' && "), true);
        cmd = TimeTravel.command("/vault", TimeTravel.parse("what changed since yesterday", now));
        is("since command", cmd.contains("--before='2026-12-23 00:00'") && cmd.contains("phone/ ") || cmd.contains("-- phone/"), true);
        System.out.println(fail == 0 ? "PcBusTest ok" : "PcBusTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
