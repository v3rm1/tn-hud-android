package com.tokyonight.hud.live;

import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.service.notification.Condition;

/**
 * TN-HUD's reasons to be quiet, each as a mode of its own in Android (AutomaticZenRule): focus, a timed silence, a place,
 * the phone face down, the nightstand. Android adds them to a Do Not Disturb you set yourself, so one ending never ends
 * yours or another's. Without Do Not Disturb access the one global switch is used through Shizuku, as before.
 */
final class Modes {
    private Modes() { }

    static final String FOCUS = "focus", QUIET = "quiet", PLACE = "place", FLIP = "flip", NIGHT = "night";

    /** the name in Android's settings, and what starts it */
    static String[] words(String id) {
        if (id.equals(FOCUS)) return new String[]{"TN-HUD focus", "While a focus session runs"};
        if (id.equals(QUIET)) return new String[]{"TN-HUD quiet", "Until the time you chose"};
        if (id.equals(PLACE)) return new String[]{"TN-HUD place", "At a place you keep quiet"};
        if (id.equals(FLIP)) return new String[]{"TN-HUD face down", "While the phone lies face down"};
        return new String[]{"TN-HUD nightstand", "While the nightstand mode is on"};
    }

    private static final int OFF = 0, MODE = 1, GLOBAL = 2;        // how a mode was switched on

    private static NotificationManager nm(Context c) { return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); }

    static boolean own(Context c) {
        try { return android.os.Build.VERSION.SDK_INT >= 29 && nm(c).isNotificationPolicyAccessGranted(); } catch (Throwable t) { Incidents.fail(c, "Do Not Disturb access", t); return false; }
    }

    /** one of the modes on or off; false when it couldn't be */
    static synchronized boolean set(Context c, String id, boolean on) {
        android.content.SharedPreferences sp = Prefs.of(c);
        int was = sp.getInt("mdHow_" + id, GLOBAL);                // before 644 there was only the global switch
        if (own(c) && (on || was == MODE)) try {
            String r = rule(c, id, on);
            if (r != null) {
                nm(c).setAutomaticZenRuleState(r, new Condition(cond(c, id), words(id)[1], on ? Condition.STATE_TRUE : Condition.STATE_FALSE));
                sp.edit().putInt("mdHow_" + id, on ? MODE : OFF).apply();
                return true;
            }
        } catch (Throwable t) { Incidents.fail(c, "the mode " + id, t); }
        if (!on && was != GLOBAL) { sp.edit().putInt("mdHow_" + id, OFF).apply(); return true; }   // not on by this: a Do Not Disturb that is on is yours
        boolean done = all(c, on);
        if (done) sp.edit().putInt("mdHow_" + id, on ? GLOBAL : OFF).apply();
        return done;
    }

    /** Android's own Do Not Disturb, the one you switch yourself */
    static boolean all(Context c, boolean on) {
        if (Priv.ready()) { Priv.runAsync("cmd notification set_dnd " + (on ? "priority" : "off"), null); return true; }
        try {
            if (!nm(c).isNotificationPolicyAccessGranted()) return false;
            nm(c).setInterruptionFilter(on ? NotificationManager.INTERRUPTION_FILTER_PRIORITY : NotificationManager.INTERRUPTION_FILTER_ALL);
            return true;
        } catch (Throwable t) { Incidents.fail(c, "Do Not Disturb", t); return false; }
    }

    private static Uri cond(Context c, String id) { return new Uri.Builder().scheme("condition").authority(c.getPackageName()).appendPath(id).build(); }

    /** the rule's id in Android, made when it is missing (you may have deleted it) and brought up to date when it starts */
    @android.annotation.TargetApi(29)
    private static String rule(Context c, String id, boolean make) {
        android.content.SharedPreferences sp = Prefs.of(c);
        String known = sp.getString("mdId_" + id, "");
        AutomaticZenRule r = known.isEmpty() ? null : nm(c).getAutomaticZenRule(known);
        if (r != null && !make) return known;
        if (!make) return null;
        boolean grey = id.equals(FOCUS) && sp.getBoolean("fcGrey", false);
        if (r != null) { if (android.os.Build.VERSION.SDK_INT >= 35 && grey(r) != grey) nm(c).updateAutomaticZenRule(known, look(new AutomaticZenRule.Builder(r), grey)); return known; }
        r = new AutomaticZenRule(words(id)[0], null, new ComponentName(c, SetWallpaper.class), cond(c, id), null, NotificationManager.INTERRUPTION_FILTER_PRIORITY, true);
        if (android.os.Build.VERSION.SDK_INT >= 35) r = look(new AutomaticZenRule.Builder(r).setTriggerDescription(words(id)[1]).setManualInvocationAllowed(false), grey);
        String made = nm(c).addAutomaticZenRule(r);
        if (made != null) sp.edit().putString("mdId_" + id, made).apply();
        return made;
    }

    @android.annotation.TargetApi(35)
    private static boolean grey(AutomaticZenRule r) { return r.getDeviceEffects() != null && r.getDeviceEffects().shouldDisplayGrayscale(); }

    @android.annotation.TargetApi(35)
    private static AutomaticZenRule look(AutomaticZenRule.Builder b, boolean grey) {
        return b.setDeviceEffects(new android.service.notification.ZenDeviceEffects.Builder().setShouldDisplayGrayscale(grey).build()).build();
    }

    /** what a mode stands for ends, and the mode with it */
    private static void over(Context c, String id) {
        if (id.equals(QUIET)) { if (QuietSheet.active(c)) QuietSheet.restore(c); }
        else if (FocusTimer.running(c)) FocusTimer.finish(c, false);
        else if (Moments.focusing(c)) Moments.focus(c, 0);
    }

    /** "do not disturb off", said to Ask: yours, and what TN-HUD itself keeps quiet */
    static boolean off(Context c) {
        over(c, FOCUS); over(c, QUIET);
        for (String id : new String[]{PLACE, FLIP, NIGHT}) if (Prefs.of(c).getInt("mdHow_" + id, OFF) != OFF) set(c, id, false);
        return all(c, false);
    }

    // ---- ended in Android's own quick settings: what it stood for ends too
    private static BroadcastReceiver rx;

    static synchronized void watch(Context c0) {
        if (rx != null || android.os.Build.VERSION.SDK_INT < 35) return;
        final Context c = c0.getApplicationContext();
        rx = new BroadcastReceiver() { @Override public void onReceive(Context x, Intent i) {
            if (i.getIntExtra(NotificationManager.EXTRA_AUTOMATIC_ZEN_RULE_STATUS, -1) != NotificationManager.AUTOMATIC_RULE_STATUS_DEACTIVATED) return;
            String r = i.getStringExtra(NotificationManager.EXTRA_AUTOMATIC_ZEN_RULE_ID); android.content.SharedPreferences sp = Prefs.of(c);
            for (String id : new String[]{FOCUS, QUIET}) if (r != null && r.equals(sp.getString("mdId_" + id, "")) && sp.getInt("mdHow_" + id, OFF) == MODE) {
                over(c, id);
            }
        } };
        try { c.registerReceiver(rx, new IntentFilter(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED), Context.RECEIVER_NOT_EXPORTED); }
        catch (Throwable t) { rx = null; Incidents.fail(c, "watching the modes", t); }
    }
}
