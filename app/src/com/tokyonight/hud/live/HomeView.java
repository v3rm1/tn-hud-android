package com.tokyonight.hud.live;

import android.content.Context;
import android.view.View;

/** the two home screens' common face for MetroStart: read again, and bring the useful part into view */
abstract class HomeView extends View {
    HomeView(Context c) { super(c); }

    /** read what it shows again; force: even when it looks the same */
    abstract void refresh(boolean force);

    /** scroll the start page to the part that matters now (the timeline's NOW line) */
    void scrollToNow() { }

    /** a point of this view (its own coordinates) with nothing there: holding it shows the map */
    boolean emptyAt(float x, float y) { return false; }
}
