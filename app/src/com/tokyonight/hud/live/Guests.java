package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Guest notes, kept in each person's dossier (AT THE TABLE): what they eat (anything, vegetarian, vegan,
 * pescetarian), allergies and dislikes in their own words, and what you cooked for them (the dinner countdown records
 * it when it starts). The dinner page lists the guests and flags each dish that clashes.
 *
 *   clash     a dish's ingredients against the diet's word lists (meat and fish words; for vegan also dairy, eggs,
 *             honey, gelatine), and against each allergy or dislike, its own words plus the usual names behind the
 *             common allergens (nuts: walnut, hazelnut, almond, Mandel …; gluten: flour, Mehl, pasta, bread …).
 *   prefs     gsDiet_<key> (0..3), gsAllergy_<key>, gsDislike_<key>, gsCooked_<key> ("ms \t dish" lines); dnGuests2:
 *             the dinner's guests, "key \t name" lines.
 */
final class Guests {
    private Guests() { }
    static final String[] DIETS = {"Eats anything", "Vegetarian", "Vegan", "Pescetarian"};

    static final String MEAT = "chicken|hähnchen|huhn|beef|rind|pork|schwein|bacon|speck|ham|schinken|lamb|lamm|mince|hackfleisch|sausage|wurst|würstchen|chorizo|salami|pancetta|prosciutto|turkey|pute|duck|ente|veal|kalb|steak|meat|fleisch|gelatine|gelatin|anchov|sardell|lard|schmalz|broth|brühe|stock|fond";
    static final String FISH = "fish|fisch|salmon|lachs|tuna|thunfisch|cod|kabeljau|shrimp|prawn|garnele|crab|krabbe|mussel|muschel|squid|tintenfisch|anchov|sardell|fish sauce|fischsauce|oyster sauce|austernsauce";
    static final String ANIMAL = "milk|milch|butter|cream|sahne|cheese|käse|parmesan|mozzarella|feta|ricotta|quark|joghurt|yoghurt|yogurt|egg|eier|ei |honey|honig|ghee|crème|creme|schmand|mascarpone|buttermilk|buttermilch";
    static final String[][] ALLERGENS = {
            {"nut", "walnut|walnuss|hazelnut|haselnuss|almond|mandel|cashew|pecan|pistachio|pistazie|macadamia|nuss|nüsse|nuts|praline|marzipan|nutella"},
            {"peanut", "peanut|erdnuss"},
            {"gluten", "flour|mehl|wheat|weizen|dinkel|spelt|barley|gerste|rye|roggen|bread|brot|pasta|nudel|spaghetti|couscous|bulgur|semmelbrösel|breadcrumb|panko|soy sauce|sojasauce|beer|bier"},
            {"lactose", "milk|milch|cream|sahne|cheese|käse|butter|joghurt|yoghurt|yogurt|quark|mascarpone|ricotta|parmesan|mozzarella"},
            {"dairy", "milk|milch|cream|sahne|cheese|käse|butter|joghurt|yoghurt|yogurt|quark|mascarpone|ricotta|parmesan|mozzarella"},
            {"egg", "egg|eier|ei |mayonnaise|mayo"},
            {"shellfish", "shrimp|prawn|garnele|crab|krabbe|lobster|hummer|mussel|muschel|oyster|auster|scallop|jakobsmuschel"},
            {"soy", "soy|soja|tofu|edamame|miso|tempeh"},
            {"sesame", "sesame|sesam|tahini|tahin"},
            {"fish", FISH},
            {"celery", "celery|sellerie"},
            {"mustard", "mustard|senf"},
    };

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static int diet(Context c, String key) { return sp(c).getInt("gsDiet_" + key, 0); }
    static String allergy(Context c, String key) { return sp(c).getString("gsAllergy_" + key, ""); }
    static String dislike(Context c, String key) { return sp(c).getString("gsDislike_" + key, ""); }

    static boolean any(String text, String words) {
        String t = " " + text.toLowerCase(Locale.ROOT) + " ";
        for (String w : words.split("\\|")) if (t.contains(w)) return true;
        return false;
    }

    /** words a free-text allergy or dislike list stands for: its own, and the names behind a known allergen */
    static ArrayList<String> words(String list) {
        ArrayList<String> out = new ArrayList<String>();
        for (String part : list.toLowerCase(Locale.ROOT).split("[,;/\\n]|\\band\\b|\\bund\\b")) {
            String p = part.trim().replaceAll("^(no|kein|keine)\\s+", "");
            if (p.length() < 3) continue;
            out.add(p);
            for (String[] a : ALLERGENS) if (p.contains(a[0]) || a[0].contains(p.replaceAll("s$", ""))) for (String w : a[1].split("\\|")) out.add(w);
        }
        return out;
    }

    /** what in a dish clashes with a guest: {reason} strings, empty when fine */
    static ArrayList<String> clash(Recipe r, int diet, String allergy, String dislike) {
        ArrayList<String> out = new ArrayList<String>();
        StringBuilder all = new StringBuilder();
        for (String i : r.ingredients) all.append(' ').append(i);
        String a = all.toString();
        if (diet >= 1 && diet != 3 && any(a, MEAT)) out.add("meat");
        if ((diet == 1 || diet == 2) && any(a, FISH)) out.add("fish");
        if (diet == 3 && any(a, MEAT.replace("|anchov|sardell", ""))) out.add("meat");
        if (diet == 2 && any(a, ANIMAL)) out.add("dairy, eggs or honey");
        for (String[] k : new String[][]{{allergy, "allergy: "}, {dislike, "doesn't like "}}) {
            if (k[0].trim().isEmpty()) continue;
            for (String ing : r.ingredients) {
                for (String w : words(k[0])) if ((" " + ing.toLowerCase(Locale.ROOT) + " ").contains(w)) {
                    String hit = k[1] + Recipe.item(ing);
                    if (!out.contains(hit)) out.add(hit);
                    break;
                }
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- the dinner's guests
    /** {key, name} */
    static ArrayList<String[]> dinner(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("dnGuests2", "").split("\n")) { String[] f = ln.split("\t", -1); if (f.length >= 2 && !f[0].isEmpty()) L.add(f); }
        return L;
    }

    static void setDinner(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\n');
        sp(c).edit().putString("dnGuests2", b.toString()).apply();
    }

    static void addGuest(Context c, String key, String name) {
        ArrayList<String[]> L = dinner(c);
        for (String[] f : L) if (f[0].equals(key)) return;
        L.add(new String[]{key, name});
        setDinner(c, L);
    }

    static void removeGuest(Context c, String key) {
        ArrayList<String[]> L = dinner(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(key)) L.remove(i);
        setDinner(c, L);
    }

    /** the dinner started: each guest gets its dishes in their log */
    static void cooked(Context c, ArrayList<Recipe> dishes) {
        long now = System.currentTimeMillis();
        SharedPreferences.Editor e = sp(c).edit();
        for (String[] g : dinner(c)) {
            StringBuilder b = new StringBuilder(sp(c).getString("gsCooked_" + g[0], ""));
            for (Recipe r : dishes) b.append(now).append('\t').append(r.name.replace('\t', ' ')).append('\n');
            String s = b.toString();
            if (s.length() > 3000) s = s.substring(s.indexOf('\n', s.length() - 3000) + 1);
            e.putString("gsCooked_" + g[0], s);
        }
        e.apply();
    }

    /** {ms, dish}, the latest first */
    static ArrayList<String[]> cookedFor(Context c, String key) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("gsCooked_" + key, "").split("\n")) { String[] f = ln.split("\t", -1); if (f.length >= 2) L.add(0, f); }
        return L;
    }

    /** contacts behind a calendar event's attendees (by e-mail, else by name): {key, name} */
    static ArrayList<String[]> fromEvent(Context c, long t) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0 || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return out;
        android.database.Cursor q = null;
        try {
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, t - 2 * 3600000L); android.content.ContentUris.appendId(u, t + 2 * 3600000L);
            q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.EVENT_ID, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, null);
            long ev = -1;
            while (q != null && q.moveToNext()) if (q.getInt(1) == 0) { ev = q.getLong(0); break; }
            if (q != null) q.close();
            q = null;
            if (ev < 0) return out;
            q = c.getContentResolver().query(android.provider.CalendarContract.Attendees.CONTENT_URI,
                    new String[]{android.provider.CalendarContract.Attendees.ATTENDEE_EMAIL, android.provider.CalendarContract.Attendees.ATTENDEE_NAME},
                    android.provider.CalendarContract.Attendees.EVENT_ID + "=?", new String[]{String.valueOf(ev)}, null);
            while (q != null && q.moveToNext()) {
                String[] k = contact(c, q.getString(0), q.getString(1));
                if (k != null) out.add(k);
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        return out;
    }

    static String[] contact(Context c, String email, String name) {
        android.database.Cursor q = null;
        try {
            if (email != null && !email.isEmpty()) {
                q = c.getContentResolver().query(android.net.Uri.withAppendedPath(android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_LOOKUP_URI, android.net.Uri.encode(email)),
                        new String[]{android.provider.ContactsContract.Contacts.LOOKUP_KEY, android.provider.ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
                if (q != null && q.moveToFirst()) return new String[]{q.getString(0), q.getString(1)};
                if (q != null) q.close();
                q = null;
            }
            if (name != null && !name.isEmpty()) {
                q = c.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI, new String[]{android.provider.ContactsContract.Contacts.LOOKUP_KEY, android.provider.ContactsContract.Contacts.DISPLAY_NAME},
                        android.provider.ContactsContract.Contacts.DISPLAY_NAME + "=?", new String[]{name}, null);
                if (q != null && q.moveToFirst()) return new String[]{q.getString(0), q.getString(1)};
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        return null;
    }
}
