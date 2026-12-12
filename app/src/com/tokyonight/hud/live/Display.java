package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Text size and animation by situation, through the shell Shizuku gives (`settings put system font_scale`, `settings put global *_animation_scale`):
 * big (text 1.3 times), compact (0.85), calm (the system's window, transition and animator animations off) and normal (what was there before the first
 * change, kept in pref dpOrig). "big text" or "calm" to Ask; as a trigger's action ("when I leave home, big text", "when I plug in, normal text"), the
 * rule's action is "display:big" and so on. Only the phone's own settings change; nothing leaves it.
 */
final class Display {
    private Display() { }

    static final String[] ANIM = {"window_animation_scale", "transition_animation_scale", "animator_duration_scale"};

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** the profile the words name ("big", "compact", "calm", "normal"), or null */
    static String profile(String w) {
        w = w.trim().toLowerCase(Locale.ROOT);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:(big|bigger|large|larger|small|smaller|compact|normal|default|regular) (?:text|font|type|text size)|(?:text|font) (?:size )?(?:to )?(big|bigger|large|larger|small|smaller|compact|normal|default|regular))$").matcher(w);
        if (m.find()) {
            String k = m.group(1) != null ? m.group(1) : m.group(2);
            return k.startsWith("big") || k.startsWith("larg") ? "big" : k.startsWith("small") || k.equals("compact") ? "compact" : "normal";
        }
        if (w.matches("^calm(?: mode)?$|^animations? off$|^no animations?$")) return "calm";
        if (w.matches("^animations? on$|^normal animations?$")) return "normal";
        return null;
    }

    static String title(String p) { return p.equals("big") ? "big text" : p.equals("compact") ? "compact text" : p.equals("calm") ? "calm (no animations)" : "normal text and animations"; }

    /** applies a profile; the answer in words (blocking: shell commands) */
    static String apply(Context c, String p) {
        if (!Priv.ready()) return "Shizuku isn't running or allowed for TN-HUD.";
        SharedPreferences s = sp(c);
        if (s.getString("dpOrig", "").isEmpty()) {                       // the first change: remember what there was
            StringBuilder b = new StringBuilder();
            String f = clean(Priv.run("settings get system font_scale"));
            b.append(f);
            for (String a : ANIM) b.append('|').append(clean(Priv.run("settings get global " + a)));
            s.edit().putString("dpOrig", b.toString()).apply();
        }
        String[] o = s.getString("dpOrig", "1.0|1.0|1.0|1.0").split("\\|", -1);
        String font = o.length > 0 ? o[0] : "1.0";
        String[] anim = {o.length > 1 ? o[1] : "1.0", o.length > 2 ? o[2] : "1.0", o.length > 3 ? o[3] : "1.0"};
        String cur = s.getString("dpNow", "normal");
        if (p.equals("big")) font = "1.3";
        else if (p.equals("compact")) font = "0.85";
        else if (p.equals("calm")) { font = null; anim = new String[]{"0", "0", "0"}; }
        else { /* normal: both back as they were */ }
        StringBuilder out = new StringBuilder();
        if (font != null) out.append(Priv.run((font.isEmpty() ? "settings delete system font_scale" : "settings put system font_scale " + font) + " 2>&1"));
        if (!p.equals("big") && !p.equals("compact")) for (int i = 0; i < 3; i++) out.append(Priv.run((anim[i].isEmpty() ? "settings delete global " + ANIM[i] : "settings put global " + ANIM[i] + " " + anim[i]) + " 2>&1"));
        if (out.toString().toLowerCase(Locale.ROOT).contains("exception")) return "The phone refused: " + out.toString().trim().replaceAll("\\s+", " ");
        s.edit().putString("dpNow", p).apply();
        return "Now " + title(p) + (cur.equals(p) ? " (as it was)" : "") + ".";
    }

    static String clean(String v) {
        v = v == null ? "" : v.trim();
        return v.equals("null") ? "" : v;
    }

    static String status(Context c) { return "Display profile: " + title(sp(c).getString("dpNow", "normal")) + "."; }

    /** Brain.quickParse: {"intent","display","profile",p} or {"intent","display","how","status"} */
    static Object[] parse(String l) {
        if (l.matches("^(?:text size|display|display profile) status$")) return new Object[]{"intent", "display", "how", "status"};
        String p = profile(l.replaceFirst("^(?:make the |make |set the |set |use |switch to |go )?", "").replaceFirst(" please$", ""));
        return p == null ? null : new Object[]{"intent", "display", "profile", p};
    }
}
