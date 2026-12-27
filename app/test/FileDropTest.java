package com.tokyonight.hud.live;

/** Files to the PC and other apps' plug-ins: what is asked for, and what stays with the text hand-off. */
public class FileDropTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static String of(String l) { FileDrop.Ask a = FileDrop.parse(l); return a == null ? "none" : a.kind + " " + a.n + (a.name == null ? "" : " " + a.name); }

    public static void main(String[] x) {
        is("a photo", of("Send the last photo to my PC."), "photo 1");
        is("a picture is a photo", of("send my latest picture to the laptop"), "photo 1");
        is("some", of("send the last 3 screenshots to my pc"), "screenshot 3");
        is("in words", of("send the last two videos to my mac"), "video 2");
        is("not without end", of("send the last 99 photos to my pc"), "photo 20");
        is("not none", of("send the last 0 photos to my pc"), "photo 1");
        is("a download", of("send the last file to my computer"), "download 1");
        is("by name", of("send file budget 2026 to my pc"), "named 1 budget 2026");
        is("the clipboard is text", of("send this to my pc"), "none");
        is("so are words", of("send buy cable to my pc"), "none");
        is("someone else", of("send the last photo to Mia"), "none");
        is("routes", Extra.route("send the last photo to my pc") + " " + Extra.route("send this to my pc") + " " + Extra.route("ntfy setup") + " " + Extra.route("add plug-in"), "FILES HANDOFF NTFY PLUG");
        for (String r : new String[]{"when i walk 5 km, tick read", "when ntfy backup says failed, tell me", "when i'm in bed before 23:00, tick sleep"}) is("a rule is no request", Extra.route(r), null);

        is("add", PlugIn.parse("Add plugin")[0], "add");
        is("run", PlugIn.parse("run plug in 2")[1], "2");
        is("a name", PlugIn.name("tick my habit read") + "|" + PlugIn.name("plug-in Check: Read") + "|" + PlugIn.name("torch"), "read|check: read|null");
        java.util.ArrayList<PlugIn.Plug> L = PlugIn.list("a\tp\tr\tCheck: Read more\t{}\nb\tp\tr\tCheck: Read\t{}\nbroken\n");
        is("kept", L.size() + PlugIn.lines(L), "2a\tp\tr\tCheck: Read more\t{}\nb\tp\tr\tCheck: Read\t{}\n");
        is("the exact one first", PlugIn.find(L, "read").key + PlugIn.find(L, "more").key + PlugIn.find(L, "run"), "banull");
        System.out.println(fails == 0 ? "FileDropTest ok" : "FileDropTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
