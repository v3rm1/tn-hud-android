package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import java.util.Locale;

/**
 * Terminal Dock Pipe Chains ("cmd1 | cmd2") and async network dock commands ("db [station]", "food <query|ean>").
 * Examples: "slots | wa Alex", "lastlink | claude", "db | daily", "food oats | copy".
 */
final class DockPipe {
    private DockPipe() { }

    /** splits "a | b" into {a, b} trimmed, or null when not a pipe */
    static String[] splitPipe(String q) {
        if (q == null) return null;
        int i = q.indexOf('|');
        if (i <= 0 || i >= q.length() - 1) return null;
        String left = q.substring(0, i).trim(), right = q.substring(i + 1).trim();
        return left.isEmpty() || right.isEmpty() ? null : new String[]{left, right};
    }

    /** feeds text payload produced by left command into right command */
    static String sink(MetroStart ms, String right, String payload) {
        Context c = ms.l;
        String r = right.trim(), rl = r.toLowerCase(Locale.ROOT);
        String clean = payload == null ? "" : payload.trim();
        if (rl.equals("copy") || rl.equals("clip")) {
            copy(c, clean);
            return "Copied (" + clean.length() + " chars).";
        }
        if (rl.equals("daily")) return Integrations.appendDaily(c, clean);
        if (rl.equals("claude")) return Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", clean);
        if (rl.equals("gem") || rl.equals("gemini")) return Integrations.sendToAi(c, Integrations.PKG_GEMINI, "Gemini", clean);
        if (rl.startsWith("wa ") || rl.startsWith("tg ")) {
            boolean isWa = rl.startsWith("wa ");
            String who = r.substring(3).trim();
            copy(c, clean);
            return "Copied output. " + Integrations.chatJump(c, isWa, who);
        }
        if (rl.equals("note") || rl.equals("todo") || rl.equals("buy")) {
            if (rl.equals("buy")) Shopping.add(c, clean, "");
            Vault.Done d = new Vault.Done() { public void on(String err) { } };
            if (rl.equals("note")) Vault.note(c, clean, d);
            else if (rl.equals("todo")) Vault.todo(c, clean, d);
            else Vault.buy(c, clean, d);
            return "Saved to vault (" + rl + ").";
        }
        String ans = HomeOne.command(ms, r + " " + clean);
        return ans != null ? ans : clean;
    }

    private static void copy(Context c, String s) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("TN-HUD", s));
        } catch (Throwable ignored) { }
    }

    /** handles async dock commands ("db [station]", "food <query|ean>", "syn <w>", "etym <w>", "wiki <q>", "netinfo") */
    static boolean runAsync(final HomeTerminal t, final String q, final String pipeRight) {
        final String w = q.trim().toLowerCase(Locale.ROOT);
        final boolean isDb = w.equals("db") || w.startsWith("db ");
        final boolean isFood = w.startsWith("food ") && w.length() > 5;
        final boolean isSyn = w.startsWith("syn ") && w.length() > 4;
        final boolean isEtym = w.startsWith("etym ") && w.length() > 5;
        final boolean isWiki = w.startsWith("wiki ") && w.length() > 5;
        final boolean isNet = w.equals("netinfo");
        final boolean isLight = w.equals("light");
        final boolean isTrim = w.equals("trim");
        if (!isDb && !isFood && !isSyn && !isEtym && !isWiki && !isNet && !isLight && !isTrim) return false;
        final int my = ++t.asking;
        final String fullCmd = pipeRight == null ? q : q + " | " + pipeRight;
        t.show(my, t.prompt + fullCmd + (isTrim ? "\ntrimming caches\u2026" : "\nfetching\u2026"));
        final String arg = isDb ? (w.length() > 2 ? q.trim().substring(3).trim() : "")
                : isSyn ? q.trim().substring(4).trim()
                : (isNet || isLight || isTrim) ? ""
                : q.trim().substring(5).trim();
        new Thread(new Runnable() { public void run() {
            if (isDb || isSyn || isEtym || isWiki || isNet || isLight || isTrim) {
                final String res = isDb ? DbRail.departures(arg)
                        : isSyn ? WordLookup.synonyms(arg)
                        : isEtym ? WordLookup.etymology(arg)
                        : isWiki ? WordLookup.wiki(arg)
                        : isLight ? PhotoTools.lightForecast()
                        : isTrim ? Care.trimCaches()
                        : NetInfo.fetch();
                t.ms.view.post(new Runnable() { public void run() {
                    String out = pipeRight != null ? sink(t.ms, pipeRight, res) : res;
                    t.show(my, t.prompt + fullCmd + "\n" + out + "\n\n# tap: close");
                } });
            } else {
                final FoodLookup.Item it = FoodLookup.fetch(arg);
                final String res = it == null ? "Product not found: " + arg : it.summary();
                t.ms.view.post(new Runnable() { public void run() {
                    if (pipeRight != null) {
                        String out = it == null ? res : sink(t.ms, pipeRight, res);
                        t.show(my, t.prompt + fullCmd + "\n" + out + "\n\n# tap: close");
                    } else {
                        t.show(my, t.prompt + fullCmd + "\n" + res + "\n\n# tap: close");
                        if (it != null) FoodLookup.showSheet(t.ms.l, it);
                    }
                } });
            }
        } }, "tnhud-dock-net").start();
        return true;
    }
}
