package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Rag's parts that need no phone: how notes are cut, stored rows read, asking again recognised, the wiring in Ask */
public class RagSrcTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) throws Exception {
        ArrayList<RagIndex.Doc> d = new ArrayList<RagIndex.Doc>();
        Rag.chunk("---\ntags: [x]\n---\n# Dentist\nBraun, Hauptstr. 4\nBring [[Insurance|the card]].\n\n## Dates\n14 March 9:30\n", "Health/Dentist.md", 0, d);
        is("two sections", d.size(), 2);
        is("title has file and heading", d.get(1).title, "Dentist \u203a Dates");
        is("front matter skipped", d.get(0).text.contains("tags"), false);
        is("wikilink shows its label", d.get(0).text, "Braun, Hauptstr. 4 Bring the card.");
        is("row: epoch day becomes a date", Rag.row(new String[]{"", "Rent", "20800", "650"}).startsWith("Rent \u00b7 "), true);
        is("row: empty fields go", Rag.row(new String[]{"a", "", "b"}), "a \u00b7 b");
        is("rephrased", Rag.rephrased(RagIndex.tokens("when is the dentist appointment"), RagIndex.tokens("dentist appointment date")), true);
        is("not rephrased", Rag.rephrased(RagIndex.tokens("when is the dentist appointment"), RagIndex.tokens("what is on my shopping list")), false);
        is("age today", Rag.age(1000, 1000), ", today");
        is("age past", Rag.age(1000, 1000 + 3 * 86400000L), ", 3 d ago");
        String ask = src("AskAct"), all = ask + src("AskView") + src("AskDo");
        is("Ask puts snippets in the answer path", ask.contains("Rag.context(AskAct.this, q, false)"), true);
        is("Ask puts snippets in the data path", ask.contains("Rag.context(AskAct.this, q, true)"), true);
        is("Ask learns from copy, web and the chips", all.split("Rag\\.feedback\\((?:AskAct\\.this|talk)").length - 1 >= 6, true);
        is("every source has a label and a unique id", uniq(), true);
        if (fail > 0) { System.out.println(fail + " failed"); System.exit(1); }
        System.out.println("RagSrcTest ok");
    }
    static String src(String f) throws Exception { return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/com/tokyonight/hud/live/" + f + ".java")), "UTF-8"); }
    static boolean uniq() {
        java.util.HashSet<String> s = new java.util.HashSet<String>();
        for (Rag.Source x : Rag.SOURCES) if (!s.add(x.id()) || x.label().isEmpty()) return false;
        return Rag.SOURCES.size() >= 15;
    }
}
