package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.Settings;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * On-demand system-level context bridges for Ask / Gemma 4 E2B.
 * Zero idle overhead: every method runs only when invoked from Ask, pre-filtering
 * raw phone/system data into compact ~500-900 token digests to keep GPU prefill fast.
 */
final class AskBridges {
    private AskBridges() { }

    // ---------------------------------------------------------------- 1. Screen Context (ShadeService)

    /** Returns the captured screen text (from just before Ask opened, or live if ShadeService has another app) */
    static String screenDigest() {
        String txt = ShadeService.lastScreenText;
        String pkg = ShadeService.lastScreenPkg;
        long age = System.currentTimeMillis() - ShadeService.lastScreenAt;
        if (txt == null || txt.isEmpty() || age > 120_000L) {
            String live = ShadeService.captureScreenText();
            if (live != null && !live.isEmpty()) return live;
            return null;
        }
        return "App on screen: " + (pkg == null ? "unknown" : pkg) + "\n" + txt;
    }

    // ---------------------------------------------------------------- 2. UI Pilot (Accessibility + Shizuku)

    static String uiPilotSystemPrompt(String screenTree) {
        return "You are a phone UI pilot. Given the current screen's visible labels and the user's goal, pick ONE single next UI step.\n"
                + "Actions: click (tap a button/item matching target), type (enter text into field matching target), "
                + "scroll_down, scroll_up, back, home, done (goal already achieved or impossible).\n"
                + "Output JSON only: {\"action\":\"...\",\"target\":\"exact visible label\",\"text\":\"only for type\",\"why\":\"short reason\"}.\n\n"
                + "Current screen:\n" + (screenTree == null ? "(unavailable)" : screenTree);
    }

    static org.json.JSONObject uiPilotSchema() throws org.json.JSONException {
        org.json.JSONObject p = new org.json.JSONObject();
        p.put("action", new org.json.JSONObject().put("type", "string").put("enum",
                new org.json.JSONArray().put("click").put("type").put("scroll_down").put("scroll_up").put("back").put("home").put("done")));
        p.put("target", new org.json.JSONObject().put("type", "string"));
        p.put("text", new org.json.JSONObject().put("type", "string"));
        p.put("why", new org.json.JSONObject().put("type", "string"));
        return new org.json.JSONObject().put("type", "object").put("properties", p)
                .put("required", new org.json.JSONArray().put("action").put("why"));
    }

    // ---------------------------------------------------------------- 3. Smart Inbox & NoteLog Triage

    /** Compact per-sender unread digest for Gemma triage or reply drafting */
    static String inboxDigest(Context c) {
        StringBuilder sb = new StringBuilder();
        int n = Link.nKey.length, shown = 0;
        for (int i = 0; i < n && shown < 18; i++) {
            if (!HomeData.comms(i)) continue;
            String title = i < Link.nTitle.length ? Link.nTitle[i] : "";
            String text = i < Link.nText.length ? Link.nText[i] : "";
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            if (title.isEmpty() && text.isEmpty()) continue;
            boolean vip = Vip.is(c, title);
            if (text.length() > 140) text = text.substring(0, 139) + "\u2026";
            sb.append(vip ? "[VIP] " : "").append(title).append(" (").append(shortPkg(pkg)).append("): ").append(text).append('\n');
            shown++;
        }
        return shown == 0 ? "No unread messages in Inbox." : sb.toString().trim();
    }

    private static String shortPkg(String p) {
        if (p == null) return "msg";
        if (p.indexOf("whatsapp") >= 0) return "WhatsApp";
        if (p.indexOf("telegram") >= 0) return "Telegram";
        if (p.indexOf("gm") >= 0 || p.indexOf("mail") >= 0) return "Mail";
        if (p.indexOf("signal") >= 0) return "Signal";
        return p.substring(p.lastIndexOf('.') + 1);
    }

    // ---------------------------------------------------------------- 4. System dumpsys Diagnostics (Shizuku)

    /** Targeted Shizuku dumpsys slice trimmed to ~1800 chars for Gemma diagnosis */
    static String dumpsysDigest(String kind) {
        if (!Priv.ready()) return "System dumpsys diagnostics need Shizuku running.";
        String k = kind == null ? "battery" : kind.toLowerCase(Locale.ROOT);
        String cmd;
        if (k.indexOf("therm") >= 0 || k.indexOf("hot") >= 0 || k.indexOf("heat") >= 0 || k.indexOf("temp") >= 0) {
            cmd = "dumpsys thermalservice 2>/dev/null | head -n 45";
        } else if (k.indexOf("mem") >= 0 || k.indexOf("ram") >= 0 || k.indexOf("lag") >= 0 || k.indexOf("slow") >= 0) {
            cmd = "dumpsys meminfo -s 2>/dev/null | head -n 40";
        } else if (k.indexOf("alarm") >= 0 || k.indexOf("wake") >= 0) {
            cmd = "dumpsys alarm 2>/dev/null | grep -E 'Wakeups:|Top Alarms:' -A 12 | head -n 45";
        } else {
            cmd = "dumpsys batterystats --charged 2>/dev/null | grep -E 'Estimated power use|Uid |All partial wake locks:' -A 12 | head -n 55";
        }
        String out = Priv.run(cmd);
        if (out == null || out.trim().isEmpty()) return "dumpsys returned no output (Shizuku may have timed out).";
        String s = out.trim();
        return s.length() > 2000 ? s.substring(0, 2000) + "\n\u2026" : s;
    }

    // ---------------------------------------------------------------- 5. Clipboard Co-Pilot (ClipVault)

    /** Non-sensitive recent clipboard entries for Gemma */
    static String clipDigest(Context c, int max) {
        ClipVault.capture(c);
        ArrayList<ClipVault.Entry> list = ClipVault.list(c);
        if (list.isEmpty()) return "Clipboard vault is empty.";
        StringBuilder sb = new StringBuilder("Recent clipboard entries (newest first):\n");
        int n = 0;
        for (ClipVault.Entry e : list) {
            if (e.sensitive) continue;
            if (n >= max) break;
            String t = e.text.replace('\r', ' ');
            if (t.length() > 360) t = t.substring(0, 359) + "\u2026";
            sb.append(n + 1).append(". ").append(t).append('\n');
            n++;
        }
        return n == 0 ? "No non-sensitive entries in Clipboard vault." : sb.toString().trim();
    }

    // ---------------------------------------------------------------- 6. Obsidian Vault Local RAG

    /** Searches Markdown files in Vault.ROOT for query terms, returning top 5 compact snippets */
    static String vaultSearch(Context c, String query) {
        if (query == null || query.trim().isEmpty()) return "No search query.";
        String[] terms = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s-]", " ").trim().split("\\s+");
        ArrayList<String> keys = new ArrayList<String>();
        for (String w : terms) if (w.length() >= 3 && !isStop(w)) keys.add(w);
        if (keys.isEmpty()) keys.add(query.toLowerCase(Locale.ROOT).trim());

        File root = new File(Vault.ROOT);
        ArrayList<Object[]> hits = new ArrayList<Object[]>(); // {score, path, snippet}
        if (root.exists() && root.isDirectory()) {
            scanMd(root, root.getAbsolutePath(), keys, hits, 0);
        }
        if (!hits.isEmpty()) {
            Collections.sort(hits, new Comparator<Object[]>() {
                public int compare(Object[] a, Object[] b) { return Integer.compare((Integer) b[0], (Integer) a[0]); }
            });
            StringBuilder sb = new StringBuilder("Obsidian vault matches for \"" + query + "\":\n");
            for (int i = 0; i < hits.size() && i < 5; i++) {
                sb.append("[").append(hits.get(i)[1]).append("]\n").append(hits.get(i)[2]).append("\n\n");
            }
            return sb.toString().trim();
        }
        // Fallback via Termux grep if direct storage access is unavailable
        if (Vault.on(c)) {
            final String[] res = new String[1];
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            String pat = keys.get(0).replace("'", "");
            try {
                Termux.run(c, "grep -rin --include='*.md' -m 2 -C 1 " + Vault.q(pat) + " " + Vault.q(Vault.ROOT) + " 2>/dev/null | head -n 40",
                        new Termux.Result() { public void on(String out, String err, int exit, String e) { res[0] = out; latch.countDown(); } });
                latch.await(6, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Throwable ignored) { }
            if (res[0] != null && !res[0].trim().isEmpty()) {
                String s = res[0].trim().replace(Vault.ROOT + "/", "");
                return s.length() > 1800 ? s.substring(0, 1800) + "\n\u2026" : s;
            }
        }
        return "No Obsidian vault notes matched \"" + query + "\".";
    }

    private static boolean isStop(String w) {
        return w.equals("the") || w.equals("and") || w.equals("for") || w.equals("what") || w.equals("did")
                || w.equals("about") || w.equals("with") || w.equals("from") || w.equals("that") || w.equals("this")
                || w.equals("have") || w.equals("notes") || w.equals("vault") || w.equals("obsidian");
    }

    private static void scanMd(File dir, String base, ArrayList<String> keys, ArrayList<Object[]> hits, int depth) {
        if (depth > 4 || hits.size() > 60) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String nm = f.getName();
            if (nm.startsWith(".")) continue;
            if (f.isDirectory()) { scanMd(f, base, keys, hits, depth + 1); continue; }
            if (!nm.endsWith(".md") || f.length() > 200_000) continue;
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
                StringBuilder snip = new StringBuilder();
                int score = 0;
                int lnNo = 0;
                for (String ln; (ln = r.readLine()) != null && lnNo < 400; lnNo++) {
                    String lo = ln.toLowerCase(Locale.ROOT);
                    int m = 0;
                    for (String k : keys) if (lo.indexOf(k) >= 0) m++;
                    if (m > 0) {
                        score += m;
                        if (snip.length() < 280) {
                            if (snip.length() > 0) snip.append('\n');
                            snip.append(ln.trim());
                        }
                    }
                }
                r.close();
                if (score > 0) {
                    String rel = f.getAbsolutePath().replace(base + "/", "");
                    hits.add(new Object[]{score, rel, snip.toString()});
                }
            } catch (Throwable ignored) { }
        }
    }

    // ---------------------------------------------------------------- 7. Media & Photo EXIF Intelligence

    /** Aggregates EXIF stats (camera model, focal length, ISO, aperture) across recent gallery photos */
    static String exifStats(Context c, String filter) {
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
        if (c.checkSelfPermission(perm) != 0) return "No photo permission granted.";
        long since = System.currentTimeMillis() - 90L * 86400_000L;
        HashMap<String, Integer> models = new HashMap<String, Integer>();
        HashMap<String, Integer> focals = new HashMap<String, Integer>();
        HashMap<String, Integer> isos = new HashMap<String, Integer>();
        HashMap<String, Integer> apertures = new HashMap<String, Integer>();
        int total = 0, fuji = 0;
        boolean wantFuji = filter != null && (filter.toLowerCase(Locale.ROOT).indexOf("x-t50") >= 0 || filter.toLowerCase(Locale.ROOT).indexOf("fuji") >= 0);
        Cursor q = null;
        try {
            q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DATA, MediaStore.Images.Media.DATE_TAKEN},
                    MediaStore.Images.Media.DATE_TAKEN + " >= ?", new String[]{String.valueOf(since)},
                    MediaStore.Images.Media.DATE_TAKEN + " DESC");
            while (q != null && q.moveToNext() && total < 250) {
                long id = q.getLong(0);
                try {
                    Uri u = Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, String.valueOf(id));
                    java.io.InputStream in = c.getContentResolver().openInputStream(u);
                    if (in == null) continue;
                    ExifInterface ex = new ExifInterface(in);
                    in.close();
                    String mod = ex.getAttribute(ExifInterface.TAG_MODEL);
                    if (mod == null) mod = "Unknown";
                    boolean isF = mod.toUpperCase(Locale.ROOT).indexOf("X-T") >= 0 || mod.toUpperCase(Locale.ROOT).indexOf("FUJI") >= 0;
                    if (isF) fuji++;
                    if (wantFuji && !isF) continue;
                    total++;
                    inc(models, mod.trim());
                    String fl = ex.getAttribute(ExifInterface.TAG_FOCAL_LENGTH);
                    if (fl != null) inc(focals, fmtRat(fl) + "mm");
                    String iso = ex.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS);
                    if (iso != null) inc(isos, "ISO " + iso.trim());
                    String ap = ex.getAttribute(ExifInterface.TAG_F_NUMBER);
                    if (ap != null) inc(apertures, "f/" + ap.trim());
                } catch (Throwable ignored) { }
            }
        } catch (Throwable t) {
            return "EXIF scan failed: " + t.getMessage();
        } finally { if (q != null) q.close(); }
        if (total == 0) return wantFuji ? "No Fujifilm X-T50 photos found in the last 90 days." : "No recent photos with EXIF found.";
        return "EXIF STATS (last 90 days · " + total + " analysed" + (fuji > 0 ? ", " + fuji + " Fujifilm" : "") + ")\n"
                + "Cameras: " + topK(models, 4) + "\n"
                + "Focal lengths: " + topK(focals, 5) + "\n"
                + "ISOs: " + topK(isos, 5) + "\n"
                + "Apertures: " + topK(apertures, 5);
    }

    private static void inc(HashMap<String, Integer> m, String k) {
        if (k == null || k.isEmpty()) return;
        Integer v = m.get(k);
        m.put(k, v == null ? 1 : v + 1);
    }

    private static String fmtRat(String s) {
        int sl = s.indexOf('/');
        if (sl <= 0) return s;
        try {
            double a = Double.parseDouble(s.substring(0, sl)), b = Double.parseDouble(s.substring(sl + 1));
            return b == 0 ? s : String.valueOf(Math.round(a / b));
        } catch (Throwable t) { return s; }
    }

    private static String topK(HashMap<String, Integer> m, int k) {
        ArrayList<Map.Entry<String, Integer>> L = new ArrayList<Map.Entry<String, Integer>>(m.entrySet());
        Collections.sort(L, new Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); }
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < L.size() && i < k; i++) {
            if (i > 0) sb.append(", ");
            sb.append(L.get(i).getKey()).append(" (").append(L.get(i).getValue()).append(')');
        }
        return sb.length() == 0 ? "none" : sb.toString();
    }

    // ---------------------------------------------------------------- 8. Deep-Link & System Settings Graph

    /** Resolves deep intents: Android settings panels, Obsidian daily, WhatsApp chat with person, app info */
    static String deepOpen(Context c, String query) {
        if (query == null || query.trim().isEmpty()) return null;
        String l = query.trim().toLowerCase(Locale.ROOT);
        Intent i = null;
        String label = null;
        if (l.indexOf("wifi") >= 0 || l.indexOf("wi-fi") >= 0) {
            i = new Intent(Settings.ACTION_WIFI_SETTINGS); label = "Wi-Fi settings";
        } else if (l.indexOf("bluetooth") >= 0) {
            i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS); label = "Bluetooth settings";
        } else if (l.indexOf("private dns") >= 0 || l.indexOf("network") >= 0) {
            i = new Intent(Settings.ACTION_WIRELESS_SETTINGS); label = "Network settings";
        } else if (l.indexOf("battery settings") >= 0) {
            i = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY); label = "Battery settings";
        } else if (l.indexOf("display settings") >= 0) {
            i = new Intent(Settings.ACTION_DISPLAY_SETTINGS); label = "Display settings";
        } else if (l.indexOf("obsidian daily") >= 0 || l.equals("daily note")) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("obsidian://daily")); label = "Obsidian Daily Note";
        } else if (l.startsWith("whatsapp ")) {
            String who = query.trim().substring(9).trim();
            String[] p = People.person(c, who);
            if (p != null) {
                String num = Plan.number(c, p[0]);
                if (num != null) {
                    String digits = num.replaceAll("[^0-9]", "");
                    i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits));
                    label = "WhatsApp chat with " + p[1];
                }
            }
        } else if (l.startsWith("app info ")) {
            String app = query.trim().substring(9).trim();
            String[] ap = NetCut.app(c, app);
            if (ap != null) {
                i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ap[0]));
                label = "App info: " + ap[1];
            }
        }
        if (i == null) return null;
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opened " + label;
        } catch (Throwable t) {
            return "Couldn't open " + label;
        }
    }

    // ---------------------------------------------------------------- 9. Natural-Language Routine Compiler

    static String routineCompilerPrompt() {
        return "Convert the user's automation rule into JSON for TN-HUD's Trigger engine.\n"
                + "Allowed events: plugged, unplugged, bt:<device>, btoff:<device>, arrive:<place>, leave:<place>, app?:<appName>, appoff?:<appName>.\n"
                + "Allowed actions: social kill switch, restore social apps, ad shield on, ad shield off, wind down, morning radio, "
                + "scene: bedside, scene: front door, scene: desk, big text, calm, normal text, grayscale, dark mode, full colour, "
                + "block <app>, unblock <app>, walk mix, dinner mix, macro <name>.\n"
                + "Output JSON only: {\"event\":\"...\",\"action\":\"...\",\"summary\":\"one-line description\"}.";
    }

    static org.json.JSONObject routineSchema() throws org.json.JSONException {
        org.json.JSONObject p = new org.json.JSONObject();
        p.put("event", new org.json.JSONObject().put("type", "string"));
        p.put("action", new org.json.JSONObject().put("type", "string"));
        p.put("summary", new org.json.JSONObject().put("type", "string"));
        return new org.json.JSONObject().put("type", "object").put("properties", p)
                .put("required", new org.json.JSONArray().put("event").put("action"));
    }
}
