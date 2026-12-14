package com.tokyonight.hud.live;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * Unified Comms Inbox: merges live unread messages from WhatsApp, Telegram, Gmail, Signal,
 * Messages, Slack/Discord, and missed calls into one pure-#000000 per-person stream with
 * inline quick-reply via Link, VIP toggle, AT HOME snooze, CLAUDE summarise, and DAILY log.
 */
public class InboxAct extends Activity implements App.FullBleed {
    private float dp;
    private Typeface mono;
    private LinearLayout list;
    private TextView countTv;
    private String filter = "ALL", query = "";

    private static final class ThreadItem {
        String key, pkg, appTag, sender, preview;
        int col, count;
        long at;
        boolean canReply, vip;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 16, 14, 16, 12);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(tv("TN-HUD // UNIFIED INBOX", 11, Metro.ACCENT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView hist = tv("HISTORY", 10, Metro.SUB);
        hist.setPadding(Math.round(10 * dp), Math.round(4 * dp), Math.round(4 * dp), Math.round(4 * dp));
        hist.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new android.content.Intent(InboxAct.this, NoteHistoryAct.class)); } catch (Throwable ignored) { }
        } });
        hdr.addView(hist);
        root.addView(hdr);

        countTv = tv("", 10, Metro.DIM);
        countTv.setPadding(0, Math.round(2 * dp), 0, Math.round(8 * dp));
        root.addView(countTv);

        // search box with inline × clear
        LinearLayout sWrap = new LinearLayout(this);
        sWrap.setOrientation(LinearLayout.HORIZONTAL);
        sWrap.setGravity(Gravity.CENTER_VERTICAL);
        sWrap.setBackground(new Glass.Cut(0xFF000000, Metro.LINE, Math.round(6 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        final EditText search = new EditText(this);
        search.setHint("filter sender, app or text\u2026");
        search.setHintTextColor(Metro.DIM);
        search.setTextColor(Metro.TEXT);
        search.setTypeface(mono);
        search.setTextSize(13);
        search.setSingleLine(true);
        search.setBackground(null);
        int sp0 = Math.round(9 * dp);
        search.setPadding(sp0, sp0, Math.round(4 * dp), sp0);
        sWrap.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView clr = tv("\u00d7", 17, Metro.DIM);
        clr.setPadding(sp0, Math.round(4 * dp), sp0, Math.round(4 * dp));
        clr.setVisibility(View.GONE);
        clr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { search.setText(""); search.requestFocus(); } });
        sWrap.addView(clr);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b0, int c0) { }
            public void onTextChanged(CharSequence s, int a, int b0, int c0) {
                query = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                clr.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                render();
            }
            public void afterTextChanged(Editable s) { }
        });
        root.addView(sWrap);

        // filter pills
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        final LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, Math.round(8 * dp), 0, Math.round(6 * dp));
        final String[] tabs = {"ALL", "VIP", "WA", "TG", "MAIL", "MSG"};
        final TextView[] tabViews = new TextView[tabs.length];
        for (int i = 0; i < tabs.length; i++) {
            final String f = tabs[i];
            TextView t = tv(f, 10, Metro.SUB);
            t.setPadding(Math.round(10 * dp), Math.round(5 * dp), Math.round(10 * dp), Math.round(5 * dp));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Math.round(6 * dp);
            t.setLayoutParams(lp);
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                filter = f;
                styleTabs(tabViews, tabs);
                render();
            } });
            tabViews[i] = t;
            bar.addView(t);
        }
        styleTabs(tabViews, tabs);
        hsv.addView(bar);
        root.addView(hsv);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Math.round(4 * dp), 0, Math.round(24 * dp));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        render();
    }

    @Override protected void onResume() { super.onResume(); render(); }

    private void styleTabs(TextView[] views, String[] tabs) {
        for (int i = 0; i < views.length; i++) {
            boolean on = tabs[i].equals(filter);
            views[i].setTextColor(on ? Metro.ACCENT : Metro.SUB);
            views[i].setBackground(new Glass.Cut(0xFF000000, on ? Metro.ACCENT : Metro.LINE, Math.round(4 * dp), on ? Math.max(2, Math.round(1.3f * dp)) : Math.max(1, Math.round(dp)), 0, 0, 0));
        }
    }

    private static String tagFor(String pkg) {
        if (pkg == null) return "MSG";
        String p = pkg.toLowerCase(Locale.ROOT);
        if (p.contains("whatsapp")) return "WA";
        if (p.contains("telegram")) return "TG";
        if (p.contains("gm") || p.contains("mail") || p.contains("outlook") || p.contains("proton")) return "MAIL";
        if (p.contains("signal") || p.contains("messaging") || p.contains("mms") || p.contains("slack") || p.contains("discord")) return "MSG";
        if (p.contains("dialer") || p.contains("telecom") || p.contains("phone")) return "CALL";
        return "";
    }

    private static int colFor(String tag) {
        if ("WA".equals(tag)) return HomeData.GREEN;
        if ("TG".equals(tag)) return HomeData.CYAN;
        if ("MAIL".equals(tag)) return HomeData.RED;
        if ("CALL".equals(tag)) return HomeData.ORANGE;
        return HomeData.BLUE;
    }

    private void render() {
        list.removeAllViews();
        LinkedHashMap<String, ThreadItem> grouped = new LinkedHashMap<String, ThreadItem>();
        int n = Link.nKey.length;
        for (int i = 0; i < n; i++) {
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            String tag = tagFor(pkg);
            if (tag.isEmpty()) continue;
            String title = i < Link.nTitle.length ? Link.nTitle[i] : "";
            String text = i < Link.nText.length ? Link.nText[i] : "";
            String key = Link.nKey[i];
            if (title.isEmpty() && text.isEmpty()) continue;
            boolean vip = Vip.is(this, title);
            if ("VIP".equals(filter) && !vip) continue;
            if (!"ALL".equals(filter) && !"VIP".equals(filter) && !filter.equals(tag)) continue;
            if (!query.isEmpty() && !(title.toLowerCase(Locale.ROOT).contains(query) || text.toLowerCase(Locale.ROOT).contains(query) || tag.toLowerCase(Locale.ROOT).contains(query))) continue;

            String gKey = tag + "|" + title.toLowerCase(Locale.ROOT);
            ThreadItem it = grouped.get(gKey);
            if (it == null) {
                it = new ThreadItem();
                it.key = key; it.pkg = pkg; it.appTag = tag; it.sender = title;
                it.preview = text; it.col = colFor(tag); it.count = 1;
                it.at = i < Link.nWhen.length ? Link.nWhen[i] : System.currentTimeMillis();
                it.canReply = i < Link.nReply.length && Link.nReply[i];
                it.vip = vip;
                grouped.put(gKey, it);
            } else {
                it.count++;
            }
        }

        countTv.setText(grouped.size() + (grouped.size() == 1 ? " ACTIVE THREAD" : " ACTIVE THREADS") + "  \u00b7  " + filter);
        if (grouped.isEmpty()) {
            TextView empty = tv("Inbox clear for " + filter + ".", 12, Metro.DIM);
            empty.setPadding(0, Math.round(18 * dp), 0, 0);
            list.addView(empty);
            return;
        }
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.UK);
        for (final ThreadItem it : grouped.values()) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(new Glass.Cut(0xFF000000, it.vip ? HomeData.ORANGE : Metro.LINE, Math.round(7 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
            card.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = Math.round(8 * dp);

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            String badge = it.appTag + (it.count > 1 ? " \u00b7" + it.count : "") + (it.vip ? " \u2605" : "");
            TextView bTv = tv(badge, 9, it.col);
            bTv.setPadding(0, 0, Math.round(8 * dp), 0);
            top.addView(bTv);
            TextView sTv = tv(it.sender, 12, Metro.TEXT);
            sTv.setSingleLine(true);
            top.addView(sTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tm = tv(hm.format(new Date(it.at)), 9, Metro.DIM);
            tm.setFontFeatureSettings("tnum");
            top.addView(tm);
            card.addView(top);

            if (!it.preview.isEmpty()) {
                TextView body = tv(Link.mask(it.preview), 11, Metro.SUB);
                body.setMaxLines(2);
                body.setPadding(0, Math.round(4 * dp), 0, Math.round(8 * dp));
                card.addView(body);
            }

            // action row
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            if (it.canReply) acts.addView(actChip("REPLY", Metro.ACCENT, new Runnable() { public void run() { replyTo(it); } }));
            acts.addView(actChip("OPEN", HomeData.CYAN, new Runnable() { public void run() { Link.send(InboxAct.this, "open", it.key, 0); } }));
            acts.addView(actChip(it.vip ? "UNVIP" : "VIP", HomeData.ORANGE, new Runnable() { public void run() { Vip.toggle(InboxAct.this, it.sender); render(); } }));
            acts.addView(actChip("CLAUDE", HomeData.VIOLET, new Runnable() { public void run() {
                Integrations.sendToAi(InboxAct.this, Integrations.PKG_CLAUDE, "Claude", "Draft a concise reply to " + it.sender + ": " + it.preview);
            } }));
            acts.addView(actChip("DAILY", HomeData.GREEN, new Runnable() { public void run() {
                Metro.toast(InboxAct.this, Integrations.appendDaily(InboxAct.this, "- [" + it.appTag + "] " + it.sender + ": " + it.preview));
            } }));
            card.addView(acts);
            list.addView(card, clp);
        }
    }

    private void replyTo(final ThreadItem it) {
        Glass g = new Glass(this, true, null);
        final EditText e = g.field("");
        e.setHint("Reply to " + it.sender + "\u2026");
        e.setSingleLine(false);
        e.setMinLines(2);
        g.sheet("Reply \u00b7 " + it.sender, it.appTag, g.padded(e), new String[]{"Cancel", "Send"}, new Glass.Pick() {
            public void on(int w) {
                if (w != 1) return;
                String msg = e.getText().toString().trim();
                if (!msg.isEmpty()) {
                    Link.reply(InboxAct.this, it.key, msg);
                    Metro.toast(InboxAct.this, "Sent to " + it.sender);
                    render();
                }
            }
        }).show();
    }

    private View actChip(String label, int col, final Runnable tap) {
        TextView t = tv(label, 9, col);
        t.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        t.setBackground(new Glass.Cut(0xFF000000, HomeTimeline.withA(col, 0x99), Math.round(4 * dp), Math.max(1, Math.round(dp)), 0, 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(6 * dp);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    private TextView tv(String s, float sp, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(col); t.setTypeface(mono);
        return t;
    }
}
