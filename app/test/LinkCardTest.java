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
        System.out.println(fail == 0 ? "LinkCardTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
