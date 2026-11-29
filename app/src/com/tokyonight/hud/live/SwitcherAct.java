package com.tokyonight.hud.live;

import android.app.Activity;
import android.os.Bundle;

/**
 * "TN-HUD Switcher" in the app list: opens the app switcher and gets out of the way. It exists so other tools can
 * start it, e.g. Samsung's Good Lock › One Hand Operation + (an edge swipe set to open this app), since One UI's own
 * recents screen, behind the swipe up from the bottom, belongs to Samsung's home app and can't be replaced.
 */
public class SwitcherAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ShadeService s = ShadeService.instance;
        if (s != null) s.showSwitcher();
        else Metro.toast(this, "The app switcher needs the TN-HUD pull-down service (TN-HUD settings › Permissions)");
        finish();
        overridePendingTransition(0, 0);
    }
}
