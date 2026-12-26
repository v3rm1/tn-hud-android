package com.tokyonight.hud.live;

import java.util.ArrayList;

/** DayThread, NowPick, Typed: the thread's colour and where it is brighter, what speaks up, and what a line typed to Ask is */
public class ThreadTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("a full charge doesn't speak up for a lit screen's draw, a short or a low one does", NowPick.soon(97, 356 * 60000L) + " " + NowPick.soon(45, 170 * 60000L) + " " + NowPick.soon(28, 400 * 60000L), "false true true");
        is("the day's colours: morning, noon, night, round midnight", Integer.toHexString(DayThread.hue(8)) + " " + Integer.toHexString(DayThread.hue(12)) + " " + Integer.toHexString(DayThread.hue(22)) + " " + (DayThread.hue(24) == DayThread.hue(0)), "ffe0af68 ffff9e64 ff7aa2f7 true");
        ArrayList<float[]> m = new ArrayList<float[]>(); m.add(new float[]{100, 200, 1, 9}); m.add(new float[]{300, 400, 0, 12});
        is("it is brighter beside what matters only", DayThread.part(m, 150) + " " + DayThread.part(m, 50) + " " + DayThread.part(m, 350), "1.0 0.0 0.0");
        is("the nearer, the brighter", DayThread.pull(5) + " " + (DayThread.pull(30) > DayThread.pull(90)) + " " + (DayThread.pull(90) > DayThread.pull(500)) + " " + DayThread.pull(-1), "1.0 true true 0.2");
        float most = 0; for (long t = 0; t < 30000; t += 130) for (int i = 0; i <= 20; i++) most = Math.max(most, Math.abs(DayThread.sway(i / 20f, t)));
        is("it breathes within its room, still at both ends", (most > 0.6f && most <= 1) + " " + (Math.abs(DayThread.sway(0, 4000)) + Math.abs(DayThread.sway(1, 4000)) < 0.001f), "true true");
        is("the light: round the ring, then down the thread, then a rest", DayThread.glow(800, false, true) + " " + DayThread.glow(800, false, false) + " " + (Math.abs(DayThread.glow(2600, false, false) - 0.5f) < 0.001f) + " " + DayThread.glow(6000, false, false) + " " + (Math.abs(DayThread.glow(5300, true, true) - 0.5f) < 0.001f), "0.5 -1.0 true -1.0 true");
        StringBuilder w = new StringBuilder(); for (Object[] h : HomeViews.turns(new long[]{1, 2, 3, 4, 5, 6}, new float[]{9, 9.4f, 11, 12, 14, 9}, 9, 2, 6)) w.append(h[0]).append(' ').append(h[1]).append("; ");
        is("only the hours that differ", w, "3 warmer, 11\u00b0; 5 warmer, 14\u00b0; 6 colder, 9\u00b0; ");
        ArrayList<float[]> st = new ArrayList<float[]>(); st.add(new float[]{0, 8}); st.add(new float[]{0.5f, 12}); st.add(new float[]{0.6f, 11}); st.add(new float[]{1, 23});
        is("the hour at a height never runs back", DayThread.hourAt(st, 0) + " " + DayThread.hourAt(st, 0.25f) + " " + DayThread.hourAt(st, 0.55f) + " " + DayThread.hourAt(st, 1), "8.0 10.0 12.0 23.0");
        is("pulled aside it comes ever less", (HomeThread.reach(60, 1) > 40) + " " + (HomeThread.reach(1000, 1) <= 130) + " " + HomeThread.reach(-100, 1) + " " + HomeThread.quarter(900001) + " " + HomeThread.quarter(900000), "true true -12.0 1800000 900000");
        is("free it breathes deep, due it is steady and quick", (DayThread.breath(0) > 0.5f) + " " + (DayThread.breath(1) < 0.1f) + " " + (DayThread.pullOf(1) > DayThread.pullOf(0)), "true true true"); is("light, whichever way it swings", DayThread.bright(-18, 1) + " " + DayThread.bright(4.5f, 1) + " " + DayThread.bright(0, 1), "1.0 0.5 0.0");
        boolean seen = true; for (int h = 0; h < 24; h++) seen &= MetroIcons.lum(DayThread.ink(h)) >= 0.36f; is("words in the hour's colour can be read, at night too", seen, true);
        long H = 3600000L; float[] pl = TimelinePlain.order(new long[]{1 * H, 2 * H, 3 * H}, new float[]{10, 20, 30}, 0, 5 * H / 2, 100, 2); is("dragged past the second, it stands between", pl[1] + " " + pl[0] + " " + pl[2], "100.0 122.0 134.0");
        HomeData.Item ev = new HomeData.Item(); ev.kind = HomeData.EVENT; ev.at = 10 * H; ev.end = 11 * H; ev.title = "review"; is("how much of it is over", TimelinePlain.gone(ev, 9 * H) + " " + TimelinePlain.gone(ev, 10 * H + H / 4) + " " + TimelinePlain.gone(ev, 11 * H), "-1.0 0.25 -1.0");
        HomeData.Item go = new HomeData.Item(); go.kind = HomeData.LEAVE; go.at = 10 * H + 60000; go.title = "leave"; ArrayList<HomeData.Item> two = new ArrayList<HomeData.Item>(java.util.Arrays.asList(ev, go)); ArrayList<Apart.Line> ln = Apart.lines(two, 10 * H - 300000, 14);
        is("pulled apart: five minutes a line", ln.size() + " [" + ln.get(0).name + "] " + ln.get(1).name + " (" + ln.get(1).more + ") " + ln.get(13).name, "14 [] review (and 1 more) review ends");
        is("a route has the top to itself", NowPick.may("stage5", false, false, true, false) + " " + NowPick.may("cell", false, true, true, false) + " " + NowPick.may("chat", true, false, true, false), "false true false");
        is("in a meeting only those you marked", NowPick.may("chat", false, false, false, true) + " " + NowPick.may("chat", true, false, false, true) + " " + NowPick.may("chat", false, false, false, false) + " " + NowPick.may("stage5", false, false, false, true), "false true true true");
        is("the next event stays in sight", NowPick.most(10) + " " + NowPick.most(40) + " " + NowPick.most(-1), "1 2 2");
        is("a command or a question", Typed.mine("free") + " " + Typed.mine("slots | wa Alex") + " " + Typed.mine("focus?") + " " + Typed.mine("next to the river is a nice place"), "true true false false");
        System.out.println(fail == 0 ? "ThreadTest ok" : "ThreadTest " + fail + " failed"); if (fail > 0) System.exit(1);
    }
}
