package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Looper;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextClassifier;
import android.view.textclassifier.TextLinks;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a text names, by Android's own recognition (TextClassifier: on the phone, in many languages): an address, a number, a
 * flight, a mail address. It stands behind TN-HUD's own patterns (Seen, NoteExtract), which are quicker and also know codes and
 * times, but see only German and English streets. Android must not be asked on the main thread, so new notifications are read as
 * they come (seen) and what was found is kept; asked for on the main thread, a text not yet read has nothing. pick() is pure (NamedTest).
 */
final class Named {
    private Named() { }

    static final String PLACE = "address", PHONE = "phone", FLIGHT = "flight", MAIL = "email";   // TextClassifier.TYPE_*
    private static final float SURE = 0.5f;
    private static final int KEEP = 200;
    private static final Map<String, ArrayList<String[]>> known = new LinkedHashMap<String, ArrayList<String[]>>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ArrayList<String[]>> e) { return size() > KEEP; }
    };
    private static boolean reading, more;                          // more: something came while others were read

    /** the first of a kind in what was found ({kind, words}), or null; a phone number needs the digits of one (pure) */
    static String pick(ArrayList<String[]> hits, String kind) {
        for (String[] h : hits) if (h[0].equals(kind) && !(kind.equals(PHONE) && h[1].replaceAll("[^0-9]", "").length() < 6)) return h[1].replaceAll("\\s+", " ").trim();
        return null;
    }

    /** {kind, words} for all a text names, in its order */
    static ArrayList<String[]> in(Context c, String text) {
        ArrayList<String[]> got;
        synchronized (known) { got = known.get(text); }
        if (got != null) return got;
        got = new ArrayList<String[]>();
        if (Build.VERSION.SDK_INT < 28 || text.trim().length() < 6 || Looper.myLooper() == Looper.getMainLooper()) return got;
        try {
            TextClassifier tc = ((TextClassificationManager) c.getSystemService(Context.TEXT_CLASSIFICATION_SERVICE)).getTextClassifier();
            String s = text.substring(0, Math.min(text.length(), tc.getMaxGenerateLinksTextLength()));
            for (TextLinks.TextLink l : tc.generateLinks(new TextLinks.Request.Builder(s).build()).getLinks())
                if (l.getEntityCount() > 0 && l.getConfidenceScore(l.getEntity(0)) >= SURE) got.add(new String[]{l.getEntity(0), s.substring(l.getStart(), l.getEnd())});
        } catch (Throwable t) { Incidents.fail(c, "Android's text recognition", t); }
        synchronized (known) { known.put(text, got); }
        return got;
    }

    /** a notification's words as they are read here */
    static String words(int i) { return (Moments.str(Link.nTitle, i) + "\n" + Moments.str(Link.nText, i)).trim(); }

    /** every push from Link: the new notifications are read, one after another; secret ones never */
    static void seen(Context c0) {
        final Context c = c0.getApplicationContext(); final ArrayList<String> L = new ArrayList<String>();
        for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nClear.length && Link.nClear[i] && !(i < Link.nVis.length && Link.nVis[i] < 0)) L.add(words(i));
        synchronized (known) {
            for (int i = L.size() - 1; i >= 0; i--) if (known.containsKey(L.get(i))) L.remove(i);
            if (L.isEmpty()) return;
            if (reading) { more = true; return; }
            reading = true;
            more = false;
        }
        Bg.thread(new Runnable() { public void run() {
            try { for (String s : L) in(c, s); } finally { synchronized (known) { reading = false; } }
            boolean again; synchronized (known) { again = more; }
            if (again) seen(c);
        } }, "tnhud-named").start();
    }

    /** where a flight is now, or when it leaves */
    static Intent flight(String no) { return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode("flight " + no))); }
    static Intent mail(String to) { return new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to, "@"))); }
}
