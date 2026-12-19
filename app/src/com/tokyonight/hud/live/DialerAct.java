package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * TN-HUD's phone app (when it is the default phone app; Settings › Apps, or Android's Default apps): Metro pivots
 * keypad · recent · contacts, in black. The keypad suggests contacts as you type (number or T9 name), recent shows the
 * call log, contacts lists everyone (favourites first; search by name or number): a tap opens their dossier, the plate
 * on the right calls. Also the app list's "Contacts" (an alias that opens on contacts) and what other apps get when
 * they ask to show the contacts list; a single contact opens as a dossier (DossierAct). Calls go through Telecom, so emergency numbers, Wi-Fi calling and
 * dual SIM work as the system sets them up.
 * Numbers from elsewhere: hold the number to paste a copied one (or copy it); a "paste number" row shows on the keypad
 * after you copy text; select text in any app › Dial, or Share › Dial, puts the number in it on the keypad.
 */
public class DialerAct extends Activity {
    static final int RC_CALL = 41;
    float dp;
    LinearLayout head;
    FrameLayout body;
    TextView number;
    LinearLayout sugg;
    String pending;
    int page;

    static boolean isDefault(Context c) {
        try { return c.getPackageName().equals(((TelecomManager) c.getSystemService(Context.TELECOM_SERVICE)).getDefaultDialerPackage()); } catch (Throwable t) { return false; }
    }

    /** RoleManager's request (API 29) for the phone role */
    static Intent roleIntent(Context c) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 29) throw new UnsupportedOperationException();
            return c.getSystemService(android.app.role.RoleManager.class).createRequestRoleIntent(android.app.role.RoleManager.ROLE_DIALER);
        } catch (Throwable t) { return new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, c.getPackageName()); }
    }

    void call(String num) {
        num = num == null ? "" : num.trim();
        if (num.isEmpty()) return;
        if (checkSelfPermission("android.permission.CALL_PHONE") != 0) { pending = num; requestPermissions(new String[]{"android.permission.CALL_PHONE"}, RC_CALL); return; }
        try { ((TelecomManager) getSystemService(Context.TELECOM_SERVICE)).placeCall(android.net.Uri.fromParts("tel", num, null), new Bundle()); if (number != null) number.setText(""); }   // placed: the keypad starts empty next time
        catch (SecurityException t) { needPermission("Phone", "place calls"); }
        catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_CALL, android.net.Uri.fromParts("tel", num, null))); if (number != null) number.setText(""); return; }   // the system's own way in
            catch (Throwable t2) { Metro.toast(this, "Couldn't place the call: " + callTrouble(t)); }
        }
    }

    /** why a call can't go out, in words: airplane mode, no SIM ready, else the system's own reason */
    String callTrouble(Throwable t) {
        try { if (android.provider.Settings.Global.getInt(getContentResolver(), android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 0) return "airplane mode is on"; } catch (Throwable ignored) { }
        try {
            int st = ((android.telephony.TelephonyManager) getSystemService(TELEPHONY_SERVICE)).getSimState();
            if (st == android.telephony.TelephonyManager.SIM_STATE_ABSENT) return "no SIM in the phone";
            if (st == android.telephony.TelephonyManager.SIM_STATE_PIN_REQUIRED || st == android.telephony.TelephonyManager.SIM_STATE_PUK_REQUIRED) return "the SIM is locked (enter its PIN)";
        } catch (Throwable ignored) { }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    /** a permission TN-HUD was refused: say which and why, and open its settings page to allow it */
    void needPermission(String which, String why) {
        Metro.toast(this, "TN-HUD needs the " + which + " permission to " + why + ": allow it on the page that opens");
        try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null))); } catch (Throwable ignored) { }
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] g) {
        if (rc == RC_CALL && g.length > 0 && g[0] == 0 && pending != null) call(pending);
        else if (rc == RC_CALL && pending != null) {             // refused: say so, instead of nothing happening
            if (!shouldShowRequestPermissionRationale("android.permission.CALL_PHONE")) needPermission("Phone", "place calls");
            else Metro.toast(this, "No call: TN-HUD needs the Phone permission to place it");
        }
        pending = null;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        MetroShade.fonts(this);
        Metro.loadAccent(Prefs.of(this));
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        SubAppChrome.pad(root, 16, 8, 16, 8);
        root.addView(SubAppChrome.header(this, "DIALLER", HomeData.GREEN, null));
        head = new LinearLayout(this);                               // one title: the page you're on (swipe or tap tabs)
        head.setOrientation(LinearLayout.VERTICAL);
        title = tv("", Metro.TITLE, Metro.TEXT, MetroShade.light); title.setSingleLine(true); Metro.shrinkable(title);
        title.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { go((page + 1) % 3, 1); } });
        head.addView(title);
        tabSlot = new LinearLayout(this);
        tabSlot.setOrientation(LinearLayout.HORIZONTAL);
        tabSlot.setPadding(0, px(6), 0, px(6));
        head.addView(tabSlot);
        root.addView(head);
        rootView = root;
        body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        String pre = null;
        Intent i = getIntent();
        if (i != null && i.getData() != null && "tel".equals(i.getData().getScheme())) pre = i.getData().getSchemeSpecificPart();
        else if (fromText(i) != null) pre = fromText(i);
        if (i != null && i.getStringExtra("group") != null) grp = i.getStringExtra("group");           // a nudge: the contacts of that group
        show(i != null && "recent".equals(i.getStringExtra("tab")) ? 1 : asContacts(i) ? 2 : 0);   // a missed call: the recent calls; "Contacts": the contacts
        if (pre != null) number.setText(pre);
    }

    /** opened again while it is already up (a missed call from the panel, say): the tab it asks for */
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (i.getStringExtra("group") != null) grp = i.getStringExtra("group");
        if ("recent".equals(i.getStringExtra("tab"))) show(1);
        else if (asContacts(i)) show(2);
        else if (i.getData() != null && "tel".equals(i.getData().getScheme())) { show(0); number.setText(i.getData().getSchemeSpecificPart()); }
        else if (fromText(i) != null) { show(0); number.setText(fromText(i)); }
    }

    /** the number in text handed over (select text › Dial, or Share › Dial), or null */
    static String fromText(Intent i) {
        if (i == null) return null;
        CharSequence t = null;
        if ("android.intent.action.PROCESS_TEXT".equals(i.getAction())) t = i.getCharSequenceExtra("android.intent.extra.PROCESS_TEXT");
        else if (Intent.ACTION_SEND.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        return t == null ? null : extract(t);
    }

    static final java.util.regex.Pattern PHONE = java.util.regex.Pattern.compile("(?:\\+|00)?\\(?[0-9][0-9 ()./\\-\u00a0]{3,}[0-9]");

    /** the first phone number in a piece of text (5 to 17 digits, spaces, dots, dashes, slashes and brackets allowed),
     *  as digits with a leading + kept; null when there is none */
    static String extract(CharSequence text) {
        if (text == null) return null;
        java.util.regex.Matcher m = PHONE.matcher(text);
        while (m.find()) {
            String g = m.group().trim();
            if (g.startsWith("+") || g.startsWith("00")) g = g.replaceAll("\\(\\s*0\\s*\\)", "");   // "+49 (0)171": the (0) is dialled only at home
            String d = g.replaceAll("[^0-9]", "");
            if (d.length() < 5 || d.length() > 17) continue;
            return (g.startsWith("+") ? "+" : "") + d;
        }
        return null;
    }

    /** the clipboard's number; reading it is what makes Android show its "pasted" notice, so only on a tap */
    String clipNumber() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            android.content.ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return null;
            return extract(cd.getItemAt(0).coerceToText(this));
        } catch (Throwable t) { return null; }
    }

    /** text copied in the last 10 minutes (from the clip's description only, which reads nothing) */
    boolean freshClip() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            android.content.ClipDescription d = cm.getPrimaryClipDescription();
            if (d == null || !(d.hasMimeType("text/*"))) return false;
            long at = d.getTimestamp();
            return at > 0 && android.os.SystemClock.elapsedRealtime() - at < 600000L;   // the timestamp is elapsed time since boot
        } catch (Throwable t) { return false; }
    }

    void paste() {
        String n = clipNumber();
        if (n == null) { Metro.toast(this, "No phone number on the clipboard"); return; }
        show(0); number.setText(n);
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f && page == 0 && number != null && number.length() == 0) suggest("");   // the paste row, once something was copied
    }

    int px(float v) { return Math.round(v * dp); }

    /** opened as the contacts app (the app list's Contacts, or another app asking to show the contacts) */
    static boolean asContacts(Intent i) {
        if (i == null) return false;
        if ("contacts".equals(i.getStringExtra("tab"))) return true;
        if (i.getComponent() != null && i.getComponent().getClassName().endsWith(".Contacts")) return true;
        return Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null && "com.android.contacts".equals(i.getData().getAuthority());
    }

    /** a contact's dossier (People): what tapping a contact does here */
    void dossier(long id) {
        if (checkSelfPermission("android.permission.READ_CONTACTS") != 0) { needPermission("Contacts", "show a contact"); return; }
        android.net.Uri u = null;
        try { u = ContactsContract.Contacts.getLookupUri(getContentResolver(), android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)); } catch (Throwable ignored) { }
        if (u == null) { Metro.toast(this, "That contact no longer exists (deleted or merged)"); show(page); return; }
        try { People.open(this, u); }
        catch (Throwable t) { Metro.toast(this, "Couldn't open that contact: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage())); }
    }

    TextView tv(String s, float sp, int col, android.graphics.Typeface tf) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(col); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTypeface(tf); t.setIncludeFontPadding(false);
        return t;
    }

    static final String[] NAMES = {"keypad", "recent", "contacts"};
    static final String[] TAB_LABELS = {"KEYPAD", "RECENT", "CONTACTS"};
    TextView title; View rootView; LinearLayout tabSlot;

    PageSwipe sw;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (sw == null) sw = new PageSwipe(this, new PageSwipe.Pages() {
            public int page() { return page; } public int count() { return 3; } public void go(int p, int d) { DialerAct.this.go(p, d); } });
        return sw.onTouch(e, rootView) || super.dispatchTouchEvent(e);
    }

    void go(int pg, int dir) { if (pg != page) { show(pg); PageSwipe.change(title, NAMES[pg], body, dir, dp); } }

    void show(int pg) {
        page = pg;
        openedAt = android.os.SystemClock.uptimeMillis(); decN = 0;
        if (title != null && !NAMES[pg].contentEquals(title.getText())) Metro.decode(title, NAMES[pg], 0);
        if (tabSlot != null) {
            tabSlot.removeAllViews();
            tabSlot.addView(SubAppChrome.tabStrip(this, TAB_LABELS, pg, HomeData.GREEN, new SubAppChrome.TabPick() {
                public void on(int idx) { go(idx, idx > page ? 1 : -1); }
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        body.removeAllViews();
        if (pg == 0) keypad(); else if (pg == 1) recent(); else contacts("");
    }

    // ---- keypad
    void keypad() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.BOTTOM);
        sugg = new LinearLayout(this);
        sugg.setOrientation(LinearLayout.VERTICAL);
        col.addView(sugg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        number = tv("", 40, Metro.TEXT, MetroShade.light);
        number.setFontFeatureSettings("tnum");
        number.setGravity(Gravity.CENTER);
        number.setHint("enter a number");
        number.setHintTextColor(Metro.LINE);
        number.setSingleLine(true); Metro.shrinkable(number);
        number.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { suggest(e.toString()); }
        });
        number.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {   // hold: paste a copied number, else copy this one
            v.performHapticFeedback(0);
            String n = clipNumber();
            if (n != null && !n.equals(number.getText().toString())) { number.setText(n); return true; }
            if (number.length() > 0) {
                ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("number", number.getText()));
                Metro.toast(DialerAct.this, "Number copied");
            } else Metro.toast(DialerAct.this, "No phone number on the clipboard");
            return true;
        } });
        col.addView(number, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(64)));
        String[][] K = {{"1", ""}, {"2", "ABC"}, {"3", "DEF"}, {"4", "GHI"}, {"5", "JKL"}, {"6", "MNO"}, {"7", "PQRS"}, {"8", "TUV"}, {"9", "WXYZ"}, {"*", ""}, {"0", "+"}, {"#", ""}};
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 3; c++) {
                final String[] k = K[r * 3 + c];
                LinearLayout key = new LinearLayout(this);
                key.setOrientation(LinearLayout.VERTICAL);
                key.setGravity(Gravity.CENTER);
                key.setBackground(new Metro.Cut(Metro.TILE_BG, px(10), 0));
                TextView dg = tv(k[0], 30, Metro.TEXT, MetroShade.light);
                dg.setGravity(Gravity.CENTER);
                key.addView(dg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (!k[1].isEmpty()) {
                    TextView lt = tv(k[1], 10f, Metro.DIM, MetroShade.mono(this));
                    lt.setGravity(Gravity.CENTER);
                    key.addView(lt, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                key.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); number.append(k[0]); } });
                if (k[0].equals("0")) key.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { number.append("+"); return true; } });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(64), 1f);
                lp.setMargins(px(4), px(4), px(4), px(4));
                row.addView(key, lp);
            }
            col.addView(row);
        }
        LinearLayout act = new LinearLayout(this);
        act.setGravity(Gravity.CENTER_VERTICAL);
        TextView callB = tv("CALL", 24, 0xFF000000, MetroShade.semi);
        callB.setGravity(Gravity.CENTER);
        callB.setBackground(new Metro.Cut(Metro.GREEN, px(14), 0));
        callB.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { call(number.getText().toString()); } });
        TextView del = tv("⌫", 26, Metro.TEXT, MetroShade.light);
        del.setGravity(Gravity.CENTER);
        del.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { CharSequence s = number.getText(); if (s.length() > 0) number.setText(s.subSequence(0, s.length() - 1)); } });
        del.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { number.setText(""); return true; } });
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, px(64), 3f); cl.setMargins(px(4), px(10), px(4), px(4));
        act.addView(callB, cl);
        act.addView(del, new LinearLayout.LayoutParams(0, px(64), 1f));
        col.addView(act);
        body.addView(col);
        suggest("");
    }

    static String t9(String name) {
        String m = "22233344455566677778889999";
        StringBuilder b = new StringBuilder();
        for (char ch : name.toLowerCase(Locale.ROOT).toCharArray()) if (ch >= 'a' && ch <= 'z') b.append(m.charAt(ch - 'a')); else if (ch == ' ') b.append(' ');
        return b.toString();
    }

    void suggest(String q) {
        if (sugg == null) return;
        sugg.removeAllViews();
        String digits = q.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {                                      // nothing typed: no people (they show for what you type; recents has its own page), only a copied number
            if (freshClip()) sugg.addView(actionRow("\u2398", "paste number", "FROM WHAT YOU COPIED \u00b7 TAP TO PUT IT ON THE KEYPAD", new View.OnClickListener() { public void onClick(View v) { paste(); } }));
            return;
        }
        if (digits.length() < 2 || checkSelfPermission("android.permission.READ_CONTACTS") != 0) return;
        int n = 0;
        Cursor c = null;
        try {
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null,
                    ContactsContract.CommonDataKinds.Phone.TIMES_CONTACTED + " DESC");
            while (c != null && c.moveToNext() && n < 4) {
                String nm = c.getString(0), num = c.getString(1);
                if (nm == null || num == null) continue;
                String nd = num.replaceAll("[^0-9]", ""), t = t9(nm);
                boolean hit = nd.contains(digits) || t.startsWith(digits) || t.contains(" " + digits);
                if (!hit) continue;
                sugg.addView(row(nm, "MATCH \u00b7 " + num, Metro.ACCENT, num), 0);
                n++;
            }
        } catch (Throwable ignored) { } finally { if (c != null) c.close(); }
        if (digits.length() >= 3 && n == 0) {                       // a number nobody has: offer to save it
            final String typed = q.trim();
            sugg.addView(actionRow("+", "save number", "NEW CONTACT OR ADD TO ONE \u00b7 " + typed, new View.OnClickListener() { public void onClick(View v) { addNumber(typed); } }));
        }
    }

    /** a list row: name, mono sub line; tap calls */
    long openedAt; int decN;

    View row(String name, String sub, int subCol, final String num) { return row(name, sub, subCol, num, null); }

    View row(String name, String sub, int subCol, final String num, final View.OnClickListener tap) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(7), 0, px(7));
        TextView sq = tv(Metro.sym(name), 15, 0xFF000000, MetroShade.semi);
        sq.setGravity(Gravity.CENTER);
        int col = Metro.colourFor(name);
        if (Sigil.named(name)) { sq.setText(""); sq.setBackground(new Sigil.D(name, col, dp)); }   // a person: their sigil
        else if (Metro.outline(this)) { sq.setBackground(new Metro.Cut(col, px(9), Math.max(1, px(1.5f)))); sq.setTextColor(col); }
        else { sq.setBackground(new Metro.Cut(col, px(9), 0)); sq.setTextColor(MetroIcons.on(col)); }
        r.addView(sq, new LinearLayout.LayoutParams(px(44), px(44)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(px(12), 0, 0, 0);
        TextView nm = tv("", 22, Metro.TEXT, MetroShade.light);
        nm.setSingleLine(true); Metro.shrinkable(nm); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String low = name.toLowerCase(Locale.getDefault());
        if (android.os.SystemClock.uptimeMillis() - openedAt < 600 && decN < 14) Metro.decode(nm, low, decN++ * 30L); else nm.setText(low);
        tx.addView(nm);
        TextView s = tv(sub, 10, subCol, MetroShade.mono(this));
        s.setPadding(0, px(4), 0, 0);
        s.setSingleLine(true); Metro.shrinkable(s); s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(s);
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (num != null && !num.trim().isEmpty()) {
            TextView wa = tv("WA", 10, HomeData.GREEN, MetroShade.mono(this));
            wa.setPadding(px(10), px(8), px(6), px(8));
            wa.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                v.performHapticFeedback(1);
                Metro.toast(DialerAct.this, Integrations.chatJump(DialerAct.this, true, num));
            } });
            r.addView(wa);
        }
        final String nm0 = name;
        r.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { v.performHapticFeedback(0); rowMenu(nm0, num); return true; } });
        if (tap != null) { r.setOnClickListener(tap); return r; }
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); call(num); } });
        return r;
    }

    // ---- adding and editing contacts: handed to the system's contacts editor (Samsung Contacts), which owns the
    //      accounts and sync; TN-HUD only reads contacts, so it needs no WRITE_CONTACTS

    /** the contact a number belongs to, or -1 */
    long contactOf(String num) { return People.idOf(this, num); }

    void editContact(long id) {
        Intent i = new Intent(Intent.ACTION_EDIT, android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id));
        i.putExtra("finishActivityOnSaveCompleted", true);           // back to TN-HUD after saving
        launch(i);
    }

    /** a new contact; num and name may be null */
    void newContact(String num, String name) {
        Intent i = new Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI);
        if (num != null && !num.isEmpty()) i.putExtra(ContactsContract.Intents.Insert.PHONE, num);
        if (name != null && !name.isEmpty()) i.putExtra(ContactsContract.Intents.Insert.NAME, name);
        i.putExtra("finishActivityOnSaveCompleted", true);
        launch(i);
    }

    /** a number to a new contact or to one that exists (the editor asks which) */
    void addNumber(String num) {
        Intent i = new Intent(Intent.ACTION_INSERT_OR_EDIT).setType(ContactsContract.Contacts.CONTENT_ITEM_TYPE);
        i.putExtra(ContactsContract.Intents.Insert.PHONE, num);
        i.putExtra("finishActivityOnSaveCompleted", true);
        launch(i);
    }

    void launch(Intent i) {
        try { startActivity(i); } catch (Throwable t) { Metro.toast(this, "No contacts app to edit with"); }
    }

    /** hold a row: edit the contact (or save the number), message, copy */
    void rowMenu(final String name, final String num) {
        final long id = contactOf(num);
        ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (id >= 0) {
            items.add("dossier"); acts.add(new Runnable() { public void run() { dossier(id); } });
            items.add("edit contact"); acts.add(new Runnable() { public void run() { editContact(id); } });
        }
        else if (num != null && !num.isEmpty()) {
            items.add("new contact"); acts.add(new Runnable() { public void run() { newContact(num, null); } });
            items.add("add to a contact"); acts.add(new Runnable() { public void run() { addNumber(num); } });
        }
        if (num != null && !num.isEmpty()) {
            items.add("message"); acts.add(new Runnable() { public void run() { launch(new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + num))); } });
            items.add("copy number"); acts.add(new Runnable() { public void run() {
                ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("number", num));
                Metro.toast(DialerAct.this, "Number copied"); } });
        }
        if (items.isEmpty()) return;
        new Glass(this, true, null).list(name, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    /** an action row (a hairline square with a glyph): "+ new contact", "+ save number" */
    View actionRow(String glyph, String label, String sub, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(7), 0, px(7));
        TextView sq = tv(glyph, 20, Metro.ACCENT, MetroShade.semi);
        sq.setGravity(Gravity.CENTER);
        sq.setBackground(new Metro.Cut(Metro.LINE, px(9), Math.max(1, px(1))));
        r.addView(sq, new LinearLayout.LayoutParams(px(44), px(44)));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(px(12), 0, 0, 0);
        tx.addView(tv(label, 20, Metro.TEXT, MetroShade.light));
        TextView s = tv(sub, 10, Metro.DIM, MetroShade.mono(this));
        s.setPadding(0, px(3), 0, 0);
        tx.addView(s);
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setOnClickListener(l);
        return r;
    }

    /** a letter as a hex chip, like the app list */
    View chip(String letter) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(14), 0, px(4));
        TextView t = tv(letter.toLowerCase(Locale.getDefault()), 20, Metro.ACCENT, MetroShade.condM);
        t.setGravity(Gravity.CENTER);
        t.setBackground(new Metro.Hex(Metro.accent(0x1A), Metro.ACCENT, px(2), 0.5f));
        r.addView(t, new LinearLayout.LayoutParams(px(44), px(32)));
        View rule = new View(this); rule.setBackgroundColor(Metro.RULE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.max(1, px(1)), 1f); lp.leftMargin = px(10);
        r.addView(rule, lp);
        return r;
    }

    /** a contact with several numbers: which one */
    void pick(String name, final ArrayList<String[]> L) {
        String[] rows = new String[L.size()];
        for (int i = 0; i < rows.length; i++) rows[i] = L.get(i)[0] + "  " + L.get(i)[1];
        new Glass(this, true, null).list(name, rows, -1, new Glass.Pick() { public void on(int w) { call(L.get(w)[1]); } }).show();
    }

    // ---- recent
    void recent() {
        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list);
        body.addView(sv);
        if (checkSelfPermission("android.permission.READ_CALL_LOG") != 0) { requestPermissions(new String[]{"android.permission.READ_CALL_LOG"}, 42); return; }
        lastCalls(list, 120);
    }

    /** the call log, newest first; runs of calls with the same number fold into one row with a count */
    void lastCalls(LinearLayout list, int max) {
        if (checkSelfPermission("android.permission.READ_CALL_LOG") != 0) return;
        Cursor c = null;
        try {
            c = getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION},
                    null, null, CallLog.Calls.DATE + " DESC");
            int n = 0; String prev = null; int run = 0; TextView prevSub = null; String prevText = null;
            while (c != null && c.moveToNext() && n < max) {
                String num = c.getString(0), nm = c.getString(1);
                String key = num == null ? "" : num.replaceAll("[^0-9+]", "");
                if (key.equals(prev) && prevSub != null) { run++; prevSub.setText(prevText + "  \u00d7" + (run + 1)); continue; }
                prev = key; run = 0;
                int type = c.getInt(2); long date = c.getLong(3), dur = c.getLong(4);
                String kind = type == CallLog.Calls.INCOMING_TYPE ? "IN" : type == CallLog.Calls.OUTGOING_TYPE ? "OUT" : type == CallLog.Calls.MISSED_TYPE ? "MISSED" : type == 5 /* REJECTED_TYPE */ ? "REJECTED" : "CALL";
                int kc = type == CallLog.Calls.MISSED_TYPE || type == 5 /* REJECTED_TYPE */ ? Metro.RED : type == CallLog.Calls.OUTGOING_TYPE ? Metro.ACCENT : Metro.GREEN;
                String when = android.text.format.DateUtils.getRelativeTimeSpanString(date, System.currentTimeMillis(), 60000).toString().toUpperCase(Locale.getDefault());
                String sub = kind + " · " + when + (dur > 0 ? " · " + (dur / 60) + ":" + String.format(Locale.US, "%02d", dur % 60) : "") + (nm != null && !nm.isEmpty() ? " · " + num : "");
                View rv = row(nm != null && !nm.isEmpty() ? nm : num == null || num.isEmpty() ? "private number" : num, sub, kc, num);
                list.addView(rv);
                prevSub = (TextView) ((LinearLayout) ((LinearLayout) rv).getChildAt(1)).getChildAt(1); prevText = sub;
                n++;
            }
        } catch (Throwable ignored) { } finally { if (c != null) c.close(); }
    }

    @Override protected void onResume() {
        super.onResume();
        if (page == 1) show(1);
        else if (page == 2 && gBar != null && gBar.getParent() != null) { groupBar(); if (gList != null && gField != null) fillContacts(gList, gField.getText().toString().trim()); }   // groups changed in a dossier
    }

    // ---- contacts
    int sort;                                                       // the contacts tab's order: 0 A-Z, 1 most recently in touch, 2 most overdue
    boolean noNum;                                                  // only contacts with no number
    LinearLayout sBar;
    String grp;                                                     // the group the contacts tab is filtered to (Groups), or null for everyone
    LinearLayout gBar, gList; EditText gField;                      // the tab's group chips, list and search box, to refresh on return

    /** the group chips under the search box: ALL and each group; hidden while no group exists */
    void groupBar() {
        if (gBar == null) return;
        gBar.removeAllViews();
        ArrayList<String> gs = Groups.all(this);
        if (grp != null && !gs.contains(grp)) grp = null;
        ((View) gBar.getParent()).setVisibility(gs.isEmpty() ? View.GONE : View.VISIBLE);
        groupChip("ALL", null);
        for (String g : gs) groupChip(g.toUpperCase(Locale.getDefault()), g);
    }

    void groupChip(String label, final String g) {
        chip(gBar, label, g == null ? grp == null : g.equals(grp), new Runnable() { public void run() { grp = g; groupBar(); refill(); } });
    }

    /** the sort chips: A-Z, RECENT (most recently in touch), OVERDUE (past their usual rhythm first), NO NUMBER */
    void sortBar() {
        if (sBar == null) return;
        sBar.removeAllViews();
        chip(sBar, "A\u2013Z", sort == 0, new Runnable() { public void run() { sort = 0; sortBar(); refill(); } });
        chip(sBar, "RECENT", sort == 1, new Runnable() { public void run() { sort = 1; sortBar(); refill(); } });
        chip(sBar, "OVERDUE", sort == 2, new Runnable() { public void run() { sort = 2; sortBar(); refill(); } });
        chip(sBar, "NO NUMBER", noNum, new Runnable() { public void run() { noNum = !noNum; sortBar(); refill(); } });
    }

    void refill() { if (gList != null && gField != null) fillContacts(gList, gField.getText().toString().trim()); }

    void chip(LinearLayout bar, String label, boolean sel, final Runnable tap) {
        TextView t = tv(label, 11, sel ? Metro.ACCENT : Metro.DIM, MetroShade.mono(this));
        t.setGravity(Gravity.CENTER);
        t.setBackground(new Metro.Cut(sel ? Metro.ACCENT : Metro.LINE, px(9), Math.max(1, px(1))));
        t.setPadding(px(12), px(4), px(12), px(4));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tap.run(); } });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(32)); lp.rightMargin = px(8); lp.topMargin = px(8);
        bar.addView(t, lp);
    }

    void contacts(String q0) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout fWrap = new LinearLayout(this);
        fWrap.setOrientation(LinearLayout.HORIZONTAL);
        fWrap.setGravity(Gravity.CENTER_VERTICAL);
        boolean ol = Metro.outline(this);                           // outline look: black box with a line edge, like the app list
        GradientDrawable bg = new GradientDrawable(); bg.setColor(ol ? 0xFF000000 : Metro.TEXT); if (ol) bg.setStroke(Math.max(1, px(1)), Metro.LINE);
        fWrap.setBackground(bg);
        final EditText f = new EditText(this);
        f.setHint("search contacts"); f.setTextColor(ol ? Metro.TEXT : 0xFF000000); f.setHintTextColor(ol ? Metro.DIM : 0xFF565F89); f.setSingleLine(true); Metro.shrinkable(f);
        f.setTypeface(MetroShade.regular); f.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        f.setBackground(null); f.setPadding(px(12), px(10), px(6), px(10));
        fWrap.addView(f, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView fClr = new TextView(this);
        fClr.setText("\u00d7"); fClr.setTextColor(ol ? Metro.DIM : 0xFF565F89); fClr.setTypeface(MetroShade.mono(this));
        fClr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18); fClr.setGravity(Gravity.CENTER);
        fClr.setPadding(px(10), px(8), px(12), px(8)); fClr.setVisibility(View.GONE);
        fClr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { f.setText(""); f.requestFocus(); } });
        fWrap.addView(fClr);
        col.addView(fWrap);
        android.widget.HorizontalScrollView gs = new android.widget.HorizontalScrollView(this);
        gs.setHorizontalScrollBarEnabled(false);
        gBar = new LinearLayout(this); gBar.setOrientation(LinearLayout.HORIZONTAL);
        gs.addView(gBar);
        col.addView(gs);
        android.widget.HorizontalScrollView ss = new android.widget.HorizontalScrollView(this);
        ss.setHorizontalScrollBarEnabled(false);
        sBar = new LinearLayout(this); sBar.setOrientation(LinearLayout.HORIZONTAL);
        ss.addView(sBar);
        col.addView(ss);
        sortBar();
        ScrollView sv = new ScrollView(this);
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        gList = list; gField = f;
        groupBar();
        sv.addView(list);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        body.addView(col);
        f.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { fClr.setVisibility(e != null && e.length() > 0 ? View.VISIBLE : View.GONE); fillContacts(list, e.toString().trim()); }
        });
        fillContacts(list, q0);
    }

    void fillContacts(LinearLayout list, String q) {
        list.removeAllViews();
        if (checkSelfPermission("android.permission.READ_CONTACTS") != 0) { requestPermissions(new String[]{"android.permission.READ_CONTACTS"}, 43); return; }
        Cursor c = null;
        java.util.LinkedHashMap<Long, String[]> people = new java.util.LinkedHashMap<Long, String[]>();   // id -> {name, starred}
        java.util.HashMap<Long, ArrayList<String[]>> nums = new java.util.HashMap<Long, ArrayList<String[]>>();
        try {                                                           // the numbers: every contact's, and which match a typed number
            java.util.HashSet<Long> byNum = new java.util.HashSet<Long>();
            c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.LABEL}, null, null, null);
            String qd = q.replaceAll("[^0-9+]", "");
            while (c != null && c.moveToNext()) {
                String num = c.getString(1);
                if (num == null) continue;
                long id = c.getLong(0);
                ArrayList<String[]> L = nums.get(id);
                if (L == null) { L = new ArrayList<String[]>(); nums.put(id, L); }
                String flat = num.replaceAll("[^0-9+]", "");
                boolean dup = false; for (String[] x : L) if (x[2].equals(flat) || x[2].endsWith(flat) || flat.endsWith(x[2])) dup = true;   // the same number written twice
                if (!dup) L.add(new String[]{ContactsContract.CommonDataKinds.Phone.getTypeLabel(getResources(), c.getInt(2), c.getString(3)).toString().toUpperCase(Locale.getDefault()), num, flat});
                if (qd.length() >= 3 && flat.contains(qd)) byNum.add(id);
            }
            if (c != null) c.close();
            c = getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.STARRED, ContactsContract.Contacts.LOOKUP_KEY},
                    null, null, ContactsContract.Contacts.DISPLAY_NAME + " COLLATE NOCASE ASC");
            String ql = q.toLowerCase(Locale.getDefault());
            while (c != null && c.moveToNext() && people.size() < 2000) {
                String nm = c.getString(1);
                if (nm == null || nm.trim().isEmpty()) continue;
                long id = c.getLong(0);
                if (grp != null && !Groups.has(this, c.getString(3), grp)) continue;
                if (!q.isEmpty() && !nm.toLowerCase(Locale.getDefault()).contains(ql) && !byNum.contains(id)) continue;
                people.put(id, new String[]{nm, c.getInt(2) == 1 ? "1" : ""});
            }
        } catch (Throwable ignored) { } finally { if (c != null) c.close(); }
        final java.util.ArrayList<Long> order = new java.util.ArrayList<Long>();       // the people, in the chosen order
        for (Long id : people.keySet()) if (!noNum || nums.get(id) == null || nums.get(id).isEmpty()) order.add(id);
        final java.util.HashMap<Long, int[]> tch;
        if (sort != 0) {
            java.util.HashMap<Long, ArrayList<String>> byId = new java.util.HashMap<Long, ArrayList<String>>();
            java.util.HashMap<Long, String> nameById = new java.util.HashMap<Long, String>();
            for (Long id : order) {
                nameById.put(id, people.get(id)[0]);
                ArrayList<String> ns = new ArrayList<String>();
                if (nums.get(id) != null) for (String[] n : nums.get(id)) ns.add(n[1]);
                byId.put(id, ns);
            }
            tch = People.touch(this, byId, nameById);
            final int mode = sort;
            java.util.Collections.sort(order, new java.util.Comparator<Long>() { public int compare(Long a, Long b) {
                int[] x = tch.get(a), y = tch.get(b);
                if (x == null || y == null) return x == y ? 0 : x == null ? 1 : -1;                 // no trace: last
                if (mode == 1) return Integer.compare(x[2], y[2]);
                boolean ox = People.overdue(x), oy = People.overdue(y);
                if (ox != oy) return ox ? -1 : 1;
                return ox ? Float.compare(y[2] / (float) y[1], x[2] / (float) x[1]) : Integer.compare(x[2], y[2]);
            } });
        } else tch = null;
        final String q1 = q;
        boolean digitsOnly = q.matches("[0-9+ ()-]+");
        list.addView(actionRow("+", "new contact", q.isEmpty() ? "TAP A CONTACT FOR THEIR DOSSIER \u00b7 HOLD TO EDIT" : (digitsOnly ? "NUMBER " : "NAME ") + q,
                new View.OnClickListener() { public void onClick(View v) { newContact(q1.matches("[0-9+ ()-]+") ? q1 : null, q1.matches("[0-9+ ()-]+") || q1.isEmpty() ? null : q1); } }), 0);
        if (q.isEmpty() && sort == 0) {                               // favourites first
            boolean any = false;
            for (Long id : order) {
                if (!"1".equals(people.get(id)[1])) continue;
                if (!any) { list.addView(chip("\u2605")); any = true; }
                list.addView(contactRow(id, people.get(id)[0], nums.get(id)));
            }
        }
        String letter = null;
        for (Long id : order) {
            String nm = people.get(id)[0];
            String first = nm.substring(0, 1).toUpperCase(Locale.getDefault());
            if (!Character.isLetter(first.charAt(0))) first = "#";
            if (q.isEmpty() && sort == 0 && !first.equals(letter)) { letter = first; list.addView(chip(first)); }
            View row = contactRow(id, nm, nums.get(id));
            if (tch != null && row instanceof LinearLayout) {                       // recent and overdue: how long ago, in the row
                int[] t = tch.get(id);
                if (t != null) addAge((LinearLayout) row, t);
            }
            list.addView(row);
        }
    }

    /** "3 d" at the end of a contact's name line (red when overdue) */
    void addAge(LinearLayout row, int[] t) {
        TextView a = tv(t[2] == 0 ? "TODAY" : t[2] < 14 ? t[2] + " D" : t[2] < 60 ? t[2] / 7 + " W" : t[2] / 30 + " MO", 10f, People.overdue(t) ? 0xFFF7768E : Metro.DIM, MetroShade.mono(this));
        a.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.leftMargin = px(8);
        row.addView(a, 1, lp);
    }

    /** a contact: tap for the dossier, the plate on the right calls (or asks which number), hold for the menu */
    View contactRow(final long id, final String nm, final ArrayList<String[]> L) {
        boolean has = L != null && !L.isEmpty();
        String sub = has ? L.get(0)[0] + " \u00b7 " + L.get(0)[1] + (L.size() > 1 ? "  \u00b7 +" + (L.size() - 1) + " MORE" : "") : "NO NUMBER";
        LinearLayout r = (LinearLayout) row(nm, sub, Metro.DIM, has ? L.get(0)[1] : null, new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); dossier(id); } });
        if (has) {
            TextView cb = tv("CALL", 10f, Metro.ACCENT, MetroShade.mono(this));   // text, not a ☎ that One UI draws as an emoji
            cb.setGravity(Gravity.CENTER);
            cb.setBackground(new Metro.Cut(Metro.LINE, px(9), Math.max(1, px(1))));
            cb.setContentDescription("Call " + nm);
            cb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); if (L.size() == 1) call(L.get(0)[1]); else pick(nm, L); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(52), px(40)); lp.leftMargin = px(8);
            r.addView(cb, lp);
        }
        r.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { v.performHapticFeedback(0); contactMenu(id, nm, L); return true; } });
        return r;
    }

    /** hold a contact: dossier, edit, message, copy */
    void contactMenu(final long id, String nm, final ArrayList<String[]> L) {
        ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        items.add("dossier"); acts.add(new Runnable() { public void run() { dossier(id); } });
        items.add("edit contact"); acts.add(new Runnable() { public void run() { editContact(id); } });
        if (L != null && !L.isEmpty()) {
            final String num = L.get(0)[1];
            items.add("message"); acts.add(new Runnable() { public void run() { launch(new Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + num))); } });
            items.add("copy number"); acts.add(new Runnable() { public void run() {
                ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("number", num));
                Metro.toast(DialerAct.this, "Number copied"); } });
        }
        new Glass(this, true, null).list(nm, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }
}
