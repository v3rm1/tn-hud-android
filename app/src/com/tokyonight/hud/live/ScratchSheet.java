package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * System-wide pure-#000000 floating scratchpad sheet (works from Activity or AccessibilityService).
 * Auto-persists draft text across sessions with 1-tap APPEND › DAILY, SAVE NOTE, CLAUDE, COPY, CLEAR.
 */
final class ScratchSheet {
    private ScratchSheet() { }

    static void show(final Context c) {
        if (c == null) return;
        final Glass g = new Glass(c, true, null);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(g.px(14), g.px(4), g.px(14), g.px(8));

        String draft = Prefs.of(c).getString("scratchDraft", "");
        final EditText et = g.field(draft);
        et.setHint("Quick thought, quote, citation, TODO\u2026");
        et.setSingleLine(false);
        et.setMinLines(4);
        et.setMaxLines(9);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setSelection(et.getText().length());
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int cc) { }
            public void onTextChanged(CharSequence s, int a, int b, int cc) { }
            public void afterTextChanged(Editable s) {
                Prefs.of(c).edit().putString("scratchDraft", s == null ? "" : s.toString()).apply();
            }
        });
        body.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final android.app.Dialog[] ref = new android.app.Dialog[1];
        LinearLayout acts = new LinearLayout(c);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(0, g.px(10), 0, g.px(2));

        acts.addView(chip(c, g, "DAILY", HomeData.GREEN, new Runnable() { public void run() {
            String t = et.getText().toString().trim();
            if (t.isEmpty()) return;
            Metro.toast(c, Integrations.appendDaily(c, "- " + t.replace('\n', ' ')));
            et.setText("");
            dismiss(ref[0]);
        } }));
        acts.addView(chip(c, g, "NOTE", HomeData.CYAN, new Runnable() { public void run() {
            String t = et.getText().toString().trim();
            if (t.isEmpty()) return;
            String first = t.contains("\n") ? t.substring(0, t.indexOf('\n')).trim() : t;
            String title = first.length() > 42 ? first.substring(0, 42) : first;
            Metro.toast(c, Integrations.saveFullNote(c, title, t));
            et.setText("");
            dismiss(ref[0]);
        } }));
        acts.addView(chip(c, g, "CLAUDE", HomeData.VIOLET, new Runnable() { public void run() {
            String t = et.getText().toString().trim();
            if (t.isEmpty()) return;
            Metro.toast(c, Integrations.sendToAi(c, Integrations.PKG_CLAUDE, "Claude", t));
            dismiss(ref[0]);
        } }));
        acts.addView(chip(c, g, "COPY", Metro.ACCENT, new Runnable() { public void run() {
            String t = et.getText().toString().trim();
            if (t.isEmpty()) return;
            try {
                ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("scratch", t));
                ClipVault.add(c, t, false);
                Metro.toast(c, "Copied to clipboard");
            } catch (Throwable ignored) { }
        } }));
        acts.addView(chip(c, g, "CLR", HomeData.RED, new Runnable() { public void run() { et.setText(""); } }));
        body.addView(acts);

        ref[0] = g.sheet("Scratchpad", "CAPTURE // PAD", body, new String[]{"Close"}, null);
        ref[0].show();
    }

    private static void dismiss(android.app.Dialog d) { if (d != null) try { d.dismiss(); } catch (Throwable ignored) { } }

    private static TextView chip(Context c, Glass g, String label, int col, final Runnable tap) {
        TextView t = g.text(label, 9.5f, col);
        t.setPadding(g.px(8), g.px(6), g.px(8), g.px(6));
        t.setBackground(new Glass.Cut(0xFF000000, HomeTimeline.withA(col, 0x99), g.px(4), Math.max(1, g.px(1f)), 0, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = g.px(6);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }
}
