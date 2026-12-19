package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * A contact's dossier, drawn like a scanner readout (People.dossier has the data): the photo and name, then the last
 * call, a missed call not returned, the last and the unread messages, how often you are in touch, the birthday and the
 * next events together; each channel's share in 90 days and the weeks in touch; every contact detail (a tap calls,
 * mails, maps or opens it). Below: the pager buzz for this person (tap a pattern to set it and feel it) and call, text
 * and the contact card. A CONTACTS button at the top opens the dialler's contacts tab (search, groups), and GROUPS sets
 * the person's groups (Groups). Opened from search's contact rows and a speed-dial tile's menu, and from Settings › Phone &
 * calls for the people on the pager. Its own app (Dossier in the app list, its own task): from the app list it shows
 * the person shown last, or the contacts to pick from.
 */
public class DossierAct extends Activity {
    V v;
    volatile People.Dossier d;
    boolean failed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        Metro.calm(this);
        v = new V(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(SubAppChrome.withHubTap(this, sv));
        final String u = uri();
        if (u == null) { pick(); return; }
        if (checkSelfPermission("android.permission.READ_CONTACTS") != 0) { requestPermissions(new String[]{"android.permission.READ_CONTACTS"}, 1); }
        load(u);
    }

    /** back from a dossier opened on its own (its own task) goes to the contact list, not out of the app */
    @Override public void onBackPressed() {
        if (isTaskRoot()) {
            try { startActivity(new Intent(this, DialerAct.class).putExtra("tab", "contacts")); } catch (Throwable ignored) { }
            finish();
            return;
        }
        super.onBackPressed();
    }

    /** opened again for someone else (singleTask: one dossier task): show them; from the app list with nobody named,
     *  stay on the one shown */
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String u = i.getStringExtra("uri") != null ? i.getStringExtra("uri") : i.getData() != null ? i.getData().toString() : null;
        if (u == null) return;
        setIntent(i);
        d = null; failed = false; v.invalidate();
        if (v.getParent() instanceof ScrollView) ((ScrollView) v.getParent()).scrollTo(0, 0);
        load(u);
    }

    /** from the app list with nobody named: the person shown last, else the contacts to choose from */
    void pick() {
        String last = Prefs.of(this).getString("dsLastUri", null);
        if (last != null) { setIntent(new Intent().putExtra("uri", last)); load(last); return; }
        try { startActivity(new Intent(this, DialerAct.class).putExtra("tab", "contacts")); } catch (Throwable ignored) { }
        finish();
    }

    void load(final String u) {
        new Thread(new Runnable() { public void run() {
            final People.Dossier x = People.dossier(DossierAct.this, Uri.parse(u));
            if (x != null) Prefs.of(DossierAct.this).edit().putString("dsLastUri", u).apply();   // the app list's Dossier opens on them next time
            v.post(new Runnable() { public void run() { d = x; failed = x == null; v.requestLayout(); v.invalidate(); } });
        } }).start();
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (r.length > 0 && r[0] == 0) { if (rc == 2) star(); else load(uri()); }
    }

    /** the contact asked for: TN-HUD's own extra, or another app's "view this contact" */
    String uri() {
        Intent i = getIntent();
        if (i.getStringExtra("uri") != null) return i.getStringExtra("uri");
        return i.getData() != null ? i.getData().toString() : null;
    }

    void call() {
        if (d == null || d.primary == null) return;
        boolean can = checkSelfPermission("android.permission.CALL_PHONE") == 0;
        start(new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(d.primary))));
    }

    void text() { if (d != null && d.primary != null) start(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(d.primary)))); }

    /** the system's contact editor (it owns the accounts and sync); back here after saving */
    void card() {
        if (d == null) return;
        start(new Intent(Intent.ACTION_EDIT, contactUri(d)).putExtra("finishActivityOnSaveCompleted", true));
    }

    static Uri contactUri(People.Dossier d) { return android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Contacts.CONTENT_URI, d.id); }

    /** favourite on or off (needs write access to contacts, asked for the first time) */
    void star() {
        if (d == null) return;
        if (checkSelfPermission("android.permission.WRITE_CONTACTS") != 0) { requestPermissions(new String[]{"android.permission.WRITE_CONTACTS"}, 2); return; }
        try {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.ContactsContract.Contacts.STARRED, d.starred ? 0 : 1);
            getContentResolver().update(contactUri(d), cv, null, null);
            d.starred = !d.starred;
            Metro.toast(this, d.starred ? "Favourite" : "Not a favourite");
            v.invalidate();
        } catch (Throwable t) { Metro.toast(this, "Couldn't change it"); }
    }

    @Override protected void onRestart() { super.onRestart(); String u = d != null ? d.lookup.toString() : getIntent().getStringExtra("uri"); if (u != null) load(u); }   // back from the editor: read again

    void remDone(final String r) {
        if (d == null) return;
        new Glass(this, true, null).message("Reminder", "Done: \u201c" + r + "\u201d?", new String[]{"Keep", "Done"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 1) { Bonds.done(DossierAct.this, d.key, r); d.rems.remove(r); v.invalidate(); }
            }
        }).show();
    }

    void giftDone(final String[] g) {
        if (d == null) return;
        new Glass(this, true, null).message("Gift idea", "Remove \u201c" + g[0] + "\u201d from the gift ideas?", new String[]{"Keep", "Remove"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 1) { Gifts.remove(DossierAct.this, d.key, g[0]); d.gifts.remove(g); v.invalidate(); }
            }
        }).show();
    }

    /** AT THE TABLE: the diet, then allergies, then dislikes */
    void editTable() {
        final People.Dossier x = d;
        if (x == null) return;
        PageView.pick(this, "What " + x.name.split(" ")[0] + " eats", Guests.DIETS, new Glass.Pick() { public void on(final int w) {
            Prefs.of(DossierAct.this).edit().putInt("gsDiet_" + x.key, w).apply();
            PageView.ask(DossierAct.this, "Allergies", "e.g. nuts, shellfish (empty: none)", Guests.allergy(DossierAct.this, x.key), android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String a) {
                Prefs.of(DossierAct.this).edit().putString("gsAllergy_" + x.key, a).apply();
                PageView.ask(DossierAct.this, "Doesn't like", "e.g. coriander, olives", Guests.dislike(DossierAct.this, x.key), android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String dd) {
                    Prefs.of(DossierAct.this).edit().putString("gsDislike_" + x.key, dd).apply();
                    v.invalidate();
                } });
            } });
        } });
    }

    void editNote() {
        if (d == null) return;
        Glass gl = new Glass(this, true, null);
        final android.widget.EditText e = gl.field(d.note != null ? d.note : "");
        e.setMinLines(3); e.setSelection(e.getText().length());
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        gl.sheet("Notes about " + d.name, "NOTE", gl.padded(e), new String[]{"Cancel", "Save"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 1) { Bonds.setNote(DossierAct.this, d.key, e.getText().toString()); d.note = e.getText().toString().trim(); v.invalidate(); }
            }
        }).show();
    }

    void start(Intent i) { try { startActivity(i); } catch (Throwable t) { Metro.toast(this, "No app for that"); } }

    /** the dialler's contacts tab: everyone, searchable, with the groups to filter by */
    void contactList() { start(new Intent(this, DialerAct.class).putExtra("tab", "contacts")); }

    /** which of the groups this person is in, with a new one to make */
    void editGroups() {
        if (d == null) return;
        final String key = d.key;
        final String[] names = Groups.all(this).toArray(new String[0]);
        final boolean[] on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) on[i] = Groups.has(this, key, names[i]);
        final Glass gl = new Glass(this, true, null);
        final Runnable addGroup = new Runnable() { public void run() {
            PageView.ask(DossierAct.this, "New group", "e.g. family, climbing, work", "", android.text.InputType.TYPE_CLASS_TEXT, new PageView.Got() { public void on(String a) {
                String g = Groups.clean(a);
                if (!g.isEmpty()) { Groups.set(DossierAct.this, key, g, true); v.invalidate(); editGroups(); }
            } });
        } };
        if (names.length == 0) {
            gl.message("Groups \u00b7 " + d.name, "No groups yet.", new String[]{"Close", "New group"}, new Glass.Pick() {
                public void on(int w) { if (w == 1) addGroup.run(); }
            }).show();
            return;
        }
        android.widget.LinearLayout col = new android.widget.LinearLayout(this);
        col.setOrientation(android.widget.LinearLayout.VERTICAL);
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            final android.widget.LinearLayout[] rowRef = new android.widget.LinearLayout[1];
            rowRef[0] = gl.row(i, names[i], on[i] ? "[\u25a0]" : "[ ]", on[i]);
            rowRef[0].setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View vv) {
                on[idx] = !on[idx];
                Groups.set(DossierAct.this, key, names[idx], on[idx]);
                v.invalidate();
                android.widget.LinearLayout nr = gl.row(idx, names[idx], on[idx] ? "[\u25a0]" : "[ ]", on[idx]);
                rowRef[0].setBackground(nr.getBackground());
                for (int k = 0; k < rowRef[0].getChildCount() && k < nr.getChildCount(); k++) {
                    android.widget.TextView a = (android.widget.TextView) rowRef[0].getChildAt(k), b = (android.widget.TextView) nr.getChildAt(k);
                    a.setText(b.getText()); a.setTextColor(b.getCurrentTextColor());
                }
            } });
            col.addView(rowRef[0], new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        gl.sheet("Groups \u00b7 " + d.name, "GROUPS", col, new String[]{"New group", "Done"}, new Glass.Pick() {
            public void on(int w) { if (w == 0) addGroup.run(); }
        }).show();
    }

    void pattern(int k) {
        if (d == null) return;
        String[] keys = new String[d.nums.size()];
        for (int i = 0; i < keys.length; i++) keys[i] = People.numKey(d.nums.get(i));
        People.setPager(this, d.key, d.name, keys, k);
        People.play(this, k, d.name);
        v.invalidate();
    }

    final class V extends HudView {
        long t0 = -1;

        V(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT;
            hits.clear();
            text(c, "TN-HUD // SCAN \u25be", m, y, 11, acc, Paint.Align.LEFT, 0);
            text(c, "CONTACTS \u203a", W - m, y, 11, acc, Paint.Align.RIGHT, 0);                // the contacts to pick or search, in the dialler
            hits.add(new Object[]{new RectF(W - m - 120 * dp, y - 26 * dp, W, y + 14 * dp), new Runnable() { public void run() { contactList(); } }});
            People.Dossier x = d;
            if (x == null) {
                text(c, failed ? "NO DATA · contact not readable" : "SCANNING…", m, y + 40 * dp, 12, Metro.SUB, Paint.Align.LEFT, 0);
                return;
            }
            if (t0 < 0) t0 = android.os.SystemClock.uptimeMillis();
            float reveal = Metro.calm ? 1f : Math.min(1f, (android.os.SystemClock.uptimeMillis() - t0) / 650f);
            y += 20 * dp;
            // ---- photo and name
            float ph = 76 * dp;
            Metro.ncShape(path, m, y, m + ph, y + ph, ph * 0.22f, 2 * dp, ph * 0.3f);
            if (x.photo != null) {
                c.save(); c.clipPath(path);
                c.drawBitmap(x.photo, null, new RectF(m, y, m + ph, y + ph), q);
                c.restore();
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(acc); c.drawPath(path, q);
            } else Sigil.draw(c, new RectF(m, y, m + ph, y + ph), x.name, Metro.colourFor(x.name), dp);   // no photo: their sigil
            float nx = m + ph + 14 * dp, nw = W - nx - m;
            q.setTypeface(MetroShade.light); q.setTextSize(26 * dp);
            ArrayList<String> nm = wrap(x.name, nw, 2);
            float ny = y + 28 * dp;
            for (String s : nm) { text(c, s, nx, ny, 26, Metro.TEXT, Paint.Align.LEFT, 1); ny += 30 * dp; }
            boolean isVip = Vip.is(DossierAct.this, x.name);
            String tag = (x.starred ? "\u2605 FAV \u00b7 " : "\u2606 \u00b7 ") + (isVip ? "VIP \u00b7 " : "") + (x.primary != null ? x.primary : "NO NUMBER");
            float ty = Math.max(ny - 6 * dp, y + ph - 4 * dp);
            text(c, tag, nx, ty, 10, (x.starred || isVip) ? Metro.ACCENT : Metro.SUB, Paint.Align.LEFT, 0);
            hits.add(new Object[]{new RectF(nx - 8 * dp, ty - 22 * dp, nx + 54 * dp, ty + 10 * dp), new Runnable() { public void run() { star(); } }});
            text(c, isVip ? "\u2605 VIP" : "+ VIP", nx + 58 * dp, ty - 16 * dp, 8.5f, isVip ? HomeData.ORANGE : Metro.DIM, Paint.Align.LEFT, 0);
            hits.add(new Object[]{new RectF(nx + 54 * dp, ty - 34 * dp, nx + 114 * dp, ty - 8 * dp), new Runnable() { public void run() {
                boolean nowV = Vip.toggle(DossierAct.this, x.name);
                Metro.toast(DossierAct.this, nowV ? "Added VIP: " + x.name : "Removed VIP: " + x.name);
                v.invalidate();
            } }});
            text(c, "GHOST BRIEF", W - m - 96 * dp, ty, 9, SubAppChrome.nightTint(getContext(), HomeData.CYAN), Paint.Align.RIGHT, 0);
            hits.add(new Object[]{new RectF(W - m - 178 * dp, ty - 22 * dp, W - m - 92 * dp, ty + 10 * dp), new Runnable() { public void run() {
                start(AskAct.open(DossierAct.this, "text", "brief me on " + x.name));
            } }});
            text(c, "CALL NOTE", W - m, ty, 9, HomeData.GREEN, Paint.Align.RIGHT, 0);
            hits.add(new Object[]{new RectF(W - m - 88 * dp, ty - 22 * dp, W, ty + 10 * dp), new Runnable() { public void run() {
                PageView.ask(DossierAct.this, "Call note · " + x.name, "summary, follow-ups, next steps\u2026", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, new PageView.Got() {
                    public void on(String note) {
                        Bonds.Pick pk = new Bonds.Pick(); pk.key = x.key;
                        Bonds.markDone(DossierAct.this, pk);
                        String res = GhostSkills.appendGemmaFile(DossierAct.this, "Calls.md", "GHOST Call Notes", "**" + x.name + "** — " + note.trim());
                        Metro.toast(DossierAct.this, res);
                    }
                });
            } }});
            y += ph + 28 * dp;
            // ---- groups of their own: a tap to change them
            {
                float y0 = y - 16 * dp;
                java.util.ArrayList<String> gs = Groups.of(DossierAct.this, x.key);
                text(c, "GROUPS \u00b7 TAP TO CHANGE", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 20 * dp;
                q.setTypeface(MetroShade.semi); q.setTextSize(16 * dp);
                text(c, gs.isEmpty() ? "none \u00b7 add one" : android.text.TextUtils.join(" \u00b7 ", gs), m, y, 16, gs.isEmpty() ? Metro.SUB : Metro.TEXT, Paint.Align.LEFT, 1); y += 21 * dp;
                hits.add(new Object[]{new RectF(0, y0, W, y), new Runnable() { public void run() { editGroups(); } }});
                y += 14 * dp;
            }
            // ---- what to remember with them: a tap marks one done
            for (final String r : x.rems) {
                float y0 = y - 16 * dp;
                text(c, "REMEMBER \u00b7 TAP WHEN DONE", m, y, 10, acc, Paint.Align.LEFT, 0); y += 22 * dp;
                q.setTypeface(MetroShade.semi); q.setTextSize(17 * dp);
                for (String s : wrap(r, W - 2 * m, 3)) { text(c, s, m, y, 17, Metro.TEXT, Paint.Align.LEFT, 2); y += 22 * dp; }
                hits.add(new Object[]{new RectF(0, y0, W, y), new Runnable() { public void run() { remDone(r); } }});
                y += 12 * dp;
            }
            // ---- gift ideas from their messages: a tap removes one
            if (!x.gifts.isEmpty()) {
                text(c, "GIFT IDEAS \u00b7 FROM THEIR MESSAGES", m, y, 10, acc, Paint.Align.LEFT, 0); y += 22 * dp;
                for (int gi = x.gifts.size() - 1; gi >= 0; gi--) {
                    final String[] g = x.gifts.get(gi);
                    float y0 = y - 16 * dp;
                    q.setTypeface(MetroShade.semi); q.setTextSize(16 * dp);
                    for (String s : wrap(g[0], W - 2 * m - 80 * dp, 2)) { text(c, s, m, y, 16, Metro.TEXT, Paint.Align.LEFT, 2); y += 21 * dp; }
                    text(c, Gifts.said(g[1]).toUpperCase(Locale.UK), W - m, y0 + 16 * dp, 10, Metro.DIM, Paint.Align.RIGHT, 0);
                    hits.add(new Object[]{new RectF(0, y0, W, y), new Runnable() { public void run() { giftDone(g); } }});
                    y += 4 * dp;
                }
                y += 12 * dp;
            }
            // ---- the readout, fading in
            float top = y;
            for (String[] r : x.rows) {
                boolean hot = "1".equals(r[2]);
                if (!r[0].isEmpty()) { y += 6 * dp; text(c, r[0], m, y, 10, hot ? 0xFFF7768E : Metro.DIM, Paint.Align.LEFT, 0); y += 20 * dp; }
                q.setTypeface(MetroShade.semi); q.setTextSize(16 * dp);
                for (String s : wrap(r[1], W - 2 * m, 3)) { text(c, s, m, y, 16, hot ? Metro.TEXT : Metro.SUB, Paint.Align.LEFT, 2); y += 21 * dp; }
                y += 6 * dp;
            }
            // ---- channels: each one's share as a bar, then the weeks in touch
            if (!x.chan.isEmpty()) {
                y = section(c, "CHANNELS \u00b7 90 DAYS", y, W, m);
                for (String[] r : x.chan) {
                    text(c, r[0], m, y, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 19 * dp;
                    q.setTypeface(MetroShade.semi); q.setTextSize(15 * dp);
                    for (String s : wrap(r[1], W - 2 * m, 2)) { text(c, s, m, y, 15, Metro.TEXT, Paint.Align.LEFT, 2); y += 20 * dp; }
                    float f = 0; try { f = Float.parseFloat(r[2]); } catch (NumberFormatException ignored) { }
                    q.setStyle(Paint.Style.FILL); q.setColor(Metro.RULE); c.drawRect(m, y - 6 * dp, W - m, y - 2 * dp, q);
                    q.setColor(acc); c.drawRect(m, y - 6 * dp, m + Math.max(2 * dp, (W - 2 * m) * f), y - 2 * dp, q);
                    y += 14 * dp;
                }
            }
            int wmax = 0; for (int n : x.weeks) wmax = Math.max(wmax, n);
            if (wmax > 0) {
                y = section(c, "IN TOUCH \u00b7 12 WEEKS", y, W, m);
                float bw = (W - 2 * m) / 12f, bh = 44 * dp;
                for (int i = 0; i < 12; i++) {
                    float hgt = x.weeks[i] == 0 ? 2 * dp : Math.max(4 * dp, bh * x.weeks[i] / 7f);
                    q.setStyle(Paint.Style.FILL); q.setColor(x.weeks[i] == 0 ? Metro.LINE : i == 11 ? acc : (acc & 0xFFFFFF) | 0x99000000);
                    c.drawRect(m + i * bw + 2 * dp, y + bh - hgt, m + (i + 1) * bw - 2 * dp, y + bh, q);
                }
                y += bh + 16 * dp;
                text(c, "12 WEEKS AGO", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
                text(c, "THIS WEEK", W - m, y, 10, Metro.DIM, Paint.Align.RIGHT, 0);
                y += 8 * dp;
            }
            if (x.since != null && (!x.chan.isEmpty() || wmax > 0)) {
                y += 14 * dp;
                q.setTypeface(MetroShade.regular); q.setTextSize(12 * dp);
                for (String s : wrap("Calls from the call log; messages are the days they wrote to you, counted from " + x.since + " (TN-HUD sees notifications, not chats).", W - 2 * m, 3)) {
                    q.setColor(Metro.DIM); q.setTextAlign(Paint.Align.LEFT); c.drawText(s, m, y, q); y += 16 * dp;
                }
            }
            // ---- every contact detail; a tap calls, mails, maps or opens it
            if (!x.details.isEmpty()) {
                y = section(c, "DETAILS", y, W, m);
                for (final String[] r : x.details) {
                    float y0 = y - 14 * dp;
                    text(c, r[0], m, y, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 20 * dp;
                    q.setTypeface(MetroShade.semi); q.setTextSize(16 * dp);
                    for (String s : wrap(r[1], W - 2 * m, r[0].equals("NOTE") ? 4 : 2)) { text(c, s, m, y, 16, r[2].isEmpty() ? Metro.SUB : Metro.TEXT, Paint.Align.LEFT, 2); y += 21 * dp; }
                    if (!r[2].isEmpty()) hits.add(new Object[]{new RectF(0, y0, W, y), new Runnable() { public void run() { start(new Intent(Intent.ACTION_VIEW, Uri.parse(r[2]))); } }});
                    y += 8 * dp;
                }
            }
            // ---- your notes about them; a tap edits
            y = section(c, "NOTES", y, W, m);
            float n0 = y - 16 * dp;
            q.setTypeface(MetroShade.regular); q.setTextSize(15 * dp);
            for (String s : wrap(x.note.isEmpty() ? "Tap to add notes: what they like, names, sizes, what you lent them. Kept on this phone only." : x.note, W - 2 * m, 12)) {
                text(c, s, m, y, 15, x.note.isEmpty() ? Metro.DIM : Metro.TEXT, Paint.Align.LEFT, 2); y += 20 * dp;
            }
            hits.add(new Object[]{new RectF(0, n0, W, y), new Runnable() { public void run() { editNote(); } }});
            // ---- at the table (Guests): what they eat, allergies, dislikes, what you cooked for them; a tap edits
            y = section(c, "AT THE TABLE", y, W, m);
            float g0 = y - 16 * dp;
            int dt = Guests.diet(getContext(), x.key);
            String al = Guests.allergy(getContext(), x.key), dl = Guests.dislike(getContext(), x.key);
            q.setTypeface(MetroShade.regular); q.setTextSize(15 * dp);
            if (dt == 0 && al.isEmpty() && dl.isEmpty()) { text(c, "Tap to note what they eat: diet, allergies, dislikes. The dinner countdown checks dishes against it.", m, y, 13, Metro.DIM, Paint.Align.LEFT, 2); y += 20 * dp; }
            else {
                text(c, Guests.DIETS[dt], m, y, 15, Metro.TEXT, Paint.Align.LEFT, 2); y += 20 * dp;
                if (!al.isEmpty()) for (String s : wrap("Allergies: " + al, W - 2 * m, 3)) { text(c, s, m, y, 15, 0xFFFF7A93, Paint.Align.LEFT, 2); y += 20 * dp; }
                if (!dl.isEmpty()) for (String s : wrap("Doesn't like: " + dl, W - 2 * m, 3)) { text(c, s, m, y, 15, Metro.SUB, Paint.Align.LEFT, 2); y += 20 * dp; }
            }
            java.util.ArrayList<String[]> ck = Guests.cookedFor(getContext(), x.key);
            for (int k = 0; k < Math.min(3, ck.size()); k++) {
                text(c, "COOKED " + new java.text.SimpleDateFormat("d MMM yyyy", Locale.UK).format(new java.util.Date(Long.parseLong(ck.get(k)[0]))).toUpperCase(Locale.UK) + " · " + ck.get(k)[1],
                        m, y, 11, Metro.DIM, Paint.Align.LEFT, 0); y += 18 * dp;
            }
            hits.add(new Object[]{new RectF(0, g0, W, y), new Runnable() { public void run() { editTable(); } }});
            float bottom = y;
            if (reveal < 1f) {                                        // what was found fades in (no scan line)
                q.setStyle(Paint.Style.FILL); q.setColor(Math.round(255 * (1 - reveal)) << 24); c.drawRect(0, top, W, bottom + 2 * dp, q);
                postInvalidateOnAnimation();
            }
            // ---- the pager buzz
            y = section(c, "PAGER BUZZ", y, W, m) - 16 * dp;
            q.setTypeface(MetroShade.regular); q.setTextSize(13 * dp);
            for (String s : wrap("Their messages and calls also buzz in this pattern, after the phone's own buzz. Tap one to feel it.", W - 2 * m, 3)) {
                y += 18 * dp; q.setColor(Metro.SUB); q.setTextAlign(Paint.Align.LEFT); c.drawText(s, m, y, q);
            }
            y += 14 * dp;
            People.Person p = People.pagerOf(getContext(), x.key);
            int cur = p == null ? 0 : p.pattern;
            float cx = m, ch = 36 * dp;
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(11 * dp); q.setLetterSpacing(0.12f);
            int chip0 = hits.size();
            for (int k = 0; k < People.PATTERNS.length; k++) {
                String lab = k == 1 && People.morse(x.name) != null ? "Morse " + x.name.substring(0, 1).toUpperCase(Locale.getDefault()) + " " + People.morse(x.name).replace('.', '·').replace('-', '–') : People.PATTERNS[k];
                float w = q.measureText(lab.toUpperCase(Locale.getDefault())) + 28 * dp;
                if (cx + w > W - m) { cx = m; y += ch + 8 * dp; }
                RectF r = new RectF(cx, y, cx + w, y + ch);
                final int kk = k;
                hits.add(new Object[]{r, new Runnable() { public void run() { pattern(kk); } }});
                cx += w + 8 * dp;
            }
            q.setLetterSpacing(0);
            for (int k = 0; k < People.PATTERNS.length; k++) {
                RectF r = (RectF) hits.get(chip0 + k)[0];
                String lab = k == 1 && People.morse(x.name) != null ? "Morse " + x.name.substring(0, 1).toUpperCase(Locale.getDefault()) + " " + People.morse(x.name).replace('.', '·').replace('-', '–') : People.PATTERNS[k];
                plateFilled(c, r, k == cur, lab);
            }
            y += ch + 30 * dp;
            // ---- actions
            String[] acts = {"Call", "Text", "Edit"};
            Runnable[] run = {new Runnable() { public void run() { call(); } }, new Runnable() { public void run() { DossierAct.this.text(); } }, new Runnable() { public void run() { card(); } }};
            float bw = (W - 2 * m - 2 * 8 * dp) / 3, bh = 48 * dp;
            for (int i = 0; i < 3; i++) {
                if (i < 2 && x.primary == null) continue;
                RectF r = new RectF(m + i * (bw + 8 * dp), y, m + i * (bw + 8 * dp) + bw, y + bh);
                plateFilled(c, r, i == 0, acts[i]);
                hits.add(new Object[]{r, run[i]});
            }
            y += bh + 32 * dp;
            fitHeight(foldEnd(y));
        }

    }
}
