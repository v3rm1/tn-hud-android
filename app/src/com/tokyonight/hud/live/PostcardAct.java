package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * A postcard (Postcard): pick a photo (the last trip's, or the latest ones; or it arrives shared from Samsung Gallery),
 * the on-device model writes the text, then TO (a contact), REWRITE, CARD or PHOTO, and send with WhatsApp, Signal or
 * anything else. Tap the text to change it; OPEN IN GALLERY shows the photo in Samsung Gallery.
 */
public class PostcardAct extends Activity {
    static final int RC_TO = 1;

    V v;
    Uri photo;                                       // the chosen photo
    Bitmap pic, cardBm;                              // the photo (about 1800 px) and the card drawn from it
    Trips.Trip trip;
    long taken;
    String text, toName, toNumber;
    boolean card = true;
    volatile boolean writing, drawing;
    final ArrayList<Long> grid = new ArrayList<Long>();
    final java.util.HashMap<Long, Bitmap> thumbs = new java.util.HashMap<Long, Bitmap>();
    Trips.Trip gridTrip;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(sv);
        Intent i = getIntent();
        Uri shared = null;
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            try { shared = (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM); } catch (Throwable ignored) { }
            if (shared == null && i.getClipData() != null && i.getClipData().getItemCount() > 0) shared = i.getClipData().getItemAt(0).getUri();
        }
        if (shared != null) choose(shared); else loadGrid();
    }

    /** the last trip's photos, else the latest 24 */
    void loadGrid() {
        new Thread(new Runnable() { public void run() {
            final ArrayList<Long> L = new ArrayList<Long>();
            Trips.Trip t = Postcard.lastEnded(PostcardAct.this);
            if (t == null) { Trips.Trip n = Trips.next(PostcardAct.this); if (n != null && n.start <= Days.day(System.currentTimeMillis())) t = n; }   // on it now
            if (t != null) L.addAll(Postcard.photos(PostcardAct.this, t, 48));
            if (L.isEmpty()) {
                t = null;
                android.database.Cursor q = null;
                try {
                    q = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Images.Media._ID}, null, null, MediaStore.Images.Media.DATE_TAKEN + " DESC");
                    while (q != null && q.moveToNext() && L.size() < 24) L.add(q.getLong(0));
                } catch (Throwable ignored) { }
                finally { if (q != null) q.close(); }
            }
            final Trips.Trip ft = t;
            runOnUiThread(new Runnable() { public void run() { gridTrip = ft; grid.clear(); grid.addAll(L); v.requestLayout(); v.invalidate(); } });
            int px = Math.round(getResources().getDisplayMetrics().widthPixels / 3f);
            for (final Long id : L) {
                final Bitmap bm = Chronicle.thumb(PostcardAct.this, id, px);
                runOnUiThread(new Runnable() { public void run() { if (bm != null) thumbs.put(id, bm); v.invalidate(); } });
            }
        } }).start();
    }

    void choose(final Uri u) {
        photo = u; pic = null; cardBm = null; text = null;
        v.requestLayout(); v.invalidate();
        new Thread(new Runnable() { public void run() {
            final Bitmap b = Postcard.load(PostcardAct.this, u, 1800);
            taken = Postcard.taken(PostcardAct.this, u);
            trip = Postcard.tripOn(PostcardAct.this, Days.day(taken > 0 ? taken : System.currentTimeMillis()));
            runOnUiThread(new Runnable() { public void run() {
                if (b == null) { Metro.toast(PostcardAct.this, "Couldn't open that photo"); finish(); return; }
                pic = b; v.requestLayout(); v.invalidate(); write();
            } });
        } }).start();
    }

    void write() {
        if (writing) return;
        writing = true; v.invalidate();
        new Thread(new Runnable() { public void run() {
            final String s = Postcard.write(PostcardAct.this, trip, taken, toName);
            runOnUiThread(new Runnable() { public void run() { writing = false; text = s; redraw(); } });
        } }).start();
    }

    /** the card again (text or photo changed) */
    void redraw() {
        cardBm = null; v.requestLayout(); v.invalidate();
        if (!card || pic == null || text == null || drawing) return;
        drawing = true;
        final Bitmap p = pic; final String t = text;
        new Thread(new Runnable() { public void run() {
            final Bitmap b = Postcard.card(p, t, trip != null ? trip.dest : null, taken);
            runOnUiThread(new Runnable() { public void run() { drawing = false; cardBm = b; v.requestLayout(); v.invalidate(); if (!t.equals(text)) redraw(); } });
        } }).start();
    }

    void edit() {
        if (text == null) return;
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setText(text); e.setMinLines(3); e.setSelection(e.getText().length());
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0); f.addView(e);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("The postcard's text").setView(f)
                .setPositiveButton("Done", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) {
                    String s = e.getText().toString().trim(); if (!s.isEmpty()) { text = s; redraw(); }
                } }).setNegativeButton("Cancel", null).show();
    }

    void pickTo() {
        try { startActivityForResult(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI), RC_TO); }
        catch (Throwable t) { Metro.toast(this, "No contacts app"); }
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        if (rc != RC_TO || res != RESULT_OK || data == null || data.getData() == null) return;
        android.database.Cursor q = null;
        try {
            q = getContentResolver().query(data.getData(), new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null);
            if (q != null && q.moveToFirst()) {
                boolean had = toName != null;
                toName = q.getString(0); toNumber = q.getString(1);
                if (!had && text != null && Ask.on(this)) write();       // the first time: written to them
            }
        } catch (Throwable ignored) { }
        finally { if (q != null) q.close(); }
        v.invalidate();
    }

    void send(final String app) {
        if (pic == null || text == null) return;
        if (!card) { go(Postcard.send(this, photo, text, app, toNumber)); return; }
        if (cardBm == null) { Metro.toast(this, "Still drawing the card"); return; }
        final Bitmap b = cardBm;
        new Thread(new Runnable() { public void run() {
            final Uri u = Postcard.save(PostcardAct.this, b);
            runOnUiThread(new Runnable() { public void run() {
                if (u == null) { Metro.toast(PostcardAct.this, "Couldn't save the card"); return; }
                go(Postcard.send(PostcardAct.this, u, null, app, toNumber));
            } });
        } }).start();
    }

    void go(Intent i) {
        try { startActivity(i); }
        catch (Throwable t) {
            try { i.setPackage(null); i.removeExtra("jid"); startActivity(Intent.createChooser(i, "Send the postcard")); }
            catch (Throwable t2) { Metro.toast(this, "No app for that"); }
        }
    }

    void act(String a) {
        if (a.equals("edit")) edit();
        else if (a.equals("to")) pickTo();
        else if (a.equals("rewrite")) write();
        else if (a.equals("style")) { card = !card; redraw(); }
        else if (a.equals("gallery")) go(Postcard.view(this, photo));
        else if (a.equals("other")) send(null);
        else if (a.equals("wa")) send(Postcard.WHATSAPP);
        else if (a.equals("signal")) send(Postcard.SIGNAL);
        else if (a.equals("back")) { photo = null; pic = null; cardBm = null; text = null; if (grid.isEmpty()) loadGrid(); }
    }

    @Override public void onBackPressed() { if (photo != null && !grid.isEmpty()) act("back"); else super.onBackPressed(); }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float drawnH;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        @Override protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), (int) Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(Paint.Align.LEFT);
            c.drawText(s, x, y, q);
        }

        float chip(Canvas c, String s, float x, float y, boolean primary, String act) {
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            float w = q.measureText(s) + 24 * dp;
            if (x + w > getWidth() - 16 * dp && x > 16 * dp + 1) return -1;           // no room: the caller starts a new row
            RectF r = new RectF(x, y, x + w, y + 34 * dp);
            q.setStyle(primary ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(primary ? Metro.ACCENT : 0x66FFFFFF); c.drawRect(r, q);
            text(c, s, x + 12 * dp, y + 22 * dp, 12, primary ? 0xFF000000 : 0xFFFFFFFF, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
        }

        /** chips in rows; returns the y under them */
        float chips(Canvas c, String[][] L, float y) {
            float m = 16 * dp, x = m;
            for (String[] k : L) {
                float nx = chip(c, k[0], x, y, "1".equals(k[2]), k[1]);
                if (nx < 0) { y += 42 * dp; x = m; nx = chip(c, k[0], x, y, "1".equals(k[2]), k[1]); }
                x = nx;
            }
            return y + 42 * dp;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT, dim = 0x99FFFFFF;
            text(c, "TN-HUD // POSTCARD", m, y, 11, acc, true);
            y += 46 * dp;
            if (photo == null) {
                text(c, gridTrip != null ? "from " + gridTrip.dest : "pick a photo", m, y, 26, 0xFFFFFFFF, false); y += 22 * dp;
                text(c, (gridTrip != null ? Postcard.dates(gridTrip) + " · " + grid.size() + " photos" : "the latest ones · or share one from the Gallery").toUpperCase(Locale.UK), m, y, 10, dim, true);
                y += 16 * dp;
                float gap = 4 * dp, cell = (w - 2 * m - 2 * gap) / 3;
                for (int i = 0; i < grid.size(); i++) {
                    final long id = grid.get(i);
                    RectF r = new RectF(m + (i % 3) * (cell + gap), y + (i / 3) * (cell + gap), m + (i % 3) * (cell + gap) + cell, y + (i / 3) * (cell + gap) + cell);
                    Bitmap bm = thumbs.get(id);
                    if (bm != null) {
                        float s = Math.max(cell / bm.getWidth(), cell / bm.getHeight()), sw = cell / s, sh = cell / s;
                        c.drawBitmap(bm, new android.graphics.Rect(Math.round((bm.getWidth() - sw) / 2), Math.round((bm.getHeight() - sh) / 2), Math.round((bm.getWidth() + sw) / 2), Math.round((bm.getHeight() + sh) / 2)), r, q);
                    } else { q.setStyle(Paint.Style.FILL); q.setColor(Metro.RULE); c.drawRect(r, q); }
                    hits.add(new Object[]{r, Long.valueOf(id)});
                }
                y += ((grid.size() + 2) / 3) * (cell + gap) + 20 * dp;
                if (grid.isEmpty()) { text(c, "No photos to show.", m, y, 14, dim, false); y += 30 * dp; }
                drawnH = y;
                relayout();
                return;
            }
            // the preview: the card, or the photo with the text under it
            Bitmap show = card ? cardBm : pic;
            if (show != null) {
                float pw = w - 2 * m, ph = pw * show.getHeight() / show.getWidth();
                RectF r = new RectF(m, y, m + pw, y + ph);
                c.drawBitmap(show, null, r, q);
                hits.add(new Object[]{r, "edit"});
                y += ph + 18 * dp;
            } else { text(c, pic == null ? "opening the photo…" : writing ? "writing…" : "drawing the card…", m, y, 18, dim, false); y += 36 * dp; }
            if (!card && text != null) {
                q.setTypeface(MetroShade.light); q.setTextSize(17 * dp);
                float y0 = y;
                for (String s : Postcard.wrap(q, text, w - 2 * m)) { text(c, s, m, y + 17 * dp, 17, 0xFFFFFFFF, false); y += 24 * dp; }
                hits.add(new Object[]{new RectF(m, y0, w - m, y), "edit"});
                y += 14 * dp;
            }
            String line = (trip != null ? trip.dest + " · " + Postcard.dates(trip) : "not on a known trip") + (writing ? " · writing…" : text != null ? " · tap to change the text" : "");
            text(c, line.toUpperCase(Locale.UK), m, y, 10, dim, true); y += 22 * dp;
            Context k = getContext();
            ArrayList<String[]> a = new ArrayList<String[]>();
            a.add(new String[]{toName != null ? "TO " + toName.toUpperCase(Locale.getDefault()) : "TO…", "to", "0"});
            a.add(new String[]{writing ? "WRITING…" : "REWRITE", "rewrite", "0"});
            a.add(new String[]{card ? "CARD ✓" : "PHOTO ✓", "style", "0"});
            a.add(new String[]{"OPEN IN GALLERY", "gallery", "0"});
            if (!grid.isEmpty()) a.add(new String[]{"ANOTHER PHOTO", "back", "0"});
            y = chips(c, a.toArray(new String[0][]), y);
            y += 8 * dp;
            ArrayList<String[]> s = new ArrayList<String[]>();
            if (Assist.installed(k, Postcard.WHATSAPP)) s.add(new String[]{"WHATSAPP", "wa", "1"});
            if (Assist.installed(k, Postcard.SIGNAL)) s.add(new String[]{"SIGNAL", "signal", s.isEmpty() ? "1" : "0"});
            s.add(new String[]{"OTHER…", "other", s.isEmpty() ? "1" : "0"});
            y = chips(c, s.toArray(new String[0][]), y);
            drawnH = y + 30 * dp;
            relayout();
        }

        void relayout() {
            if (Math.abs(getHeight() - Math.max(getResources().getDisplayMetrics().heightPixels, drawnH + 24 * dp)) > dp) post(new Runnable() { public void run() { requestLayout(); } });
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                if (h[1] instanceof Long) choose(android.content.ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, (Long) h[1]));
                else act((String) h[1]);
                MetroFx.haptic(this, 0);
                requestLayout(); invalidate();
                break;
            }
            return true;
        }
    }
}
