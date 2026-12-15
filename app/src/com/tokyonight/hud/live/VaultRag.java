package com.tokyonight.hud.live;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * Full Obsidian Vault RAG + dedicated Gemma memory subfolder (<Vault.ROOT>/phone/gemma/):
 *   - phone/gemma/Memory.md   : persistent facts/preferences Gemma remembers across sessions
 *   - phone/gemma/*.md        : any custom knowledge/context notes dropped for Gemma (2x rank boost)
 *   - Entire <Vault.ROOT>     : full-vault Markdown RAG (Papers, Photography, Recipes, phone, daily, projects)
 * Uses direct file I/O when readable and falls back seamlessly to Termux (RUN_COMMAND) which always has
 * full read/write access to <Vault.ROOT> and syncs via ~/bin/obsync.
 */
final class VaultRag {
    private VaultRag() { }

    static final String GEMMA_REL = "phone/gemma";
    static final String GEMMA_DIR = Vault.ROOT + "/" + GEMMA_REL + "/";
    static final String MEMORY_FILE = "gemma/Memory.md";
    static final String NOTES_FILE = "gemma/Notes.md";

    private static volatile String cachedMemory = "";
    private static volatile long cachedMemoryAt = 0L;

    /** Ensures phone/gemma/Memory.md exists and appends a remembered fact, syncing via obsync */
    static String remember(Context c, String fact) {
        if (fact == null || fact.trim().isEmpty()) return "Nothing to remember.";
        String clean = Vault.one(fact);
        if (!Vault.on(c)) return "Obsidian vault sync needs Termux set up (Settings › Obsidian).";
        String line = "- " + Vault.today() + " " + clean;
        String cmd = "mkdir -p " + Vault.q(GEMMA_DIR)
                + " && f=" + Vault.q(GEMMA_DIR + "Memory.md")
                + " && [ -f \"$f\" ] || printf '# GHOST Memory\\n\\n' > \"$f\""
                + " && printf '%s\\n' " + Vault.q(line) + " >> \"$f\""
                + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)";
        try {
            Termux.run(c, cmd, null);
            cachedMemoryAt = 0L;
            return "Stored in Obsidian " + GEMMA_REL + "/Memory.md: " + clean;
        } catch (Throwable t) {
            return "Couldn't write to phone/gemma/Memory.md: " + t.getMessage();
        }
    }

    /** Reads compact recent entries from phone/gemma/Memory.md (cached 5 min; non-blocking on main thread) */
    static String memorySnippet(final Context c) {
        long now = System.currentTimeMillis();
        if (now - cachedMemoryAt < 300_000L && !cachedMemory.isEmpty()) return cachedMemory;
        String raw = readDirect(new File(GEMMA_DIR + "Memory.md"), 1200);
        if ((raw == null || raw.isEmpty()) && Vault.on(c)) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                cachedMemoryAt = now - 280_000L; // retry soon once async fetch lands
                new Thread(new Runnable() { public void run() {
                    String r = runTermuxSync(c, "tail -n 25 " + Vault.q(GEMMA_DIR + "Memory.md") + " 2>/dev/null", 4);
                    if (r != null && !r.trim().isEmpty()) {
                        String s = r.trim();
                        cachedMemory = s.length() > 900 ? s.substring(s.length() - 900) : s;
                        cachedMemoryAt = System.currentTimeMillis();
                    }
                } }, "rag-mem").start();
                return cachedMemory;
            }
            raw = runTermuxSync(c, "tail -n 25 " + Vault.q(GEMMA_DIR + "Memory.md") + " 2>/dev/null", 4);
        }
        if (raw != null && !raw.trim().isEmpty()) {
            String s = raw.trim();
            if (s.length() > 900) s = s.substring(s.length() - 900);
            cachedMemory = s;
            cachedMemoryAt = now;
            return s;
        }
        return "";
    }

    /** Full RAG across phone/gemma/ (boosted) + entire Obsidian vault (<Vault.ROOT>) */
    static String retrieve(Context c, String query, int maxChunks) {
        if (query == null || query.trim().isEmpty()) return "No RAG query.";
        ArrayList<String> terms = extractTerms(query);
        if (terms.isEmpty()) return "No searchable terms in query.";

        // 1. Try direct Java scan first (instant when storage is readable)
        File root = new File(Vault.ROOT);
        ArrayList<Object[]> chunks = new ArrayList<Object[]>(); // {score, relPath, heading, text}
        if (root.exists() && root.isDirectory()) {
            File[] probe = root.listFiles();
            if (probe != null && probe.length > 0) {
                scanDir(root, root.getAbsolutePath(), terms, chunks, 0);
            }
        }
        if (!chunks.isEmpty()) {
            return formatChunks(query, chunks, maxChunks);
        }

        // 2. Full-vault Termux RAG (always has full read access to the entire Obsidian vault)
        if (!Vault.on(c)) {
            return "Obsidian vault is not accessible (enable Termux + vault sync in Settings).";
        }
        // Fast POSIX grep across phone/gemma first (boosted), then full vault
        String pat = joinRegex(terms);
        String cmd = "ROOT=" + Vault.q(Vault.ROOT) + "; "
                + "echo '=== GEMMA ==='; "
                + "[ -d \"$ROOT/phone/gemma\" ] && grep -rinE --include='*.md' -m 4 -C 2 " + Vault.q(pat) + " \"$ROOT/phone/gemma\" 2>/dev/null | head -n 45; "
                + "echo '=== VAULT ==='; "
                + "grep -rinE --include='*.md' --exclude-dir='.git' --exclude-dir='.obsidian' --exclude-dir='.trash' -m 2 -C 1 " + Vault.q(pat) + " \"$ROOT\" 2>/dev/null | head -n 70";
        String out = runTermuxSync(c, cmd, 8);
        if (out == null || out.trim().isEmpty()) return "No Obsidian vault notes matched \"" + query + "\".";
        String cleaned = out.replace(Vault.ROOT + "/", "").trim();
        if (cleaned.equals("=== GEMMA ===\n=== VAULT ===") || cleaned.equals("=== GEMMA ===\n\n=== VAULT ===")) {
            return "No Obsidian vault notes matched \"" + query + "\".";
        }
        return cleaned.length() > 2400 ? cleaned.substring(0, 2400) + "\n\u2026" : cleaned;
    }

    /** Lists files inside phone/gemma/ and total vault status */
    static String status(Context c) {
        String mem = memorySnippet(c);
        String files = null;
        File gd = new File(GEMMA_DIR);
        if (gd.exists() && gd.isDirectory()) {
            File[] fs = gd.listFiles();
            if (fs != null && fs.length > 0) {
                StringBuilder sb = new StringBuilder();
                for (File f : fs) { if (sb.length() > 0) sb.append(", "); sb.append(f.getName()); }
                files = sb.toString();
            }
        }
        if (files == null && Vault.on(c)) {
            files = runTermuxSync(c, "mkdir -p " + Vault.q(GEMMA_DIR) + " && ls -1 " + Vault.q(GEMMA_DIR) + " 2>/dev/null | tr '\\n' ', '", 4);
        }
        StringBuilder b = new StringBuilder("OBSIDIAN RAG · GHOST\n");
        b.append("Subfolder: ").append(GEMMA_REL).append("/\n");
        b.append("Files: ").append(files == null || files.trim().isEmpty() ? "(empty — say 'remember ...' to start Memory.md)" : files.trim()).append('\n');
        b.append("Scope: full vault (").append(Vault.ROOT).append(") with 2x boost on ").append(GEMMA_REL).append("/\n");
        b.append("Bridge: ").append(Vault.on(c) ? "Termux + obsync online" : "Termux vault off");
        if (!mem.isEmpty()) b.append("\n\nRECENT MEMORY:\n").append(mem);
        return b.toString();
    }

    static ArrayList<String> extractTerms(String query) {
        String[] raw = query.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\u00c0-\\u017e\\s-]", " ").trim().split("\\s+");
        ArrayList<String> out = new ArrayList<String>();
        for (String w : raw) {
            if (w.length() < 3 || isStop(w)) continue;
            if (!out.contains(w)) out.add(w);
        }
        if (out.isEmpty() && query.trim().length() >= 2) out.add(query.toLowerCase(Locale.ROOT).trim());
        return out;
    }

    private static boolean isStop(String w) {
        return w.equals("the") || w.equals("and") || w.equals("for") || w.equals("what") || w.equals("did")
                || w.equals("about") || w.equals("with") || w.equals("from") || w.equals("that") || w.equals("this")
                || w.equals("have") || w.equals("notes") || w.equals("vault") || w.equals("obsidian") || w.equals("rag")
                || w.equals("search") || w.equals("find") || w.equals("show") || w.equals("tell") || w.equals("ghost");
    }

    private static String joinRegex(ArrayList<String> terms) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < terms.size() && i < 6; i++) {
            if (i > 0) sb.append('|');
            sb.append(terms.get(i).replaceAll("[^a-z0-9\\u00c0-\\u017e_-]", ""));
        }
        return sb.toString();
    }

    private static void scanDir(File dir, String base, ArrayList<String> terms, ArrayList<Object[]> chunks, int depth) {
        if (depth > 5 || chunks.size() > 120) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String nm = f.getName();
            if (nm.startsWith(".") || "node_modules".equals(nm) || "Backups".equals(nm)) continue;
            if (f.isDirectory()) { scanDir(f, base, terms, chunks, depth + 1); continue; }
            if (!nm.endsWith(".md") || f.length() > 300_000) continue;
            String rel = f.getAbsolutePath().replace(base + "/", "");
            int boost = rel.startsWith(GEMMA_REL + "/") ? 2 : 1;
            scoreMarkdown(f, rel, boost, terms, chunks);
        }
    }

    private static void scoreMarkdown(File f, String rel, int boost, ArrayList<String> terms, ArrayList<Object[]> chunks) {
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            String heading = rel;
            StringBuilder para = new StringBuilder();
            String relLow = rel.toLowerCase(Locale.ROOT);
            int fileBonus = 0;
            for (String t : terms) if (relLow.indexOf(t) >= 0) fileBonus += 3;
            int lnNo = 0;
            for (String ln; (ln = r.readLine()) != null && lnNo < 600; lnNo++) {
                String tr = ln.trim();
                if (tr.startsWith("#")) {
                    flushChunk(rel, heading, para.toString(), boost, fileBonus, terms, chunks);
                    para.setLength(0);
                    heading = tr.replaceAll("^#+\\s*", "");
                } else if (tr.isEmpty()) {
                    if (para.length() > 0) {
                        flushChunk(rel, heading, para.toString(), boost, fileBonus, terms, chunks);
                        para.setLength(0);
                    }
                } else {
                    if (para.length() < 420) {
                        if (para.length() > 0) para.append('\n');
                        para.append(tr);
                    }
                }
            }
            flushChunk(rel, heading, para.toString(), boost, fileBonus, terms, chunks);
            r.close();
        } catch (Throwable ignored) { }
    }

    private static void flushChunk(String rel, String heading, String text, int boost, int fileBonus, ArrayList<String> terms, ArrayList<Object[]> chunks) {
        if (text == null || text.trim().isEmpty()) return;
        String lo = (heading + " " + text).toLowerCase(Locale.ROOT);
        int hits = 0, unique = 0;
        for (String t : terms) {
            int idx = lo.indexOf(t);
            if (idx >= 0) {
                unique++;
                hits++;
                if (lo.indexOf(t, idx + t.length()) >= 0) hits++;
            }
        }
        if (unique == 0) return;
        int score = (unique * 4 + hits + fileBonus) * boost;
        chunks.add(new Object[]{score, rel, heading, text.length() > 360 ? text.substring(0, 359) + "\u2026" : text});
    }

    private static String formatChunks(String query, ArrayList<Object[]> chunks, int maxChunks) {
        Collections.sort(chunks, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) { return Integer.compare((Integer) b[0], (Integer) a[0]); }
        });
        StringBuilder sb = new StringBuilder("Obsidian RAG matches for \"" + query + "\":\n");
        for (int i = 0; i < chunks.size() && i < maxChunks; i++) {
            Object[] ch = chunks.get(i);
            sb.append("[").append(ch[1]).append(" :: ").append(ch[2]).append("]\n").append(ch[3]).append("\n\n");
        }
        return sb.toString().trim();
    }

    private static String readDirect(File f, int maxBytes) {
        if (f == null || !f.exists() || f.length() == 0) return null;
        try {
            byte[] buf = new byte[(int) Math.min(f.length(), maxBytes)];
            FileInputStream in = new FileInputStream(f);
            int n = in.read(buf); in.close();
            return new String(buf, 0, Math.max(0, n), "UTF-8");
        } catch (Throwable t) { return null; }
    }

    private static String runTermuxSync(Context c, String cmd, int timeoutSec) {
        final String[] res = new String[1];
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        try {
            Termux.run(c, cmd, new Termux.Result() {
                public void on(String out, String err, int exit, String e) {
                    res[0] = out;
                    latch.countDown();
                }
            });
            latch.await(timeoutSec, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Throwable ignored) { }
        return res[0];
    }

    /** Pure-#000000 reader sheet for phone/gemma/ Obsidian files with 1-tap ASK ABOUT THIS and OBSYNC NOW */
    static void showReader(final Context c) {
        if (c == null) return;
        final String[] known = {"Memory.md", "Journal.md", "Research.md", "Finance.md", "Notes.md", "Sessions.md"};
        final ArrayList<String> files = new ArrayList<String>();
        File gd = new File(GEMMA_DIR);
        if (gd.exists() && gd.isDirectory()) {
            File[] fs = gd.listFiles();
            if (fs != null) for (File f : fs) if (f.getName().endsWith(".md")) files.add(f.getName());
        }
        for (String k : known) if (!files.contains(k)) files.add(k);
        files.add("\u21bb Sync Obsidian now (obsync)");
        new Glass(c, true, null).list("GHOST Vault", "PHONE/GEMMA/", files.toArray(new String[0]), -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0 || w >= files.size()) return;
                if (w == files.size() - 1) {
                    Vault.syncAt = 0;
                    Vault.sync(c);
                    Metro.toast(c, "Obsidian sync triggered");
                    return;
                }
                final String fname = files.get(w);
                new Thread(new Runnable() { public void run() {
                    String txt = readDirect(new File(GEMMA_DIR + fname), 8000);
                    if ((txt == null || txt.isEmpty()) && Vault.on(c)) {
                        txt = runTermuxSync(c, "cat " + Vault.q(GEMMA_DIR + fname) + " 2>/dev/null | tail -c 6000", 5);
                    }
                    final String body = (txt == null || txt.trim().isEmpty()) ? "(Empty file — nothing saved in " + GEMMA_REL + "/" + fname + " yet.)" : txt.trim();
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                        Glass g = new Glass(c, true, null);
                        android.widget.TextView tv = g.monoText(body, 11, Metro.TEXT);
                        tv.setPadding(g.px(16), g.px(8), g.px(16), g.px(12));
                        tv.setTextIsSelectable(true);
                        g.sheet(fname, "PHONE/GEMMA", tv, new String[]{"Ask GHOST", "Copy", "Close"}, new Glass.Pick() {
                            public void on(int b) {
                                if (b == 0) {
                                    try { c.startActivity(AskAct.open(c, "text", "rag " + fname.replace(".md", "")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                                } else if (b == 1) {
                                    try {
                                        android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText(fname, body));
                                        ClipVault.add(c, body, false);
                                        Metro.toast(c, "Copied " + fname);
                                    } catch (Throwable ignored) { }
                                }
                            }
                        }).show();
                    } });
                } }, "vault-read").start();
            }
        }).show();
    }
}
