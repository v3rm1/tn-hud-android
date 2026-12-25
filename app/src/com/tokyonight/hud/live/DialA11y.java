package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.Locale;

/**
 * TalkBack virtual view hierarchy for HomeDial: the four view chips, the centre, the three rings,
 * the left spend box, the right side box, and the player's transport keys when music is active.
 */
final class DialA11y {
    static final int A_CHIP = 0, A_CENTRE = 10, A_RING = 20, A_KEY = 30, A_SPEND = 40, A_SIDE = 41;

    final HomeDial d;
    int focus = -1;
    int hoverId = -1;

    DialA11y(HomeDial d) { this.d = d; }

    Rect bounds(int id) {
        float cx = d.cx(), cy = d.cy(), dp = d.dp;
        RectF q = null;
        if (id >= A_CHIP && id < A_CHIP + 4) q = new RectF(d.tx[id], d.ty[id], d.tx[id] + d.tw(), d.ty[id] + d.th());
        else if (id == A_CENTRE) q = new RectF(cx - 52 * dp, cy - 52 * dp, cx + 52 * dp, cy + 52 * dp);
        else if (id >= A_RING && id < A_RING + 3) { float rr = (id == A_RING ? 100 : id == A_RING + 1 ? 84 : 68) * dp + 6 * dp; q = new RectF(cx - rr, cy - rr, cx + rr, cy + rr); }
        else if (id >= A_KEY && id < A_KEY + 3 && d.musicBtn != null) q = d.musicBtn[id - A_KEY];
        else if (id == A_SPEND && !d.spBox.isEmpty()) q = d.spBox;
        else if (id == A_SIDE && !d.sdBox.isEmpty()) q = d.sdBox;
        if (q == null) return null;
        return new Rect(Math.round(q.left), Math.round(q.top), Math.round(q.right), Math.round(q.bottom));
    }

    String text(int id) {
        if (id >= A_CHIP && id < A_CHIP + 4) return HomeViews.NAMES[id].toLowerCase(Locale.ROOT) + " view, " + (d.lens[id] == null ? "" : d.lens[id]) + (id == HomeViews.of(d.ms.l) ? ", showing" : "");
        if (id == A_CENTRE) return d.heard;
        if (id >= A_RING && id < A_RING + 3) { String[] rd = d.prof == null ? null : d.prof.ringRead[id - A_RING]; return rd == null ? "ring" : (rd[0] + " " + rd[1] + " " + rd[2]).toLowerCase(Locale.getDefault()); }
        if (id == A_SPEND) return LeftBox.describe(d.left);
        if (id == A_SIDE) return DialSide.describe(d.side);
        if (id >= A_KEY && id < A_KEY + 3) return id == A_KEY ? "previous track" : id == A_KEY + 2 ? "next track" : Link.mState == 3 ? "pause" : "play";
        return "";
    }

    int[] ids() {
        ArrayList<Integer> L = new ArrayList<Integer>();
        if (!d.clean) for (int i = 0; i < 4; i++) L.add(A_CHIP + i);        // (the clean home has them as words in its header)
        L.add(A_CENTRE);
        if (!d.one()) for (int i = 0; i < 3; i++) L.add(A_RING + i);
        if (d.left != null && !d.spBox.isEmpty()) L.add(A_SPEND);
        if (d.side != null && !d.sdBox.isEmpty()) L.add(A_SIDE);
        if (d.musicBtn != null) for (int i = 0; i < 3; i++) L.add(A_KEY + i);
        int[] o = new int[L.size()]; for (int i = 0; i < o.length; i++) o[i] = L.get(i); return o;
    }

    boolean click(int id) {
        if (id >= A_CHIP && id < A_CHIP + 4) { d.pick(id - A_CHIP); return true; }
        if (id >= A_RING && id < A_RING + 3) { d.readout(id - A_RING); return true; }
        if (id >= A_KEY && id < A_KEY + 3) { Stage.media(d.ms.l, Stage.KEY_CMD[id - A_KEY]).run(); return true; }
        if (id == A_SPEND) return LeftBox.open(d.ms, d.left);
        if (id == A_SIDE) return DialSide.open(d.ms, d.side);
        if (id == A_CENTRE) {
            Stage st0 = d.stage;
            if (st0 != null && st0.open != null) { st0.open.run(); return true; }
            Runnable op = d.prof == null ? null : d.prof.open;
            if (d.prof != null && d.prof.scrub) { ArrayList<HomeData.Item> up = d.upcoming(); op = up.isEmpty() ? null : up.get(Math.min(d.heroIdx, up.size() - 1)).open; }
            if (op != null) { op.run(); return true; }
        }
        return false;
    }

    /** the part under a point, for explore by touch (keys first: they sit on the ring) */
    int at(float x, float y) {
        int[] all = ids();
        for (int k = all.length - 1; k >= 0; k--) {
            int id = all[k];
            if (id >= A_RING && id < A_RING + 3) continue;
            Rect b = bounds(id);
            if (b != null && b.contains(Math.round(x), Math.round(y))) return id;
        }
        float rad = (float) Math.hypot(x - d.cx(), y - d.cy()), dp = d.dp;
        if (rad >= 92 * dp && rad <= 108 * dp) return A_RING;
        if (rad >= 76 * dp && rad < 92 * dp) return A_RING + 1;
        if (rad >= 60 * dp && rad < 76 * dp) return A_RING + 2;
        return -1;
    }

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
