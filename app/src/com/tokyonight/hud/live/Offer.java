package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.List;

/**
 * What TN-HUD can do, offered to Samsung's Modes and Routines: each action you choose becomes a shortcut of TN-HUD's icon (IconShortcuts),
 * which a routine can take as "Open an app or do an app action". The time, the place and the conditions are then set in Samsung's own
 * editor. An action is one a rule can have (Trigger.action): an entry of the registry, a macro, a plug-in, an app's network, "tell my pc
 * ...". Nothing is offered until you choose it. Pref rtOffer: "action id TAB words" lines; list, lines, add and gone are pure (OfferTest).
 */
final class Offer {
    private Offer() { }
    static final String SAMSUNG = "com.samsung.android.app.routines"; static final int PAGES = 4;

    static ArrayList<String[]> list(String s) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String l : s.split("\n")) { String[] f = l.split("\t", -1); if (f.length == 2 && !f[0].isEmpty()) L.add(f); }
        return L;
    }
    static String lines(List<String[]> L) { StringBuilder b = new StringBuilder(); for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\n'); return b.toString(); }

    /** puts one in; "" when it is there now, else why not. most: how many Android takes */
    static String add(List<String[]> L, String id, String words, int most) {
        for (String[] f : L) if (f[0].equals(id)) return "It is offered already.";
        if (L.size() >= most) return most + " is the most Android takes; take one away first.";
        L.add(new String[]{id, words.replaceAll("[\\t\\r\\n]+", " ").trim()});
        return "";
    }

    static ArrayList<String[]> all(Context c) { return list(Prefs.str(c, "rtOffer", "")); }

    static int most(Context c) {
        android.content.pm.ShortcutManager sm = c.getSystemService(android.content.pm.ShortcutManager.class);
        return Math.max(1, (sm == null ? 15 : sm.getMaxShortcutCountPerActivity()) - PAGES);
    }

    /** makes sure one is offered; the name it goes by */
    static String put(Context c, String id) throws Trigger.No {
        if (id.equals("tell:me")) throw new Trigger.No("Say what to tell you: \u201ctell me the bins go out\u201d.");
        ArrayList<String[]> L = all(c);
        for (String[] f : L) if (f[0].equals(id)) return f[1];
        String name = Trigger.title(c, id), why = add(L, id, name, most(c));
        if (!why.isEmpty()) throw new Trigger.No(why);
        save(c, L);
        return name;
    }

    /** offers what some words name; what to say about it */
    static String offer(Context c, String words) {
        try {
            String id = Trigger.action(c, words);
            for (String[] f : all(c)) if (f[0].equals(id)) return "It is offered already.";
            return "Offered: " + put(c, id);
        } catch (Trigger.No no) { return no.getMessage(); }
    }

    static void drop(Context c, String id) {
        ArrayList<String[]> L = all(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(id)) L.remove(i);
        save(c, L);
        IconShortcuts.gone(c, id);
    }

    private static void save(Context c, List<String[]> L) { Prefs.of(c).edit().putString("rtOffer", lines(L)).apply(); IconShortcuts.update(c); }

    static Intent intent(Context c, String id) { return new Intent(c, Run.class).setAction(Intent.ACTION_VIEW).putExtra("do", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION); }

    /** Samsung's page, or null while there is none */
    static Intent samsung(Context c) {
        Intent i = new Intent(SAMSUNG + ".action.LAUNCH_ROUTINE_TAB").setPackage(SAMSUNG);
        return c.getPackageManager().resolveActivity(i, 0) == null ? null : i;
    }

    /** on the phone but switched off, as TN-HUD's debloat list had it until version 683 */
    static boolean off(Context c) {
        try { return !c.getPackageManager().getApplicationInfo(SAMSUNG, 0).enabled; } catch (android.content.pm.PackageManager.NameNotFoundException none) { return false; }
    }

    /** switches Samsung's app on again, then goes on on the main thread; needs Shizuku */
    static void on(final Context c, final Runnable then) {
        if (!Priv.ready()) { Metro.toast(c, "That needs Shizuku running"); return; }
        Bg.thread(new Runnable() { public void run() {
            Priv.run("pm enable --user 0 " + SAMSUNG);
            final boolean still = off(c);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { if (still) Metro.toast(c, "It could not be switched on"); else then.run(); } });
        } }, "tnhud-routines-on").start();
    }

    /** a routine started it: done without a screen, also while the phone is locked. Only what is offered now */
    public static class Run extends Activity {
        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            String id = getIntent().getStringExtra("do"), did = null; boolean known = false;
            for (String[] f : all(this)) known |= f[0].equals(id);
            if (known) did = Trigger.outside(getApplicationContext(), id, "a Samsung routine");
            if (did == null) Metro.toast(getApplicationContext(), known ? "The routine's action did not run" : "TN-HUD no longer offers this");
            finish();
        }
    }
}
