package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Ordering tracks as a smooth path through key and tempo, for the music library's mixes (KeyLib): the cost of going from one track to the next is its distance
 * on the Camelot wheel (a step round the wheel or to the relative key is 1, further is more) plus how far the tempos are apart (6 % is one unit, half and
 * double time folded together), and three more for the same artist twice running. order() takes a nearest-neighbour path and improves it with 2-opt
 * (reversing stretches while the total drops); chain() picks n tracks that follow each other well; arc() sorts by tempo, calm to lively, and smooths the keys
 * inside each band of a few beats a minute; pick() takes tracks to fill a time. Plain arithmetic, no Android classes (tested).
 */
final class Setlist {
    private Setlist() { }

    static final class Item {
        long id; String cam; double bpm; String artist = ""; long dur;
        Item(long id, String cam, double bpm, String artist, long dur) { this.id = id; this.cam = cam; this.bpm = bpm; this.artist = artist == null ? "" : artist; this.dur = dur; }
    }

    static int num(String cam) { try { return Integer.parseInt(cam.substring(0, cam.length() - 1)); } catch (Throwable t) { return 1; } }

    /** steps on the Camelot wheel: the number's distance round the 12, plus one for the other mode (the relative key, same number, is just that one) */
    static double keyCost(String a, String b) {
        if (a == null || b == null || a.length() < 2 || b.length() < 2) return 3;
        int d = Math.abs(num(a) - num(b)); d = Math.min(d, 12 - d);
        boolean other = a.charAt(a.length() - 1) != b.charAt(b.length() - 1);
        return d + (other ? 1 : 0);
    }

    /** the tempo ratio folded into [0.75, 1.5): half and double time count as the same */
    static double fold(double r) { while (r >= 1.5) r /= 2; while (r < 0.75) r *= 2; return r; }

    static double tempoCost(double a, double b) {
        if (a <= 0 || b <= 0) return 2;
        return Math.abs(Math.log(fold(b / a))) / Math.log(1.06);
    }

    static double cost(Item a, Item b) {
        return keyCost(a.cam, b.cam) + tempoCost(a.bpm, b.bpm) + (!a.artist.isEmpty() && a.artist.equalsIgnoreCase(b.artist) ? 3 : 0);
    }

    static double total(List<Item> p) { double s = 0; for (int i = 1; i < p.size(); i++) s += cost(p.get(i - 1), p.get(i)); return s; }

    /** the tracks as a path from the one at start: nearest neighbour, then 2-opt */
    static ArrayList<Item> order(List<Item> items, int start) {
        ArrayList<Item> left = new ArrayList<Item>(items), path = new ArrayList<Item>();
        if (left.isEmpty()) return path;
        path.add(left.remove(Math.max(0, Math.min(start, left.size() - 1))));
        while (!left.isEmpty()) {
            Item last = path.get(path.size() - 1); int bi = 0; double bc = 1e18;
            for (int i = 0; i < left.size(); i++) { double c = cost(last, left.get(i)); if (c < bc) { bc = c; bi = i; } }
            path.add(left.remove(bi));
        }
        boolean better = true; int rounds = 0;
        while (better && rounds++ < 60) {
            better = false;
            for (int i = 1; i < path.size() - 1; i++) for (int j = i + 1; j < path.size(); j++) {
                double before = cost(path.get(i - 1), path.get(i)) + (j + 1 < path.size() ? cost(path.get(j), path.get(j + 1)) : 0);
                double after = cost(path.get(i - 1), path.get(j)) + (j + 1 < path.size() ? cost(path.get(i), path.get(j + 1)) : 0);
                if (after + 1e-9 < before) { Collections.reverse(path.subList(i, j + 1)); better = true; }
            }
        }
        return path;
    }

    /** n tracks that follow each other well, starting at the one at start: each next is the cheapest still unused */
    static ArrayList<Item> chain(List<Item> pool, int start, int n) {
        ArrayList<Item> left = new ArrayList<Item>(pool), out = new ArrayList<Item>();
        if (left.isEmpty()) return out;
        out.add(left.remove(Math.max(0, Math.min(start, left.size() - 1))));
        while (out.size() < n && !left.isEmpty()) {
            Item last = out.get(out.size() - 1); int bi = 0; double bc = 1e18;
            for (int i = 0; i < left.size(); i++) { double c = cost(last, left.get(i)); if (c < bc) { bc = c; bi = i; } }
            out.add(left.remove(bi));
        }
        return order(out, 0);
    }

    /** the tempo with half and double time folded into [70, 140) */
    static double folded(double bpm) { if (bpm <= 0) return 0; while (bpm >= 140) bpm /= 2; while (bpm < 70) bpm *= 2; return bpm; }

    /** calm to lively: sorted by folded tempo, the keys smoothed inside each band of four beats a minute */
    static ArrayList<Item> arc(List<Item> items) {
        ArrayList<Item> s = new ArrayList<Item>(items);
        Collections.sort(s, new Comparator<Item>() { public int compare(Item a, Item b) { return Double.compare(folded(a.bpm), folded(b.bpm)); } });
        ArrayList<Item> out = new ArrayList<Item>();
        int i = 0;
        while (i < s.size()) {
            int j = i + 1; double b0 = folded(s.get(i).bpm);
            while (j < s.size() && folded(s.get(j).bpm) - b0 <= 4) j++;
            ArrayList<Item> band = new ArrayList<Item>(s.subList(i, j));
            Item prev = out.isEmpty() ? null : out.get(out.size() - 1);
            int st = 0;
            if (prev != null) { double bc = 1e18; for (int k = 0; k < band.size(); k++) { double c = cost(prev, band.get(k)); if (c < bc) { bc = c; st = k; } } }
            out.addAll(order(band, st));
            i = j;
        }
        return out;
    }

    /** tracks from the pool to fill about target ms (within 90 s over), shuffled first so a mix isn't the same each time */
    static ArrayList<Item> pick(List<Item> pool, long target, Random rnd) {
        ArrayList<Item> s = new ArrayList<Item>(pool), out = new ArrayList<Item>();
        Collections.shuffle(s, rnd);
        long sum = 0;
        for (Item it : s) {
            if (sum >= target - 60000L) break;
            if (sum + it.dur > target + 90000L) continue;
            out.add(it); sum += it.dur;
        }
        return out;
    }

    /** the middle of a list of numbers (0 for none) */
    static float median(List<Float> v) {
        if (v.isEmpty()) return 0;
        ArrayList<Float> s = new ArrayList<Float>(v); Collections.sort(s);
        return s.size() % 2 == 1 ? s.get(s.size() / 2) : (s.get(s.size() / 2 - 1) + s.get(s.size() / 2)) / 2f;
    }

    /** a tempo near a cadence within tol (0.06 is 6 %), counting half and double time */
    static boolean near(double cadence, double bpm, double tol) {
        if (cadence <= 0 || bpm <= 0) return false;
        for (double m : new double[]{1, 2, 0.5}) if (Math.abs(cadence - bpm * m) / cadence <= tol) return true;
        return false;
    }
}
