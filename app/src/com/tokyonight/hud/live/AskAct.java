package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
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
 * What a request sets off is AskDo's, the conversation as drawn AskView's, the kept conversations AskSessions'.
 */
public class AskAct extends Activity {
    final AskSessions kept = new AskSessions(this);
    final AskDo does = new AskDo(this);
    static final class Turn {
        String q, a = "", label, sys, speed; boolean spoken, done, ran, chat; Runnable act;
        Rag.Result rag;                                           // the snippets from the phone that went into this answer, rated by what is done with it
        ArrayList<Object[]> items;                                // a brain dump's parts: {kind, line, Runnable, Boolean on}
        ArrayList<String[]> cards; boolean[] shown;
    }

    AskView v;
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
            kept.showSessions();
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

        v = new AskView(this);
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
        fresh.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View x) { if (!busy) kept.clearSession(); } });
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
        if (!kept.load()) resetMsgs();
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
            does.ghostReply(i.getStringExtra("who"), q, i.getStringExtra("key"), i.getBooleanExtra("canReply", false));
            return;
        }
        if (q == null || q.trim().isEmpty()) return;
        if ("explain".equals(mode)) explain(q.trim());
        else if ("shell".equals(mode)) ask("Give a Termux shell command to: " + q.trim(), false);
        else ask(q.trim(), false);
    }

    static final int REQ_OCR_IMG = 84;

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

    final Shake shake = new Shake();
    android.hardware.SensorManager shakeSm;
    final android.hardware.SensorEventListener shakeL = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            float m = (float) Math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
            if (!shake.feed(android.os.SystemClock.uptimeMillis(), m)) return;
            for (int i = turns.size() - 1; i >= 0; i--) {
                final Turn t = turns.get(i);
                if (t.label != null && t.act != null && !t.ran) {
                    MetroFx.pattern(AskAct.this, MetroFx.SENT);
                    t.ran = true; UnlockAct.run(AskAct.this, t.act); if (v != null) v.invalidate(); kept.save();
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
                redraw(); kept.save();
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
        kept.clearSession();
        spar = scene == null || scene.trim().isEmpty() ? SCENES[new java.util.Random().nextInt(SCENES.length)] : scene.trim();
        Prefs.of(this).edit().putString("askSpar", spar).apply();
        Turn t0 = new Turn(); t0.q = "spar: " + spar; t0.sys = "SPAR \u00b7 " + Brain.lang(this).toUpperCase(Locale.ROOT) + " \u00b7 SAY STOP TO END";
        job(t0, new Job() { public void run(Turn t) throws Exception { stream(t, sparSys(), "(Begin the scene with your first line.)", true); } });
    }

    void stopSpar() {
        spar = null; Prefs.of(this).edit().remove("askSpar").apply();
        Turn t = new Turn(); t.q = "stop"; t.a = "Sparring over."; t.done = true; turns.add(t); resetMsgs(); kept.save(); redraw();
    }

    /** a command or a sum: answered at once, without the model (Typed) */
    boolean typed(final String q) {
        if (Typed.onHome(q) && MetroStart.self != null) {
            startActivity(new Intent(this, HudLauncher.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); final MetroStart ms = MetroStart.self;
            ms.view.postDelayed(new Runnable() { public void run() { HomeOne.command(ms, q); } }, 400); return true;
        }
        final Turn t = new Turn(); t.q = q;
        if (!Typed.run(this, q, new Typed.Out() {
            public void say(final String s, final boolean done) {
                runOnUiThread(new Runnable() { public void run() { t.a = s; t.done = done; redraw(); if (done) kept.save(); } });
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
        if (pre != null) { t0.sys = "PREPARED \u00b7 " + pre[1]; t0.a = pre[0]; t0.done = true; turns.add(t0); redraw(); kept.save(); remember(q, pre[0]); return; }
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
                    try { does.act(t0, fast, fin); remember(q, t0.a); }
                    catch (Throwable e) { t0.a = "Couldn't run: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
                    finally {
                        busy = false; t0.done = true; redraw(); kept.save();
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
            if (does.bridge(t, r, in)) { remember(q, t.a); return; }
            if (does.act(t, r, in)) { remember(q, t.a); return; }       // what was done is part of the conversation too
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
            else ok = does.act(sub, r, in) && sub.act != null;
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
                    ok = does.act(now, (org.json.JSONObject) st[1], in) && !now.a.startsWith("No ") && !now.a.startsWith("It wouldn't");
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
        t.a = out.toString().trim(); redraw(); kept.save();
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
        al.add("SUMMARIZE"); al.add("TRANSLATE (DE / EN)"); al.add("CRITIQUE & KEY CLAIMS"); al.add("SAVE TO OBSIDIAN VAULT"); al.add("DRAFT A REPLY"); if (Gist.sentences(text).size() >= Gist.LONG) al.add("SHORT FIRST, IN ITS OWN WORDS");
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
                if (w == 5) startActivity(TellAct.gist(AskAct.this, subject, text));
                else if (w == 4) ask("Write a short, friendly reply to this message, in its language, that I can send: " + (text.length() > 1500 ? text.substring(0, 1500) : text), false);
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

    static long iso(String s) {
        for (String f : new String[]{"yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm"}) {
            try { return new java.text.SimpleDateFormat(f, Locale.ROOT).parse(s.replaceAll("(Z|[+-]\\d\\d:?\\d\\d)$", "")).getTime(); } catch (Throwable ignored) { }
        }
        return -1;
    }

}
