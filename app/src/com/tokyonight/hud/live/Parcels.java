package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parcels on the way, read from notifications: a carrier's own app (DHL, DPD, Hermes, UPS, GLS, FedEx, Amazon) or a
 * mail about a shipment (Gmail's notification carries the subject and the first lines). Each parcel keeps its carrier,
 * tracking number when one is given, the last status line, and the delivery window when the text names one ("today
 * 10:00 - 12:00", "morgen zwischen 9:30 und 13:30"). They are kept (pref prParcels, one per line) after the
 * notification is cleared, dropped 12 hours after "delivered" or after 5 days without news. The home shows them as a
 * dock row (parcels) and, with a window today, as a card on the timeline at its start; a tap opens the carrier's app,
 * else its tracking page.
 */
final class Parcels {
    private Parcels() { }

    static final class P {
        String carrier, id, status, pkg; long from, to, seen; boolean delivered;
        String key() { return carrier + ":" + id; }
    }

    /** {name, package-name fragment, tracking page prefix ("" when none)} */
    static final String[][] CARRIERS = {
        {"dhl", "dhl", "https://www.dhl.de/de/privatkunden/pakete-empfangen/verfolgen.html?piececode="},
        {"dpd", "dpd", "https://tracking.dpd.de/status/de_DE/parcel/"},
        {"hermes", "hermes", "https://www.myhermes.de/empfangen/sendungsverfolgung/sendungsinformation#"},
        {"ups", "com.ups", "https://www.ups.com/track?tracknum="},
        {"gls", "gls", "https://gls-group.com/DE/de/paketverfolgung?match="},
        {"fedex", "fedex", "https://www.fedex.com/fedextrack/?trknbr="},
        {"amazon", "amazon.mshop", ""},
    };

    static final Pattern SHIP = Pattern.compile("(?i)\\b(parcel|package|shipment|shipped|delivery|delivered|out for delivery|tracking|sendung|paket|päckchen|zustellung|zugestellt|lieferung|geliefert|unterwegs)\\b");
    static final Pattern DONE = Pattern.compile("(?i)\\b(delivered|zugestellt|geliefert|abgeholt|picked up|in der filiale abgeholt)\\b");
    static final Pattern[] TRACK = {
        Pattern.compile("\\b(JJD\\d{10,24})\\b"), Pattern.compile("\\b(1Z[0-9A-Z]{16})\\b"), Pattern.compile("\\b(00\\d{18})\\b"),
        Pattern.compile("\\b([A-Z]{2}\\d{9}[A-Z]{2})\\b"), Pattern.compile("\\b(\\d{11,20})\\b"),
    };
    static final Pattern WINDOW = Pattern.compile("(\\d{1,2})[:.](\\d{2})\\s*(?:-|–|bis|to|und|and)\\s*(\\d{1,2})[:.](\\d{2})");
    static final Pattern TOMORROW = Pattern.compile("(?i)\\b(tomorrow|morgen)\\b");

    /** the carrier a notification is from (its package, or a carrier named in its text), or null */
    static String carrier(String pkg, String text) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        for (String[] k : CARRIERS) if (p.contains(k[1])) return k[0];
        if (!SHIP.matcher(text).find()) return null;
        String t = text.toLowerCase(Locale.ROOT);
        for (String[] k : CARRIERS) if (Pattern.compile("\\b" + k[0] + "\\b").matcher(t).find()) return k[0];
        return null;
    }

    /** the tracking number: a carrier's own form anywhere (JJD…, 1Z…, 00 + 18 digits, a postal code), or a plain run of 11
     *  to 20 digits only within 80 characters of the carrier's name (else an order or phone number in a mail would do) */
    static String track(String text) { return track(text, null); }

    static String track(String text, String carrier) {
        for (int k = 0; k < TRACK.length - 1; k++) { Matcher m = TRACK[k].matcher(text); if (m.find()) return m.group(1); }
        Matcher m = TRACK[TRACK.length - 1].matcher(text);
        String low = text.toLowerCase(Locale.ROOT);
        while (m.find()) {
            if (carrier == null) return m.group(1);
            int at = low.indexOf(carrier);
            while (at >= 0) { if (Math.abs(at - m.start()) <= 80) return m.group(1); at = low.indexOf(carrier, at + 1); }
        }
        return null;
    }

    /** the delivery window named in the text, {from, to} in wall time, or null; today unless it says tomorrow */
    static long[] window(String text, long now) {
        Matcher m = WINDOW.matcher(text);
        if (!m.find()) return null;
        int h0 = Integer.parseInt(m.group(1)), m0 = Integer.parseInt(m.group(2)), h1 = Integer.parseInt(m.group(3)), m1 = Integer.parseInt(m.group(4));
        if (h0 > 23 || h1 > 23 || m0 > 59 || m1 > 59) return null;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        if (TOMORROW.matcher(text).find()) k.add(Calendar.DAY_OF_YEAR, 1);
        k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        k.set(Calendar.HOUR_OF_DAY, h0); k.set(Calendar.MINUTE, m0); long a = k.getTimeInMillis();
        k.set(Calendar.HOUR_OF_DAY, h1); k.set(Calendar.MINUTE, m1); long b = k.getTimeInMillis();
        return b > a ? new long[]{a, b} : null;
    }

    // ---------------------------------------------------------------- the list

    static ArrayList<P> load(SharedPreferences sp) {
        ArrayList<P> L = new ArrayList<P>();
        for (String ln : sp.getString("prParcels", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length < 8) continue;
            try {
                P p = new P(); p.carrier = f[0]; p.id = f[1]; p.status = f[2]; p.from = Long.parseLong(f[3]); p.to = Long.parseLong(f[4]);
                p.seen = Long.parseLong(f[5]); p.delivered = "1".equals(f[6]); p.pkg = f[7];
                L.add(p);
            } catch (NumberFormatException ignored) { }
        }
        return L;
    }

    static void save(SharedPreferences sp, ArrayList<P> L) {
        StringBuilder b = new StringBuilder();
        for (P p : L) b.append(p.carrier).append('\t').append(p.id).append('\t').append(p.status.replace('\t', ' ').replace('\n', ' ')).append('\t')
                .append(p.from).append('\t').append(p.to).append('\t').append(p.seen).append('\t').append(p.delivered ? "1" : "0").append('\t').append(p.pkg).append('\n');
        sp.edit().putString("prParcels", b.toString()).apply();
    }

    static volatile long scannedAt; static volatile String sig = "";

    /** read the notifications up now into the kept list (when they changed), drop the old ones, and return it */
    static synchronized ArrayList<P> list(Context c) {
        SharedPreferences sp = Prefs.of(c);
        ArrayList<P> L = load(sp);
        long now = System.currentTimeMillis();
        java.util.HashSet<String> gone = gone(sp, now);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Link.nKey.length; i++) s.append(Link.nKey[i]).append(i < Link.nText.length ? Link.nText[i] : "").append('|');
        boolean changed = false;
        if (!s.toString().equals(sig) || now - scannedAt > 600000L) {
            sig = s.toString(); scannedAt = now;
            for (int i = 0; i < Link.nKey.length; i++) {
                String pkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
                String title = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i] : "", text = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
                String all = title + " " + text;
                String car = carrier(pkg, all);
                if (car == null) continue;
                String id = track(all, car);
                if (id == null && !SHIP.matcher(all).find()) continue;   // the carrier's app, but an offer or a survey
                if (id == null) id = "#" + Integer.toHexString(title.hashCode());   // no number given: one parcel per subject
                if (gone.contains(car + ":" + id)) continue;           // marked received by hand
                P p = null;
                for (P q : L) if (q.carrier.equals(car) && q.id.equals(id)) p = q;
                if (p == null) { p = new P(); p.carrier = car; p.id = id; L.add(p); }
                String st = (title.isEmpty() ? text : title + (text.isEmpty() ? "" : ": " + text)).trim();
                if (st.length() > 140) st = st.substring(0, 140);
                if (!st.equals(p.status)) { p.status = st; p.seen = now; changed = true; }
                if (p.seen == 0) p.seen = now;
                p.pkg = pkg;
                boolean dn = DONE.matcher(all).find();
                if (dn != p.delivered) { p.delivered = dn; changed = true; }
                long[] w = window(all, now);
                if (w != null && (w[0] != p.from || w[1] != p.to)) { p.from = w[0]; p.to = w[1]; changed = true; }
            }
        }
        for (int i = L.size() - 1; i >= 0; i--) {
            P p = L.get(i);
            if ((p.delivered && now - p.seen > 12 * 3600000L) || now - p.seen > 5 * 86400000L) { L.remove(i); changed = true; }
        }
        if (changed) save(sp, L);
        return L;
    }

    /** parcels marked received by hand (pref prGone: "carrier:id\tat" lines, kept two weeks), so their notification doesn't bring them back */
    static java.util.HashSet<String> gone(SharedPreferences sp, long now) {
        java.util.HashSet<String> g = new java.util.HashSet<String>();
        for (String ln : sp.getString("prGone", "").split("\n")) {
            String[] f = ln.split("\t");
            try { if (f.length == 2 && now - Long.parseLong(f[1]) < 14 * 86400000L) g.add(f[0]); } catch (NumberFormatException ignored) { }
        }
        return g;
    }

    /** "mark received": off the list now, and not brought back by its notification or mail */
    static synchronized void received(Context c, P p) {
        SharedPreferences sp = Prefs.of(c);
        ArrayList<P> L = load(sp);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).key().equals(p.key())) L.remove(i);
        save(sp, L);
        StringBuilder b = new StringBuilder(p.key()).append('\t').append(System.currentTimeMillis());
        long now = System.currentTimeMillis();
        for (String ln : sp.getString("prGone", "").split("\n")) {
            String[] f = ln.split("\t");
            try { if (f.length == 2 && now - Long.parseLong(f[1]) < 14 * 86400000L && !f[0].equals(p.key())) b.append('\n').append(ln); } catch (NumberFormatException ignored) { }
        }
        sp.edit().putString("prGone", b.toString()).apply();
    }

    /** what a tap on a parcel opens: the carrier's app when it is installed, else its tracking page */
    static Intent open(Context c, P p) {
        try {
            if (p.pkg != null && !p.pkg.isEmpty() && carrier(p.pkg, "") != null) {
                Intent i = c.getPackageManager().getLaunchIntentForPackage(p.pkg);
                if (i != null) return i;
            }
        } catch (Throwable ignored) { }
        for (String[] k : CARRIERS) if (k[0].equals(p.carrier) && !k[2].isEmpty() && !p.id.startsWith("#"))
            return new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(k[2] + android.net.Uri.encode(p.id)));
        if (p.pkg != null && !p.pkg.isEmpty()) { Intent i = c.getPackageManager().getLaunchIntentForPackage(p.pkg); if (i != null) return i; }   // the mail it came in
        return null;
    }

    static String line(P p) {
        String w = p.to > System.currentTimeMillis() ? "  " + Day.hm(p.from) + "–" + Day.hm(p.to) : "";
        return p.carrier + (p.id.startsWith("#") ? "" : " " + p.id) + (p.delivered ? "  delivered" : w) + "  " + p.status;
    }

    /** the dock's row, or null with nothing on the way */
    static HomeData.Row row(final Context c, final MetroStart ms) {
        ArrayList<P> L = list(c);
        if (L.isEmpty()) return null;
        long now = System.currentTimeMillis(), end = HomeData.dayStart() + 86400000L;
        HomeData.Row r = new HomeData.Row("parcels");
        P soon = null; int open = 0;
        for (P p : L) {
            if (!p.delivered) open++;
            if (!p.delivered && p.to > now && p.from < end && (soon == null || p.from < soon.from)) soon = p;
        }
        if (soon != null) {
            r.value = soon.carrier + " today " + Day.hm(soon.from) + "–" + Day.hm(soon.to) + (open > 1 ? "  +" + (open - 1) : "");
            r.right = soon.from > now ? Ops.dur(soon.from - now) : "now"; r.col = HomeData.ORANGE;
        } else if (open > 0) { r.value = open + (open == 1 ? " parcel" : " parcels") + " on the way"; r.col = Metro.TEXT; }
        else { r.value = L.size() == 1 ? L.get(0).carrier + " delivered" : L.size() + " delivered"; r.col = HomeData.GREEN; }
        for (final P p : L) {
            r.detail.add(new Object[]{line(p), new Runnable() { public void run() { Intent i = open(c, p); if (i != null && ms != null) ms.startIntent(i); } },
                    new Runnable() { public void run() { received(c, p); } }});   // swipe the line left: received
            r.detail.add(new Object[]{"  mark " + p.carrier + (p.id.startsWith("#") ? "" : " " + p.id) + " received", new Runnable() { public void run() {
                received(c, p); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); } }});
        }
        final P first = soon != null ? soon : L.get(0);
        r.open = new Runnable() { public void run() { Intent i = open(c, first); if (i != null && ms != null) ms.startIntent(i); } };
        return r;
    }

    /** a card on the timeline for each delivery window still to come today */
    static ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> out = new ArrayList<HomeData.Item>();
        long now = System.currentTimeMillis(), end = HomeData.dayStart() + 86400000L;
        for (final P p : list(c)) {
            if (p.delivered || p.to <= now || p.from >= end) continue;
            HomeData.Item it = new HomeData.Item(); it.kind = HomeData.PARCEL; it.col = HomeData.ORANGE;
            it.at = p.from; it.end = p.to; it.title = p.carrier + " delivery"; it.sub = "until " + Day.hm(p.to) + (p.id.startsWith("#") ? "" : " · " + p.id);
            it.open = new Runnable() { public void run() { Intent i = open(c, p); if (i != null && ms != null) ms.startIntent(i); } };
            out.add(it);
        }
        return out;
    }
}
