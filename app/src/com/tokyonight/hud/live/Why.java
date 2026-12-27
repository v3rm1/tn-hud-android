package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Why?": the evidence behind what the phone is doing, joined from what it already knows (battery samples, usage events, thermal
 * state, the network, Do Not Disturb, focus and the meeting, the held list, the junk score). Topics: battery ("why is my battery
 * draining"), heat ("why is my phone hot"), slowness ("why is it slow") and a missing notification ("why didn't I get anything from
 * Anna"). The text builders are pure (WhyTest); each states facts and says "no sign of it" instead of guessing.
 */
final class Why {
    private Why() { }

    static final Pattern HELD = Pattern.compile("^why (?:didn'?t|did not|haven'?t|have not|don'?t|do not|no|wasn'?t|was not) (?:i )?(?:get|got|receive|received|hear|see|notified|notification|buzz|message|ring|alerted)(?: (?:any|an?|the|about))?(?: (?:notifications?|messages?|alerts?))?(?: (?:from|about|for))? ?(.*?)\\??$");

    /** "battery", "hot", "slow", "held:<who>" or null */
    static String topic(String l) {
        if (l == null || !l.startsWith("why")) return null;
        Matcher m = HELD.matcher(l.trim().replaceAll("[.!]+$", ""));
        if (m.matches()) return "held:" + m.group(1).trim();
        if (l.matches("^why (?:is|does|has|did|was)(?: my| the)? (?:battery|phone|it)? ?.*(?:battery|drain|dying|dies|die|charge|flat|dead).*")) return "battery";
        if (l.matches("^why (?:is|does|has|did|was)(?: my| the)? (?:phone|it|battery|device)? ?.*(?:hot|warm|heat|burning).*")) return "hot";
        if (l.matches("^why (?:is|does|has|did|was)(?: my| the)? (?:phone|it|device)? ?.*(?:slow|lag|laggy|stutter|freez|sluggish|memory|ram).*")) return "slow";
        return null;
    }

    static String battery(int pct, double rate, String app, int share, float tempC, boolean charging, boolean saver) {
        StringBuilder b = new StringBuilder();
        if (charging) return "It is charging at " + pct + "%. Nothing is draining it now.";
        b.append(pct).append("% now");
        if (rate >= 0.5) b.append(", losing ").append(String.format(Locale.US, "%.1f", rate)).append("% an hour over the last hours");
        else b.append("; no steady drain measured yet (it needs 20 minutes of samples)");
        if (app != null && !app.isEmpty() && share > 0) b.append("\ntop use in the last 3 hours: ").append(app).append(", ").append(share).append("% of screen-on time");
        if (!Float.isNaN(tempC) && tempC >= 38f) b.append("\nwarm: ").append(String.format(Locale.US, "%.1f", tempC)).append(" \u00b0C, which costs charge");
        if (!saver && pct <= 30) b.append("\nbattery saver is off");
        if (rate >= 0.5) b.append("\nat this rate it lasts about ").append(Math.round(pct / rate * 10) / 10.0).append(" hours");
        return b.toString();
    }

    static String heat(float tempC, boolean charging, String app, int share, int thermal) {
        StringBuilder b = new StringBuilder();
        if (Float.isNaN(tempC)) return "No temperature reading.";
        b.append(String.format(Locale.US, "%.1f", tempC)).append(" \u00b0C");
        ArrayList<String> why = new ArrayList<String>();
        if (charging) why.add("it is charging (fast charging warms the cell)");
        if (app != null && !app.isEmpty() && share >= 30) why.add(app + " has had " + share + "% of recent screen time");
        if (thermal >= 2) why.add("Android reports thermal status " + thermal + ", so it is already limiting speed");
        if (why.isEmpty()) why.add("no sign of a cause in the last 3 hours (no charging, no heavy app); sunlight or a case can do it");
        for (String w : why) b.append("\n- ").append(w);
        return b.toString();
    }

    static String slow(float ramPct, long freeBytes, long totalBytes, int thermal, boolean saver, String app) {
        StringBuilder b = new StringBuilder();
        ArrayList<String> why = new ArrayList<String>();
        if (ramPct > 85) why.add("memory is " + Math.round(ramPct) + "% used, so apps get closed and reloaded");
        if (totalBytes > 0 && freeBytes < totalBytes / 20) why.add("storage is nearly full (" + Math.round(freeBytes / 1048576.0 / 1024 * 10) / 10.0 + " GB free)");
        if (thermal >= 2) why.add("thermal status " + thermal + ": the phone is slowing itself to cool");
        if (saver) why.add("battery saver caps the speed");
        if (app != null && !app.isEmpty()) why.add("most used lately: " + app);
        if (why.isEmpty()) return "Memory, storage, heat and battery saver all look normal; nothing explains it.";
        for (String w : why) { if (b.length() > 0) b.append('\n'); b.append("- ").append(w); }
        return b.toString();
    }

    /** the reasons a notification from who could have been held, as lines; empty when there is no sign of any */
    static ArrayList<String> held(boolean focus, String focusUntil, boolean dnd, boolean meeting, boolean busyMoving, boolean pocket, boolean heldNow, boolean contract, float junk, boolean listenerOn) {
        ArrayList<String> r = new ArrayList<String>();
        if (!listenerOn) r.add("TN-HUD's notification access is off, so it cannot see notifications at all (Settings \u203a Notifications \u203a Device & app notifications)");
        if (focus) r.add("focus is on" + (focusUntil == null || focusUntil.isEmpty() ? "" : " until " + focusUntil) + ": only starred people and alarms pass");
        if (dnd) r.add("Do Not Disturb is on");
        if (meeting) r.add("you are in a calendar event; pop-ups wait for its end");
        if (busyMoving) r.add("you were moving (walking, cycling or driving); pop-ups wait for a break");
        if (pocket) r.add("the phone was in a pocket or face down");
        if (contract) r.add("a standing contract of yours was holding all but the people and words it allows");
        if (heldNow) r.add("it is in the held list now and will arrive as one card at the next break");
        if (junk >= 0.8f) r.add("the junk filter rates it as noise (" + Math.round(junk * 100) + "%), from what you usually swipe away");
        return r;
    }

    static String answer(Context c, String l) {
        String t = topic(l);
        HudRenderer.Data d = HudBus.data;
        String[] ta = Smart.topApp(c);
        String app = ta == null ? null : ta[0]; int share = ta == null ? 0 : Integer.parseInt(ta[1]);
        if ("battery".equals(t)) return battery(d == null ? 0 : d.battery, Smart.drain(Prefs.str(c, "smBat", "")), app, share, d == null ? Float.NaN : d.tempC, d != null && d.charging, d != null && d.saver);
        if ("hot".equals(t)) return heat(d == null ? Float.NaN : d.tempC, d != null && d.charging, app, share, d == null ? -1 : d.thermal);
        if ("slow".equals(t)) return slow(d == null ? 0 : d.ramPct, d == null ? 0 : d.free, d == null ? 0 : d.total, d == null ? -1 : d.thermal, d != null && d.saver, app);
        String who = t.substring(5).toLowerCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        long now = System.currentTimeMillis();
        for (int i = 0; i < Link.nTitle.length; i++) {
            String hay = ((Link.nApp.length > i ? Link.nApp[i] : "") + " " + Link.nTitle[i] + " " + (Link.nText.length > i ? Link.nText[i] : "")).toLowerCase(Locale.ROOT);
            if (!who.isEmpty() && !hay.contains(who)) continue;
            b.append("it did arrive: ").append(Link.nApp.length > i ? Link.nApp[i] + " \u00b7 " : "").append(Link.nTitle[i]).append(Link.nWhen.length > i ? " at " + Tomorrow.hm(Link.nWhen[i]) : "").append('\n');
            if (b.length() > 300) break;
        }
        boolean heldNow = false;
        for (String[] h : Flow.held) if (!who.isEmpty() && ((h[0] != null && h[0].toLowerCase(Locale.ROOT).contains(who)) || (h[1] != null && h[1].toLowerCase(Locale.ROOT).contains(who)))) heldNow = true;
        float junk = 0;
        try {
            for (int i = 0; i < Link.nTitle.length; i++) if (!who.isEmpty() && Link.nTitle[i] != null && Link.nTitle[i].toLowerCase(Locale.ROOT).contains(who)) junk = Math.max(junk, Habits.junk(c, Link.nTitle[i] + " " + (Link.nText.length > i ? Link.nText[i] : "")));
        } catch (Throwable e) {
            junk = 0;
        }
        boolean listener = false;
        try {
            String en = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            listener = en != null && en.contains(c.getPackageName());
        } catch (Throwable e) {
            listener = true;
        }
        ArrayList<String> R = held(Moments.focusing(c), FocusTimer.running(c) ? Day.hm(FocusTimer.until(c)) : "", d != null && d.dnd, d != null && Situ.meeting(d, now) >= 0,
                Habits.mode() == Habits.M_WALK || Habits.mode() == Habits.M_BIKE || Habits.mode() == Habits.M_CAR, Senses.inPocket() || Flow.faceDown, heldNow, Contract.active(c), junk, listener);
        for (String s : R) b.append("- ").append(s).append('\n');
        if (R.isEmpty() && b.length() == 0) b.append("Nothing on this phone has seen it, and no rule held it. Check the sender's own app: its notification settings, or whether it sent anything.");
        else if (R.isEmpty()) b.append("No rule here held it.");
        return b.toString().trim();
    }
}
