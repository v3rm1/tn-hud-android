package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Home-like Lock Screen layout helpers for MetroLock:
 *   1. Four cut-corner view chips (NOW, WORLD, FOCUS, OPS) in the 4 corners around the lock dial,
 *      tappable without unlocking (H_NOW) to switch the lock screen's live rows & dial context.
 *   2. Left and right cut-corner side boxes flanking the lock dial (view-aware, privacy-safe).
 *   3. Privacy mask helper for lkPrivate (redacting event titles & messages to "BUSY" / "N MESSAGES").
 */
final class LockHome {
    private LockHome() { }

    /** OLED burn-in micro-orbit: imperceptible +/-1.8 dp Lissajous shift every 15 min (pure Java) */
    static float[] orbitPx(long nowMs, float unit) {
        long step = nowMs / (15 * 60000L);
        return new float[]{(float) Math.sin(step * 0.7) * 1.8f * unit, (float) Math.cos(step * 1.1) * 1.5f * unit};
    }

    /** live charging curve ETA: wattage + estimated 80% and 100% clock times (pure Java, testable) */
    static String chargeEta(int pct, boolean charging, float pwrW, long fullInMs, long nowMs) {
        if (!charging || pct < 0) return "";
        StringBuilder b = new StringBuilder();
        float w = Float.isNaN(pwrW) ? 0f : Math.abs(pwrW);
        if (w >= 0.2f) b.append(String.format(Locale.US, "%.1fW", w));
        long msToFull = fullInMs;
        if (msToFull <= 0 && w >= 1.5f && pct < 100) {
            // estimate from ~19.4 Wh S24 Ultra pack with gentle taper above 80%
            double remWh = 19.4 * (100 - pct) / 100.0;
            msToFull = Math.round((remWh / w) * 3600000.0 * (pct < 80 ? 1.15 : 1.35));
        }
        if (msToFull > 0 && pct < 100) {
            if (pct < 80) {
                long ms80 = Math.round(msToFull * ((80.0 - pct) / (100.0 - pct)) * 0.78);
                if (b.length() > 0) b.append(" \u00b7 ");
                b.append("80% ").append(Day.hm(nowMs + ms80));
            }
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append("100% ").append(Day.hm(nowMs + msToFull));
        } else if (pct >= 100) {
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append("FULL");
        }
        return b.toString();
    }

    static String maskRow(String key, String value, boolean priv) {
        if (!priv || value == null) return value;
        if ("chats".equals(key)) return "LOCKED MESSAGES";
        if ("next".equals(key) || "due".equals(key) || "leave".equals(key)) return "BUSY";
        return value;
    }

    /** pre-alarm countdown within 90 min of next alarm, else "" (pure Java, testable) */
    static String preAlarmTag(long alarmAt, long nowMs) {
        if (alarmAt <= nowMs) return "";
        long remMin = (alarmAt - nowMs) / 60000L;
        if (remMin <= 0 || remMin > 90) return "";
        return "ALARM IN " + remMin + "M";
    }

}
