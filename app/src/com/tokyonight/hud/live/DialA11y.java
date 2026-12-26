package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;


/** What TalkBack finds on the ring: its middle, said in full (HomeDial.heard). */
final class DialA11y {
    static final int A_CENTRE = 10;

    final HomeDial d;
    int focus = -1;
    int hoverId = -1;

    DialA11y(HomeDial d) { this.d = d; }

    Rect bounds(int id) {
        if (id != A_CENTRE) return null; float r = 52 * d.grown.v * d.dp; return new Rect(Math.round(d.cx() - r), Math.round(d.cy() - r), Math.round(d.cx() + r), Math.round(d.cy() + r));
    }

    String text(int id) { return id == A_CENTRE ? d.heard : ""; }

    int[] ids() { return new int[]{A_CENTRE}; }

    boolean click(int id) {
        if (id != A_CENTRE) return false; Runnable op = d.opens(); if (op != null) op.run(); return op != null;
    }

    /** the part under a point, for explore by touch */
    int at(float x, float y) { return bounds(A_CENTRE).contains(Math.round(x), Math.round(y)) ? A_CENTRE : -1; }

    void event(int id, int type) {
        if (d.getParent() == null) return;
        AccessibilityEvent e = AccessibilityEvent.obtain(type);
        e.setPackageName(d.getContext().getPackageName()); e.setClassName("android.widget.Button");
        e.setSource(d, id); e.setContentDescription(text(id)); e.setEnabled(true);
        d.getParent().requestSendAccessibilityEvent(d, e);
    }

    boolean hover(MotionEvent e) {
        AccessibilityManager am = (AccessibilityManager) d.getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null || !am.isTouchExplorationEnabled()) return false;
        int id = e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT ? -1 : at(e.getX(), e.getY());
        if (id != hoverId) {
            if (id >= 0) event(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
            if (hoverId >= 0) event(hoverId, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
            hoverId = id;
        }
        return id >= 0;
    }

    AccessibilityNodeProvider provider() {
        return new AccessibilityNodeProvider() {
            @Override public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                AccessibilityNodeInfo n;
                if (id == AccessibilityNodeProvider.HOST_VIEW_ID) {
                    n = AccessibilityNodeInfo.obtain(d);
                    d.onInitializeAccessibilityNodeInfo(n);
                    for (int v : ids()) n.addChild(d, v);
                    n.setContentDescription("dial");
                    return n;
                }
                Rect b = bounds(id);
                if (b == null) return null;
                n = AccessibilityNodeInfo.obtain(d, id);
                n.setParent(d);
                n.setPackageName(d.getContext().getPackageName());
                n.setClassName("android.widget.Button");
                n.setContentDescription(text(id));
                n.setBoundsInParent(b);
                int[] loc = new int[2]; d.getLocationOnScreen(loc);
                n.setBoundsInScreen(new Rect(b.left + loc[0], b.top + loc[1], b.right + loc[0], b.bottom + loc[1]));
                n.setEnabled(true); n.setVisibleToUser(true); n.setClickable(true); n.setFocusable(true);
                n.addAction(AccessibilityNodeInfo.ACTION_CLICK);
                n.addAction(focus == id ? AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS : AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                n.setAccessibilityFocused(focus == id);
                return n;
            }

            @Override public boolean performAction(int id, int action, Bundle args) {
                if (id == AccessibilityNodeProvider.HOST_VIEW_ID) return d.performAccessibilityAction(action, args);
                switch (action) {
                    case AccessibilityNodeInfo.ACTION_CLICK: {
                        boolean ok = click(id);
                        if (ok) event(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
                        d.invalidate(); return ok;
                    }
                    case AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                        if (focus == id) return false;
                        focus = id; d.invalidate(); event(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED); return true;
                    case AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                        if (focus != id) return false;
                        focus = -1; d.invalidate(); event(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); return true;
                    default: return false;
                }
            }
        };
    }
}
