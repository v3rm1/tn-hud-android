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

    static boolean isRemoteApp(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(java.util.Locale.ROOT);
        return p.contains("camera") || p.contains("chrome") || p.contains("firefox") || p.contains("browser")
                || p.contains("pdf") || p.contains("docs") || p.contains("slides") || p.contains("office");
    }

    static void show(final Context c) {
        if (!Prefs.bool(c, PREF, true)) return;
        String fg = null;
        try {
            android.view.accessibility.AccessibilityNodeInfo root = ShadeService.instance != null ? ShadeService.instance.getRootInActiveWindow() : null;
            if (root != null && root.getPackageName() != null) fg = root.getPackageName().toString();
        } catch (Throwable ignored) { }
        if (isRemoteApp(fg) && ShadeService.instance != null) {
            showRemotePill(ShadeService.instance);
            return;
        }
        ShadeService.captureScreenText();                             // snapshot active app before S-Pen sheet covers it
        String[] items = {
            "GHOST: Summarise this screen",
            "GHOST: Extract receipt / bill",
            "GHOST: Scan / OCR image",
            "GHOST: Run saved macro",
            "Voice Ask (GHOST)",
            "Voice › Obsidian daily note",
            "Jot › Obsidian phone/Notes.md",
            "GHOST Vault reader (phone/gemma/)",
            "Samsung Notes",
            "New task",
            "Toggle Focus (25 min)",
            "Remote pill (Shutter / Slides)"
        };
        new Glass(c, true, null).list("S-Pen", "GHOST // QUICK DECK", items, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) {
                try { c.startActivity(AskAct.open(c, "text", "summarise this screen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            } else if (w == 1) {
                try { c.startActivity(AskAct.open(c, "text", "extract receipt").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            } else if (w == 2) {
                try { c.startActivity(AskAct.open(c, "ocr", null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            } else if (w == 3) {
                final java.util.ArrayList<String[]> ms = AskAct.macros(c);
                String[] mLabels = new String[ms.size()];
                for (int i = 0; i < ms.size(); i++) mLabels[i] = ms.get(i)[0] + "  \u00b7  " + ms.get(i)[1];
                new Glass(c, true, null).list("GHOST Macros", "RUN CHAIN", mLabels, -1, new Glass.Pick() { public void on(int mw) {
                    if (mw >= 0 && mw < ms.size()) {
                        try { c.startActivity(AskAct.open(c, "text", ms.get(mw)[1]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                    }
                } }).show();
            } else if (w == 4) {
                try { c.startActivity(AskAct.open(c, "listen", null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            } else if (w == 5) {
                try { c.startActivity(new Intent(c, VoiceDailyAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            } else if (w == 6) {
                promptLine(c, "Jot to Obsidian Notes", new LineCb() { public void on(String t) {
                    if (!Vault.on(c)) { Metro.toast(c, "Needs Termux + Obsidian vault"); return; }
                    Vault.note(c, t, null);
                    Metro.toast(c, "Saved to phone/Notes.md");
                } });
            } else if (w == 7) {
                VaultRag.showReader(c);
            } else if (w == 8) {
                try {
                    Intent i = c.getPackageManager().getLaunchIntentForPackage("com.samsung.android.app.notes");
                    if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); }
                    else Metro.toast(c, "Samsung Notes not found");
                } catch (Throwable ignored) { }
            } else if (w == 9) {
                promptLine(c, "New task", new LineCb() { public void on(String t) {
                    Tasks.add(c, t);
                    Metro.toast(c, "Task added");
                } });
            } else if (w == 10) {
                if (FocusTimer.running(c)) { FocusTimer.finish(c, false); Metro.toast(c, "Focus off"); }
                else { boolean ok = FocusTimer.start(c, 25); Metro.toast(c, ok ? "Focus 25 min started" : "Needs DND access"); }
            } else if (w == 11) {
                showRemotePill(ShadeService.instance != null ? ShadeService.instance : c);
            }
        } }).show();
    }

    private static android.view.View remotePill;

    /** compact floating #000000 remote pill for Camera shutter & slide navigation via Shizuku */
    static void showRemotePill(final Context c) {
        if (!Priv.ready()) { Metro.toast(c, "Needs Shizuku for S-Pen remote"); return; }
        final android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        if (remotePill != null) { try { wm.removeViewImmediate(remotePill); } catch (Throwable ignored) { } remotePill = null; }
        float dp = c.getResources().getDisplayMetrics().density;
        int pad = Math.round(10 * dp);
        android.widget.LinearLayout row = new android.widget.LinearLayout(c);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setPadding(pad, Math.round(6 * dp), pad, Math.round(6 * dp));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF000000); bg.setStroke(Math.max(1, Math.round(dp)), Metro.ACCENT); bg.setCornerRadius(12 * dp);
        row.setBackground(bg);
        String[] lbls = {"PREV", "SHUTTER", "NEXT", "\u00d7"};
        final int[] keys = {21, 25, 22, -1};
        int[] cols = {Metro.TEXT, HomeData.GREEN, Metro.TEXT, HomeData.RED};
        for (int i = 0; i < lbls.length; i++) {
            final int kc = keys[i];
            android.widget.TextView tv = new android.widget.TextView(c);
            tv.setText(lbls[i]); tv.setTextColor(cols[i]); tv.setTextSize(11);
            tv.setTypeface(MetroShade.mono(c));
            tv.setPadding(Math.round(10 * dp), Math.round(6 * dp), Math.round(10 * dp), Math.round(6 * dp));
            tv.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v) {
                v.performHapticFeedback(1);
                if (kc < 0) {
                    if (remotePill != null) { try { wm.removeViewImmediate(remotePill); } catch (Throwable ignored) { } remotePill = null; }
                } else {
                    Priv.runAsync("input keyevent " + kc, null);
                }
            } });
            row.addView(tv);
        }
        int type = c instanceof android.accessibilityservice.AccessibilityService
                ? android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                : android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT);
        lp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL;
        lp.y = Math.round(88 * dp);
        try { wm.addView(row, lp); remotePill = row; } catch (Throwable t) { Metro.toast(c, "Could not show remote pill"); }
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
