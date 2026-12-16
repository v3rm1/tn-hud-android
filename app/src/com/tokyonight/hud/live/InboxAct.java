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
    private TextView[] tabViews;
    private static final String[] TABS = {"ALL", "VIP", "WA", "TG", "MAIL", "MSG"};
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

        LinearLayout hdrR = new LinearLayout(this);
        hdrR.setOrientation(LinearLayout.HORIZONTAL);
        hdrR.setGravity(Gravity.CENTER_VERTICAL);
        TextView vipBtn = tv("+ VIP", 9.5f, HomeData.ORANGE);
        vipBtn.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        vipBtn.setBackground(Glass.tactileCut(HomeData.ORANGE, Math.round(4 * dp), Math.max(1, Math.round(dp))));
        vipBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MetroFx.haptic(v, MetroFx.TICK);
            showVipManager();
        } });
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.rightMargin = Math.round(6 * dp);
        hdrR.addView(vipBtn, vlp);
        TextView hist = tv("HISTORY", 9.5f, Metro.SUB);
        hist.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        hist.setBackground(Glass.tactileCut(Metro.LINE, Math.round(4 * dp), Math.max(1, Math.round(dp))));
        hist.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new android.content.Intent(InboxAct.this, NoteHistoryAct.class)); } catch (Throwable ignored) { }
        } });
        hdrR.addView(hist);
        root.addView(SubAppChrome.header(this, "UNIFIED INBOX", HomeData.CYAN, hdrR));

        countTv = tv("", 9f, Metro.DIM);
        countTv.setLetterSpacing(0.14f);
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
        final String[] tabs = TABS;
        tabViews = new TextView[tabs.length];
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

    private static final int REQ_VIP_CONTACT = 71;

    private void showVipManager() {
        final ArrayList<String> vips = Vip.all(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        final Glass gl = new Glass(this, true, null);
        final android.app.Dialog[] dlgRef = new android.app.Dialog[1];
        if (vips.isEmpty()) {
            TextView em = tv("No VIP contacts yet. Pick from Contacts or type a name.", 12f, Metro.SUB);
            em.setPadding(Math.round(8 * dp), Math.round(10 * dp), Math.round(8 * dp), Math.round(10 * dp));
            col.addView(em);
        } else {
            for (final String name : vips) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Math.round(8 * dp), Math.round(6 * dp), Math.round(4 * dp), Math.round(6 * dp));
                TextView t = tv("\u2605 " + name, 13f, HomeData.ORANGE);
                row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                TextView rm = tv("\u00d7", 14f, HomeData.RED);
                rm.setPadding(Math.round(10 * dp), Math.round(4 * dp), Math.round(10 * dp), Math.round(4 * dp));
                rm.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    Vip.toggle(InboxAct.this, name);
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    render();
                    showVipManager();
                } });
                row.addView(rm);
                col.addView(row);
            }
        }
        dlgRef[0] = gl.sheet("VIP Contacts", "PRIORITY", col, new String[]{"Pick contact", "Type name"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) {
                    try {
                        startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI), REQ_VIP_CONTACT);
                    } catch (Throwable t) { Metro.toast(InboxAct.this, "No contacts picker"); }
                } else if (w == 1) {
                    PageView.ask(InboxAct.this, "Add VIP sender", "Contact or sender name\u2026", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS, new PageView.Got() {
                        public void on(String s) {
                            if (s != null && !s.trim().isEmpty()) {
                                if (!Vip.is(InboxAct.this, s.trim())) Vip.toggle(InboxAct.this, s.trim());
                                Metro.toast(InboxAct.this, "VIP added: " + s.trim());
                                render();
                            }
                        }
                    });
                }
            }
        });
        dlgRef[0].show();
    }

    @Override protected void onActivityResult(int rc, int res, android.content.Intent data) {
        super.onActivityResult(rc, res, data);
        if (rc == REQ_VIP_CONTACT && res == RESULT_OK && data != null && data.getData() != null) {
            android.database.Cursor q = null;
            try {
                q = getContentResolver().query(data.getData(), new String[]{android.provider.ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
                if (q != null && q.moveToFirst()) {
                    String name = q.getString(0);
                    if (name != null && !name.trim().isEmpty()) {
                        if (!Vip.is(this, name.trim())) Vip.toggle(this, name.trim());
                        Metro.toast(this, "VIP added: " + name.trim());
                        render();
                    }
                }
            } catch (Throwable t) { Metro.toast(this, "Could not read contact"); }
            finally { if (q != null) q.close(); }
        }
    }

    private final Link.Listener linkL = new Link.Listener() { public void onLink() { render(); } };

    @Override protected void onStart() { super.onStart(); Link.listen(linkL, true); }
    @Override protected void onStop() { Link.listen(linkL, false); super.onStop(); }
    @Override protected void onResume() { super.onResume(); render(); }

    private void styleTabs(TextView[] views, String[] tabs) {
        for (int i = 0; i < views.length; i++) {
            boolean on = tabs[i].equals(filter);
            views[i].setTextColor(on ? Metro.ACCENT : Metro.SUB);
            views[i].setBackground(Glass.tactileCut(on ? Metro.ACCENT : Metro.LINE, Math.round(4 * dp), on ? Math.max(2, Math.round(1.3f * dp)) : Math.max(1, Math.round(dp))));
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
        int[] chCounts = new int[TABS.length];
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
            chCounts[0]++;
            if (vip) chCounts[1]++;
            for (int ti = 2; ti < TABS.length; ti++) if (TABS[ti].equals(tag)) chCounts[ti]++;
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

        if (tabViews != null) {
            for (int ti = 0; ti < TABS.length && ti < tabViews.length; ti++) {
                tabViews[ti].setText(chCounts[ti] > 0 ? TABS[ti] + " \u00b7 " + chCounts[ti] : TABS[ti]);
            }
        }
        countTv.setText(grouped.size() + (grouped.size() == 1 ? " ACTIVE THREAD" : " ACTIVE THREADS") + "  \u00b7  " + filter);
        if (grouped.isEmpty()) {
            list.addView(SubAppChrome.emptyCard(this, "INBOX CLEAR · " + filter,
                    "No unread comms matching this filter. Check the 7-day notification log or triage with GHOST.",
                    HomeData.CYAN, "OPEN HISTORY", new Runnable() { public void run() {
                        try { startActivity(new android.content.Intent(InboxAct.this, NoteHistoryAct.class)); } catch (Throwable ignored) { }
                    } }));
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
            acts.addView(actChip("GHOST", HomeData.CYAN, new Runnable() { public void run() {
                android.content.Intent i = AskAct.open(InboxAct.this, "ghost_reply", it.preview)
                        .putExtra("who", it.sender).putExtra("key", it.key).putExtra("canReply", it.canReply);
                startActivity(i);
            } }));
            acts.addView(actChip("OPEN", HomeData.BLUE, new Runnable() { public void run() { Link.send(InboxAct.this, "open", it.key, 0); } }));
            acts.addView(actChip(it.vip ? "UNVIP" : "VIP", HomeData.ORANGE, new Runnable() { public void run() { Vip.toggle(InboxAct.this, it.sender); render(); } }));
            acts.addView(actChip("CLAUDE", HomeData.VIOLET, new Runnable() { public void run() {
                Integrations.sendToAi(InboxAct.this, Integrations.PKG_CLAUDE, "Claude", "Draft a concise reply to " + it.sender + ": " + it.preview);
            } }));
            acts.addView(actChip("DAILY", HomeData.GREEN, new Runnable() { public void run() {
                Metro.toast(InboxAct.this, Integrations.appendDaily(InboxAct.this, "- [" + it.appTag + "] " + it.sender + ": " + it.preview));
            } }));
            card.addView(acts);
            // Swipe right -> inline reply; swipe left -> dismiss via Link (unified with MetroShade thresholds + 28dp edge guard)
            card.setOnTouchListener(new View.OnTouchListener() {
                float sx, sy; boolean drag, edge, crossed;
                public boolean onTouch(View v, android.view.MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == android.view.MotionEvent.ACTION_DOWN) {
                        sx = e.getRawX(); sy = e.getRawY(); drag = false; crossed = false;
                        edge = PageSwipe.isEdge(sx, getResources().getDisplayMetrics().widthPixels, dp);
                        return false;
                    }
                    if (edge) return false;
                    if (a == android.view.MotionEvent.ACTION_MOVE) {
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (!drag && Math.abs(dx) > PageSwipe.TAP_SLOP_DP * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                            drag = true;
                            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (drag) {
                            v.setTranslationX(dx * 0.65f);
                            float frac = Math.min(1f, Math.abs(dx) / Math.max(1f, v.getWidth()));
                            v.setAlpha(1f - frac * 0.55f);
                            boolean nowCross = frac >= PageSwipe.DISMISS_FRAC;
                            if (nowCross != crossed) { crossed = nowCross; MetroFx.haptic(v, MetroFx.TICK); }
                            return true;
                        }
                    } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                        if (!drag) return false;
                        float dx = e.getRawX() - sx;
                        boolean fire = a == android.view.MotionEvent.ACTION_UP && Math.abs(dx) >= v.getWidth() * PageSwipe.DISMISS_FRAC;
                        v.animate().translationX(0f).alpha(1f).setDuration(140).start();
                        drag = false; crossed = false;
                        if (fire) {
                            MetroFx.haptic(v, MetroFx.TICK);
                            if (dx > 0 && it.canReply) replyTo(it);
                            else if (dx < 0) { Link.send(InboxAct.this, "dismiss", it.key, 0); Metro.toast(InboxAct.this, "Dismissed " + it.sender); render(); }
                        }
                        return true;
                    }
                    return false;
                }
            });
            list.addView(card, clp);
        }
        Motion.stagger(list);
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
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), Math.round(4 * dp), Math.max(1, Math.round(dp))));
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
