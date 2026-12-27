package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.regex.Pattern;

/**
 * A question someone asked you that is still open after a day comes back on the thread, once, for the rest of that day, with "reply"
 * and "answered" (pref askQ). From the notifications of conversations with one person, kept on the phone for three days. A question is
 * closed when you reply from TN-HUD, when the notification shows your own words after it, and when you write with TN-HUD's keyboard in
 * the chat with them; an answer typed on another keyboard or on the computer can't be seen, hence "answered". question(), due() and the
 * list are pure (AskedTest).
 */
final class Asked {
    private Asked() { }

    static final class Q {
        long at, shown; String pkg, who, text;                     // shown: the day (its midnight) it came back, 0 before
        String keep() { return at + "\t" + shown + "\t" + pkg + "\t" + who + "\t" + text; }
        static Q read(String s) {
            String[] f = s.split("\t", -1); if (f.length != 5) return null; Q q = new Q();
            try { q.at = Long.parseLong(f[0]); q.shown = Long.parseLong(f[1]); } catch (NumberFormatException e) { return null; } q.pkg = f[2]; q.who = f[3]; q.text = f[4]; return q;
        }
    }
    private static final long H = 3600000L, OPEN = 24 * H, KEEP = 72 * H; private static final int MOST = 40;
    private static final Pattern LINK = Pattern.compile("https?://\\S+"), SMALL = Pattern.compile("(?iu)^\\W*(ok|okay|really|oh|huh|what|was|echt|wirklich|right|oder|ne|gell|haha\\w*|lol|how are you|wie geht'?s|wie geht es dir|you there|na)\\W*$");

    /** the question in a message, or null: a sentence that ends in "?" and asks something */
    static String question(String text) {
        if (text == null) return null; String t = LINK.matcher(text).replaceAll(" "), best = null;
        for (String s : t.split("(?<=[.!?\u2026])\\s+|\\n")) {
            s = s.trim();
            if (s.matches("(?s).*\\?[\\p{So}\\p{Cn}\\s)]*$") && s.replaceAll("[^\\p{L}\\p{N}]", "").length() >= 6 && !SMALL.matcher(s).matches()) best = s;
        }
        return best;
    }
    /** to be shown now: a day old, not three, by day, and only on one day */
    static boolean due(Q q, long now, long midnight) { return now - q.at >= OPEN && now - q.at < KEEP && now >= midnight + 9 * H && (q.shown == 0 || q.shown == midnight); }

    static ArrayList<Q> list(String s, long now) { ArrayList<Q> L = new ArrayList<Q>(); for (String l : s.split("\n")) { Q q = Q.read(l); if (q != null && now - q.at < KEEP) L.add(q); } return L; }
    /** their newest question in place of the one before */
    static void put(ArrayList<Q> L, Q n) {
        for (Q q : L) if (q.pkg.equals(n.pkg) && q.who.equals(n.who)) { if (q.at >= n.at || q.text.equals(n.text)) return; L.remove(q); break; }
        L.add(n);
        while (L.size() > MOST) L.remove(0);
    }
    /** true when something was closed; who null: anyone of that app */
    static boolean close(ArrayList<Q> L, String pkg, String who, long before) {
        boolean had = false;
        for (int i = L.size() - 1; i >= 0; i--) {
            Q q = L.get(i);
            if (q.pkg.equals(pkg) && (who == null || q.who.equals(who)) && q.at <= before) { L.remove(i); had = true; }
        }
        return had;
    }

    // ---------------------------------------------------------------- on the phone
    static boolean on(Context c) { return Prefs.of(c).getBoolean("askQ", true); }
    private static ArrayList<Q> read(Context c) { return list(Prefs.str(c, "askQs", ""), System.currentTimeMillis()); }
    private static void keep(Context c, ArrayList<Q> L) {
        StringBuilder b = new StringBuilder();
        for (Q q : L) b.append(q.keep()).append('\n');
        Prefs.of(c).edit().putString("askQs", b.toString()).apply();
    }

    /** every push from Link */
    static synchronized void seen(Context c) {
        if (!on(c)) return; ArrayList<Q> L = read(c); String was = Prefs.str(c, "askQs", ""); long now = System.currentTimeMillis();
        for (int i = 0; i < Link.nKey.length; i++) {
            if (i < Link.nVis.length && Link.nVis[i] < 0 || i >= Link.nReply.length || !Link.nReply[i]) continue;
            String title = People.sender(Moments.str(Link.nTitle, i)), pkg = Moments.str(Link.nPkg, i), who = People.msgSender(i);
            if (title == null) continue;
            if (who == null) { close(L, pkg, title, now); continue; }                          // the last words are your own
            if (!who.equals(title) || Moments.str(Link.nTitle, i).contains(": ")) continue;     // a group: a question there is seldom for you alone
            String text = question(Moments.str(Link.nText, i));
            long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (text == null || at <= 0 || now - at > KEEP || Prefs.str(c, "askQlast_" + pkg + who, "").equals(text)) continue;
            Q q = new Q(); q.at = at; q.pkg = NoteLog.clean(pkg); q.who = NoteLog.clean(who); q.text = NoteLog.clean(text); put(L, q);
        }
        StringBuilder b = new StringBuilder(); for (Q q : L) b.append(q.keep()).append('\n'); if (!b.toString().equals(was)) keep(c, L);
    }
    /** answered: from TN-HUD, by the keyboard, or because you say so */
    static synchronized void answered(Context c, String pkg, String who) {
        // its notification may still be there
        ArrayList<Q> L = read(c);
        android.content.SharedPreferences.Editor e = Prefs.of(c).edit();
        for (Q q : L) if (q.pkg.equals(pkg) && (who == null || q.who.equals(who))) e.putString("askQlast_" + pkg + q.who, q.text);
        if (close(L, pkg, who, System.currentTimeMillis())) { e.apply(); keep(c, L); Link.changed(); }
    }
    static void replied(Context c, String key) {
        int i = Options.index(key);
        if (i >= 0) { String who = People.sender(Moments.str(Link.nTitle, i)); if (who != null) answered(c, Moments.str(Link.nPkg, i), who); }
    }

    /** TN-HUD's keyboard is closing in an app after something was written there: if the chat on the screen is with someone who asked, that is the answer */
    static void wrote(final Context c0, final String pkg) {
        final Context c = c0.getApplicationContext(); if (pkg == null || !on(c)) return; boolean any = false; for (Q q : read(c)) if (q.pkg.equals(pkg)) any = true; if (!any) return;
        Bg.run(new Runnable() { public void run() {
            String s = ShadeService.captureScreenText(); if (s == null || !s.startsWith("App on screen: " + pkg)) return; String[] ln = s.split("\n");
            // the name at the top of the chat
            for (Q q : read(c)) if (q.pkg.equals(pkg)) for (int i = 1; i < Math.min(ln.length, 9); i++) if (ln[i].replaceFirst("^\\[(BTN|INPUT)\\] ", "").trim().equals(q.who)) {
                answered(c, pkg, q.who);
                break;
            }
        } });
    }

    static synchronized ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>();
        if (!on(c)) return R;
        ArrayList<Q> L = read(c);
        long now = System.currentTimeMillis(), day = HomeData.dayStart();
        boolean marked = false;
        for (final Q q : L) {
            if (!due(q, now, day)) continue; if (q.shown == 0) { q.shown = day; marked = true; }
            HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.SCRIPT;
            e.script = "asked " + q.pkg + q.who;
            e.at = Math.max(day + 9 * H, q.at + OPEN);
            e.end = HomeData.dayAt(1) - 1;
            e.col = MetroIcons.app(c, q.pkg);
            e.title = q.who;
            e.sub = "asked: \u201c" + q.text + "\u201d";
            e.side = "still open";
            e.open = new Runnable() { public void run() { reply(c, ms, q); } }; e.own = new Options.Opts(); e.own.add("reply", e.open);
            Runnable done = new Runnable() { public void run() { answered(c, q.pkg, q.who); } }; e.own.add("answered", done); e.clear = done;
            e.own.add("make it a task", new Runnable() { public void run() { Tasks.add(c, "Answer " + q.who + ": " + q.text); Metro.toast(c, "Task added"); answered(c, q.pkg, q.who); } }); R.add(e);
        }
        if (marked) keep(c, L); return R;
    }
    /** its notification's reply while there is one, else the chat, else the app */
    private static void reply(Context c, MetroStart ms, Q q) {
        for (int i = 0; i < Link.nKey.length; i++) if (ms != null && q.pkg.equals(Link.nPkg[i]) && q.who.equals(People.sender(Moments.str(Link.nTitle, i))) && i < Link.nReply.length && Link.nReply[i]) {
            HomeOne.replySheet(ms, i);
            return;
        }
        if (q.pkg.startsWith("com.whatsapp") && Integrations.write(c, q.who, "") == null) return;
        android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(q.pkg); if (i != null) Options.go(c, i);
    }
}
