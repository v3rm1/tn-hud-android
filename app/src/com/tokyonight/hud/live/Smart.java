package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Four quiet helpers for the home terminal and Ask; each row appears only when it has something to say.
 *
 *   baseline   steps and screen time are kept per day (30 days); late in the day, a figure projected well off your usual
 *              (1.5 times or more, or half or less for steps) gets one row. Nothing shows on a normal day.
 *   battery    the drain over the last 3 hours (samples, a charge clears them) gives when the battery runs out, and the app
 *              that used most of the time; shown below 40 per cent as "lasts until 23:10 . maps 31%"
 *   clipboard  what you just copied, if it is a tracking number, link, address, date or phone number: one row with the
 *              action, for 30 seconds (never anything that looks like a code or password)
 *   what if    "what if I leave at 8:40": which of today's next events you would make or miss
 *
 * The functions without a Context are pure (SmartTest).
 */
final class Smart {
    private Smart() { }

    // ---------------------------------------------------------------------------------------------- baseline

    static final int KEEP = 30;

    /** hist: lines "day steps screenMinutes"; today's line is replaced; the last KEEP days stay */
    static String record(String hist, String day, long steps, long screen) {
        ArrayList<String> L = new ArrayList<String>();
        for (String ln : (hist == null ? "" : hist).split("\n")) { String t = ln.trim(); if (!t.isEmpty() && !t.startsWith(day + " ")) L.add(t); }
        L.add(day + " " + Math.max(0, steps) + " " + Math.max(0, screen));
        while (L.size() > KEEP) L.remove(0);
        StringBuilder b = new StringBuilder();
        for (String t : L) { if (b.length() > 0) b.append('\n'); b.append(t); }
        return b.toString();
    }

    /** one column (1 steps, 2 screen minutes) of the earlier days, not today's, zeros left out */
    static double[] column(String hist, int col, String exceptDay) {
        ArrayList<Double> L = new ArrayList<Double>();
        for (String ln : (hist == null ? "" : hist).split("\n")) {
            String[] f = ln.trim().split(" ");
            if (f.length < 3 || f[0].equals(exceptDay)) continue;
            try { double v = Double.parseDouble(f[col]); if (v > 0) L.add(v); } catch (NumberFormatException bad) { continue; }
        }
        double[] a = new double[L.size()]; for (int i = 0; i < a.length; i++) a[i] = L.get(i);
        return a;
    }

    /** the share of a waking day (07:00 to 23:00) gone, at least a quarter */
    static double dayFraction(int minuteOfDay) { return Math.max(0.25, Math.min(1, (minuteOfDay - 420) / 960.0)); }

    static String times(double r) { String s = String.format(Locale.US, "%.1f", r); return (s.endsWith(".0") ? s.substring(0, s.length() - 2) : s) + "x"; }

    /** "steps 0.4x usual" when today, projected to a whole day, is far from the usual; null on a normal day, with fewer than 5 days, or before 14:00 */
    static String deviation(String name, double[] hist, double today, int minuteOfDay, boolean lowToo) {
        if (hist.length < 5 || minuteOfDay < 14 * 60) return null;
        double mean = 0, sd = 0;
        for (double v : hist) mean += v; mean /= hist.length;
        for (double v : hist) sd += (v - mean) * (v - mean); sd = Math.sqrt(sd / hist.length);
        if (mean < 1) return null;
        double proj = today / dayFraction(minuteOfDay), r = proj / mean;
        if (r >= 1.5 && proj > mean + sd) return name + " " + times(r) + " usual";
        if (lowToo && r <= 0.5 && proj < mean - sd) return name + " " + times(r) + " usual";
        return null;
    }

    // ---------------------------------------------------------------------------------------------- battery

    /** samples "time:percent", the last 3 hours, at least 4 minutes apart; charging or a rise starts again */
    static String sample(String s, long t, int pct, boolean charging) {
        if (charging) return "";
        ArrayList<long[]> L = parse(s);
        if (!L.isEmpty() && pct > L.get(L.size() - 1)[1]) L.clear();
        if (!L.isEmpty() && t - L.get(L.size() - 1)[0] < 240000L) return join(L);
        L.add(new long[]{t, pct});
        while (L.size() > 1 && t - L.get(0)[0] > 3 * 3600000L) L.remove(0);
        return join(L);
    }

    private static ArrayList<long[]> parse(String s) {
        ArrayList<long[]> L = new ArrayList<long[]>();
        for (String x : (s == null ? "" : s).split(",")) {
            String[] f = x.split(":");
            try { if (f.length == 2) L.add(new long[]{Long.parseLong(f[0]), Long.parseLong(f[1])}); } catch (NumberFormatException bad) { continue; }
        }
        return L;
    }

    private static String join(ArrayList<long[]> L) {
        StringBuilder b = new StringBuilder();
        for (long[] x : L) { if (b.length() > 0) b.append(','); b.append(x[0]).append(':').append(x[1]); }
        return b.toString();
    }

    /** per cent an hour over the samples, -1 when there are too few (under 20 minutes, or nothing lost) */
    static double drain(String s) {
        ArrayList<long[]> L = parse(s);
        if (L.size() < 2) return -1;
        long[] a = L.get(0), z = L.get(L.size() - 1);
        long span = z[0] - a[0];
        if (span < 20 * 60000L || a[1] <= z[1]) return -1;
        return (a[1] - z[1]) / (span / 3600000.0);
    }

    /** "lasts until 23:10 . maps 31%"; null above 40 per cent, when the drain is unknown or under 0.5 an hour, or more than 20 hours away */
    static String forecast(int pct, double rate, long now, String app, int share) {
        if (pct > 40 || rate < 0.5) return null;
        long at = now + (long) (pct / rate * 3600000.0);
        if (at - now > 20 * 3600000L) return null;
        return "lasts until " + Tomorrow.hm(at) + (app != null && !app.isEmpty() && share >= 20 ? " \u00b7 " + app + " " + share + "%" : "");
    }

    // ---------------------------------------------------------------------------------------------- clipboard

    static final Pattern TRACK = Pattern.compile("^(?:1Z[0-9A-Z]{16}|[A-Z]{2}\\d{9}[A-Z]{2}|\\d{12,22}|JJD\\d{15,})$");
    static final Pattern URL = Pattern.compile("^https?://\\S{4,380}$");
    static final Pattern PHONE = Pattern.compile("^\\+[0-9][0-9 /().-]{6,18}[0-9]$|^0[0-9][0-9 /().-]{6,16}[0-9]$");
    static final Pattern ADDR = Pattern.compile("^[\\p{L}.' -]{3,40}\\s\\d{1,4}[a-zA-Z]?,?\\s+(?:\\d{4,5}\\s+)?[\\p{L} .-]{2,30}$");
    static final Pattern DATE = Pattern.compile("^(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}\\.\\d{1,2}\\.(?:\\d{2,4})?|\\d{1,2} (?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*(?: \\d{4})?)(?:[ T,]+\\d{1,2}[:.]\\d{2})?$", Pattern.CASE_INSENSITIVE);

    /** {kind, label} for what was copied: track, url, date, address, phone; null for anything else */
    static String[] clipKind(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.isEmpty() || s.length() > 400 || s.indexOf('\n') >= 0) return null;
        if (URL.matcher(s).matches()) return new String[]{"url", "open link"};
        if (s.length() > 120) return null;
        if (TRACK.matcher(s.replace(" ", "")).matches()) return new String[]{"track", "track parcel"};
        if (DATE.matcher(s).matches()) return new String[]{"date", "add to calendar"};
        if (PHONE.matcher(s).matches()) return new String[]{"phone", "call"};
        if (ADDR.matcher(s).matches()) return new String[]{"address", "navigate"};
        return null;
    }

    // ---------------------------------------------------------------------------------------------- what if

    static final Pattern WHATIF = Pattern.compile("^(?:what if|what happens if|if) (?:i )?(?:leave|left|go|set off|head out|depart)(?: at| by| around)? (?:(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?|in (\\d{1,3}) ?(min|minutes|mins|h|hours?))\\??$");

    /** the minute of the day the question is about, or -1 */
    static int parseLeave(String q, int nowMin) {
        if (q == null) return -1;
        Matcher m = WHATIF.matcher(q.trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", ""));
        if (!m.matches()) return -1;
        if (m.group(4) != null) { int n = Integer.parseInt(m.group(4)); return nowMin + (m.group(5).startsWith("h") ? n * 60 : n); }
        int h = Integer.parseInt(m.group(1)), mi = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (m.group(3) != null) { if (h < 1 || h > 12) return -1; h = h % 12 + (m.group(3).equals("pm") ? 12 : 0); }
        return h > 23 || mi > 59 ? -1 : h * 60 + mi;
    }

    /** the next two timed events after now: made, with the minutes to spare, or missed, by how much */
    static ArrayList<String> whatIf(long leaveAt, int travelMin, ArrayList<Tomorrow.Ev> events, long now) {
        ArrayList<String> out = new ArrayList<String>();
        ArrayList<Tomorrow.Ev> E = new ArrayList<Tomorrow.Ev>();
        for (Tomorrow.Ev e : events) if (!e.allDay && e.b >= now) E.add(e);
        java.util.Collections.sort(E, new java.util.Comparator<Tomorrow.Ev>() { public int compare(Tomorrow.Ev a, Tomorrow.Ev b) { return Long.compare(a.b, b.b); } });
        long arrive = leaveAt + travelMin * 60000L;
        out.add("leave " + Tomorrow.hm(leaveAt) + ", " + travelMin + " min on the way, there at " + Tomorrow.hm(arrive));
        if (E.isEmpty()) out.add("no events to make or miss");
        for (int i = 0; i < E.size() && i < 2; i++) {
            Tomorrow.Ev e = E.get(i);
            long spare = (e.b - arrive) / 60000L;
            out.add(spare >= 0 ? "make " + Tomorrow.hm(e.b) + " " + e.t + " with " + spare + " min to spare" : "miss " + Tomorrow.hm(e.b) + " " + e.t + " by " + (-spare) + " min");
        }
        return out;
    }

    // ---------------------------------------------------------------------------------------------- the dial: countdown ring and ghost

    /** the share of the window still to run until at: 1 at the window's start, 0 at the moment; -1 when at is past or further off than the window */
    static float countdown(long now, long at, int windowMin) {
        long left = at - now;
        if (left <= 0 || left > windowMin * 60000L) return -1;
        return left / (windowMin * 60000f);
    }

    /** the start of the next timed event within the window, or 0 */
    static long nextAt(ArrayList<HomeData.Item> items, long now, int windowMin) {
        long best = 0;
        for (HomeData.Item it : items) if (it.id != 0 && !it.allDay && it.at > now && it.at - now <= windowMin * 60000L && (best == 0 || it.at < best)) best = it.at;
        return best;
    }

    /** steps by the hour, three days ("day hour steps" lines): this hour's reading replaces the last */
    static String snapSteps(String s, String day, int hour, long steps) {
        ArrayList<String> L = new ArrayList<String>();
        for (String ln : (s == null ? "" : s).split("\n")) { String t = ln.trim(); if (!t.isEmpty() && !t.startsWith(day + " " + hour + " ")) L.add(t); }
        L.add(day + " " + hour + " " + Math.max(0, steps));
        while (L.size() > 72) L.remove(0);
        StringBuilder b = new StringBuilder();
        for (String t : L) { if (b.length() > 0) b.append('\n'); b.append(t); }
        return b.toString();
    }

    /** the steps at the end of that hour of that day, or -1 */
    static long ghostSteps(String s, String day, int hour) {
        for (String ln : (s == null ? "" : s).split("\n")) {
            String[] f = ln.trim().split(" ");
            if (f.length == 3 && f[0].equals(day) && f[1].equals(String.valueOf(hour))) try { return Long.parseLong(f[2]); } catch (NumberFormatException bad) { return -1; }
        }
        return -1;
    }

    static String yesterday() { Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_YEAR, -1); return String.format(Locale.US, "%04d%02d%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)); }

    /** the rings that carry a ghost in a home view: {ring index (1 middle, 2 inner), series key, value at a full ring}; the same figure, yesterday, by this hour */
    static Object[][] ghostRings(int view) {
        if (view == HomeViews.NOW) return new Object[][]{{1, "smSteps", 10000f}};
        if (view == HomeViews.FOCUS) return new Object[][]{{2, "smDone", 1000f}};
        if (view == HomeViews.OPS) return new Object[][]{{1, "smRam", 100f}, {2, "smDisk", 1000f}};
        return new Object[0][];
    }

    private static final java.util.HashMap<String, long[]> GH = new java.util.HashMap<String, long[]>();

    /** yesterday's value of a series by now of the day, cached a minute; -1 when unknown */
    static synchronized long ghost(Context c, String key) {
        long now = System.currentTimeMillis();
        long[] e = GH.get(key);
        if (e == null || now - e[0] > 60000L) { e = new long[]{now, ghostSteps(Prefs.str(c, key, ""), yesterday(), Calendar.getInstance().get(Calendar.HOUR_OF_DAY))}; GH.put(key, e); }
        return e[1];
    }

    static long ghost(Context c) { return ghost(c, "smSteps"); }

    /** today's open and done tasks as a share of 1000 done, or -1 with no tasks */
    static long donePermille(ArrayList<HomeData.Item> items) {
        int n = 0, done = 0;
        for (HomeData.Item it : items) if (it.kind == HomeData.TASK) { n++; if (it.done) done++; }
        return n == 0 ? -1 : done * 1000L / n;
    }

    private static void rec(Context c, String key, long v, int hour) {
        if (v >= 0) Prefs.of(c).edit().putString(key, snapSteps(Prefs.str(c, key, ""), day(), hour, v)).apply();
    }

    // ---------------------------------------------------------------------------------------------- the phone (glue)

    static volatile long lastSteps = -1;
    private static volatile long recAt;

    static String day() { Calendar k = Calendar.getInstance(); return String.format(Locale.US, "%04d%02d%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)); }

    static int minuteOfDay() { Calendar k = Calendar.getInstance(); return k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE); }

    /** every 4 minutes or so, from the background tick: the battery sample and today's figures */
    static void tick(Context c) {
        try {
            Replay.tick(c);
            PageWatch.tick(c);
            PcBus.poll(c);
            PreAnswer.tick(c);
            Demo.refresh(c);
            long now = System.currentTimeMillis();
            if (now - recAt < 240000L) return;
            recAt = now;
            Intent b = c.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int lv = b.getIntExtra("level", -1), sc = b.getIntExtra("scale", 100), st = b.getIntExtra("status", 0);
                boolean chg = st == 2 || st == 5;
                if (lv >= 0) Prefs.of(c).edit().putString("smBat", sample(Prefs.str(c, "smBat", ""), now, lv * 100 / Math.max(1, sc), chg)).apply();
            }
            int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            rec(c, "smSteps", lastSteps, hr);
            rec(c, "smDone", donePermille(HomeData.events(c)), hr);
            HudRenderer.Data hd = HudBus.data;
            if (hd != null) { rec(c, "smRam", Math.round(hd.ramPct), hr); if (hd.total > 0) rec(c, "smDisk", Math.round(1000f * (1f - hd.free / (float) hd.total)), hr); }
            long sm = LeftBox.screenMinToday(c);
            if (lastSteps >= 0 || sm > 0) Prefs.of(c).edit().putString("smHist", record(Prefs.str(c, "smHist", ""), day(), Math.max(0, lastSteps), sm)).apply();
        } catch (Throwable e) { Incidents.fail(c, "smart tick", e); }
    }

    /** the app that used most of the last 3 hours (not TN-HUD, not the launcher): {label, share per cent}, or null */
    static String[] topApp(Context c) {
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (um == null) return null;
            long now = System.currentTimeMillis();
            java.util.Map<String, android.app.usage.UsageStats> m = um.queryAndAggregateUsageStats(now - 3 * 3600000L, now);
            long total = 0, best = 0; String bp = null;
            for (java.util.Map.Entry<String, android.app.usage.UsageStats> e : m.entrySet()) {
                long t = e.getValue().getTotalTimeInForeground();
                if (e.getKey().equals(c.getPackageName()) || e.getKey().contains("launcher") || e.getKey().contains("systemui")) continue;
                total += t; if (t > best) { best = t; bp = e.getKey(); }
            }
            if (bp == null || total <= 0) return null;
            String label = bp;
            try { label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(bp, 0)).toString().toLowerCase(Locale.ROOT); } catch (Throwable bad) { label = bp; }
            return new String[]{label, String.valueOf(best * 100 / total)};
        } catch (Throwable e) { return null; }
    }

    private static volatile long fcAt; private static volatile String fcText;

    /** the rows: battery forecast, baseline, the clipboard chip; empty most of the time */
    static ArrayList<HomeData.Row> rows(final Context c, HudRenderer.Data d) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        if (c == null) return R;
        try {
            if (d != null && d.steps >= 0) lastSteps = d.steps;
            long now = System.currentTimeMillis();
            if (d != null && !d.charging && d.battery <= 40) {
                if (now - fcAt > 120000L) {
                    fcAt = now;
                    String[] ta = topApp(c);
                    fcText = forecast(d.battery, drain(Prefs.str(c, "smBat", "")), now, ta == null ? null : ta[0], ta == null ? 0 : Integer.parseInt(ta[1]));
                }
                if (fcText != null) { HomeData.Row r = new HomeData.Row("battery"); r.value = fcText; r.right = d.battery + "%"; r.col = HomeData.ORANGE; R.add(r); }
            }
            if (Prefs.of(c).getBoolean("smBase", true)) {
                String h = Prefs.str(c, "smHist", ""), today = day();
                long sm = LeftBox.screenMinToday(c);
                String a = lastSteps < 0 ? null : deviation("steps", column(h, 1, today), lastSteps, minuteOfDay(), true);
                String b = sm <= 0 ? null : deviation("screen time", column(h, 2, today), sm, minuteOfDay(), false);
                String s = a != null ? a : b;
                if (s != null) { HomeData.Row r = new HomeData.Row("baseline"); r.value = s + (a != null && b != null ? " \u00b7 " + b : ""); r.col = HomeData.ORANGE; R.add(r); }
            }
            HomeData.Row cr = clipRow(c);
            if (cr != null) R.add(cr);
        } catch (Throwable e) { Incidents.fail(c, "smart rows", e); }
        return R;
    }

    /** the newest non-sensitive clip, if it is under 30 seconds old and has an action */
    static HomeData.Row clipRow(final Context c) {
        if (!Prefs.of(c).getBoolean("smClip", true)) return null;
        ArrayList<ClipVault.Entry> L = ClipVault.list(c);
        if (L.isEmpty()) return null;
        final ClipVault.Entry e = L.get(0);
        if (e.sensitive || System.currentTimeMillis() - e.at > 30000L) return null;
        final String[] k = clipKind(e.text);
        if (k == null) return null;
        HomeData.Row r = new HomeData.Row("clip");
        r.value = k[1] + " \u00b7 " + (e.text.length() > 28 ? e.text.substring(0, 27) + "\u2026" : e.text); r.col = HomeData.GREEN;
        r.open = new Runnable() { public void run() { act(c, k[0], e.text.trim()); } };
        return r;
    }

    static void act(Context c, String kind, String text) {
        try {
            Intent i;
            if (kind.equals("url")) i = new Intent(Intent.ACTION_VIEW, Uri.parse(text));
            else if (kind.equals("track")) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://parcelsapp.com/en/tracking/" + Uri.encode(text.replace(" ", ""))));
            else if (kind.equals("phone")) i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(text)));
            else if (kind.equals("address")) i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(text)));
            else i = new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI).putExtra("title", "");
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable e) { Incidents.fail(c, "clip action", e); }
    }

    /** Ask: "what if I leave at 8:40"; null when q is not such a question */
    static String answer(Context c, String q) {
        int nowMin = minuteOfDay();
        int lm = parseLeave(q, nowMin);
        if (lm < 0) { String h = Handoff.answer(c, q); return h != null ? h : Replay.answer(c, q); }
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long leaveAt = k.getTimeInMillis() + lm * 60000L;
        ArrayList<Tomorrow.Ev> E = new ArrayList<Tomorrow.Ev>();
        for (HomeData.Item it : HomeData.events(c)) if (it.id != 0 && !it.allDay) E.add(new Tomorrow.Ev(it.at, it.end, false, it.title));
        int travel = 30; boolean known = false;
        int usual = Commute.leaveMin(c);
        long first = Long.MAX_VALUE; for (Tomorrow.Ev e : E) if (e.b >= System.currentTimeMillis() && e.b < first) first = e.b;
        if (usual >= 0 && first != Long.MAX_VALUE) { int t = (int) ((first - k.getTimeInMillis()) / 60000L) - usual; if (t >= 5 && t <= 120) { travel = t; known = true; } }
        StringBuilder b = new StringBuilder();
        for (String s : whatIf(leaveAt, travel, E, System.currentTimeMillis())) b.append(s).append('\n');
        if (!known) b.append("(30 min assumed: no usual leaving time yet)");
        return b.toString().trim();
    }
}
