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
    private EditText searchEt;
    private float dp;
    private Typeface mono;
    private final SimpleDateFormat df = new SimpleDateFormat("HH:mm", Locale.UK);
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("EEE d MMM", Locale.UK);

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
        SubAppChrome.pad(root, 16, 12, 16, 14);

        TextView set = tv("SET", 9.5f, Metro.SUB);
        set.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        set.setBackground(Glass.tactileCut(Metro.LINE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { SetWallpaper.openGroup(NoteHistoryAct.this, "Notifications"); } });
        root.addView(SubAppChrome.header(this, "NOTIFICATION HISTORY", HomeData.CYAN, set));
        count = tv("", 9f, Metro.DIM);
        count.setLetterSpacing(0.14f);
        count.setPadding(0, Math.round(2 * dp), 0, Math.round(8 * dp));
        root.addView(count);

        LinearLayout sWrap = new LinearLayout(this);
        sWrap.setOrientation(LinearLayout.HORIZONTAL);
        sWrap.setGravity(android.view.Gravity.CENTER_VERTICAL);
        sWrap.setBackground(new Glass.Cut(0xFF000000, Metro.LINE, Math.round(6 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        final EditText search = new EditText(this);
        searchEt = search;
        search.setHint("filter by app, sender or word\u2026");
        search.setHintTextColor(Metro.DIM);
        search.setTextColor(Metro.TEXT);
        search.setTypeface(mono);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackground(null);
        int sp0 = Math.round(10 * dp);
        search.setPadding(sp0, sp0, Math.round(4 * dp), sp0);
        sWrap.addView(search, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView clr = tv("\u00d7", 17, Metro.DIM);
        clr.setPadding(sp0, Math.round(6 * dp), sp0, Math.round(6 * dp));
        clr.setVisibility(View.GONE);
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { search.setText(""); search.requestFocus(); } });
        sWrap.addView(clr);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b0, int c0) { }
            public void onTextChanged(CharSequence s, int a, int b0, int c0) {
                String q = s == null ? "" : s.toString();
                clr.setVisibility(q.length() > 0 ? View.VISIBLE : View.GONE);
                render(q);
            }
            public void afterTextChanged(Editable s) { }
        });
        root.addView(sWrap);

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
        count.setText(rows.size() + (rows.size() == 1 ? " ENTRY" : " ENTRIES") + "  \u00b7  TAP COPY \u00b7 HOLD DAILY");
        if (rows.isEmpty()) {
            list.addView(SubAppChrome.emptyCard(this, query.trim().isEmpty() ? "NO LOGGED NOTIFICATIONS" : "NO MATCHES",
                    query.trim().isEmpty() ? "Notifications are archived automatically for 7 days once TN-HUD Link is live." : "No notification matched \"" + query.trim() + "\".",
                    HomeData.CYAN, query.trim().isEmpty() ? "OPEN INBOX" : "CLEAR FILTER", new Runnable() { public void run() {
                        if (!query.trim().isEmpty() && searchEt != null) searchEt.setText("");
                        else try { startActivity(new android.content.Intent(NoteHistoryAct.this, InboxAct.class)); } catch (Throwable ignored) { }
                    } }));
            return;
        }
        int today = Days.day(System.currentTimeMillis());
        String lastDay = "";
        for (final String[] p : rows) {
            long ts = 0;
            try { ts = Long.parseLong(p[0]); } catch (NumberFormatException ignored) { }
            int dKey = ts > 0 ? Days.day(ts) : today;
            String dLbl = dKey == today ? "TODAY" : dKey == today - 1 ? "YESTERDAY" : dayFmt.format(new Date(ts)).toUpperCase(Locale.UK);
            if (!dLbl.equals(lastDay)) {
                lastDay = dLbl;
                TextView dh = tv("// " + dLbl, 10, HomeData.CYAN);
                dh.setPadding(0, Math.round(12 * dp), 0, Math.round(4 * dp));
                list.addView(dh);
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Math.round(8 * dp), 0, Math.round(8 * dp));
            String when = ts > 0 ? df.format(new Date(ts)) : "";
            TextView appTv = tv(when + "  \u00b7  " + p[1].toUpperCase(Locale.ROOT) + "  (tap app to filter)", 10, Metro.ACCENT);
            appTv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (searchEt != null && !p[1].isEmpty()) { searchEt.setText(p[1]); searchEt.setSelection(p[1].length()); }
            } });
            row.addView(appTv);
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
            row.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    Metro.toast(NoteHistoryAct.this, Integrations.appendDaily(NoteHistoryAct.this, p[1] + " \u2014 " + copyText));
                    return true;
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
