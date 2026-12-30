package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

/**
 * Month's end: where this month's spending is likely to land. What is paid so far, what comes every month and is still to come, the bills that
 * are due, and for each day left a day drawn from your own last weeks, weekend for weekend, six hundred times. The range is the middle seven
 * tenths. Only payments the phone was told of (Spend) count. monthly, ends and pushes are pure (WeekTest).
 */
final class Month {
    private Month() { }
    static final int PLAYS = 600, LEAST = 14; private static final long D = 86400000L;
    static final class Pay { final long at, cents; final String to; Pay(long at, long cents, String to) { this.at = at; this.cents = cents; this.to = to == null ? "" : to; } }

    /** paid to the same one, within a tenth as much, 26 to 33 days after another: it comes every month */
    static boolean monthly(Pay p, List<Pay> all) { for (Pay o : all) { long d = Math.round(Math.abs(o.at - p.at) / (double) D); if (o != p && !p.to.isEmpty() && o.to.equalsIgnoreCase(p.to) && d >= 26 && d <= 33 && Math.abs(o.cents - p.cents) * 10 <= p.cents) return true; } return false; }
    /** what each play adds until the end of the month: [play][days left], running totals. past: {cents, 1 at the weekend} a day; weekend: for each day left; due: {day index, cents} */
    static long[][] ends(List<long[]> past, boolean[] weekend, List<long[]> due, Random r) {
        ArrayList<Long> a = new ArrayList<Long>(), b = new ArrayList<Long>(); for (long[] p : past) (p[1] == 1 ? b : a).add(p[0]); if (a.isEmpty()) a = b; if (b.isEmpty()) b = a;
        long[][] R = new long[PLAYS][weekend.length];
        for (long[] x : R) { long s = 0; for (int i = 0; i < x.length; i++) { ArrayList<Long> from = weekend[i] ? b : a; if (!from.isEmpty()) s += from.get(r.nextInt(from.size())); for (long[] q : due) if (q[0] == i) s += q[1]; x[i] = s; } }
        return R;
    }
    static long quantile(long[][] v, int i, double q) { long[] s = new long[v.length]; for (int k = 0; k < s.length; k++) s[k] = v[k][i]; Arrays.sort(s); return s[(int) Math.min(s.length - 1, q * s.length)]; }
    /** who took most more than by the same day last month: {name, cents more}, or null */
    static Object[] pushes(List<Pay> now, List<Pay> then) {
        java.util.HashMap<String, Long> m = new java.util.HashMap<String, Long>(); for (Pay p : now) m.put(p.to, (m.containsKey(p.to) ? m.get(p.to) : 0) + p.cents); for (Pay p : then) if (m.containsKey(p.to)) m.put(p.to, m.get(p.to) - p.cents);
        String b = null; for (String k : m.keySet()) if (!k.isEmpty() && m.get(k) > 0 && (b == null || m.get(k) > m.get(b))) b = k; return b == null ? null : new Object[]{b, m.get(b)};
    }
    /** "€54.20", "1.234,50 EUR": in cents, 0 when it is no sum */
    static long cents(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d[\\d.,]*").matcher(s == null ? "" : s); if (!m.find()) return 0; String v = m.group().replaceAll("[.,]+$", ""); int k = Math.max(v.lastIndexOf('.'), v.lastIndexOf(',')); boolean part = k >= 0 && v.length() - k - 1 <= 2;
        String whole = (part ? v.substring(0, k) : v).replaceAll("[.,]", ""), rest = part ? (v.substring(k + 1) + "00").substring(0, 2) : "00"; return whole.isEmpty() || whole.length() > 9 ? 0 : Long.parseLong(whole) * 100 + Long.parseLong(rest);
    }

    // ---------------------------------------------------------------- on the phone

    /** sofar: running total by day of the month up to today; ends as above; day: today's (from 1); of: days in the month */
    static final class View { String cur; long[] sofar; long[][] ends; int day, of, known; long low, mid, high, due; Object[] pushes; }
    static View read(Context c) {
        long now = System.currentTimeMillis(), today = Spend.dayStart(now); ArrayList<String[]> L = Spend.log(c); String cur = Spend.usual(L, today - 30 * D); if (cur == null) return null;
        ArrayList<Pay> all = new ArrayList<Pay>(); for (String[] f : L) if (f[2].equals(cur)) all.add(new Pay(Long.parseLong(f[0]), Long.parseLong(f[1]), f[3])); if (all.isEmpty()) return null;
        View v = new View(); v.cur = cur; Calendar k = Calendar.getInstance(); k.setTimeInMillis(today); v.day = k.get(Calendar.DAY_OF_MONTH); v.of = k.getActualMaximum(Calendar.DAY_OF_MONTH); k.set(Calendar.DAY_OF_MONTH, 1); long first = k.getTimeInMillis(); k.add(Calendar.MONTH, -1); long before = k.getTimeInMillis();
        long oldest = now; for (Pay p : all) oldest = Math.min(oldest, p.at); v.known = (int) Math.round((today - Spend.dayStart(oldest)) / (double) D); v.sofar = new long[v.day];
        ArrayList<Pay> mine = new ArrayList<Pay>(), then = new ArrayList<Pay>(); java.util.TreeMap<Integer, long[]> past = new java.util.TreeMap<Integer, long[]>(); for (int i = 1; i <= v.known; i++) { long t = today - i * D + D / 2; past.put(Days.day(t), new long[]{0, Usual.weekend(t) ? 1 : 0}); }
        ArrayList<long[]> due = new ArrayList<long[]>(); java.util.HashSet<String> told = new java.util.HashSet<String>(); int t0 = Days.day(now);
        for (String[] b : Bills.list(c)) { int d = Integer.parseInt(b[0]) - t0 - 1; long s = cents(b[2]); if (s <= 0 || d >= v.of - v.day) continue; told.add(b[1].toLowerCase(java.util.Locale.ROOT)); due.add(new long[]{Math.max(0, d), s}); v.due += s; }
        for (Pay p : all) {
            int dom = (int) Math.round((Spend.dayStart(p.at) - first) / (double) D); if (p.at >= first) { mine.add(p); for (int i = Math.max(0, dom); i < v.day; i++) v.sofar[i] += p.cents; } else if (p.at >= before && p.at < before + (now - first)) then.add(p);
            if (monthly(p, all)) { k.setTimeInMillis(p.at); int d = k.get(Calendar.DAY_OF_MONTH); if (p.at >= before && p.at < first && d > v.day && !told.contains(p.to.toLowerCase(java.util.Locale.ROOT))) { due.add(new long[]{Math.min(v.of, d) - v.day - 1, p.cents}); v.due += p.cents; } }
            else { long[] x = past.get(Days.day(p.at)); if (x != null) x[0] += p.cents; }
        }
        boolean[] we = new boolean[v.of - v.day]; for (int i = 0; i < we.length; i++) we[i] = Usual.weekend(today + (i + 1) * D + D / 2);
        for (java.util.Iterator<long[]> i = due.iterator(); i.hasNext(); ) { long[] q = i.next(); if (q[0] >= we.length) { i.remove(); v.due -= q[1]; } }
        v.ends = ends(new ArrayList<long[]>(past.values()), we, due, new Random(t0)); long s = v.sofar[v.day - 1]; int n = we.length - 1; v.low = n < 0 ? s : s + quantile(v.ends, n, 0.15); v.mid = n < 0 ? s : s + quantile(v.ends, n, 0.5); v.high = n < 0 ? s : s + quantile(v.ends, n, 0.85); v.pushes = v.known >= v.day + 20 ? pushes(mine, then) : null; return v;
    }
    static String say(View v) {
        if (v == null) return "No payments are known. They are read from payment notifications with the model on the phone: Settings \u203a Days & notes \u203a Everyday.";
        String so = Spend.money(v.sofar[v.day - 1], v.cur) + " spent so far"; if (v.known < LEAST) return so + ". For a forecast " + LEAST + " days of payments are needed; there are " + v.known + ".";
        return "Likely " + Spend.money(v.low / 100 * 100, v.cur) + " to " + Spend.money(v.high / 100 * 100, v.cur) + " by the end of the month, " + Spend.money(v.mid / 100 * 100, v.cur) + " in the middle. " + so + (v.due > 0 ? ", " + Spend.money(v.due, v.cur) + " of bills still to come" : "") + "." + (v.pushes == null ? "" : " What pushes it up: " + v.pushes[0] + ", " + Spend.money((Long) v.pushes[1], v.cur) + " more than by this day last month.");
    }
    static boolean asked(String l) { return l.trim().toLowerCase(java.util.Locale.ROOT).matches("(?:the )?month'?s end\\??|(?:how|where) (?:much )?will (?:i|this month|my spending|the month) (?:spend|end|land)(?: up)?(?: (?:this month|by the end of the month))?\\??|spending forecast"); }
}
