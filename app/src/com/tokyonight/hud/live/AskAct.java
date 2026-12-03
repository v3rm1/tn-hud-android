package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The on-device model's answers (Ask), as a scanner readout: the question, then the answer typing itself out as it
 * streams; a field at the bottom asks a follow-up in the same conversation (kept only while this screen is open).
 * Started from search ("ask why is the sky blue").
 */
public class AskAct extends Activity {
    V v;
    ScrollView sv;
    android.widget.EditText field;
    final org.json.JSONArray msgs = new org.json.JSONArray();
    final ArrayList<String[]> turns = new ArrayList<String[]>();       // {question, answer so far}
    volatile String state;
    volatile boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        Metro.calm(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        v = new V(this);
        sv = new ScrollView(this);
        sv.addView(v);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Glass g = new Glass(this, true, null);
        field = g.field("");
        field.setHint("follow-up…");
        field.setSingleLine(true);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        field.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            public boolean onEditorAction(android.widget.TextView t, int id, android.view.KeyEvent e) {
                String q = field.getText().toString().trim();
                if (q.isEmpty() || busy) return true;
                field.setText("");
                ask(q);
                return true;
            }
        });
        root.addView(g.padded(field), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        try { msgs.put(new org.json.JSONObject().put("role", "system").put("content",
                "You are a concise assistant running offline on the user's phone. Answer briefly and plainly; say when you are unsure.")); } catch (Throwable ignored) { }
        String q = getIntent().getStringExtra("q");
        if (q != null && !q.trim().isEmpty()) ask(q.trim());
    }

    void redraw() { v.post(new Runnable() { public void run() { v.requestLayout(); v.invalidate(); sv.post(new Runnable() { public void run() { sv.fullScroll(ScrollView.FOCUS_DOWN); } }); } }); }

    void ask(final String q) {
        final String why = Ask.blocker(this);
        final String[] turn = {q, ""};
        turns.add(turn);
        if (why != null) { state = why; redraw(); return; }
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                int hs = Ask.health();
                if (hs < 0) { state = "STARTING THE MODEL…"; redraw(); Ask.start(AskAct.this); }
                else Ask.keepAlive(AskAct.this);
                long t0 = System.currentTimeMillis();
                while ((hs = Ask.health()) != 200) {
                    long s = (System.currentTimeMillis() - t0) / 1000;
                    if (s > 120) throw new java.io.IOException("the model didn't start; is it set up? Settings › Learning & sensors › On-device model");
                    state = (hs < 0 ? "STARTING THE MODEL" : "LOADING THE MODEL") + " · " + s + " S";
                    redraw();
                    Thread.sleep(1000);
                }
                state = null;
                msgs.put(new org.json.JSONObject().put("role", "user").put("content", q));
                final StringBuilder a = new StringBuilder();
                Ask.chat(AskAct.this, msgs, new Ask.Stream() { public void on(String piece) { a.append(piece); turn[1] = a.toString(); redraw(); } });
                msgs.put(new org.json.JSONObject().put("role", "assistant").put("content", a.toString()));
            } catch (Throwable t) {
                state = "NO ANSWER · " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            } finally { busy = false; redraw(); }
        } }).start();
    }

    final class V extends HudView {
        V(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp, iw = W - 2 * m;
            hits.clear();
            text(c, "TN-HUD // ASK · " + Ask.model(getContext())[0].toUpperCase(Locale.ROOT) + " · ON THIS PHONE", m, y, 11, Metro.ACCENT, Paint.Align.LEFT, 0);
            y += 34 * dp;
            for (String[] t : turns) {
                q.setTypeface(MetroShade.semi); q.setTextSize(18 * dp);
                for (String s : wrap(t[0], iw, 6)) { text(c, s, m, y, 18, Metro.TEXT, Paint.Align.LEFT, 2); y += 24 * dp; }
                y += 6 * dp;
                q.setTypeface(MetroShade.regular); q.setTextSize(15 * dp);
                q.setStyle(Paint.Style.FILL); q.setColor(Metro.SUB); q.setTextAlign(Paint.Align.LEFT);
                for (String para : t[1].split("\n")) {
                    if (para.trim().isEmpty()) { y += 8 * dp; continue; }
                    for (String s : wrap(para.replace("**", ""), iw, 200)) { c.drawText(s, m, y, q); y += 20 * dp; }
                }
                y += 22 * dp;
            }
            String st = state;
            if (st != null) {
                q.setTypeface(MetroShade.regular); q.setTextSize(12 * dp);
                for (String s : wrap(st, iw, 4)) { text(c, s, m, y, 11, Metro.ACCENT, Paint.Align.LEFT, 0); y += 18 * dp; }
            } else if (busy) text(c, "▌", m, y, 14, Metro.ACCENT, Paint.Align.LEFT, 0);
            fitHeight(y + 40 * dp);
        }
    }
}
