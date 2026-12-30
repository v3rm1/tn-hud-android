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
import android.widget.TextView;

import java.util.ArrayList;

/**
 * The notification history (NoteLog), newest first, with a filter. The list steps back as it is thrown (Rush): messages, hours, days. A tap
 * opens one in full, to copy it, put it in today's note or see only that app.
 */
public class NoteHistoryAct extends Activity {
    private Rush list; private android.widget.FrameLayout box; private View none; private final Bg.Newest reading = new Bg.Newest("tnhud-history");
    private TextView count;
    private EditText searchEt;
    private float dp;
    private Typeface mono;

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

        TextView set = tv("SET", 14, Metro.SUB);
        set.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        set.setBackground(Glass.tactileCut(Metro.LINE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { SetWallpaper.openGroup(NoteHistoryAct.this, "Notifications"); } });
        LinearLayout right = new LinearLayout(this); TextView st = tv("STORIES", 14, Metro.ACCENT); st.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(14 * dp), Math.round(4 * dp));
        st.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startActivity(new android.content.Intent(NoteHistoryAct.this, TellAct.class).putExtra("which", TellAct.STORIES)); } }); right.addView(st); right.addView(set);
        root.addView(SubAppChrome.header(this, "NOTIFICATION HISTORY", HomeData.CYAN, right));
        count = tv("", 10f, Metro.DIM);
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

        box = new android.widget.FrameLayout(this); list = new Rush(this, new Rush.Does() {
            public void copy(String[] r) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE); if (cm == null) return;
                cm.setPrimaryClip(ClipData.newPlainText("notification", text(r))); Metro.toast(NoteHistoryAct.this, "Copied notification");
            }
            public void note(String[] r) { Metro.toast(NoteHistoryAct.this, Integrations.appendDaily(NoteHistoryAct.this, r[1] + " \u2014 " + text(r))); }
            public void only(String app) { searchEt.setText(app); searchEt.setSelection(app.length()); }
        });
        box.addView(list); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f); lp.topMargin = Math.round(8 * dp); root.addView(box, lp);
        setContentView(root);
        render("");
    }

    private static String text(String[] r) { return (r[2].isEmpty() ? "" : r[2] + ": ") + r[3]; }

    private void render(final String query) {
        reading.ask(new Runnable() { public void run() {
            final ArrayList<String[]> rows = NoteLog.find(NoteHistoryAct.this, query, 20000);
            runOnUiThread(new Runnable() { public void run() { if (!isDestroyed() && query.equals(searchEt.getText().toString())) show(query, rows); } });
        } });
    }
    private void show(final String query, ArrayList<String[]> rows) {
        count.setText(Calm.say(rows.size() + (rows.size() == 1 ? " ENTRY" : " ENTRIES") + "  \u00b7  TAP OPENS, THROW IT FOR THE DAYS"));
        list.show(rows); list.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE); if (none != null) { box.removeView(none); none = null; } if (!rows.isEmpty()) return;
        final boolean all = query.trim().isEmpty();
        none = SubAppChrome.emptyCard(this, all ? "NO LOGGED NOTIFICATIONS" : "NO MATCHES", all ? "Notifications are archived automatically for 7 days once TN-HUD Link is live." : "No notification matched \"" + query.trim() + "\".",
                HomeData.CYAN, all ? "OPEN INBOX" : "CLEAR FILTER", new Runnable() { public void run() { if (!all) searchEt.setText(""); else startActivity(new android.content.Intent(NoteHistoryAct.this, InboxAct.class)); } });
        box.addView(none, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
    }

    private TextView tv(String s, float sp, int col) { return Cyber.text(this, s, sp, col, mono); }
}
