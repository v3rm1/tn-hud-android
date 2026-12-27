package com.tokyonight.hud.live;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import java.util.ArrayList;
import java.util.Locale;

/** The conversation as it is drawn, turn under turn, with what can be tapped in it. AskAct (talk) holds what is said. */
final class AskView extends HudView {
    private final AskAct talk;
    AskView(AskAct talk) { super(talk); this.talk = talk; }

    float para(Canvas c, String text, float m, float y, float iw, int col, float size) {
        q.setTypeface(MetroShade.regular); q.setTextSize(size * dp);
        q.setStyle(Paint.Style.FILL); q.setColor(col); q.setTextAlign(Paint.Align.LEFT);
        for (String p : text.split("\n")) {
            if (p.trim().isEmpty()) { y += 8 * dp; continue; }
            for (String s : wrap(p.replace("**", ""), iw, 200)) { c.drawText(Calm.say(s), m, y, q); y += size * 1.35f * dp; }
        }
        return y;
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), m = 4 * dp, y = 12 * dp, iw = W - 2 * m;
        hits.clear();
        int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
        int cyan = SubAppChrome.nightTint(getContext(), HomeData.CYAN);
        int orange = SubAppChrome.nightTint(getContext(), HomeData.ORANGE);
        int green = SubAppChrome.nightTint(getContext(), HomeData.GREEN);

        if (talk.turns.isEmpty() && talk.state == null) {
            // nothing asked yet: what can be asked
            float hy0 = y;
            float hy = hy0 + 18 * dp;
            text(c, Ask.model(this.getContext())[0] + ", on this phone", m + 12 * dp, hy, 10f, cyan, Paint.Align.LEFT, 0);
            hy += 20 * dp;
            hy = para(c, "Zero-LLM daemons, live Web & OSM Nearby, Obsidian RAG, and 1-tap macros. Type / for commands; hold MIC for brain dump; hold NEW to archive.", m + 12 * dp, hy, iw - 24 * dp, Metro.SUB, 12.5f);
            hy += 4 * dp;
            float hbW = (iw - 32 * dp) / 2f;
            RectF helpR = new RectF(m + 12 * dp, hy, m + 12 * dp + hbW, hy + 30 * dp);
            plateLine(c, helpR, "WHAT CAN YOU DO?", true);
            hits.add(new Object[]{helpR, new Runnable() { public void run() { talk.ask("what can you do", false); } }});
            RectF webR = new RectF(helpR.right + 8 * dp, hy, W - m - 12 * dp, hy + 30 * dp);
            plateLine(c, webR, "WEB SEARCH \u203a", false);
            hits.add(new Object[]{webR, new Runnable() { public void run() {
                talk.field.setText("web "); talk.field.setSelection(4); talk.field.requestFocus();
                try { ((android.view.inputmethod.InputMethodManager) talk.getSystemService(talk.INPUT_METHOD_SERVICE)).showSoftInput(talk.field, 0); } catch (Throwable ignored) { }
            } }});
            hy += 42 * dp;
            y = hy + 18 * dp;

            // what you usually ask about now: one tap asks it, the cross hides it for good
            if (!talk.sugs.isEmpty()) {
                text(c, "// FOR NOW", m, y, 10f, orange, Paint.Align.LEFT, 0);
                y += 12 * dp;
                float sg = 8 * dp, sw2 = (iw - sg) / 2f, sh = 44 * dp;
                for (int i = 0; i < talk.sugs.size(); i++) {
                    final AskSuggest.Sug sq = talk.sugs.get(i);
                    float tx = m + (i % 2) * (sw2 + sg), ty = y + (i / 2) * (sh + sg);
                    RectF r = new RectF(tx, ty, tx + sw2, ty + sh);
                    drawDeckTile(c, r, sq.q.toUpperCase(Locale.getDefault()), sq.why, i % 2 == 0 ? cyan : green, 18 * dp);
                    text(c, "\u00d7", r.right - 16 * dp, r.top + 18 * dp, 12f, Metro.DIM, Paint.Align.CENTER, 0);
                    hits.add(new Object[]{new RectF(r.right - 30 * dp, r.top, r.right, r.top + 30 * dp), new Runnable() { public void run() {
                        android.content.SharedPreferences sp1 = Prefs.of(talk);
                        sp1.edit().putString("askQhide", AskSuggest.hide(sp1.getString("askQhide", ""), sq.q)).apply();
                        talk.loadSugs(); talk.v.invalidate();
                    } }});
                    hits.add(new Object[]{r, new Runnable() { public void run() { talk.ask(sq.q, false); } }});
                }
                y += ((talk.sugs.size() + 1) / 2) * (sh + sg) + 12 * dp;
            }

            // a pattern seen on three days (an event, then the same action by hand): offered as a rule, one tap to add
            if (!talk.ruleProps.isEmpty()) {
                text(c, "// MAKE IT A RULE", m, y, 10f, orange, Paint.Align.LEFT, 0);
                y += 12 * dp;
                for (int i = 0; i < talk.ruleProps.size(); i++) {
                    final String[] rp = talk.ruleProps.get(i);
                    RectF r = new RectF(m, y, m + iw, y + 44 * dp);
                    drawDeckTile(c, r, ("WHEN " + rp[3]).toUpperCase(Locale.getDefault()), ("THEN " + rp[4] + " \u00b7 " + rp[2] + " DAYS").toUpperCase(Locale.getDefault()), orange, 18 * dp);
                    text(c, "\u00d7", r.right - 16 * dp, r.top + 18 * dp, 12f, Metro.DIM, Paint.Align.CENTER, 0);
                    hits.add(new Object[]{
                        new RectF(r.right - 30 * dp, r.top, r.right, r.top + 30 * dp), new Runnable() {
                            public void run() { Trigger.hide(talk, rp[0], rp[1]); talk.loadSugs(); talk.v.invalidate(); }
                        }
                    });
                    hits.add(new Object[]{r, new Runnable() { public void run() { Metro.toast(talk, Trigger.accept(talk, rp[0], rp[1])); talk.loadSugs(); talk.v.invalidate(); } }});
                    y += 52 * dp;
                }
                y += 4 * dp;
            }

            // 2-column Neural Modes grid
            text(c, "// NEURAL MODES", m, y, 10f, orange, Paint.Align.LEFT, 0);
            y += 12 * dp;
            float gap = 8 * dp, colW = (iw - gap) / 2f, tileH = 44 * dp;
            String[][] modes = {
                    {"BRAIN DUMP", "RAMBLE \u203a SORTED"},
                    {"NEARBY OPEN", "OSM SHOPS & HOURS"},
                    {"SPAR", "LANGUAGE ROLEPLAY"},
                    {"PLAYBOOKS", "PHONE/GEMMA SOPS"}
            };
            final Runnable[] mActs = {
                    new Runnable() { public void run() { talk.startDump(); } },
                    new Runnable() { public void run() { talk.ask("shops open near me", false); } },
                    new Runnable() { public void run() { talk.startSpar(""); } },
                    new Runnable() { public void run() { talk.ask("playbooks", false); } }
            };
            for (int i = 0; i < modes.length; i++) {
                float tx = m + (i % 2) * (colW + gap), ty = y + (i / 2) * (tileH + gap);
                RectF r = new RectF(tx, ty, tx + colW, ty + tileH);
                drawDeckTile(c, r, modes[i][0], modes[i][1], i == 0 ? acc : i == 1 ? green : cyan);
                hits.add(new Object[]{r, mActs[i]});
            }
            y += 2 * (tileH + gap) + 12 * dp;

            // 2-column Live Bridges & Daemons grid (3x2)
            text(c, "// LIVE BRIDGES & DAEMONS", m, y, 10f, orange, Paint.Align.LEFT, 0);
            y += 12 * dp;
            String[][] daemons = {
                    {"NOTIF DIGEST", "ACTION \u00b7 FYI \u00b7 NOISE"},
                    {"SHOOT BRIEF", "X-T50 LIGHT & EXIF"},
                    {"GHOST CHEF", "RECIPES + PANTRY"},
                    {"PRIVACY AUDIT", "SOCIAL + AD SHIELD"},
                    {"DISTILL TODAY", "CHRONICLE \u203a JOURNAL"},
                    {"SYSTEM DOCTOR", "BRIDGES & PERMS"}
            };
            final String[] dCmds = {"digest notifications", "shoot brief", "cook with my pantry", "privacy audit", "distill today", "doctor"};
            int[] dCols = {cyan, orange, green, SubAppChrome.nightTint(getContext(), HomeData.RED), orange, green};
            for (int i = 0; i < daemons.length; i++) {
                float tx = m + (i % 2) * (colW + gap), ty = y + (i / 2) * (tileH + gap);
                RectF r = new RectF(tx, ty, tx + colW, ty + tileH);
                drawDeckTile(c, r, daemons[i][0], daemons[i][1], dCols[i]);
                final String cmd = dCmds[i];
                hits.add(new Object[]{r, new Runnable() { public void run() { talk.ask(cmd, false); } }});
            }
            y += 3 * (tileH + gap) + 12 * dp;

            // 2-column Saved GHOST Macros grid
            text(c, "// SAVED MACROS (1-TAP CHAINS)", m, y, 10f, orange, Paint.Align.LEFT, 0);
            y += 12 * dp;
            ArrayList<String[]> mList = talk.macros(getContext());
            int mCount = mList.size() + 1;
            int violet = SubAppChrome.nightTint(getContext(), HomeData.VIOLET);
            for (int i = 0; i < mCount; i++) {
                float tx = m + (i % 2) * (colW + gap), ty = y + (i / 2) * (tileH + gap);
                RectF r = new RectF(tx, ty, tx + colW, ty + tileH);
                if (i < mList.size()) {
                    final String[] mc = mList.get(i);
                    String sub = mc[1].length() > 24 ? mc[1].substring(0, 23) + "\u2026" : mc[1];
                    drawDeckTile(c, r, mc[0], sub.toUpperCase(Locale.ROOT), violet);
                    hits.add(new Object[]{r, new Runnable() { public void run() { talk.ask(mc[1], false); } }});
                } else {
                    drawDeckTile(c, r, "+ NEW MACRO", "CHAIN COMMANDS", Metro.DIM);
                    hits.add(new Object[]{r, new Runnable() { public void run() { talk.addMacroDialog(); } }});
                }
            }
            y += ((mCount + 1) / 2) * (tileH + gap) + 12 * dp;
        }

        for (final AskAct.Turn t : talk.turns) {
            // Runner prompt block — right-aligned cyan '>' terminal rail (pure #000000)
            float qTop = y - 8 * dp;
            text(c, (t.spoken ? "VOICE \u25cf" : "> RUNNER"), W - m - 8 * dp, y, 10f, cyan, Paint.Align.RIGHT, 0);
            y += 18 * dp;
            q.setTypeface(MetroShade.semi); q.setTextSize(16f * dp);
            for (String s : wrap(t.q, iw - 18 * dp, 8)) { text(c, s, W - m - 8 * dp, y, 16f, Metro.BRIGHT, Paint.Align.RIGHT, 2); y += 21 * dp; }
            q.setStyle(Paint.Style.FILL); q.setColor(cyan);
            c.drawRect(W - m - 2.5f * dp, qTop, W - m, y - 8 * dp, q);
            y += 8 * dp;

            // GHOST reply chamfered card with emerald/violet/orange left signal rail
            float cardTop = y;
            boolean isWeb = t.sys != null && t.sys.indexOf("WEB") >= 0;
            int railCol = isWeb ? cyan : (t.sys != null ? orange : green);
            float cy = cardTop + 16 * dp;
            String tag = t.sys != null ? t.sys : "ON THIS PHONE";
            text(c, tag, m + 12 * dp, cy, 10f, railCol, Paint.Align.LEFT, 0);
            if (t.speed != null && t.done) {
                text(c, t.speed.toUpperCase(Locale.ROOT), W - m - 10 * dp, cy, 10f, Metro.DIM, Paint.Align.RIGHT, 0);
            }
            cy += 18 * dp;
            if (t.a != null && !t.a.isEmpty()) {
                cy = drawRichReply(c, t.a, m + 12 * dp, cy, iw - 24 * dp, cyan);
            }
            if (t.cards != null) for (int i = 0; i < t.cards.size(); i++) {      // flash cards: chamfered
                final int k = i; String[] cd = t.cards.get(i);
                float y0 = cy;
                cy += 8 * dp;
                q.setTypeface(MetroShade.semi); q.setTextSize(18 * dp);
                text(c, cd[0], m + 20 * dp, cy + 16 * dp, 18, Metro.TEXT, Paint.Align.LEFT, 2);
                cy += 26 * dp;
                if (t.shown[i]) { cy = para(c, cd[1] + (cd[2].isEmpty() ? "" : "\n" + cd[2]), m + 20 * dp, cy + 4 * dp, iw - 40 * dp, Metro.SUB, 13.5f); }
                else { text(c, "TAP TO TURN", m + 20 * dp, cy + 2 * dp, 10f, Metro.DIM, Paint.Align.LEFT, 0); cy += 14 * dp; }
                cy += 6 * dp;
                RectF r = new RectF(m + 12 * dp, y0, W - m - 12 * dp, cy);
                Metro.under(path, r.left, r.right, r.bottom);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(t.shown[i] ? acc : Metro.LINE); c.drawPath(path, q);
                hits.add(new Object[]{r, new Runnable() { public void run() { t.shown[k] = !t.shown[k]; invalidate(); requestLayout(); } }});
                cy += 8 * dp;
            }
            if (t.items != null) for (final Object[] x : t.items) {          // a brain dump's parts: tap to untick
                float y0 = cy;
                boolean on = (Boolean) x[3];
                q.setStyle(on ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(1.5f * dp); q.setColor(on ? acc : Metro.DIM);
                c.drawRect(m + 12 * dp, cy + 4 * dp, m + 26 * dp, cy + 18 * dp, q);
                float yy = para(c, (String) x[1], m + 36 * dp, cy + 16 * dp, iw - 48 * dp, on ? Metro.TEXT : Metro.DIM, 13.5f);
                cy = Math.max(yy, cy + 26 * dp) + 4 * dp;
                if (!t.ran) hits.add(new Object[]{new RectF(m + 10 * dp, y0, W - m - 10 * dp, cy), new Runnable() { public void run() { x[3] = !(Boolean) x[3]; invalidate(); } }});
            }
            if (t.done && t.a != null && t.a.length() > 0) {
                cy += 4 * dp;
                final String ansTxt = t.a;
                float ax = m + 12 * dp;
                RectF cpR = new RectF(ax, cy, ax + 56 * dp, cy + 24 * dp);
                drawMiniChip(c, cpR, "COPY", Metro.SUB);
                hits.add(new Object[]{cpR, new Runnable() { public void run() {
                    try {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) talk.getSystemService(talk.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("ask", ansTxt));
                        ClipVault.add(talk, ansTxt, false);
                        if (t.rag != null) Rag.feedback(talk, t.rag, true);
                        Metro.toast(talk, "Copied answer");
                    } catch (Throwable ignored) { }
                } }});
                ax = cpR.right + 8 * dp;
                RectF svR = new RectF(ax, cy, ax + 88 * dp, cy + 24 * dp);
                drawMiniChip(c, svR, "VAULT \u203a", green);
                hits.add(new Object[]{svR, new Runnable() { public void run() {
                    if (t.rag != null) Rag.feedback(talk, t.rag, true);
                    Metro.toast(talk, GhostSkills.appendGemmaFile(talk, "Notes.md", "GHOST Saved Notes", ansTxt));
                } }});
                ax = svR.right + 8 * dp;
                RectF pinR = new RectF(ax, cy, ax + 46 * dp, cy + 24 * dp);
                drawMiniChip(c, pinR, "PIN", orange);
                hits.add(new Object[]{pinR, new Runnable() { public void run() {
                    Prefs.of(talk).edit().putString("scratchDraft", ansTxt).apply();
                    if (t.rag != null) Rag.feedback(talk, t.rag, true);
                    ClipVault.add(talk, ansTxt, false);
                    Metro.toast(talk, "Pinned to Scratchpad");
                } }});
                ax = pinR.right + 6 * dp;
                final String qq = t.q;
                if (ax + 58 * dp > W - m - 10 * dp) { ax = m + 12 * dp; cy += 28 * dp; }
                RectF webR = new RectF(ax, cy, ax + 56 * dp, cy + 24 * dp);
                drawMiniChip(c, webR, "WEB \u25b8", cyan);
                hits.add(new Object[]{webR, new Runnable() { public void run() { if (t.rag != null) Rag.feedback(talk, t.rag, false); talk.ask("web " + qq, false); } }});
                if (Assist.installed(getContext(), Assist.CLAUDE)) {
                    ax = webR.right + 6 * dp;
                    if (ax + 74 * dp > W - m - 10 * dp) { ax = m + 12 * dp; cy += 28 * dp; }
                    RectF clR = new RectF(ax, cy, ax + 72 * dp, cy + 24 * dp);
                    drawMiniChip(c, clR, "CLAUDE \u25b8", SubAppChrome.nightTint(getContext(), HomeData.VIOLET));
                    hits.add(new Object[]{clR, new Runnable() { public void run() {
                        Intent ci = Assist.claude(talk, qq); if (ci != null) try { talk.startActivity(ci); } catch (Throwable ignored) { } } }});
                }
                cy += 30 * dp;
                if (t.rag != null) {                                         // where the snippets came from, and whether they helped (this is what Ask learns from)
                    text(c, "FROM " + t.rag.sourceLine().toUpperCase(Locale.ROOT), m + 12 * dp, cy + 8 * dp, 10f, Metro.DIM, Paint.Align.LEFT, 0);
                    cy += 14 * dp;
                    if (!t.rag.rated) {
                        float rx = m + 12 * dp;
                        RectF okR = new RectF(rx, cy, rx + 76 * dp, cy + 24 * dp);
                        drawMiniChip(c, okR, "HELPED", green);
                        hits.add(new Object[]{
                            okR, new Runnable() {
                                public void run() {
                                    Rag.feedback(talk, t.rag, true);
                                    Metro.toast(talk, "Noted: those sources help");
                                    invalidate();
                                }
                            }
                        });
                        RectF noR = new RectF(okR.right + 8 * dp, cy, okR.right + 8 * dp + 88 * dp, cy + 24 * dp);
                        drawMiniChip(c, noR, "NOT THIS", orange);
                        hits.add(new Object[]{
                            noR, new Runnable() {
                                public void run() {
                                    Rag.feedback(talk, t.rag, false);
                                    Metro.toast(talk, "Noted: less of those");
                                    invalidate();
                                }
                            }
                        });
                        cy += 30 * dp;
                    }
                }
                // Context-aware 1-tap follow-up chips
                String[][] fups = followUpsFor(t);
                if (fups != null) {
                    float fx = m + 12 * dp;
                    for (final String[] fu : fups) {
                        float fw = Math.min(iw - 24 * dp, fu[0].length() * 6.5f * dp + 22 * dp);
                        if (fx + fw > W - m - 10 * dp) { fx = m + 12 * dp; cy += 28 * dp; }
                        RectF fr = new RectF(fx, cy, fx + fw, cy + 24 * dp);
                        drawMiniChip(c, fr, fu[0], cyan);
                        hits.add(new Object[]{fr, new Runnable() { public void run() { talk.ask(fu[1], false); } }});
                        fx = fr.right + 6 * dp;
                    }
                    cy += 28 * dp;
                }
            }
            if (t.act != null && t.done) {                       // confirmation plates inside card
                cy += 4 * dp;
                float bw = (iw - 32 * dp) / 2, bh = 40 * dp;
                RectF a = new RectF(m + 12 * dp, cy, m + 12 * dp + bw, cy + bh);
                RectF b = new RectF(a.right + 8 * dp, cy, W - m - 12 * dp, cy + bh);
                plateFilled(c, a, !t.ran, t.ran ? "DONE" : t.label);
                plateFilled(c, b, false, "CANCEL");
                if (!t.ran) {
                    hits.add(new Object[]{a, new Runnable() { public void run() { t.ran = true; UnlockAct.run(talk, t.act); invalidate(); talk.kept.save(); } }});
                    hits.add(new Object[]{b, new Runnable() { public void run() { t.act = null; t.a = t.a + "\n(cancelled)"; invalidate(); requestLayout(); talk.kept.save(); } }});
                }
                cy += bh + 8 * dp;
            }
            float cardBot = cy + 6 * dp;
            // Draw chamfered card frame + glowing left rail
            Metro.under(path, m, W - m, cardBot);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(Metro.LINE);
            c.drawPath(path, q);
            q.setStyle(Paint.Style.FILL); q.setColor(railCol);
            c.drawRect(m, cardTop + 8 * dp, m + Math.max(2.5f, 2.5f * dp), cardBot - 8 * dp, q);
            y = cardBot + 20 * dp;
        }

        String st = talk.state;
        if (st != null) {
            RectF sr = new RectF(m, y, W - m, y + 32 * dp);
            Metro.under(path, sr.left, sr.right, sr.bottom);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(acc); c.drawPath(path, q);
            text(c, "\u258c " + st, m + 12 * dp, y + 20 * dp, 10, acc, Paint.Align.LEFT, 0);
            y += 42 * dp;
        } else if (talk.busy) {
            text(c, "\u258c STREAMING\u2026", m, y + 12 * dp, 10, cyan, Paint.Align.LEFT, 0);
            y += 24 * dp;
        }
        fitHeight(y + 28 * dp);
    }

    void drawDeckTile(Canvas c, RectF r, String title, String sub, int col) { drawDeckTile(c, r, title, sub, col, 0); }

    /** pad: room kept free at the right of the title (for a cross) */
    void drawDeckTile(Canvas c, RectF r, String title, String sub, int col, float pad) {
        boolean down = pressedRect != null && RectF.intersects(pressedRect, r);
        Metro.under(path, r.left, r.right, r.bottom);
        if (down) { q.setStyle(Paint.Style.FILL); q.setColor((col & 0x00FFFFFF) | 0x33000000); c.drawPath(path, q); }
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, (down ? 1.6f : 1.1f) * dp)); q.setColor(col);
        c.drawPath(path, q);
        q.setTypeface(MetroShade.mono(getContext()));                       // measured as text() draws it, so a long line ends in an ellipsis, not the tile's edge
        q.setTextSize(10.5f * dp); title = fit(title, r.width() - 20 * dp - pad);
        q.setTextSize(10f * dp); sub = fit(sub, r.width() - 20 * dp);
        text(c, title, r.left + 10 * dp, r.top + 19 * dp, 10.5f, col, Paint.Align.LEFT, 0);
        text(c, sub, r.left + 10 * dp, r.top + 34 * dp, 10f, Metro.SUB, Paint.Align.LEFT, 0);
    }

    void drawMiniChip(Canvas c, RectF r, String label, int col) { label = Calm.say(label);
        boolean down = pressedRect != null && RectF.intersects(pressedRect, r);
        Metro.under(path, r.left, r.right, r.bottom);
        if (down) { q.setStyle(Paint.Style.FILL); q.setColor((col & 0x00FFFFFF) | 0x33000000); c.drawPath(path, q); }
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(down ? col : Metro.LINE);
        c.drawPath(path, q);
        text(c, label, r.centerX(), r.centerY() + 3.6f * dp, 10f, col, Paint.Align.CENTER, 0);
    }

    /** Renders Markdown replies with fenced code blocks (chamfered mono box + 1-tap COPY CODE) and crisp bullet indentation */
    float drawRichReply(Canvas c, String body, float x, float y, float iw, int codeCol) {
        String[] parts = body.split("```");
        for (int i = 0; i < parts.length; i++) {
            String seg = parts[i];
            if (i % 2 == 1) {
                // fenced code block: strip optional language tag on first line
                int nl = seg.indexOf('\n');
                final String code = (nl >= 0 && nl < 16 && seg.substring(0, nl).trim().matches("[a-zA-Z0-9_+-]*"))
                        ? seg.substring(nl + 1).trim() : seg.trim();
                if (code.isEmpty()) continue;
                float boxTop = y - 8 * dp;
                y += 14 * dp;
                q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(11.5f * dp);
                q.setStyle(Paint.Style.FILL); q.setColor(0xFFC0CAF5); q.setTextAlign(Paint.Align.LEFT);
                for (String ln : code.split("\n")) {
                    for (String wln : wrap(ln, iw - 20 * dp, 40)) {
                        c.drawText(Calm.say(wln), x + 10 * dp, y, q);
                        y += 15.5f * dp;
                    }
                }
                RectF cpR = new RectF(x + iw - 76 * dp, boxTop + 4 * dp, x + iw - 6 * dp, boxTop + 22 * dp);
                drawMiniChip(c, cpR, "COPY CODE", codeCol);
                hits.add(new Object[]{cpR, new Runnable() { public void run() {
                    try {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager) talk.getSystemService(talk.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("code", code));
                        ClipVault.add(talk, code, false);
                        Metro.toast(talk, "Copied code");
                    } catch (Throwable ignored) { }
                } }});
                float boxBot = y + 4 * dp;
                RectF br = new RectF(x, boxTop, x + iw, boxBot);
                Metro.under(path, br.left, br.right, br.bottom);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(codeCol);
                c.drawPath(path, q);
                y = boxBot + 12 * dp;
            } else if (!seg.trim().isEmpty()) {
                y = para(c, seg.trim(), x, y, iw, 0xFFE6ECFF, 14.5f);
            }
        }
        return y;
    }

    String[][] followUpsFor(AskAct.Turn t) {
        if (t.chat && t.done && t.a != null && t.a.length() > 12 && (t.sys == null || t.sys.startsWith("ATTACHED"))) {   // an answer you may want to keep: a note or a task, in one tap
            String one = t.a.replaceAll("\\s+", " ").trim();
            String keep = one.length() > 380 ? one.substring(0, 380) : one;
            int dot = one.indexOf(". ");
            String head = (dot > 12 && dot < 120 ? one.substring(0, dot) : one.length() > 100 ? one.substring(0, 100) : one).replaceAll("[:\\n]", " ");
            return new String[][]{{"KEEP AS NOTE", "note: " + keep}, {"TO TASKS", "task: " + head}};
        }
        if (t.sys == null) return null;
        if (t.sys.indexOf("PRIVACY") >= 0) return new String[][]{{"SOCIAL KILL", "lock down social media"}, {"AD SHIELD", "turn off targeted ads"}};
        if (t.sys.indexOf("SYSTEM HEALTH") >= 0) return new String[][]{{"TRIM CACHES", "trim caches"}, {"REBIND LINK", "rebind link"}};
        if (t.sys.indexOf("OBSIDIAN RAG") >= 0 || t.sys.indexOf("RESEARCH") >= 0) return new String[][]{{"GEMMA MEMORY", "gemma memory"}, {"PLAYBOOKS", "playbooks"}};
        if (t.sys.indexOf("INBOX") >= 0 || t.sys.indexOf("DIGEST") >= 0) return new String[][]{{"OPEN INBOX", "open inbox"}, {"TRIAGE INBOX", "triage inbox"}};
        if (t.sys.indexOf("NEARBY") >= 0) return new String[][]{{"CAFES OPEN", "cafes open near me"}, {"PHARMACIES", "pharmacies open near me"}};
        if (t.sys.indexOf("FUJI") >= 0) return new String[][]{{"X-T50 STATS", "x-t50 stats"}, {"GOLDEN HOUR", "golden hour"}};
        if (t.sys.indexOf("CHEF") >= 0) return new String[][]{{"ACTIVE TIMERS", "active timers"}, {"OPEN KITCHEN", "open kitchen"}};
        if (t.sys.indexOf("DB LIVE") >= 0) return new String[][]{{"TRAVEL BRIEF", "travel brief"}};
        return null;
    }
}
