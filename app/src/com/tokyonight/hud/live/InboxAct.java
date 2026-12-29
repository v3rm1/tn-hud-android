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
public class InboxAct extends Activity {
    private float dp;
    private Typeface mono;
    private LinearLayout list, tabSlot;
    private TextView countTv;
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
        TextView vipBtn = tv("+ VIP", 10f, HomeData.ORANGE);
        vipBtn.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        vipBtn.setBackground(Glass.tactileCut(HomeData.ORANGE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        vipBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MetroFx.haptic(v, MetroFx.TICK);
            showVipManager();
        } });
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.rightMargin = Math.round(6 * dp);
        hdrR.addView(vipBtn, vlp);
        TextView hist = tv("HISTORY", 10f, Metro.SUB);
        hist.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        hist.setBackground(Glass.tactileCut(Metro.LINE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        hist.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new android.content.Intent(InboxAct.this, NoteHistoryAct.class)); } catch (Throwable ignored) { }
        } });
        hdrR.addView(hist);
        root.addView(SubAppChrome.header(this, "UNIFIED INBOX", HomeData.CYAN, hdrR));

        countTv = tv("", 10f, Metro.DIM);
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
        search.setTextSize(14);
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

        // unified chamfered tab strip
        tabSlot = new LinearLayout(this);
        tabSlot.setOrientation(LinearLayout.HORIZONTAL);
        tabSlot.setPadding(0, Math.round(8 * dp), 0, Math.round(6 * dp));
        root.addView(tabSlot);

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

    private void rebuildTabs(int[] chCounts) {
        if (tabSlot == null) return;
        String[] labels = new String[TABS.length];
        int active = 0;
        for (int i = 0; i < TABS.length; i++) {
            if (TABS[i].equals(filter)) active = i;
            labels[i] = chCounts != null && chCounts[i] > 0 ? TABS[i] + "\u00b7" + chCounts[i] : TABS[i];
        }
        tabSlot.removeAllViews();
        tabSlot.addView(SubAppChrome.tabStrip(this, labels, active, HomeData.CYAN, new SubAppChrome.TabPick() {
            public void on(int idx) {
                filter = TABS[idx];
                render();
            }
        }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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

        rebuildTabs(chCounts);
        countTv.setText(Calm.say(grouped.size() + (grouped.size() == 1 ? " ACTIVE THREAD" : " ACTIVE THREADS") + "  \u00b7  " + filter));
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
            TextView bTv = tv(badge, 10f, it.col);
            bTv.setPadding(0, 0, Math.round(8 * dp), 0);
            top.addView(bTv);
            TextView sTv = tv(it.sender, 12, Metro.TEXT);
            sTv.setSingleLine(true);
            top.addView(sTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tm = tv(hm.format(new Date(it.at)), 10f, Metro.DIM);
            tm.setFontFeatureSettings("tnum");
            top.addView(tm);
            card.addView(top);

            if (!it.preview.isEmpty()) {
                TextView body = tv(Link.mask(it.preview), 11, Metro.SUB);
                body.setMaxLines(2);
                body.setPadding(0, Math.round(4 * dp), 0, Math.round(8 * dp));
                card.addView(body);
            }

            Bonds.Pulse turn = Bonds.pulseOf(this, it.sender); final long since = turn == null ? 0 : turn.pending; float due = since == 0 ? -1 : Answers.due(turn.mine, System.currentTimeMillis() - since);
            ArrayList<String> chat = new ArrayList<String>(); for (String[] m : NoteLog.since(this, since == 0 ? Long.MAX_VALUE : since - 1000)) if (it.sender.equals(m[2]) && !m[3].isEmpty()) chat.add(m[3]);
            if (chat.size() >= 4 || due >= 0.5f) card.addView(new Profile(chat.size() >= 4 ? chat : new ArrayList<String>(), due), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // action row
            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            if (it.canReply) acts.addView(actChip("REPLY", Metro.ACCENT, new Runnable() { public void run() { replyTo(it); } }));
            acts.addView(actChip("GHOST", HomeData.CYAN, new Runnable() { public void run() {
                android.content.Intent i = AskAct.open(InboxAct.this, "ghost_reply", it.preview)
                        .putExtra("who", it.sender).putExtra("key", it.key).putExtra("canReply", it.canReply);
                startActivity(i);
            } }));
            for (final ShareVerbs.Verb sv : ShareVerbs.of(it.preview)) acts.addView(actChip(sv.label.startsWith("NAVIGATE") ? "NAVIGATE" : sv.label.replace("ADD TO ", "").replace("ADD AS ", ""), HomeData.GREEN, new Runnable() { public void run() {
                if ("navigate".equals(sv.id)) {
                    try {
                        startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=" + android.net.Uri.encode(sv.arg))));
                    } catch (Throwable e) {
                        Metro.toast(InboxAct.this, "No map app");
                    }
                }
                else startActivity(AskAct.open(InboxAct.this, "sort", it.preview));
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

    /** a long chat you have not answered, as a profile: a stroke for each message, as high as it wants something of you (a question, a time); touched, that message is read out under it. Over it how long they wait, full when longer than you usually take */
    private final class Profile extends View {
        final ArrayList<String> chat; final float due; int on = -1; final android.text.TextPaint q = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Profile(ArrayList<String> chat, float due) {
            super(InboxAct.this); this.chat = chat; this.due = due; float most = 0; for (int i = 0; i < chat.size(); i++) { float w = Answers.weight(chat.get(i)); if (w > most) { most = w; on = i; } }
            setContentDescription((due >= 1 ? "waits longer than you usually take. " : "") + (chat.isEmpty() ? "" : chat.size() + " messages, " + Answers.says(chat) + ": " + chat.get(on)));
        }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round((chat.isEmpty() ? 22 : 82) * dp)); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), y = 2 * dp; q.setTypeface(mono);
            if (due >= 0.5f) { q.setStyle(android.graphics.Paint.Style.STROKE); q.setStrokeWidth(1.4f * dp); q.setColor(due >= 1 ? HomeData.ORANGE : Metro.DIM); c.drawLine(0, y, w * Math.min(1, due), y, q); q.setStyle(android.graphics.Paint.Style.FILL); q.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity); if (chat.isEmpty()) c.drawText(due >= 1 ? "longer than you usually take" : "soon longer than you usually take", 0, y + 14 * dp, q); }
            if (chat.isEmpty()) return;
            int n = chat.size(); float foot = 42 * dp, step = Math.min(14 * dp, w / n); q.setStyle(android.graphics.Paint.Style.STROKE);
            for (int i = 0; i < n; i++) { float x = (i + 0.5f) * step; q.setStrokeWidth((i == on ? 2.4f : 1.4f) * dp); q.setColor(i == on ? Metro.TEXT : HomeData.CYAN); c.drawLine(x, foot, x, foot - Answers.weight(chat.get(i)) * 32 * dp, q); }
            q.setStyle(android.graphics.Paint.Style.FILL); q.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity); q.setColor(Metro.DIM); c.drawText(n + " messages, " + Answers.says(chat), 0, foot + 15 * dp, q);
            q.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity); q.setColor(Metro.TEXT); c.drawText(android.text.TextUtils.ellipsize(Link.mask(chat.get(on)), q, w, android.text.TextUtils.TruncateAt.END).toString(), 0, foot + 33 * dp, q);
        }
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (chat.isEmpty() || e.getY() > 46 * dp) return false;
            int i = Math.max(0, Math.min(chat.size() - 1, (int) (e.getX() / Math.min(14 * dp, getWidth() / (float) chat.size())))); if (i != on) { on = i; performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
            return true;
        }
    }

    private void replyTo(final ThreadItem it) {
        Glass g = new Glass(this, true, null);
        final EditText e = g.field("");
        e.setHint("Reply to " + it.sender + "\u2026");
        e.setSingleLine(false);
        e.setMinLines(2);
        g.sheet("Reply \u00b7 " + it.sender, it.appTag, g.padded(e), new String[]{"Cancel", "Later\u2026", "Send"}, new Glass.Pick() {
            public void on(int w) {
                if (w < 1) return;
                String msg = e.getText().toString().trim();
                if (w == 1) { if (!msg.isEmpty()) SendLater.of(InboxAct.this, it.key, msg, null); return; }
                if (!msg.isEmpty()) {
                    Link.reply(InboxAct.this, it.key, msg);
                    Metro.toast(InboxAct.this, "Sent to " + it.sender);
                    render();
                }
            }
        }).show();
    }

    private View actChip(String label, int col, final Runnable tap) {
        TextView t = tv(label, 10f, col);
        t.setPadding(Math.round(8 * dp), Math.round(4 * dp), Math.round(8 * dp), Math.round(4 * dp));
        t.setBackground(Glass.tactileCut(HomeTimeline.withA(col, 0xBB), Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(6 * dp);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        return t;
    }

    private TextView tv(String s, float sp, int col) { return Cyber.text(this, s, sp, col, mono); }
}
