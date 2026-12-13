package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Searchable 7-day notification history viewer over NoteLog. Pure-black mono list with live filter;
 * tap any notification to copy its text to the clipboard.
 */
public class NoteHistoryAct extends Activity {
    private LinearLayout list;
    private TextView count;
    private float dp;
    private Typeface mono;
    private final SimpleDateFormat df = new SimpleDateFormat("EEE HH:mm", Locale.UK);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        dp = getResources().getDisplayMetrics().density;
        Metro.loadAccent(Prefs.of(this));
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        int pad = Math.round(16 * dp);
        root.setPadding(pad, Math.round(44 * dp), pad, Math.round(24 * dp));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.addView(tv("TN-HUD // NOTIFICATION HISTORY", 11, Metro.ACCENT), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView set = tv("SET", 11, Metro.DIM);
        set.setPadding(Math.round(12 * dp), 0, 0, 0);
        set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { SetWallpaper.openGroup(NoteHistoryAct.this, "Notifications"); } });
        hdr.addView(set);
        root.addView(hdr);
        count = tv("", 11, Metro.DIM);
        count.setPadding(0, Math.round(2 * dp), 0, Math.round(10 * dp));
        root.addView(count);

        EditText search = new EditText(this);
        search.setHint("filter by app, sender or word…");
        search.setHintTextColor(Metro.DIM);
        search.setTextColor(Metro.TEXT);
        search.setTypeface(mono);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackgroundColor(0x18FFFFFF);
        int sp0 = Math.round(10 * dp);
        search.setPadding(sp0, sp0, sp0, sp0);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b0, int c0) { }
            public void onTextChanged(CharSequence s, int a, int b0, int c0) { render(s == null ? "" : s.toString()); }
            public void afterTextChanged(Editable s) { }
        });
        root.addView(search);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Math.round(10 * dp), 0, Math.round(24 * dp));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render("");
    }

    private void render(String query) {
        list.removeAllViews();
        ArrayList<String[]> rows = NoteLog.find(this, query, 120);
        count.setText(rows.size() + (rows.size() == 1 ? " ENTRY" : " ENTRIES") + "  ·  LAST 7 DAYS  ·  TAP TO COPY");
        if (rows.isEmpty()) {
            TextView e = tv(query.trim().isEmpty() ? "No notifications logged yet." : "No matches for \"" + query.trim() + "\".", 12, Metro.DIM);
            e.setPadding(0, Math.round(16 * dp), 0, 0);
            list.addView(e);
            return;
        }
        for (final String[] p : rows) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Math.round(9 * dp), 0, Math.round(9 * dp));
            String when = "";
            try { when = df.format(new Date(Long.parseLong(p[0]))); } catch (NumberFormatException ignored) { }
            row.addView(tv(when + "  ·  " + p[1].toUpperCase(Locale.ROOT), 10, Metro.ACCENT));
            if (!p[2].isEmpty()) row.addView(tv(p[2], 13, Metro.TEXT));
            if (!p[3].isEmpty()) row.addView(tv(p[3], 12, Metro.DIM));
            final String copyText = (p[2].isEmpty() ? "" : p[2] + ": ") + p[3];
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    try {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("notification", copyText));
                        Metro.toast(NoteHistoryAct.this, "Copied notification");
                    } catch (Throwable ignored) { }
                }
            });
            list.addView(row);
            View div = new View(this);
            div.setBackgroundColor(0x22FFFFFF);
            list.addView(div, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp))));
        }
    }

    private TextView tv(String s, float spSz, int col) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(mono);
        t.setTextSize(spSz);
        t.setTextColor(col);
        return t;
    }
}
