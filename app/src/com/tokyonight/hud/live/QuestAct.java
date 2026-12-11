package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.location.Location;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Side quests (Quests, Moods): a quest for a mood now (quiet evening, romantic dinner, a walk, coffee, something new, or
 * typed), three places to choose from; this week's quest with one reroll; the map of places unlocked so far.
 * Opened with extra "mood" (search "romantic dinner"…), the options for it come up at once.
 */
public class QuestAct extends Activity {
    V v;
    volatile boolean busy;
    ArrayList<Quests.Opt> opts;
    String optsFor;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(sv);
        String said = getIntent().getStringExtra("mood");
        if (said != null && !said.trim().isEmpty()) typed(said);
        else if (Quests.on(this) && Quests.current(this) == null && Quests.done(this).isEmpty()) find(false);   // the first weekly one, now
    }

    @Override protected void onResume() { super.onResume(); v.requestLayout(); v.invalidate(); }

    static Intent open(Context c, String mood) { return new Intent(c, QuestAct.class).putExtra("mood", mood); }

    void find(final boolean reroll) {
        if (busy) return;
        if (Places.fix == null) { Metro.toast(this, "Waiting for a location fix"); return; }
        busy = true; v.invalidate();
        new Thread(new Runnable() { public void run() {
            boolean ok;
            if (reroll) ok = Quests.reroll(QuestAct.this);
            else { try { Quests.Q q = Quests.pick(QuestAct.this, Places.fix); ok = q != null; if (ok) Quests.give(QuestAct.this, q, false); } catch (Throwable t) { ok = false; } }
            final boolean got = ok;
            runOnUiThread(new Runnable() { public void run() {
                busy = false; v.requestLayout(); v.invalidate();
                if (!got) Metro.toast(QuestAct.this, "No new place found nearby (or OpenStreetMap is busy)");
            } });
        } }).start();
    }

    /** a mood typed or said: the preset it means, else the on-device model's reading of it */
    void typed(final String said) {
        Object[] m = Moods.parse(said);
        if (m != null) { mood((Integer) m[0], (String) m[1]); return; }
        if (!Ask.on(this)) { Metro.toast(this, "Pick one of the moods"); return; }
        busy = true; v.invalidate();
        new Thread(new Runnable() { public void run() {
            int md = -1; String cu = null;
            try {
                if (Mind.readyNow(QuestAct.this)) {
                    org.json.JSONArray en = new org.json.JSONArray(); for (String n : Moods.NAMES) en.put(n);
                    org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                            .put("mood", new org.json.JSONObject().put("type", "string").put("enum", en))
                            .put("cuisine", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("mood"));
                    org.json.JSONArray msg = new org.json.JSONArray()
                            .put(new org.json.JSONObject().put("role", "system").put("content", "The user says what they feel like doing. Pick the closest mood. cuisine: a cuisine in English if they named one, else empty. Output JSON only."))
                            .put(new org.json.JSONObject().put("role", "user").put("content", said));
                    org.json.JSONObject r = new org.json.JSONObject(Ask.complete(QuestAct.this, msg, schema, 40));
                    for (int i = 0; i < Moods.NAMES.length; i++) if (Moods.NAMES[i].equals(r.optString("mood"))) md = i;
                    String c = r.optString("cuisine", "").trim().toLowerCase(Locale.ROOT);
                    cu = c.isEmpty() ? null : c;
                }
            } catch (Throwable ignored) { }
            final int fm = md; final String fc = cu;
            runOnUiThread(new Runnable() { public void run() {
                busy = false;
                if (fm < 0) { v.invalidate(); Metro.toast(QuestAct.this, "Pick one of the moods"); } else mood(fm, fc);
            } });
        } }).start();
    }

    void mood(final int md, final String cuisine) {
        if (Places.fix == null) { Metro.toast(this, "Waiting for a location fix"); return; }
        busy = true; opts = null; optsFor = Moods.NAMES[md] + (cuisine == null ? "" : " · " + cuisine); v.invalidate();
        new Thread(new Runnable() { public void run() {
            ArrayList<Quests.Opt> L;
            try { L = Quests.moodPick(QuestAct.this, Places.fix, md, cuisine); } catch (Throwable t) { L = null; }
            final ArrayList<Quests.Opt> got = L;
            runOnUiThread(new Runnable() { public void run() {
                busy = false; opts = got; v.requestLayout(); v.invalidate();
                if (got == null) Metro.toast(QuestAct.this, "OpenStreetMap is busy; try again in a minute");
                else if (got.isEmpty()) Metro.toast(QuestAct.this, "Nothing open nearby for that");
            } });
        } }).start();
    }

    void askMood() {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true); Metro.shrinkable(e); e.setHint("sushi with Anna, somewhere to read…");
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        f.setPadding(pad, pad / 2, pad, 0); f.addView(e);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert).setTitle("What do you feel like?").setView(f)
                .setPositiveButton("Find", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface di, int w) { typed(e.getText().toString()); } })
                .setNegativeButton("Cancel", null).show();
    }

    void go(Quests.Q q) {
        if (q == null) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f&mode=w", q.lat, q.lon)))); }
        catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", q.lat, q.lon, q.lat, q.lon, android.net.Uri.encode(q.name))))); }
            catch (Throwable t2) { Metro.toast(this, "No maps app"); }
        }
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        float drawnH;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        @Override protected void onMeasure(int ws, int hs) {
            int screen = getResources().getDisplayMetrics().heightPixels;
            setMeasuredDimension(MeasureSpec.getSize(ws), (int) Math.max(screen, drawnH + 24 * dp));
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        float chip(Canvas c, String s, float x, float y, boolean primary, Object act) {
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 24 * dp, y + 34 * dp);
            q.setStyle(primary ? Paint.Style.FILL : Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(primary ? Metro.ACCENT : 0x66FFFFFF); c.drawRect(r, q);
            text(c, s, x + 12 * dp, y + 22 * dp, 12, primary ? 0xFF000000 : 0xFFFFFFFF, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
        }

        ArrayList<String> wrap(String s, float w, float sz) {
            q.setTypeface(MetroShade.light); q.setTextSize(sz * dp);
            ArrayList<String> L = new ArrayList<String>(); StringBuilder cur = new StringBuilder();
            for (String word : s.split(" ")) {
                String t = cur.length() == 0 ? word : cur + " " + word;
                if (q.measureText(t) > w && cur.length() > 0) { L.add(cur.toString()); cur = new StringBuilder(word); } else { cur = new StringBuilder(t); }
            }
            if (cur.length() > 0) L.add(cur.toString());
            return L;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT, dim = 0x99FFFFFF;
            text(c, "TN-HUD // SIDE QUESTS", m, y, 11, acc, Paint.Align.LEFT, true);
            Context cx = getContext();
            if (!Quests.on(cx)) { text(c, "Side quests are off (Settings › Days & errands)", m, y + 40 * dp, 13, dim, Paint.Align.LEFT, true); return; }
            Location f = Places.fix;

            // ---- a quest for a mood, now
            y += 30 * dp;
            text(c, "IN THE MOOD FOR", m, y, 11, dim, Paint.Align.LEFT, true);
            y += 10 * dp;
            float px = m;
            for (int i = 0; i <= Moods.CHIPS.length; i++) {
                String s = i < Moods.CHIPS.length ? Moods.CHIPS[i] : "+ SAY IT";
                q.setTypeface(MetroShade.mono(cx)); q.setTextSize(12 * dp);
                if (px + q.measureText(s) + 24 * dp > w - m) { px = m; y += 42 * dp; }
                px = chip(c, s, px, y, false, i < Moods.CHIPS.length ? (Object) Integer.valueOf(i) : "say");
            }
            y += 58 * dp;
            if (busy) { text(c, "SCANNING THE GRID…", m, y, 13, dim, Paint.Align.LEFT, true); y += 30 * dp; }
            if (opts != null && !busy) {
                text(c, optsFor.toUpperCase(Locale.ROOT) + (opts.isEmpty() ? " · NOTHING FITS RIGHT NOW" : " · TAP ONE"), m, y, 11, acc, Paint.Align.LEFT, true);
                y += 12 * dp;
                for (Quests.Opt o : opts) {
                    RectF r = new RectF(m, y, w - m, y + 62 * dp);
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(0x44FFFFFF); c.drawRect(r, q);
                    text(c, o.q.name, m + 12 * dp, y + 26 * dp, 18, 0xFFFFFFFF, Paint.Align.LEFT, false);
                    if (o.fresh) text(c, "NEW", w - m - 10 * dp, y + 22 * dp, 10, acc, Paint.Align.RIGHT, true);
                    text(c, o.sub.toUpperCase(Locale.ROOT), m + 12 * dp, y + 48 * dp, 10, dim, Paint.Align.LEFT, true);
                    hits.add(new Object[]{r, o});
                    y += 70 * dp;
                }
                y += 10 * dp;
            }
            Quests.Q mq = Quests.mood(cx);
            if (mq != null) {
                text(c, ("NOW · " + (mq.brief == null ? "" : mq.brief)).toUpperCase(Locale.ROOT), m, y, 11, acc, Paint.Align.LEFT, true); y += 30 * dp;
                for (String s : wrap(mq.name, w - 2 * m, 26)) { text(c, s, m, y, 26, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 30 * dp; }
                text(c, (mq.kind + " · " + Quests.far(mq, f)).toUpperCase(Locale.ROOT), m, y, 11, dim, Paint.Align.LEFT, true); y += 16 * dp;
                float bx = chip(c, "GO", m, y, true, "gomood");
                if (Assist.installed(cx, "de.komoot.android")) bx = chip(c, "KOMOOT", bx, y, false, "komootmood");
                chip(c, "DROP", bx, y, false, "dropmood");
                y += 60 * dp;
            }

            // ---- this week's quest
            Quests.Q cur = Quests.current(cx);
            text(c, "THIS WEEK", m, y, 11, dim, Paint.Align.LEFT, true); y += 34 * dp;
            if (cur == null) {
                text(c, "no active quest", m, y, 24, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 22 * dp;
                text(c, "THE NEXT ONE COMES ON SATURDAY", m, y, 11, dim, Paint.Align.LEFT, true); y += 16 * dp;
                chip(c, "FIND ONE NOW", m, y, false, "now"); y += 56 * dp;
            } else {
                for (String s : wrap(cur.name, w - 2 * m, 26)) { text(c, s, m, y, 26, 0xFFFFFFFF, Paint.Align.LEFT, false); y += 30 * dp; }
                text(c, (cur.kind + " · " + Quests.far(cur, f)).toUpperCase(Locale.ROOT), m, y, 11, acc, Paint.Align.LEFT, true); y += 24 * dp;
                for (String s : wrap(cur.brief == null ? "" : cur.brief, w - 2 * m, 15)) { text(c, s, m, y, 15, 0xCCFFFFFF, Paint.Align.LEFT, false); y += 20 * dp; }
                y += 8 * dp;
                float bx = chip(c, "GO", m, y, true, "go");
                if (Assist.installed(cx, "de.komoot.android")) bx = chip(c, "KOMOOT", bx, y, false, "komoot");
                if (Quests.canReroll(cx)) chip(c, "REROLL", bx, y, false, "reroll");
                y += 56 * dp;
            }

            // ---- the map: unlocked places (dots), the quests (rings), you (cross)
            ArrayList<Quests.Q> done = Quests.done(cx);
            text(c, "UNLOCKED · " + done.size(), m, y, 11, dim, Paint.Align.LEFT, true);
            y += 10 * dp;
            RectF box = new RectF(m, y, w - m, y + (w - 2 * m) * 0.8f);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(0x33FFFFFF); c.drawRect(box, q);
            ArrayList<double[]> pts = new ArrayList<double[]>();
            for (Quests.Q d : done) pts.add(new double[]{d.lat, d.lon});
            if (cur != null) pts.add(new double[]{cur.lat, cur.lon});
            if (mq != null) pts.add(new double[]{mq.lat, mq.lon});
            if (f != null) pts.add(new double[]{f.getLatitude(), f.getLongitude()});
            if (!pts.isEmpty()) {
                double la0 = 90, la1 = -90, lo0 = 180, lo1 = -180;
                for (double[] p : pts) { la0 = Math.min(la0, p[0]); la1 = Math.max(la1, p[0]); lo0 = Math.min(lo0, p[1]); lo1 = Math.max(lo1, p[1]); }
                double k = Math.cos(Math.toRadians((la0 + la1) / 2));
                double spanY = Math.max(la1 - la0, 0.004), spanX = Math.max((lo1 - lo0) * k, 0.004);
                float pad = 18 * dp;
                double sc = Math.min((box.width() - 2 * pad) / spanX, (box.height() - 2 * pad) / spanY);
                float cxm = box.centerX(), cym = box.centerY();
                double mla = (la0 + la1) / 2, mlo = (lo0 + lo1) / 2;
                q.setStyle(Paint.Style.FILL);
                for (Quests.Q d : done) { q.setColor(acc); c.drawCircle((float) (cxm + (d.lon - mlo) * k * sc), (float) (cym - (d.lat - mla) * sc), 4 * dp, q); }
                for (Quests.Q d : new Quests.Q[]{cur, mq}) if (d != null) {
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(d == mq ? 0xFFFFFFFF : acc);
                    c.drawCircle((float) (cxm + (d.lon - mlo) * k * sc), (float) (cym - (d.lat - mla) * sc), 9 * dp, q);
                }
                if (f != null) {
                    float fx = (float) (cxm + (f.getLongitude() - mlo) * k * sc), fy = (float) (cym - (f.getLatitude() - mla) * sc);
                    q.setStrokeWidth(2 * dp); q.setColor(0xFFFFFFFF);
                    c.drawLine(fx - 6 * dp, fy, fx + 6 * dp, fy, q); c.drawLine(fx, fy - 6 * dp, fx, fy + 6 * dp, q);
                }
            }
            y = box.bottom + 24 * dp;
            for (int i = done.size() - 1; i >= 0 && i >= done.size() - 30; i--) {
                Quests.Q d = done.get(i);
                text(c, d.name, m, y, 13, 0xDDFFFFFF, Paint.Align.LEFT, false);
                text(c, (d.kind + " · " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(d.at))).toUpperCase(Locale.ROOT), w - m, y, 10, dim, Paint.Align.RIGHT, true);
                y += 20 * dp;
            }
            if (Math.abs(y - drawnH) > dp) { drawnH = y; post(new Runnable() { public void run() { requestLayout(); } }); }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                Object a = h[1];
                Context cx = getContext();
                if (a instanceof Integer) mood((Integer) a, null);
                else if (a instanceof Quests.Opt) { Quests.setMood(cx, ((Quests.Opt) a).q); opts = null; requestLayout(); }
                else if (a.equals("say")) askMood();
                else if (a.equals("now")) find(false);
                else if (a.equals("reroll")) find(true);
                else if (a.equals("go")) go(Quests.current(cx));
                else if (a.equals("gomood")) go(Quests.mood(cx));
                else if (a.equals("komoot") || a.equals("komootmood")) {   // plan the way there in Komoot
                    Quests.Q kq = a.equals("komoot") ? Quests.current(cx) : Quests.mood(cx);
                    Intent ki = kq == null ? null : Assist.komoot(cx, kq.lat, kq.lon, kq.name);
                    if (ki != null) try { startActivity(ki); } catch (Throwable t) { Metro.toast(cx, "Komoot wouldn't open"); }
                }
                else if (a.equals("dropmood")) { Quests.setMood(cx, null); requestLayout(); }
                MetroFx.haptic(this, 0);
                invalidate();
                break;
            }
            return true;
        }
    }
}
