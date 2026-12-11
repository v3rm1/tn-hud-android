package com.tokyonight.hud.live;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Find on a page (the back bar's "find"): the page's texts in reading order, the next one that contains what was typed
 * (ignoring case and accents; failing that, every word of it in any order), scrolled into view and flashed. Enter steps
 * to the next match. Pages drawn as one picture (a canvas) have no texts to search; searchable() says so first.
 */
final class PageFind {
    private PageFind() { }

    static void texts(View v, ArrayList<TextView> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView && !(v instanceof android.widget.EditText)) { CharSequence t = ((TextView) v).getText(); if (t != null && t.length() > 0) out.add((TextView) v); }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) texts(g.getChildAt(i), out); }
    }

    static ArrayList<TextView> all(Activity a) {
        ArrayList<TextView> out = new ArrayList<TextView>();
        View c = a.findViewById(android.R.id.content);
        if (c != null) texts(c, out);
        return out;
    }

    static boolean searchable(Activity a) { return all(a).size() >= 3; }

    static String norm(CharSequence s) {
        return java.text.Normalizer.normalize(s.toString(), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    static boolean match(String text, String q) {
        if (text.contains(q)) return true;
        for (String w : q.split("\\s+")) if (!w.isEmpty() && !text.contains(w)) return false;
        return q.trim().length() > 0;
    }

    /** the match after index 'after' (wrapping), scrolled to and flashed; its index, or -1 */
    static int next(Activity a, String query, int after) {
        String q = norm(query).trim();
        if (q.length() < 2) return -1;
        ArrayList<TextView> L = all(a);
        for (int k = 1; k <= L.size(); k++) {
            int i = (after + k) % L.size();
            if (i < 0) i += L.size();
            if (!match(norm(L.get(i).getText()), q)) continue;
            show(L.get(i));
            return i;
        }
        Metro.toast(a, "Not on this page");
        return -1;
    }

    static void show(final TextView t) {
        View p = t;
        while (p.getParent() instanceof View && !(p.getParent() instanceof ScrollView)) p = (View) p.getParent();
        if (p.getParent() instanceof ScrollView) {
            final ScrollView sv = (ScrollView) p.getParent();
            int y = 0; View v = t;
            while (v != sv && v != null) { y += v.getTop(); v = v.getParent() instanceof View ? (View) v.getParent() : null; }
            sv.smoothScrollTo(0, Math.max(0, y - sv.getHeight() / 3));
        }
        final int col = t.getCurrentTextColor();
        t.setTextColor(Metro.ACCENT);
        t.animate().cancel();
        t.setAlpha(0.4f); t.animate().alpha(1f).setDuration(Motion.on(t.getContext()) ? 400 : 0).start();
        t.postDelayed(new Runnable() { public void run() { t.setTextColor(col); } }, 1600);
        t.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
    }
}
