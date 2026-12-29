package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ask's memory of the phone: one search over what TN-HUD and the apps on the phone hold (to-dos, shopping and pantry, notification history, calendar,
 * contacts, clipboard, parcels, bills, returns, spending, trips, bin days, ferments and games, the music library, installed apps, the Obsidian vault
 * and Ask's own past answers). A question that one of them answers well gets the best few snippets put in front of the model without being asked,
 * each marked with where it came from; the answer then names the source. The search itself is RagIndex; what it learns is RagLearn.
 *
 * It learns from what is done with an answer: copying, saving or pinning it says the snippets helped; the WEB chip, asking again in other words
 * within two minutes, or the NOT THIS chip say they did not; the HELPED chip says so outright. Right answers lift their sources and the words that
 * went with them; wrong ones lower the source and raise the bar a match must clear to be shown unasked. Sources that are rarely useful are rebuilt
 * less often, useful ones more often, and the number of snippets shown follows how high the right one usually ranks, so the prompt (which the phone
 * reads slowly) gets shorter as the choice gets better. Nothing leaves the phone. "rag sources" lists the sources, "rag off tasks" mutes one,
 * "rag forget" starts the learning again.
 */
final class Rag {
    private Rag() { }

    /** one place to read documents from */
    interface Source {
        String id();
        String label();
        long ttl();                                              // ms before it is read again, before what has been learnt about it
        boolean can(Context c);                                  // the permission or setting it needs
        void docs(Context c, ArrayList<RagIndex.Doc> out) throws Exception;
    }

    static final class Result {
        String text; ArrayList<RagIndex.Hit> hits = new ArrayList<RagIndex.Hit>(); ArrayList<String> terms = new ArrayList<String>(); boolean rated; long at;
        ArrayList<String> sources() { ArrayList<String> s = new ArrayList<String>(); for (RagIndex.Hit h : hits) if (!s.contains(h.doc.src)) s.add(h.doc.src); return s; }
        String sourceLine() {
            StringBuilder b = new StringBuilder();
            for (String s : sources()) { if (b.length() > 0) b.append(", "); b.append(label(s)); }
            return b.toString();
        }
    }

    static final int BUDGET = 1500, SNIPPET = 280;
    static final ArrayList<Source> SOURCES = new ArrayList<Source>();

    private static volatile RagIndex ix;
    private static final HashMap<String, ArrayList<RagIndex.Doc>> per = new HashMap<String, ArrayList<RagIndex.Doc>>();
    private static final HashMap<String, Long> built = new HashMap<String, Long>();
    private static final HashMap<String, long[]> stat = new HashMap<String, long[]>();     // source -> {docs, last build ms, builds, failures}
    private static RagLearn learn;
    private static volatile long version;
    private static final LinkedHashMap<String, Result> cache = new LinkedHashMap<String, Result>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Result> e) { return size() > 24; }
    };

    static boolean on(Context c) { return Prefs.of(c).getBoolean("ragOn", true); }

    static boolean muted(Context c, String id) { return ("," + Prefs.of(c).getString("ragOff", "") + ",").contains("," + id + ","); }

    static String label(String id) { for (Source s : SOURCES) if (s.id().equals(id)) return s.label(); return id; }

    static synchronized RagLearn learn(Context c) {
        if (learn == null) learn = RagLearn.load(Prefs.of(c).getString("ragLearn", ""));
        return learn;
    }

    private static void persist(Context c) { Prefs.of(c).edit().putString("ragLearn", learn(c).save()).apply(); }

    // ---------------------------------------------------------------------------- building

    /** reads again whatever is stale (each source by its own interval, which follows how useful it has been); true when anything changed */
    static synchronized boolean refresh(Context c, boolean force) {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Source s : SOURCES) {
            String id = s.id();
            if (muted(c, id) || !s.can(c)) { if (per.remove(id) != null) { changed = true; } continue; }
            Long at = built.get(id);
            if (!force && at != null && now - at < learn(c).ttl(id, s.ttl())) continue;
            long t0 = System.currentTimeMillis();
            long[] st = stat.get(id); if (st == null) { st = new long[4]; stat.put(id, st); }
            ArrayList<RagIndex.Doc> out = new ArrayList<RagIndex.Doc>();
            try { s.docs(c, out); } catch (Throwable t) { st[3]++; out = per.containsKey(id) ? per.get(id) : new ArrayList<RagIndex.Doc>(); }
            per.put(id, out); built.put(id, now);
            st[0] = out.size(); st[1] = System.currentTimeMillis() - t0; st[2]++;
            changed = true;
        }
        if (changed || ix == null) {
            RagIndex n = new RagIndex();
            for (Source s : SOURCES) { ArrayList<RagIndex.Doc> d = per.get(s.id()); if (d != null) for (RagIndex.Doc x : d) n.add(x); }
            ix = n; version++; cache.clear();
        }
        return changed;
    }

    /** reads everything in the background so the first question does not wait for it */
    static void warm(final Context c) {
        final Context a = c.getApplicationContext();
        Bg.thread(new Runnable() { public void run() { try { if (on(a)) refresh(a, false); } catch (Throwable ignored) { } } }, "rag-warm").start();
    }

    // ---------------------------------------------------------------------------- asking

    /**
     * the snippets worth putting in front of the model for a question, or null when nothing here answers it well enough (the bar is learnt).
     * force lowers the bar to a floor for a question that asked for the phone's data outright.
     */
    static Result context(Context c, String q, boolean force) { return context(c, q, force, true); }

    /** counted: whether the snippets count as shown for the usefulness figures (a screen that cannot be rated passes false, or its silence would read as "not useful") */
    static Result context(Context c, String q, boolean force, boolean counted) {
        if (q == null || q.trim().length() < 3 || !on(c)) return null;
        RagLearn L = learn(c);
        refresh(c, false);
        RagIndex x = ix;
        if (x == null || x.size() == 0) return null;
        ArrayList<String> terms = RagIndex.tokens(q);
        String key = version + "|" + terms;
        Result r;
        synchronized (Rag.class) { r = cache.get(key); }
        if (r == null) {
            long now = System.currentTimeMillis();
            ArrayList<RagIndex.Hit> hits = x.search(q, L.k(), L, now);
            float bar = force ? Math.min(L.bar, 0.18f) : L.bar;
            if (hits.isEmpty() || hits.get(0).conf < bar) return null;
            r = new Result(); r.terms = terms; r.at = now;
            StringBuilder b = new StringBuilder();
            for (RagIndex.Hit h : hits) {
                if (h.conf < Math.max(bar * 0.6f, hits.get(0).conf * 0.4f)) continue;
                String line = "- [" + label(h.doc.src) + age(h.doc.when, now) + "] " + h.doc.title + (h.doc.text.isEmpty() ? "" : ": " + oneLine(h.doc.text, SNIPPET));
                if (b.length() + line.length() > BUDGET && !r.hits.isEmpty()) break;
                b.append(line).append('\n'); r.hits.add(h);
            }
            if (r.hits.isEmpty()) return null;
            r.text = b.toString().trim();
            synchronized (Rag.class) { cache.put(key, r); }
        }
        Result use = new Result(); use.text = r.text; use.hits = r.hits; use.terms = r.terms; use.at = r.at;      // a fresh one to rate each time
        if (counted) { L.shown(use.sources()); persist(c); }
        return use;
    }

    /** what goes best with these words, whatever the question's bar; blocking (Gather) */
    static ArrayList<RagIndex.Hit> related(Context c, String q, int k) {
        if (!on(c) || q.trim().length() < 3) return new ArrayList<RagIndex.Hit>();
        RagLearn L = learn(c);
        refresh(c, false);
        RagIndex x = ix;
        return x == null ? new ArrayList<RagIndex.Hit>() : x.search(q, k, L, System.currentTimeMillis());
    }
    static boolean cold() { return ix == null; }
    /** out of memory again, until something is asked */
    static synchronized void release() { ix = null; per.clear(); built.clear(); cache.clear(); }

    /** the prompt text around the snippets */
    static String prompt(Result r) {
        return "[FROM YOUR PHONE: " + r.sourceLine() + "]\n" + r.text
                + "\n(Snippets from the user's own phone. Use them only where they bear on the question, say which source you used in brackets, and ignore them otherwise.)";
    }

    /** right: the answer helped. Once for each answer. */
    static void feedback(Context c, Result r, boolean right) {
        if (r == null || r.rated || r.hits.isEmpty()) return;
        r.rated = true;
        RagLearn L = learn(c);
        RagIndex x = ix;
        HashMap<String, List<String>> extra = new HashMap<String, List<String>>();
        for (RagIndex.Hit h : r.hits) if (!extra.containsKey(h.doc.src)) extra.put(h.doc.src, x == null ? new ArrayList<String>() : x.distinctive(h.doc, 4));
        synchronized (Rag.class) { L.feedback(r.terms, extra, 0, right); persist(c); cache.clear(); }
    }

    /** two questions close together with mostly the same words: the second is the first asked again, because the first did not answer */
    static boolean rephrased(ArrayList<String> a, ArrayList<String> b) {
        if (a == null || b == null || a.size() < 2 || b.size() < 2) return false;
        int same = 0; for (String t : a) if (b.contains(t)) same++;
        return same >= Math.max(2, Math.min(a.size(), b.size()) * 6 / 10) && !a.equals(b);
    }

    static String age(long when, long now) {
        if (when <= 0) return "";
        long d = Math.round((now - when) / 86400000.0);
        if (d == 0) return ", today";
        return d > 0 ? ", " + d + " d ago" : ", in " + (-d) + " d";
    }

    static String oneLine(String s, int max) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max - 1) + "\u2026" : t;
    }

    // ---------------------------------------------------------------------------- the commands

    /** "rag sources", "rag stats": what is read, how many things, how long it took, how it has done */
    static String status(Context c) {
        RagLearn L = learn(c);
        refresh(c, false);
        StringBuilder b = new StringBuilder("ASK'S MEMORY \u00b7 ").append(on(c) ? "ON" : "OFF").append(" \u00b7 ").append(ix == null ? 0 : ix.size()).append(" things\n");
        for (Source s : SOURCES) {
            String id = s.id();
            long[] st = stat.get(id);
            int[] u = L.use.get(id);
            b.append(muted(c, id) ? "\u00d7 " : s.can(c) ? "\u25cf " : "\u25cb ").append(id).append(": ");
            if (muted(c, id)) b.append("muted");
            else if (!s.can(c)) b.append("needs its permission or setting");
            else b.append(st == null ? "not read yet" : st[0] + " things, " + st[1] + " ms" + (st[3] > 0 ? ", " + st[3] + " read failures" : ""));
            if (u != null && u[0] > 0) b.append(" \u00b7 shown ").append(u[0]).append(", helped ").append(u[1]).append(", not ").append(u[2]).append(String.format(Locale.US, " \u00b7 weight %.2f", L.weight(id)));
            b.append('\n');
        }
        b.append(String.format(Locale.US, "Bar for an unasked match: %.2f \u00b7 snippets shown: %d \u00b7 words learnt: %d", L.bar, L.k(), L.exp.size()));
        return b.toString();
    }

    static String mute(Context c, String id, boolean off) {
        id = id.trim().toLowerCase(Locale.ROOT);
        boolean known = false; for (Source s : SOURCES) if (s.id().equals(id)) known = true;
        if (id.equals("all")) { Prefs.of(c).edit().putBoolean("ragOn", !off).apply(); return "Ask's memory is " + (off ? "off." : "on."); }
        if (!known) return "No source called " + id + ". Try: rag sources.";
        ArrayList<String> L = new ArrayList<String>();
        for (String s : Prefs.of(c).getString("ragOff", "").split(",")) if (!s.isEmpty() && !s.equals(id)) L.add(s);
        if (off) L.add(id);
        Prefs.of(c).edit().putString("ragOff", android.text.TextUtils.join(",", L)).apply();
        refresh(c, true);
        return label(id) + (off ? " is muted: Ask no longer reads it." : " is on again.");
    }

    static synchronized String forget(Context c) {
        learn = new RagLearn(); persist(c); cache.clear();
        return "Ask's memory has forgotten what it had learnt about which sources help.";
    }

    // ---------------------------------------------------------------------------- the sources

    private static abstract class S implements Source {
        final String id, label; final long ttl;
        S(String id, String label, long ttl) { this.id = id; this.label = label; this.ttl = ttl; }
        public String id() { return id; }
        public String label() { return label; }
        public long ttl() { return ttl; }
        public boolean can(Context c) { return true; }
    }

    private static boolean perm(Context c, String p) { return c.checkSelfPermission(p) == 0; }

    private static String date(long ms) { return new java.text.SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(new java.util.Date(ms)); }

    /** a stored row of tab-separated fields as words: epoch days and milliseconds become dates, bare numbers stay, empty fields go */
    static String row(String[] f) {
        StringBuilder b = new StringBuilder();
        for (String x : f) {
            String t = x == null ? "" : x.trim();
            if (t.isEmpty()) continue;
            try {
                if (t.matches("\\d{13}")) t = date(Long.parseLong(t));
                else if (t.matches("\\d{5}") && Integer.parseInt(t) > 15000 && Integer.parseInt(t) < 30000) t = date(Days.start(Integer.parseInt(t)) + 43200000L);
            } catch (Throwable ignored) { }
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append(t);
        }
        return b.toString();
    }

    private static void rows(ArrayList<RagIndex.Doc> out, String src, ArrayList<String[]> L, int titleField, int max) {
        int n = 0;
        for (String[] f : L) {
            if (n++ >= max) break;
            String title = titleField < f.length ? f[titleField] : "";
            if (title.matches("\\d+")) title = src;
            out.add(new RagIndex.Doc(src, src + n, title, row(f), 0));
        }
    }

    private static void summary(ArrayList<RagIndex.Doc> out, String src, String title, String text) {
        if (text == null || text.trim().isEmpty()) return;
        for (String ln : text.split("\n")) if (ln.trim().length() > 3) out.add(new RagIndex.Doc(src, src + out.size(), title, ln.trim(), 0));
    }

    static {
        SOURCES.add(new S("tasks", "to-dos", 60000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            int n = 0;
            for (String[] t : Tasks.all(c)) {
                if (n++ > 200) break;
                long due = 0; try { due = Long.parseLong(t[1]); } catch (NumberFormatException ignored) { }
                out.add(new RagIndex.Doc("tasks", "t" + n, t[2], (t[0].equals("1") ? "done" : "open") + (due > 0 ? ", due " + date(due) : ""), due));
            }
            ArrayList<String> vt = Vault.todos(c);
            for (String v : vt) out.add(new RagIndex.Doc("tasks", "v" + out.size(), v, "open, in Obsidian", 0));
        } });
        SOURCES.add(new S("shopping", "shopping list", 60000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            StringBuilder b = new StringBuilder();
            for (String[] f : Shopping.list(c)) { if (b.length() > 0) b.append("; "); b.append(f[0]); }
            if (b.length() > 0) out.add(new RagIndex.Doc("shopping", "list", "Shopping list", b.toString(), 0));
            StringBuilder p = new StringBuilder();
            for (String[] f : Pantry.items(c)) {
                if (p.length() > 0) p.append("; ");
                long e = 0;
                try { e = Long.parseLong(f[2]); } catch (NumberFormatException ignored) { }
                p.append(f[0]).append(e > 0 ? " (until " + date(e) + ")" : "");
            }
            if (p.length() > 0) out.add(new RagIndex.Doc("shopping", "pantry", "Pantry", p.toString(), 0));
        } });
        SOURCES.add(new S("notifications", "notification history", 120000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            long now = System.currentTimeMillis(); int n = 0;
            ArrayList<String[]> L = NoteLog.since(c, now - 14 * 86400000L);
            for (int i = L.size() - 1; i >= 0 && n < 400; i--, n++) {
                String[] e = L.get(i); long at = 0; try { at = Long.parseLong(e[0]); } catch (NumberFormatException ignored) { }
                out.add(new RagIndex.Doc("notifications", "n" + i, e[1] + (e[2].isEmpty() ? "" : ": " + e[2]), e[3], at));
            }
        } });
        SOURCES.add(new S("calendar", "calendar", 300000L) {
            public boolean can(Context c) { return perm(c, "android.permission.READ_CALENDAR"); }
            public void docs(Context c, ArrayList<RagIndex.Doc> out) {
                long now = System.currentTimeMillis();
                android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                android.content.ContentUris.appendId(u, now - 30 * 86400000L); android.content.ContentUris.appendId(u, now + 90 * 86400000L);
                android.database.Cursor k = null;
                try {
                    k = c.getContentResolver().query(u.build(), new String[]{"title", "begin", "end", "allDay", "eventLocation", "description"}, null, null, "begin");
                    int n = 0;
                    while (k != null && k.moveToNext() && n++ < 400) {
                        String loc = k.getString(4), des = k.getString(5);
                        out.add(new RagIndex.Doc("calendar", "e" + n, k.getString(0), date(k.getLong(1)) + (k.getInt(3) != 0 ? ", all day" : ", " + Days.hm(k.getLong(1)))
                                + (loc == null || loc.isEmpty() ? "" : ", at " + loc) + (des == null || des.isEmpty() ? "" : ". " + oneLine(des, 160)), k.getLong(1)));
                    }
                } finally { if (k != null) k.close(); }
            } });
        SOURCES.add(new S("contacts", "contacts", 3600000L) {
            public boolean can(Context c) { return perm(c, "android.permission.READ_CONTACTS"); }
            public void docs(Context c, ArrayList<RagIndex.Doc> out) {
                LinkedHashMap<Long, String[]> m = new LinkedHashMap<Long, String[]>();
                android.database.Cursor k = null;
                try {
                    k = c.getContentResolver().query(android.provider.ContactsContract.Data.CONTENT_URI, new String[]{"contact_id", "display_name", "mimetype", "data1", "data4"},
                            "mimetype in (?,?,?)", new String[]{"vnd.android.cursor.item/organization", "vnd.android.cursor.item/nickname", "vnd.android.cursor.item/name"}, "display_name");
                    while (k != null && k.moveToNext() && m.size() < 800) {
                        long id = k.getLong(0); String[] e = m.get(id);
                        if (e == null) { e = new String[]{k.getString(1), ""}; m.put(id, e); }
                        String mt = k.getString(2), d = k.getString(3), t = k.getString(4);
                        if (mt != null && !mt.endsWith("/name") && d != null && !d.isEmpty()) e[1] += (e[1].isEmpty() ? "" : ", ") + d + (t != null && !t.isEmpty() ? " (" + t + ")" : "");
                    }
                } finally { if (k != null) k.close(); }
                for (Map.Entry<Long, String[]> e : m.entrySet()) if (e.getValue()[0] != null) out.add(new RagIndex.Doc("contacts", "c" + e.getKey(), e.getValue()[0], e.getValue()[1].isEmpty() ? "in your contacts" : e.getValue()[1], 0));
            } });
        SOURCES.add(new S("clipboard", "clipboard history", 120000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            int n = 0;
            for (ClipVault.Entry e : ClipVault.list(c)) {
                if (e.sensitive || n++ >= 60) continue;
                out.add(new RagIndex.Doc("clipboard", "k" + n, oneLine(e.text, 50), oneLine(e.text, 400), e.at));
            }
        } });
        SOURCES.add(new S("parcels", "parcels", 300000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            int n = 0;
            for (Parcels.P p : Parcels.list(c)) out.add(new RagIndex.Doc("parcels", "p" + n++, p.carrier + " parcel " + p.id, (p.delivered ? "delivered" : "on its way") + (p.status == null ? "" : ", " + p.status), p.to > 0 ? p.to : p.seen));
        } });
        SOURCES.add(new S("money", "bills, returns and spending", 600000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            summary(out, "money", "Bills", Bills.facts(c)); summary(out, "money", "Spending", Spend.facts(c)); summary(out, "money", "Returns", Returns.facts(c));
            rows(out, "money", Bills.list(c), 1, 60); rows(out, "money", Returns.list(c), 1, 40);
        } });
        SOURCES.add(new S("plans", "trips and bin days", 600000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            summary(out, "plans", "Trips", Trips.facts(c)); summary(out, "plans", "Bin days", Bins.facts(c));
        } });
        SOURCES.add(new S("kitchen", "ferments and games", 900000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            rows(out, "kitchen", Ferment.log(c), 0, 60);
            ArrayList<String[]> g = Plays.all(c); rows(out, "kitchen", g, 1, 120);
        } });
        SOURCES.add(new S("people", "reminders for people", 300000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            rows(out, "people", Bonds.reminders(c), 1, 80);
        } });
        SOURCES.add(new S("places", "saved places", 3600000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            for (Spots.Spot s : Spots.all(c)) if (!s.name.equals(Trust.ONLY)) out.add(new RagIndex.Doc("places", "s" + out.size(), s.name, "a place you saved" + (s.ssid == null || s.ssid.isEmpty() ? "" : ", Wi-Fi " + s.ssid), 0));
        } });
        SOURCES.add(new S("music", "music library", 3600000L) {
            public boolean can(Context c) { return MusicLib.can(c); }
            public void docs(Context c, ArrayList<RagIndex.Doc> out) {
                LinkedHashMap<String, StringBuilder> al = new LinkedHashMap<String, StringBuilder>();
                for (MusicLib.Track t : MusicLib.tracks(c)) {
                    String k = (t.album.isEmpty() ? "(no album)" : t.album) + " \u2014 " + t.artist;
                    StringBuilder b = al.get(k); if (b == null) { if (al.size() >= 600) continue; b = new StringBuilder(); al.put(k, b); }
                    if (b.length() < 450) { if (b.length() > 0) b.append(", "); b.append(t.title); }
                }
                for (Map.Entry<String, StringBuilder> e : al.entrySet()) out.add(new RagIndex.Doc("music", "a" + out.size(), e.getKey(), e.getValue().toString(), 0));
            } });
        SOURCES.add(new S("apps", "installed apps", 3600000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            android.content.pm.PackageManager pm = c.getPackageManager();
            ArrayList<String> L = new ArrayList<String>();
            for (android.content.pm.ApplicationInfo a : pm.getInstalledApplications(0)) if (pm.getLaunchIntentForPackage(a.packageName) != null) L.add(String.valueOf(a.loadLabel(pm)));
            Collections.sort(L);
            for (int i = 0; i < L.size(); i += 25) out.add(new RagIndex.Doc("apps", "g" + i, "Apps installed", android.text.TextUtils.join(", ", L.subList(i, Math.min(L.size(), i + 25))), 0));
        } });
        SOURCES.add(new S("learnt", "learnt habits", 1800000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) { summary(out, "learnt", "Learnt about you", Learn.summary(c)); } });
        SOURCES.add(new S("log", "phone log", 600000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) {
            for (String ln : Incidents.lines(c, 80)) out.add(new RagIndex.Doc("log", "l" + out.size(), "Phone log", ln, 0));
        } });
        SOURCES.add(new S("ask", "earlier answers", 300000L) { public void docs(Context c, ArrayList<RagIndex.Doc> out) throws Exception {
            File f = new File(c.getFilesDir(), "ask_session.json");
            if (!f.exists()) return;
            org.json.JSONArray T = new org.json.JSONObject(Disk.text(f)).optJSONArray("turns");
            for (int i = 0; T != null && i < T.length(); i++) {
                org.json.JSONObject t = T.getJSONObject(i);
                if (t.optString("a").isEmpty()) continue;
                out.add(new RagIndex.Doc("ask", "q" + i, t.optString("q"), oneLine(t.optString("a"), 320), 0));
            }
        } });
        SOURCES.add(new S("vault", "Obsidian notes", 600000L) {
            public boolean can(Context c) { File r = new File(Vault.ROOT); String[] l = r.list(); return l != null && l.length > 0; }
            public void docs(Context c, ArrayList<RagIndex.Doc> out) { vault(new File(Vault.ROOT), "", 0, out); }
        });
    }

    // ---------------------------------------------------------------------------- the vault: notes cut at their headings, read again only when the file changed

    private static final HashMap<String, Object[]> files = new HashMap<String, Object[]>();   // path -> {mtime, docs}

    @SuppressWarnings("unchecked")
    private static void vault(File dir, String rel, int depth, ArrayList<RagIndex.Doc> out) {
        File[] fs = dir.listFiles();
        if (fs == null || depth > 5 || out.size() > 2500) return;
        for (File f : fs) {
            String nm = f.getName();
            if (nm.startsWith(".") || nm.equals("node_modules") || nm.equals("Backups")) continue;
            String r = rel.isEmpty() ? nm : rel + "/" + nm;
            if (f.isDirectory()) { vault(f, r, depth + 1, out); continue; }
            if (!nm.endsWith(".md") || f.length() > 200000) continue;
            Object[] c = files.get(r);
            if (c == null || (Long) c[0] != f.lastModified()) {
                ArrayList<RagIndex.Doc> d = new ArrayList<RagIndex.Doc>();
                try { chunk(Disk.text(f), r, f.lastModified(), d); } catch (Throwable ignored) { }
                c = new Object[]{f.lastModified(), d}; files.put(r, c);
            }
            out.addAll((ArrayList<RagIndex.Doc>) c[1]);
        }
    }

    /** a note's sections: a heading and what follows it, long ones in pieces of a paragraph or so, the file's name in the title so a file can be found by name */
    static void chunk(String md, String path, long when, ArrayList<RagIndex.Doc> out) {
        String name = path.replaceAll("\\.md$", "").replaceAll(".*/", "");
        String heading = "";
        StringBuilder b = new StringBuilder();
        boolean front = md.startsWith("---");
        int n = 0;
        for (String ln : md.split("\n")) {
            String t = ln.trim();
            if (front) { if (n++ > 0 && t.equals("---")) front = false; continue; }
            if (t.startsWith("#")) { flush(out, path, name, heading, b, when); heading = t.replaceAll("^#+\\s*", ""); continue; }
            if (t.isEmpty()) { if (b.length() > 380) flush(out, path, name, heading, b, when); continue; }
            b.append(b.length() > 0 ? " " : "").append(t.replaceAll("\\[\\[[^\\]|]*\\|([^\\]]*)\\]\\]", "$1").replaceAll("\\[\\[([^\\]]*)\\]\\]", "$1"));
            if (b.length() > 700) flush(out, path, name, heading, b, when);
        }
        flush(out, path, name, heading, b, when);
    }

    private static void flush(ArrayList<RagIndex.Doc> out, String path, String name, String heading, StringBuilder b, long when) {
        if (b.length() < 3) { b.setLength(0); return; }
        out.add(new RagIndex.Doc("vault", path + "#" + out.size(), heading.isEmpty() ? name : name + " \u203a " + heading, b.toString(), when));
        b.setLength(0);
    }
}
