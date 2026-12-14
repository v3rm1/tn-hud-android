package com.tokyonight.hud.live;

/** Brain.quickParse and Brain.topics: requests sorted without the model */
public class AskRouteTest {
    static int fail;
    static void eq(String said, String want) {
        Object[] r = Brain.quickParse(said);
        String got = r == null ? "null" : java.util.Arrays.toString(r);
        if (!got.equals(want)) { fail++; System.out.println("FAIL " + said + ": " + got + " (want " + want + ")"); }
    }
    public static void main(String[] a) {
        eq("What's the weather", "[intent, data]");
        eq("will it rain today?", "[intent, data]");
        eq("how much battery is left", "[intent, data]");
        eq("is the ISS visible tonight", "[intent, data]");
        eq("how did I sleep", "[intent, data]");
        eq("timer 10 min", "[intent, timer, minutes, 10]");
        eq("set a timer for 2 hours", "[intent, timer, minutes, 120]");
        eq("25 minute timer", "[intent, timer, minutes, 25]");
        eq("alarm 7:30", "[intent, alarm, hour, 7, minute, 30]");
        eq("set an alarm for 6 pm", "[intent, alarm, hour, 18, minute, 0]");
        eq("wake me up at 12am", "[intent, alarm, hour, 0, minute, 0]");
        eq("Pause.", "[intent, media, media, pause]");
        eq("next song", "[intent, media, media, next]");
        eq("open komoot", "[intent, open, app, komoot]");
        eq("call Anna", "[intent, call, person, anna]");
        eq("navigate home", "[intent, navigate, location, home]");
        eq("directions to Mannheim Hbf", "[intent, navigate, location, mannheim hbf]");
        eq("add milk and eggs to my shopping list", "[intent, shop, text, milk and eggs]");
        eq("buy coffee", "[intent, shop, text, coffee]");
        eq("volume 40", "[intent, level, control, volume, level, 40]");
        eq("set brightness to 70%", "[intent, level, control, brightness, level, 70]");
        eq("read my messages", "[intent, read]");
        eq("play something calm", "[intent, music, text, something calm]");
        eq("open a timer for 5 minutes", "null");
        eq("what can you do", "[intent, help]");                      // the registry's summary (Actions)
        eq("show yesterday", "[intent, show, day, -1]");
        eq("go to tomorrow", "[intent, show, day, 1]");
        eq("show me 3 days ago", "[intent, show, day, -3]");
        eq("show the day in two days", "[intent, show, day, 2]");
        eq("go back two days", "[intent, show, day, -2]");
        eq("show the day i walked the most", "[intent, show, how, most]");
        eq("show my longest walk this week", "[intent, show, how, most]");
        eq("open yesterday", "[intent, show, day, -1]");
        eq("when i plug in, wind down", "[intent, trigger, how, add, event, plugged, act, wind down]");
        eq("when my buds connect: morning radio", "[intent, trigger, how, add, event, bt:buds, act, morning radio]");
        eq("whenever i arrive at home, bedside", "[intent, trigger, how, add, event, arrive:home, act, bedside]");
        eq("when i leave work then show the map", "[intent, trigger, how, add, event, leave:work, act, the map]");
        eq("triggers", "[intent, trigger, how, list]");
        eq("remove trigger 2", "[intent, trigger, how, remove, n, 2]");
        eq("analyse my music", "[intent, keylib, how, start]");
        eq("what mixes with this?", "[intent, keylib, how, mix]");
        eq("headphone eq on", "[intent, heq, how, on]");
        eq("eq status", "[intent, heq, how, status]");
        eq("block spotify's network", "[intent, netcut, how, block, app, spotify]");
        eq("cut off instagram", "[intent, netcut, how, block, app, instagram]");
        eq("unblock instagram", "[intent, netcut, how, unblock, app, instagram]");
        eq("blocked apps", "[intent, netcut, how, list]");
        eq("when i arrive at work, block instagram", "[intent, trigger, how, add, event, arrive:work, act, block instagram]");
        eq("big text", "[intent, display, profile, big]");
        eq("calm", "[intent, display, profile, calm]");
        eq("normal text", "[intent, display, profile, normal]");
        eq("when i leave home, big text", "[intent, trigger, how, add, event, leave:home, act, big text]");
        eq("search notifications for dentist", "[intent, notelog, how, search, q, dentist]");
        eq("forget notification history", "[intent, notelog, how, forget]");
        eq("grayscale", "[intent, display, profile, gray]");
        eq("dark mode", "[intent, display, profile, dark]");
        eq("full colour", "[intent, display, profile, colour]");
        eq("when i open kindle, big text", "[intent, trigger, how, add, event, app?:kindle, act, big text]");
        eq("when i close kindle, normal text", "[intent, trigger, how, add, event, appoff?:kindle, act, normal text]");
        eq("self test", "[intent, selftest]");
        eq("what works on this phone", "[intent, selftest]");
        eq("what did i write about the sourdough starter", "[intent, notes, q, the sourdough starter]");
        eq("search my notes for dentist", "[intent, notes, q, dentist]");
        eq("walk mix", "[intent, keylib, how, walk]");
        eq("a mix for my pace", "[intent, keylib, how, walk]");
        eq("dinner mix", "[intent, keylib, how, dinner]");
        eq("a mix that ends when dinner is ready", "[intent, keylib, how, dinner]");
        eq("setlist", "[intent, keylib, how, setlist, n, 12]");
        eq("build a setlist of 8 tracks", "[intent, keylib, how, setlist, n, 8]");
        eq("when i leave home, walk mix", "[intent, trigger, how, add, event, leave:home, act, walk mix]");
        eq("record macro bedtime", "[intent, macro, how, record, name, bedtime]");
        eq("stop recording", "[intent, macro, how, stop]");
        eq("run macro bedtime", "[intent, macro, how, run, name, bedtime]");
        eq("macros", "[intent, macro, how, list]");
        eq("delete macro bedtime", "[intent, macro, how, delete, name, bedtime]");
        eq("when i plug in, run macro bedtime", "[intent, trigger, how, add, event, plugged, act, macro bedtime]");
        eq("typing report", "[intent, typing]");
        eq("how fast do i type", "[intent, typing]");
        eq("open peak finder", "[intent, open, app, peak finder]");
        eq("make a shopping list for lasagne", "[intent, shop, dish, lasagne]");
        eq("what's on my shopping list", "[intent, data]");
        eq("deep work", "[intent, mode, mode, DEEP WORK]");
        eq("mode off", "[intent, mode, mode, OFF]");
        eq("doctor", "[intent, sysop, op, doctor]");
        eq("60 hz", "[intent, sysop, op, hz60]");
        eq("80% charge guard on", "[intent, sysop, op, guard_on]");
        eq("paper 2401.12345", "[intent, paper, q, 2401.12345]");
        eq("export snapshot", "[intent, snapshot, how, export]");
        eq("jot check battery temps", "[intent, jot, text, check battery temps]");
        eq("db Mannheim", "[intent, rail, q, mannheim]");
        eq("x-t50 recipes", "[intent, photo, how, recipes]");
        eq("recipe carbonara", "[intent, cook, q, carbonara]");
        eq("daily brief", "[intent, brief]");
        eq("lock down social media", "[intent, privacy, how, kill]");
        eq("restore social apps", "[intent, privacy, how, restore]");
        eq("privacy audit", "[intent, privacy, how, audit]");
        eq("allow instagram camera for 10 min", "[intent, privacy, how, grant, app, instagram, op, camera, minutes, 10]");
        eq("strip instagram", "[intent, privacy, how, lock, app, instagram]");
        eq("turn off targeted ads", "[intent, adshield, on, true, dns, ]");
        eq("ad shield mullvad", "[intent, adshield, on, true, dns, base.dns.mullvad.net]");
        eq("ad shield off", "[intent, adshield, on, false]");
        eq("summarise this screen", "[intent, screen, q, summarise this screen]");
        eq("pilot tap settings", "[intent, pilot, q, tap settings]");
        eq("triage inbox", "[intent, triage]");
        eq("why is my battery draining", "[intent, diagnose, kind, battery]");
        eq("summarise clipboard", "[intent, clip, q, summarise clipboard]");
        eq("vault MARL reward", "[intent, vault, q, marl reward]");
        eq("rag x-t50 portra", "[intent, vault, q, x-t50 portra]");
        eq("gemma memory", "[intent, memory, how, status]");
        eq("remember that my coffee grinder is set to 18", "[intent, memory, how, save, text, my coffee grinder is set to 18]");
        eq("x-t50 stats", "[intent, exif, q, x-t50 stats]");
        eq("open obsidian daily", "[intent, deep, q, obsidian daily]");
        eq("automate when i close instagram, social kill switch", "[intent, routine, q, when i close instagram, social kill switch]");
                // left to the model
        eq("remind me to bring an umbrella", "null");
        eq("turn on battery saver", "null");
        eq("what's on tomorrow", "null");
        eq("when is the next bus", "null");
        eq("alarm 25:00", "null");
        eq("why is the sky blue", "null");
        int t = Brain.topics("will it rain");
        if (t != Brain.WX) { fail++; System.out.println("FAIL topics rain " + t); }
        if (Brain.topics("tell me a joke") != Brain.ALL) { fail++; System.out.println("FAIL topics joke"); }
        System.out.println(fail == 0 ? "ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
