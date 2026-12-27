package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The on-device model's screen (Ask, Brain), as a scanner readout. A request typed or spoken is routed (Brain.route):
 * a question streams its answer; a question about you is answered from the phone's own figures; an action (to-do,
 * calendar event, alarm, timer, a reminder with someone, a Termux command) is shown and runs only when you tap DO IT.
 * Other modes: explain a notification, the day's vocab cards, a shell command from plain words. The microphone uses
 * the on-device recognizer only (Voice); spoken questions get spoken answers. A field at the bottom takes follow-ups.
 * Opened from search ("ask …", "$? …", "vocab"), a notification's hold chips (EXPLAIN), the vocab tile on now, and as
 * Android's assistant (ACTION_ASSIST: starts listening). Extras are honoured only with TN-HUD's own token.
 */
public class AskAct extends Activity {
    static final class Turn {
        String q, a = "", label, sys, speed; boolean spoken, done, ran, chat; Runnable act;
        Rag.Result rag;                                           // the snippets from the phone that went into this answer, rated by what is done with it
        ArrayList<Object[]> items;                                // a brain dump's parts: {kind, line, Runnable, Boolean on}
        ArrayList<String[]> cards; boolean[] shown;
    }

    V v;
    ScrollView sv;
    android.widget.EditText field;
    android.widget.TextView mic, sendBtn;
    android.widget.TextView[] telPills = new android.widget.TextView[4];
    android.widget.TextView[] ctxPills = new android.widget.TextView[5]; // +SCR, +CLIP, +VLT, THINK, LIVE
    android.widget.HorizontalScrollView slashScroll;
    LinearLayout slashBox;
    boolean attScreen, attClip, attVault, liveVoice;
    android.speech.SpeechRecognizer rec;
    final org.json.JSONArray msgs = new org.json.JSONArray();
    final ArrayList<Turn> turns = new ArrayList<Turn>();
    volatile String state;
    volatile boolean busy;

    static final String[][] SLASH_CMDS = {
            {"/mode", "mode ", "0"}, {"/privacy", "privacy audit", "1"}, {"/kill", "lock down social media", "1"},
            {"/ads", "turn off targeted ads", "1"}, {"/rag", "rag ", "0"}, {"/remember", "remember ", "0"},
            {"/paper", "paper ", "0"}, {"/db", "db ", "0"}, {"/screen", "summarise this screen", "1"},
            {"/pilot", "pilot ", "0"}, {"/distill", "distill today", "1"}, {"/brief", "prep meeting", "1"},
            {"/triage", "triage inbox", "1"}, {"/digest", "digest notifications", "1"}, {"/shoot", "shoot brief", "1"},
            {"/chef", "cook with ", "0"}, {"/callnote", "log call note ", "0"}, {"/web", "web ", "0"},
            {"/nearby", "shops open near me", "1"}, {"/timers", "active timers", "1"}, {"/bt", "bluetooth devices", "1"},
            {"/dossier", "dossier ", "0"}, {"/ocr", "ocr", "1"}, {"/silent", "silent mode", "1"},
            {"/vibrate", "vibrate mode", "1"}, {"/loud", "loud mode", "1"}, {"/doctor", "doctor", "1"},
            {"/playbook", "playbooks", "1"}, {"/receipt", "extract receipt", "1"}, {"/research", "research ", "0"},
            {"/travel", "travel brief", "1"}
    };

    static final String[][] DEFAULT_MACROS = {
            {"MORNING SWEEP", "daily brief then triage inbox then doctor"},
            {"TRAVEL LOCKDOWN", "travel mode then lock down social media then turn off targeted ads"},
            {"DEEP WORK", "deep work mode then block social sensors then 60 hz"}
    };

    /** Returns saved GHOST command-chain macros ({name, chain}) */
    static ArrayList<String[]> macros(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        try {
            String raw = Prefs.of(c).getString("ghostMacros", "");
            if (raw == null || raw.trim().isEmpty()) {
                for (String[] m : DEFAULT_MACROS) out.add(m);
                return out;
            }
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.getJSONObject(i);
                String n = o.optString("name", "").trim(), s = o.optString("steps", "").trim();
                if (!n.isEmpty() && !s.isEmpty()) out.add(new String[]{n, s});
            }
        } catch (Throwable ignored) { }
        if (out.isEmpty()) for (String[] m : DEFAULT_MACROS) out.add(m);
        return out;
    }

    static void saveMacros(Context c, ArrayList<String[]> list) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String[] m : list) arr.put(new org.json.JSONObject().put("name", m[0]).put("steps", m[1]));
            Prefs.of(c).edit().putString("ghostMacros", arr.toString()).apply();
        } catch (Throwable ignored) { }
    }

    void addMacroDialog() {
        Glass g = new Glass(this, true, null);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final android.widget.EditText nm = g.field("");
        nm.setHint("Macro name (e.g. NIGHT RUN)");
        final android.widget.EditText ch = g.field("");
        ch.setHint("Commands joined with 'then' (e.g. nightstand mode then 60 hz)");
        ch.setMinLines(2);
        col.addView(g.padded(nm));
        col.addView(g.padded(ch));
        g.sheet("New GHOST Macro", "CHAIN", col, new String[]{"Cancel", "Save"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                String n = nm.getText().toString().trim().toUpperCase(Locale.ROOT);
                String s = ch.getText().toString().trim();
                if (n.isEmpty() || s.isEmpty()) { Metro.toast(AskAct.this, "Enter name and commands"); return; }
                ArrayList<String[]> list = macros(AskAct.this);
                list.add(new String[]{n, s});
                saveMacros(AskAct.this, list);
                Metro.toast(AskAct.this, "Saved macro: " + n);
                redraw();
            }
        }).show();
    }

    static Intent open(Context c, String mode, String q) {
        return new Intent(c, AskAct.class).putExtra("mode", mode).putExtra("q", q).putExtra("tnhud.token", HudLauncher.TOKEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Rag.warm(this);                                       // reads what the phone holds in the background, so the first question does not wait
        ShadeService.captureScreenText();                             // snapshot the app underneath before Ask covers it
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        Metro.calm(this);
        float dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 14, 6, 14, 6);

        // Sticky cockpit header with Hub Switcher + SESSIONS + VOICE › DAILY pills
        LinearLayout hdrRight = new LinearLayout(this);
        hdrRight.setOrientation(LinearLayout.HORIZONTAL);
        hdrRight.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.TextView lensChip = new android.widget.TextView(this);
        lensChip.setText(Ask.LENSES[Ask.lens(this)]);
        lensChip.setTextColor(SubAppChrome.nightTint(this, HomeData.ORANGE));
        lensChip.setTypeface(MetroShade.mono(this));
        lensChip.setTextSize(10f);
        lensChip.setPadding(Math.round(8 * dp), Math.round(5 * dp), Math.round(8 * dp), Math.round(5 * dp));
        lensChip.setBackground(Glass.tactileCut(SubAppChrome.nightTint(this, HomeData.ORANGE), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        final android.widget.TextView fLens = lensChip;
        lensChip.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
            MetroFx.haptic(x, MetroFx.TICK);
            int next = (Ask.lens(AskAct.this) + 1) % Ask.LENSES.length;
            Prefs.of(AskAct.this).edit().putInt("askLens", next).apply();
            fLens.setText(Ask.LENSES[next]);
            try { if (msgs.length() > 0) msgs.put(0, new org.json.JSONObject().put("role", "system").put("content", Ask.preamble(AskAct.this))); } catch (Throwable ignored) { }
            Metro.toast(AskAct.this, "Lens: " + Ask.LENSES[next]);
        } });
        LinearLayout.LayoutParams lclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lclp.rightMargin = Math.round(6 * dp);
        hdrRight.addView(lensChip, lclp);

        android.widget.TextView sessChip = new android.widget.TextView(this);
        sessChip.setText(Calm.say("THREADS"));
        sessChip.setTextColor(SubAppChrome.nightTint(this, HomeData.VIOLET));
        sessChip.setTypeface(MetroShade.mono(this));
        sessChip.setTextSize(10f);
        sessChip.setPadding(Math.round(8 * dp), Math.round(5 * dp), Math.round(8 * dp), Math.round(5 * dp));
        sessChip.setBackground(Glass.tactileCut(SubAppChrome.nightTint(this, HomeData.VIOLET), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        sessChip.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
            MetroFx.haptic(x, MetroFx.TICK);
            showSessions();
        } });
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.rightMargin = Math.round(6 * dp);
        hdrRight.addView(sessChip, sclp);

        android.widget.TextView voiceChip = new android.widget.TextView(this);
        voiceChip.setText(Calm.say("VOICE"));
        voiceChip.setTextColor(SubAppChrome.nightTint(this, HomeData.CYAN));
        voiceChip.setTypeface(MetroShade.mono(this));
        voiceChip.setTextSize(10f);
        voiceChip.setPadding(Math.round(8 * dp), Math.round(5 * dp), Math.round(8 * dp), Math.round(5 * dp));
        voiceChip.setBackground(Glass.tactileCut(SubAppChrome.nightTint(this, HomeData.CYAN), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        voiceChip.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
            MetroFx.haptic(x, MetroFx.TICK);
            startActivity(new Intent(AskAct.this, VoiceDailyAct.class));
        } });
        hdrRight.addView(voiceChip);

        int headAcc = Metro.ACCENT;
        String am0 = ModeEngine.active(this);
        if (am0 != null && !am0.isEmpty()) headAcc = ModeEngine.colorOf(am0);
        root.addView(SubAppChrome.header(this, "Ask", headAcc, hdrRight));

        // Sticky 4-pill interactive telemetry strip: MODE · PRIVACY · AD SHIELD · VAULT
        LinearLayout telRow = new LinearLayout(this);
        telRow.setOrientation(LinearLayout.HORIZONTAL);
        telRow.setPadding(0, Math.round(2 * dp), 0, Math.round(8 * dp));
        final Runnable[] telActs = {
                new Runnable() { public void run() { ModeEngine.showSheet(AskAct.this); } },
                new Runnable() { public void run() { ask("privacy audit", false); } },
                new Runnable() { public void run() { ask(PrivacyShield.adShieldOn(AskAct.this) ? "ad shield off" : "turn off targeted ads", false); } },
                new Runnable() { public void run() { VaultRag.showReader(AskAct.this); } }
        };
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            android.widget.TextView tp = new android.widget.TextView(this);
            tp.setTypeface(MetroShade.mono(this));
            tp.setTextSize(10f);
            tp.setGravity(android.view.Gravity.CENTER);
            tp.setSingleLine(true);
            tp.setPadding(Math.round(4 * dp), Math.round(5 * dp), Math.round(4 * dp), Math.round(5 * dp));
            tp.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
                MetroFx.haptic(x, MetroFx.TICK);
                telActs[idx].run();
            } });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) tlp.leftMargin = Math.round(6 * dp);
            telRow.addView(tp, tlp);
            telPills[i] = tp;
        }
        root.addView(telRow);
        refreshTelemetry();

        v = new V(this);
        sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(v);
        root.addView(SubAppChrome.withScrollJump(this, sv, true), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Slash-command autocomplete strip (shown when field starts with "/")
        slashScroll = new android.widget.HorizontalScrollView(this);
        slashScroll.setHorizontalScrollBarEnabled(false);
        slashScroll.setVisibility(android.view.View.GONE);
        slashBox = new LinearLayout(this);
        slashBox.setOrientation(LinearLayout.HORIZONTAL);
        slashBox.setPadding(0, Math.round(4 * dp), 0, Math.round(4 * dp));
        slashScroll.addView(slashBox);
        root.addView(slashScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1-tap Context Attach, THINK & Live Voice bar (+SCR, +CLIP, +VLT, THINK, LIVE)
        LinearLayout ctxRow = new LinearLayout(this);
        ctxRow.setOrientation(LinearLayout.HORIZONTAL);
        ctxRow.setPadding(0, Math.round(4 * dp), 0, Math.round(4 * dp));
        String[] ctxLbl = {"SCREEN", "CLIPBOARD", "VAULT", "THINK", "LIVE"};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            android.widget.TextView cp = new android.widget.TextView(this);
            cp.setText(ctxLbl[i]);
            cp.setTypeface(MetroShade.mono(this));
            cp.setTextSize(10f);
            cp.setGravity(android.view.Gravity.CENTER);
            cp.setSingleLine(true);
            cp.setPadding(Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp));
            cp.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
                MetroFx.haptic(x, MetroFx.TICK);
                if (idx == 0) attScreen = !attScreen;
                else if (idx == 1) attClip = !attClip;
                else if (idx == 2) attVault = !attVault;
                else if (idx == 3) {
                    boolean next = !Prefs.of(AskAct.this).getBoolean("askThink", false);
                    Prefs.of(AskAct.this).edit().putBoolean("askThink", next).apply();
                    Metro.toast(AskAct.this, next ? "Gemma THINK mode ON" : "Gemma THINK mode OFF");
                } else {
                    liveVoice = !liveVoice;
                    if (liveVoice && !busy && rec == null) listen();
                    else if (!liveVoice) { stopListening(); Voice.hush(); }
                }
                refreshCtxBar();
            } });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) clp.leftMargin = Math.round(4 * dp);
            ctxRow.addView(cp, clp);
            ctxPills[i] = cp;
        }
        root.addView(ctxRow);
        refreshCtxBar();

        // Sticky pure-#000000 input dock with top accent rule, chamfered input, SEND, MIC/STOP, NEW/SAVE
        android.view.View dockRule = new android.view.View(this);
        dockRule.setBackgroundColor(Metro.LINE);
        LinearLayout.LayoutParams drlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp)));
        drlp.topMargin = Math.round(2 * dp);
        drlp.bottomMargin = Math.round(6 * dp);
        root.addView(dockRule, drlp);

        Glass g = new Glass(this, true, null);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        field = g.field("");
        field.setHint("ask GHOST or type / …");
        field.setSingleLine(true); Metro.shrinkable(field);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        field.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            public boolean onEditorAction(android.widget.TextView t, int id, android.view.KeyEvent e) {
                submitField();
                return true;
            }
        });
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b0, int c0) { }
            public void onTextChanged(CharSequence s, int a, int b0, int c0) { }
            public void afterTextChanged(android.text.Editable e) {
                String s = e.toString();
                if (sendBtn != null) sendBtn.setVisibility(s.trim().isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
                updateSlash(s);
            }
        });
        bar.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sendBtn = g.button("\u25b8", true);
        sendBtn.setVisibility(android.view.View.GONE);
        sendBtn.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) { MetroFx.haptic(x, MetroFx.TICK); submitField(); } });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.leftMargin = g.px(6);
        bar.addView(sendBtn, sl);

        mic = g.button("MIC", true);
        mic.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
            if (busy) { Ask.abort(); state = "ABORTED"; redraw(); return; }
            if (dumping) { dumping = false; stopListening(); if (rec == null) finishDump(); }
            else if (rec != null) { liveVoice = false; refreshCtxBar(); stopListening(); }
            else listen();
        } });
        // hold: brain dump
        mic.setOnLongClickListener(new android.view.View.OnLongClickListener() {
            public boolean onLongClick(android.view.View x) { if (rec == null && !busy) startDump(); return true; }
        });
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ml.leftMargin = g.px(6);
        bar.addView(mic, ml);

        android.widget.TextView fresh = g.button("NEW", false);
        fresh.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) { if (!busy) clearSession(); } });
        fresh.setOnLongClickListener(new android.view.View.OnLongClickListener() { public boolean onLongClick(android.view.View x) {
            if (turns.isEmpty()) return true;
            StringBuilder sb = new StringBuilder();
            for (Turn t : turns) sb.append("**Q:** ").append(t.q).append("\n**GHOST:** ").append(t.a).append("\n\n");
            Metro.toast(AskAct.this, GhostSkills.appendGemmaFile(AskAct.this, "Sessions.md", "GHOST Saved Sessions", sb.toString()));
            return true;
        } });
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.leftMargin = g.px(6);
        bar.addView(fresh, nl);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        if (!load()) resetMsgs();
        spar = Prefs.of(this).getString("askSpar", null);          // a role-play left going carries on
        Ask.warm(this);                                               // the model starts loading while you type or speak
        handle(getIntent());
    }

    void submitField() {
        String q = field.getText().toString().trim();
        if (q.isEmpty() || busy) return;
        field.setText("");
        if (slashScroll != null) slashScroll.setVisibility(android.view.View.GONE);
        ask(q, false);
    }

    void refreshCtxBar() {
        if (ctxPills[0] == null) return;
        float dp = getResources().getDisplayMetrics().density;
        boolean thOn = Ask.think(this);
        boolean[] on = {attScreen, attClip, attVault, thOn, liveVoice};
        int[] cols = {HomeData.CYAN, HomeData.ORANGE, HomeData.GREEN, Metro.ACCENT, HomeData.VIOLET};
        String[] lbl = {"SCREEN", "CLIPBOARD", "VAULT", thOn ? "\u25cf THINK" : "THINK", liveVoice ? "\u25cf LIVE" : "LIVE"};
        for (int i = 0; i < 5; i++) {
            int col = on[i] ? SubAppChrome.nightTint(this, cols[i]) : Metro.DIM;
            ctxPills[i].setText(Calm.say(lbl[i]));
            ctxPills[i].setTextColor(col);
            ctxPills[i].setBackground(Glass.tactileCut(on[i] ? col : Metro.LINE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(on[i] ? 1.3f * dp : dp))));
        }
    }

    void updateSlash(String raw) {
        if (slashScroll == null || slashBox == null) return;
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!s.startsWith("/")) { slashScroll.setVisibility(android.view.View.GONE); return; }
        slashBox.removeAllViews();
        float dp = getResources().getDisplayMetrics().density;
        int shown = 0;
        for (final String[] cmd : SLASH_CMDS) {
            if (!cmd[0].startsWith(s) && cmd[1].indexOf(s.substring(1)) < 0) continue;
            android.widget.TextView chip = new android.widget.TextView(this);
            chip.setText(cmd[0]);
            int col = SubAppChrome.nightTint(this, "1".equals(cmd[2]) ? HomeData.CYAN : Metro.ACCENT);
            chip.setTextColor(col);
            chip.setTypeface(MetroShade.mono(this));
            chip.setTextSize(10f);
            chip.setPadding(Math.round(10 * dp), Math.round(6 * dp), Math.round(10 * dp), Math.round(6 * dp));
            chip.setBackground(Glass.tactileCut(col, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
            chip.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) {
                MetroFx.haptic(x, MetroFx.TICK);
                slashScroll.setVisibility(android.view.View.GONE);
                if ("1".equals(cmd[2])) { field.setText(""); ask(cmd[1], false); }
                else { field.setText(cmd[1]); field.setSelection(cmd[1].length()); }
            } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Math.round(6 * dp);
            slashBox.addView(chip, lp);
            shown++;
        }
        slashScroll.setVisibility(shown > 0 ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    // ---------------------------------------------------------------- multi-session thread switcher
    java.io.File sessionsArchive() { return new java.io.File(getFilesDir(), "ask_sessions.json"); }

    void archiveCurrentThread() {
        if (turns.isEmpty()) return;
        try {
            org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            org.json.JSONArray T = new org.json.JSONArray();
            for (Turn t : turns) T.put(new org.json.JSONObject().put("q", t.q).put("a", t.a).put("sys", t.sys == null ? "" : t.sys).put("spoken", t.spoken));
            String title = turns.get(0).q;
            if (title.length() > 36) title = title.substring(0, 35) + "\u2026";
            org.json.JSONObject entry = new org.json.JSONObject().put("title", title).put("at", System.currentTimeMillis()).put("turns", T);
            org.json.JSONArray next = new org.json.JSONArray().put(entry);
            for (int i = 0; i < arr.length() && next.length() < 12; i++) next.put(arr.get(i));
            java.io.FileOutputStream o = new java.io.FileOutputStream(sessionsArchive());
            o.write(next.toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    void showSessions() {
        try {
            final org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            if (arr.length() == 0) { Metro.toast(this, "No archived threads yet — tap NEW after a chat to save it."); return; }
            final float dp = getResources().getDisplayMetrics().density;
            final Glass gl = new Glass(this, true, null);
            final LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            final android.app.Dialog[] dlgRef = new android.app.Dialog[1];
            for (int i = 0; i < arr.length(); i++) {
                final int idx = i;
                org.json.JSONObject o = arr.getJSONObject(i);
                int n = o.optJSONArray("turns") == null ? 0 : o.optJSONArray("turns").length();
                String lbl = o.optString("title", "Thread") + "  (" + n + ")";
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(Math.round(8 * dp), Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp));
                android.widget.TextView tv = new android.widget.TextView(this);
                tv.setText(lbl);
                tv.setTextColor(Metro.TEXT);
                tv.setTypeface(MetroShade.mono(this));
                tv.setTextSize(12f);
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tv.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v0) {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    openArchivedThread(idx);
                } });
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                android.widget.TextView del = new android.widget.TextView(this);
                del.setText("\u00d7");
                del.setTextColor(HomeData.RED);
                del.setTypeface(MetroShade.mono(this));
                del.setTextSize(14f);
                del.setPadding(Math.round(12 * dp), Math.round(4 * dp), Math.round(12 * dp), Math.round(4 * dp));
                del.setBackground(Glass.tactileCut(HomeData.RED, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
                del.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v0) {
                    MetroFx.haptic(v0, MetroFx.TICK);
                    deleteArchivedThread(idx);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showSessions();
                } });
                row.addView(del);
                col.addView(row);
            }
            dlgRef[0] = gl.sheet("Saved Threads", "GHOST // SESSIONS", col, new String[]{"Clear all", "Close"}, new Glass.Pick() {
                public void on(int w) {
                    if (w == 0) {
                        sessionsArchive().delete();
                        Metro.toast(AskAct.this, "Cleared all saved threads");
                    }
                }
            });
            dlgRef[0].show();
        } catch (Throwable ignored) { }
    }

    void openArchivedThread(int w) {
        try {
            org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            if (w < 0 || w >= arr.length()) return;
            if (!turns.isEmpty()) archiveCurrentThread();
            org.json.JSONObject sel = arr.getJSONObject(w);
            org.json.JSONArray T = sel.getJSONArray("turns");
            turns.clear(); resetMsgs();
            for (int i = 0; i < T.length(); i++) {
                org.json.JSONObject x = T.getJSONObject(i);
                Turn t = new Turn(); t.q = x.optString("q"); t.a = x.optString("a");
                t.sys = x.optString("sys").isEmpty() ? null : x.optString("sys");
                t.spoken = x.optBoolean("spoken"); t.done = true;
                turns.add(t);
                remember(t.q, t.a);
            }
            save(); redraw();
        } catch (Throwable ignored) { }
    }

    void deleteArchivedThread(int idx) {
        try {
            org.json.JSONArray arr = sessionsArchive().exists() ? new org.json.JSONArray(Uni.read(sessionsArchive())) : new org.json.JSONArray();
            org.json.JSONArray next = new org.json.JSONArray();
            for (int i = 0; i < arr.length(); i++) if (i != idx) next.put(arr.get(i));
            if (next.length() == 0) { sessionsArchive().delete(); return; }
            java.io.FileOutputStream o = new java.io.FileOutputStream(sessionsArchive());
            o.write(next.toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    void refreshTelemetry() {
        if (telPills[0] == null) return;
        float dp = getResources().getDisplayMetrics().density;
        String am = ModeEngine.active(this);
        boolean hasMode = am != null && !am.isEmpty();
        boolean privKill = PrivacyShield.socialKilled(this), privSens = PrivacyShield.sensorRuleOn(this);
        boolean adOn = PrivacyShield.adShieldOn(this);
        boolean vOn = Vault.on(this);
        String[] txt = {
                hasMode ? "\u25cf " + (am.length() > 7 ? am.substring(0, 7) : am) : "MODE OFF",
                privKill ? "PRIV KILL" : privSens ? "SENSORS" : "PRIV OPEN",
                adOn ? "ADS OFF" : "ADS ON",
                vOn ? "VAULT ON" : "VAULT OFF"
        };
        int[] col = {
                hasMode ? SubAppChrome.nightTint(this, ModeEngine.colorOf(am)) : Metro.DIM,
                privKill ? SubAppChrome.nightTint(this, HomeData.RED) : privSens ? SubAppChrome.nightTint(this, HomeData.ORANGE) : Metro.DIM,
                adOn ? SubAppChrome.nightTint(this, HomeData.GREEN) : Metro.DIM,
                vOn ? SubAppChrome.nightTint(this, HomeData.CYAN) : Metro.DIM
        };
        for (int i = 0; i < 4; i++) {
            telPills[i].setText(Calm.say(txt[i]));
            telPills[i].setTextColor(col[i]);
            telPills[i].setBackground(Glass.tactileCut(col[i] == Metro.DIM ? Metro.LINE : col[i], Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        }
    }

    void resetMsgs() {
        while (msgs.length() > 0) msgs.remove(0);
        try { msgs.put(new org.json.JSONObject().put("role", "system").put("content", Ask.preamble(this))); } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- the session: kept on the phone, back after a restart

    java.io.File sessionFile() { return new java.io.File(getFilesDir(), "ask_session.json"); }

    synchronized void save() {
        try {
            org.json.JSONArray T = new org.json.JSONArray();
            for (int i = Math.max(0, turns.size() - 40); i < turns.size(); i++) {
                Turn t = turns.get(i);
                T.put(new org.json.JSONObject().put("q", t.q).put("a", t.a).put("sys", t.sys == null ? "" : t.sys).put("spoken", t.spoken)
                        .put("open", t.act != null && !t.ran));
            }
            org.json.JSONArray M = new org.json.JSONArray();
            for (int i = 0; i < msgs.length(); i++) if (i == 0 || i > msgs.length() - 24) M.put(msgs.get(i));   // the system line and the last turns
            java.io.FileOutputStream o = new java.io.FileOutputStream(sessionFile());
            o.write(new org.json.JSONObject().put("turns", T).put("msgs", M).toString().getBytes("UTF-8")); o.close();
        } catch (Throwable ignored) { }
    }

    boolean load() {
        try {
            java.io.File f = sessionFile();
            if (!f.exists()) return false;
            org.json.JSONObject o = new org.json.JSONObject(Uni.read(f));
            org.json.JSONArray T = o.getJSONArray("turns"), M = o.getJSONArray("msgs");
            for (int i = 0; i < T.length(); i++) {
                org.json.JSONObject x = T.getJSONObject(i);
                Turn t = new Turn(); t.q = x.optString("q"); t.a = x.optString("a"); t.sys = x.optString("sys").isEmpty() ? null : x.optString("sys");
                t.spoken = x.optBoolean("spoken"); t.done = true;
                if (x.optBoolean("open")) t.a += "\n(not done: ask again to do it)";   // a confirmation never survives a restart
                turns.add(t);
            }
            for (int i = 0; i < M.length(); i++) msgs.put(M.get(i));
            if (msgs.length() > 0 && "system".equals(msgs.getJSONObject(0).optString("role")))   // the persona and the clock as they are now
                msgs.put(0, new org.json.JSONObject().put("role", "system").put("content", Ask.preamble(this)));
            return msgs.length() > 0;
        } catch (Throwable t) { return false; }
    }

    void clearSession() {
        archiveCurrentThread();
        spar = null; Prefs.of(this).edit().remove("askSpar").apply();
        turns.clear(); resetMsgs(); state = null;
        sessionFile().delete();
        redraw();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); }

    void handle(Intent i) {
        if (i == null) return;
        if (Intent.ACTION_ASSIST.equals(i.getAction()) || "android.intent.action.VOICE_COMMAND".equals(i.getAction())) {   // the assistant key, side key or earbuds: listen at once
            if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }   // over the lock screen; anything that acts unlocks first
            listen(); return;
        }
        if (Intent.ACTION_SEND.equals(i.getAction()) || Intent.ACTION_PROCESS_TEXT.equals(i.getAction())) {   // Share › Ask GHOST, or select text › Ask GHOST
            CharSequence s = Intent.ACTION_SEND.equals(i.getAction()) ? i.getCharSequenceExtra(Intent.EXTRA_TEXT) : i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            String payload = s == null ? "" : s.toString().trim();
            String subj = i.getStringExtra(Intent.EXTRA_SUBJECT);
            android.net.Uri stream = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (payload.isEmpty() && stream != null) payload = describeSharedStream(stream, i.getType());
            if (!payload.isEmpty()) showShareActions(payload, subj);
            return;
        }
        if (!HudLauncher.TOKEN.equals(i.getStringExtra("tnhud.token"))) return;   // only TN-HUD itself may hand over a question
        String q = i.getStringExtra("q"), mode = i.getStringExtra("mode");
        if ("vocab".equals(mode)) { vocab(); return; }
        if ("listen".equals(mode)) { if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); } listen(); return; }
        if ("dump".equals(mode)) { startDump(); return; }
        if ("sort".equals(mode) && q != null && !q.trim().isEmpty()) { dump(q.trim(), false); return; }
        if ("ocr".equals(mode)) { String shot = i.getStringExtra("file"); if (shot != null) runOcr(android.net.Uri.fromFile(new java.io.File(shot))); else pickOcrImage(); return; }
        if ("spar".equals(mode)) { startSpar(q); return; }
        if ("ghost_reply".equals(mode)) {
            ghostReply(i.getStringExtra("who"), q, i.getStringExtra("key"), i.getBooleanExtra("canReply", false));
            return;
        }
        if (q == null || q.trim().isEmpty()) return;
        if ("explain".equals(mode)) explain(q.trim());
        else if ("shell".equals(mode)) ask("Give a Termux shell command to: " + q.trim(), false);
        else ask(q.trim(), false);
    }

    private static final int REQ_OCR_IMG = 84;

    void pickOcrImage() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_OCR_IMG);
        } catch (Throwable t) {
            Metro.toast(this, "Could not open image picker");
        }
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc == REQ_OCR_IMG && res == RESULT_OK && data != null && data.getData() != null) {
            runOcr(data.getData());
        }
    }

    void runOcr(final android.net.Uri uri) {
        Turn t0 = new Turn(); t0.q = "Scan / OCR image"; t0.sys = "ON-DEVICE OCR \u00b7 TERMUX TESSERACT";
        job(t0, new Job() { public void run(Turn t) throws Exception {
            state = "EXTRACTING TEXT\u2026"; redraw();
            java.io.File out = new java.io.File("/storage/emulated/0/Download/tnhud_ocr_tmp.jpg");
            try {
                java.io.InputStream in = getContentResolver().openInputStream(uri);
                java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
                byte[] buf = new byte[16384]; int n;
                while (in != null && (n = in.read(buf)) > 0) fos.write(buf, 0, n);
                if (in != null) in.close();
                fos.close();
            } catch (Throwable e) {
                state = null;
                t.a = "Could not copy image for OCR (storage access needed).";
                return;
            }
            final String[] res = new String[1];
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            String cmd = "command -v tesseract >/dev/null 2>&1 && tesseract /sdcard/Download/tnhud_ocr_tmp.jpg stdout 2>/dev/null || echo '__NO_TESS__'; rm -f /sdcard/Download/tnhud_ocr_tmp.jpg";
            try {
                Termux.run(AskAct.this, cmd, new Termux.Result() { public void on(String o, String err, int exit, String e2) { res[0] = o; latch.countDown(); } });
                latch.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Throwable ignored) { }
            state = null;
            String txt = res[0] == null ? "" : res[0].trim();
            if (txt.isEmpty() || txt.indexOf("__NO_TESS__") >= 0) {
                t.a = "Install Tesseract once in Termux for 100% offline OCR:\n```sh\npkg install tesseract\n```";
                return;
            }
            final String extracted = txt;
            t.a = extracted;
            t.label = "SAVE TO OBSIDIAN";
            t.act = new Runnable() { public void run() {
                Metro.toast(AskAct.this, GhostSkills.appendGemmaFile(AskAct.this, "OCR.md", "GHOST Scanned OCR Notes", extracted));
            } };
        } });
    }

    /** leaving the screen ends every listening loop: a stopped recogniser still reports, and the brain dump and live voice would start the next one */
    void endVoice() { dumping = false; liveVoice = false; stopListening(); }

    @Override protected void onStop() { endVoice(); super.onStop(); }

    @Override protected void onDestroy() { endVoice(); Voice.hush(); super.onDestroy(); }

    void redraw() {
        v.post(new Runnable() {
            public void run() {
                refreshTelemetry();
                v.requestLayout();
                v.invalidate();
                sv.post(new Runnable() { public void run() { sv.fullScroll(ScrollView.FOCUS_DOWN); } });
            }
        });
    }

    // ---------------------------------------------------------------- voice

    void listen() {
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) { micFor = 0; requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 1); return; }
        Voice.hush();
        state = "LISTENING · " + Voice.lang(this).toUpperCase(Locale.ROOT); mic.setText(Calm.say("STOP")); redraw();
        rec = Voice.listen(this, new Voice.Heard() {
            public void partial(String s) { field.setText(s); field.setSelection(s.length()); }
            public void done(String s) { rec = null; if (isDestroyed()) return; mic.setText(Calm.say("MIC")); state = null; field.setText(""); ask(s, true); }
            public void failed(String why) { rec = null; mic.setText(Calm.say("MIC")); state = why; redraw(); }
        });
        if (rec == null) mic.setText(Calm.say("MIC"));
    }

    void stopListening() { if (rec != null) { try { rec.stopListening(); } catch (Throwable ignored) { } } }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (rc == 1) {                                            // the microphone, asked for by listen() (0) or the brain dump (1): carry on with what was asked, or say why not
            if (r.length > 0 && r[0] == 0) { if (micFor == 1) startDump(); else listen(); }
            else { state = "NO MICROPHONE PERMISSION \u00b7 ALLOW IT IN SETTINGS \u203a APPS \u203a TN-HUD"; Metro.toast(this, "Ask can't listen without the microphone permission"); redraw(); }
        }
        if (rc == 2) { Prefs.of(this).edit().putBoolean("calAsked", true).apply(); Runnable a = afterCal; afterCal = null; if (a != null) a.run(); }
    }

    Runnable afterCal;
    int micFor;                                               // what asked for the microphone: 0 listening, 1 the brain dump

    /** an event: straight into your calendar when allowed (asked once), else its own new-event screen */
    void addEvent(final String title, final long start, final int min, final String loc) {
        if (!Cal.can(this) && !Prefs.of(this).getBoolean("calAsked", false)) {
            afterCal = new Runnable() { public void run() { addEvent(title, start, min, loc); } };
            requestPermissions(new String[]{"android.permission.WRITE_CALENDAR"}, 2);
            return;
        }
        if (Cal.insert(this, title, start, min, loc) >= 0) Metro.toast(this, "In your calendar: " + title);
        else handoff(Cal.screen(title, start, min, loc));
    }

    // ---------------------------------------------------------------- other apps' screens, one after another (Tasks, Keep, the calendar)
    final ArrayList<Intent> handoffs = new ArrayList<Intent>();

    void handoff(Intent i) { handoffs.add(i); if (handoffs.size() == 1) nextHandoff(); }

    void nextHandoff() {
        if (handoffs.isEmpty()) return;
        try { startActivity(handoffs.get(0)); } catch (Throwable e) { Metro.toast(this, "No app for that"); handoffs.remove(0); nextHandoff(); }
    }

    /** what you usually ask about now (AskSuggest): read when the screen opens, never in a draw */
    ArrayList<AskSuggest.Sug> sugs = new ArrayList<AskSuggest.Sug>();
    ArrayList<String[]> ruleProps = new ArrayList<String[]>();
    void loadSugs() {
        android.content.SharedPreferences p = Prefs.of(this);
        try { ruleProps = Trigger.proposals(this); } catch (Throwable e) { ruleProps = new ArrayList<String[]>(); }
        sugs = p.getBoolean("askSug", true) ? AskSuggest.rank(p.getString("askQlog", ""), p.getString("askQhide", ""), System.currentTimeMillis(), 4) : new ArrayList<AskSuggest.Sug>();
    }

    // ---------------------------------------------------------------- gaze-free confirm: shake the phone to do what Ask proposes

    private final Shake shake = new Shake();
    private android.hardware.SensorManager shakeSm;
    private final android.hardware.SensorEventListener shakeL = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            float m = (float) Math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
            if (!shake.feed(android.os.SystemClock.uptimeMillis(), m)) return;
            for (int i = turns.size() - 1; i >= 0; i--) {
                final Turn t = turns.get(i);
                if (t.label != null && t.act != null && !t.ran) {
                    MetroFx.pattern(AskAct.this, MetroFx.SENT);
                    t.ran = true; UnlockAct.run(AskAct.this, t.act); if (v != null) v.invalidate(); save();
                    return;
                }
            }
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };


    @Override protected void onPause() {
        super.onPause();
        if (shakeSm != null) { try { shakeSm.unregisterListener(shakeL); } catch (Throwable bad) { shakeSm = null; } shakeSm = null; }
    }

    @Override protected void onResume() {
        super.onResume();
        if (shakeSm == null && Prefs.of(this).getBoolean("askShake", true)) {
            try {
                shakeSm = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
                android.hardware.Sensor ac = shakeSm == null ? null : shakeSm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
                if (ac != null) shakeSm.registerListener(shakeL, ac, android.hardware.SensorManager.SENSOR_DELAY_GAME); else shakeSm = null;
            } catch (Throwable e) { Incidents.fail(this, "shake confirm", e); shakeSm = null; }
        }
        loadSugs();
        refreshTelemetry();
        if (v != null) v.invalidate();
        if (!handoffs.isEmpty()) { handoffs.remove(0); if (!handoffs.isEmpty()) v.postDelayed(new Runnable() { public void run() { nextHandoff(); } }, 400); }
    }

    // ---------------------------------------------------------------- brain dump: say it all, the model sorts it
    boolean dumping;
    final StringBuilder dumpBuf = new StringBuilder();

    void startDump() {
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) { micFor = 1; requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 1); return; }
        Voice.hush();
        dumping = true; dumpBuf.setLength(0);
        mic.setText(Calm.say("DONE"));
        dumpListen();
    }

    void dumpListen() {
        state = "BRAIN DUMP \u00b7 SAY IT ALL \u00b7 TAP DONE WHEN FINISHED"; redraw();
        rec = Voice.listen(this, new Voice.Heard() {
            public void partial(String s) { field.setText(dumpBuf + s); field.setSelection(field.getText().length()); }
            public void done(String s) { rec = null; if (isDestroyed()) return; dumpBuf.append(s.trim()).append(". "); field.setText(dumpBuf); if (dumping) dumpListen(); else finishDump(); }
            public void failed(String why) {
                rec = null;
                if (isDestroyed()) return;
                if (dumpBuf.length() > 0 || !dumping) finishDump();
                else { dumping = false; mic.setText(Calm.say("MIC")); state = why; redraw(); }
            }
        }, true);
        if (rec == null) { dumping = false; mic.setText(Calm.say("MIC")); }
    }

    void finishDump() {
        dumping = false; mic.setText(Calm.say("MIC")); field.setText(""); state = null;
        String all = dumpBuf.toString().trim();
        dumpBuf.setLength(0);
        if (all.isEmpty()) { redraw(); return; }
        dump(all, true);
    }

    /** the model splits a ramble into parts: things to buy, to-dos, events, things to tell someone, bills, notes */
    void dump(final String said, boolean spoken) {
        Turn t0 = new Turn(); t0.q = said; t0.spoken = spoken; t0.sys = "BRAIN DUMP";
        job(t0, new Job() { public void run(final Turn t) throws Exception {
            state = "SORTING\u2026"; redraw();
            org.json.JSONObject it = new org.json.JSONObject()
                    .put("kind", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray().put("shop").put("task").put("event").put("tell").put("bill").put("note")))
                    .put("text", new org.json.JSONObject().put("type", "string")).put("person", new org.json.JSONObject().put("type", "string"))
                    .put("start", new org.json.JSONObject().put("type", "string")).put("minutes", new org.json.JSONObject().put("type", "integer"))
                    .put("amount", new org.json.JSONObject().put("type", "string"));
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                    .put("items", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "object").put("properties", it).put("required", new org.json.JSONArray().put("kind").put("text")))))
                    .put("required", new org.json.JSONArray().put("items"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", "Split what the user said into separate items. Now: " + Brain.now() + ". Kinds: shop (something to buy; text = the item), "
                            + "task (a to-do; text short, starting with a verb), event (an appointment; text = title, start = local ISO time like 2026-12-09T09:00, minutes), "
                            + "tell (something to tell or ask a person when next in touch; person, text), bill (something to pay; text = who is paid, amount, start = due date as ISO date), "
                            + "note (anything else worth keeping; text). Keep their words; invent nothing. Output JSON only: items."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", said));
            org.json.JSONArray a = new org.json.JSONObject(Ask.complete(AskAct.this, m, schema, 500)).optJSONArray("items");
            state = null;
            t.items = new ArrayList<Object[]>();
            for (int i = 0; a != null && i < a.length() && i < 20; i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o != null) { Object[] x = dumpItem(o); if (x != null) t.items.add(x); }
            }
            ArrayList<String> sorted = new ArrayList<String>();
            for (Object[] x : t.items) sorted.add((String) x[1]);
            if (Vault.on(AskAct.this)) Vault.dump(AskAct.this, said, sorted);   // the dump as said and as sorted, in phone/Braindump.md
            if (t.items.isEmpty()) { t.a = "Nothing to sort in that."; t.items = null; return; }
            t.a = t.items.size() + (t.items.size() == 1 ? " thing" : " things") + ". Untick what's wrong:";
            t.label = "DO THE TICKED";
            t.act = new Runnable() { public void run() {
                int n = 0;
                for (Object[] x : t.items) if ((Boolean) x[3]) { try { ((Runnable) x[2]).run(); n++; } catch (Throwable ignored) { } }
                Metro.toast(AskAct.this, n + (n == 1 ? " thing" : " things") + " done");
            } };
        } });
    }

    /** {kind, line, Runnable, on} for one sorted item, or null */
    Object[] dumpItem(org.json.JSONObject o) {
        final Context c = this;
        final String k = o.optString("kind"), text = o.optString("text", "").trim(), who = o.optString("person", "").trim();
        if (text.isEmpty()) return null;
        if (k.equals("shop")) return new Object[]{k, "BUY \u00b7 " + text, new Runnable() { public void run() { Shopping.add(c, text, ""); } }, true};
        if (k.equals("task")) {
            if (Vault.on(c)) return new Object[]{k, "TO-DO \u00b7 " + text + " (phone/Todos.md)", new Runnable() { public void run() { Vault.todo(c, text, null); } }, true};
            return new Object[]{
                k, "TO-DO \u00b7 " + text + (Assist.installed(c, Assist.TASKS) ? " (Google Tasks)" : ""), new Runnable() {
                    public void run() { handoff(Assist.task(c, text)); }
                }, true
            };
        }
        if (k.equals("event")) {
            final long st = iso(o.optString("start", ""));
            final int min = o.optInt("minutes", 60) > 0 ? Math.min(600, o.optInt("minutes", 60)) : 60;
            if (st <= 0) return new Object[]{"task", "TO-DO \u00b7 " + text + " (no time heard)", new Runnable() { public void run() { handoff(Assist.task(c, text)); } }, true};
            return new Object[]{k, "EVENT \u00b7 " + text + " \u00b7 " + new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new java.util.Date(st)),
                    new Runnable() { public void run() { addEvent(text, st, min, ""); } }, true};
        }
        if (k.equals("tell")) {
            final String[] p = People.person(c, who);
            if (p == null) return new Object[]{
                "note", "NOTE \u00b7 " + (who.isEmpty() ? "" : who + ": ") + text, new Runnable() {
                    public void run() { keep(c, (who.isEmpty() ? "" : who + ": ") + text); }
                }, true
            };
            return new Object[]{k, "TELL " + p[1].toUpperCase(Locale.getDefault()) + " \u00b7 " + text, new Runnable() { public void run() { Bonds.remind(c, p[0], p[1], text); } }, true};
        }
        if (k.equals("bill")) {
            final int day = Bills.isoDay(o.optString("start", ""));
            final String amt = o.optString("amount", "").trim();
            return new Object[]{k, "BILL \u00b7 " + text + (amt.isEmpty() ? "" : " " + amt) + (day > 0 ? " \u00b7 due " + Bills.when(day) : ""), new Runnable() { public void run() {
                if (day > 0) Bills.add(c, day, text, amt); else handoff(Assist.task(c, "Pay " + text + (amt.isEmpty() ? "" : " " + amt)));
            } }, true};
        }
        return new Object[]{"note", "NOTE \u00b7 " + text + (Vault.on(c) ? " (phone/Notes.md)" : ""), new Runnable() { public void run() { keep(c, text); } }, true};
    }

    /** a note: into the vault's phone/Notes.md when Termux is set up, else to a notes app */
    void keep(Context c, String text) { if (Vault.on(c)) Vault.note(c, text, null); else handoff(Assist.note(c, text)); }

    // ---------------------------------------------------------------- the model

    /** start the server if needed and wait until the model is loaded; throws when it doesn't come up */
    void ready() throws Exception {
        String why = Ask.blocker(this);
        if (why != null) throw new java.io.IOException(why);
        int hs = Ask.ensure(this);
        long t0 = System.currentTimeMillis();
        while ((hs = Ask.health()) != 200) {
            long s = (System.currentTimeMillis() - t0) / 1000;
            if (Ask.startError != null) throw new java.io.IOException(Ask.startError);
            if (s > 120) throw new java.io.IOException("the model didn't start; is it set up? Settings › Learning & model › On-device model");
            state = (hs < 0 ? "STARTING THE MODEL" : "LOADING THE MODEL") + " · " + s + " S";
            redraw();
            Thread.sleep(1000);
        }
        state = null;
    }

    interface Job { void run(Turn t) throws Exception; }

    void job(final Turn t, final Job j) {
        turns.add(t);
        busy = true;
        runOnUiThread(new Runnable() { public void run() { if (mic != null) { mic.setText("\u25a0 STOP"); mic.setTextColor(HomeData.RED); } } });
        redraw();
        Bg.thread(new Runnable() { public void run() {
            try { ready(); j.run(t); }
            catch (Throwable e) { state = "NO ANSWER · " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
            finally {
                busy = false; t.done = true;
                runOnUiThread(new Runnable() { public void run() { if (mic != null) { mic.setText(Calm.say("MIC")); mic.setTextColor(0xFF000000); } } });
                redraw(); save();
                final boolean speakNow = (t.spoken || liveVoice) && Prefs.of(AskAct.this).getBoolean("askSpeak", true) && !t.a.isEmpty();
                if (speakNow) {
                    Voice.speak(AskAct.this, t.label != null ? t.a + ". Tap do it to confirm." : t.a,
                            liveVoice ? new Runnable() { public void run() { if (liveVoice && !busy && rec == null) listen(); } } : null);
                } else if (liveVoice) {
                    runOnUiThread(new Runnable() { public void run() { if (liveVoice && !busy && rec == null) listen(); } });
                }
            }
        } }).start();
    }

    /** stream an answer; history: part of the conversation (follow-ups see it) */
    void stream(final Turn t, String sys, String user, boolean history) throws Exception {
        org.json.JSONArray m;
        if (history) {
            if (msgs.length() > 0 && "system".equals(msgs.getJSONObject(0).optString("role")))
                msgs.put(0, new org.json.JSONObject().put("role", "system").put("content", Ask.preamble(this)));   // the persona as set now
            msgs.put(new org.json.JSONObject().put("role", "user").put("content", Ask.moment(this) + user));   // the moment goes with the question
            m = msgs;
            if (sys != null && msgs.length() > 0) {                     // extra context goes into the one system message, for this question only
                m = new org.json.JSONArray(msgs.toString());
                org.json.JSONObject s0 = m.getJSONObject(0);
                s0.put("content", s0.optString("content") + "\n\n" + sys);
            }
        }
        else m = new org.json.JSONArray().put(new org.json.JSONObject().put("role", "system").put("content", sys)).put(new org.json.JSONObject().put("role", "user").put("content", user));
        final StringBuilder a = new StringBuilder();
        String prev = null;
        for (int i = 0; i < msgs.length(); i++) if ("assistant".equals(msgs.getJSONObject(i).optString("role"))) prev = msgs.getJSONObject(i).optString("content");
        long asked = System.currentTimeMillis();
        Ask.chat(this, m, new Ask.Stream() { public void on(String piece) { a.append(piece); t.a = a.toString(); redraw(); } });
        t.a = Ask.clean(a.toString(), history ? prev : null);           // no closing catchphrase, no quip twice
        if (Ask.timingsAt >= asked) t.speed = Ask.speed();
        if (history) msgs.put(new org.json.JSONObject().put("role", "assistant").put("content", t.a));
    }

    // ---------------------------------------------------------------- sparring: a role-play in the language you learn
    static final String[] SCENES = {"a café owner taking your order", "a ticket inspector on a train", "a neighbour asking about a parcel left with you",
            "a pharmacist", "a stranger asking you the way to the station", "a colleague at the coffee machine on Monday", "a market stall seller",
            "a doctor's receptionist booking an appointment", "a hotel receptionist", "a friend planning the weekend"};
    String spar;                                                  // the scene while sparring, else null (pref askSpar keeps it across restarts)

    String sparSys() {
        String lang = Brain.lang(this);
        java.util.ArrayList<String> w = new java.util.ArrayList<String>();
        try { w = Habits.wordList(this, 40); } catch (Throwable ignored) { }
        return "You are role-playing " + spar + " with the user, who is learning " + lang + " and reads English. Stay in the role. Speak only " + lang
                + ", one or two short, simple sentences (level A2 to B1), and keep the conversation going with a question now and then.\n"
                + "Every reply has exactly three lines:\n"
                + "1. your line in " + lang + "\n"
                + "2. \u270e then the user's last message corrected, with the mistake named in a few English words; or \u270e correct, if it had none; or leave this line out on your first turn\n"
                + "3. EN: your line in English\n"
                + (w.isEmpty() ? "" : "When they fit, use a few " + lang + " words from the user's own messages: " + android.text.TextUtils.join(", ", w) + ".\n")
                + "If the user writes in English, answer in " + lang + " anyway and show in line 2 how to say what they wrote.";
    }

    /** start a scene (or a random one): a fresh conversation in which the model speaks first */
    void startSpar(String scene) {
        clearSession();
        spar = scene == null || scene.trim().isEmpty() ? SCENES[new java.util.Random().nextInt(SCENES.length)] : scene.trim();
        Prefs.of(this).edit().putString("askSpar", spar).apply();
        Turn t0 = new Turn(); t0.q = "spar: " + spar; t0.sys = "SPAR \u00b7 " + Brain.lang(this).toUpperCase(Locale.ROOT) + " \u00b7 SAY STOP TO END";
        job(t0, new Job() { public void run(Turn t) throws Exception { stream(t, sparSys(), "(Begin the scene with your first line.)", true); } });
    }

    void stopSpar() {
        spar = null; Prefs.of(this).edit().remove("askSpar").apply();
        Turn t = new Turn(); t.q = "stop"; t.a = "Sparring over."; t.done = true; turns.add(t); resetMsgs(); save(); redraw();
    }

    /** a command or a sum: answered at once, without the model (Typed) */
    private boolean typed(final String q) {
        if (Typed.onHome(q) && MetroStart.self != null) {
            startActivity(new Intent(this, HudLauncher.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); final MetroStart ms = MetroStart.self;
            ms.view.postDelayed(new Runnable() { public void run() { HomeOne.command(ms, q); } }, 400); return true;
        }
        final Turn t = new Turn(); t.q = q;
        if (!Typed.run(this, q, new Typed.Out() {
            public void say(final String s, final boolean done) {
                runOnUiThread(new Runnable() { public void run() { t.a = s; t.done = done; redraw(); if (done) save(); } });
            }
        })) return false;
        turns.add(t); redraw(); return true;
    }

    void ask(final String q, boolean spoken) {
        if (liveVoice && q.trim().matches("(?i)stop|quit|exit|end live")) {
            liveVoice = false; Voice.hush(); refreshCtxBar();
            Turn st0 = new Turn(); st0.q = q; st0.a = "Live voice loop ended."; st0.done = true; turns.add(st0); redraw();
            return;
        }
        if (!spoken && spar == null && Brain.quick(q) == null && typed(q)) return;
        rephrasedCheck(q);
        { android.content.SharedPreferences sp0 = Prefs.of(this); sp0.edit().putString("askQlog", AskSuggest.add(sp0.getString("askQlog", ""), q, System.currentTimeMillis())).apply(); }
        int cues = Brain.contextCues(q);                              // "summarise this page", "what did I copy": the screen or clipboard is attached without asking
        if ((cues & 1) != 0 && !attScreen && ShadeService.instance != null) attScreen = true;
        if ((cues & 2) != 0) attClip = true;
        final boolean useScreen = attScreen, useClip = attClip, useVault = attVault;
        if (useScreen || useClip || useVault) { attScreen = false; attClip = false; attVault = false; refreshCtxBar(); }
        java.util.regex.Matcher dm = java.util.regex.Pattern.compile("(?i)^\\s*(?:brain ?)?dump\\b[:\\s]*(.+)$").matcher(q);
        if (dm.find()) { dump(dm.group(1).trim(), spoken); return; }
        java.util.regex.Matcher sm = java.util.regex.Pattern.compile("(?i)^\\s*(?:spar|practi[sc]e|role ?play)\\b[:\\s]*(.*)$").matcher(q);
        if (sm.find()) { startSpar(sm.group(1)); return; }
        if (spar != null) {
            if (q.trim().matches("(?i)stop|end|ende|slutt|schluss|quit")) { stopSpar(); return; }
            Turn s0 = new Turn(); s0.q = q; s0.spoken = spoken; s0.sys = "SPAR \u00b7 " + spar.toUpperCase(Locale.getDefault());
            job(s0, new Job() { public void run(Turn t) throws Exception { stream(t, sparSys(), q, true); } });
            return;
        }
        final String[] steps = steps(q);
        if (steps != null) {                                          // "timer 10 minutes then play something calm": a chain
            Turn c0 = new Turn(); c0.q = q; c0.spoken = spoken; c0.sys = "CHAIN \u00b7 " + steps.length + " STEPS, IN ORDER";
            job(c0, new Job() { public void run(Turn t) throws Exception { chain(t, steps); } });
            return;
        }
        Turn t0 = new Turn(); t0.q = q; t0.spoken = spoken;
        String[] pre = PreAnswer.cached(this, q);                      // answered in the small hours: no wait
        if (pre != null) { t0.sys = "PREPARED \u00b7 " + pre[1]; t0.a = pre[0]; t0.done = true; turns.add(t0); redraw(); save(); remember(q, pre[0]); return; }
        // Zero-LLM fast path: deterministic commands run instantaneously without waiting for Gemma to boot
        final org.json.JSONObject fast = earlier().isEmpty() || !Brain.refersBack(q) ? Brain.quick(q) : null;
        if (fast != null) {
            final String fin = fast.optString("intent", "");
            boolean needsModel = fin.equals("data") || fin.equals("server") || fin.equals("answer")
                    || fin.equals("screen") || fin.equals("pilot") || fin.equals("triage")
                    || fin.equals("diagnose") || fin.equals("clip") || fin.equals("vault") || fin.equals("routine")
                    || fin.equals("meeting_brief") || fin.equals("distill") || fin.equals("ghost_reply")
                    || fin.equals("research") || fin.equals("travel_plan") || fin.equals("habit_check")
                    || fin.equals("ledger") || fin.equals("playbook");
            if (!fin.isEmpty() && !needsModel) {
                turns.add(t0); busy = true; redraw();
                Bg.thread(new Runnable() { public void run() {
                    try { act(t0, fast, fin); remember(q, t0.a); }
                    catch (Throwable e) { t0.a = "Couldn't run: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
                    finally {
                        busy = false; t0.done = true; redraw(); save();
                        if (t0.spoken && Prefs.of(AskAct.this).getBoolean("askSpeak", true) && !t0.a.isEmpty())
                            Voice.speak(AskAct.this, t0.label != null ? t0.a + ". Tap do it to confirm." : t0.a);
                    }
                } }, "tnhud-ask-fast").start();
                return;
            }
        }
        job(t0, new Job() { public void run(Turn t) throws Exception {
            boolean saver = false;
            try { saver = ((android.os.PowerManager) getSystemService(POWER_SERVICE)).isPowerSaveMode(); } catch (Throwable ignored) { }
            state = saver ? "THINKING… · POWER SAVING SLOWS THE MODEL" : "THINKING…"; redraw();   // Samsung's power saving caps the cores' speed
            org.json.JSONObject r = Brain.route(AskAct.this, q, earlier());
            state = null;
            String in = r == null ? "answer" : r.optString("intent", "answer");
            if ("goal".equals(in)) {                               // a loose wish: broken into steps, each routed, run together on DO ALL
                state = "PLANNING\u2026"; redraw();
                String[] st = Brain.plan(AskAct.this, q, earlier());
                state = null;
                if (st != null) { t.sys = "PLAN \u00b7 " + st.length + (st.length == 1 ? " STEP" : " STEPS"); chain(t, st); if (t.act != null) remember(q, t.a); return; }
                in = "answer";
            }
            if ("server".equals(in)) { server(t, r.optString("check", "status"), q); remember(q, t.a); return; }
            if (bridge(t, r, in)) { remember(q, t.a); return; }
            if (act(t, r, in)) { remember(q, t.a); return; }       // what was done is part of the conversation too
            if ("data".equals(in)) {
                t.sys = "FROM YOUR PHONE'S OWN FIGURES";
                Rag.Result rg = Rag.context(AskAct.this, q, true);      // what else the phone holds on it: notes, notifications, the calendar's past
                if (rg != null) { t.rag = rg; t.sys += " \u00b7 " + rg.sourceLine().toUpperCase(Locale.ROOT); }
                stream(t, Brain.factsPrompt(AskAct.this, q) + (rg == null ? "" : "\n\n" + Rag.prompt(rg)), q, true);
            }
            else {
                StringBuilder extra = new StringBuilder();
                Rag.Result rg = Rag.context(AskAct.this, q, false);     // asked of nothing: a snippet goes in when one source answers the question well
                if (rg != null) { t.rag = rg; extra.append("\n\n").append(Rag.prompt(rg)); }
                if (useScreen) { String sc = AskBridges.screenDigest(); if (sc != null) extra.append("\n\n[ATTACHED SCREEN]\n").append(sc); }
                if (useClip) extra.append("\n\n[ATTACHED CLIPBOARD]\n").append(AskBridges.clipDigest(AskAct.this, 5));
                if (useVault) extra.append("\n\n[ATTACHED OBSIDIAN RAG]\n").append(VaultRag.retrieve(AskAct.this, q, 4));
                if (extra.length() > 0) t.sys = (useScreen || useClip || useVault ? "ATTACHED CONTEXT" + (useScreen ? " · SCREEN" : "") + (useClip ? " · CLIP" : "") + (useVault ? " · VAULT" : "") : "FROM YOUR PHONE") + (rg != null ? " · " + rg.sourceLine().toUpperCase(Locale.ROOT) : "");
                t.chat = true;
                stream(t, Brain.SELF + (Brain.viewNote().isEmpty() ? "" : "\n\n" + Brain.viewNote()) + extra, q, true);
            }
        } });
    }

    /** asked again in nearly the same words within two minutes: the answer before it, if it carried snippets from the phone, did not do */
    void rephrasedCheck(String q) {
        for (int i = turns.size() - 1; i >= 0 && i >= turns.size() - 2; i--) {
            Turn p = turns.get(i);
            if (p.rag != null && !p.rag.rated && System.currentTimeMillis() - p.rag.at < 120000L && Rag.rephrased(p.rag.terms, RagIndex.tokens(q))) { Rag.feedback(this, p.rag, false); return; }
        }
    }

    /** the last two exchanges, for the router ("user: ...\nyou: ..."), without the moments in brackets */
    String earlier() {
        StringBuilder b = new StringBuilder();
        try {
            int from = Math.max(1, msgs.length() - 4);
            for (int i = from; i < msgs.length(); i++) {
                org.json.JSONObject m = msgs.getJSONObject(i);
                String role = m.optString("role"), x = m.optString("content").replaceFirst("^\\[[^\\]]*\\]\\s*", "");
                if (x.length() > 400) x = x.substring(0, 400) + "\u2026";
                if (role.equals("user")) b.append("user: ").append(x).append('\n');
                else if (role.equals("assistant")) b.append("you: ").append(x).append('\n');
            }
        } catch (Throwable ignored) { }
        return b.toString().trim();
    }

    /** a request that was done rather than chatted about, kept in the conversation so follow-ups see it */
    void remember(String q, String a) {
        if (a == null || a.isEmpty()) return;
        try {
            msgs.put(new org.json.JSONObject().put("role", "user").put("content", Ask.moment(this) + q));
            msgs.put(new org.json.JSONObject().put("role", "assistant").put("content", a));
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- chains: several requests in one, run in order
    static final java.util.regex.Pattern THEN = java.util.regex.Pattern.compile("(?i)\\s*(?:,\\s*)?(?:\\band then\\b|\\bthen\\b|;)\\s*");
    /** what runs at once when routed (no DO IT of its own): in a chain it waits for DO ALL and runs in its turn */
    static final java.util.Set<String> AT_ONCE = new java.util.HashSet<String>(java.util.Arrays.asList(
            "media", "open", "navigate", "music", "shop", "unshop", "level", "claude",
            "mode", "sysop", "paper", "snapshot", "jot", "rail", "photo", "cook", "brief",
            "privacy", "adshield", "exif", "deep"));

    /** the steps of a chain, or null when q is one request (two to five parts of two words or more, not a question) */
    static String[] steps(String q) {
        String s = q.trim();
        if (s.endsWith("?")) return null;
        String[] p = THEN.split(s);
        if (p.length < 2 || p.length > 5) return null;
        for (int i = 0; i < p.length; i++) { p[i] = p[i].trim(); if (p[i].split("\\s+").length < 2) return null; }
        return p;
    }

    /** each step routed and checked first; DO ALL runs them in order and stops at the first that fails */
    void chain(final Turn t, final String[] parts) throws Exception {
        final ArrayList<Object[]> steps = new ArrayList<Object[]>();     // {part, route, intent, Turn}
        StringBuilder plan = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            state = "READING STEP " + (i + 1) + " OF " + parts.length + "\u2026"; redraw();
            org.json.JSONObject r = Brain.route(this, parts[i]);
            String in = r == null ? "answer" : r.optString("intent", "answer");
            Turn sub = new Turn(); sub.q = parts[i];
            boolean ok;
            if (r == null || in.equals("answer") || in.equals("data") || in.equals("server") || in.equals("help")) ok = false;
            else if (AT_ONCE.contains(in)) { ok = true; sub.a = describe(r, in, parts[i]); }
            else ok = act(sub, r, in) && sub.act != null;
            if (!ok) {
                state = null;
                t.a = "Step " + (i + 1) + " (\u201c" + parts[i] + "\u201d) isn't something I can do" + (sub.a.isEmpty() ? "" : ": " + sub.a) + ". Nothing ran.";
                return;
            }
            steps.add(new Object[]{parts[i], r, in, sub});
            plan.append(i + 1).append(". ").append(sub.a).append('\n');
        }
        state = null;
        t.a = plan.toString().trim();
        t.label = "DO ALL " + steps.size();
        t.act = new Runnable() { public void run() { Bg.thread(new Runnable() { public void run() { runChain(t, steps); } }, "tnhud-ask-chain").start(); } };
    }

    void runChain(Turn t, ArrayList<Object[]> steps) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < steps.size(); i++) {
            Object[] st = steps.get(i);
            final Turn sub = (Turn) st[3];
            String in = (String) st[2], line; boolean ok = true;
            try {
                if (AT_ONCE.contains(in)) {
                    Turn now = new Turn(); now.q = (String) st[0];
                    ok = act(now, (org.json.JSONObject) st[1], in) && !now.a.startsWith("No ") && !now.a.startsWith("It wouldn't");
                    line = now.a;
                } else {
                    final Throwable[] err = new Throwable[1];
                    final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                    runOnUiThread(new Runnable() { public void run() { try { sub.act.run(); } catch (Throwable e) { err[0] = e; } finally { done.countDown(); } } });
                    done.await(10, java.util.concurrent.TimeUnit.SECONDS);
                    ok = err[0] == null;
                    line = sub.a;
                }
            } catch (Throwable e) { ok = false; line = sub.a; }
            out.append(ok ? "\u2713 " : "\u2717 ").append(line).append('\n');
            if (!ok) { out.append("Stopped at step ").append(i + 1).append("; the rest didn't run."); break; }
            t.a = out.toString().trim(); redraw();
            try { Thread.sleep(900); } catch (InterruptedException ignored) { }   // one screen at a time
        }
        t.a = out.toString().trim(); redraw(); save();
    }

    /** the ingredients of a dish onto the shopping list: from a saved recipe of that name, else the model's list; the
     *  staples (salt, pepper, oil, water) and what the pantry holds are left off */
    String shopFor(String dish) {
        ArrayList<String> want = new ArrayList<String>();
        String from = null, dk = dish.toLowerCase(Locale.ROOT);
        try {
            for (Recipe rc : Recipe.all(this)) if (rc.name != null && (rc.name.toLowerCase(Locale.ROOT).contains(dk) || dk.contains(rc.name.toLowerCase(Locale.ROOT)))) {
                for (String ing : rc.ingredients) want.add(Recipe.item(ing));
                from = rc.name; break;
            }
        } catch (Throwable ignored) { }
        if (want.isEmpty()) {
            try {
                state = "LISTING WHAT " + dish.toUpperCase(Locale.getDefault()) + " NEEDS\u2026"; redraw();
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                        .put("items", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string"))))
                        .put("required", new org.json.JSONArray().put("items"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", "List the ingredients to buy for a home-cooked dish for two to four people: "
                                + "one plain item per entry (\"onions\", \"minced beef\", \"lasagne sheets\"), no amounts, no steps, at most 15. British English. Output JSON only: items."))
                        .put(new org.json.JSONObject().put("role", "user").put("content", dish));
                org.json.JSONArray a = new org.json.JSONObject(Ask.complete(this, m, schema, 200)).optJSONArray("items");
                for (int i = 0; a != null && i < a.length() && i < 20; i++) want.add(a.optString(i));
            } catch (Throwable e) { return "Couldn't list what " + dish + " needs: " + e.getMessage(); }
            finally { state = null; }
        }
        ArrayList<String> have = new ArrayList<String>();
        for (String[] p : Pantry.items(this)) have.add(Pantry.norm(p[0]));
        StringBuilder added = new StringBuilder(), skipped = new StringBuilder();
        for (String w : want) {
            String it = w == null ? "" : w.trim();
            if (it.isEmpty()) continue;
            if (Pantry.staple(it) || Pantry.have(it, have)) { skipped.append(skipped.length() > 0 ? ", " : "").append(it); continue; }
            if (Shopping.add(this, it, "")) added.append(added.length() > 0 ? ", " : "").append(it);
        }
        if (added.length() == 0) return "Nothing to add for " + dish + (skipped.length() > 0 ? ": you have " + skipped : "");
        return "Shopping list for " + (from != null ? from + " (your recipe)" : dish) + ": " + added + (skipped.length() > 0 ? ". Left off, you have them: " + skipped : "");
    }

    /** what a step that runs at once will do, before it runs */
    static String describe(org.json.JSONObject r, String in, String said) {
        String x = r.optString("text", "").trim();
        switch (in) {
            case "media": return "Music key: " + r.optString("media", "toggle");
            case "open": return "Open " + r.optString("app", x);
            case "navigate": return "Directions to " + r.optString("location", x);
            case "music": return "Play " + x;
            case "shop": return r.optString("dish", "").isEmpty() ? "Shopping list: " + x : "Shopping list for " + r.optString("dish");
            case "unshop": return "Off the shopping list: " + x;
            case "level": return r.optString("control", "volume") + " " + r.optInt("level", 0) + " %";
            case "claude": return "Hand it to Claude";
            case "mode": return "HUD mode: " + r.optString("mode", "STATUS");
            case "sysop": return "System op: " + r.optString("op", "doctor");
            case "paper": return "Capture paper: " + r.optString("q", "");
            case "snapshot": return "Vault snapshot: " + r.optString("how", "export");
            case "jot": return r.optString("text", "").isEmpty() ? "Open Scratchpad" : "Jot: " + r.optString("text", "");
            case "rail": return "DB rail: " + (r.optString("q", "").isEmpty() ? DbRail.DEFAULT_NAME : r.optString("q", ""));
            case "photo": return "X-T50 " + r.optString("how", "recipes");
            case "cook": return "Recipe lookup: " + r.optString("q", "");
            case "brief": return "Open Daily Brief";
            case "privacy": return "Privacy Shield: " + r.optString("how", "audit");
            case "adshield": return "Ad Shield " + (r.optBoolean("on", true) ? "ON" : "OFF");
            case "exif": return "Photo EXIF stats";
            case "deep": return "Open " + r.optString("q", "");
            default: return said;
        }
    }

    /** Extracts readable metadata/EXIF or text excerpt from a shared file/image/PDF URI */
    String describeSharedStream(android.net.Uri u, String mime) {
        StringBuilder sb = new StringBuilder();
        String name = u.getLastPathSegment();
        try {
            android.database.Cursor q = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE}, null, null, null);
            if (q != null) {
                if (q.moveToFirst()) {
                    String dn = q.getString(0);
                    long sz = q.getLong(1);
                    if (dn != null && !dn.isEmpty()) name = dn;
                    sb.append("Shared file: ").append(name).append(" (").append(Math.max(1, sz / 1024)).append(" KB, ").append(mime == null ? "file" : mime).append(")\n");
                }
                q.close();
            }
        } catch (Throwable ignored) { }
        if (mime != null && mime.startsWith("image/")) {
            try {
                java.io.InputStream in = getContentResolver().openInputStream(u);
                if (in != null) {
                    android.media.ExifInterface ex = new android.media.ExifInterface(in);
                    in.close();
                    String mod = ex.getAttribute(android.media.ExifInterface.TAG_MODEL);
                    String dt = ex.getAttribute(android.media.ExifInterface.TAG_DATETIME);
                    String fl = ex.getAttribute(android.media.ExifInterface.TAG_FOCAL_LENGTH);
                    String iso = ex.getAttribute(android.media.ExifInterface.TAG_ISO_SPEED_RATINGS);
                    String fn = ex.getAttribute(android.media.ExifInterface.TAG_F_NUMBER);
                    String exp = ex.getAttribute(android.media.ExifInterface.TAG_EXPOSURE_TIME);
                    if (mod != null) sb.append("Camera: ").append(mod).append('\n');
                    if (dt != null) sb.append("Taken: ").append(dt).append('\n');
                    if (fl != null || iso != null || fn != null) sb.append("EXIF: ").append(fl == null ? "" : fl + "mm ").append(fn == null ? "" : "f/" + fn + " ").append(exp == null ? "" : exp + "s ").append(iso == null ? "" : "ISO " + iso).append('\n');
                }
            } catch (Throwable ignored) { }
        } else {
            try {
                java.io.InputStream in = getContentResolver().openInputStream(u);
                if (in != null) {
                    byte[] buf = new byte[4096];
                    int n = in.read(buf); in.close();
                    if (n > 0) {
                        String raw = new String(buf, 0, n, "UTF-8").replaceAll("[^\\p{Print}\\n\\t\\u00C0-\\u024F]", " ").replaceAll("\\s{2,}", " ").trim();
                        if (raw.length() > 30) sb.append("Content preview:\n").append(raw.length() > 2400 ? raw.substring(0, 2400) : raw);
                    }
                }
            } catch (Throwable ignored) { }
        }
        return sb.toString().trim();
    }

    /** 1-tap Share-Sheet -> Ask GHOST action selector: Summarize, Translate, Critique, Save to Vault */
    void showShareActions(final String text, final String subject) {
        String preview = (subject != null && !subject.trim().isEmpty() ? subject.trim() : text);
        if (preview.length() > 48) preview = preview.substring(0, 47) + "\u2026";
        final ArrayList<ShareVerbs.Verb> vb = ShareVerbs.of(text);                 // what is in the text: a date, a bill, a request, an address
        ArrayList<String> al = new ArrayList<String>();
        for (ShareVerbs.Verb x : vb) al.add(x.label);
        final int base = al.size();
        al.add("SUMMARIZE"); al.add("TRANSLATE (DE / EN)"); al.add("CRITIQUE & KEY CLAIMS"); al.add("SAVE TO OBSIDIAN VAULT"); al.add("DRAFT A REPLY");
        String[] acts = al.toArray(new String[0]);
        new Glass(this, true, null).list(preview, "SHARE \u203a GHOST", acts, -1, new Glass.Pick() {
            public void on(int w0) {
                if (w0 < base) {
                    ShareVerbs.Verb x = vb.get(w0);
                    if ("navigate".equals(x.id)) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(x.arg))));
                        } catch (Throwable e) {
                            Metro.toast(AskAct.this, "No map app");
                        }
                    }
                    else dump(text, false);                                      // the model splits it into event, bill, to-do and the rest, with a tick to untick
                    return;
                }
                int w = w0 - base;
                if (w == 4) ask("Write a short, friendly reply to this message, in its language, that I can send: " + (text.length() > 1500 ? text.substring(0, 1500) : text), false);
                else if (w == 0) shared(text, subject, "summarize");
                else if (w == 1) shared(text, subject, "translate");
                else if (w == 2) shared(text, subject, "critique");
                else if (w == 3) {
                    String title = subject != null && !subject.trim().isEmpty() ? "**" + subject.trim() + "**\n" : "";
                    Metro.toast(AskAct.this, GhostSkills.appendGemmaFile(AskAct.this, "Shared.md", "GHOST Shared Clips", title + text));
                }
            }
        }).show();
    }

    /** text shared to Ask (or a link to a page, fetched over https and reduced to its text). */
    void shared(final String text, final String subject, final String action) {
        Turn t0 = new Turn();
        boolean link = text.matches("(?s)\\s*https?://\\S+\\s*") || (text.length() < 400 && text.matches("(?s).*https://\\S+.*") && text.split("\\s+").length < 30);
        t0.q = link ? "this page" : (subject != null && !subject.trim().isEmpty() ? subject.trim() : text.length() > 70 ? text.substring(0, 70) + "\u2026" : text);
        t0.sys = "SHARED \u00b7 " + action.toUpperCase(Locale.ROOT);
        final boolean isLink = link;
        job(t0, new Job() { public void run(Turn t) throws Exception {
            String body = text;
            if (isLink) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("https://\\S+").matcher(text);
                if (!m.find()) throw new Exception("only https links can be read");
                state = "READING THE PAGE\u2026"; redraw();
                String[] pg = page(m.group());
                state = null;
                if (pg[0] != null && !pg[0].isEmpty()) t.q = pg[0];
                body = pg[1];
                if (body.trim().length() < 80) throw new Exception("the page has too little text to read (it may need a login or JavaScript)");
            }
            if (body.length() > 6000) { body = body.substring(0, 6000); t.sys = "SHARED \u00b7 " + action.toUpperCase(Locale.ROOT) + " (6K)"; }
            String sysPrompt;
            if ("translate".equals(action)) {
                sysPrompt = "Translate the shared text cleanly: if it is in German (or another non-English language), translate to crisp British English; if it is in English, translate to natural German. Preserve key technical terms. Be concise.";
            } else if ("critique".equals(action)) {
                sysPrompt = "Critique the shared text sharply: list (1) core claim, (2) strongest evidence or point, (3) 2-3 weak spots, missing assumptions, or counter-arguments. Concise bullets.";
            } else {
                sysPrompt = "Summarise the text the user shares in at most five short bullet points (\u2022), in English whatever its language. "
                        + "Then, under \"Terms:\", explain up to three technical or unusual terms from it in plain words, one line each, or leave that out. Be brief.";
            }
            stream(t, sysPrompt, body, false);
        } });
    }

    /** {title, text} of a web page: the paragraphs when there are enough of them, else everything outside scripts and styles */
    static String[] page(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) TN-HUD");
        h.setConnectTimeout(10000); h.setReadTimeout(15000); h.setInstanceFollowRedirects(true);
        java.io.InputStream in = h.getInputStream();
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n;
        while ((n = in.read(b)) > 0 && o.size() < 3000000) o.write(b, 0, n);
        in.close();
        String ct = h.getContentType(); h.disconnect();
        java.util.regex.Matcher cm = java.util.regex.Pattern.compile("(?i)charset=[\"']?([\\w.:-]+)").matcher(ct == null ? "" : ct);
        String head = new String(o.toByteArray(), 0, Math.min(o.size(), 4096), java.nio.charset.StandardCharsets.ISO_8859_1);
        if (!cm.find()) cm = java.util.regex.Pattern.compile("(?i)<meta[^>]+charset=[\"']?([\\w.:-]+)").matcher(head);
        String cs = cm.find() ? cm.group(1) : "UTF-8";
        String html;
        try { html = o.toString(cs); } catch (Exception e) { html = o.toString("UTF-8"); }
        java.util.regex.Matcher tm = java.util.regex.Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(html);
        String title = tm.find() ? clean(tm.group(1)) : null;
        html = html.replaceAll("(?is)<(script|style|noscript|nav|footer|header|aside)[^>]*>.*?</\\1>", " ");
        StringBuilder p = new StringBuilder();
        java.util.regex.Matcher pm = java.util.regex.Pattern.compile("(?is)<(p|h[1-3]|li)[^>]*>(.*?)</\\1>").matcher(html);
        while (pm.find()) { String s = clean(pm.group(2)); if (s.length() > 30) p.append(s).append('\n'); }
        String text = p.length() >= 500 ? p.toString() : clean(html);
        return new String[]{title, text};
    }

    static String clean(String s) {
        return s.replaceAll("(?s)<[^>]+>", " ").replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
                .replaceAll("&#?\\w+;", " ").replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll("\\n\\s*\\n+", "\n").trim();
    }

    void explain(final String text) {
        Turn t0 = new Turn(); t0.q = text; t0.sys = "EXPLAIN · " + Brain.lang(this).toUpperCase(Locale.ROOT);
        job(t0, new Job() { public void run(Turn t) throws Exception { stream(t, Brain.explainPrompt(AskAct.this), text, false); } });
    }

    void vocab() {
        Turn t0 = new Turn(); t0.q = Brain.lang(this) + " words from your day"; t0.sys = "VOCAB · TAP A CARD TO TURN IT";
        job(t0, new Job() { public void run(Turn t) throws Exception {
            state = "PICKING WORDS…"; redraw();
            org.json.JSONArray a = Brain.vocab(AskAct.this);
            state = null;
            ArrayList<String[]> L = new ArrayList<String[]>();
            for (int i = 0; i < a.length(); i++) { org.json.JSONObject o = a.getJSONObject(i); L.add(new String[]{o.optString("word"), o.optString("meaning"), o.optString("example")}); }
            t.cards = L; t.shown = new boolean[L.size()];
            if (L.isEmpty()) t.a = "No " + Brain.lang(AskAct.this) + " words among today's notifications yet.";
            Prefs.of(AskAct.this).edit().putInt("askVocabDay", Days.day(System.currentTimeMillis())).apply();
        } });
    }

    /** an action from the router: described, and run only on DO IT; false when it isn't one */
    boolean act(final Turn t, org.json.JSONObject r, String in) {
        if (r == null) return false;
        final Context c = this;
        final String text = r.optString("text", "").trim(), place = r.optString("place", "").trim();
        switch (in) {
            case "todo": return actTodo(t, r, text, place);
            case "event": return actEvent(t, r, text);
            case "alarm": return actAlarm(t, r);
            case "timer": return actTimer(t, r);
            case "remind": return actRemind(t, r, text);
            case "shell": return actShell(t, r);
            case "scene": return actScene(t, r);
            case "focus": return actFocus(t, r);
            case "winddown":
                t.a = "Wind down: a minute of slow breathing, then night mode"; t.label = "WIND DOWN";
                t.act = new Runnable() { public void run() { startActivity(new Intent(c, WindDownAct.class)); } };
                return true;
            case "escape": return actEscape(t, r);
            case "plan": return actPlan(t, r);
            case "toggle": return actToggle(t, r);
            case "media": return actMedia(t, r);
            case "help": return actHelp(t);
            case "keylib": return actKeylib(t, r);
            case "macro": return actMacro(t, r);
            case "typing": t.a = Typing.report(c); return true;
            case "selftest": t.a = SelfTest.run(c); return true;
            case "notes": t.a = NoteAsk.ask(c, r.optString("q")); return true;
            case "notelog": return actNotelog(t, r);
            case "display": return actDisplay(t, r);
            case "netcut": return actNetcut(t, r);
            case "heq": return actHeq(t, r);
            case "trigger": return actTrigger(t, r);
            case "show": return actShow(t, r);
            case "open": return actOpen(t, r, text);
            case "call": return actCall(t, r, text);
            case "text": return actText(t, r, text);
            case "navigate": return actNavigate(t, r, text);
            case "music": return actMusic(t, text);
            case "task": return actTask(t, text);
            case "shop": return actShop(t, r, text);
            case "unshop": return actUnshop(t, r, text);
            case "note": return actNote(t, text);
            case "read": return actRead(t, r);
            case "reply": return actReply(t, r, text);
            case "level": return actLevel(t, r);
            case "claude": return actClaude(t, text);
            case "mode": return actMode(t, r);
            case "sysop": return actSysop(t, r);
            case "paper": return actPaper(t, r);
            case "snapshot": return actSnapshot(t, r);
            case "jot": return actJot(t, text);
            case "rail": return actRail(t, r);
            case "photo": return actPhoto(t, r);
            case "cook": return actCook(t, r);
            case "brief": return actBrief(t);
            case "privacy": return actPrivacy(t, r);
            case "adshield": return actAdshield(t, r);
            case "exif": return actExif(t, r);
            case "deep": return actDeep(t, r);
            case "smart": return actSmart(t, r, text);
            case "memory": return actMemory(t, r);
            case "research_log": return actResearchLog(t, r);
            case "playbook_list": return actPlaybookList(t);
            default: return false;
        }
    }

    private boolean actTodo(final Turn t, org.json.JSONObject r, final String text, final String place) {
        final Context c = this;
        if (text.isEmpty()) return false;
        if ((place.isEmpty() || place.equalsIgnoreCase("none")) && Assist.installed(c, Assist.TASKS)) return act(t, r, "task");   // your default: Google Tasks
        final String todo = text + (place.isEmpty() || place.equalsIgnoreCase("none") ? "" : " @" + place.toLowerCase(Locale.ROOT));
        t.a = "To-do: " + todo; t.label = "ADD TO-DO";
        t.act = new Runnable() { public void run() {
            Tasks.add(c, todo);
            Metro.toast(c, "Added to your tasks");
        } };
        return true;
    }

    private boolean actEvent(final Turn t, org.json.JSONObject r, final String text) {
        final long start = iso(r.optString("start", ""));
        if (start <= 0 || text.isEmpty()) return false;
        final int len = r.optInt("minutes", 60) > 0 ? r.optInt("minutes", 60) : 60;
        final String loc = r.optString("location", "").trim();
        t.a = "Event: " + text + ", " + new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new java.util.Date(start)) + ", " + len + " min" + (loc.isEmpty() ? "" : ", " + loc);
        t.label = "ADD TO CALENDAR";
        t.act = new Runnable() { public void run() { addEvent(text, start, len, loc); } };
        return true;
    }

    private boolean actAlarm(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final int h = r.optInt("hour", -1), mi = Math.max(0, r.optInt("minute", 0));
        if (h < 0 || h > 23 || mi > 59) return false;
        t.a = String.format(Locale.ROOT, "Alarm %02d:%02d", h, mi); t.label = "SET ALARM";
        t.act = new Runnable() { public void run() {
            try { startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, h)
                    .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, mi).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)); Metro.toast(c, "Alarm set"); }
            catch (Throwable e) { Metro.toast(c, "No clock app"); }
        } };
        return true;
    }

    private boolean actTimer(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final int m = r.optInt("minutes", 0);
        if (m <= 0 || m > 24 * 60) return false;
        t.a = "Timer " + m + " min"; t.label = "START TIMER";
        t.act = new Runnable() { public void run() {
            try { startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_TIMER).putExtra(android.provider.AlarmClock.EXTRA_LENGTH, m * 60)
                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)); Metro.toast(c, "Timer started"); }
            catch (Throwable e) { Metro.toast(c, "No clock app"); }
        } };
        return true;
    }

    private boolean actRemind(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        final String[] who = People.person(c, r.optString("person", "").trim());
        if (who == null || text.isEmpty()) return false;
        t.a = "Remember with " + who[1] + ": " + text; t.label = "KEEP IT";
        t.act = new Runnable() { public void run() { Bonds.remind(c, who[0], who[1], text); Metro.toast(c, "Kept for " + who[1]); } };
        return true;
    }

    private boolean actShell(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final String cmd = r.optString("command", "").trim();
        if (cmd.isEmpty()) return false;
        t.a = "$ " + cmd + "\n\n" + r.optString("explanation", "").trim(); t.label = "RUN IN TERMUX";
        t.act = new Runnable() { public void run() {
            try {
                Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e2) {
                    String o = (out + (err.isEmpty() ? "" : "\n" + err)).trim();
                    if (o.length() > 3000) o = o.substring(0, 3000) + "\n…";
                    t.a = "$ " + cmd + "\n\n" + (e2 != null ? e2 : o.isEmpty() ? "(no output, exit " + exit + ")" : o);
                    redraw();
                } });
            } catch (Throwable e) { Metro.toast(c, "Termux refused: " + Termux.SETUP); }
        } };
        return true;
    }

    private boolean actScene(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final String n = r.optString("name", "");
        if (Scenes.title(n) == null) return false;
        t.a = "Scene: " + Scenes.title(n); t.label = "RUN SCENE";
        t.act = new Runnable() { public void run() { String did = Scenes.run(c, n); if (did != null) Metro.toast(c, did); } };
        return true;
    }

    private boolean actFocus(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final int m = r.optInt("minutes", 25) > 0 ? Math.min(240, r.optInt("minutes", 25)) : 25;
        t.a = "Focus for " + m + " min"; t.label = "START FOCUS";
        t.act = new Runnable() {
            public void run() {
                Metro.toast(c, FocusTimer.start(c, m) ? "Focus until " + Days.hm(System.currentTimeMillis() + m * 60000L) : "Focus needs do-not-disturb access");
            }
        };
        return true;
    }

    private boolean actEscape(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final int m = Math.max(0, r.optInt("minutes", 5));
        final String who = r.optString("person", "").trim().isEmpty() ? Prefs.of(c).getString("escName", "Home") : r.optString("person", "").trim();
        t.a = "A made-up call from " + who + " in " + m + " min"; t.label = "SCHEDULE IT";
        t.act = new Runnable() {
            public void run() {
                EscapeAct.schedule(c, Math.max(10, m * 60), who);
                Metro.toast(c, "Escape call at " + Days.hm(System.currentTimeMillis() + Math.max(10, m * 60) * 1000L));
            }
        };
        return true;
    }

    private boolean actPlan(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final String[] who = People.person(c, r.optString("person", "").trim());
        int[] rg = Plan.range(r.optString("when", ""), java.util.Calendar.getInstance());
        if (who == null) return false;
        if (rg == null) rg = new int[]{0, 7};
        final ArrayList<Long> s = Plan.find(c, rg);
        if (s.isEmpty()) { t.a = "No free two hours with " + who[1] + " then: the calendar is full."; return true; }
        final long now = System.currentTimeMillis();
        t.a = "Offer " + who[1] + ": " + Plan.message(s, now); t.label = "OPEN THE MESSAGE";
        t.act = new Runnable() { public void run() {
            Intent i = Plan.compose(c, who[1], Plan.number(c, who[0]), Plan.message(s, now));
            try { startActivity(i); } catch (Throwable e) { if (i.getPackage() != null) try { startActivity(i.setPackage(null)); } catch (Throwable ignored) { } }
        } };
        return true;
    }

    private boolean actToggle(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final String what = r.optString("setting", "");
        final boolean on = r.optBoolean("on", true);
        if (what.isEmpty()) return false;
        t.a = (what.equals("torch") ? "Torch" : what.replace('_', ' ') + (on ? " on" : " off")); t.label = "SWITCH";
        t.act = new Runnable() { public void run() { t.a = toggle(c, what, on); redraw(); } };
        return true;
    }

    private boolean actMedia(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final String k = r.optString("media", "toggle");
        final String cmd = k.equals("next") ? "next" : k.equals("prev") ? "prev" : "toggle";
        Link.send(c, "media", cmd, 0);                           // music keys act at once: nothing to undo
        t.a = cmd.equals("toggle") ? "Play / pause" : cmd.equals("next") ? "Next track" : "Previous track";
        return true;
    }

    private boolean actHelp(final Turn t) {
        t.a = Actions.summary();
        return true;
    }

    /** key and tempo of the music library, and what mixes (KeyLib) */
    private boolean actKeylib(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how");
        if (how.equals("start")) t.a = KeyLib.start(c);
        else if (how.equals("stop")) { KeyLib.stop = true; t.a = KeyLib.running ? "Stopping after this track." : "Nothing is running."; }
        else if (how.equals("mix")) t.a = KeyLib.mixWith(c);
        else if (how.equals("walk")) t.a = KeyLib.walkMix(c);
        else if (how.equals("dinner")) t.a = KeyLib.dinnerMix(c);
        else if (how.equals("setlist")) t.a = KeyLib.setlist(c, r.optInt("n", 12));
        else t.a = KeyLib.report(c);
        return true;
    }

    /** recorded taps and swipes (Macro) */
    private boolean actMacro(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how");
        if (how.equals("record")) t.a = Macro.start(c, r.optString("name"));
        else if (how.equals("stop")) t.a = Macro.stop(c, true);
        else if (how.equals("run")) t.a = Macro.run(c, r.optString("name"));
        else if (how.equals("cancel")) { Macro.cancel = true; t.a = Macro.running ? "Stopping the macro." : "No macro is running."; }
        else if (how.equals("delete")) t.a = Macro.delete(c, r.optString("name"));
        else t.a = Macro.list(c);
        return true;
    }

    /** a week of notifications (NoteLog) */
    private boolean actNotelog(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        t.a = "forget".equals(r.optString("how")) ? NoteLog.forget(c) : NoteLog.say(c, r.optString("q"));
        return true;
    }

    /** text size and animations (Display) */
    private boolean actDisplay(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        if ("status".equals(r.optString("how"))) t.a = Display.status(c);
        else t.a = Display.apply(c, r.optString("profile"));
        return true;
    }

    /** one app's network off or on (NetCut) */
    private boolean actNetcut(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how");
        if (how.equals("list")) t.a = NetCut.list(c);
        else if (how.equals("all")) t.a = NetCut.unblockAll(c);
        else {
            String[] ap = NetCut.app(c, r.optString("app"));
            t.a = ap == null ? "No app called \u201c" + r.optString("app") + "\u201d." : NetCut.set(c, ap[0], ap[1], how.equals("block"));
        }
        return true;
    }

    /** the headphones' correction curve (HeadEq) */
    private boolean actHeq(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how");
        if (how.equals("on")) {
            Prefs.of(c).edit().putBoolean("heqOn", true).apply();
            t.a = "Headphone EQ on. It looks up AutoEq's curve for your headphones when Bluetooth audio connects (their name is matched against AutoEq's public list on GitHub; nothing else is sent).";
        } else if (how.equals("off")) { HeadEq.off(c); t.a = "Headphone EQ off."; }
        else t.a = HeadEq.status(c);
        return true;
    }

    /** when / then rules (Trigger) */
    private boolean actTrigger(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how");
        if (how.equals("list")) t.a = Trigger.list(c);
        else if (how.equals("clear")) { Trigger.clear(c); t.a = "All triggers removed."; }
        else if (how.equals("remove")) t.a = Trigger.remove(c, r.optInt("n")) ? "Removed trigger " + r.optInt("n") + "." : "There is no trigger " + r.optInt("n") + ".";
        else {
            String why = Trigger.add(c, r.optString("event"), r.optString("act"));
            t.a = why.isEmpty() ? "Done: when " + Trigger.say(r.optString("event")) + ", " + Trigger.titleOf(c, r.optString("act")) + "." : why;
        }
        return true;
    }

    /** the home's dial scrubbed to a day (Show) */
    private boolean actShow(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        int day = r.optInt("day", 0); long at = 12 * 3600000L; String extra = null;
        if ("most".equals(r.optString("how"))) {
            Object[] mo = Show.most(c);
            if (mo == null) { t.a = "No walk, run or ride kept in the last week."; return true; }
            day = (Integer) mo[0]; at = (Long) mo[1]; extra = String.format(Locale.UK, "%.1f km, a %s from %s", (Float) mo[2], mo[3], Day.hm(Spend.dayStart(System.currentTimeMillis()) + at));
        } else if (day == 0) at = Math.max(0, System.currentTimeMillis() - Spend.dayStart(System.currentTimeMillis()));
        if (!Show.run(day, at)) { t.a = "The home isn't up."; return true; }
        t.a = Show.answer(day, extra);
        return true;
    }

    private boolean actOpen(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        Actions.A reg = Actions.match(r.optString("app", text));     // TN-HUD's own pages and actions first (Actions)
        if (reg != null && Actions.intent(c, reg) == null) {
            final String id = reg.id;
            String did = Actions.run(c, id);
            t.a = did == null ? "It wouldn't run: " + reg.title : did;
            return true;
        }
        final Object[] a = Assist.app(c, r.optString("app", text));
        if (a == null) { t.a = "No app called \u201c" + r.optString("app", text) + "\u201d"; return true; }
        t.a = "Opening " + a[0];
        runOnUiThread(new Runnable() {
            public void run() {
                try {
                    startActivity(((Intent) a[1]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable e) {
                    Metro.toast(c, "It wouldn't open");
                }
            }
        });
        return true;
    }

    private boolean actCall(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        final String[] who = People.person(c, r.optString("person", text).trim());
        if (who == null) { t.a = "No contact called \u201c" + r.optString("person", text) + "\u201d"; return true; }
        final String num = Plan.number(c, who[0]);
        if (num == null) { t.a = who[1] + " has no number"; return true; }
        t.a = "Call " + who[1] + " (" + num + ")"; t.label = "CALL";
        t.act = new Runnable() { public void run() {
            Intent i = new Intent(checkSelfPermission("android.permission.CALL_PHONE") == 0 ? Intent.ACTION_CALL : Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(num)));
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable e) { Metro.toast(c, "Couldn't place the call"); }
        } };
        return true;
    }

    private boolean actText(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        final String[] who = People.person(c, r.optString("person", "").trim());
        if (who == null || text.isEmpty()) return false;
        t.a = "To " + who[1] + ": " + text; t.label = "OPEN THE MESSAGE";
        t.act = new Runnable() { public void run() {
            Intent i = Plan.compose(c, who[1], Plan.number(c, who[0]), text);
            try {
                startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable e) {
                if (i.getPackage() != null) try { startActivity(i.setPackage(null)); } catch (Throwable ignored) { }
            }
        } };
        return true;
    }

    private boolean actNavigate(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        final String to = r.optString("location", text).trim();
        if (to.isEmpty()) return false;
        t.a = "Directions to " + to;
        runOnUiThread(new Runnable() { public void run() {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(to))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable e) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(to))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable e2) {
                    Metro.toast(c, "No maps app");
                }
            }
        } });
        return true;
    }

    private boolean actMusic(final Turn t, final String text) {
        final Context c = this;
        if (text.isEmpty()) return false;
        t.a = Assist.music(c, text);                              // on the worker: the model may pick from your library
        return true;
    }

    private boolean actTask(final Turn t, final String text) {
        final Context c = this;
        if (text.isEmpty()) return false;
        t.a = "Google Tasks: " + text; t.label = "ADD TO TASKS";
        t.act = new Runnable() { public void run() { try { startActivity(Assist.task(c, text)); } catch (Throwable e) { Metro.toast(c, "Google Tasks wouldn't open"); } } };
        return true;
    }

    private boolean actShop(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        String dish = r.optString("dish", "").trim();
        if (!dish.isEmpty()) { t.a = shopFor(dish); return true; }   // a meal: its ingredients, less what you have
        if (text.isEmpty()) return false;
        StringBuilder got = new StringBuilder();
        for (String it : text.split(",| and ")) if (Shopping.add(c, it.trim(), "")) { if (got.length() > 0) got.append(", "); got.append(it.trim()); }
        t.a = got.length() == 0 ? "Already on the shopping list" : "Shopping list: " + got;
        return true;
    }

    /** off the list; bought things go to the pantry, as a tap on the list does */
    private boolean actUnshop(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        if (text.isEmpty()) return false;
        java.util.ArrayList<String[]> L = Shopping.list(c);
        if (text.matches("(?i)\\s*(?:all|everything|the (?:whole )?(?:shopping )?list|it)\\s*")) {
            Shopping.save(c, new java.util.ArrayList<String[]>());
            t.a = L.isEmpty() ? "The shopping list is already empty" : "Shopping list cleared: " + L.size() + (L.size() == 1 ? " thing" : " things") + " off";
            return true;
        }
        boolean bought = r.optBoolean("bought", false);
        StringBuilder gone = new StringBuilder(), miss = new StringBuilder();
        for (String it : text.split(",| and | und | og ")) {
            it = it.trim();
            if (it.isEmpty()) continue;
            java.util.ArrayList<String> hit = Shopping.find(c, it);
            if (hit.isEmpty()) { if (miss.length() > 0) miss.append(", "); miss.append(it); continue; }
            for (String h : hit) {
                if (bought) Pantry.ticked(c, h, ""); else Shopping.remove(c, h);
                if (gone.length() > 0) gone.append(", "); gone.append(h);
            }
        }
        t.a = (gone.length() == 0 ? "" : "Off the shopping list: " + gone + (bought ? " (into the pantry)" : ""))
                + (miss.length() == 0 ? "" : (gone.length() == 0 ? "" : ". ") + "Not on the list: " + miss
                + (L.isEmpty() ? "" : ". On it: " + Shopping.joined(Shopping.list(c), 12)));
        return true;
    }

    private boolean actNote(final Turn t, final String text) {
        final Context c = this;
        if (text.isEmpty()) return false;
        t.a = "Note: " + text; t.label = Vault.on(c) ? "SAVE TO PHONE NOTES" : "KEEP IT";
        t.act = new Runnable() { public void run() {
            if (Vault.on(c)) { Vault.note(c, text, null); Metro.toast(c, "Saved to phone/Notes.md"); return; }
            try { startActivity(Assist.note(c, text)); } catch (Throwable e) { Metro.toast(c, "No notes app"); } } };
        return true;
    }

    private boolean actRead(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        ArrayList<Object[]> L = Assist.messages(c, r.optString("person", ""));
        if (L.isEmpty()) { t.a = "No new messages"; return true; }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < 5; i++) {
            String tx = (String) L.get(i)[3];
            if (tx.length() > 160) tx = tx.substring(0, 157) + "\u2026";
            b.append(L.get(i)[1]).append(((String) L.get(i)[2]).isEmpty() ? "" : " on " + L.get(i)[2]).append(": ").append(tx).append('\n');
        }
        if (locked()) { final String all = b.toString().trim(); t.a = L.size() + (L.size() == 1 ? " message" : " messages") + ": unlock to hear them"; t.label = "UNLOCK";
            t.act = new Runnable() { public void run() { t.a = all; redraw(); if (t.spoken) Voice.speak(c, all); } }; return true; }
        t.a = b.toString().trim();
        return true;
    }

    private boolean actReply(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        ArrayList<Object[]> L = Assist.messages(c, r.optString("person", ""));
        if (L.isEmpty() || text.isEmpty()) { t.a = "No message to answer" + (r.optString("person", "").isEmpty() ? "" : " from " + r.optString("person", "")); return true; }
        final int i = (Integer) L.get(0)[0];
        final String key = Link.nKey[i], who = (String) L.get(0)[1];
        if (i >= Link.nReply.length || !Link.nReply[i]) { t.a = who + "'s message has no reply button"; return true; }
        t.a = "Reply to " + who + ": " + text; t.label = "SEND";
        t.act = new Runnable() { public void run() { Link.reply(c, key, text); Metro.toast(c, "Sent to " + who); } };
        return true;
    }

    private boolean actLevel(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        final String ctl = r.optString("control", "volume");
        final int lv = r.optInt("level", -1);
        if (lv < 0) return false;
        runOnUiThread(new Runnable() { public void run() { t.a = Assist.level(c, ctl, lv); redraw(); } });
        t.a = ctl + " " + lv + " %";
        return true;
    }

    private boolean actClaude(final Turn t, final String text) {
        final Context c = this;
        final Intent i = Assist.claude(c, text.isEmpty() ? t.q : text);
        if (i == null) { t.a = "The Claude app isn't installed"; return true; }
        t.a = "Handing it to Claude";
        runOnUiThread(new Runnable() { public void run() { try { startActivity(i); } catch (Throwable e) { Metro.toast(c, "Claude wouldn't open"); } } });
        return true;
    }

    private boolean actMode(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String md = r.optString("mode", "STATUS");
        if ("STATUS".equals(md)) {
            String cur = ModeEngine.active(c);
            int blk = FocusShield.blockedToday(c);
            t.a = (cur == null || cur.isEmpty() ? "No active HUD mode." : "Active mode: " + cur + ".")
                    + (FocusTimer.running(c) ? " Focus timer running." : "")
                    + (blk > 0 ? " Focus Shield blocked " + blk + " distractions today." : "")
                    + "\nModes: DEEP WORK, COMMUTE, HOME EVENING, PHOTO WALK, TRAVEL, NIGHTSTAND.";
        } else if ("OFF".equals(md)) {
            t.a = ModeEngine.clear(c);
        } else {
            t.a = ModeEngine.apply(c, md);
        }
        return true;
    }

    private boolean actSysop(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String op = r.optString("op", "doctor");
        if ("doctor".equals(op)) { t.sys = "SYSTEM HEALTH"; t.a = Doctor.report(c); return true; }
        if ("power".equals(op)) {
            t.a = "Opening Power & System sheet";
            runOnUiThread(new Runnable() { public void run() { PowerSheet.show(AskAct.this); } });
            return true;
        }
        if ("rebind".equals(op)) {
            Link.send(c, "refresh", null, 0);
            t.a = "Requested TN-HUD Link refresh.";
            return true;
        }
        if (!Priv.ready()) { t.a = "That needs Shizuku running."; return true; }
        if ("trim".equals(op)) {
            Priv.run("pm trim-caches 512M");
            t.a = "Trimmed app caches (512 MB target).";
        } else if ("hz60".equals(op) || "hz120".equals(op)) {
            boolean s60 = "hz60".equals(op);
            Priv.run("settings put system peak_refresh_rate " + (s60 ? "60.0" : "120.0") + " && settings put system min_refresh_rate " + (s60 ? "60.0" : "24.0"));
            t.a = "Display refresh rate set to " + (s60 ? "60 Hz" : "120 Hz") + ".";
        } else if ("guard_on".equals(op) || "guard_off".equals(op)) {
            boolean on = "guard_on".equals(op);
            Priv.run("settings put global protect_battery " + (on ? "1" : "0"));
            t.a = "80% Charge Guard " + (on ? "enabled" : "disabled") + ".";
        } else return false;
        return true;
    }

    private boolean actPaper(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String q0 = r.optString("q", "").trim();
        if (q0.isEmpty()) return false;
        t.sys = "PAPER CAPTURE \u00b7 OBSIDIAN";
        state = "FETCHING METADATA\u2026"; redraw();
        t.a = PaperCapture.capture(c, q0);
        state = null;
        return true;
    }

    private boolean actSnapshot(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how", "export");
        if ("restore".equals(how)) {
            t.a = "Restore TN-HUD config from Obsidian Backups/tnhud-snapshot.json?";
            t.label = "RESTORE";
            t.act = new Runnable() { public void run() { t.a = SnapshotSync.restoreSnapshot(c); redraw(); } };
        } else {
            t.a = SnapshotSync.exportSnapshot(c);
        }
        return true;
    }

    private boolean actJot(final Turn t, final String text) {
        final Context c = this;
        if (text.isEmpty()) {
            t.a = "Opening Scratchpad";
            runOnUiThread(new Runnable() { public void run() { ScratchSheet.show(AskAct.this); } });
        } else if (Vault.on(c)) {
            Vault.note(c, text, null);
            t.a = "Saved to Obsidian phone/Notes.md: " + text;
        } else {
            Prefs.of(c).edit().putString("scratchDraft", text).apply();
            t.a = "Saved to Scratchpad draft: " + text;
        }
        return true;
    }

    private boolean actRail(final Turn t, org.json.JSONObject r) {
        String st = r.optString("q", "").trim();
        t.sys = "DB LIVE RAIL";
        state = "FETCHING DEPARTURES\u2026"; redraw();
        t.a = DbRail.departures(st);
        state = null;
        return true;
    }

    private boolean actPhoto(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how", "recipes");
        if ("sync".equals(how)) {
            t.a = FilmRecipeVault.syncObsidian(c);
        } else if ("light".equals(how)) {
            String lt = Fuji.lightNow(c);
            ArrayList<String[]> recs = Fuji.recipes(lt);
            String pick = recs.isEmpty() ? "" : " · recommended: " + recs.get(0)[0];
            HudRenderer.Data d = HudBus.data;
            String sun = d != null && d.lkSun != null ? " · " + (d.lkSunLabel == null ? "Sun" : d.lkSunLabel) + " " + d.lkSun : "";
            t.a = "Light now: " + lt + pick + sun;
            t.label = "OPEN PHOTO ASSIST";
            t.act = new Runnable() { public void run() { startActivity(new Intent(c, FujiAct.class)); } };
        } else {
            ArrayList<FilmRecipeVault.Recipe> list = FilmRecipeVault.load(c);
            StringBuilder sb = new StringBuilder("X-T50 film recipes (" + list.size() + "):\n");
            for (FilmRecipeVault.Recipe fr : list) sb.append("\u2022 ").append(fr.name).append(" — ").append(fr.sim).append(" · ").append(fr.wb).append('\n');
            t.a = sb.toString().trim();
            t.label = "OPEN PHOTO ASSIST";
            t.act = new Runnable() { public void run() { startActivity(new Intent(c, FujiAct.class)); } };
        }
        return true;
    }

    private boolean actCook(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String q0 = r.optString("q", "").trim().toLowerCase(Locale.ROOT);
        ArrayList<Recipe> all = Recipe.all(c);
        StringBuilder sb = new StringBuilder();
        int hits = 0;
        for (Recipe rc : all) {
            if (rc.name == null) continue;
            if (rc.name.toLowerCase(Locale.ROOT).indexOf(q0) >= 0) {
                hits++;
                sb.append("\u2022 ").append(rc.name).append(" (").append(rc.ingredients.size()).append(" ingredients, ").append(rc.steps.size()).append(" steps)\n");
            }
        }
        t.a = hits == 0 ? "No saved recipe matching \"" + r.optString("q", "") + "\" (have " + all.size() + " in Kitchen)." : sb.toString().trim();
        t.label = "OPEN KITCHEN";
        t.act = new Runnable() { public void run() { startActivity(new Intent(c, KitchenAct.class)); } };
        return true;
    }

    private boolean actBrief(final Turn t) {
        final Context c = this;
        t.a = "Opening Daily Brief";
        runOnUiThread(new Runnable() { public void run() { startActivity(new Intent(c, BriefAct.class)); } });
        return true;
    }

    private boolean actPrivacy(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String how = r.optString("how", "audit");
        t.sys = "PRIVACY SHIELD \u00b7 SHIZUKU";
        if ("kill".equals(how)) {
            t.a = "Lock down all installed social media apps (strip location, clipboard, cam/mic, scans, background & restrict standby)?";
            t.label = "KILL TRACKING";
            t.act = new Runnable() { public void run() {
                Bg.thread(new Runnable() { public void run() { t.a = PrivacyShield.killSocial(c); redraw(); } }, "priv-kill").start();
            } };
        } else if ("restore".equals(how)) {
            t.a = PrivacyShield.restoreSocial(c);
        } else if ("sensors_on".equals(how) || "sensors_off".equals(how)) {
            t.a = PrivacyShield.applySensorRule(c, "sensors_on".equals(how));
        } else if ("lock".equals(how) || "unlock".equals(how)) {
            t.a = PrivacyShield.lockApp(c, r.optString("app", ""), "lock".equals(how));
        } else if ("grant".equals(how)) {
            t.a = PrivacyShield.tempGrant(c, r.optString("app", ""), r.optString("op", ""), r.optInt("minutes", 10));
        } else {
            t.a = PrivacyShield.audit(c);
        }
        return true;
    }

    private boolean actAdshield(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        t.sys = "AD SHIELD \u00b7 SHIZUKU";
        boolean on = r.optBoolean("on", true);
        String dns = r.optString("dns", "");
        t.a = PrivacyShield.adShield(c, on, dns);
        return true;
    }

    private boolean actExif(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        t.sys = "PHOTO EXIF INTELLIGENCE";
        state = "SCANNING EXIF\u2026"; redraw();
        t.a = AskBridges.exifStats(c, r.optString("q", ""));
        state = null;
        return true;
    }

    private boolean actDeep(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        String res = AskBridges.deepOpen(c, r.optString("q", ""));
        t.a = res != null ? res : "Couldn't resolve deep link: " + r.optString("q", "");
        return true;
    }

    private boolean actSmart(final Turn t, org.json.JSONObject r, final String text) {
        final Context c = this;
        t.sys = "ASK \u00b7 ACROSS THE PHONE";
        t.a = "\u2026";
        Extra.run(c, r.optString("q", ""), new Extra.Out() {
            public void text(String s) { t.a = s; redraw(); }
            public void plate(String label, Runnable act) { t.label = label; t.act = act; redraw(); }
        });
        return true;
    }

    private boolean actMemory(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        t.sys = "GHOST MEMORY \u00b7 PHONE/GEMMA";
        String how = r.optString("how", "status");
        if ("rag".equals(how)) { t.sys = "ASK'S MEMORY \u00b7 ON THIS PHONE"; t.a = Rag.status(c); }
        else if ("ragforget".equals(how)) t.a = Rag.forget(c);
        else if ("ragmute".equals(how)) { String[] w = r.optString("text", "on all").split(" ", 2); t.a = Rag.mute(c, w.length > 1 ? w[1] : "all", w[0].equals("off")); }
        else if ("save".equals(how)) {
            t.a = VaultRag.remember(c, r.optString("text", ""));
        } else {
            t.a = VaultRag.status(c);
        }
        return true;
    }

    private boolean actResearchLog(final Turn t, org.json.JSONObject r) {
        final Context c = this;
        t.sys = "RESEARCH LOG \u00b7 OBSIDIAN";
        t.a = GhostSkills.appendGemmaFile(c, "Research.md", "GHOST Research Log", "- " + r.optString("text", ""));
        return true;
    }

    private boolean actPlaybookList(final Turn t) {
        final Context c = this;
        t.sys = "PLAYBOOKS \u00b7 PHONE/GEMMA";
        t.a = GhostSkills.loadPlaybook(c, "");
        return true;
    }

    /** Gemma-powered system bridges: Screen-Context, UI Pilot, Inbox Triage, dumpsys Diagnostics, Clipboard Co-Pilot, Vault RAG, Routine Compiler */
    boolean bridge(final Turn t, org.json.JSONObject r, String in) throws Exception {
        if (r == null) return false;
        final Context c = this;
        switch (in) {
            case "screen": {
                t.sys = "SCREEN CONTEXT \u00b7 ACCESSIBILITY";
                String sc = AskBridges.screenDigest();
                if (sc == null) { t.a = "No screen text captured. Open the target app, then trigger Ask (requires TN-HUD Accessibility service)."; return true; }
                String prompt = "Answer the user's request using only this captured text from their phone screen. Be concise.\n\n" + sc;
                stream(t, prompt, r.optString("q", t.q), true);
                return true;
            }
            case "pilot": {
                t.sys = "UI PILOT \u00b7 CONFIRM EACH STEP";
                String sc = AskBridges.screenDigest();
                if (sc == null) { t.a = "No screen tree available. Open the target app first, then trigger Ask."; return true; }
                state = "PLANNING UI STEP\u2026"; redraw();
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", AskBridges.uiPilotSystemPrompt(sc)))
                        .put(new org.json.JSONObject().put("role", "user").put("content", r.optString("q", t.q)));
                org.json.JSONObject step = new org.json.JSONObject(Ask.complete(c, m, AskBridges.uiPilotSchema(), 180));
                state = null;
                final String act = step.optString("action", "done");
                final String target = step.optString("target", "");
                final String txt = step.optString("text", "");
                String why = step.optString("why", "");
                if ("done".equals(act)) { t.a = "UI Pilot: " + why; return true; }
                t.a = "Next UI step: " + act.toUpperCase(Locale.ROOT) + (target.isEmpty() ? "" : " \"" + target + "\"")
                        + (txt.isEmpty() ? "" : " -> \"" + txt + "\"") + "\n" + why;
                t.label = "RUN UI STEP";
                t.act = new Runnable() { public void run() {
                    moveTaskToBack(true);
                    v.postDelayed(new Runnable() { public void run() {
                        String res = ShadeService.performUiAction(act, target, txt);
                        Metro.toast(c, res);
                    } }, 450);
                } };
                return true;
            }
            case "triage": {
                t.sys = "INBOX TRIAGE";
                String digest = AskBridges.inboxDigest(c);
                stream(t, "Summarise the user's unread messages below by urgency (VIP first), naming who needs a reply and suggesting one-line replies where useful. Be concise.\n\n" + digest, "Triage my unread messages", true);
                return true;
            }
            case "diagnose": {
                String kind = r.optString("kind", "battery");
                t.sys = "SHIZUKU DUMPSYS \u00b7 " + kind.toUpperCase(Locale.ROOT);
                state = "READING DUMPSYS\u2026"; redraw();
                String raw = AskBridges.dumpsysDigest(kind);
                state = null;
                if (raw.startsWith("System dumpsys") || raw.startsWith("dumpsys returned")) { t.a = raw; return true; }
                stream(t, "Diagnose the phone's " + kind + " behaviour from this Android dumpsys output. Name the top culprit packages/causes and any concrete action the user can take (e.g. lock down an app or switch to 60 Hz). Be concise.\n\n" + raw, t.q, true);
                return true;
            }
            case "clip": {
                t.sys = "CLIPBOARD CO-PILOT";
                String clips = AskBridges.clipDigest(c, 8);
                stream(t, "Use the user's recent clipboard entries below to fulfil their request concisely.\n\n" + clips, r.optString("q", t.q), true);
                return true;
            }
            case "vault": {
                t.sys = "OBSIDIAN RAG \u00b7 PHONE/GEMMA + FULL VAULT";
                state = "RETRIEVING FROM VAULT\u2026"; redraw();
                String hits = VaultRag.retrieve(c, r.optString("q", t.q), 6);
                state = null;
                if (hits.startsWith("No Obsidian") || hits.startsWith("Obsidian vault is not")) { t.a = hits; return true; }
                stream(t, "Answer the runner's question using only these retrieved snippets from their Obsidian vault (phone/gemma/ + full vault). Cite the file path for every fact. Be concise.\n\n" + hits, r.optString("q", t.q), true);
                return true;
            }
            case "routine": {
                t.sys = "ROUTINE COMPILER";
                state = "COMPILING ROUTINE\u2026"; redraw();
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", AskBridges.routineCompilerPrompt()))
                        .put(new org.json.JSONObject().put("role", "user").put("content", r.optString("q", t.q)));
                org.json.JSONObject rule = new org.json.JSONObject(Ask.complete(c, m, AskBridges.routineSchema(), 180));
                state = null;
                final String ev = rule.optString("event", "").trim(), ac = rule.optString("action", "").trim();
                String sum = rule.optString("summary", "when " + ev + " -> " + ac);
                if (ev.isEmpty() || ac.isEmpty()) { t.a = "Couldn't compile that into a trigger rule."; return true; }
                t.a = "Routine: " + sum + "\n(" + ev + " \u2192 " + ac + ")";
                t.label = "ADD ROUTINE";
                t.act = new Runnable() { public void run() {
                    String why = Trigger.add(c, ev, ac);
                    Metro.toast(c, why.isEmpty() ? "Routine added" : why);
                } };
                return true;
            }
            case "meeting_brief": {
                t.sys = "TACTICAL BRIEF \u00b7 CALENDAR + VAULT + COMMS";
                state = "ASSEMBLING DOSSIER\u2026"; redraw();
                String ctx = GhostSkills.meetingBriefContext(c, r.optString("q", ""));
                state = null;
                stream(t, "Prepare a 4-bullet tactical pre-meeting/pre-call brief using only this phone & Obsidian vault context (last contact, open commitments, relevant notes, key talking points). Be concise.\n\n" + ctx, t.q, true);
                return true;
            }
            case "distill": {
                t.sys = "NIGHTLY DISTILLER \u00b7 CHRONICLE \u203a OBSIDIAN";
                state = "READING CHRONICLE\u2026"; redraw();
                String ctx = GhostSkills.distillDayContext(c);
                state = null;
                stream(t, "Distil today's phone activity into a crisp 4-5 bullet nightly journal reflection in Markdown, plus one optional 'Remember:' line if a durable personal fact stands out. Be concise.\n\n" + ctx, "Distil today", false);
                final String body = t.a;
                t.label = "SAVE TO JOURNAL";
                t.act = new Runnable() { public void run() {
                    Metro.toast(c, GhostSkills.appendGemmaFile(c, "Journal.md", "GHOST Daily Journal", body));
                } };
                return true;
            }
            case "ghost_reply": {
                String who = r.optString("person", "").trim();
                ArrayList<Object[]> L = Assist.messages(c, who);
                if (L.isEmpty()) { t.a = "No unread message found from " + who + "."; return true; }
                int idx = (Integer) L.get(0)[0];
                String sender = (String) L.get(0)[1];
                String body = (String) L.get(0)[3];
                String key = idx < Link.nKey.length ? Link.nKey[idx] : null;
                boolean canReply = idx < Link.nReply.length && Link.nReply[idx];
                runGhostReply(t, sender, body, key, canReply);
                return true;
            }
            case "research": {
                t.sys = "RESEARCH COMPANION \u00b7 VAULT RAG";
                state = "SCANNING PAPERS & NOTES\u2026"; redraw();
                String ctx = GhostSkills.researchContext(c, r.optString("q", t.q));
                state = null;
                stream(t, "Answer the runner's research question using only these retrieved Obsidian papers and project notes. Cite file paths accurately and highlight gaps rather than guessing. Be concise.\n\n" + ctx, r.optString("q", t.q), true);
                return true;
            }
            case "travel_plan": {
                t.sys = "TRAVEL CO-PILOT \u00b7 WEATHER + TRANSIT + VAULT";
                state = "GATHERING TRAVEL CONTEXT\u2026"; redraw();
                String ctx = GhostSkills.travelContext(c, r.optString("q", ""));
                state = null;
                stream(t, "Synthesise a concise, actionable travel brief (timing, weather/packing, transit, vault itinerary notes) from this live phone and Obsidian context.\n\n" + ctx, t.q, true);
                return true;
            }
            case "habit_check": {
                t.sys = "HABIT & SLEEP ANALYST";
                state = "CORRELATING 21-DAY DATA\u2026"; redraw();
                String ctx = GhostSkills.habitAnalysisContext(c, r.optString("q", ""));
                state = null;
                stream(t, "Analyse the runner's 21-day sleep, steps, screen time, Focus Shield blocks, and Obsidian notes. Point out concrete correlations and 2 actionable tweaks. Quote exact figures.\n\n" + ctx, t.q, true);
                return true;
            }
            case "ledger": {
                t.sys = "SCREEN TO LEDGER \u00b7 BILLS / RETURNS / OBSIDIAN";
                String sc = AskBridges.screenDigest();
                if (sc == null) { t.a = "No screen text captured. Open the invoice, receipt, or delivery confirmation first, then trigger Ask."; return true; }
                state = "EXTRACTING LEDGER\u2026"; redraw();
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", GhostSkills.ledgerPrompt()))
                        .put(new org.json.JSONObject().put("role", "user").put("content", sc));
                final org.json.JSONObject rec = new org.json.JSONObject(Ask.complete(c, m, GhostSkills.ledgerSchema(), 200));
                state = null;
                t.a = rec.optString("kind", "receipt").toUpperCase(Locale.ROOT) + " \u00b7 " + rec.optString("vendor", "?")
                        + (rec.optString("amount", "").isEmpty() ? "" : " \u00b7 " + rec.optString("amount"))
                        + (rec.optString("due_iso", "").isEmpty() ? "" : " \u00b7 due " + rec.optString("due_iso"))
                        + "\n" + rec.optString("summary", "");
                t.label = "LOG TO HUD + OBSIDIAN";
                t.act = new Runnable() { public void run() { Metro.toast(c, GhostSkills.recordLedger(c, rec)); } };
                return true;
            }
            case "playbook": {
                t.sys = "EXECUTABLE PLAYBOOK \u00b7 PHONE/GEMMA";
                state = "LOADING PLAYBOOK\u2026"; redraw();
                String pb = GhostSkills.loadPlaybook(c, r.optString("q", ""));
                state = null;
                if (pb.startsWith("No playbook")) { t.a = pb; return true; }
                stream(t, "Walk the runner through this personal playbook cleanly as a numbered checklist, noting any TN-HUD Ask commands (modes, timers, Privacy Shield, Ad Shield, DB rail, X-T50) they can fire at each step.\n\n" + pb, "Run this playbook", true);
                return true;
            }
            case "notif_digest": {
                t.sys = "NOTIFICATION DIGEST \u00b7 ACTION / FYI / NOISE";
                String digest = AskBridges.allNotifDigest(c);
                if (digest.startsWith("No active")) { t.a = digest; return true; }
                stream(t, "Group these active phone notifications into three crisp sections: ACTION REQUIRED (VIP/urgent), FYI (worth reading), and NOISE (safe to dismiss). One short line per item.\n\n" + digest, "Digest my notifications", true);
                t.label = "DISMISS NOISE";
                t.act = new Runnable() { public void run() {
                    int n = AskBridges.dismissNoise(c);
                    Metro.toast(c, n == 0 ? "No noise notifications to clear" : "Dismissed " + n + " noise notifications");
                } };
                return true;
            }
            case "call_note": {
                t.sys = "CALL LOG \u00b7 OBSIDIAN PHONE/GEMMA/CALLS.MD";
                String body = r.optString("text", "").trim();
                if (body.isEmpty()) return false;
                t.a = GhostSkills.appendGemmaFile(c, "Calls.md", "GHOST Call Notes", body);
                return true;
            }
            case "kitchen_chef": {
                t.sys = "GHOST CHEF \u00b7 RECIPES + PANTRY";
                state = "CHECKING RECIPES & PANTRY\u2026"; redraw();
                String q0 = r.optString("q", "pantry");
                String ctx = GhostSkills.kitchenCopilotContext(c, q0);
                state = null;
                stream(t, "Act as a concise kitchen co-pilot. Prefer matching saved/Obsidian recipes first; suggest a dish, scaled metric amounts, and a quick step plan with explicit cook time in minutes (e.g. '15 min').\n\n" + ctx, "Cook with: " + q0, true);
                java.util.regex.Matcher tm = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(?:min|mins|minutes?)").matcher(t.a.toLowerCase(Locale.ROOT));
                if (tm.find()) {
                    final int cookMin = Math.max(1, Math.min(240, Integer.parseInt(tm.group(1))));
                    final String lbl = q0.length() > 24 ? q0.substring(0, 23) : q0;
                    t.label = "START " + cookMin + "M COOK TIMER";
                    t.act = new Runnable() { public void run() {
                        Kitchen.add(c, System.currentTimeMillis() + cookMin * 60_000L, "timer", "GHOST: " + lbl, "");
                        Metro.toast(c, "Kitchen timer started: " + cookMin + " min");
                    } };
                }
                return true;
            }
            case "shoot_brief": {
                t.sys = "FUJI X-T50 SHOOT BRIEF";
                state = "READING LIGHT & EXIF\u2026"; redraw();
                String ctx = GhostSkills.fujiShootBriefContext(c);
                state = null;
                stream(t, "Give a crisp 4-bullet Fujifilm X-T50 shoot brief for right now: (1) recommended film simulation/recipe, (2) starting exposure baseline (aperture, shutter, ISO), (3) light/golden-hour timing window, (4) one compositional prompt. Ground in this live context.\n\n" + ctx, "Give me a shoot brief", true);
                t.label = "OPEN FUJI HUB";
                t.act = new Runnable() { public void run() { startActivity(new Intent(c, FujiAct.class)); } };
                return true;
            }
            case "smart_alarm": {
                t.sys = "SMART ALARM \u00b7 CALENDAR + OVERNIGHT CHARGE";
                int before = Math.max(5, Math.min(180, r.optInt("before_min", 30)));
                long nextStart = -1; String evTitle = "first meeting";
                if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0) {
                    android.database.Cursor q0 = null;
                    try {
                        long now0 = System.currentTimeMillis();
                        android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                        android.content.ContentUris.appendId(u, now0 + 60_000L);
                        android.content.ContentUris.appendId(u, now0 + 36 * 3600_000L);
                        q0 = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.ALL_DAY},
                                null, null, android.provider.CalendarContract.Instances.BEGIN);
                        while (q0 != null && q0.moveToNext()) {
                            if (q0.getInt(2) != 0) continue;
                            nextStart = q0.getLong(0);
                            evTitle = q0.getString(1) == null ? "meeting" : q0.getString(1);
                            break;
                        }
                    } catch (Throwable ignored) { } finally { if (q0 != null) q0.close(); }
                }
                if (nextStart <= 0) { t.a = "No upcoming timed calendar event found in the next 36 hours."; return true; }
                long wakeAt = nextStart - before * 60_000L;
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.setTimeInMillis(wakeAt);
                final int wh = cal.get(java.util.Calendar.HOUR_OF_DAY), wm = cal.get(java.util.Calendar.MINUTE);
                t.a = String.format(Locale.ROOT, "Alarm %02d:%02d (%d min before %s) + Smart Overnight Charge ON.", wh, wm, before, evTitle);
                t.label = "SET SMART ALARM";
                t.act = new Runnable() { public void run() {
                    Prefs.of(c).edit().putBoolean("batOvernight", true).apply();
                    try {
                        startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, wh)
                                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, wm)
                                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true));
                        Metro.toast(c, String.format(Locale.ROOT, "Alarm %02d:%02d set · Overnight charge synced", wh, wm));
                    } catch (Throwable e) { Metro.toast(c, "No clock app"); }
                } };
                return true;
            }
            case "focus_block": {
                t.sys = "FOCUS BLOCK \u00b7 CALENDAR + SCHEDULE";
                final int mins = Math.max(10, Math.min(360, r.optInt("minutes", 60)));
                final int fh = r.optInt("hour", 14), fm = r.optInt("minute", 0);
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.set(java.util.Calendar.HOUR_OF_DAY, fh); cal.set(java.util.Calendar.MINUTE, fm); cal.set(java.util.Calendar.SECOND, 0);
                if (cal.getTimeInMillis() < System.currentTimeMillis() - 5 * 60_000L) cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
                final long startAt = cal.getTimeInMillis();
                t.a = String.format(Locale.ROOT, "Block %d min Deep Focus at %02d:%02d in Calendar.", mins, fh, fm);
                t.label = "BOOK FOCUS BLOCK";
                t.act = new Runnable() { public void run() {
                    addEvent("Deep Focus", startAt, mins, "");
                    if (Math.abs(startAt - System.currentTimeMillis()) <= 5 * 60_000L) FocusTimer.start(c, mins);
                } };
                return true;
            }
            case "web": {
                String q0 = r.optString("q", t.q).trim();
                t.sys = "WEB SEARCH \u00b7 LIVE";
                state = "SEARCHING WEB\u2026"; redraw();
                final String[] res = AskWeb.webSearch(q0);
                state = null;
                if (res[0].startsWith("Web search returned no") || res[0].startsWith("Empty")) { t.a = res[0]; return true; }
                stream(t, "Answer the runner's question concisely using only these live web search snippets. Cite the domain(s) in brackets. Never invent facts not in the snippets.\n\n" + res[0], q0, true);
                if (res[1] != null && res[1].startsWith("http")) {
                    t.label = "OPEN TOP LINK";
                    t.act = new Runnable() { public void run() {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(res[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                        catch (Throwable e) { Metro.toast(c, "No browser"); }
                    } };
                }
                return true;
            }
            case "nearby": {
                String kind = r.optString("kind", "shop");
                t.sys = "NEARBY LIVE \u00b7 OPENSTREETMAP";
                state = "SCANNING NEARBY " + kind.toUpperCase(Locale.ROOT) + "\u2026"; redraw();
                final String[] res = AskWeb.nearbyPlaces(c, kind);
                state = null;
                t.a = res[0];
                if (res[1] != null && res[2] != null && res[3] != null) {
                    t.label = "MAPS \u203a " + (res[3].length() > 16 ? res[3].substring(0, 15) + "\u2026" : res[3]).toUpperCase(Locale.ROOT);
                    t.act = new Runnable() { public void run() {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:" + res[1] + "," + res[2] + "?q=" + res[1] + "," + res[2] + "(" + android.net.Uri.encode(res[3]) + ")")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Throwable e) { Metro.toast(c, "No maps app"); }
                    } };
                }
                return true;
            }
            case "calc": {
                t.sys = "INSTANT CALC \u00b7 ZERO-LLM";
                String ans = AskWeb.calc(r.optString("q", t.q));
                if (ans == null) return false;
                t.a = ans;
                return true;
            }
            case "app_op": {
                t.sys = "SHIZUKU APP CONTROL";
                if (!Priv.ready()) { t.a = "App control needs Shizuku running."; return true; }
                final String op = r.optString("op", "stop");
                String appQ = r.optString("app", "").trim();
                final String[] app = NetCut.app(c, appQ);
                if (app == null || !PrivacyShield.SAFE_PKG.matcher(app[0]).matches()) { t.a = "No installed app found matching \"" + appQ + "\"."; return true; }
                if (!NetCut.safe(app[0])) { t.a = "TN-HUD won't touch critical system package " + app[1] + "."; return true; }
                final String cmd = "stop".equals(op) ? "am force-stop " + app[0]
                        : "cache".equals(op) ? "pm clear --cache-only " + app[0] + " 2>/dev/null || rm -rf /data/user/0/" + app[0] + "/cache/*"
                        : "freeze".equals(op) ? "pm disable-user --user 0 " + app[0]
                        : "pm enable " + app[0];
                final String verb = "stop".equals(op) ? "Force-stop" : "cache".equals(op) ? "Clear cache for" : "freeze".equals(op) ? "Freeze (disable)" : "Unfreeze (enable)";
                t.a = verb + " " + app[1] + " (" + app[0] + ") via Shizuku?";
                t.label = verb.toUpperCase(Locale.ROOT);
                t.act = new Runnable() { public void run() {
                    Priv.runAsync(cmd, null);
                    Metro.toast(c, verb + ": " + app[1]);
                } };
                return true;
            }
            case "timers": {
                t.sys = "KITCHEN TIMERS";
                String how = r.optString("how", "list");
                ArrayList<String[]> ts = Kitchen.timers(c);
                if ("cancel".equals(how)) {
                    if (ts.isEmpty()) { t.a = "No active Kitchen timers."; return true; }
                    for (String[] x : ts) Kitchen.cancel(c, Integer.parseInt(x[0]));
                    t.a = "Cancelled " + ts.size() + " Kitchen " + (ts.size() == 1 ? "timer." : "timers.");
                } else {
                    if (ts.isEmpty()) { t.a = "No active Kitchen timers."; return true; }
                    long now0 = System.currentTimeMillis();
                    StringBuilder sb = new StringBuilder("Active Kitchen timers (" + ts.size() + "):\n");
                    for (String[] x : ts) sb.append("\u2022 ").append(x[3]).append(" — ").append(Kitchen.left(Long.parseLong(x[1]) - now0)).append(" left\n");
                    t.a = sb.toString().trim();
                    t.label = "CANCEL ALL";
                    t.act = new Runnable() { public void run() {
                        for (String[] x : Kitchen.timers(c)) Kitchen.cancel(c, Integer.parseInt(x[0]));
                        Metro.toast(c, "Cancelled all Kitchen timers");
                    } };
                }
                return true;
            }
            case "dossier": {
                t.sys = "CONTACT DOSSIER";
                String q0 = r.optString("q", "").trim();
                final String[] p = People.person(c, q0);
                if (p == null) { t.a = "No contact found matching \"" + q0 + "\"."; return true; }
                final android.net.Uri u = android.provider.ContactsContract.Contacts.getLookupUri(0, p[0]);
                StringBuilder sb = new StringBuilder(p[1]);
                String num = Plan.number(c, p[0]);
                if (num != null && !num.isEmpty()) sb.append(" \u00b7 ").append(num);
                String note = Bonds.note(c, p[0]);
                if (note != null && !note.isEmpty()) sb.append("\nNote: ").append(note);
                t.a = sb.toString();
                t.label = "OPEN DOSSIER";
                t.act = new Runnable() { public void run() {
                    startActivity(new Intent(c, DossierAct.class).putExtra("uri", u.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } };
                return true;
            }
            case "bt": {
                t.sys = "BLUETOOTH AUDIO";
                t.a = "Opening Bluetooth quick-switch sheet";
                runOnUiThread(new Runnable() { public void run() { BtSheet.show(AskAct.this); } });
                return true;
            }
            case "ringer": {
                t.sys = "RINGER MODE";
                String mode = r.optString("mode", "vibrate");
                android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                int target = "silent".equals(mode) ? android.media.AudioManager.RINGER_MODE_SILENT
                        : "vibrate".equals(mode) ? android.media.AudioManager.RINGER_MODE_VIBRATE
                        : android.media.AudioManager.RINGER_MODE_NORMAL;
                boolean ok = false;
                try {
                    if (am != null) { am.setRingerMode(target); ok = true; }
                } catch (Throwable e) {
                    if (Priv.ready()) {
                        Priv.run("cmd audio set-ringer-mode " + ("silent".equals(mode) ? "SILENT" : "vibrate".equals(mode) ? "VIBRATE" : "NORMAL"));
                        ok = true;
                    }
                }
                t.a = ok ? ("Ringer set to " + mode.toUpperCase(Locale.ROOT) + ".") : "Silent mode needs Do Not Disturb access or Shizuku.";
                return true;
            }
            case "ocr": {
                t.sys = "OFFLINE OCR";
                t.a = "Opening image picker for on-device OCR\u2026";
                runOnUiThread(new Runnable() { public void run() { pickOcrImage(); } });
                return true;
            }
            default: return false;
        }
    }

    void ghostReply(final String sender, final String incoming, final String key, final boolean canReply) {
        Turn t0 = new Turn(); t0.q = "Draft reply to " + (sender == null ? "message" : sender);
        job(t0, new Job() { public void run(Turn t) throws Exception { runGhostReply(t, sender, incoming, key, canReply); } });
    }

    void runGhostReply(final Turn t, final String sender, String incoming, final String key, boolean canReply) throws Exception {
        t.sys = "GHOST DRAFT \u00b7 VAULT + SCHEDULE GROUNDED";
        state = "CHECKING VAULT & SCHEDULE\u2026"; redraw();
        String ctx = GhostSkills.ghostDraftContext(this, sender == null ? "" : sender, incoming == null ? "" : incoming);
        state = null;
        stream(t, "Write one natural, concise reply to the incoming message below, matching its language (English or German) and using the runner's schedule and Obsidian notes where relevant. Output ONLY the reply text, no quotes or preamble.\n\n" + ctx, "Draft the reply", false);
        final String draft = t.a.trim();
        if (canReply && key != null && !draft.isEmpty()) {
            t.label = "SEND REPLY";
            t.act = new Runnable() { public void run() { Link.reply(AskAct.this, key, draft); Metro.toast(AskAct.this, "Sent to " + sender); } };
        }
    }

    boolean locked() {
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return km != null && km.isKeyguardLocked();
    }

    /** a read-only check on the university server, then the model's two-sentence reading of it */
    void server(final Turn t, String check, String q) throws Exception {
        final Context c = this;
        t.sys = "UNI SERVER \u00b7 " + check.toUpperCase(Locale.ROOT);
        if (!Uni.ready(c)) { t.a = "The server link isn't set up: Settings \u203a Learning & model \u203a On-device model \u203a University server."; return; }
        if (!Uni.vpnUp(c)) {
            t.a = "eduVPN isn't connected, and the server is only reachable through it.";
            final Intent vi = Uni.vpnApp(c);
            if (vi != null) { t.label = "OPEN EDUVPN"; t.act = new Runnable() { public void run() { startActivity(vi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } }; }
            else t.a += " eduVPN isn't installed (Play Store or F-Droid: eduVPN).";
            return;
        }
        state = "ASKING THE SERVER\u2026"; redraw();
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final String[] got = new String[1];
        Uni.check(c, check, new Termux.Result() { public void on(String out, String err, int exit, String e2) {
            got[0] = e2 != null ? "error: " + e2 : exit != 0 ? "ssh failed (exit " + exit + "): " + err.trim() : out.trim();
            done.countDown();
        } });
        if (!done.await(40, java.util.concurrent.TimeUnit.SECONDS)) got[0] = "no answer from the server within 40 s";
        state = null;
        String raw = got[0].length() > 3500 ? got[0].substring(0, 3500) + "\n\u2026" : got[0];
        t.a = raw + "\n\n";
        final String head = t.a;
        final StringBuilder a = new StringBuilder();
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", "Answer the user's question about their GPU server in at most two sentences, using only this output from it:\n" + raw))
                .put(new org.json.JSONObject().put("role", "user").put("content", q));
        Ask.chat(c, m, new Ask.Stream() { public void on(String piece) { a.append(piece); t.a = head + a; redraw(); } });
    }

    /** a phone setting switched; a line for the transcript */
    static String toggle(Context c, String what, boolean on) {
        String sh = null;
        switch (what) {
            case "wifi": sh = "svc wifi " + (on ? "enable" : "disable"); break;
            case "bluetooth": sh = "svc bluetooth " + (on ? "enable" : "disable"); break;
            case "mobile_data": sh = "svc data " + (on ? "enable" : "disable"); break;
            case "airplane": sh = "cmd connectivity airplane-mode " + (on ? "enable" : "disable"); break;
            case "battery_saver": return Toggles.setSaver(c, on) ? "Battery saver " + (on ? "on" : "off") : "Battery saver needs the secure-settings grant";
            case "location": return Toggles.setLocation(c, on) ? "Location " + (on ? "on" : "off") : "Location needs the secure-settings grant";
            case "auto_rotate": return Toggles.setAutoRotate(c, on) ? "Auto-rotate " + (on ? "on" : "off") : "Auto-rotate needs the modify-settings permission";
            case "torch": Toggles.torch(c); return "Torch switched";
            case "do_not_disturb": {
                return (on ? Modes.all(c, true) : Modes.off(c)) ? "Do not disturb " + (on ? "on" : "off") : "Do not disturb needs TN-HUD's do-not-disturb access";
            }
            default: return "Not a setting TN-HUD can switch";
        }
        if (!Priv.ready()) return "That needs Shizuku running";
        Priv.runAsync(sh, null);
        return what.replace('_', ' ') + " " + (on ? "on" : "off");
    }

    static long iso(String s) {
        for (String f : new String[]{"yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm"}) {
            try { return new java.text.SimpleDateFormat(f, Locale.ROOT).parse(s.replaceAll("(Z|[+-]\\d\\d:?\\d\\d)$", "")).getTime(); } catch (Throwable ignored) { }
        }
        return -1;
    }

    // ---------------------------------------------------------------- the readout

    final class V extends HudView {
        V(Context c) { super(c); }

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

            if (turns.isEmpty() && state == null) {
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
                hits.add(new Object[]{helpR, new Runnable() { public void run() { ask("what can you do", false); } }});
                RectF webR = new RectF(helpR.right + 8 * dp, hy, W - m - 12 * dp, hy + 30 * dp);
                plateLine(c, webR, "WEB SEARCH \u203a", false);
                hits.add(new Object[]{webR, new Runnable() { public void run() {
                    field.setText("web "); field.setSelection(4); field.requestFocus();
                    try { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(field, 0); } catch (Throwable ignored) { }
                } }});
                hy += 42 * dp;
                y = hy + 18 * dp;

                // what you usually ask about now: one tap asks it, the cross hides it for good
                if (!sugs.isEmpty()) {
                    text(c, "// FOR NOW", m, y, 10f, orange, Paint.Align.LEFT, 0);
                    y += 12 * dp;
                    float sg = 8 * dp, sw2 = (iw - sg) / 2f, sh = 44 * dp;
                    for (int i = 0; i < sugs.size(); i++) {
                        final AskSuggest.Sug sq = sugs.get(i);
                        float tx = m + (i % 2) * (sw2 + sg), ty = y + (i / 2) * (sh + sg);
                        RectF r = new RectF(tx, ty, tx + sw2, ty + sh);
                        drawDeckTile(c, r, sq.q.toUpperCase(Locale.getDefault()), sq.why, i % 2 == 0 ? cyan : green, 18 * dp);
                        text(c, "\u00d7", r.right - 16 * dp, r.top + 18 * dp, 12f, Metro.DIM, Paint.Align.CENTER, 0);
                        hits.add(new Object[]{new RectF(r.right - 30 * dp, r.top, r.right, r.top + 30 * dp), new Runnable() { public void run() {
                            android.content.SharedPreferences sp1 = Prefs.of(AskAct.this);
                            sp1.edit().putString("askQhide", AskSuggest.hide(sp1.getString("askQhide", ""), sq.q)).apply();
                            loadSugs(); v.invalidate();
                        } }});
                        hits.add(new Object[]{r, new Runnable() { public void run() { ask(sq.q, false); } }});
                    }
                    y += ((sugs.size() + 1) / 2) * (sh + sg) + 12 * dp;
                }

                // a pattern seen on three days (an event, then the same action by hand): offered as a rule, one tap to add
                if (!ruleProps.isEmpty()) {
                    text(c, "// MAKE IT A RULE", m, y, 10f, orange, Paint.Align.LEFT, 0);
                    y += 12 * dp;
                    for (int i = 0; i < ruleProps.size(); i++) {
                        final String[] rp = ruleProps.get(i);
                        RectF r = new RectF(m, y, m + iw, y + 44 * dp);
                        drawDeckTile(c, r, ("WHEN " + rp[3]).toUpperCase(Locale.getDefault()), ("THEN " + rp[4] + " \u00b7 " + rp[2] + " DAYS").toUpperCase(Locale.getDefault()), orange, 18 * dp);
                        text(c, "\u00d7", r.right - 16 * dp, r.top + 18 * dp, 12f, Metro.DIM, Paint.Align.CENTER, 0);
                        hits.add(new Object[]{
                            new RectF(r.right - 30 * dp, r.top, r.right, r.top + 30 * dp), new Runnable() {
                                public void run() { Trigger.hide(AskAct.this, rp[0], rp[1]); loadSugs(); v.invalidate(); }
                            }
                        });
                        hits.add(new Object[]{r, new Runnable() { public void run() { Metro.toast(AskAct.this, Trigger.accept(AskAct.this, rp[0], rp[1])); loadSugs(); v.invalidate(); } }});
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
                        new Runnable() { public void run() { startDump(); } },
                        new Runnable() { public void run() { ask("shops open near me", false); } },
                        new Runnable() { public void run() { startSpar(""); } },
                        new Runnable() { public void run() { ask("playbooks", false); } }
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
                    hits.add(new Object[]{r, new Runnable() { public void run() { ask(cmd, false); } }});
                }
                y += 3 * (tileH + gap) + 12 * dp;

                // 2-column Saved GHOST Macros grid
                text(c, "// SAVED MACROS (1-TAP CHAINS)", m, y, 10f, orange, Paint.Align.LEFT, 0);
                y += 12 * dp;
                ArrayList<String[]> mList = macros(getContext());
                int mCount = mList.size() + 1;
                int violet = SubAppChrome.nightTint(getContext(), HomeData.VIOLET);
                for (int i = 0; i < mCount; i++) {
                    float tx = m + (i % 2) * (colW + gap), ty = y + (i / 2) * (tileH + gap);
                    RectF r = new RectF(tx, ty, tx + colW, ty + tileH);
                    if (i < mList.size()) {
                        final String[] mc = mList.get(i);
                        String sub = mc[1].length() > 24 ? mc[1].substring(0, 23) + "\u2026" : mc[1];
                        drawDeckTile(c, r, mc[0], sub.toUpperCase(Locale.ROOT), violet);
                        hits.add(new Object[]{r, new Runnable() { public void run() { ask(mc[1], false); } }});
                    } else {
                        drawDeckTile(c, r, "+ NEW MACRO", "CHAIN COMMANDS", Metro.DIM);
                        hits.add(new Object[]{r, new Runnable() { public void run() { addMacroDialog(); } }});
                    }
                }
                y += ((mCount + 1) / 2) * (tileH + gap) + 12 * dp;
            }

            for (final Turn t : turns) {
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
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("ask", ansTxt));
                            ClipVault.add(AskAct.this, ansTxt, false);
                            if (t.rag != null) Rag.feedback(AskAct.this, t.rag, true);
                            Metro.toast(AskAct.this, "Copied answer");
                        } catch (Throwable ignored) { }
                    } }});
                    ax = cpR.right + 8 * dp;
                    RectF svR = new RectF(ax, cy, ax + 88 * dp, cy + 24 * dp);
                    drawMiniChip(c, svR, "VAULT \u203a", green);
                    hits.add(new Object[]{svR, new Runnable() { public void run() {
                        if (t.rag != null) Rag.feedback(AskAct.this, t.rag, true);
                        Metro.toast(AskAct.this, GhostSkills.appendGemmaFile(AskAct.this, "Notes.md", "GHOST Saved Notes", ansTxt));
                    } }});
                    ax = svR.right + 8 * dp;
                    RectF pinR = new RectF(ax, cy, ax + 46 * dp, cy + 24 * dp);
                    drawMiniChip(c, pinR, "PIN", orange);
                    hits.add(new Object[]{pinR, new Runnable() { public void run() {
                        Prefs.of(AskAct.this).edit().putString("scratchDraft", ansTxt).apply();
                        if (t.rag != null) Rag.feedback(AskAct.this, t.rag, true);
                        ClipVault.add(AskAct.this, ansTxt, false);
                        Metro.toast(AskAct.this, "Pinned to Scratchpad");
                    } }});
                    ax = pinR.right + 6 * dp;
                    final String qq = t.q;
                    if (ax + 58 * dp > W - m - 10 * dp) { ax = m + 12 * dp; cy += 28 * dp; }
                    RectF webR = new RectF(ax, cy, ax + 56 * dp, cy + 24 * dp);
                    drawMiniChip(c, webR, "WEB \u25b8", cyan);
                    hits.add(new Object[]{webR, new Runnable() { public void run() { if (t.rag != null) Rag.feedback(AskAct.this, t.rag, false); ask("web " + qq, false); } }});
                    if (Assist.installed(getContext(), Assist.CLAUDE)) {
                        ax = webR.right + 6 * dp;
                        if (ax + 74 * dp > W - m - 10 * dp) { ax = m + 12 * dp; cy += 28 * dp; }
                        RectF clR = new RectF(ax, cy, ax + 72 * dp, cy + 24 * dp);
                        drawMiniChip(c, clR, "CLAUDE \u25b8", SubAppChrome.nightTint(getContext(), HomeData.VIOLET));
                        hits.add(new Object[]{clR, new Runnable() { public void run() {
                            Intent ci = Assist.claude(AskAct.this, qq); if (ci != null) try { startActivity(ci); } catch (Throwable ignored) { } } }});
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
                                        Rag.feedback(AskAct.this, t.rag, true);
                                        Metro.toast(AskAct.this, "Noted: those sources help");
                                        invalidate();
                                    }
                                }
                            });
                            RectF noR = new RectF(okR.right + 8 * dp, cy, okR.right + 8 * dp + 88 * dp, cy + 24 * dp);
                            drawMiniChip(c, noR, "NOT THIS", orange);
                            hits.add(new Object[]{
                                noR, new Runnable() {
                                    public void run() {
                                        Rag.feedback(AskAct.this, t.rag, false);
                                        Metro.toast(AskAct.this, "Noted: less of those");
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
                            hits.add(new Object[]{fr, new Runnable() { public void run() { ask(fu[1], false); } }});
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
                        hits.add(new Object[]{a, new Runnable() { public void run() { t.ran = true; UnlockAct.run(AskAct.this, t.act); invalidate(); save(); } }});
                        hits.add(new Object[]{b, new Runnable() { public void run() { t.act = null; t.a = t.a + "\n(cancelled)"; invalidate(); requestLayout(); save(); } }});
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

            String st = state;
            if (st != null) {
                RectF sr = new RectF(m, y, W - m, y + 32 * dp);
                Metro.under(path, sr.left, sr.right, sr.bottom);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(acc); c.drawPath(path, q);
                text(c, "\u258c " + st, m + 12 * dp, y + 20 * dp, 10, acc, Paint.Align.LEFT, 0);
                y += 42 * dp;
            } else if (busy) {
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
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("code", code));
                            ClipVault.add(AskAct.this, code, false);
                            Metro.toast(AskAct.this, "Copied code");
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

        String[][] followUpsFor(Turn t) {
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
}
