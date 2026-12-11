package com.tokyonight.hud.live;

import android.content.Context;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;


/**
 * Things to do with Termux from the launcher (all through Termux's RUN_COMMAND, see Termux.java):
 *   SNIPPETS  ready-made commands: in the "$" pop-up (type "$" or "$ weather").
 *             "bg" ones run quietly and their output comes back; "session" ones open a Termux session in front.
 *   scripts   anything in ~/.shortcuts (the Termux:Widget folder) is listed as a daemon too; "install TN-HUD scripts"
 *             puts a few there to start from.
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
        // security checks (Guard; they also run every six hours and their alerts reach the security row)
        {"lan", "devices on your Wi-Fi; new ones flagged (nmap)", Guard.LAN, "bg"},
        {"leak", "your public address, and whether the VPN leaks through your provider", Guard.LEAK, "bg"},
        {"certs", "sites signed by the issuer they were pinned to (openssl; ~/.tnhud/sec/hosts.txt)", Guard.CERTS, "bg"},
        {"tamper", "files that start things in Termux, changed or removed (sha256sum)", Guard.TAMPER, "bg"},
        {"vault", "encrypt the shared Vault folder with age and remove the plain copy", Guard.VAULT, "session"},
        {"unvault", "open Vault.tar.age back into the Vault folder", Guard.UNVAULT, "session"},
        {"sectools", "install nmap, openssl and age", Guard.TOOLS, "session"},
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
        if ("lan".equals(s[0]) || "leak".equals(s[0])) cmd = Guard.env(c) + cmd;   // the Wi-Fi subnet and whether a VPN is on
        if ("breach".equals(s[0])) MetroFx.pattern(c, MetroFx.BREACH);
        if ("session".equals(s[3])) Termux.session(c, cmd);
        else Termux.run(c, cmd, done);
    }

    /** strip terminal colour codes for display */
    static String plain(String s) { return s == null ? "" : s.replaceAll("\u001B\\[[0-9;?]*[A-Za-z]", "").replace("\r", ""); }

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
