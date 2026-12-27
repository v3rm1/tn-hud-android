package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;

import java.util.ArrayList;

/**
 * The launcher icon's shortcuts (hold TN-HUD's icon in the app drawer): the four pages you open most (Actions.use),
 * filled up with Film recipe, Ask, TN-HUD apps and Settings while there is too little to go on. Each opens its page
 * directly. After them come the actions you offer to Samsung's routines (Offer). Rebuilt only when they change (scShown), so the system's rate limit is never reached.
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
            ArrayList<String[]> offered = Offer.all(c);
            String key = android.text.TextUtils.join(",", ids) + "|" + Offer.lines(offered);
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
            ArrayList<String> back = new ArrayList<String>();
            for (String[] f : offered) {
                back.add(id(f[0]));
                L.add(new ShortcutInfo.Builder(c, id(f[0])).setShortLabel(f[1]).setLongLabel(f[1]).setRank(rank++)
                        .setIcon(android.graphics.drawable.Icon.createWithResource(c, c.getApplicationInfo().icon)).setIntent(Offer.intent(c, f[0])).build());
            }
            ShortcutManager sm = c.getSystemService(ShortcutManager.class);
            if (sm != null && !back.isEmpty()) sm.enableShortcuts(back);                    // one taken away before and offered again
            if (sm != null && sm.setDynamicShortcuts(L)) sp.edit().putString("scShown", key).apply();
        } catch (RuntimeException e) { Incidents.fail(c, "icon shortcuts", e); }
    }

    /** the shortcut of an offered action */
    static String id(String action) { return "do_" + action; }

    /** an action that is no longer offered: a routine that still has it says so */
    static void gone(Context c, String id) {
        ShortcutManager sm = c.getSystemService(ShortcutManager.class);
        if (sm != null) sm.disableShortcuts(java.util.Collections.singletonList(id(id)), "TN-HUD no longer offers this");
    }
}
