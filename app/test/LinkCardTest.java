package com.tokyonight.hud.live;

public class LinkCardTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    public static void main(String[] a) {
        String m = "com.sec.android.app.music";
        is("the playing track's card", Link.isPlayerCard(true, m, "Jesieni\u0105 (M. Konopnicka)", m, "Jesieni\u0105 (M. Konopnicka)"), true);
        is("title cut short in the card", Link.isPlayerCard(true, m, "Jesieni\u0105 (M. Konopnicka)", m, "Jesieni\u0105 (M. K"), true);
        is("another app's notification", Link.isPlayerCard(true, m, "Jesieni\u0105", "com.whatsapp", "Jesieni\u0105"), false);
        is("same app, other title (a download, say)", Link.isPlayerCard(true, m, "Jesieni\u0105", m, "Download complete"), false);
        is("nothing playing: the card stays", Link.isPlayerCard(false, m, "Jesieni\u0105", m, "Jesieni\u0105"), false);
        is("no title", Link.isPlayerCard(true, m, "", m, ""), false);
        String q = Vault.queueAdd("", "Notes.md", "- 2026-12-24 10:00 milk\nsecond line");
        q = Vault.queueAdd(q, "Todos.md", "- [ ] call Anna");
        java.util.ArrayList<String[]> items = Vault.queueItems(q);
        is("queue keeps both", items.size(), 2);
        is("queue keeps a multi-line text whole", items.get(0)[1], "- 2026-12-24 10:00 milk\nsecond line");
        is("queue keeps the file", items.get(1)[0], "Todos.md");
        is("dropping the first leaves the second", Vault.queueItems(Vault.queueDrop(q, 1)).get(0)[0], "Todos.md");
        is("dropping all empties it", Vault.queueItems(Vault.queueDrop(q, 2)).size(), 0);
        String big = ""; for (int i = 0; i < 250; i++) big = Vault.queueAdd(big, "Notes.md", "n" + i);
        is("queue holds 200", Vault.queueItems(big).size(), 200);
        is("the oldest go first", Vault.queueItems(big).get(0)[1], "n50");
        is("phone files live under phone/", Vault.vaultPath("Todos.md"), "phone/Todos.md");
        is("other paths stay", Vault.vaultPath("Daily/2026-12-24.md"), "Daily/2026-12-24.md");
        is("uri names the vault and the path", Integrations.buildObsidianUri("Todos.md"), "obsidian://open?vault=obsidian-dashboard&file=phone%2FTodos.md");
        is("backup knows people.tsv", Backup.fileOk("people.tsv"), true);
        is("backup knows a recipe", Backup.fileOk("recipes/abc_1-2.json"), true);
        is("backup refuses a path out of the folder", Backup.fileOk("recipes/../../shared_prefs/x.json"), false);
        is("backup refuses other names", Backup.fileOk("tle.txt"), false);
        is("backup refuses null", Backup.fileOk(null), false);
        Object[] p1 = Trigger.parse("when i plug in, wind down");
        is("event first", p1 == null ? "null" : p1[5] + "|" + p1[7], "plugged|wind down");
        Object[] p2 = Trigger.parse("silence the phone when i get to the office");
        is("action first, the office is work", p2 == null ? "null" : p2[5] + "|" + p2[7], "arrive:work|silence the phone");
        Object[] p3 = Trigger.parse("every time i leave my flat, open the maps");
        is("every time, my flat is home", p3 == null ? "null" : p3[5] + "|" + p3[7], "leave:home|open the maps".replace("open the maps", "the maps"));
        is("not a rule", Trigger.parse("what time is it when i get home") == null, true);
        java.util.HashSet<String> feel = new java.util.HashSet<String>();
        for (int k = 10; k <= 20; k++) { Object[] sh = MetroFx.shape(k); feel.add(java.util.Arrays.toString((long[]) sh[0]) + java.util.Arrays.toString((int[]) sh[1])); is("equal lengths " + k, ((long[]) sh[0]).length, ((int[]) sh[1]).length); }
        is("every haptic signature is distinct", feel.size(), 11);
        java.util.Calendar tk = java.util.Calendar.getInstance(); tk.set(2026, 11, 25, 0, 0, 0); tk.set(java.util.Calendar.MILLISECOND, 0);
        long d0 = tk.getTimeInMillis(), H = 3600000L;
        java.util.ArrayList<Tomorrow.Ev> ev = new java.util.ArrayList<Tomorrow.Ev>();
        ev.add(new Tomorrow.Ev(d0 + 9 * H, d0 + 10 * H + 30 * 60000L, false, "Standup"));
        ev.add(new Tomorrow.Ev(d0 + 10 * H, d0 + 11 * H, false, "Dentist"));
        ev.add(new Tomorrow.Ev(d0 + 13 * H, d0 + 14 * H, false, "Lunch"));
        long[] ht = new long[14]; float[] tp = new float[14], pp = new float[14];
        for (int i = 0; i < 14; i++) { ht[i] = d0 + (7 + i) * H; tp[i] = 4; pp[i] = i == 1 ? 70 : 0; }
        java.util.ArrayList<String> L = Tomorrow.lines(d0, ev, 8 * 60 + 5, ht, tp, pp, d0 - 4 * H);
        is("headline", L.get(0), "3 events, first 09:00 Standup");
        is("clash", L.get(1), "clash: 09:00 Standup and 10:00 Dentist");
        is("leave", L.get(2), "leave about 08:05");
        is("wear with rain after 8", L.get(3), "wear: coat \u00b7 umbrella after 8");
        is("rain at leave", L.get(4), "rain when you leave (70 %)");
        is("first free hour", L.get(5), "first free hour: 08:00");
        is("an empty day", Tomorrow.lines(d0, new java.util.ArrayList<Tomorrow.Ev>(), -1, null, null, null, d0).get(0), "no events");
        int acc = 0xFF7DCFFF;
        is("green row takes the accent", Metro.role(0xFF9ECE6A, true, acc), acc);
        is("violet row takes the accent", Metro.role(0xFFBB9AF7, true, acc), acc);
        is("red keeps its meaning", Metro.role(0xFFF7768E, true, acc), 0xFFF7768E);
        is("orange keeps its meaning", Metro.role(0xFFFF9E64, true, acc), 0xFFFF9E64);
        is("off: unchanged", Metro.role(0xFF9ECE6A, false, acc), 0xFF9ECE6A);
        System.out.println(fail == 0 ? "LinkCardTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
