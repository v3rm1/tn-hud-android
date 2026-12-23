package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;

/**
 * Pure-#000000 Tokyo Night Obsidian Quick-Preview Sheet: displays Markdown headings in Cyan/Violet,
 * tappable "- [ ]" checkboxes (calls Vault.done), and an "Open in Obsidian" action button.
 */
final class ObsidianSheet {
    private ObsidianSheet() { }

    static void show(final Context c, final String file) {
        if (c == null) return;
        final String target = (file == null || file.trim().isEmpty()) ? "Todos.md" : file.trim();
        if (!Vault.on(c)) {
            Metro.toast(c, "Needs Termux + Obsidian vault configured");
            return;
        }
        ArrayList<String> lines = new ArrayList<String>();
        if ("Todos.md".equalsIgnoreCase(target)) {
            for (String t : Vault.todos(c)) lines.add("- [ ] " + t);
        }
        if (lines.isEmpty() && !"Todos.md".equalsIgnoreCase(target)) {         // any other file: its last lines, read through Termux
            Vault.read(c, Vault.vaultPath(target).replaceFirst("^phone/", ""), 40, new Termux.Result() { public void on(String out, String err, int exit, String e) {
                ArrayList<String> L = new ArrayList<String>();
                L.add("# " + target);
                if (out == null || out.trim().isEmpty()) L.add(e != null ? e : "Nothing in it yet.");
                else for (String ln : out.split("\n")) L.add(ln);
                showLines(c, target, L);
            } });
            return;
        }
        if (lines.isEmpty()) {
            lines.add("# " + target);
            lines.add("Nothing open. Tap Open in Obsidian below to view or edit the file.");
        }
        showLines(c, target, lines);
    }

    static void showLines(final Context c, final String title, ArrayList<String> lines) {
        float dp = c.getResources().getDisplayMetrics().density;
        Typeface mono = MetroShade.mono(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF000000);
        int pad = Math.round(14 * dp);
        box.setPadding(pad, Math.round(6 * dp), pad, Math.round(6 * dp));
        for (String raw : lines) {
            final String ln = raw == null ? "" : raw.trim();
            if (ln.isEmpty()) continue;
            TextView tv = new TextView(c);
            tv.setTypeface(mono);
            tv.setPadding(0, Math.round(5 * dp), 0, Math.round(5 * dp));
            if (ln.startsWith("# ")) {
                tv.setText(ln.substring(2));
                tv.setTextSize(14);
                tv.setTextColor(HomeData.CYAN);
            } else if (ln.startsWith("## ")) {
                tv.setText(ln.substring(3));
                tv.setTextSize(14);
                tv.setTextColor(HomeData.VIOLET);
            } else if (ln.startsWith("- [ ] ")) {
                final String task = ln.substring(6).trim();
                tv.setText("[ ]  " + task);
                tv.setTextSize(14);
                tv.setTextColor(Metro.TEXT);
                tv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    Vault.done(c, task);
                    ((TextView) v).setText("[x]  " + task);
                    ((TextView) v).setTextColor(HomeData.GREEN);
                    Metro.toast(c, "Checked off in vault");
                } });
            } else {
                tv.setText(ln);
                tv.setTextSize(12);
                tv.setTextColor(Metro.SUB);
            }
            box.addView(tv);
        }
        new Glass(c, true, null).sheet(title, box, new String[]{"Close", "Open in Obsidian"}, new Glass.Pick() { public void on(int w) {
            if (w == 1) Integrations.openObsidian(c, title);
        } }).show();
    }
}
