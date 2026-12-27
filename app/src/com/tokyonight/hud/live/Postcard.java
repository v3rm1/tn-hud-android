package com.tokyonight.hud.live;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Postcards (pref pcOn; PostcardAct, search "postcard", Share › Postcard from Samsung Gallery or any app). One photo,
 * a few lines written by the on-device model from the trip it was taken on (Trips: destination, dates, weather, the
 * Wikivoyage brief already kept), sent to someone with WhatsApp, Signal or anything else. The card is drawn here (the
 * photo on cream card, a stamp and a postmark, the text in ink) and saved to Pictures/TN-HUD, so it is in the Gallery
 * too. The day after a trip ends (from 10:00, for three days) a notification offers that trip's photos.
 */
final class Postcard {
    private Postcard() { }

    static final int NOTE_ID = 4800;
    static final String GALLERY = "com.sec.android.gallery3d";

    static boolean on(Context c) { return Prefs.of(c).getBoolean("pgOn", true); }   // its own switch (it shared Clean paths' until 402)

    // ---------------------------------------------------------------- the trip a photo belongs to

    /** the trips TN-HUD knows (the last one that ended, the next or current one) */
    static ArrayList<Trips.Trip> trips(Context c) {
        SharedPreferences p = Prefs.of(c);
        ArrayList<Trips.Trip> L = new ArrayList<Trips.Trip>();
        for (String k : new String[]{"trNext", "trLast"}) { Trips.Trip t = Trips.parse(p.getString(k, "")); if (t != null) L.add(t); }
        return L;
    }

    /** the trip whose days include day (with a day either side: the flight home, a late upload), or null */
    static Trips.Trip tripOn(Context c, int day) {
        for (Trips.Trip t : trips(c)) if (day >= t.start - 1 && day <= t.end + 1) return t;
        return null;
    }

    /** the trip that ended most recently, before today */
    static Trips.Trip lastEnded(Context c) {
        int today = Days.day(System.currentTimeMillis());
        Trips.Trip best = null;
        for (Trips.Trip t : trips(c)) if (t.end < today && (best == null || t.end > best.end)) best = t;
        return best;
    }

    /** photo ids taken during a trip, newest first (at most n) */
    static ArrayList<Long> photos(Context c, Trips.Trip t, int n) {
        ArrayList<Long> L = new ArrayList<Long>();
        Cursor q = null;
        try {
            q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Images.Media._ID},
                    MediaStore.Images.Media.DATE_TAKEN + ">=? AND " + MediaStore.Images.Media.DATE_TAKEN + "<?",
                    new String[]{String.valueOf(Days.start(t.start)), String.valueOf(Days.start(t.end + 1))}, MediaStore.Images.Media.DATE_TAKEN + " DESC");
            while (q != null && q.moveToNext() && L.size() < n) L.add(q.getLong(0));
        } catch (Throwable ignored) { }
        finally { if (q != null) q.close(); }
        return L;
    }

    /** when a photo was taken (MediaStore's date taken), or 0 */
    static long taken(Context c, Uri u) {
        Cursor q = null;
        try {
            q = c.getContentResolver().query(u, new String[]{MediaStore.Images.Media.DATE_TAKEN}, null, null, null);
            if (q != null && q.moveToFirst() && !q.isNull(0)) return q.getLong(0);
        } catch (Throwable ignored) { }
        finally { if (q != null) q.close(); }
        return 0;
    }

    /** the day after a trip ends, from 10:00, for three days: its photos, once (AlertJob) */
    static void afterTrip(Context c) {
        if (!on(c)) return;
        Trips.Trip t = lastEnded(c);
        if (t == null) return;
        int today = Days.day(System.currentTimeMillis());
        if (today - t.end < 1 || today - t.end > 3 || java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 10) return;
        SharedPreferences p = Prefs.of(c);
        if (t.id.equals(p.getString("pcTold", ""))) return;
        p.edit().putString("pcTold", t.id).apply();
        int n = photos(c, t, 500).size();
        if (n == 0) return;
        Alerts.notify(c, NOTE_ID, "A postcard from " + t.dest + "?", n + (n == 1 ? " photo" : " photos") + " from the trip · pick one and send it to someone",
                new Intent(c, PostcardAct.class).putExtra("trip", true));
    }

    // ---------------------------------------------------------------- the words

    static String dates(Trips.Trip t) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM", Locale.UK);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(t.start * 86400000L)) + (t.end > t.start ? " to " + f.format(new java.util.Date(t.end * 86400000L)) : "");
    }

    /** the postcard's text: the on-device model when it is on, else a plain one */
    static String write(Context c, Trips.Trip t, long taken, String to) {
        String first = to == null || to.trim().isEmpty() ? null : to.trim().split("\\s+")[0];
        try {
            if (Ask.on(c) && Mind.readyNow(c)) {
                StringBuilder f = new StringBuilder();
                f.append("To: ").append(first != null ? first : "a friend").append(".\n");
                if (t != null) {
                    f.append("Trip: ").append(t.dest).append(", ").append(dates(t)).append(" (").append(Trips.nights(t)).append(" nights)").append(t.work ? ", for work" : "").append(".\n");
                    String w = Trips.wxLine(c); if (w != null) f.append("Weather there: ").append(w).append(".\n");
                    String b = Prefs.of(c).getString("trBrief", "");
                    if (b.startsWith(t.id + "\n")) {
                        b = b.substring(t.id.length() + 1).replace('\n', ' ');
                        f.append("About the place: ").append(b.length() > 400 ? b.substring(0, 400) : b).append("\n");
                    }
                } else f.append("Not on a known trip; an everyday photo.\n");
                if (taken > 0) f.append("Photo taken: ").append(new java.text.SimpleDateFormat("EEEE, HH:mm", Locale.UK).format(new java.util.Date(taken))).append(".\n");
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", "You write the back of a postcard for the user, in their voice (first person). "
                                + "Warm, specific and a little playful; British English; two or three sentences, at most 45 words; no hashtags, no emojis, no greeting line "
                                + "like 'Dear X' and no sign-off. Use only the facts given: never invent people, meals or events. JSON only."))
                        .put(new org.json.JSONObject().put("role", "user").put("content", f.toString()));
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object")
                        .put("properties", new org.json.JSONObject().put("text", new org.json.JSONObject().put("type", "string")))
                        .put("required", new org.json.JSONArray().put("text"));
                String s = new org.json.JSONObject(Ask.complete(c, m, schema, 160)).optString("text", "").trim();
                if (s.length() > 10) return s;
            }
        } catch (Throwable ignored) { }
        if (t != null) return "Greetings from " + t.dest + "! " + (Trips.wxLine(c) != null ? "The weather: " + Trips.wxLine(c) + ". " : "") + "Wish you were here.";
        return "Thought of you when I took this one.";
    }

    // ---------------------------------------------------------------- the card

    /** a photo decoded to about px on its long side, upright */
    static Bitmap load(Context c, Uri u, int px) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            java.io.InputStream in = c.getContentResolver().openInputStream(u);
            BitmapFactory.decodeStream(in, null, o); if (in != null) in.close();
            int s = 1; while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options(); o2.inSampleSize = s;
            in = c.getContentResolver().openInputStream(u);
            Bitmap b = BitmapFactory.decodeStream(in, null, o2); if (in != null) in.close();
            if (b == null) return null;
            int rot = 0;
            try {
                in = c.getContentResolver().openInputStream(u);
                android.media.ExifInterface x = new android.media.ExifInterface(in);
                if (in != null) in.close();
                int or = x.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                rot = or == 6 ? 90 : or == 3 ? 180 : or == 8 ? 270 : 0;
            } catch (Throwable ignored) { }
            if (rot != 0) { android.graphics.Matrix mx = new android.graphics.Matrix(); mx.postRotate(rot); b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), mx, true); }
            return b;
        } catch (Throwable t) { return null; }
    }

    static final int INK = 0xFF233552, CARD = 0xFFF3EDE2, STAMP = 0xFFB4423A;

    /** the postcard: the photo on cream card, the text below it, a stamp and a postmark */
    static Bitmap card(Bitmap photo, String text, String place, long when) {
        int W = 1800, pad = 70;
        float pw = W - 2 * pad;
        float ar = Math.max(0.75f, Math.min(1.78f, photo.getWidth() / (float) photo.getHeight()));   // 3:4 to 16:9; the rest is cropped
        float ph = pw / ar;
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Typeface ink = Typeface.create(Typeface.SERIF, Typeface.ITALIC);
        q.setTypeface(ink); q.setTextSize(64);
        float tw = pw - 420;
        ArrayList<String> lines = wrap(q, text, tw);
        int H = Math.round(pad + ph + 60 + Math.max(lines.size() * 86 + 40, 360) + pad);
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(CARD);
        // the photo, centre-cropped to its frame
        float sa = photo.getWidth() / (float) photo.getHeight();
        Rect src = sa > ar ? new Rect(Math.round((photo.getWidth() - photo.getHeight() * ar) / 2), 0, Math.round((photo.getWidth() + photo.getHeight() * ar) / 2), photo.getHeight())
                : new Rect(0, Math.round((photo.getHeight() - photo.getWidth() / ar) / 2), photo.getWidth(), Math.round((photo.getHeight() + photo.getWidth() / ar) / 2));
        RectF dst = new RectF(pad, pad, pad + pw, pad + ph);
        c.drawBitmap(photo, src, dst, q);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(3); q.setColor(0x33000000); c.drawRect(dst, q);
        // the text, in ink, left
        float y = pad + ph + 60 + 70;
        q.setStyle(Paint.Style.FILL); q.setColor(INK); q.setTypeface(ink); q.setTextSize(64);
        for (String s : lines) { c.drawText(s, pad + 10, y, q); y += 86; }
        // a dividing rule, as on the back of a card
        float div = pad + tw + 40, top = pad + ph + 60;
        q.setStrokeWidth(3); q.setColor(0x55233552); c.drawLine(div, top + 20, div, H - pad - 20, q);
        // the stamp: perforated edge, the place in capitals
        float sx = W - pad - 300, sy = top + 20, sw = 280, sh = 330;
        q.setColor(0xFFFFFFFF); c.drawRect(sx, sy, sx + sw, sy + sh, q);
        q.setColor(CARD);
        for (float t = sx; t <= sx + sw; t += 28) { c.drawCircle(t, sy, 9, q); c.drawCircle(t, sy + sh, 9, q); }
        for (float t = sy; t <= sy + sh; t += 28) { c.drawCircle(sx, t, 9, q); c.drawCircle(sx + sw, t, 9, q); }
        q.setColor(STAMP); c.drawRect(sx + 22, sy + 22, sx + sw - 22, sy + sh - 22, q);
        q.setColor(CARD); q.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)); q.setTextAlign(Paint.Align.CENTER);
        String pl = (place == null || place.isEmpty() ? "GREETINGS" : place).toUpperCase(Locale.ROOT);
        q.setTextSize(Math.min(60, 4200f / Math.max(4, pl.length()) / 3.2f));
        c.drawText(pl, sx + sw / 2, sy + sh / 2 + 10, q);
        q.setTextSize(30); c.drawText("TN-HUD POST", sx + sw / 2, sy + sh - 50, q);
        // the postmark: two rings, the place and date round it, wavy lines across the stamp's edge
        float cx = sx - 40, cy = sy + 200, r = 120;
        q.setStyle(Paint.Style.STROKE); q.setColor(0xAA233552); q.setStrokeWidth(5);
        c.drawCircle(cx, cy, r, q); c.drawCircle(cx, cy, r - 40, q);
        q.setStyle(Paint.Style.FILL); q.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)); q.setTextSize(26);
        Path arc = new Path(); arc.addArc(new RectF(cx - r + 30, cy - r + 30, cx + r - 30, cy + r - 30), 180, 180);
        c.drawTextOnPath(pl.length() > 16 ? pl.substring(0, 16) : pl, arc, 0, 0, q);
        q.setTextSize(30);
        c.drawText(new java.text.SimpleDateFormat("dd MMM yy", Locale.UK).format(new java.util.Date(when > 0 ? when : System.currentTimeMillis())).toUpperCase(Locale.UK), cx, cy + 11, q);
        q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(5);
        for (int i = 0; i < 4; i++) {
            Path w = new Path(); float wy = cy - 60 + i * 40; w.moveTo(cx + r + 10, wy);
            for (int k = 0; k < 6; k++) w.rQuadTo(20, k % 2 == 0 ? -14 : 14, 40, 0);
            c.drawPath(w, q);
        }
        // address lines under the postmark, dashed and empty
        q.setColor(0x44233552); q.setStrokeWidth(3); q.setPathEffect(new DashPathEffect(new float[]{14, 10}, 0));
        for (int i = 0; i < 2; i++) { float ly = cy + r + 50 + i * 60; if (ly < H - pad) c.drawLine(div + 40, ly, W - pad, ly, q); }
        q.setPathEffect(null);
        return out;
    }

    static ArrayList<String> wrap(Paint q, String s, float w) {
        ArrayList<String> L = new ArrayList<String>(); StringBuilder cur = new StringBuilder();
        for (String word : s.trim().split("\\s+")) {
            String t = cur.length() == 0 ? word : cur + " " + word;
            if (q.measureText(t) > w && cur.length() > 0) { L.add(cur.toString()); cur = new StringBuilder(word); } else cur = new StringBuilder(t);
        }
        if (cur.length() > 0) L.add(cur.toString());
        return L;
    }

    /** the card saved to Pictures/TN-HUD (so it is in the Gallery too); its content uri, or null */
    static Uri save(Context c, Bitmap b) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "postcard_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new java.util.Date()) + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis());
            if (android.os.Build.VERSION.SDK_INT >= 29) v.put("relative_path", "Pictures/TN-HUD");   // MediaColumns.RELATIVE_PATH
            Uri u = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (u == null) return null;
            java.io.OutputStream o = c.getContentResolver().openOutputStream(u);
            try { b.compress(Bitmap.CompressFormat.JPEG, 92, o); } finally { if (o != null) o.close(); }
            return u;
        } catch (Throwable t) { return null; }
    }

    // ---------------------------------------------------------------- sending

    static final String WHATSAPP = "com.whatsapp", SIGNAL = "org.thoughtcrime.securesms";

    /** the photo (or card) and text to one app; WhatsApp straight to the contact when a number is known */
    static Intent send(Context c, Uri img, String text, String app, String number) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, img)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (text != null) i.putExtra(Intent.EXTRA_TEXT, text);
        i.setClipData(android.content.ClipData.newRawUri("", img));
        if (app == null) return Intent.createChooser(i, "Send the postcard").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setPackage(app);
        if (WHATSAPP.equals(app) && number != null) {
            String e164 = null;
            try {
                e164 = android.telephony.PhoneNumberUtils.formatNumberToE164(number, ((android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE)).getNetworkCountryIso().toUpperCase(Locale.ROOT));
            }
            catch (Throwable ignored) { }
            String digits = (e164 != null ? e164 : number).replaceAll("[^0-9]", "");
            if (digits.length() >= 8) i.putExtra("jid", digits + "@s.whatsapp.net");
        }
        return i;
    }

    /** open a photo in Samsung Gallery when it is installed, else whatever views images */
    static Intent view(Context c, Uri u) {
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (Assist.installed(c, GALLERY)) i.setPackage(GALLERY);
        return i;
    }
}
