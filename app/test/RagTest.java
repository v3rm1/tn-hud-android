package com.tokyonight.hud.live;

import java.util.*;

/** Ask's retrieval: ranking, German and English words, the thin-out, and what it learns (pure Java) */
public class RagTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } else System.out.println("ok   " + what); }
    static void yes(String what, boolean b) { is(what, b, true); }
    static RagIndex.Doc d(String src, String id, String title, String text, long when) { return new RagIndex.Doc(src, id, title, text, when); }

    public static void main(String[] a) {
        long now = 1_800_000_000_000L, day = 86400000L;
        is("stem walking/walks/walked", RagIndex.stem("walking") + "," + RagIndex.stem("walks") + "," + RagIndex.stem("walked"), "walk,walk,walk");
        is("stem running", RagIndex.stem("running"), "run");
        is("umlauts fold", RagIndex.tokens("Käse und Brötchen für Müller").toString(), "[kase, brotch, mull]");
        is("stop words go", RagIndex.tokens("what did the doctor say about my knee").toString(), "[doctor, say, knee]");

        RagIndex ix = new RagIndex();
        ix.add(d("tasks", "t1", "Call the bank about the card", "due Tuesday", now + 2 * day));
        ix.add(d("tasks", "t2", "Buy birthday present for Anna", "", now + 9 * day));
        ix.add(d("notes", "n1", "Dentist", "Appointment moved to 14 March, Dr Braun, bring the insurance card", now - 40 * day));
        ix.add(d("notif", "x1", "Anna", "see you at the climbing gym at 7", now - 1 * day));
        ix.add(d("music", "m1", "Kind of Blue", "Miles Davis: So What, Blue in Green, Freddie Freeloader", 0));
        ix.add(d("vault", "v1", "Sourdough", "Feed the starter twice a day; 80 % hydration; bake at 240 C", 0));
        ix.add(d("notes", "n2", "Zahnarzt", "Termin beim Zahnarzt am Montag, Karte mitnehmen", now - 2 * day));
        for (int i = 0; i < 30; i++) ix.add(d("notif", "f" + i, "News " + i, "headline about weather and markets number " + i, now - i * day));

        ArrayList<RagIndex.Hit> h = ix.search("when is my dentist appointment", 3, null, now);
        is("dentist: the note first", h.get(0).doc.id, "n1");
        yes("dentist: confident", h.get(0).conf > 0.3);
        h = ix.search("what is on the bank card", 3, null, now);
        is("bank: the task first", h.get(0).doc.id, "t1");
        h = ix.search("who plays on Kind of Blue", 3, null, now);
        is("album found", h.get(0).doc.id, "m1");
        h = ix.search("how often do I feed the sourdough starter", 2, null, now);
        is("vault found", h.get(0).doc.id, "v1");
        h = ix.search("zahnarzt termin", 3, null, now);
        is("german note first", h.get(0).doc.id, "n2");
        h = ix.search("why is the sky blue", 3, null, now);
        yes("general question: nothing confident (" + (h.isEmpty() ? 0 : h.get(0).conf) + ")", h.isEmpty() || h.get(0).conf < 0.30);
        h = ix.search("walks with Anna", 3, null, now);
        is("title match counts double: Anna in the notification or the task", h.get(0).doc.title, "Anna");

        // near copies are thinned
        RagIndex cp = new RagIndex();
        for (int i = 0; i < 6; i++) cp.add(d("notif", "c" + i, "Parcel", "your parcel from Amazon arrives today", now));
        cp.add(d("tasks", "c9", "Parcel pickup", "collect the parcel from the post office", now));
        h = cp.search("parcel", 5, null, now);
        is("six copies become one, plus the task", h.size(), 2);

        // learning: a weight moves a source up
        RagLearn L = new RagLearn();
        ArrayList<String> qt = RagIndex.tokens("dentist appointment");
        HashMap<String, List<String>> ex = new HashMap<String, List<String>>();
        ex.put("notes", ix.distinctive(ix.docs.get(2), 4));
        for (int i = 0; i < 8; i++) L.feedback(qt, ex, 0, true);
        yes("source weight up after right answers: " + L.weight("notes"), L.weight("notes") > 1.2 && L.weight("notes") <= 2);
        yes("the bar fell: " + L.bar, L.bar < 0.30f && L.bar >= 0.18f);
        for (int i = 0; i < 20; i++) L.feedback(qt, ex, -1, false);
        yes("weight down again, never below 0.4: " + L.weight("notes"), L.weight("notes") >= 0.4f && L.weight("notes") < 1.0f);
        yes("the bar rose: " + L.bar, L.bar > 0.3f && L.bar <= 0.6f);

        // learning: a word that stood out becomes a way in (Apotheke for pharmacy)
        RagIndex px = new RagIndex();
        px.add(d("notes", "p1", "Apotheke", "Ibuprofen und Pflaster holen, Apotheke am Bismarckplatz", now));
        px.add(d("notes", "p2", "Bahn", "Zug nach Mannheim um 8", now));
        yes("before: pharmacy finds nothing", px.search("pharmacy", 3, null, now).isEmpty());
        RagLearn P = new RagLearn();
        HashMap<String, List<String>> ex2 = new HashMap<String, List<String>>();
        ex2.put("notes", px.distinctive(px.docs.get(0), 5));
        for (int i = 0; i < 3; i++) P.feedback(RagIndex.tokens("pharmacy"), ex2, 0, true);
        h = px.search("pharmacy", 3, P, now);
        yes("after: pharmacy finds the Apotheke note", !h.isEmpty() && h.get(0).doc.id.equals("p1"));

        // save and load keep everything
        RagLearn R = RagLearn.load(P.save());
        is("round trip: bar", R.bar, P.bar);
        is("round trip: expansions", R.expansions("pharmaci").size() + R.expansions(RagIndex.tokens("pharmacy").get(0)).size(), P.expansions(RagIndex.tokens("pharmacy").get(0)).size() * 1 + R.expansions("pharmaci").size());
        is("round trip: weight", R.weight("notes"), P.weight("notes"));
        is("load survives junk", RagLearn.load("x\ny\t\nw\tq\tnope\nc\t9\n").bar, 0.30f);

        // efficiency: k shrinks when the right one is always first, refresh follows usefulness
        RagLearn K = new RagLearn();
        is("k starts at 5", K.k(), 5);
        for (int i = 0; i < 10; i++) K.feedback(qt, ex, 0, true);
        yes("k shrinks to " + K.k(), K.k() <= 3);
        for (int i = 0; i < 6; i++) K.usage("quiet")[0]++;
        is("an unused source is refreshed less often", K.ttl("quiet", 60000L), 240000L);
        for (int i = 0; i < 8; i++) K.usage("good")[0]++;
        K.usage("good")[1] = 7; K.usage("good")[2] = 1;
        is("a mostly right one more often", K.ttl("good", 60000L), 30000L);
        if (fail > 0) { System.out.println(fail + " failed"); System.exit(1); }
        System.out.println("RagTest ok");
    }
}
