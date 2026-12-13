package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

/**
 * S-Pen Detach Quick Sheet (Galaxy S24 Ultra): listens for com.samsung.pen.INSERT (penInsert == false)
 * and shows a compact pure-black Tokyo Night action sheet as a subtle alternative to Samsung Air Command.
 * Controlled by pref "spenSheet" (default true).
 */
final class SPenSheet {
    private SPenSheet() { }

    static final String ACTION_PEN = "com.samsung.pen.INSERT";
    static final String PREF = "spenSheet";

    static void show(final Context c) {
        if (!Prefs.bool(c, PREF, true)) return;
        String[] items = {
            "Samsung Notes",
            "Voice › Obsidian daily note",
            "Type Obsidian daily note",
            "New task",
            "Voice Ask",
            "Toggle Focus (25 min)"
        };
        new Glass(c, true, null).list("S-Pen", "QUICK ACTIONS", items, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) {
                try {
                    Intent i = c.getPackageManager().getLaunchIntentForPackage("com.samsung.android.app.notes");
                    if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); }
                    else Metro.toast(c, "Samsung Notes not found");
                } catch (Throwable ignored) { }
            } else if (w == 1) {
                try { c.startActivity(new Intent(c, VoiceDailyAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable ignored) { }
            } else if (w == 2) {
                promptLine(c, "Obsidian daily note", new LineCb() { public void on(String t) {
                    if (!Vault.on(c)) { Metro.toast(c, "Needs Termux + Obsidian vault"); return; }
                    Vault.append(c, "Daily/" + Vault.today() + ".md", "- " + Vault.now() + " " + Vault.one(t), null);
                    Metro.toast(c, "Added to today's note");
                } });
            } else if (w == 3) {
                promptLine(c, "New task", new LineCb() { public void on(String t) {
                    Tasks.add(c, t);
                    Metro.toast(c, "Task added");
                } });
            } else if (w == 4) {
                try { c.startActivity(AskAct.open(c, "listen", null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Throwable ignored) { }
            } else if (w == 5) {
                if (FocusTimer.running(c)) { FocusTimer.finish(c, false); Metro.toast(c, "Focus off"); }
                else { boolean ok = FocusTimer.start(c, 25); Metro.toast(c, ok ? "Focus 25 min started" : "Needs DND access"); }
            }
        } }).show();
    }

    interface LineCb { void on(String text); }

    private static void promptLine(final Context c, String title, final LineCb cb) {
        final android.widget.EditText et = new android.widget.EditText(c);
        et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM); et.setHint("type or write…");
        et.setTypeface(MetroShade.mono(c)); et.setTextSize(15);
        int p = Math.round(16 * c.getResources().getDisplayMetrics().density);
        et.setPadding(p, p / 2, p, p / 2);
        et.setBackground(null);
        android.app.Dialog d = new Glass(c, true, null).sheet(title, et, new String[]{"Cancel", "Save"}, new Glass.Pick() { public void on(int w) {
            String t = et.getText().toString().trim();
            if (w == 1 && !t.isEmpty()) cb.on(t);
        } });
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        et.requestFocus();
    }
}
