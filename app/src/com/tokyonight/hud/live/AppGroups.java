package com.tokyonight.hud.live;

import android.content.Context;
import android.content.pm.ApplicationInfo;

/**
 * The app list by group instead of A–Z (pref lnOrder = 1): Samsung, social and chat, camera and photos, work, music and
 * video, maps and travel, money, shopping and post, health and food, games, news and learning, AI and Google, tools, other; A–Z inside each group.
 * An app's group comes from, in order: your own choice (hold an app › Move to group…, pref lg_<package>), the work
 * profile, known packages and words in the package name, Samsung's own packages, the category the app declares
 * (ApplicationInfo.category), and system apps as tools. Nothing leaves the phone.
 * Hold a group's header to move it up or down (lgOrder) or hide it (lgHidden); a hidden group's apps go under "show hidden".
 */
final class AppGroups {
    private AppGroups() { }

    static final String[] NAMES = {"samsung", "social & chat", "camera & photos", "work", "music & video", "maps & travel",
            "money", "shopping & post", "health & food", "games", "news & learning", "ai & google", "tools", "other", "tnhud"};
    /** for the strip down the app list's edge */
    static final String[] SHORT = {"SAM", "SOC", "CAM", "WRK", "MED", "MAP", "MON", "SHP", "FIT", "GAM", "NWS", "AI", "TLS", "OTH", "HUD"};
    static final int SAMSUNG = 0, SOCIAL = 1, CAMERA = 2, WORK = 3, MEDIA = 4, MAPS = 5, MONEY = 6, SHOP = 7, HEALTH = 8, GAMES = 9,
            NEWS = 10, AI = 11, TOOLS = 12, OTHER = 13, TNHUD = 14;

    /** a header row in the app list: "§", the group's number and its name (Metro.isSection knows it) */
    static String header(int g, boolean hidden) { return "\u00a7" + g + "\t" + NAMES[g] + (hidden ? " \u00b7 hidden" : ""); }
    static int groupOf(String header) { try { return Integer.parseInt(header.substring(1, header.indexOf('\t'))); } catch (Throwable t) { return -1; } }
    static String title(String header) { int i = header.indexOf('\t'); return i < 0 ? header.substring(1) : header.substring(i + 1); }

    /** your order of the groups (pref lgOrder, "3,0,1,…"); groups missing from it follow in their usual place */
    static int[] order(Context c) {
        java.util.ArrayList<Integer> L = new java.util.ArrayList<Integer>();
        for (String s : Prefs.of(c).getString("lgOrder", "").split(",")) {
            try { int g = Integer.parseInt(s.trim()); if (g >= 0 && g < NAMES.length && !L.contains(g)) L.add(g); } catch (NumberFormatException ignored) { }
        }
        for (int g = 0; g < NAMES.length; g++) {
            if (L.contains(g)) continue;
            if (g == TNHUD) {
                int si = L.indexOf(SAMSUNG);
                if (si >= 0) L.add(si, TNHUD); else L.add(0, TNHUD);
            } else {
                L.add(g);
            }
        }
        int[] o = new int[L.size()]; for (int i = 0; i < o.length; i++) o[i] = L.get(i);
        return o;
    }

    /** move a group one place up (-1) or down (+1) among the groups shown */
    static void move(Context c, int g, int dir, java.util.List<Integer> shown) {
        int[] o = order(c);
        int i = shown.indexOf(g), j = i + dir;
        if (i < 0 || j < 0 || j >= shown.size()) return;
        int other = shown.get(j), a = -1, b = -1;
        for (int k = 0; k < o.length; k++) { if (o[k] == g) a = k; if (o[k] == other) b = k; }
        o[a] = other; o[b] = g;
        StringBuilder sb = new StringBuilder();
        for (int x : o) { if (sb.length() > 0) sb.append(','); sb.append(x); }
        Prefs.of(c).edit().putString("lgOrder", sb.toString()).apply();
    }

    /** hidden groups (pref lgHidden, ",4,9,"): their apps go under "show hidden", like hidden apps */
    static boolean hidden(Context c, int g) { return Prefs.of(c).getString("lgHidden", "").contains("," + g + ","); }
    static void setHidden(Context c, int g, boolean h) {
        String s = Prefs.of(c).getString("lgHidden", ""), k = "," + g + ",";
        if (h && !s.contains(k)) s = (s.isEmpty() ? "," : s) + g + ",";
        else if (!h) s = s.replace(k, ",");
        if (s.equals(",")) s = "";
        Prefs.of(c).edit().putString("lgHidden", s).apply();
    }

    // package prefixes or words in a package name, per group (checked before Samsung's own, so Samsung's camera and
    // messages land with the camera and chat apps)
    static final String[][] KNOWN = {
            /* SAMSUNG */ {},
            /* SOCIAL */  {"com.whatsapp", "org.telegram", "org.thoughtcrime.securesms", "com.instagram", "com.facebook", "com.discord",
                           "com.reddit", "com.twitter", "com.x.android", "com.zhiliaoapp.musically", "com.snapchat", "org.joinmastodon",
                           "xyz.blueskyweb", "com.bsky", "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.threads",
                           "im.vector", "chat.simplex", "ch.threema", "com.viber", "jp.naver.line", "com.skype", "com.tumblr", "com.pinterest", "com.google.android.apps.tachyon", "so.cosmos", "com.substack"},
            /* CAMERA */  {"com.sec.android.app.camera", "com.sec.android.gallery3d", "com.samsung.android.app.galaxyraw",
                           "com.google.android.apps.photos", "com.google.android.GoogleCamera", "com.niksoftware.snapseed",
                           "com.adobe.lrmobile", "com.vsco", "com.samsung.android.photoeditor", "camera", "gallery", "fuji", "co.fujicommunity"},
            /* WORK */    {"com.slack", "com.microsoft.teams", "com.microsoft.office", "com.microsoft.skydrive", "com.zoom.us", "us.zoom",
                           "com.linkedin", "notion.id", "md.obsidian", "com.todoist", "com.google.android.apps.docs", "com.google.android.gm",
                           "com.google.android.calendar", "com.overleaf", "org.eduvpn", "nl.eduvpn", "com.github.android", "com.atlassian",
                           "com.dropbox", "org.zotero", "com.mendeley", "com.microsoft.emmx", "com.indeed", "com.instructure", "com.google.android.apps.tasks", "com.google.android.keep", "no.digipost", "eu.europa", "org.localsend"},
            /* MEDIA */   {"com.spotify", "com.google.android.youtube", "com.google.android.apps.youtube", "com.netflix", "com.amazon.avod",
                           "com.disney", "tv.twitch", "com.soundcloud", "deezer", "tidal", "com.shazam", "org.videolan", "podcast", "com.sony.songpal", "com.harman", "jbl"},
            /* MAPS */    {"com.google.android.apps.maps", "de.hafas", "de.db", "no.ruter", "no.vy", "com.flightradar24", "org.osmand",
                           "net.osmand", "com.waze", "com.ubercab", "com.airbnb", "com.booking", "com.citymapper", "de.bahn", "app.organicmaps",
                           "com.ryanair", "com.lufthansa", "com.norwegian", "com.sas", "entur", "com.afklm", "com.emirates", "com.wideroe", "com.wizzair", "in.goindigo", "pl.lot", "se.sas", "net.skyscanner", "de.flixbus", "de.komoot", "com.wikiloc", "com.citynav", "de.eos.uptrade", "nl.ns.", "no.akt", "no.bouvet", "no.kolumbus", "pkp.", "pl.polregio", "pl.mobilet", "com.atlasobscura", "com.google.earth", "com.saily", "airline", "travel", "transit", "flight"},
            /* MONEY */   {"com.paypal", "com.revolut", "de.number26", "no.dnb", "no.vipps", "com.starfinanz", "de.dkb", "com.wise",
                           "com.transferwise", "de.comdirect", "de.ingdiba", "com.scalable", "de.traderepublic", "com.coinbase",
                           "com.samsung.android.spay", "com.google.android.apps.walletnfcrel", "bank", "sparkasse", "finance",
                           "com.myklarna", "se.eurocard", "com.verimi", "no.dfo", "mobi.mobiletech", "com.intele",
                           "com.americanexpress", "com.bunq", "de.c24", "com.imaginecurve", "com.barclays", "de.commerzbank",
                           "com.db.pwcc", "credit", "kredit", "mastercard", "visa", "giro", "wallet"},
            /* SHOP */    {"com.ebay", "de.zalando", "no.finn", "com.catawiki", "com.bloomandwild", "com.bestseller", "com.rituals", "com.dhl",
                           "com.mypostnord", "no.posten", "no.norgesgruppen", "no.bstcm", "com.amazon.mshop", "com.zalando", "shop", "store"},
            /* HEALTH */  {"com.northcube", "direktoratetforehelse", "no.wtw", "com.favouritesystems", "com.foodient", "com.hcceg", "com.strava",
                           "health", "fitness", "recipe"},
            /* GAMES */   {"com.chess", "com.valvesoftware", "lichess"},
            /* NEWS */    {"com.google.android.apps.magazines", "de.spiegel", "de.zeit", "de.tagesschau", "no.nrk", "com.nytimes",
                           "bbc.mobile.news", "com.guardian", "com.amazon.kindle", "org.wikipedia", "com.pocket", "com.instapaper",
                           "com.feedly", "net.frju.flym", "news", "com.duolingo", "com.thestorygraph", "com.google.android.apps.labs"},
            /* AI */      {"com.anthropic", "com.openai", "com.google.android.apps.bard", "com.google.android.googlequicksearchbox", "com.google.ar.lens",
                           "com.google.android.apps.translate", "com.perplexity", "com.microsoft.copilot", "com.google.android.apps.subscriptions"},
            /* TOOLS */   {"com.termux", "com.android.settings", "com.sec.android.app.clockpackage", "com.google.android.deskclock",
                           "calculator", "files", "filemanager", "com.topjohnwu.magisk", "moe.shizuku", "com.wireguard", "com.surfshark",
                           "org.fdroid", "com.aurora", "com.android.vending", "keyboard", "launcher", "com.android.chrome", "org.mozilla", "com.google.android.apps.authenticator", "com.google.android.inputmethod", "com.nxus", "browser"},
            /* OTHER */   {},
            /* TNHUD */   {"com.tokyonight"},
    };

    static int of(Context c, HudLauncher.App a) {
        String pk = a.cn.getPackageName();
        if (pk.startsWith("com.tokyonight.")) {
            int compOwn = Prefs.of(c).getInt("lg_" + a.cn.flattenToShortString(), -1);
            return (compOwn >= 0 && compOwn < NAMES.length) ? compOwn : TNHUD;
        }
        int own = Prefs.of(c).getInt("lg_" + pk, -1);
        if (own >= 0 && own < NAMES.length) return own;
        if (a.work) return WORK;
        String lp = pk.toLowerCase(java.util.Locale.ROOT);
        for (int g = 0; g < KNOWN.length; g++)
            for (String k : KNOWN[g]) if (k.indexOf('.') > 0 ? lp.startsWith(k.toLowerCase(java.util.Locale.ROOT)) : lp.contains(k)) return g;
        if (pk.startsWith("com.samsung.") || pk.startsWith("com.sec.") || pk.startsWith("com.sem.") || pk.startsWith("com.osp.")) return SAMSUNG;
        try {
            ApplicationInfo ai = a.info != null ? a.info.getApplicationInfo() : c.getPackageManager().getApplicationInfo(pk, 0);
            int cat = ai.category;
            switch (cat) {                                               // CATEGORY_GAME 0, AUDIO 1, VIDEO 2, IMAGE 3, SOCIAL 4, NEWS 5, MAPS 6, PRODUCTIVITY 7
                case 0: return GAMES;
                case 1: case 2: return MEDIA;
                case 3: return CAMERA;
                case 4: return SOCIAL;
                case 5: return NEWS;
                case 6: return MAPS;
                case 7: return WORK;
                default: break;
            }
            if ((ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) return GAMES;
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return TOOLS;
        } catch (Throwable ignored) { }
        return OTHER;
    }
}
