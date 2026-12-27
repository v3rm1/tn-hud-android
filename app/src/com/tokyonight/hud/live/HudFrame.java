package com.tokyonight.hud.live;


import java.util.Locale;

/**
 * Pure-#000000 AMOLED Tokyo Night HUD palette & framing helpers:
 *   - Per-view signature hues: NOW Cyan, WORLD Blue, FOCUS Violet, OPS Teal
 *   - Corner-bracket ticks (zero tinted fill, 100% #000000 background)
 *   - Syntax-highlighted dock command chip colours by domain
 */
final class HudFrame {
    private HudFrame() { }

    static final int TEAL = 0xFF73DACA;

    /** Tokyo Night hue for an AppGroups index (comms Green, work Blue, media Violet, tools Cyan, finance Yellow, etc.) */

    static boolean isMissedCall(String pkg, String title, String text) {
        String s = ((title == null ? "" : title) + " " + (text == null ? "" : text)).toLowerCase(Locale.ROOT);
        return s.contains("missed call") || s.contains("verpasster anruf") || s.contains("tapte anrop");
    }

}
