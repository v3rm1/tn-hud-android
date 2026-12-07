package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The shopping list sent to someone (Kitchen › GROCERIES › SEND), in the app you use with them (Plan.compose). For
 * 3 days their messages (TN-HUD Link) are read for what they got: "got milk and eggs", "hab alles", "couldn't get
 * eggs, rest is done". Those things leave the list for the pantry, marked as theirs, with a note.
 *
 *   clauses   split at . ; ! ? and "but"/"aber"; a clause with no, not, couldn't, kein, nicht, sold out … names what
 *             they didn't get, one with got, bought, have, done, gekauft, besorgt, hab … what they did; "everything",
 *             "all", "alles", "rest" stand for the whole list (less what they didn't get).
 *   prefs      slWho, slAt, slSeen (message keys read).
 */
final class SharedList {
    private SharedList() { }
    static final int NOTE_ID = 4834;
    static final Pattern NEG = Pattern.compile("(?i)\\b(no|not|couldn'?t|could not|didn'?t|none|sold out|out of|kein|keine|keinen|nicht|ausverkauft|gab es nicht|gab's nicht)\\b");
    static final Pattern POS = Pattern.compile("(?i)\\b(got|get it|bought|have|picked up|grabbed|done|gekauft|besorgt|geholt|hab|habe|erledigt|mitgebracht|dabei)\\b");
    static final Pattern ALL = Pattern.compile("(?i)\\b(everything|all of it|all|the rest|rest|alles|den rest|komplett)\\b");

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static String text(ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder("Could you pick these up? ");
        for (int i = 0; i < L.size(); i++) { if (i > 0) b.append(", "); b.append(L.get(i)[0]); }
        return b.append('.').toString();
    }

    static void sent(Context c, String who) {
        sp(c).edit().putString("slWho", who).putLong("slAt", System.currentTimeMillis()).putString("slSeen", "").apply();
    }

    /** what a reply says they got, of the list's items */
    static ArrayList<String> got(String msg, ArrayList<String> items) {
        HashSet<String> yes = new HashSet<String>(), no = new HashSet<String>();
        boolean all = false;
        for (String clause : msg.split("[.;!?\\n]+|\\bbut\\b|\\baber\\b")) {
            String cl = " " + clause.toLowerCase(Locale.ROOT) + " ";
            boolean neg = NEG.matcher(cl).find(), pos = POS.matcher(cl).find();
            ArrayList<String> named = new ArrayList<String>();
            for (String it : items) {
                String k = Pantry.norm(Recipe.item(it));
                if (!k.isEmpty() && Pantry.overlaps(k, Pantry.norm(cl))) named.add(it);
            }
            if (neg) no.addAll(named);
            else if (pos || (!named.isEmpty() && !yes.isEmpty())) {       // "Got milk. Eggs too."
                yes.addAll(named);
                if (pos && ALL.matcher(cl).find()) all = true;
            }
        }
        ArrayList<String> out = new ArrayList<String>();
        for (String it : items) if ((all || yes.contains(it)) && !no.contains(it)) out.add(it);
        return out;
    }

    /** LinkRx: their new messages */
    static void seen(Context c) {
        SharedPreferences p = sp(c);
        String who = p.getString("slWho", "");
        if (who.isEmpty() || System.currentTimeMillis() - p.getLong("slAt", 0) > 3 * 86400000L) return;
        String first = who.split(" ")[0].toLowerCase(Locale.ROOT);
        String seenKeys = p.getString("slSeen", "");
        StringBuilder seenNew = new StringBuilder(seenKeys);
        for (int k = 0; k < Link.nTitle.length && k < Link.nText.length && k < Link.nKey.length; k++) {
            String t = Link.nTitle[k] == null ? "" : Link.nTitle[k].toLowerCase(Locale.ROOT);
            if (!t.contains(first)) continue;
            String sig = Link.nKey[k] + "|" + (Link.nText[k] == null ? "" : Link.nText[k].hashCode());
            if (seenKeys.contains(sig)) continue;
            seenNew.append(sig).append('\n');
            ArrayList<String> items = new ArrayList<String>();
            for (String[] f : Shopping.list(c)) items.add(f[0]);
            if (items.isEmpty()) continue;
            ArrayList<String> G = got(Link.nText[k] == null ? "" : Link.nText[k], items);
            if (G.isEmpty()) continue;
            for (String it : G) Pantry.ticked(c, it, who);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < G.size(); i++) { if (i > 0) b.append(", "); b.append(G.get(i)); }
            int left = Shopping.list(c).size();
            Alerts.notify(c, NOTE_ID, who.split(" ")[0] + " got " + b, left == 0 ? "The list is done" : left + (left == 1 ? " thing" : " things") + " still on the list",
                    new android.content.Intent(c, KitchenAct.class).putExtra("page", "groceries"));
        }
        String s = seenNew.toString();
        if (s.length() > 4000) s = s.substring(s.length() - 4000);
        p.edit().putString("slSeen", s).apply();
    }
}
