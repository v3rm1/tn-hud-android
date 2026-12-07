package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The errand solver (ErrandAct): kinds of errand (a supermarket, a pharmacy, the post …), the branches of each near
 * you (OpenStreetMap, up to 4 nearest each, within 2 km), and the quickest walk that does one of each while it is
 * open, there and back or ending at the last.
 *
 *   the problem  a generalised travelling salesman with time windows: which branch of each kind, and in what order.
 *   exact        up to 10 kinds: dynamic programming over (kinds done, where you are) keeping the earliest time
 *                you can be there done; 2^k x nodes states. A stop closed when you'd arrive (Moods.open: open for the
 *                next hour) can't be used then.
 *   beyond       simulated annealing over the order and the branches (swap two, move one, change a branch), the
 *                cost the time plus an hour per stop that would be closed, cooled from 20 to 0.05 over 40,000 steps.
 *   walking      80 m a minute over the straight line times 1.3; 6 minutes at each stop.
 *   then         BUZZ ME: buzz guidance (Buzz) to each stop in turn, the next starting as you reach one.
 */
final class Errands {
    private Errands() { }
    static final double SPEED = 80, DETOUR = 1.3, DWELL = 6;

    static final String[][] KINDS = {
            {"Supermarket", "nwr[shop~\"^(supermarket|convenience)$\"]"}, {"Pharmacy", "nwr[amenity=pharmacy]"},
            {"Post or parcels", "nwr[amenity~\"^(post_office|parcel_locker)$\"]"}, {"Bakery", "nwr[shop=bakery]"},
            {"Drugstore", "nwr[shop=chemist]"}, {"Cash", "nwr[amenity~\"^(atm|bank)$\"]"}, {"Hardware", "nwr[shop~\"^(doityourself|hardware)$\"]"},
            {"Dry cleaner", "nwr[shop~\"^(dry_cleaning|laundry)$\"]"}, {"Library", "nwr[amenity=library]"}, {"Florist", "nwr[shop=florist]"},
            {"Greengrocer", "nwr[shop=greengrocer]"}, {"Butcher", "nwr[shop=butcher]"}, {"Optician", "nwr[shop=optician]"}, {"Bottle bank", "nwr[amenity=recycling][\"recycling:glass_bottles\"=yes]"},
    };

    static final class Stop { int kind; String name, oh = ""; double lat, lon; }

    interface Open { boolean ok(int node, double minute); }

    // ---------------------------------------------------------------- solving
    /** the best route: node indices in order (node 0 is the start), and [last] the finish minute; null when none.
     *  kindOf[node] (node 0: -1), kinds the number of kinds, t[a][b] minutes between nodes */
    static double[] solveExact(int[] kindOf, int kinds, double[][] t, Open open, boolean back) {
        int n = kindOf.length, full = (1 << kinds) - 1;
        double[][] best = new double[1 << kinds][n];
        int[][] from = new int[1 << kinds][n];
        for (double[] r : best) java.util.Arrays.fill(r, Double.MAX_VALUE);
        best[0][0] = 0;
        for (int mask = 0; mask <= full; mask++) for (int u = 0; u < n; u++) {
            double tu = best[mask][u];
            if (tu == Double.MAX_VALUE) continue;
            for (int v = 1; v < n; v++) {
                int k = kindOf[v];
                if ((mask & (1 << k)) != 0) continue;
                double arrive = tu + t[u][v];
                if (!open.ok(v, arrive)) continue;
                double done = arrive + DWELL;
                int nm = mask | (1 << k);
                if (done < best[nm][v]) { best[nm][v] = done; from[nm][v] = u; }
            }
        }
        int end = -1; double bestT = Double.MAX_VALUE;
        for (int u = 1; u < n; u++) {
            if (best[full][u] == Double.MAX_VALUE) continue;
            double tt = best[full][u] + (back ? t[u][0] : 0);
            if (tt < bestT) { bestT = tt; end = u; }
        }
        if (end < 0) return null;
        double[] route = new double[kinds + 1];
        int mask = full, u = end;
        for (int i = kinds - 1; i >= 0; i--) { route[i] = u; int p = from[mask][u]; mask &= ~(1 << kindOf[u]); u = p; }
        route[kinds] = bestT;
        return route;
    }

    /** cost of an order of nodes: {finish minute, stops closed} */
    static double[] cost(int[] order, double[][] t, Open open, boolean back) {
        double now = 0; int closed = 0; int u = 0;
        for (int v : order) { now += t[u][v]; if (!open.ok(v, now)) closed++; now += DWELL; u = v; }
        if (back) now += t[u][0];
        return new double[]{now, closed};
    }

    static double[] solveAnneal(int[] kindOf, int kinds, double[][] t, Open open, boolean back, java.util.Random rnd) {
        int n = kindOf.length;
        ArrayList<ArrayList<Integer>> byKind = new ArrayList<ArrayList<Integer>>();
        for (int k = 0; k < kinds; k++) byKind.add(new ArrayList<Integer>());
        for (int v = 1; v < n; v++) byKind.get(kindOf[v]).add(v);
        for (ArrayList<Integer> L : byKind) if (L.isEmpty()) return null;
        int[] cur = new int[kinds];
        for (int k = 0; k < kinds; k++) cur[k] = byKind.get(k).get(0);
        for (int i = kinds - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); int x = cur[i]; cur[i] = cur[j]; cur[j] = x; }
        double[] cc = cost(cur, t, open, back);
        double curC = cc[0] + 60 * cc[1];
        int[] best = cur.clone(); double bestC = curC;
        int steps = 40000;
        for (int s = 0; s < steps; s++) {
            double T = 20 * Math.pow(0.05 / 20, s / (double) steps);
            int[] nx = cur.clone();
            int r = rnd.nextInt(3), a = rnd.nextInt(kinds), b = rnd.nextInt(kinds);
            if (r == 0) { int x = nx[a]; nx[a] = nx[b]; nx[b] = x; }
            else if (r == 1) { int x = nx[a]; if (a < b) { System.arraycopy(nx, a + 1, nx, a, b - a); } else if (a > b) { System.arraycopy(nx, b, nx, b + 1, a - b); } nx[b] = x; }
            else { ArrayList<Integer> L = byKind.get(kindOf[nx[a]]); nx[a] = L.get(rnd.nextInt(L.size())); }
            double[] c2 = cost(nx, t, open, back);
            double nc = c2[0] + 60 * c2[1];
            if (nc <= curC || rnd.nextDouble() < Math.exp((curC - nc) / T)) { cur = nx; curC = nc; if (nc < bestC) { bestC = nc; best = nx.clone(); } }
        }
        double[] c3 = cost(best, t, open, back);
        if (c3[1] > 0) return null;
        double[] route = new double[kinds + 1];
        for (int i = 0; i < kinds; i++) route[i] = best[i];
        route[kinds] = c3[0];
        return route;
    }

    static double minutes(double la1, double lo1, double la2, double lo2) { return Transit.metres(la1, lo1, la2, lo2) * DETOUR / SPEED; }

    // ---------------------------------------------------------------- the places
    /** branches of the kinds asked for, up to 4 nearest each, within 2 km (worker thread) */
    static ArrayList<Stop> fetch(double lat, double lon, int[] kinds) throws Exception {
        double la = Math.round(lat * 1000) / 1000.0, lo = Math.round(lon * 1000) / 1000.0;
        StringBuilder q = new StringBuilder("[out:json][timeout:40];(");
        for (int k : kinds) q.append(KINDS[k][1]).append(String.format(Locale.US, "(around:2000,%.3f,%.3f);", la, lo));
        q.append(");out center tags;");
        org.json.JSONArray el = new org.json.JSONObject(Bins.get("https://overpass-api.de/api/interpreter?data=" + Bins.enc(q.toString()))).getJSONArray("elements");
        ArrayList<Stop> all = new ArrayList<Stop>();
        for (int i = 0; i < el.length(); i++) {
            org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
            if (tg == null) continue;
            org.json.JSONObject ce = e.optJSONObject("center");
            double a = ce != null ? ce.optDouble("lat") : e.optDouble("lat"), o = ce != null ? ce.optDouble("lon") : e.optDouble("lon");
            if (Double.isNaN(a)) continue;
            for (int k : kinds) if (matches(k, tg)) {
                Stop s = new Stop(); s.kind = k; s.lat = a; s.lon = o; s.oh = tg.optString("opening_hours", "");
                s.name = tg.optString("name", tg.optString("brand", KINDS[k][0]));
                all.add(s);
            }
        }
        ArrayList<Stop> out = new ArrayList<Stop>();
        for (final int k : kinds) {
            ArrayList<Stop> L = new ArrayList<Stop>();
            for (Stop s : all) if (s.kind == k) L.add(s);
            final double fl = lat, fo = lon;
            java.util.Collections.sort(L, new java.util.Comparator<Stop>() { public int compare(Stop a, Stop b) { return Double.compare(Transit.metres(fl, fo, a.lat, a.lon), Transit.metres(fl, fo, b.lat, b.lon)); } });
            for (int i = 0; i < Math.min(4, L.size()); i++) out.add(L.get(i));
        }
        return out;
    }

    static boolean matches(int k, org.json.JSONObject t) {
        String shop = t.optString("shop"), am = t.optString("amenity");
        switch (k) {
            case 0: return shop.equals("supermarket") || shop.equals("convenience");
            case 1: return am.equals("pharmacy");
            case 2: return am.equals("post_office") || am.equals("parcel_locker");
            case 3: return shop.equals("bakery");
            case 4: return shop.equals("chemist");
            case 5: return am.equals("atm") || am.equals("bank");
            case 6: return shop.equals("doityourself") || shop.equals("hardware");
            case 7: return shop.equals("dry_cleaning") || shop.equals("laundry");
            case 8: return am.equals("library");
            case 9: return shop.equals("florist");
            case 10: return shop.equals("greengrocer");
            case 11: return shop.equals("butcher");
            case 12: return shop.equals("optician");
            case 13: return am.equals("recycling");
        }
        return false;
    }

    /** {route stops in order, finish minute}, null when no order gets every kind done while open */
    static Object[] plan(final double lat, final double lon, final ArrayList<Stop> S, int[] kinds, boolean back, final long startMs) {
        int n = S.size() + 1;
        int[] kindOf = new int[n]; kindOf[0] = -1;
        for (int i = 0; i < S.size(); i++) for (int j = 0; j < kinds.length; j++) if (kinds[j] == S.get(i).kind) kindOf[i + 1] = j;
        double[][] t = new double[n][n];
        for (int a = 0; a < n; a++) for (int b = 0; b < n; b++) {
            double la1 = a == 0 ? lat : S.get(a - 1).lat, lo1 = a == 0 ? lon : S.get(a - 1).lon, la2 = b == 0 ? lat : S.get(b - 1).lat, lo2 = b == 0 ? lon : S.get(b - 1).lon;
            t[a][b] = minutes(la1, lo1, la2, lo2);
        }
        Open open = new Open() { public boolean ok(int node, double minute) {
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(startMs + Math.round(minute * 60000));
            return Moods.open(S.get(node - 1).oh, k) != -1;
        } };
        double[] r = kinds.length <= 10 ? solveExact(kindOf, kinds.length, t, open, back) : solveAnneal(kindOf, kinds.length, t, open, back, new java.util.Random(7));
        if (r == null) return null;
        ArrayList<Stop> route = new ArrayList<Stop>();
        for (int i = 0; i < kinds.length; i++) route.add(S.get((int) r[i] - 1));
        return new Object[]{route, r[kinds.length]};
    }

    // ---------------------------------------------------------------- walking it
    static void walk(Context c, ArrayList<Stop> route) {
        StringBuilder b = new StringBuilder();
        for (Stop s : route) b.append(String.format(Locale.ROOT, "%.6f,%.6f,%s", s.lat, s.lon, s.name.replace(';', ' ').replace(',', ' '))).append(';');
        Prefs.of(c).edit().putString("erStops", b.toString()).apply();
        arrived(c);
    }

    /** the next stop's guidance (Buzz, on arrival); false when there is none left */
    static boolean arrived(Context c) {
        String s = Prefs.of(c).getString("erStops", "");
        if (s.isEmpty()) return false;
        int i = s.indexOf(';');
        String first = s.substring(0, i), rest = s.substring(i + 1);
        Prefs.of(c).edit().putString("erStops", rest).apply();
        String[] f = first.split(",", 3);
        try { Buzz.start(c, Double.parseDouble(f[0]), Double.parseDouble(f[1]), f[2]); } catch (Throwable e) { return false; }
        return true;
    }
}
