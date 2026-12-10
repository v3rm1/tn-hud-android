package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * Contact groups of TN-HUD's own (the system's contacts are never written): a group is a name, it exists while someone is in
 * it, and a person is in any number of them. Kept in pref dsGroups as {lookup key: [group, ...]}. Set from a dossier's GROUPS
 * row; the dialler's contacts tab filters by them.
 */
final class Groups {
    private Groups() { }

    private static org.json.JSONObject load(Context c) {
        try { return new org.json.JSONObject(Prefs.of(c).getString("dsGroups", "{}")); } catch (Exception e) { return new org.json.JSONObject(); }
    }

    /** a group name as stored: lower case, single spaces, no line breaks, at most 24 characters */
    static String clean(String s) {
        String t = s == null ? "" : s.replaceAll("\\s+", " ").trim().toLowerCase(java.util.Locale.getDefault());
        return t.length() > 24 ? t.substring(0, 24).trim() : t;
    }

    /** the groups this person is in */
    static ArrayList<String> of(Context c, String key) {
        ArrayList<String> out = new ArrayList<String>();
        if (key == null) return out;
        org.json.JSONArray a = load(c).optJSONArray(key);
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }

    static boolean has(Context c, String key, String group) { return of(c, key).contains(group); }

    /** every group that has someone in it, sorted */
    static ArrayList<String> all(Context c) {
        java.util.TreeSet<String> s = new java.util.TreeSet<String>();
        org.json.JSONObject o = load(c);
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) { org.json.JSONArray a = o.optJSONArray(it.next()); for (int i = 0; a != null && i < a.length(); i++) s.add(a.optString(i)); }
        return new ArrayList<String>(s);
    }

    /** the lookup keys of the people in a group */
    static ArrayList<String> members(Context c, String group) {
        ArrayList<String> out = new ArrayList<String>();
        org.json.JSONObject o = load(c);
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) { String k = it.next(); org.json.JSONArray a = o.optJSONArray(k); for (int i = 0; a != null && i < a.length(); i++) if (group.equals(a.optString(i))) { out.add(k); break; } }
        return out;
    }

    static void set(Context c, String key, String group, boolean on) {
        if (key == null || group.isEmpty()) return;
        org.json.JSONObject o = load(c);
        ArrayList<String> g = of(c, key);
        if (on && !g.contains(group)) g.add(group);
        if (!on) g.remove(group);
        try { if (g.isEmpty()) o.remove(key); else o.put(key, new org.json.JSONArray(g)); } catch (Exception ignored) { }
        Prefs.of(c).edit().putString("dsGroups", o.toString()).apply();
    }
}
