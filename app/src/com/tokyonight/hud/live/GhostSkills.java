package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * 8 combined Gemma 4 E2B + Obsidian Vault RAG + Phone + TN-HUD workflows:
 *   1. Pre-Meeting / Pre-Call Tactical Brief (Calendar + VaultRag + NoteLog + Bonds)
 *   2. Nightly Chronicle-to-Obsidian Distiller (Chronicle + ModeEngine + FocusShield -> phone/gemma/Journal.md)
 *   3. Vault-Grounded Reply Ghostwriter (InboxAct/Link + VaultRag + DayPlan free slots)
 *   4. PhD / Research Field Companion (VaultRag over Papers/ + projects + Research.md log)
 *   5. Travel & City Co-Pilot (Weather + Trips + DB Rail + VaultRag)
 *   6. Cross-Signal Habit & Sleep Analyst (21-day Health/Report + FocusShield + VaultRag)
 *   7. Screen-to-Ledger Extractor (Screen-Context -> Bills / Returns + phone/gemma/Finance.md)
 *   8. Executable phone/gemma/ Playbooks (load SOP/checklists from phone/gemma/*.md)
 */
final class GhostSkills {
    private GhostSkills() { }

    // ---------------------------------------------------------------- 1. Pre-Meeting / Pre-Call Tactical Brief

    static String meetingBriefContext(Context c, String whoOrTopic) {
        String target = whoOrTopic == null ? "" : whoOrTopic.trim();
        String cal = Brain.calendar(c);
        if (target.isEmpty() && cal != null && !cal.startsWith("(")) {
            String first = cal.split("\n")[0];
            int colon = first.indexOf(':');
            target = colon > 0 && colon + 1 < first.length() ? first.substring(colon + 1).trim() : first.trim();
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Target: ").append(target.isEmpty() ? "next meeting" : target).append('\n');
        if (cal != null && !cal.startsWith("(")) {
            String[] lines = cal.split("\n");
            sb.append("Upcoming calendar:\n");
            for (int i = 0; i < lines.length && i < 5; i++) sb.append("- ").append(lines[i]).append('\n');
        }
        if (!target.isEmpty()) {
            String rag = VaultRag.retrieve(c, target, 4);
            if (!rag.startsWith("No Obsidian") && !rag.startsWith("Obsidian vault is not")) {
                sb.append("\nObsidian vault notes:\n").append(rag).append('\n');
            }
            String nl = NoteLog.say(c, target);
            if (nl != null && !nl.isEmpty() && !nl.startsWith("Nothing")) {
                sb.append("\nRecent notifications (7d):\n").append(nl.length() > 600 ? nl.substring(0, 600) : nl).append('\n');
            }
        }
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------- 2. Nightly Chronicle-to-Obsidian Distiller

    static String distillDayContext(Context c) {
        StringBuilder sb = new StringBuilder("Today (" + Vault.today() + "):\n");
        try {
            Chronicle.Day d = Chronicle.load(c, 0);
            if (d != null) {
                if (d.wx != null && !d.wx.isEmpty()) sb.append("Weather: ").append(d.wx).append('\n');
                if (!d.numbers.isEmpty()) {
                    sb.append("Figures: ");
                    for (int i = 0; i < d.numbers.size(); i++) {
                        if (i > 0) sb.append(", ");
                        sb.append(d.numbers.get(i)[0]).append(" ").append(d.numbers.get(i)[1]);
                    }
                    sb.append('\n');
                }
                if (!d.tracks.isEmpty()) {
                    sb.append("Paths: ");
                    for (Tracker.Track tr : d.tracks) sb.append(tr.kind).append(" ").append(String.format(Locale.UK, "%.1f km", tr.km)).append("; ");
                    sb.append('\n');
                }
                if (!d.events.isEmpty()) {
                    sb.append("Events: ");
                    for (String[] e : d.events) sb.append(e[0]).append(" ").append(e[1]).append("; ");
                    sb.append('\n');
                }
                if (!d.people.isEmpty()) {
                    sb.append("People: ");
                    for (int i = 0; i < d.people.size() && i < 8; i++) sb.append(d.people.get(i)[0]).append("; ");
                    sb.append('\n');
                }
                if (d.photoCount > 0) sb.append("Photos taken: ").append(d.photoCount).append('\n');
            }
        } catch (Throwable ignored) { }
        String am = ModeEngine.active(c);
        if (am != null && !am.isEmpty()) sb.append("Active mode: ").append(am).append('\n');
        int blk = FocusShield.blockedToday(c);
        if (blk > 0) sb.append("Focus Shield blocked: ").append(blk).append(" distractions\n");
        ArrayList<String> vt = Vault.todos(c);
        if (vt != null && !vt.isEmpty()) sb.append("Open Obsidian tasks: ").append(vt.size()).append('\n');
        return sb.toString().trim();
    }

    static String appendGemmaFile(Context c, String relFile, String header, String body) {
        if (!Vault.on(c)) return "Obsidian vault sync needs Termux set up.";
        String entry = "\n## " + Vault.now() + "\n\n" + body.trim() + "\n";
        String cmd = "mkdir -p " + Vault.q(VaultRag.GEMMA_DIR)
                + " && f=" + Vault.q(VaultRag.GEMMA_DIR + relFile)
                + " && [ -f \"$f\" ] || printf '%s\\n' " + Vault.q("# " + header) + " > \"$f\""
                + " && printf '%s\\n' " + Vault.q(entry) + " >> \"$f\""
                + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)";
        try {
            Termux.run(c, cmd, null);
            return "Saved to Obsidian " + VaultRag.GEMMA_REL + "/" + relFile;
        } catch (Throwable t) {
            return "Write failed: " + t.getMessage();
        }
    }

    // ---------------------------------------------------------------- 3. Vault-Grounded Reply Ghostwriter

    static String ghostDraftContext(Context c, String sender, String incoming) {
        StringBuilder sb = new StringBuilder();
        sb.append("Incoming message from ").append(sender).append(":\n").append(incoming).append('\n');
        try {
            String plan = DayPlan.facts(c, HudBus.data);
            if (plan != null && !plan.isEmpty()) sb.append("\nToday's schedule & free slots:\n").append(plan.length() > 600 ? plan.substring(0, 600) : plan).append('\n');
        } catch (Throwable ignored) { }
        String rag = VaultRag.retrieve(c, sender + " " + incoming, 3);
        if (!rag.startsWith("No Obsidian") && !rag.startsWith("Obsidian vault is not")) {
            sb.append("\nRelevant Obsidian notes:\n").append(rag).append('\n');
        }
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------- 4. PhD / Research Field Companion

    static String researchContext(Context c, String query) {
        String rag = VaultRag.retrieve(c, query, 6);
        StringBuilder sb = new StringBuilder();
        sb.append("Research vault retrieval for \"").append(query).append("\":\n").append(rag);
        if (Uni.ready(c)) {
            sb.append("\n\nUni GPU server bridge: configured (eduVPN ").append(Uni.vpnUp(c) ? "connected" : "disconnected").append(").");
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- 5. Travel & City Co-Pilot

    static String travelContext(Context c, String query) {
        StringBuilder sb = new StringBuilder();
        sb.append(Brain.live(c, Brain.WX | Brain.TRAVEL));
        String trips = Trips.facts(c);
        if (trips != null && !trips.isEmpty()) sb.append('\n').append(trips).append('\n');
        String rag = VaultRag.retrieve(c, "travel trip train hotel pack " + (query == null ? "" : query), 4);
        if (!rag.startsWith("No Obsidian") && !rag.startsWith("Obsidian vault is not")) {
            sb.append("\nObsidian travel notes:\n").append(rag).append('\n');
        }
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------- 6. Cross-Signal Habit & Sleep Analyst

    static String habitAnalysisContext(Context c, String query) {
        StringBuilder sb = new StringBuilder();
        sb.append(Brain.facts(c, Brain.HEALTH));
        int blk = FocusShield.blockedToday(c);
        sb.append("Focus Shield distractions blocked today: ").append(blk).append('\n');
        String rag = VaultRag.retrieve(c, "sleep habit workout caffeine focus " + (query == null ? "" : query), 4);
        if (!rag.startsWith("No Obsidian") && !rag.startsWith("Obsidian vault is not")) {
            sb.append("\nObsidian habit/daily notes:\n").append(rag).append('\n');
        }
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------- 7. Screen-to-Ledger Extractor

    static String ledgerPrompt() {
        return "Extract financial/order details from the screen or text. Output JSON only:\n"
                + "{\"kind\":\"bill\"|\"return\"|\"receipt\", \"vendor\":\"short name\", \"amount\":\"e.g. €42.50 or empty\", "
                + "\"due_iso\":\"YYYY-MM-DD or empty\", \"order_id\":\"or empty\", \"summary\":\"one short line\"}.\n"
                + "Now: " + Brain.now() + ".";
    }

    static org.json.JSONObject ledgerSchema() throws org.json.JSONException {
        org.json.JSONObject p = new org.json.JSONObject();
        p.put("kind", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray().put("bill").put("return").put("receipt")));
        for (String s : new String[]{"vendor", "amount", "due_iso", "order_id", "summary"}) p.put(s, new org.json.JSONObject().put("type", "string"));
        return new org.json.JSONObject().put("type", "object").put("properties", p)
                .put("required", new org.json.JSONArray().put("kind").put("vendor").put("summary"));
    }

    static String recordLedger(Context c, org.json.JSONObject o) {
        String kind = o.optString("kind", "receipt");
        String vendor = o.optString("vendor", "Unknown").trim();
        String amt = o.optString("amount", "").trim();
        String dueIso = o.optString("due_iso", "").trim();
        String orderId = o.optString("order_id", "").trim();
        String sum = o.optString("summary", vendor).trim();
        int day = Bills.isoDay(dueIso);
        String hudRes = "";
        if ("bill".equals(kind) && day > 0) {
            Bills.add(c, day, vendor, amt);
            hudRes = "Added to Bills (due " + Bills.when(day) + "). ";
        } else if ("return".equals(kind)) {
            int retDay = day > 0 ? day : Days.day(System.currentTimeMillis()) + Returns.window(vendor, 0);
            Returns.add(c, retDay, vendor, sum);
            hudRes = "Added to Returns (by " + Returns.date(retDay) + "). ";
        }
        String md = "- [" + kind.toUpperCase(Locale.ROOT) + "] **" + vendor + "**"
                + (amt.isEmpty() ? "" : " · " + amt)
                + (dueIso.isEmpty() ? "" : " · due " + dueIso)
                + (orderId.isEmpty() ? "" : " · #" + orderId)
                + " — " + sum;
        String obs = appendGemmaFile(c, "Finance.md", "GHOST Finance Ledger", md);
        return hudRes + obs;
    }

    // ---------------------------------------------------------------- 8. Executable phone/gemma/ Playbooks

    static String loadPlaybook(Context c, String name) {
        String q = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        File dir = new File(VaultRag.GEMMA_DIR);
        if (dir.exists() && dir.isDirectory()) {
            File[] fs = dir.listFiles();
            if (fs != null) {
                if (q.isEmpty()) {
                    StringBuilder sb = new StringBuilder("Playbooks in " + VaultRag.GEMMA_REL + "/:\n");
                    int n = 0;
                    for (File f : fs) {
                        if (!f.getName().endsWith(".md")) continue;
                        sb.append("\u2022 ").append(f.getName()).append('\n');
                        n++;
                    }
                    return n == 0 ? "No playbooks yet in " + VaultRag.GEMMA_REL + "/. Drop any .md checklist there." : sb.toString().trim();
                }
                for (File f : fs) {
                    if (f.getName().endsWith(".md") && f.getName().toLowerCase(Locale.ROOT).indexOf(q) >= 0) {
                        try {
                            byte[] buf = new byte[(int) Math.min(f.length(), 4096)];
                            java.io.FileInputStream in = new java.io.FileInputStream(f);
                            int n = in.read(buf); in.close();
                            return "PLAYBOOK [" + VaultRag.GEMMA_REL + "/" + f.getName() + "]:\n" + new String(buf, 0, Math.max(0, n), "UTF-8");
                        } catch (Throwable ignored) { }
                    }
                }
            }
        }
        if (Vault.on(c)) {
            final String[] res = new String[1];
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            String cmd = q.isEmpty()
                    ? "mkdir -p " + Vault.q(VaultRag.GEMMA_DIR) + " && ls -1 " + Vault.q(VaultRag.GEMMA_DIR) + "*.md 2>/dev/null"
                    : "f=$(ls -1 " + Vault.q(VaultRag.GEMMA_DIR) + "*.md 2>/dev/null | grep -i " + Vault.q(q) + " | head -n 1); [ -n \"$f\" ] && echo \"PLAYBOOK [$f]:\" && head -c 3000 \"$f\"";
            try {
                Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e) { res[0] = out; latch.countDown(); } });
                latch.await(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Throwable ignored) { }
            if (res[0] != null && !res[0].trim().isEmpty()) return res[0].replace(Vault.ROOT + "/", "").trim();
        }
        return q.isEmpty()
                ? "No playbooks found in " + VaultRag.GEMMA_REL + "/. Drop any Markdown checklist (e.g. Travel-Checklist.md) there."
                : "No playbook matching \"" + name + "\" in " + VaultRag.GEMMA_REL + "/.";
    }

    // ---------------------------------------------------------------- 9. Kitchen & Recipe Co-Pilot

    static String kitchenCopilotContext(Context c, String query) {
        StringBuilder sb = new StringBuilder();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        ArrayList<String[]> pantry = Pantry.items(c);
        if (!pantry.isEmpty()) {
            sb.append("Pantry on hand: ");
            for (int i = 0; i < pantry.size() && i < 20; i++) {
                if (i > 0) sb.append(", ");
                sb.append(pantry.get(i)[0]);
            }
            sb.append('\n');
        }
        sb.append("In season: ").append(InSeason.line(java.util.Calendar.getInstance())).append('\n');
        ArrayList<Recipe> all = Recipe.all(c);
        if (!all.isEmpty()) {
            sb.append("\nSaved / Obsidian recipes:\n");
            int added = 0;
            for (Recipe r : all) {
                if (r.name == null) continue;
                boolean hit = q.isEmpty() || q.indexOf("pantry") >= 0 || r.name.toLowerCase(Locale.ROOT).indexOf(q) >= 0;
                if (!hit) {
                    for (String ing : r.ingredients) {
                        for (String tok : q.split("[,\\s]+")) {
                            if (tok.length() >= 3 && ing.toLowerCase(Locale.ROOT).indexOf(tok) >= 0) { hit = true; break; }
                        }
                        if (hit) break;
                    }
                }
                if (hit && added < 8) {
                    sb.append("- ").append(r.name).append(" (serves ").append(Math.max(1, r.serves)).append(", ")
                            .append(r.ingredients.size()).append(" ingredients: ");
                    for (int j = 0; j < r.ingredients.size() && j < 6; j++) {
                        if (j > 0) sb.append(", ");
                        sb.append(r.ingredients.get(j));
                    }
                    sb.append(")\n");
                    added++;
                }
            }
        }
        String rag = VaultRag.retrieve(c, "recipe cook " + q, 3);
        if (!rag.startsWith("No Obsidian") && !rag.startsWith("Obsidian vault is not")) {
            sb.append("\nObsidian recipe notes:\n").append(rag).append('\n');
        }
        return sb.toString().trim();
    }

    // ---------------------------------------------------------------- 10. Fuji X-T50 Shoot Brief

    static String fujiShootBriefContext(Context c) {
        StringBuilder sb = new StringBuilder();
        String light = Fuji.lightNow(c);
        sb.append("Camera: ").append(Fuji.modelName(c)).append('\n');
        sb.append("Light right now: ").append(light).append('\n');
        HudRenderer.Data d = HudBus.data;
        if (d != null) {
            if (!Float.isNaN(d.wxTemp)) sb.append(String.format(Locale.US, "Weather: %.0f°C %s\n", d.wxTemp, MetroStart.wmo(d.wxCode)));
            if (d.lkSun != null) sb.append("Sun window: ").append(d.lkSunLabel == null ? "Sun" : d.lkSunLabel).append(" ").append(d.lkSun).append('\n');
        }
        ArrayList<String[]> recs = Fuji.recipes(light);
        if (!recs.isEmpty()) {
            sb.append("Top built-in recipes for ").append(light).append(": ");
            for (int i = 0; i < recs.size() && i < 3; i++) {
                if (i > 0) sb.append("; ");
                sb.append(recs.get(i)[0]);
            }
            sb.append('\n');
        }
        ArrayList<FilmRecipeVault.Recipe> custom = FilmRecipeVault.load(c);
        if (!custom.isEmpty()) {
            sb.append("Saved X-T50 custom recipes: ");
            for (int i = 0; i < custom.size() && i < 5; i++) {
                if (i > 0) sb.append(", ");
                sb.append(custom.get(i).name).append(" (").append(custom.get(i).sim).append(")");
            }
            sb.append('\n');
        }
        String exif = AskBridges.exifStats(c, "fuji");
        if (exif != null && !exif.startsWith("No ")) sb.append('\n').append(exif).append('\n');
        return sb.toString().trim();
    }
}
