package com.tokyonight.hud.live;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Things other apps can do for a rule, by the plug-in standard of Locale and Tasker: Loop Habit Tracker ticks a habit, others have their
 * own. The app's own page asks what it should do (PlugAct) and hands back a bundle and a few words for it; TN-HUD keeps both and, when
 * a rule runs, sends the bundle to that app's receiver and nowhere else. "add plug-in", "plug-ins", "run plug-in 1", "remove plug-in 1";
 * in a rule "tick read" or "plug-in read". Pref plugs: "key TAB package TAB receiver TAB words TAB bundle" lines. parse, find and name
 * are pure (PlugInTest).
 */
final class PlugIn {
    private PlugIn() { }

    static final String API = "com.twofortyfouram.locale.intent.", EDIT = API + "action.EDIT_SETTING", FIRE = API + "action.FIRE_SETTING",
            BUNDLE = API + "extra.BUNDLE", BLURB = API + "extra.BLURB", CRUMB = API + "extra.BREADCRUMB";
    private static final int MOST = 30;

    static final class Plug { String key, pkg, receiver, words, bundle; }

    // ---------------------------------------------------------------- pure

    /** {"add"}, {"list"}, {"run", n} or {"remove", n}; null when it is none of these */
    static String[] parse(String line) {
        String l = line.trim().toLowerCase(Locale.ROOT).replaceAll("plug ?in", "plug-in");
        if (l.matches("(?:add|new) (?:a )?(?:plug-in|habit)")) return new String[]{"add"};
        if (l.matches("(?:my |list |show )?plug-ins")) return new String[]{"list"};
        Matcher m = Pattern.compile("^(run|test|remove|delete) plug-in (\\d{1,2})$").matcher(l);
        return m.find() ? new String[]{m.group(1).equals("run") || m.group(1).equals("test") ? "run" : "remove", m.group(2)} : null;
    }

    static ArrayList<Plug> list(String s) {
        ArrayList<Plug> L = new ArrayList<Plug>();
        for (String l : s.split("\n")) {
            String[] f = l.split("\t", -1);
            if (f.length != 5) continue;
            Plug p = new Plug();
            p.key = f[0];
            p.pkg = f[1];
            p.receiver = f[2];
            p.words = f[3];
            p.bundle = f[4];
            L.add(p);
        }
        return L;
    }

    static String lines(List<Plug> L) {
        StringBuilder b = new StringBuilder();
        for (Plug p : L) b.append(p.key).append('\t').append(p.pkg).append('\t').append(p.receiver).append('\t').append(p.words).append('\t').append(p.bundle).append('\n');
        return b.toString();
    }

    /** the words of a rule that can only mean a plug-in: "tick read", "habit read", "plug-in read"; else null */
    static String name(String words) {
        Matcher m = Pattern.compile("^(?:tick(?: off)?|habit|(?:run )?plug[- ]?in)(?: my| the| habit)* (.+)$").matcher(words.trim().toLowerCase(Locale.ROOT));
        return m.find() ? m.group(1) : null;
    }

    /** the one whose words are these, or end in them after a colon, or else the first that has them */
    static Plug find(List<Plug> L, String name) {
        String n = name.trim().toLowerCase(Locale.ROOT);
        for (Plug p : L) { String w = p.words.toLowerCase(Locale.ROOT); if (w.equals(n) || w.endsWith(": " + n)) return p; }
        for (Plug p : L) if (p.words.toLowerCase(Locale.ROOT).contains(n)) return p;
        return null;
    }

    // ---------------------------------------------------------------- on the phone

    static ArrayList<Plug> all(Context c) { return list(Prefs.str(c, "plugs", "")); }
    private static void save(Context c, List<Plug> L) { Prefs.of(c).edit().putString("plugs", lines(L)).apply(); }

    static Plug get(Context c, String key) { for (Plug p : all(c)) if (p.key.equals(key)) return p; return null; }

    /** the pages of other apps that set up a plug-in */
    static ArrayList<ActivityInfo> pages(Context c) {
        ArrayList<ActivityInfo> L = new ArrayList<ActivityInfo>();
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(new Intent(EDIT), 0)) if (r.activityInfo.exported && receiver(c, r.activityInfo.packageName) != null) L.add(r.activityInfo);
        return L;
    }

    private static String receiver(Context c, String pkg) {
        for (ResolveInfo r : c.getPackageManager().queryBroadcastReceivers(new Intent(FIRE).setPackage(pkg), 0)) if (r.activityInfo.exported) return r.activityInfo.name;
        return null;
    }

    static String label(Context c, String pkg) {
        try { PackageManager pm = c.getPackageManager(); return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); }
        catch (PackageManager.NameNotFoundException gone) { return pkg; }
    }

    /** a bundle as text: {"name":["l","12"]}; what is neither a word, a number nor yes or no can't be kept */
    @SuppressWarnings("deprecation")
    static String text(Bundle b) throws Trigger.No, org.json.JSONException {
        org.json.JSONObject j = new org.json.JSONObject();
        for (String k : b.keySet()) {
            Object v = b.get(k);
            String t = v instanceof String ? "s" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Boolean ? "b" : v instanceof Double ? "d" : v instanceof Float ? "f" : null;
            if (v == null) continue;
            if (t == null) throw new Trigger.No("That app keeps its settings in a form TN-HUD can't store (" + v.getClass().getSimpleName() + ").");
            j.put(k, new org.json.JSONArray().put(t).put(v.toString()));
        }
        return j.toString();
    }

    static Bundle bundle(String s) throws org.json.JSONException {
        org.json.JSONObject j = new org.json.JSONObject(s);
        Bundle b = new Bundle();
        for (java.util.Iterator<String> it = j.keys(); it.hasNext(); ) {
            String k = it.next(), t = j.getJSONArray(k).getString(0), v = j.getJSONArray(k).getString(1);
            if (t.equals("s")) b.putString(k, v);
            else if (t.equals("i")) b.putInt(k, Integer.parseInt(v));
            else if (t.equals("l")) b.putLong(k, Long.parseLong(v));
            else if (t.equals("b")) b.putBoolean(k, Boolean.parseBoolean(v));
            else if (t.equals("d")) b.putDouble(k, Double.parseDouble(v));
            else b.putFloat(k, Float.parseFloat(v));
        }
        return b;
    }

    /** keeps what an app's page handed back; the words it goes by */
    static synchronized String keep(Context c, String pkg, Intent back) throws Trigger.No, org.json.JSONException {
        Bundle b = back == null ? null : back.getBundleExtra(BUNDLE);
        String rx = receiver(c, pkg), w = back == null ? null : back.getStringExtra(BLURB);
        if (b == null || rx == null) throw new Trigger.No(label(c, pkg) + " handed nothing back.");
        ArrayList<Plug> L = all(c);
        if (L.size() >= MOST) throw new Trigger.No("Thirty plug-ins is the most; remove one first.");
        Plug p = new Plug();
        p.key = Long.toString(System.currentTimeMillis(), 36);
        p.pkg = pkg;
        p.receiver = rx;
        p.words = w == null || w.trim().isEmpty() ? label(c, pkg) : w.replaceAll("[\\t\\r\\n\\[\\]]+", " ").trim();
        p.bundle = text(b);
        L.add(p);
        save(c, L);
        return p.words;
    }

    /** does it; the words for it, or null when it is gone or its app is */
    static String run(Context c, String key) {
        Plug p = get(c, key);
        if (p == null || !Assist.installed(c, p.pkg)) return null;
        try {
            c.sendBroadcast(new Intent(FIRE).setComponent(new ComponentName(p.pkg, p.receiver)).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES).putExtra(BUNDLE, bundle(p.bundle)).putExtra(BLURB, p.words));
            return p.words;
        } catch (org.json.JSONException e) { Incidents.fail(c, "plug-in", e); return null; }
    }

    static void ask(final Context c, String line, Extra.Out o) {
        String[] a = parse(line);
        if (a[0].equals("add")) {
            if (pages(c).isEmpty()) { o.text("No app here has a plug-in a rule can use. Loop Habit Tracker has one (F-Droid or the Play Store)."); return; }
            o.text("Choose the app, then what it should do. After that a rule can use it: \"when I walk 5 km, tick read\".");
            o.plate("AGAIN", new Runnable() { public void run() { open(c); } });
            open(c);
            return;
        }
        ArrayList<Plug> L = all(c);
        if (a[0].equals("list")) {
            StringBuilder b = new StringBuilder(L.isEmpty() ? "No plug-ins yet: \"add plug-in\"." : "Plug-ins:");
            for (int i = 0; i < L.size(); i++) b.append('\n').append(i + 1).append(". ").append(L.get(i).words).append(" (").append(label(c, L.get(i).pkg)).append(')');
            o.text(b.toString());
            return;
        }
        int n = Integer.parseInt(a[1]);
        if (n < 1 || n > L.size()) { o.text("There is no plug-in " + n + "."); return; }
        Plug p = L.get(n - 1);
        if (a[0].equals("run")) { String did = run(c, p.key); o.text(did == null ? label(c, p.pkg) + " isn't installed any more." : "Sent to " + label(c, p.pkg) + ": " + did + "."); return; }
        for (String[] r : Trigger.rules(c)) if (r[1].equals("plug:" + p.key)) { o.text("A rule uses it; remove the rule first (\"triggers\")."); return; }
        L.remove(n - 1);
        save(c, L);
        o.text("Removed: " + p.words + ".");
    }

    private static void open(Context c) { Options.go(c, new Intent(c, PlugAct.class)); }
}
