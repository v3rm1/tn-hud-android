package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The charging screen saver's faces (HudDream). One screen that follows the time and the room:
 *   night      from two hours before your learnt bedtime until your wake-up, or whenever the room is dark: a dim, muted slate
 *              clock, the alarm and the sleep you'd get, sleep debt, tomorrow's first event (leave-by, frost),
 *              charging, quiet hours (Do Not Disturb, missed calls and unanswered messages, names only), and the sky
 *              when it is worth a look (moon over the hills; aurora, ISS passes and the Voyagers when switched on)
 *   day        the clock with the weather, rain and a dry window, the next event and when to leave, the newest
 *              notifications (the lock screen's privacy rules), the music with its keys, today so far (steps,
 *              walked, screen time, unlocks), the phone (charge, battery cycles and capacity, earbuds) and what is
 *              waiting (a parcel, a subscription renewing, a ticket)
 * Every block has a switch (Settings › Screen saver; prefs ds*). The skyline of the hills sits faintly behind both,
 * everything is drawn thin, and the whole face shifts a few pixels each minute so nothing burns in. Everything shown
 * comes from what TN-HUD already reads on the phone; the screen saver itself sends nothing anywhere.
 */
final class DreamFace {
    final Context c;
    final SharedPreferences sp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float dp, sd;
    Typeface light, mono;
    boolean night;
    int TXT, SUB, DIM, ACC;
    /** touch targets: the notifications (index into Link), the media keys */
    final ArrayList<Object[]> hits = new ArrayList<Object[]>();

    DreamFace(Context c) {
        this.c = c;
        sp = Prefs.of(c);
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
        light = MetroShade.light; mono = MetroShade.mono(c);
        p.setFontFeatureSettings("tnum");
    }

    boolean on(String k) { return sp.getBoolean(k, true); }
    boolean off(String k) { return sp.getBoolean(k, false); }   // the sky extras: off until switched on

    /** night: two hours before the learnt bedtime (else 23:00) until the wake-up (else 07:00), or a dark room */
    static boolean nightNow(Context c, boolean dark) {
        if (dark) return true;
        Calendar k = Calendar.getInstance();
        int m = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        int[] s = Learn.sleep(c, System.currentTimeMillis());
        int from = (s == null ? 23 * 60 : s[0]) - 120, to = s == null ? 7 * 60 : s[1];
        from = ((from % 1440) + 1440) % 1440;
        return from > to ? m >= from || m < to : m >= from && m < to;
    }

    void palette(boolean red) {
        night = red;
        if (red && on("dsRed")) { TXT = 0xFFB56A4A; SUB = 0xFF7D4838; DIM = 0xFF442820; ACC = 0xFFC87D4B; }   // zero-blue warm amber/crimson nightstand mode
        else { TXT = Metro.TEXT; SUB = Metro.SUB; DIM = Metro.DIM; ACC = Metro.ACCENT; }
    }

    // ---------------------------------------------------------------- drawing helpers
    float text(Canvas cv, String s, float x, float y, float size, Typeface tf, int col, boolean right) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(size * sd); p.setColor(col);
        p.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        cv.drawText(s, x, y, p);
        p.setTextAlign(Paint.Align.LEFT);
        return p.measureText(s);
    }

    String fit(String s, float size, Typeface tf, float w) {
        p.setTypeface(tf); p.setTextSize(size * sd);
        if (s == null) return "";
        if (p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** a block: its small heading, then lines; returns the y after it */
    float block(Canvas cv, String head, String[] lines, float x, float y, float w) {
        if (lines == null || lines.length == 0) return y;
        text(cv, head, x, y, 10, mono, ACC, false);
        y += 18 * dp;
        for (String ln : lines) { if (ln == null || ln.isEmpty()) continue; text(cv, fit(ln, 15, light, w), x, y, 15, light, TXT, false); y += 21 * dp; }
        return y + 12 * dp;
    }

    String hm(long t) { return new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", Locale.getDefault()).format(new java.util.Date(t)); }

    String up(String s) { return s == null ? "" : s.toUpperCase(Locale.getDefault()); }

    // ---------------------------------------------------------------- the face
    void draw(Canvas cv, int W, int H, HudRenderer.Data d, boolean dark, String[] charge) {
        palette(nightNow(c, dark));
        hits.clear();
        long now = System.currentTimeMillis();
        long step5 = now / (5 * 60000L);                             // smooth +/-8 dp Lissajous burn-in drift every 5 min
        float ox = (float) Math.sin(step5 * 0.7) * 8f * dp, oy = (float) Math.cos(step5 * 1.1) * 8f * dp;
        cv.save(); cv.translate(ox, oy);
        if (on("dsSkyline")) skyline(cv, W, H);
        float x = 28 * dp, w = W - 56 * dp;
        Calendar k = Calendar.getInstance();
        String time = hm(now);
        // the clock: thin, with the sun's colour as its outline (as on the lock screen)
        float cs = night ? 96 : 84, cy = night ? H * 0.30f : 150 * dp;
        int sunC = !night && Layers.on(c) ? Layers.sunNow(d) : 0;
        if (sunC != 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * dp); p.setTypeface(light); p.setTextSize(cs * sd); p.setColor(sunC); cv.drawText(time, x, cy, p); }
        text(cv, time, x, cy, cs, light, TXT, false);
        String date = new java.text.SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(k.getTime()).toLowerCase(Locale.getDefault());
        text(cv, date, x, cy + 30 * dp, 18, light, SUB, false);
        StringBuilder badge = new StringBuilder();
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) badge.append("DND");
        } catch (Throwable ignored) { }
        long al = Moments.nextAlarm(c);
        if (al > now && al - now < 18 * 3600000L) {
            if (badge.length() > 0) badge.append(" \u00b7 ");
            badge.append("ALM ").append(hm(al));
        }
        String eta = d != null ? LockHome.chargeEta(d.battery, d.charging, d.pwrW, d.fullInMs, now) : "";
        if (!eta.isEmpty()) {
            if (badge.length() > 0) badge.append(" \u00b7 ");
            badge.append(eta);
        }
        float y = cy + 76 * dp;
        if (badge.length() > 0) {
            text(cv, fit(badge.toString(), 10, mono, w), x, cy + 52 * dp, 10, mono, ACC, false);
            y = cy + 80 * dp;
        }
        // Charging Desk Companion strip: live W, °C, Smart Overnight target ETA, 20-seg charge LED bar
        if (charge != null && charge.length >= 6 && on("dsCharge")) {
            y = drawDeskChargeBar(cv, x, y, w, charge, d, now);
        }
        if (night) y = nightBlocks(cv, d, x, y, w, charge, now);
        else y = dayBlocks(cv, d, x, y, w, H, charge, now);
        cv.restore();
    }

    /** Burn-in-safe Charging Desk Companion strip: live wattage, °C thermal, Smart Overnight target, 20-seg LED gauge */
    float drawDeskChargeBar(Canvas cv, float x, float y, float w, String[] charge, HudRenderer.Data d, long now) {
        int pct = -1;
        try { pct = Integer.parseInt(charge[0].replace("%", "").trim()); } catch (Throwable ignored) { }
        if (pct < 0) return y;
        String top = "DESK CHARGE \u00b7 " + charge[0]
                + (charge[2] != null ? " \u00b7 " + charge[2] : "")
                + (!"--".equals(charge[1]) && !"full".equals(charge[1]) ? " \u00b7 ETA " + up(charge[1]) : "");
        boolean hot = charge[2] != null && charge[2].indexOf("HOT") >= 0;
        text(cv, fit(top, 10f, mono, w), x, y, 9.5f, mono, hot ? 0xFFF7768E : ACC, false);
        y += 10 * dp;
        // 20-segment pure-black LED charge bar
        int segs = 20;
        float gap = 3 * dp, sw = (w - (segs - 1) * gap) / segs, sh = 5 * dp;
        int filled = Math.round(pct / 5f);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < segs; i++) {
            float sx = x + i * (sw + gap);
            p.setColor(i < filled ? (hot ? 0xFFF7768E : ACC) : (DIM & 0x00FFFFFF) | 0x55000000);
            cv.drawRect(sx, y, sx + sw, y + sh, p);
        }
        y += sh + 14 * dp;
        String sub = charge[4] != null ? charge[4] : "";
        if (d != null && d.calN > 0) {
            for (int i = 0; i < Math.min(2, d.calN); i++) {
                if (!d.calAll[i] && d.calE[i] > now && d.calT[i] != null) {
                    long m = Math.max(0, (d.calB[i] - now) / 60000L);
                    String ev = (d.calB[i] <= now ? "NOW " : m < 60 ? "IN " + m + "M " : hm(d.calB[i]) + " ") + up(d.calT[i]);
                    sub = sub.isEmpty() ? "NEXT " + ev : sub + " \u00b7 NEXT " + ev;
                    break;
                }
            }
        }
        if (!sub.isEmpty()) {
            text(cv, fit(sub, 10f, mono, w), x, y, 9.5f, mono, SUB, false);
            y += 20 * dp;
        } else {
            y += 8 * dp;
        }
        return y;
    }

    // ---------------------------------------------------------------- night
    float nightBlocks(Canvas cv, HudRenderer.Data d, float x, float y, float w, String[] charge, long now) {
        if (on("dsAlarm")) {
            long al = Moments.nextAlarm(c);
            ArrayList<String> L = new ArrayList<String>();
            if (al > now) {
                long m = (al - now) / 60000;
                L.add("ALARM " + hm(al) + " · " + (m / 60) + " H " + (m % 60) + " MIN SLEEP IF YOU GO NOW");
                long[] su = Terrain.sun(c);
                if (su != null && su[0] > 0) {
                    long rise = su[0] + (su[0] < now ? 86400000L : 0);
                    if (rise > al) L.add("STILL DARK THEN · SUN OVER THE HILLS " + hm(rise));
                }
            } else L.add("NO ALARM SET");
            y = block(cv, "SLEEP", L.toArray(new String[0]), x, y, w);
        }
        if (on("dsDebt")) {
            int debt = Body.sleepDebt(c);
            if (debt != Integer.MIN_VALUE) y = block(cv, "THIS WEEK", new String[]{debt > 20 ? "SLEEP DEBT " + debt / 60 + " H " + debt % 60 + " MIN" : debt < -20 ? "AHEAD ON SLEEP " + (-debt) / 60 + " H " + (-debt) % 60 + " MIN" : "SLEEP ON TRACK"}, x, y, w);
        }
        if (on("dsTomorrow")) y = block(cv, "TOMORROW", tomorrow(now), x, y, w);
        if (on("dsForget")) { String[] f = forget(); if (f.length > 0) y = block(cv, "DON'T FORGET", f, x, y, w); }
        if (on("dsWeek") && Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) y = weekChart(cv, x, y, w);
        if (on("dsCharge")) y = block(cv, "CHARGING", chargeLines(d, charge), x, y, w);
        if (on("dsQuiet")) y = block(cv, "QUIET", quiet(), x, y, w);
        ArrayList<String> sky = new ArrayList<String>();
        if (on("dsMoon")) { long[] mo = Terrain.moon(c); if (mo != null && mo[0] > now && mo[0] - now < 6 * 3600000L) sky.add("MOON OVER THE HILLS " + hm(mo[0])); }
        if (off("dsAurora") && d != null && d.aur >= 1) sky.add("AURORA " + (d.aur == 2 ? "LIKELY" : "POSSIBLE") + (Double.isNaN(d.kp) ? "" : String.format(Locale.US, " · KP %.1f", d.kp)));
        if (off("dsIss") && d != null && d.pass != null && d.pass[0] != null && d.pass[0].visEnd > now && d.pass[0].visStart - now < 12 * 3600000L)
            sky.add(String.format(Locale.US, "ISS %s · %.0f° HIGH", hm(d.pass[0].visStart), d.pass[0].maxEl));
        if (off("dsVoyager")) {
            double km = Astro.voyagerKm(0, now);
            sky.add(String.format(Locale.US, "VOYAGER 1 · %.2f BN KM · %.1f H OF LIGHT", km / 1e9, km / 299792.458 / 3600));
        }
        return block(cv, "SKY", sky.toArray(new String[0]), x, y, w);
    }

    /** for the morning: to-dos tied to a place ("keys @home", "towel @gym") and the devices you usually carry */
    String[] forget() {
        ArrayList<String> L = new ArrayList<String>();
        for (String t : Tasks.open(c)) if (t.contains("@")) { L.add(up(t)); if (L.size() >= 3) break; }
        ArrayList<String> take = new ArrayList<String>();
        for (Devices.D dv : Devices.list()) if (dv.usual() && !take.contains(Devices.shortName(dv.name))) take.add(Devices.shortName(dv.name));
        if (!take.isEmpty()) L.add("TAKE " + up(android.text.TextUtils.join(", ", take.subList(0, Math.min(4, take.size())))));
        return L.toArray(new String[0]);
    }

    /** Sunday night: the week's sleep as seven bars, the usual night as a line */
    float weekChart(Canvas cv, float x, float y, float w) {
        float[] n = Body.nights(c, 7);
        float sum = 0; int k = 0; for (float v : n) if (v > 0) { sum += v; k++; }
        if (k < 3) return y;
        text(cv, "SLEEP THIS WEEK \u00b7 " + String.format(Locale.US, "%.1f H A NIGHT", sum / k / 60f), x, y, 11, mono, ACC, false);
        float top = y + 10 * dp, bh = 56 * dp, bw = Math.min(28 * dp, (w - 6 * 6 * dp) / 7);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 7; i++) {
            float hgt = Math.min(1, n[i] / 600f) * bh, bx = x + i * (bw + 6 * dp);
            p.setColor(n[i] == 0 ? DIM : n[i] < 360 && !night ? 0xFFE0AF68 : SUB);   // short nights amber (not on the muted night face)
            cv.drawRect(bx, top + bh - Math.max(1.5f * dp, hgt), bx + bw, top + bh, p);
        }
        float avg = sum / k / 600f * bh;
        p.setColor(ACC); cv.drawRect(x, top + bh - avg - dp / 2, x + 7 * (bw + 6 * dp) - 6 * dp, top + bh - avg + dp / 2, p);
        return top + bh + 26 * dp;
    }

    /** tomorrow's first timed event: when, where, when to leave (from home, as now's leave-now does), and frost */
    String[] tomorrow(long now) {
        ArrayList<String> L = new ArrayList<String>();
        Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_YEAR, 1);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long t0 = k.getTimeInMillis();
        if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < 5) t0 -= 86400000L;   // after midnight, "tomorrow" is today
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0) {
            android.database.Cursor q = null;
            try {
                android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                android.content.ContentUris.appendId(u, t0); android.content.ContentUris.appendId(u, t0 + 86400000L);
                q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.TITLE,
                        android.provider.CalendarContract.Instances.EVENT_LOCATION, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
                while (q != null && q.moveToNext()) {
                    if (q.getInt(3) != 0) continue;
                    long b = q.getLong(0);
                    if (b < now) continue;
                    String title = q.getString(1), loc = q.getString(2);
                    L.add(hm(b) + " " + up(title));
                    if (loc != null && Moments.placeLike(loc)) {
                        double[] ll = Moments.geocode(c, loc.trim()), home = Places.place(c, "home");
                        if (ll != null && home != null) {
                            float km = (float) Places.metres(home[0], home[1], ll[0], ll[1]) / 1000f;
                            boolean car = Habits.mode() == Habits.M_CAR;
                            int min = (int) Math.ceil(km <= 1.5f ? km * 1.3f / 5f * 60f : car ? km * 1.3f / 40f * 60f + 5 : km * 1.4f / 25f * 60f + 10);
                            if (km > 0.25f) L.add("LEAVE BY " + hm(b - (min + 5) * 60000L) + " · " + up(loc.trim()));
                        } else L.add(up(loc.trim()));
                    }
                    break;
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        if (L.isEmpty()) L.add("NOTHING IN THE CALENDAR BEFORE THE EVENING");
        if (Season.frostAt > t0 && Season.frostAt < t0 + 12 * 3600000L)
            L.add(String.format(Locale.US, "FROST %.0f°", Season.frostT) + (Habits.mode() == Habits.M_CAR ? " · SCRAPE THE CAR" : ""));
        if (Season.snowAt > t0 && Season.snowAt < t0 + 12 * 3600000L) L.add("SNOW IN THE MORNING");
        return L.toArray(new String[0]);
    }

    String[] chargeLines(HudRenderer.Data d, String[] charge) {
        ArrayList<String> L = new ArrayList<String>();
        L.add(charge[0] + ("full".equals(charge[1]) ? " · FULL" : "--".equals(charge[1]) ? "" : " · FULL IN " + up(charge[1])));
        if (charge.length > 2 && charge[2] != null) L.add(charge[2]);
        return L.toArray(new String[0]);
    }

    /** Do Not Disturb, missed calls and unanswered messages: who, never what */
    String[] quiet() {
        ArrayList<String> L = new ArrayList<String>();
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) L.add("DO NOT DISTURB ON");
        } catch (Throwable ignored) { }
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) == 0) {
            android.database.Cursor q = null;
            try {
                q = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI, new String[]{android.provider.CallLog.Calls.CACHED_NAME, android.provider.CallLog.Calls.NUMBER},
                        android.provider.CallLog.Calls.TYPE + "=" + android.provider.CallLog.Calls.MISSED_TYPE + " AND " + android.provider.CallLog.Calls.NEW + "=1", null, android.provider.CallLog.Calls.DATE + " DESC");
                ArrayList<String> who = new ArrayList<String>();
                while (q != null && q.moveToNext() && who.size() < 3) { String n = q.getString(0); who.add(n == null || n.isEmpty() ? q.getString(1) : n); }
                if (q != null && q.getCount() > 0) L.add(q.getCount() + " MISSED · " + up(android.text.TextUtils.join(", ", who)));
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        ArrayList<String> from = new ArrayList<String>();
        for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nReply.length && Link.nReply[i]) {
            String t = Link.hiddenOnLock(c, i) ? (i < Link.nApp.length ? Link.nApp[i] : "") : Link.lockTitle(c, i);
            if (!t.isEmpty() && !from.contains(t)) from.add(t);
        }
        if (!from.isEmpty()) L.add(from.size() + " TO ANSWER · " + up(android.text.TextUtils.join(", ", from.subList(0, Math.min(3, from.size())))));
        return L.toArray(new String[0]);
    }

    // ---------------------------------------------------------------- day
    float dayBlocks(Canvas cv, HudRenderer.Data d, float x, float y, float w, int H, String[] charge, long now) {
        if (on("dsWeather") && d != null && !Float.isNaN(d.wxTemp)) {
            ArrayList<String> L = new ArrayList<String>();
            L.add(String.format(Locale.US, "%.0f° ", d.wxTemp).replace('-', '−') + up(MetroStart.wmo(d.wxCode)));
            String rl = Sky.rainLine(); if (rl != null) L.add(rl);
            Outside.Win win = Outside.window(c, d);
            if (win != null && rl != null) L.add((win.from <= now + 60000L ? "DRY NOW TILL " : "DRY " + hm(win.from) + "–") + hm(win.to));
            y = block(cv, "OUTSIDE", L.toArray(new String[0]), x, y, w);
        }
        if (on("dsNext") && d != null) {
            ArrayList<String> L = new ArrayList<String>();
            for (int i = 0; i < Math.min(2, d.calN); i++) {
                if (d.calAll[i] || d.calE[i] <= now || d.calT[i] == null) continue;
                long m = (d.calB[i] - now) / 60000;
                L.add((d.calB[i] <= now ? "NOW " : m < 60 ? "IN " + m + " MIN " : hm(d.calB[i]) + " ") + up(d.calT[i]));
                Moments.Leave lv = Moments.leave(c, d, false);
                if (lv != null) L.add("LEAVE BY " + hm(lv.by) + " · " + up(lv.mode));
                break;
            }
            y = block(cv, "NEXT", L.toArray(new String[0]), x, y, w);
        }
        if (on("dsFeed")) {
            int n = 0; float y0 = y;
            for (int i = 0; i < Link.nKey.length && n < 3; i++) {
                if (Link.hiddenOnLock(c, i) && i < Link.nVis.length && Link.nVis[i] < 0) continue;   // secret: not at all
                if (n == 0) { text(cv, "NOTIFICATIONS · TAP OPENS AFTER THE UNLOCK", x, y, 10, mono, ACC, false); y += 18 * dp; }
                String a = i < Link.nApp.length ? up(Link.nApp[i]) : "", t = Link.lockTitle(c, i), b = Link.lockText(c, i).replace('\n', ' ');
                text(cv, fit(a + "  " + t + (b.isEmpty() ? "" : " · " + b), 15, light, w), x, y, 15, light, TXT, false);
                hits.add(new Object[]{new RectF(x, y - 18 * dp, x + w, y + 6 * dp), "note", i});
                y += 23 * dp; n++;
            }
            if (n > 0) y += 12 * dp;
            if (y == y0) y = y0;
        }
        if (on("dsMedia") && Link.mediaActive() && Link.mTitle != null) {
            text(cv, "PLAYING", x, y, 10, mono, ACC, false); y += 18 * dp;
            text(cv, fit((Link.mState == 3 ? "▶ " : "‖ ") + Link.mTitle + (Link.mArtist == null ? "" : " · " + Link.mArtist), 15, light, w - 130 * dp), x, y, 15, light, TXT, false);
            String[] keys = {"⏮", Link.mState == 3 ? "⏸" : "▶", "⏭"};
            for (int k = 0; k < 3; k++) {
                float kx = x + w - (3 - k) * 42 * dp;
                text(cv, keys[k], kx + 12 * dp, y, 20, light, k == 1 ? ACC : TXT, false);
                hits.add(new Object[]{new RectF(kx, y - 30 * dp, kx + 42 * dp, y + 14 * dp), "media", k});
            }
            y += 33 * dp;
        }
        if (on("dsToday")) {
            ArrayList<String> L = new ArrayList<String>();
            Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
            long scr = Moments.screen(c, k.getTimeInMillis(), now) / 60000;
            String st = d != null && d.steps >= 0 ? d.steps + " STEPS" : null;
            float wk = Outside.walked(c);
            L.add((st == null ? "" : st + " · ") + (scr / 60) + " H " + (scr % 60) + " MIN ON THE SCREEN" + (d != null && d.unlocks > 0 ? " · " + d.unlocks + " UNLOCKS" : ""));
            if (wk > 0) L.add(String.format(Locale.US, "%.1f KM ON FOOT SO FAR", wk));
            y = block(cv, "TODAY", L.toArray(new String[0]), x, y, w);
        }
        if (on("dsPhone")) {
            ArrayList<String> L = new ArrayList<String>(java.util.Arrays.asList(chargeLines(d, charge)));
            if (charge.length > 3 && charge[3] != null) L.add(charge[3]);
            for (Devices.D dv : Devices.connected()) if (Devices.ears(dv) && dv.battery >= 0) L.add(up(Devices.shortName(dv.name)) + " " + dv.battery + "%");
            y = block(cv, "PHONE", L.toArray(new String[0]), x, y, w);
        }
        if (on("dsWaiting")) {
            ArrayList<String> L = new ArrayList<String>();
            try {
                int pi = Moments.parcel();
                if (pi >= 0) { String win = Moments.window(pi); L.add("PARCEL · " + up(Moments.str(Link.nApp, pi)) + (win == null ? "" : " · " + up(win))); }
                Money.Sub sb = Money.soon(c);
                if (sb != null) L.add(String.format(Locale.US, "%s RENEWS %s", up(sb.shop), up(new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(new java.util.Date(sb.next)))));
                Moments.Rail rl = Moments.rail();
                if (rl != null) L.add("TICKET · " + up(rl.title) + (rl.dep > 0 ? " · " + hm(rl.dep) : ""));
            } catch (Throwable ignored) { }
            y = block(cv, "WAITING", L.toArray(new String[0]), x, y, w);
        }
        return y;
    }

    // ---------------------------------------------------------------- the hills behind
    void skyline(Canvas cv, int W, int H) {
        Terrain.Horizon hz = Terrain.horizon(c);
        if (hz == null) return;
        float base = H - 40 * dp, amp = 9 * dp;                    // degrees of skyline, exaggerated
        android.graphics.Path path = new android.graphics.Path();
        int n = Math.max(2, (int) (W / (3 * dp)));
        for (int i = 0; i <= n; i++) {
            double az = 90 + 180.0 * i / n;                          // east through south to west
            float y = base - Math.max(0, Terrain.at(hz, az)) * amp;
            if (i == 0) path.moveTo(0, y); else path.lineTo(W * i / (float) n, y);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor((DIM & 0xFFFFFF) | 0x90000000);
        cv.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ---------------------------------------------------------------- taps
    /** a tap at (x, y) on the shifted face: true when it hit something */
    boolean tap(float x, float y, final Runnable leave) {
        long step5 = System.currentTimeMillis() / (5 * 60000L);
        x -= (float) Math.sin(step5 * 0.7) * 8f * dp; y -= (float) Math.cos(step5 * 1.1) * 8f * dp;
        for (Object[] h : hits) {
            if (!((RectF) h[0]).contains(x, y)) continue;
            if ("media".equals(h[1])) { int k = (Integer) h[2]; Link.send(c, "media", k == 0 ? "prev" : k == 1 ? "toggle" : "next", 0); return true; }
            if ("note".equals(h[1])) {
                final int i = (Integer) h[2];
                final android.app.PendingIntent pi = i < Link.nIntent.length ? Link.nIntent[i] : null;
                final String pkg = i < Link.nPkg.length ? Link.nPkg[i] : null;
                leave.run();
                UnlockAct.run(c, new Runnable() { public void run() {
                    try {
                        if (pi != null) pi.send();
                        else if (pkg != null) c.startActivity(c.getPackageManager().getLaunchIntentForPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable ignored) { }
                } });
                return true;
            }
        }
        return false;
    }
}
