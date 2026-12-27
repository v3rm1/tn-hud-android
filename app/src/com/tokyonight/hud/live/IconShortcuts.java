package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;

import java.util.ArrayList;

/**
 * The launcher icon's shortcuts (hold TN-HUD's icon in the app drawer): the four pages you open most (Actions.use),
 * filled up with Film recipe, Ask, TN-HUD apps and Settings while there is too little to go on. Each opens its page
 * directly. Rebuilt only when the four change (scShown), so the system's rate limit is never reached.
 */
final class IconShortcuts {
    private IconShortcuts() { }

    static final String[] FILL = {"fuji", "ask", "apps", "settings"};

    static void update(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 25) return;
        try {
            final android.content.SharedPreferences sp = Prefs.of(c);
            ArrayList<Actions.A> pages = new ArrayList<Actions.A>();
            for (Actions.A a : Actions.ALL) if (a.kind == Actions.PAGE && Actions.use(sp, a.id) >= 2 && Actions.intent(c, a) != null) pages.add(a);
            java.util.Collections.sort(pages, new java.util.Comparator<Actions.A>() {
                public int compare(Actions.A x, Actions.A y) { return Float.compare(Actions.use(sp, y.id), Actions.use(sp, x.id)); }
            });
            ArrayList<String> ids = new ArrayList<String>();
            for (Actions.A a : pages) if (ids.size() < 4) ids.add(a.id);
            for (String f : FILL) if (ids.size() < 4 && !ids.contains(f)) ids.add(f);
            String key = android.text.TextUtils.join(",", ids);
            if (key.equals(sp.getString("scShown", ""))) return;
            ArrayList<ShortcutInfo> L = new ArrayList<ShortcutInfo>();
            int rank = 0;
            for (String id : ids) {
                Intent i; String label;
                if (id.equals("apps")) { i = new Intent(c, AppsAct.class); label = "TN-HUD apps"; }
                else {
                    Actions.A a = Actions.get(id);
                    i = a == null ? null : Actions.intent(c, a);
                    label = a == null ? id : a.title;
                }
                if (i == null) continue;
                i.setAction(Intent.ACTION_VIEW);
                L.add(new ShortcutInfo.Builder(c, "sc_" + id).setShortLabel(label).setLongLabel(label).setRank(rank++)
                        .setIcon(android.graphics.drawable.Icon.createWithResource(c, c.getApplicationInfo().icon)).setIntent(i).build());
            }
            ShortcutManager sm = c.getSystemService(ShortcutManager.class);
            if (sm != null && sm.setDynamicShortcuts(L)) sp.edit().putString("scShown", key).apply();
        } catch (Throwable ignored) { }
    }
}
