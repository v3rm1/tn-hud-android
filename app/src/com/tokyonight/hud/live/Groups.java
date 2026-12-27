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
        while (it.hasNext()) {
            String k = it.next();
            org.json.JSONArray a = o.optJSONArray(k);
            for (int i = 0; a != null && i < a.length(); i++) if (group.equals(a.optString(i))) { out.add(k); break; }
        }
        return out;
    }

    /** a group's members as {name, "3 D" since you were in touch, number, lookup key, "1" when overdue}: overdue first, then longest
     *  ago, nobody traced last (blocking: a worker thread). Calls and messages, People.touch. */
    static ArrayList<String[]> rows(Context c, String group) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        try {
            android.content.ContentResolver cr = c.getContentResolver();
            java.util.HashMap<Long, ArrayList<String>> nums = new java.util.HashMap<Long, ArrayList<String>>();
            java.util.HashMap<Long, String> names = new java.util.HashMap<Long, String>(), keys = new java.util.HashMap<Long, String>();
            for (String k : members(c, group)) {
                android.net.Uri cu = android.provider.ContactsContract.Contacts.lookupContact(cr, android.provider.ContactsContract.Contacts.getLookupUri(0, k));
                if (cu == null) continue;
                long id = android.content.ContentUris.parseId(cu);
                android.database.Cursor q = cr.query(cu, new String[]{android.provider.ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
                try { if (q != null && q.moveToFirst()) names.put(id, q.getString(0)); else continue; } finally { if (q != null) q.close(); }
                keys.put(id, k);
                ArrayList<String> ns = new ArrayList<String>();
                q = cr.query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                        android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{String.valueOf(id)}, null);
                try { while (q != null && q.moveToNext()) if (q.getString(0) != null) ns.add(q.getString(0)); } finally { if (q != null) q.close(); }
                nums.put(id, ns);
            }
            final java.util.HashMap<Long, int[]> tch = People.touch(c, nums, names);
            ArrayList<Long> ids = new ArrayList<Long>(names.keySet());
            java.util.Collections.sort(ids, new java.util.Comparator<Long>() { public int compare(Long a, Long b) {
                int[] x = tch.get(a), y = tch.get(b);
                if (x == null || y == null) return x == y ? 0 : x == null ? 1 : -1;
                boolean ox = People.overdue(x), oy = People.overdue(y);
                return ox != oy ? (ox ? -1 : 1) : Integer.compare(y[2], x[2]);
            } });
            for (Long id : ids) {
                int[] x = tch.get(id);
                out.add(new String[]{names.get(id), x == null ? "\u2014" : x[2] == 0 ? "TODAY" : x[2] < 14 ? x[2] + " D" : x[2] < 60 ? x[2] / 7 + " W" : x[2] / 30 + " MO",
                        nums.get(id).isEmpty() ? "" : nums.get(id).get(0), keys.get(id), People.overdue(x) ? "1" : ""});
            }
        } catch (Throwable ignored) { }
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
