package com.tokyonight.hud.live;

import android.content.Context;

/**
 * The university GPU server from the phone, read-only, for Ask ("is the sweep done?", "how much GPU is free?").
 *   key       a key of the phone's own, made in Termux (~/.ssh/tnhud_uni, ed25519); its private half never leaves Termux.
 *             The public half is written to TN-HUD's app folder (Android/data/…/files/tnhud_uni.pub) so it can be
 *             added to the server from a computer, where authorized_keys pins it to a forced command
 *             (restrict,command="~/bin/tnhud-ro") that answers only a fixed list of checks.
 *   host      the address, user and host key come from a file put in the same folder (uni_host.txt: "user@host" on the
 *             first line, then known_hosts lines), so the host key is pinned (StrictHostKeyChecking yes), never
 *             accepted blindly.
 *   network   the server is reached through eduVPN; with no VPN up, Ask says so and offers to open eduVPN.
 * Checks: status (GPUs, containers, queues), gpu, queue, fail (failed jobs), disk.
 */
final class Uni {
    private Uni() { }

    static final String[] CHECKS = {"status", "gpu", "queue", "fail", "disk"};
    static final String[] VPN_PKGS = {"org.eduvpn.app", "nl.eduvpn.app", "org.letsconnect_vpn.app"};

    static java.io.File dir(Context c) { java.io.File d = c.getExternalFilesDir(null); if (d != null) d.mkdirs(); return d; }

    static String host(Context c) {
        try {
            java.io.File f = new java.io.File(dir(c), "uni_host.txt");
            if (!f.exists()) return null;
            String[] L = read(f).split("\n");
            return L.length > 0 && L[0].trim().matches("[A-Za-z0-9._-]+@[A-Za-z0-9.:_-]+") ? L[0].trim() : null;
        } catch (Throwable t) { return null; }
    }

    static String knownHosts(Context c) {
        try {
            StringBuilder b = new StringBuilder();
            String[] L = read(new java.io.File(dir(c), "uni_host.txt")).split("\n");
            for (int i = 1; i < L.length; i++) if (L[i].trim().matches("[^'\\\\]+ (ssh-ed25519|ecdsa-sha2-nistp256|ssh-rsa) [A-Za-z0-9+/=]+.*")) b.append(L[i].trim()).append('\n');
            return b.toString();
        } catch (Throwable t) { return ""; }
    }

    static String read(java.io.File f) throws java.io.IOException {
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        try { byte[] b = new byte[(int) Math.min(f.length(), 65536)]; int n = in.read(b); return new String(b, 0, Math.max(0, n), "UTF-8"); } finally { in.close(); }
    }

    static boolean ready(Context c) { return Prefs.of(c).getBoolean("uniKey", false) && host(c) != null; }

    /** make the key (if there is none) and the ssh config in Termux; done gets the public key or an error */
    static void setup(final Context c, final Termux.Result done) {
        String h = host(c);
        if (h == null) { done.on("", "", -1, "No server address yet: uni_host.txt is missing in TN-HUD's app folder."); return; }
        int at = h.indexOf('@');
        String user = h.substring(0, at), addr = h.substring(at + 1);
        String kh = knownHosts(c);
        if (kh.isEmpty()) { done.on("", "", -1, "uni_host.txt has no host key: the server can't be pinned, so nothing is set up."); return; }
        String cmd = "set -e\n"
                + "command -v ssh >/dev/null || pkg install -y openssh >/dev/null 2>&1\n"
                + "mkdir -p ~/.ssh && chmod 700 ~/.ssh\n"
                + "[ -f ~/.ssh/tnhud_uni ] || ssh-keygen -q -t ed25519 -N '' -C tnhud-phone -f ~/.ssh/tnhud_uni\n"
                + "printf '%s' '" + kh.replace("'", "") + "' > ~/.ssh/tnhud_known_hosts\n"
                + "printf 'Host tnhud-uni\\n  HostName " + addr + "\\n  User " + user + "\\n  IdentityFile ~/.ssh/tnhud_uni\\n  IdentitiesOnly yes\\n"
                + "  StrictHostKeyChecking yes\\n  UserKnownHostsFile ~/.ssh/tnhud_known_hosts\\n  ConnectTimeout 8\\n  BatchMode yes\\n' > ~/.ssh/tnhud_uni.conf\n"
                + "cat ~/.ssh/tnhud_uni.pub\n";
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e2) {
                String pub = out.trim();
                if (exit == 0 && pub.startsWith("ssh-ed25519 ")) {
                    try {
                        java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(dir(c), "tnhud_uni.pub"));
                        o.write((pub + "\n").getBytes("UTF-8")); o.close();
                    } catch (Throwable ignored) { }
                    Prefs.of(c).edit().putBoolean("uniKey", true).apply();
                }
                done.on(out, err, exit, e2);
            } });
        } catch (Throwable t) { done.on("", "", -1, "Termux refused: " + Termux.SETUP); }
    }

    static boolean vpnUp(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    static android.content.Intent vpnApp(Context c) {
        for (String p : VPN_PKGS) { android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(p); if (i != null) return i; }
        return null;
    }

    /** run one of the checks on the server (the forced command there decides what it may do) */
    static void check(Context c, String what, Termux.Result r) {
        String w = "status";
        for (String k : CHECKS) if (k.equalsIgnoreCase(what)) w = k;
        Termux.run(c, "ssh -F ~/.ssh/tnhud_uni.conf tnhud-uni " + w, r);
    }
}
