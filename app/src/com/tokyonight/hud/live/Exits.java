package com.tokyonight.hud.live;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * Why Android closed TN-HUD: its own record (ApplicationExitInfo, Android 11) read once at each start. The crash log sees
 * only Java's exceptions; this also knows memory, freezes and native crashes. What went wrong goes to the incident log.
 */
final class Exits {
    private Exits() { }

    /** the reason in words, or null for an ordinary end (updated, stopped by hand, ended by itself) */
    static String why(int reason, String detail) {
        if (detail != null && detail.contains("MemoryLimiter")) return "used more memory than Android allows an app";
        switch (reason) {
            case 2: return "stopped by a signal";
            case 3: return "the phone ran out of memory";
            case 4: return "crashed";
            case 5: return "crashed in native code";
            case 6: return "stopped answering";
            case 7: return "failed to start";
            case 9: return "used too much power or processor";
            case 12: return "something it depends on was closed";
            default: return null;
        }
    }

    /** where the main thread stood in a freeze's record: TN-HUD's own code first, else the topmost line */
    static String stuck(Iterable<String> trace) {
        boolean main = false; String top = null; int n = 0;
        for (String ln : trace) {
            if (ln.startsWith("\"")) { if (main) break; main = ln.startsWith("\"main\""); continue; }
            String s = ln.trim();
            if (!main || !s.startsWith("at ")) continue;
            if (s.contains("com.tokyonight.hud.")) return cut(s);
            if (top == null) top = cut(s);
            if (++n > 60) break;
        }
        return top == null ? "" : top;
    }

    private static String cut(String at) {
        int p = at.indexOf('('); String m = p < 0 ? at.substring(3) : at.substring(3, p), f = p < 0 ? "" : at.substring(p + 1).replace(")", "");
        int line = f.lastIndexOf(':'), dot = m.lastIndexOf('.', Math.max(0, m.lastIndexOf('.') - 1));
        return m.substring(dot + 1) + (line < 0 ? "" : f.substring(line));
    }

    /** the ends since the last look, off the main thread */
    static void look(final Context c) {
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        Bg.run(new Runnable() { public void run() { read(c); } });
    }

    @android.annotation.TargetApi(30)
    private static void read(Context c) {
        android.content.SharedPreferences sp = Prefs.of(c);
        long seen = sp.getLong("exAt", 0), newest = seen;
        java.util.List<ApplicationExitInfo> all = ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getHistoricalProcessExitReasons(null, 0, 16);
        for (int i = all.size() - 1; i >= 0; i--) {                // oldest first, as they happened
            ApplicationExitInfo e = all.get(i);
            if (e.getTimestamp() <= seen) continue;
            newest = Math.max(newest, e.getTimestamp());
            String why = why(e.getReason(), e.getDescription());
            if (why == null) continue;
            String part = e.getProcessName() != null && e.getProcessName().endsWith(":ask") ? "Ask's model" : "TN-HUD";
            String at = e.getReason() == ApplicationExitInfo.REASON_ANR ? trace(c, e) : "";
            String text = part + " " + why + (at.isEmpty() ? "" : " at " + at) + (e.getPss() > 0 ? ", " + e.getPss() / 1024 + " MB in use" : "")
                    + (e.getImportance() <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE ? ", on screen" : "");
            Incidents.log(c, "CLOSED", Day.hm(e.getTimestamp()) + " " + text);
            sp.edit().putInt("exN", sp.getInt("exN", 0) + 1).putString("exWhat", new java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.UK).format(new java.util.Date(e.getTimestamp())) + ": " + text).apply();
        }
        if (newest != seen) sp.edit().putLong("exAt", newest).apply();
    }

    @android.annotation.TargetApi(30)
    private static String trace(Context c, ApplicationExitInfo e) {
        try (InputStream in = e.getTraceInputStream()) {
            if (in == null) return "";
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            java.util.ArrayList<String> L = new java.util.ArrayList<String>();
            for (String s; L.size() < 4000 && (s = r.readLine()) != null; ) L.add(s);
            return stuck(L);
        } catch (java.io.IOException x) { Incidents.fail(c, "reading why TN-HUD froze", x); return ""; }
    }

    /** for Diagnostics: how often, and the last; empty when never */
    static String told(android.content.SharedPreferences sp) {
        int n = sp.getInt("exN", 0);
        return n == 0 ? "" : "Closed by Android " + n + (n == 1 ? " time" : " times") + ", last " + sp.getString("exWhat", "");
    }
}
