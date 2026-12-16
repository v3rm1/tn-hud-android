package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live Flight & ICE Gate/Platform/Delay Strip:
 * Scans today's upcoming calendar events and active notifications for flight codes (LH 401, SK 1632, etc.)
 * or rail codes (ICE 572, IC 2040, TGV 9570) plus gate/platform/delay hints, returning a compact 1-line
 * HUD readout for Lock & Home (null on normal days with no active trip).
 */
final class FlightRail {
    private FlightRail() { }

    private static final Pattern FLIGHT = Pattern.compile("\\b((?:LH|SK|BA|AF|KL|LX|OS|EW|DY|FR|U2|EK|QR|SQ|UA|DL|AA|AY|IB|TP|LO|SN|A3)\\s?\\d{2,4})\\b");
    private static final Pattern RAIL = Pattern.compile("\\b((?:ICE|IC|EC|TGV|RJX|RJ|RE|RB)\\s?\\d{1,4})\\b");
    private static final Pattern GATE = Pattern.compile("(?i)\\b(?:gate|gl\\.?|gleis|platform|pl\\.?)\\s*([A-Z]?\\d{1,3}[A-Z]?)\\b");
    private static final Pattern DELAY = Pattern.compile("(?i)(\\+\\s?\\d{1,3}\\s?m(?:in)?)");

    static String activeStrip(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        // 1. Check active notifications first (often carry live gate/platform/delay updates)
        for (int i = 0; i < Link.nKey.length; i++) {
            String hay = (i < Link.nTitle.length ? Link.nTitle[i] : "") + " " + (i < Link.nText.length ? Link.nText[i] : "");
            String hit = parseLine(hay, 0L, now);
            if (hit != null) return hit;
        }
        // 2. Check upcoming calendar events within 12 hours
        if (d != null && d.calN > 0) {
            for (int i = 0; i < d.calN && i < 6; i++) {
                if (d.calAll[i] || d.calE[i] <= now || d.calB[i] - now > 12 * 3600_000L) continue;
                String hit = parseLine(d.calT[i], d.calB[i], now);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    static String parseLine(String text, long startMs, long now) {
        if (text == null || text.trim().isEmpty()) return null;
        Matcher fm = FLIGHT.matcher(text);
        boolean isFlight = fm.find();
        Matcher rm = isFlight ? null : RAIL.matcher(text);
        boolean isRail = !isFlight && rm.find();
        if (!isFlight && !isRail) return null;
        String code = (isFlight ? fm.group(1) : rm.group(1)).replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(isFlight ? "\u2708 " : "\u25b8 ").append(code);
        Matcher gm = GATE.matcher(text);
        if (gm.find()) sb.append(" \u00b7 ").append(isFlight ? "GATE " : "PL ").append(gm.group(1).toUpperCase(Locale.ROOT));
        Matcher dm = DELAY.matcher(text);
        if (dm.find()) sb.append(" \u00b7 ").append(dm.group(1).replaceAll("\\s+", "").toUpperCase(Locale.ROOT));
        if (startMs > now) {
            long m = (startMs - now) / 60_000L;
            sb.append(" \u00b7 ").append(m >= 60 ? (m / 60) + "H " + (m % 60) + "M" : m + "M");
        }
        return sb.toString();
    }
}
