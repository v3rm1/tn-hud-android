package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * A contact's dossier, drawn like a scanner readout (People.dossier has the data): the photo and name, then the last
 * call, a missed call not returned, the last and the unread messages, how often you are in touch, the birthday and the
 * next events together; each channel's share in 90 days and the weeks in touch; every contact detail (a tap calls,
 * mails, maps or opens it). Below: the pager buzz for this person (tap a pattern to set it and feel it) and call, text
 * and the contact card. Opened from search's contact rows and a speed-dial tile's menu, and from Settings › Phone &
 * calls for the people on the pager.
 */
public class DossierAct extends Activity {
    V v;
    volatile People.Dossier d;
    boolean failed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(getSharedPreferences("hud", MODE_PRIVATE));
        Metro.calm(this);
        v = new V(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(sv);
        final String u = uri();
        if (u == null) { finish(); return; }
        if (checkSelfPermission("android.permission.READ_CONTACTS") != 0) { requestPermissions(new String[]{"android.permission.READ_CONTACTS"}, 1); }
        load(u);
    }

    void load(final String u) {
        new Thread(new Runnable() { public void run() {
            final People.Dossier x = People.dossier(DossierAct.this, Uri.parse(u));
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
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setMessage("Done: \u201c" + r + "\u201d?")
                .setPositiveButton("Done", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) {
                    Bonds.done(DossierAct.this, d.key, r); d.rems.remove(r); v.invalidate();
                } }).setNegativeButton("Keep", null).show();
    }

    void editNote() {
        if (d == null) return;
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setText(d.note); e.setMinLines(3); e.setSelection(e.getText().length());
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0); f.addView(e);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("Notes about " + d.name).setView(f)
                .setPositiveButton("Save", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) {
                    Bonds.setNote(DossierAct.this, d.key, e.getText().toString()); d.note = e.getText().toString().trim(); v.invalidate();
                } }).setNegativeButton("Cancel", null).show();
    }

    void start(Intent i) { try { startActivity(i); } catch (Throwable t) { Metro.toast(this, "No app for that"); } }

    void pattern(int k) {
        if (d == null) return;
        String[] keys = new String[d.nums.size()];
        for (int i = 0; i < keys.length; i++) keys[i] = People.numKey(d.nums.get(i));
        People.setPager(this, d.key, d.name, keys, k);
        People.play(this, k, d.name);
        v.invalidate();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();   // {RectF, Runnable}
        long t0 = -1;
        float contentH;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; MetroShade.fonts(c); }

        @Override protected void onMeasure(int w, int h) {
            int W = MeasureSpec.getSize(w);
            float need = Math.max(contentH, getResources().getDisplayMetrics().heightPixels);
            setMeasuredDimension(W, Math.round(need));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, int face) {
            q.setStyle(Paint.Style.FILL); q.setColor(col); q.setTextAlign(al); q.setTextSize(sz * dp);
            q.setTypeface(face == 0 ? MetroShade.mono(getContext()) : face == 1 ? MetroShade.light : MetroShade.semi);
            q.setLetterSpacing(face == 0 ? 0.12f : 0);
            c.drawText(s, x, y, q);
            q.setLetterSpacing(0);
        }

        /** s in lines of at most w wide (max lines; the last one ends in an ellipsis when cut) */
        ArrayList<String> wrap(String s, float w, int max) {
            ArrayList<String> out = new ArrayList<String>();
            String rest = s;
            while (!rest.isEmpty() && out.size() < max) {
                int n = q.breakText(rest, true, w, null);
                if (n >= rest.length()) { out.add(rest); rest = ""; break; }
                int sp = rest.lastIndexOf(' ', n);
                if (sp <= 0) sp = n;
                if (out.size() == max - 1) {
                    int e = q.breakText(rest, true, w - q.measureText("…"), null);
                    out.add(rest.substring(0, e).trim() + "…"); rest = ""; break;
                }
                out.add(rest.substring(0, sp).trim()); rest = rest.substring(sp).trim();
            }
            return out;
        }

        /** a rule and an accent heading; returns the y for the first line under it */
        float section(Canvas c, String s, float y, float W, float m) {
            y += 14 * dp;
            q.setStyle(Paint.Style.FILL); q.setColor(Metro.LINE); c.drawRect(m, y, W - m, y + Math.max(1, dp), q);
            y += 26 * dp;
            text(c, s, m, y, 10, Metro.ACCENT, Paint.Align.LEFT, 0);
            return y + 26 * dp;
        }

        void plate(Canvas c, RectF r, boolean on, String label) {
            Metro.ncShape(path, r.left, r.top, r.right, r.bottom, Math.min(r.width(), r.height()) * 0.28f, 2 * dp, r.width() * 0.3f);
            q.setStyle(Paint.Style.FILL); q.setColor(on ? Metro.ACCENT : 0xFF000000); c.drawPath(path, q);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(on ? Metro.ACCENT : Metro.LINE); c.drawPath(path, q);
            text(c, label.toUpperCase(Locale.getDefault()), r.centerX(), r.centerY() + 4 * dp, 11, on ? MetroIcons.on(Metro.ACCENT) : Metro.TEXT, Paint.Align.CENTER, 0);
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT;
            hits.clear();
            text(c, "TN-HUD // SCAN", m, y, 11, acc, Paint.Align.LEFT, 0);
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
            } else {
                q.setStyle(Paint.Style.FILL); q.setColor((acc & 0xFFFFFF) | 0x33000000); c.drawPath(path, q);
                text(c, x.name.substring(0, 1).toUpperCase(Locale.getDefault()), m + ph / 2, y + ph * 0.68f, 36, acc, Paint.Align.CENTER, 1);
            }
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(acc); c.drawPath(path, q);
            float nx = m + ph + 14 * dp, nw = W - nx - m;
            q.setTypeface(MetroShade.light); q.setTextSize(26 * dp);
            ArrayList<String> nm = wrap(x.name, nw, 2);
            float ny = y + 28 * dp;
            for (String s : nm) { text(c, s, nx, ny, 26, Metro.TEXT, Paint.Align.LEFT, 1); ny += 30 * dp; }
            String tag = (x.starred ? "\u2605 FAVOURITE \u00b7 " : "\u2606 \u00b7 ") + (x.primary != null ? x.primary : "NO NUMBER");
            float ty = Math.max(ny - 6 * dp, y + ph - 4 * dp);
            text(c, tag, nx, ty, 10, x.starred ? Metro.ACCENT : Metro.SUB, Paint.Align.LEFT, 0);
            hits.add(new Object[]{new RectF(nx - 8 * dp, ty - 22 * dp, nx + 60 * dp, ty + 10 * dp), new Runnable() { public void run() { star(); } }});   // the star: favourite or not
            y += ph + 28 * dp;
            // ---- what to remember with them: a tap marks one done
            for (final String r : x.rems) {
                float y0 = y - 16 * dp;
                text(c, "REMEMBER \u00b7 TAP WHEN DONE", m, y, 10, acc, Paint.Align.LEFT, 0); y += 22 * dp;
                q.setTypeface(MetroShade.semi); q.setTextSize(17 * dp);
                for (String s : wrap(r, W - 2 * m, 3)) { text(c, s, m, y, 17, Metro.TEXT, Paint.Align.LEFT, 2); y += 22 * dp; }
                hits.add(new Object[]{new RectF(0, y0, W, y), new Runnable() { public void run() { remDone(r); } }});
                y += 12 * dp;
            }
            // ---- the readout, revealed by a sweeping scan line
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
                text(c, "12 WEEKS AGO", m, y, 9, Metro.DIM, Paint.Align.LEFT, 0);
                text(c, "THIS WEEK", W - m, y, 9, Metro.DIM, Paint.Align.RIGHT, 0);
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
            float bottom = y;
            if (reveal < 1f) {                                        // the scan: what is below the line is still hidden
                float line = top + (bottom - top) * reveal;
                q.setStyle(Paint.Style.FILL); q.setColor(0xFF000000); c.drawRect(0, line, W, bottom + 2 * dp, q);
                q.setColor(acc); c.drawRect(m, line, W - m, line + 2 * dp, q);
                q.setColor((acc & 0xFFFFFF) | 0x22000000); c.drawRect(m, line - 24 * dp, W - m, line, q);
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
                plate(c, r, k == cur, lab);
            }
            y += ch + 30 * dp;
            // ---- actions
            String[] acts = {"Call", "Text", "Edit"};
            Runnable[] run = {new Runnable() { public void run() { call(); } }, new Runnable() { public void run() { DossierAct.this.text(); } }, new Runnable() { public void run() { card(); } }};
            float bw = (W - 2 * m - 2 * 8 * dp) / 3, bh = 48 * dp;
            for (int i = 0; i < 3; i++) {
                if (i < 2 && x.primary == null) continue;
                RectF r = new RectF(m + i * (bw + 8 * dp), y, m + i * (bw + 8 * dp) + bw, y + bh);
                plate(c, r, i == 0, acts[i]);
                hits.add(new Object[]{r, run[i]});
            }
            y += bh + 32 * dp;
            if (Math.abs(y - contentH) > dp) { contentH = y; requestLayout(); }
        }

        float downX, downY;

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) { downX = e.getX(); downY = e.getY(); return true; }
            if (e.getAction() == MotionEvent.ACTION_UP && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * dp) {
                for (Object[] h : hits) if (((RectF) h[0]).contains(e.getX(), e.getY())) {
                    MetroFx.haptic(this, MetroFx.TICK);
                    ((Runnable) h[1]).run();
                    return true;
                }
            }
            return true;
        }
    }
}
