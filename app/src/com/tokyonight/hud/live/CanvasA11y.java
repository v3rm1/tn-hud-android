package com.tokyonight.hud.live;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * TalkBack for the pages that draw themselves on a canvas (PageView and HudView). Every tap area a page registers in
 * its hits becomes a button, labelled with the text drawn inside it, so a screen reader reads "Pause, button" where
 * it used to find one unlabelled view. label() is pure.
 */
final class CanvasA11y {
    private CanvasA11y() { }

    /** the hits of a canvas page, which also remembers the text drawn in the frame: {x, y, text}; clearing the hits clears it */
    static final class Hits extends ArrayList<Object[]> {
        final ArrayList<Object[]> said = new ArrayList<Object[]>();
        @Override public void clear() { super.clear(); said.clear(); }
        void say(float x, float y, String s) { if (s != null && s.length() > 0 && said.size() < 400) said.add(new Object[]{x, y, s.length() > 80 ? s.substring(0, 80) : s}); }
    }

    /** the text drawn inside the area, top to bottom then left to right, joined; "" when none */
    static String label(float l, float t, float r, float b, List<Object[]> said) {
        ArrayList<Object[]> in = new ArrayList<Object[]>();
        for (Object[] s : said) {
            float x = (Float) s[0], y = (Float) s[1];
            if (x >= l - 2 && x <= r + 2 && y >= t && y <= b + 4) in.add(s);
        }
        Collections.sort(in, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] c) {
                int dy = Math.round(((Float) a[1] - (Float) c[1]) / 6f);
                return dy != 0 ? dy : Float.compare((Float) a[0], (Float) c[0]);
            }
        });
        StringBuilder sb = new StringBuilder();
        for (Object[] s : in) { if (sb.length() > 0) sb.append(", "); sb.append(((String) s[2]).trim()); if (sb.length() > 160) break; }
        return sb.toString().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    /** the text on the page outside any button, top to bottom, for the screen reader to read as the page itself */
    static String page(List<Object[]> hits, List<Object[]> said) {
        ArrayList<Object[]> free = new ArrayList<Object[]>();
        for (Object[] s : said) {
            boolean inside = false;
            float x = (Float) s[0], y = (Float) s[1];
            for (Object[] h : hits) { float[] r = (float[]) h[2]; if (x >= r[0] - 2 && x <= r[2] + 2 && y >= r[1] && y <= r[3] + 4) { inside = true; break; } }
            if (!inside) free.add(s);
        }
        return label(-1e9f, -1e9f, 1e9f, 1e9f, free);
    }

    /** makes v's hits readable and clickable for a screen reader */
    static void attach(final View v, final Hits hits) {
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        final AccessibilityNodeProvider p = new AccessibilityNodeProvider() {
            int focus = -1;

            @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                AccessibilityNodeInfo n;
                if (id == AccessibilityNodeProvider.HOST_VIEW_ID) {
                    n = AccessibilityNodeInfo.obtain(v);
                    v.onInitializeAccessibilityNodeInfo(n);
                    for (int i = 0; i < hits.size(); i++) n.addChild(v, i);
                    ArrayList<Object[]> rects = new ArrayList<Object[]>();
                    for (Object[] h : hits) { RectF a = (RectF) h[0]; rects.add(new Object[]{null, null, new float[]{a.left, a.top, a.right, a.bottom}}); }
                    String pg = page(rects, hits.said);
                    if (!pg.isEmpty()) n.setContentDescription(pg.length() > 3000 ? pg.substring(0, 3000) : pg);
                    return n;
                }
                if (id < 0 || id >= hits.size()) return null;
                RectF a = (RectF) hits.get(id)[0];
                n = AccessibilityNodeInfo.obtain(v, id);
                n.setParent(v);
                n.setPackageName(v.getContext().getPackageName());
                n.setClassName("android.widget.Button");
                String s = label(a.left, a.top, a.right, a.bottom, hits.said);
                n.setContentDescription(s.isEmpty() ? "button" : s);
                Rect b = new Rect(Math.round(a.left), Math.round(a.top), Math.round(a.right), Math.round(a.bottom));
                n.setBoundsInParent(b);
                int[] loc = new int[2]; v.getLocationOnScreen(loc);
                n.setBoundsInScreen(new Rect(b.left + loc[0], b.top + loc[1], b.right + loc[0], b.bottom + loc[1]));
                n.setEnabled(true); n.setVisibleToUser(true); n.setClickable(true); n.setFocusable(true);
                n.addAction(AccessibilityNodeInfo.ACTION_CLICK);
                n.addAction(focus == id ? AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS : AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                n.setAccessibilityFocused(focus == id);
                return n;
            }

            @Override public boolean performAction(int id, int action, Bundle args) {
                if (id == AccessibilityNodeProvider.HOST_VIEW_ID) return v.performAccessibilityAction(action, args);
                if (id < 0 || id >= hits.size()) return false;
                switch (action) {
                    case AccessibilityNodeInfo.ACTION_CLICK: ((Runnable) hits.get(id)[1]).run(); v.invalidate(); return true;
                    case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS: focus = id; v.invalidate(); return true;
                    case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS: if (focus == id) focus = -1; v.invalidate(); return true;
                    default: return false;
                }
            }
        };
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public AccessibilityNodeProvider getAccessibilityNodeProvider(View host) { return p; }
        });
    }
}
