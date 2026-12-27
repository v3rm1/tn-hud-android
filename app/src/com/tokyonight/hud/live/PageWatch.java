package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Page watchers: "watch https://shop.example/bike price under 900", "watch https://dam.example level", "watch https://x.example"
 * (tell me when it changes). Every 30 minutes the page is fetched on a background thread, the number after your word (or the first
 * price) is read from its text, and kept (24 readings) as a row with a sparkline. Alerts once when the condition becomes true, or
 * when a watch without a condition sees a different number. "watches" lists them, "stop watching 2" removes one. No API: the page's
 * own text. parse, strip, num, numberAfter and apply are pure (PageWatchTest).
 */
final class PageWatch {
    private PageWatch() { }

    static final class Watch {
        String url = "", key = ""; String op = ""; double th; double last = Double.NaN; long at; boolean met; final ArrayList<Double> hist = new ArrayList<Double>();
        String host() { String h = url.replaceFirst("^https?://(?:www\\.)?", ""); int s = h.indexOf('/'); return s > 0 ? h.substring(0, s) : h; }
    }

    static final Pattern ADD = Pattern.compile("^(?:watch|track|monitor|keep an eye on|tell me when) (https?://\\S+)(?: (?:for|on|the))?(?: (.*))?$");
    static final Pattern COND = Pattern.compile("\\b(under|below|less than|beneath|over|above|more than|exceeds?)\\b ?[€$£]? ?(\\d[\\d.,]*)|([<>]) ?[€$£]? ?(\\d[\\d.,]*)");
    static final Pattern STOP = Pattern.compile("^(?:stop watching|unwatch|forget (?:the )?watch(?:es)?|remove watch) ?(.*)$");

    /** the watch a line asks for, or null */
    static Watch parse(String q) {
        if (q == null) return null;
        Matcher m = ADD.matcher(q.trim().replaceAll("[.!]+$", ""));
        if (!m.matches()) return null;
        Watch w = new Watch(); w.url = m.group(1);
        String rest = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.ROOT);
        Matcher c = COND.matcher(rest);
        if (c.find()) {
            String o = c.group(1) != null ? c.group(1) : c.group(3);
            w.op = o.startsWith("u") || o.startsWith("b") || o.startsWith("l") || o.equals("<") ? "<" : ">";
            w.th = num(c.group(2) != null ? c.group(2) : c.group(4));
            rest = (rest.substring(0, c.start()) + " " + rest.substring(c.end())).trim();
        }
        w.key = rest.replaceAll("\\b(?:is|goes|drops?|falls?|gets?|when|the|a|to|if|it)\\b", " ").replaceAll("\\s+", " ").trim();
        return w;
    }

    static boolean isStop(String q) { return q != null && STOP.matcher(q.trim().toLowerCase(Locale.ROOT)).matches(); }
    static boolean isList(String q) { return q != null && q.trim().toLowerCase(Locale.ROOT).matches("^(?:watches|my watches|what am i watching|list watches|page watches)\\??$"); }

    /** the page's visible text: scripts, styles and tags gone, entities decoded, spaces joined */
    static String strip(String html) {
        if (html == null) return "";
        String s = html.replaceAll("(?is)<(script|style|noscript|svg|head)[^>]*>.*?</\\1>", " ").replaceAll("(?is)<!--.*?-->", " ").replaceAll("(?s)<[^>]+>", " ");
        s = s.replace("&nbsp;", " ").replace("&#160;", " ").replace("&amp;", "&").replace("&euro;", "\u20ac").replace("&pound;", "\u00a3").replace("&#8364;", "\u20ac").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** "1.299,00" -> 1299.0, "1,299.50" -> 1299.5, "39,90" -> 39.9, "40" -> 40; NaN when it is not a number */
    static double num(String s) {
        if (s == null) return Double.NaN;
        s = s.trim().replaceAll("[^0-9.,]", "").replaceAll("[.,]+$", "");
        if (s.isEmpty()) return Double.NaN;
        int dot = s.lastIndexOf('.'), com = s.lastIndexOf(',');
        try {
            if (dot >= 0 && com >= 0) return Double.parseDouble(dot > com ? s.replace(",", "") : s.replace(".", "").replace(',', '.'));
            if (com >= 0) return Double.parseDouble(s.length() - com - 1 <= 2 ? s.replace(',', '.') : s.replace(",", ""));
            if (dot >= 0 && s.indexOf('.') != dot) return Double.parseDouble(s.replace(".", ""));
            if (dot >= 0 && s.length() - dot - 1 == 3 && dot > 0 && s.indexOf('.') == dot) return Double.parseDouble(s.replace(".", ""));
            return Double.parseDouble(s);
        } catch (NumberFormatException bad) { return Double.NaN; }
    }

    static final Pattern NUM = Pattern.compile("\\d[\\d.,]*\\d|\\d");
    static final Pattern PRICE = Pattern.compile("[\u20ac$\u00a3] ?(\\d[\\d.,]*\\d|\\d)|(\\d[\\d.,]*\\d|\\d) ?(?:[\u20ac$\u00a3]|EUR|USD|GBP)");

    /** the number after the keyword (within 80 characters), or the first price when there is no keyword; NaN when none */
    static double numberAfter(String text, String key) {
        if (text == null) return Double.NaN;
        if (key == null || key.isEmpty()) {
            Matcher p = PRICE.matcher(text);
            if (p.find()) return num(p.group(1) != null ? p.group(1) : p.group(2));
            Matcher n = NUM.matcher(text);
            return n.find() ? num(n.group()) : Double.NaN;
        }
        int i = text.toLowerCase(Locale.ROOT).indexOf(key.toLowerCase(Locale.ROOT));
        while (i >= 0) {
            String tail = text.substring(i + key.length(), Math.min(text.length(), i + key.length() + 80));
            Matcher p = PRICE.matcher(tail), n = NUM.matcher(tail);
            if (p.find() && (!n.find() || p.start() <= n.start() + 2)) return num(p.group(1) != null ? p.group(1) : p.group(2));
            n = NUM.matcher(tail);
            if (n.find()) return num(n.group());
            i = text.toLowerCase(Locale.ROOT).indexOf(key.toLowerCase(Locale.ROOT), i + 1);
        }
        return Double.NaN;
    }

    static boolean meets(String op, double v, double th) { return op.equals("<") ? v < th : op.equals(">") ? v > th : false; }

    /** a new reading: updates the watch, and returns what to tell you ("39.9, under 40") or null */
    static String apply(Watch w, double v, long now) {
        if (Double.isNaN(v)) return null;
        boolean was = w.met; double before = w.last;
        w.last = v; w.at = now; w.hist.add(v); while (w.hist.size() > 24) w.hist.remove(0);
        String out = null;
        if (!w.op.isEmpty()) { w.met = meets(w.op, v, w.th); if (w.met && !was) out = fmt(v) + (w.op.equals("<") ? ", under " : ", over ") + fmt(w.th); }
        else if (!Double.isNaN(before) && v != before) out = "changed from " + fmt(before) + " to " + fmt(v);
        return out;
    }

    static String fmt(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.US, "%.2f", v); }

    // ---------------------------------------------------------------------------------------------- the store

    static String encode(Watch w) {
        StringBuilder h = new StringBuilder();
        for (double d : w.hist) { if (h.length() > 0) h.append(','); h.append(d); }
        return w.url + "\t" + w.key + "\t" + w.op + "\t" + w.th + "\t" + w.last + "\t" + w.at + "\t" + (w.met ? 1 : 0) + "\t" + h;
    }

    static Watch decode(String ln) {
        String[] f = ln.split("\t", -1);
        if (f.length < 8) return null;
        try {
            Watch w = new Watch(); w.url = f[0]; w.key = f[1]; w.op = f[2]; w.th = Double.parseDouble(f[3]); w.last = Double.parseDouble(f[4]); w.at = Long.parseLong(f[5]); w.met = f[6].equals("1");
            for (String x : f[7].split(",")) if (!x.isEmpty()) w.hist.add(Double.parseDouble(x));
            return w;
        } catch (NumberFormatException bad) { return null; }
    }

    static ArrayList<Watch> load(Context c) {
        ArrayList<Watch> L = new ArrayList<Watch>();
        for (String ln : Prefs.str(c, "pwList", "").split("\n")) { Watch w = ln.trim().isEmpty() ? null : decode(ln); if (w != null) L.add(w); }
        return L;
    }

    static synchronized void save(Context c, ArrayList<Watch> L) {
        StringBuilder b = new StringBuilder();
        for (Watch w : L) { if (b.length() > 0) b.append('\n'); b.append(encode(w)); }
        Prefs.of(c).edit().putString("pwList", b.toString()).apply();
    }

    // ---------------------------------------------------------------------------------------------- the web (glue)

    static String fetch(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setConnectTimeout(8000); h.setReadTimeout(12000); h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) TN-HUD");
        try {
            String ct = h.getContentType(); String cs = "UTF-8";
            if (ct != null) { Matcher m = Pattern.compile("charset=([\\w-]+)", Pattern.CASE_INSENSITIVE).matcher(ct); if (m.find()) cs = m.group(1); }
            java.io.InputStream in = h.getInputStream();
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0 && b.size() < 800000) b.write(buf, 0, n);
            return b.toString(cs);
        } finally { h.disconnect(); }
    }

    private static volatile long checkedAt; private static volatile boolean busy;

    /** from the background tick: every 30 minutes, each watch once, off the tick's thread */
    static void tick(final Context c0) {
        long now = System.currentTimeMillis();
        if (busy || now - checkedAt < 1800000L) return;
        final ArrayList<Watch> L0 = load(c0);
        if (L0.isEmpty()) return;
        busy = true; checkedAt = now;
        final Context c = c0.getApplicationContext();
        Bg.run(new Runnable() { public void run() {
            try { checkAll(c); } catch (Throwable e) { Incidents.fail(c, "page watch", e); } finally { busy = false; }
        } });
    }

    static void checkAll(Context c) {
        ArrayList<Watch> L = load(c);
        int id = 0;
        for (Watch w : L) {
            id++;
            try {
                double v = numberAfter(strip(fetch(w.url)), w.key);
                String ev = apply(w, v, System.currentTimeMillis());
                if (ev != null) Alerts.notify(c, 7500 + id, w.host() + (w.key.isEmpty() ? "" : " " + w.key), ev);
            } catch (Throwable e) { continue; }                  // a page that is down for a while keeps its last reading
        }
        save(c, L);
    }

    static HomeData.Row row(Context c) {
        ArrayList<Watch> L = load(c);
        if (L.isEmpty()) return null;
        Watch w = null;
        for (Watch x : L) if (x.met) { w = x; break; }
        if (w == null) w = L.get(0);
        HomeData.Row r = new HomeData.Row("watch");
        r.shown = "watch";
        r.value = w.host() + (w.key.isEmpty() ? "" : " " + w.key) + " " + (Double.isNaN(w.last) ? "waiting" : fmt(w.last)) + (w.op.isEmpty() ? "" : " (" + (w.op.equals("<") ? "under " : "over ") + fmt(w.th) + ")");
        r.right = w.met ? "met" : L.size() > 1 ? "+" + (L.size() - 1) : "";
        r.col = w.met ? HomeData.GREEN : HomeData.CYAN;
        if (w.hist.size() >= 2) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (double d : w.hist) { lo = Math.min(lo, d); hi = Math.max(hi, d); }
            r.spark = new float[w.hist.size()];
            for (int i = 0; i < r.spark.length; i++) r.spark[i] = hi > lo ? (float) ((w.hist.get(i) - lo) / (hi - lo)) : 0.5f;
        }
        for (Watch x : L) r.detail.add(new Object[]{x.host() + (x.key.isEmpty() ? "" : " " + x.key) + ": " + (Double.isNaN(x.last) ? "not read yet" : fmt(x.last)), null});
        return r;
    }

    static void run(final Context c, String q, Extra.Out o) {
        if (isList(q)) {
            ArrayList<Watch> L = load(c);
            if (L.isEmpty()) { o.text("Nothing watched. Say: watch https://... price under 40"); return; }
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < L.size(); i++) {
                Watch w = L.get(i);
                b.append(i + 1).append(". ").append(w.host()).append(w.key.isEmpty() ? "" : " " + w.key).append(": ").append(Double.isNaN(w.last) ? "not read yet" : fmt(w.last)).append(w.op.isEmpty() ? " (any change)" : " (" + (w.op.equals("<") ? "under " : "over ") + fmt(w.th) + ")").append('\n');
            }
            o.text(b.toString().trim()); return;
        }
        if (isStop(q)) {
            ArrayList<Watch> L = load(c);
            String arg = STOP.matcher(q.trim().toLowerCase(Locale.ROOT)).replaceFirst("$1").trim();
            if (arg.isEmpty() || arg.equals("all")) { save(c, new ArrayList<Watch>()); o.text("All watches removed."); return; }
            int n = -1; try { n = Integer.parseInt(arg) - 1; } catch (NumberFormatException e) { n = -1; }
            if (n < 0) for (int i = 0; i < L.size(); i++) if (L.get(i).url.contains(arg) || L.get(i).key.contains(arg)) { n = i; break; }
            if (n < 0 || n >= L.size()) { o.text("No such watch. Say \"watches\" for the list."); return; }
            Watch gone = L.remove(n); save(c, L); o.text("Stopped watching " + gone.host() + "."); return;
        }
        final Watch w = parse(q);
        if (w == null) { o.text("Nothing to work out."); return; }
        o.text("Reading " + w.host() + "\u2026");
        final Extra.Out out = o;
        Bg.run(new Runnable() { public void run() {
            try {
                double v = numberAfter(strip(fetch(w.url)), w.key);
                if (Double.isNaN(v)) {
                    out.text("The page loaded but no number " + (w.key.isEmpty() ? "" : "after \"" + w.key + "\" ") + "was found. Try another word from the page, e.g. watch " + w.url + " price");
                    return;
                }
                apply(w, v, System.currentTimeMillis());
                ArrayList<Watch> L = load(c);
                if (L.size() >= 12) { out.text("Twelve watches is the limit: stop one first."); return; }
                L.add(w); save(c, L);
                out.text("Watching " + w.host() + (w.key.isEmpty() ? "" : " " + w.key) + ": now " + fmt(v) + (w.op.isEmpty() ? ". You hear when it changes." : ". You hear when it goes " + (w.op.equals("<") ? "under " : "over ") + fmt(w.th) + ".") + (w.met ? " (already met)" : "") + "\nChecked every 30 minutes.");
            } catch (Throwable e) { out.text("Could not read that page: " + e.getClass().getSimpleName()); }
        } });
    }
}
