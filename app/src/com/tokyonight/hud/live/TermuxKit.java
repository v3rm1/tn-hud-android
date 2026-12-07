package com.tokyonight.hud.live;

import android.content.Context;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;

/**
 * Things to do with Termux from the launcher (all through Termux's RUN_COMMAND, see Termux.java):
 *   SNIPPETS  ready-made commands: in the "$" pop-up (type "$" or "$ weather"), as quickhack daemons, and on shell tiles.
 *             "bg" ones run quietly and their output comes back; "session" ones open a Termux session in front.
 *   scripts   anything in ~/.shortcuts (the Termux:Widget folder) is listed as a daemon too; "install TN-HUD scripts"
 *             puts a few there to start from.
 *   shell tile (MetroStart.K_SHELL) runs its command when you tap it and every 15 minutes while start is on screen,
 *             and shows the last output in mono.
 * Needs only curl and coreutils for most; the toolkit snippet installs the rest (fortune, cowsay, figlet, cmatrix, htop, fastfetch).
 */
final class TermuxKit {
    private TermuxKit() { }

    /** {name, what it does, command, "bg" | "session"} */
    static final String[][] SNIPPETS = {
        {"weather", "one line of weather here (wttr.in)", "curl -s 'wttr.in/?format=%l:+%c+%t+%w+%p'; echo", "bg"},
        {"forecast", "three days as ASCII art", "curl -s 'wttr.in/?0QnT'", "bg"},
        {"moon", "the Moon tonight in ASCII", "curl -s 'wttr.in/Moon?T' | head -24", "bg"},
        {"my ip", "public address and where it looks like you are", "curl -s ipinfo.io | grep -E '\"(ip|city|country|org)\"' | tr -d '\",'", "bg"},
        {"ping", "latency to 1.1.1.1", "ping -c 4 1.1.1.1 | tail -2", "bg"},
        {"speed", "download speed (25 MB from Cloudflare)", "curl -o /dev/null -s -w '%{speed_download}' 'https://speed.cloudflare.com/__down?bytes=25000000' | awk '{printf \"%.1f Mbit/s\\n\", $1*8/1000000}'", "bg"},
        {"sysinfo", "fastfetch, or uname without it", "if command -v fastfetch >/dev/null; then fastfetch --pipe -l none; else uname -a; uptime; fi", "bg"},
        {"disk", "storage use", "df -h /data /storage/emulated 2>/dev/null | awk 'NR==1||/\\//'", "bg"},
        {"fortune", "a fortune, told by a cow", "if command -v fortune >/dev/null; then fortune | (command -v cowsay >/dev/null && cowsay || cat); else echo 'pkg install fortune cowsay'; fi", "bg"},
        {"banner", "the time in big letters", "if command -v figlet >/dev/null; then figlet -f small \"$(date +%H:%M)\"; else date +%H:%M; fi", "bg"},
        {"cal", "this month", "cal 2>/dev/null || date", "bg"},
        {"breach", "a quick look at the local subnet (harmless, for show)",
            "c='\\033[38;2;125;207;255m'; m='\\033[38;2;187;154;247m'; r='\\033[38;2;247;118;142m'; g='\\033[38;2;158;206;106m'; z='\\033[0m';"
            + " for s in 'connecting' 'listing hosts' 'probing ports' 'reading banners' 'collecting results' 'closing'; do"
            + " printf \"$c> %-28s$z\" \"$s\"; for i in 1 2 3 4 5 6 7 8; do printf \"$m%02X $z\" $((RANDOM%256)); sleep 0.08; done; printf \"$g OK$z\\n\"; done;"
            + " printf \"\\n$r  SCAN COMPLETE  $z  $(date +%T)\\n\\n\"; read -n1 -p 'any key to close' _", "session"},
        {"matrix", "the green rain (cmatrix)", "command -v cmatrix >/dev/null && cmatrix -b -C cyan || { echo 'pkg install cmatrix'; read -n1 _; }", "session"},
        {"htop", "processes, live", "command -v htop >/dev/null && htop || top", "session"},
        {"toolkit", "install curl, fortune, cowsay, figlet, cmatrix, htop, fastfetch", "pkg update -y && pkg install -y curl fortune cowsay figlet cmatrix htop fastfetch; echo; read -n1 -p 'done, any key' _", "session"},
        {"scripts", "install TN-HUD scripts into ~/.shortcuts", "", "bg"},
    };

    /** the starter scripts "install TN-HUD scripts" writes (name, body) */
    static final String[][] SCRIPTS = {
        {"tn-weather", "curl -s 'wttr.in/?format=%l:+%c+%t+%w'; echo"},
        {"tn-ip", "curl -s ifconfig.me; echo"},
        {"tn-backup-photos", "termux-setup-storage >/dev/null 2>&1; mkdir -p ~/storage/shared/Backups; tar czf ~/storage/shared/Backups/dcim-$(date +%F).tgz -C ~/storage/dcim Camera 2>/dev/null && echo saved || echo 'no camera folder'"},
        {"tn-update", "pkg update -y && pkg upgrade -y && echo up to date"},
        {"tn-git-pull", "for d in ~/projects/*/.git; do (cd \"${d%/.git}\" && echo \"== ${PWD##*/}\" && git pull --ff-only 2>&1 | tail -1); done"},
    };

    static String[] byName(String name) {
        for (String[] s : SNIPPETS) if (s[0].equals(name)) return s;
        return null;
    }

    static String installScripts() {
        StringBuilder b = new StringBuilder("mkdir -p ~/.shortcuts && cd ~/.shortcuts");
        for (String[] s : SCRIPTS)
            b.append(" && printf '%s\\n' '#!/data/data/com.termux/files/usr/bin/bash' '").append(s[1].replace("'", "'\\''")).append("' > ").append(s[0])
             .append(" && chmod +x ").append(s[0]);
        return b.append(" && ls -1 ~/.shortcuts").toString();
    }

    /** run a snippet: output into done (bg), or a session in front */
    static void run(Context c, String[] s, Termux.Result done) {
        String cmd = "scripts".equals(s[0]) ? installScripts() : s[2];
        if ("breach".equals(s[0])) MetroFx.pattern(c, MetroFx.BREACH);
        if ("session".equals(s[3])) Termux.session(c, cmd);
        else Termux.run(c, cmd, done);
    }

    /** strip terminal colour codes for display */
    static String plain(String s) { return s == null ? "" : s.replaceAll("\u001B\\[[0-9;?]*[A-Za-z]", "").replace("\r", ""); }

    // ---- shell tiles: last output per command
    static final HashMap<String, String> out = new HashMap<String, String>();
    static final HashMap<String, Long> at = new HashMap<String, Long>();
    static final java.util.HashSet<String> busy = new java.util.HashSet<String>();

    /** refresh a tile's command if it's older than maxAge; redraw runs when the output arrives */
    static void refresh(final Context c, final String cmd, long maxAge, final Runnable redraw) {
        if (cmd == null || cmd.isEmpty() || busy.contains(cmd) || !Termux.installed(c) || !Termux.allowed(c)) return;
        Long t = at.get(cmd);
        if (t != null && System.currentTimeMillis() - t < maxAge) return;
        busy.add(cmd);
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String o, String e, int exit, String err) {
                busy.remove(cmd);
                out.put(cmd, err != null ? "! " + err : plain(o.isEmpty() ? e : o).trim());
                at.put(cmd, System.currentTimeMillis());
                if (redraw != null) redraw.run();
            } });
        } catch (Throwable e) { busy.remove(cmd); out.put(cmd, "! Termux refused (allow-external-apps)"); at.put(cmd, System.currentTimeMillis()); }
    }

    // ---- daemon scheduler: a shell tile's command can run by itself (pref msDmn_<url-encoded command> = trigger)
    static final String[] TRIGGERS = {"never", "every 15 minutes", "every hour", "every 6 hours", "when charging starts", "when Wi-Fi connects"};
    static final long[] EVERY = {0, 15 * 60000L, 3600000L, 6 * 3600000L, 0, 0};

    static String key(String cmd) { try { return "msDmn_" + java.net.URLEncoder.encode(cmd, "UTF-8"); } catch (Exception e) { return "msDmn_" + cmd.hashCode(); } }
    static int trigger(android.content.SharedPreferences sp, String cmd) { return sp.getInt(key(cmd), 0); }

    /** called every minute (timers) and on events (4 charging, 5 Wi-Fi) by ShadeService; runs what's due in the background */
    /** the msDmn_ entries, read once and again only when one of them changes: getAll copied the whole settings file
     *  every minute */
    static volatile java.util.Map<String, Integer> dmn;
    static android.content.SharedPreferences.OnSharedPreferenceChangeListener dmnL;

    static synchronized java.util.Map<String, Integer> daemons(android.content.SharedPreferences sp) {
        if (dmnL == null) {
            dmnL = new android.content.SharedPreferences.OnSharedPreferenceChangeListener() {
                public void onSharedPreferenceChanged(android.content.SharedPreferences p, String k) { if (k == null || k.startsWith("msDmn_")) dmn = null; }
            };
            sp.registerOnSharedPreferenceChangeListener(dmnL);
        }
        java.util.Map<String, Integer> m = dmn;
        if (m == null) {
            m = new java.util.HashMap<String, Integer>();
            for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) if (e.getKey().startsWith("msDmn_") && e.getValue() instanceof Integer) m.put(e.getKey(), (Integer) e.getValue());
            dmn = m;
        }
        return m;
    }

    static void tick(Context c, int event) {
        android.content.SharedPreferences sp = Prefs.of(c);
        long now = System.currentTimeMillis();
        for (java.util.Map.Entry<String, Integer> e : daemons(sp).entrySet()) {
            int tr = (Integer) e.getValue();
            String cmd;
            try { cmd = java.net.URLDecoder.decode(e.getKey().substring(6), "UTF-8"); } catch (Exception x) { continue; }
            boolean due = event > 0 ? tr == event : tr >= 1 && tr <= 3 && now - sp.getLong("msDmnAt_" + e.getKey().substring(6), 0) >= EVERY[tr];
            if (!due) continue;
            sp.edit().putLong("msDmnAt_" + e.getKey().substring(6), now).apply();
            at.remove(cmd);
            refresh(c, cmd, 0, null);
        }
    }

    /** output in a Metro sheet (mono, scrolls) */
    static void show(HudLauncher l, String title, String text) {
        TextView t = new TextView(l);
        t.setText(plain(text));
        t.setTypeface(l.mono);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        t.setTextColor(Metro.TEXT);
        t.setHorizontallyScrolling(true);
        android.widget.HorizontalScrollView h = new android.widget.HorizontalScrollView(l);
        h.addView(t);
        LinearLayout box = new LinearLayout(l);
        int p = Math.round(16 * l.getResources().getDisplayMetrics().density);
        box.setPadding(p, 0, p, p / 2);
        box.addView(h);
        l.glass().sheet(title, box, new String[]{"close"}, null).show();
    }

    /** run a bg snippet and show what it printed */
    static void runAndShow(final HudLauncher l, final String[] s) {
        if (!Termux.installed(l)) { Metro.toast(l, "Termux isn't installed (F-Droid build)"); return; }
        if (!Termux.allowed(l)) { l.requestPermissions(new String[]{Termux.PERM}, HudLauncher.RC_TERMUX); return; }
        if ("session".equals(s[3])) { try { run(l, s, null); } catch (Throwable e) { Metro.toast(l, "Termux refused: allow-external-apps"); } return; }
        Metro.toast(l, "$ " + s[0] + " …");
        try {
            run(l, s, new Termux.Result() { public void on(final String o, final String e, final int exit, final String err) {
                l.runOnUiThread(new Runnable() { public void run() { show(l, "$ " + s[0], err != null ? "! " + err : (o.isEmpty() ? e : o) + "\n[exit " + exit + "]"); } });
            } });
        } catch (Throwable e) { Metro.toast(l, "Termux refused: allow-external-apps"); }
    }

    /** your ~/.shortcuts scripts, listed, then run the one you pick */
    static void scripts(final HudLauncher l) {
        if (!Termux.installed(l) || !Termux.allowed(l)) { runAndShow(l, byName("weather")); return; }
        try {
            Termux.run(l, "ls -1 ~/.shortcuts 2>/dev/null", new Termux.Result() { public void on(final String o, String e, int exit, String err) {
                l.runOnUiThread(new Runnable() { public void run() {
                    final java.util.ArrayList<String> names = new java.util.ArrayList<String>();
                    for (String n : o.split("\n")) if (!n.trim().isEmpty()) names.add(n.trim());
                    if (names.isEmpty()) { Metro.toast(l, "~/.shortcuts is empty: try the “scripts” job"); return; }
                    l.glass().list("~/.shortcuts", names.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
                        String n = names.get(w);
                        runAndShow(l, new String[]{n, "", "bash ~/.shortcuts/'" + n.replace("'", "") + "'", "bg"});
                    } }).show();
                } });
            } });
        } catch (Throwable e) { Metro.toast(l, "Termux refused: allow-external-apps"); }
    }
}
