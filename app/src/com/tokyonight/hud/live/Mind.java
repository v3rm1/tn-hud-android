package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The on-device model (Ask) reading messages as they come, one at a time on a worker thread, nothing leaving the phone.
 * Each switch is in Settings › Learning & model › On-device model and needs Ask on:
 *
 *   plans      a message proposing a time ("dinner Friday 7?") gets a one-tap chip in the pull-down that opens the
 *              calendar's new-event screen filled in (pref mindPlans); nothing is added without that tap
 *   translate  a message in another language gets an English line under it (pref mindTranslate)
 *   urgent     during focus or Do Not Disturb, message pop-ups wait; the model lets through only the urgent ones ("call me
 *              asap", "I'm outside"), with a strong buzz (pref mindUrgent); the rest come at the next break
 *   gifts      something the sender says they want, need or would love goes on their gift list in the dossier, with
 *              a reminder a week before their birthday (Gifts; pref mindGifts)
 *   shopping   something the sender asks you to buy or pick up, or says has run out at home, goes on the shopping list
 *              (Shopping; pref mindShopping)
 *   promises   a reply you send from TN-HUD that promises something ("I'll send it tomorrow") becomes a reminder kept with
 *              that person, shown when they next get in touch (Bonds.remind; pref mindPromises)
 *
 * Only conversations (messages you can reply to) are read; secret notifications and those hidden on the lock screen
 * never are. One model call per new message, at most one at a time, and none while the battery is under 15 %.
 */
final class Mind {
    private Mind() { }

    static final class Info { String english; String plan; long planAt; int planMin = 60; String planWhere; boolean urgent; boolean done; }

    /** results by notification key and message text (a new message under the same key is read again) */
    static final ConcurrentHashMap<String, Info> info = new ConcurrentHashMap<String, Info>();
    static final ArrayList<Object[]> queue = new ArrayList<Object[]>();   // {id, Context, key, who, text}
    static volatile boolean running;

    /** message pop-ups held for their urgency, by key: shown when the model says urgent */
    static final ConcurrentHashMap<String, Intent> waiting = new ConcurrentHashMap<String, Intent>();

    static boolean on(Context c, String pref) { return Ask.on(c) && Prefs.of(c).getBoolean(pref, true); }
    static boolean any(Context c) { return Ask.on(c) && (on(c, "mindPlans") || on(c, "mindTranslate") || on(c, "mindUrgent") || on(c, "mindGifts") || on(c, "mindShopping")); }

    static String id(String key, String text) { return key + "\u0001" + (text == null ? "" : text.hashCode()); }

    /** what the model made of notification i, or null while it hasn't read it (or won't) */
    static Info of(int i) {
        if (i < 0 || i >= Link.nKey.length) return null;
        Info f = info.get(id(Link.nKey[i], i < Link.nText.length ? Link.nText[i] : ""));
        return f != null && f.done ? f : null;
    }

    /** every Link push: new messages go in the queue */
    static void seen(Context c) {
        if (!any(c)) return;
        for (int i = 0; i < Link.nKey.length; i++) {
            boolean conv = (i < Link.nConv.length && Link.nConv[i]) || (i < Link.nReply.length && Link.nReply[i]);
            if (!conv || (i < Link.nVis.length && Link.nVis[i] < 0) || Link.hiddenOnLock(c, i)) continue;
            String text = i < Link.nText.length ? Link.nText[i] : "";
            if (text == null || text.trim().length() < 4) continue;
            String who = Bonds.partner(i);
            read(c, Link.nKey[i], who == null ? (i < Link.nTitle.length ? Link.nTitle[i] : "") : who, text);
        }
    }

    static synchronized void read(Context c, String key, String who, String text) {
        String id = id(key, text);
        if (info.containsKey(id)) return;
        info.put(id, new Info());
        while (info.size() > 300) info.remove(info.keys().nextElement());
        queue.add(new Object[]{id, c.getApplicationContext(), key, who, text});
        if (!running) { running = true; Bg.thread(new Runnable() { public void run() { work(); } }, "mind").start(); }
    }

    static void work() {
        while (true) {
            Object[] q;
            synchronized (Mind.class) { if (queue.isEmpty()) { running = false; return; } q = queue.remove(0); }
            Context c = (Context) q[1];
            Info f = info.get((String) q[0]);
            if (f == null) continue;
            long t0 = android.os.SystemClock.elapsedRealtime();
            try { look(c, f, (String) q[2], (String) q[3], (String) q[4]); } catch (Throwable ignored) { }
            Cost.add(c, LastUntil.MODEL, android.os.SystemClock.elapsedRealtime() - t0);
            f.done = true;
            if (f.urgent) { Intent i = waiting.remove((String) q[2]); if (i != null) pop(i);  MetroFx.pattern(c, MetroFx.URGENT); }
            else waiting.remove((String) q[2]);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { Link.changed(); } });   // the pull-down redraws with the chip or the English line
        }
    }

    static void pop(final Intent i) {
        i.putExtra("tnUrgent", true);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
            ShadeService s = ShadeService.instance; if (s != null) s.pop(i);
        } });
    }

    /**
     * Background use of the model (reading messages, bills, payments, deliveries, briefs, headlines) only when the phone
     * can take it: not while it is warm (Android's thermal status moderate or worse, or the battery at 40 °C or more), not
     * on a battery under 30 % unless charging, and at most 20 calls an hour. Each call runs the CPU's big cores flat out
     * for seconds, more when memory is short: unchecked, they kept the phone warm all evening (2026-12-04: about two a
     * minute, 1.5 cores busy for 10 hours). What you ask for yourself (readyNow) isn't limited.
     */
    static boolean ready(Context c) throws Exception {
        if (!cool(c) || LastUntil.rests(c, LastUntil.MODEL)) return false;
        synchronized (calls) {
            long now = System.currentTimeMillis();
            while (!calls.isEmpty() && now - calls.get(0) > 3600000L) calls.remove(0);
            if (calls.size() >= 20) return false;
            calls.add(now);
        }
        return ready0(c, false);
    }

    static final ArrayList<Long> calls = new ArrayList<Long>();

    /** cool enough and charged enough for background model work */
    static boolean cool(Context c) {
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.battery < 30 && !d.charging) return false;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
            int ts = android.os.Build.VERSION.SDK_INT >= 29 ? pm.getCurrentThermalStatus() : 0;
            if (ts >= 2 /* THERMAL_STATUS_MODERATE */) return false;
        } catch (Throwable ignored) { }
        try {
            android.content.Intent b = c.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            if (b != null && b.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) >= 400) return false;   // tenths of °C
        } catch (Throwable ignored) { }
        return true;
    }

    /** the model for something you asked for now: only the battery floor */
    static boolean readyNow(Context c) throws Exception { return ready0(c, true); }

    static boolean ready0(Context c, boolean fg) throws Exception {
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.battery < 15 && !d.charging) return false;
        if (Ask.blocker(c) != null) return false;
        Ask.ensure(c, fg);
        for (int t = 0; t < 90 && Ask.health() != 200; t++) Thread.sleep(1000);
        return Ask.health() == 200;
    }

    static void look(Context c, Info f, String key, String who, String text) throws Exception {
        boolean plans = on(c, "mindPlans"), tr = on(c, "mindTranslate"), urg = on(c, "mindUrgent") && waiting.containsKey(key), gifts = on(c, "mindGifts"), shop = on(c, "mindShopping");
        if (!plans && !tr && !urg && !gifts && !shop) return;
        if (!ready(c)) return;
        String sys = "You read one message the user received on their phone." + " Output JSON only:\n"
                + "english: if the message is not in English, its English translation, else empty.\n"
                + "plan: if it proposes or confirms meeting or doing something at a stated day or time, a short title (like \"dinner with " + (who == null ? "them" : who) + "\"), else empty.\n"
                + "start: the plan's local start as ISO time like 2026-12-05T19:00, else empty. minutes: its length (default 60). location: its place, else empty.\n"
                + "urgent: true only if the sender needs the user right now (an emergency, \"call me asap\", \"I'm outside\", \"where are you\", running late for a meeting with the user), else false.\n"
                + "wish: if the sender says they want, need, would love or are missing a thing or an experience that could be a gift (\"I really need new running shoes\", \"I'd love to try that ramen place\"), "
                + "that thing in a few English words (\"running shoes\"), else empty. Not things they ask the user to do or bring now.\n"
                + "buy: things the sender asks the user to buy, get or pick up from a shop, or says have run out at home (\"can you get milk and eggs?\", \"we're out of coffee\"), "
                + "each in a few English words, else an empty list.";
        sys += "\nNow: " + Brain.now() + ".";   // last, so the start of the prompt stays the same and the model reuses its cache
        org.json.JSONObject p = new org.json.JSONObject();
        for (String s : new String[]{"english", "plan", "start", "location", "wish"}) p.put(s, new org.json.JSONObject().put("type", "string"));
        p.put("minutes", new org.json.JSONObject().put("type", "integer"));
        p.put("urgent", new org.json.JSONObject().put("type", "boolean"));
        p.put("buy", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string")));
        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", p)
                .put("required", new org.json.JSONArray().put("english").put("plan").put("urgent"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", (who == null ? "" : "From " + who + ": ") + text));
        org.json.JSONObject r = new org.json.JSONObject(Ask.complete(c, m, schema, 220));
        String en = r.optString("english", "").trim();
        if (tr && !en.isEmpty() && !en.equalsIgnoreCase(text.trim())) f.english = en;
        String plan = r.optString("plan", "").trim();
        long at = AskAct.iso(r.optString("start", ""));
        if (plans && !plan.isEmpty() && at > System.currentTimeMillis() - 3600000L) {
            f.plan = plan; f.planAt = at; f.planMin = r.optInt("minutes", 60) > 0 ? Math.min(600, r.optInt("minutes", 60)) : 60;
            String loc = r.optString("location", "").trim(); f.planWhere = loc.isEmpty() ? null : loc;
        }
        f.urgent = urg && r.optBoolean("urgent", false);
        org.json.JSONArray buy = r.optJSONArray("buy");
        if (shop && buy != null) {
            final StringBuilder got = new StringBuilder();
            for (int i = 0; i < buy.length() && i < 10; i++) {
                String it = Shopping.norm(buy.optString(i, ""));
                if (Shopping.said(it, text, en) && Shopping.add(c, it, who)) { if (got.length() > 0) got.append(", "); got.append(it); }
            }
            if (got.length() > 0) {
                final Context ac = c.getApplicationContext();
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { Metro.toast(ac, "Shopping list: " + got); } });
            }
        }
        final String wish = r.optString("wish", "").trim();
        if (gifts && !wish.isEmpty() && wish.length() < 60 && who != null && !who.isEmpty()) {
            final String[] pk = People.person(c, who);
            if (pk != null && Gifts.add(c, pk[0], wish)) {
                final Context ac = c.getApplicationContext();
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { Metro.toast(ac, "Gift idea for " + pk[1] + ": " + wish); } });
            }
        }
    }

    /** the plan chip's label: "+ FRI 5 DEC 19:00 · DINNER WITH ANNA" */
    static String planLabel(Info f) {
        return "+ " + new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new java.util.Date(f.planAt)).toUpperCase(Locale.UK) + " · " + f.plan.toUpperCase(Locale.getDefault());
    }

    /** the calendar's own new-event screen, filled in: you check it and save there */
    static void addPlan(Context c, Info f) {
        Intent i = new Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
                .putExtra(android.provider.CalendarContract.Events.TITLE, f.plan)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, f.planAt)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, f.planAt + f.planMin * 60000L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (f.planWhere != null) i.putExtra(android.provider.CalendarContract.Events.EVENT_LOCATION, f.planWhere);
        try { c.startActivity(i); } catch (Throwable e) { Metro.toast(c, "No calendar app"); }
    }

    // ---------------------------------------------------------------- urgent: held during focus until read
    /** during focus or Do Not Disturb, a message pop-up waits for the model; true when it is held */
    static boolean holdForUrgency(Context c, Intent i) {
        if (i.getBooleanExtra("tnUrgent", false) || !on(c, "mindUrgent")) return false;
        if (!Moments.focusing(c) && Link.dnd <= 1) return false;
        String key = i.getStringExtra("key"), text = i.getStringExtra("text");
        if (key == null || key.startsWith("tnhud:") || text == null || text.trim().isEmpty()) return false;
        waiting.put(key, i);
        info.remove(id(key, text));                               // read again, now with urgency asked
        read(c, key, i.getStringExtra("title"), text);
        return true;
    }

    // ---------------------------------------------------------------- gig lines for the fixer feed
    /** gig lines by notification key and text: what the card is, in the feed's netrunner voice (pref askGigs) */
    static final ConcurrentHashMap<String, String> gigs = new ConcurrentHashMap<String, String>();
    static final java.util.LinkedHashMap<String, String> gigWant = new java.util.LinkedHashMap<String, String>();   // id -> "app: title — text"
    static volatile boolean gigBusy;

    /** notification i's gig line, or null; asks for it (batched with the others shown, one model call) when there is none yet */
    static String gig(Context c, int i) {
        if (i < 0 || i >= Link.nKey.length || !Ask.on(c) || !Prefs.of(c).getBoolean("askGigs", true)) return null;
        if ((i < Link.nVis.length && Link.nVis[i] < 0) || Link.hiddenOnLock(c, i)) return null;   // secret or hidden: never read
        String id = id(Link.nKey[i], i < Link.nText.length ? Link.nText[i] : "");
        String g = gigs.get(id);
        if (g != null) return g.isEmpty() ? null : g;
        boolean priv = i < Link.nVis.length && Link.nVis[i] == 0;
        String app = i < Link.nApp.length ? Link.nApp[i] : "", t = Moments.str(Link.nTitle, i), x = priv ? "" : Moments.str(Link.nText, i);
        synchronized (gigWant) { if (!gigWant.containsKey(id)) gigWant.put(id, app + ": " + t + (x.isEmpty() ? "" : " \u2014 " + (x.length() > 160 ? x.substring(0, 160) : x))); }
        if (!gigBusy) {
            gigBusy = true;
            final Context ac = c.getApplicationContext();
            Bg.thread(new Runnable() { public void run() {
                try { Thread.sleep(400); gigRun(ac); } catch (Throwable ignored) { }
                gigBusy = false;
            } }, "mind-gigs").start();
        }
        return null;
    }

    static void gigRun(Context c) throws Exception {
        java.util.ArrayList<String> ids = new java.util.ArrayList<String>(), lines = new java.util.ArrayList<String>();
        synchronized (gigWant) {
            for (java.util.Map.Entry<String, String> e : gigWant.entrySet()) { if (ids.size() >= 8) break; ids.add(e.getKey()); lines.add(e.getValue()); }
            for (String k : ids) gigWant.remove(k);
        }
        if (ids.isEmpty()) return;
        for (String k : ids) gigs.put(k, "");                      // asked once; a failure leaves the plain card
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.battery < 15 && !d.charging) return;
        if (!ready(c)) return;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) b.append(i + 1).append(". ").append(lines.get(i)).append('\n');
        String sys = Ask.voice(c) + "You are the fixer in a cyberpunk phone interface. Rewrite each phone notification as one gig line of at most 60 characters, "
                + "terse netrunner slang (run, drop, courier, payout, intel, ping, contact, deadline), lower case. Keep its facts (who, what, times, amounts) exactly; "
                + "invent nothing. Output JSON only: lines, one per notification in order.";
        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                .put("lines", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string"))))
                .put("required", new org.json.JSONArray().put("lines"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", b.toString()));
        org.json.JSONArray out = new org.json.JSONObject(Ask.complete(c, m, schema, 60 + 30 * ids.size())).optJSONArray("lines");
        if (out == null) return;
        for (int i = 0; i < ids.size() && i < out.length(); i++) {
            String g = out.optString(i, "").trim().replace('\n', ' ');
            if (g.length() > 80) g = g.substring(0, 80);
            gigs.put(ids.get(i), g);
        }
        while (gigs.size() > 400) gigs.remove(gigs.keys().nextElement());
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { Link.changed(); } });
    }

    // ---------------------------------------------------------------- promises in your replies
    /** a reply sent from TN-HUD: if it promises something, keep it with that person */
    static void sent(final Context c, final String key, final String text) {
        if (!on(c, "mindPromises") || text == null || text.trim().length() < 8) return;
        int k = Moments.indexOf(key);
        final String who = k >= 0 ? Bonds.partner(k) : null;
        if (who == null) return;
        final Context ac = c.getApplicationContext();
        Bg.thread(new Runnable() { public void run() {
            try {
                if (!ready(ac)) return;
                String sys = "The user sent this reply to " + who + ". Now: " + Brain.now() + ". Does it promise that the user will do something later "
                        + "(\"I'll send it tomorrow\", \"will call you after work\")? Output JSON only: promise (true/false), task (what the user promised, "
                        + "short, starting with a verb, in English, like \"send the slides\"), when (when they said, like \"tomorrow\", or empty).";
                org.json.JSONObject p = new org.json.JSONObject()
                        .put("promise", new org.json.JSONObject().put("type", "boolean"))
                        .put("task", new org.json.JSONObject().put("type", "string"))
                        .put("when", new org.json.JSONObject().put("type", "string"));
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("promise"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                        .put(new org.json.JSONObject().put("role", "user").put("content", text));
                org.json.JSONObject r = new org.json.JSONObject(Ask.complete(ac, m, schema, 80));
                String task = r.optString("task", "").trim(), when = r.optString("when", "").trim();
                if (!r.optBoolean("promise", false) || task.isEmpty()) return;
                final String[] pk = People.person(ac, who);
                if (pk == null) return;
                Bonds.remind(ac, pk[0], pk[1], "you promised: " + task + (when.isEmpty() ? "" : " (" + when + ")"));
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                    Metro.toast(ac, "Kept for " + pk[1] + ": " + task);
                } });
            } catch (Throwable ignored) { }
        } }, "mind-promise").start();
    }
}
